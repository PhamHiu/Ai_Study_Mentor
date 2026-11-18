package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.BuildConfig
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.AiUsageDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiGateway
import com.aistudymentor.data.remote.integration.ai.AiParsedOutcome
import com.aistudymentor.data.remote.integration.ai.AiPrompts
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionListWrapperDto
import com.aistudymentor.data.remote.integration.ai.AiRequestDto
import com.aistudymentor.data.remote.integration.ai.AiResultDto
import com.aistudymentor.data.remote.integration.ai.AiTextResponseDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [Bước 5 — RepositoryImpl] Hiện thực cổng gọi AI duy nhất (06, Mục 4.1, 5.1).
 *
 * Thực hiện đúng 5 bước cho mọi lệnh gọi AI:
 * 1. Chặn nội dung không phù hợp (`abuse.blocked_keywords` — F45) ⇒ `VALIDATION_ERROR`.
 * 2. Kiểm tra quota trong ngày (`ai_usage_logs` hôm nay so với `quota.*`) ⇒ `QUOTA_EXCEEDED`.
 * 3. Dựng prompt từ `app_settings` (hoặc `AiPrompts`) + hồ sơ học sinh (`education_level`, `explanation_style`).
 * 4. Gọi `AiGateway` (Gemini ⇒ lỗi chuyển sang OpenAI). Cả 2 cùng lỗi ⇒ trả `AI_UNAVAILABLE` / `NETWORK`
 *    (KHÔNG trả dữ liệu mẫu — câu trả lời giả làm học sinh tưởng AI trả lời sai; 06, Mục 11.2).
 * 5. Ghi `ai_usage_logs` + `outboxDao.enqueue(SyncEntity.AI_USAGE, ...)` trong cùng 1 transaction Room rồi hẹn đồng bộ.
 */
@Singleton
class AiRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val aiGateway: AiGateway,
    private val aiUsageDao: AiUsageDao,
    private val profileDao: ProfileDao,
    private val outboxDao: OutboxDao,
    private val configRepository: IConfigRepository,
    private val syncScheduler: SyncScheduler,
    private val json: Json
) : IAiRepository {

    override suspend fun ask(
        question: String,
        attachmentPath: String?,
        conversationSummary: String?,
        styleOverride: String?
    ): AppResult<AiAnswerDto> {
        // 1. Chặn từ khóa vi phạm (F45)
        checkBlockedKeywords(question)?.let { return it }

        // 2. Kiểm tra quota hỏi đáp trong ngày
        checkQuota(
            features = CHAT_QUOTA_FEATURES,
            quotaConfigKey = ConfigKey.QUOTA_CHAT_PER_DAY,
            defaultLimit = AppConstants.Defaults.CHAT_PER_DAY
        )?.let { return it }

        // 3. Đọc hồ sơ & tải đính kèm (ảnh/PDF đã được nén tối ưu) & dựng prompt
        val attachment = loadAttachment(attachmentPath)
        val profile = profileDao.get()
        val promptTemplate = configRepository.getString(ConfigKey.PROMPT_CHAT)
        val (systemPrompt, userPrompt) = AiPrompts.buildChatPrompt(
            customSystemTemplate = promptTemplate,
            educationLevel = profile?.educationLevel,
            explanationStyle = styleOverride ?: profile?.explanationStyle,
            conversationSummary = conversationSummary,
            question = question,
            hasAttachment = attachment != null
        )

        val request = AiRequestDto(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            attachmentBytes = attachment?.first,
            attachmentMimeType = attachment?.second,
            expectJson = false // Tắt chế độ mong đợi JSON vì prompt mới cấm xuất JSON
        )

        // 4 & 5. Gọi AI và ghi nhật ký (kèm kiểm duyệt đầu ra Tầng 2 & 3)
        val result = executeAndLog(
            feature = AppConstants.AiFeature.CHAT,
            request = request,
            parser = { raw ->
                if (raw.contains("[[MODERATION_BLOCKED]]", ignoreCase = true)) {
                    throw IllegalStateException("MODERATION_BLOCKED")
                }
                runCatching { json.decodeFromString<AiAnswerDto>(raw) }.getOrElse {
                    parsePlainTextAiAnswer(question, raw)
                }
            }
        )
        // KHÔNG lọc từ khóa trên câu trả lời của AI: bộ lọc dành cho câu học sinh gõ nên bắt nhầm văn bản học thuật
        // (vd "buổi" ⇒ "buoi", bài Lịch sử có "bạo lực") ⇒ cả lời giải bị thay bằng câu từ chối.
        // Đầu ra đã được AI tự kiểm duyệt bằng quy tắc [[MODERATION_BLOCKED]] trong system prompt.
        return result
    }

    override suspend fun extractText(attachmentPath: String): AppResult<String> {
        val attachment = loadAttachment(attachmentPath)
            ?: return AppResult.Error(ErrorCode.VALIDATION, "Không đọc được tệp đính kèm")

        val promptTemplate = configRepository.getString(ConfigKey.PROMPT_IMAGE_EXTRACT)
        val (systemPrompt, userPrompt) = AiPrompts.buildImageExtractPrompt(promptTemplate)
        val request = AiRequestDto(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            attachmentBytes = attachment.first,
            attachmentMimeType = attachment.second,
            expectJson = true
        )

        return executeAndLog(
            feature = AppConstants.AiFeature.IMAGE_EXTRACT,
            request = request,
            parser = { raw ->
                runCatching { json.decodeFromString<AiTextResponseDto>(raw).text }
                    .getOrElse { raw.trim() }
            }
        )
    }

    override suspend fun improve(originalAnswer: String, instruction: String): AppResult<String> {
        checkBlockedKeywords(instruction)?.let { return it }

        checkQuota(
            features = CHAT_QUOTA_FEATURES,
            quotaConfigKey = ConfigKey.QUOTA_CHAT_PER_DAY,
            defaultLimit = AppConstants.Defaults.CHAT_PER_DAY
        )?.let { return it }

        val profile = profileDao.get()
        val promptTemplate = configRepository.getString(ConfigKey.PROMPT_IMPROVE)
        val (systemPrompt, userPrompt) = AiPrompts.buildImprovePrompt(
            customSystemTemplate = promptTemplate,
            educationLevel = profile?.educationLevel,
            originalAnswer = originalAnswer,
            instruction = instruction
        )

        val request = AiRequestDto(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            expectJson = true
        )

        return executeAndLog(
            feature = AppConstants.AiFeature.ENHANCE,
            request = request,
            parser = { raw ->
                runCatching { json.decodeFromString<AiTextResponseDto>(raw).text }
                    .getOrElse { raw.trim() }
            }
        )
    }

    override suspend fun generateQuestions(
        feature: String,
        topic: String,
        questionType: String,
        difficulty: String,
        count: Int,
        context: String?
    ): AppResult<List<AiQuestionDto>> {
        val types = if (questionType == com.aistudymentor.data.remote.dto.game.CreateGameRequestDto.TYPE_MIXED) {
            listOf(
                AppConstants.QuestionType.MULTIPLE_CHOICE,
                AppConstants.QuestionType.FILL_BLANK,
                AppConstants.QuestionType.SHORT_ANSWER
            )
        } else {
            listOf(questionType)
        }
        val isPractice = feature == AppConstants.AiFeature.PRACTICE
        return generateQuestions(
            topic = topic,
            questionTypes = types,
            difficulty = difficulty,
            count = count,
            contextSummary = context,
            isPractice = isPractice
        )
    }

    override suspend fun generateQuestions(
        topic: String,
        questionTypes: List<String>,
        difficulty: String,
        count: Int,
        contextSummary: String?,
        isPractice: Boolean
    ): AppResult<List<AiQuestionDto>> {
        if (!isPractice) {
            checkBlockedKeywords(topic)?.let { return it }
        }

        // Khi tạo bài luyện tập từ hội thoại (isPractice = true), đồng bộ theo lượt hỏi còn lại trong ngày (30 lượt)
        if (isPractice) {
            checkQuota(
                features = CHAT_QUOTA_FEATURES,
                quotaConfigKey = ConfigKey.QUOTA_CHAT_PER_DAY,
                defaultLimit = AppConstants.Defaults.CHAT_PER_DAY
            )?.let { return it }
        } else {
            checkQuota(
                features = GAME_QUOTA_FEATURES,
                quotaConfigKey = ConfigKey.QUOTA_GAME_PER_DAY,
                defaultLimit = AppConstants.Defaults.GAME_PER_DAY
            )?.let { return it }
        }

        val maxAllowed = configRepository.getInt(ConfigKey.GAME_MAX_QUESTIONS, AppConstants.Defaults.MAX_QUESTIONS)
        val safeCount = count.coerceIn(1, maxAllowed)

        val profile = profileDao.get()
        val promptTemplate = configRepository.getString(ConfigKey.PROMPT_QUESTIONS)
        val feature = if (isPractice) AppConstants.AiFeature.PRACTICE else AppConstants.AiFeature.GAME

        // Tối ưu tốc độ: chia thành các lô ≤ QUESTION_BATCH_SIZE câu và gọi AI SONG SONG
        // (10 câu: ~4–5 giây thay vì ~9 giây). Mọi câu hỏi đều do AI sinh — không bù bằng câu hỏi mẫu.
        val batchCount = (safeCount + QUESTION_BATCH_SIZE - 1) / QUESTION_BATCH_SIZE
        val batchSizes = List(batchCount) { i ->
            (safeCount - i * QUESTION_BATCH_SIZE).coerceAtMost(QUESTION_BATCH_SIZE)
        }
        val outcomes = coroutineScope {
            batchSizes.mapIndexed { index, size ->
                async {
                    val (systemPrompt, userPrompt) = AiPrompts.buildQuestionsPrompt(
                        customSystemTemplate = promptTemplate,
                        educationLevel = profile?.educationLevel,
                        topic = topic,
                        questionTypes = questionTypes,
                        difficulty = difficulty,
                        count = size,
                        contextSummary = contextSummary,
                        batchIndex = index,
                        batchTotal = batchCount
                    )
                    callGateway(
                        feature = feature,
                        request = AiRequestDto(systemPrompt = systemPrompt, userPrompt = userPrompt, expectJson = true),
                        parser = { raw ->
                            parseAiQuestionsJson(raw, difficulty, questionTypes)
                                .ifEmpty { throw IllegalArgumentException("AI không trả về câu hỏi hợp lệ") }
                        }
                    )
                }
            }.awaitAll()
        }

        val successes = outcomes.filterIsInstance<AppResult.Success<AiParsedOutcome<List<AiQuestionDto>>>>()
        if (successes.isEmpty()) {
            return outcomes.filterIsInstance<AppResult.Error>().firstOrNull()
                ?: AppResult.Error(ErrorCode.AI_UNAVAILABLE, AI_UNAVAILABLE_MESSAGE)
        }

        // Gộp các lô, bỏ câu trùng nội dung
        val seen = HashSet<String>()
        val unique = successes.flatMap { it.data.data }
            .filter { seen.add(it.questionText.lowercase().replace(Regex("\\s+"), " ").trim()) }
            .take(safeCount)
        val merged = rebalanceDifficulty(unique, difficulty)

        // 1 dòng ai_usage_logs cho cả bộ đề ⇒ chỉ trừ 1 lượt quota như trước (tổng token của các lô)
        val first = successes.first().data.rawResult
        recordUsageLog(
            feature = feature,
            provider = first.provider,
            model = first.model,
            inputTokens = successes.sumOf { it.data.rawResult.inputTokens },
            outputTokens = successes.sumOf { it.data.rawResult.outputTokens },
            status = "success",
            errorMessage = null
        )
        return AppResult.Success(merged)
    }

    override suspend fun insight(statsSummary: String): AppResult<InsightDto> {
        if (statsSummary.isBlank()) return AppResult.Error(ErrorCode.VALIDATION, "Thiếu số liệu tiến độ.")
        checkBlockedKeywords(statsSummary)?.let { return it }
        // Insight dùng hạn mức AI văn bản sẵn có; không tạo quota/config riêng ở phần D.
        checkQuota(CHAT_QUOTA_FEATURES, ConfigKey.QUOTA_CHAT_PER_DAY,
            AppConstants.Defaults.CHAT_PER_DAY)?.let { return it }
        val profile = profileDao.get()
        val promptTemplate = configRepository.getString(ConfigKey.PROMPT_INSIGHT)
        val (systemPrompt, userPrompt) = AiPrompts.buildInsightPrompt(
            customSystemTemplate = promptTemplate,
            educationLevel = profile?.educationLevel,
            statsSummary = statsSummary
        )

        val request = AiRequestDto(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            expectJson = true
        )

        return executeAndLog(
            feature = AppConstants.AiFeature.INSIGHT,
            request = request,
            parser = { raw ->
                json.decodeFromString<InsightDto>(extractJsonPayload(raw)).also {
                    require(it.summary.isNotBlank()) { "Nhận xét AI thiếu tổng quan" }
                }
            }
        )
    }

    override suspend fun getChatQuotaStatus(): Pair<Int, Int> {
        val maxQuota = configRepository.getInt(ConfigKey.QUOTA_CHAT_PER_DAY, AppConstants.Defaults.CHAT_PER_DAY)
        val usedToday = aiUsageDao.countSince(CHAT_QUOTA_FEATURES, DateUtils.startOfTodayMillis())
        return usedToday to maxQuota
    }

    // ── Nội bộ: kiểm tra từ cấm, quota, đọc khóa AI và ghi log ───────────

    private suspend fun checkBlockedKeywords(input: String): AppResult.Error? {
        if (input.isBlank()) return null
        val blocked = configRepository.getStringList(ConfigKey.ABUSE_BLOCKED_KEYWORDS) + DEFAULT_BLOCKED_WORDS
        val normalized = input.lowercase()
        val matched = blocked.firstOrNull { kw -> kw.isNotBlank() && normalized.contains(kw.lowercase()) }
        return if (matched != null) {
            AppResult.Error(
                code = ErrorCode.VALIDATION,
                message = "Nội dung có từ ngữ không phù hợp với môi trường học tập. Hãy viết lại câu hỏi về bài học. Vi phạm lặp lại có thể khiến tài khoản bị tạm khóa."
            )
        } else {
            null
        }
    }

    private fun extractJsonPayload(raw: String): String {
        val trimmed = raw.trim()
        val objStart = trimmed.indexOf('{')
        val objEnd = trimmed.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            return trimmed.substring(objStart, objEnd + 1)
        }
        val arrStart = trimmed.indexOf('[')
        val arrEnd = trimmed.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) {
            return trimmed.substring(arrStart, arrEnd + 1)
        }
        return trimmed
    }

    /**
     * Giải mã và chuẩn hóa danh sách câu hỏi từ AI để đảm bảo câu hỏi và đáp án LUÔN KHỚP 100%:
     * - Hỗ trợ cả định dạng `optionA..D` lẫn mảng `options: [...]`.
     * - Chuẩn hóa `correctAnswer` của câu trắc nghiệm về đúng `"A"`, `"B"`, `"C"`, hoặc `"D"` (kể cả khi AI trả về cả nội dung phương án hoặc `"B. ..."`).
     */
    private fun parseAiQuestionsJson(
        raw: String,
        defaultDifficulty: String,
        allowedTypes: List<String>
    ): List<AiQuestionDto> {
        val cleaned = extractJsonPayload(raw)
        val arr = try {
            if (cleaned.startsWith("{")) {
                val root = org.json.JSONObject(cleaned)
                root.optJSONArray("questions") ?: root.optJSONArray("data") ?: root.optJSONArray("items")
            } else {
                org.json.JSONArray(cleaned)
            }
        } catch (_: Exception) {
            null
        } ?: return emptyList()

        val selectedDiffs = defaultDifficulty.split(",")
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter {
                it in listOf(
                    AppConstants.Difficulty.EASY,
                    AppConstants.Difficulty.MEDIUM,
                    AppConstants.Difficulty.HARD
                )
            }
            .ifEmpty { listOf(AppConstants.Difficulty.MEDIUM) }

        val result = mutableListOf<AiQuestionDto>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val qText = obj.optString("questionText")
                .ifBlank { obj.optString("question") }
                .ifBlank { obj.optString("q") }
                .trim()
            if (qText.isBlank()) continue

            val rawType = obj.optString("questionType")
                .ifBlank { obj.optString("type") }
                .uppercase()
                .trim()

            val optsArray = obj.optJSONArray("options") ?: obj.optJSONArray("choices")
            fun cleanOpt(s: String?): String? {
                val t = s?.trim().orEmpty()
                if (t.isBlank() || t.equals("null", ignoreCase = true)) return null
                return t.replace(Regex("^[A-Da-d][.):\\-]\\s+"), "").trim()
            }

            var optA = cleanOpt(obj.optString("optionA").ifBlank { optsArray?.optString(0) })
            var optB = cleanOpt(obj.optString("optionB").ifBlank { optsArray?.optString(1) })
            var optC = cleanOpt(obj.optString("optionC").ifBlank { optsArray?.optString(2) })
            var optD = cleanOpt(obj.optString("optionD").ifBlank { optsArray?.optString(3) })

            val hasAllOptions = !optA.isNullOrBlank() && !optB.isNullOrBlank() && !optC.isNullOrBlank() && !optD.isNullOrBlank()
            val resolvedType = when {
                rawType == AppConstants.QuestionType.FILL_BLANK -> AppConstants.QuestionType.FILL_BLANK
                rawType == AppConstants.QuestionType.SHORT_ANSWER -> AppConstants.QuestionType.SHORT_ANSWER
                rawType == AppConstants.QuestionType.MULTIPLE_CHOICE && hasAllOptions -> AppConstants.QuestionType.MULTIPLE_CHOICE
                hasAllOptions -> AppConstants.QuestionType.MULTIPLE_CHOICE
                allowedTypes.size == 1 && allowedTypes.first() == AppConstants.QuestionType.FILL_BLANK -> AppConstants.QuestionType.FILL_BLANK
                else -> AppConstants.QuestionType.SHORT_ANSWER
            }

            var rawCorrect = obj.optString("correctAnswer")
                .ifBlank { obj.optString("answer") }
                .ifBlank { obj.optString("ans") }
                .trim()

            val acceptedList = mutableListOf<String>()
            val accArr = obj.optJSONArray("acceptedAnswers") ?: obj.optJSONArray("accept")
            if (accArr != null) {
                for (j in 0 until accArr.length()) {
                    val item = accArr.optString(j).trim()
                    if (item.isNotBlank() && !item.equals("null", ignoreCase = true)) {
                        acceptedList.add(item)
                    }
                }
            }

            if (resolvedType == AppConstants.QuestionType.MULTIPLE_CHOICE) {
                val cleanRaw = rawCorrect.replace(Regex("^(?:Đáp án|Phương án)\\s*", RegexOption.IGNORE_CASE), "").trim()
                val letter = when {
                    cleanRaw.equals("A", ignoreCase = true) || cleanRaw.startsWith("A.", ignoreCase = true) || cleanRaw.startsWith("A)", ignoreCase = true) || cleanRaw == "0" -> "A"
                    cleanRaw.equals("B", ignoreCase = true) || cleanRaw.startsWith("B.", ignoreCase = true) || cleanRaw.startsWith("B)", ignoreCase = true) || cleanRaw == "1" -> "B"
                    cleanRaw.equals("C", ignoreCase = true) || cleanRaw.startsWith("C.", ignoreCase = true) || cleanRaw.startsWith("C)", ignoreCase = true) || cleanRaw == "2" -> "C"
                    cleanRaw.equals("D", ignoreCase = true) || cleanRaw.startsWith("D.", ignoreCase = true) || cleanRaw.startsWith("D)", ignoreCase = true) || cleanRaw == "3" -> "D"
                    cleanRaw.equals(optA, ignoreCase = true) || (optA != null && cleanRaw.isNotBlank() && optA.contains(cleanRaw, ignoreCase = true)) -> "A"
                    cleanRaw.equals(optB, ignoreCase = true) || (optB != null && cleanRaw.isNotBlank() && optB.contains(cleanRaw, ignoreCase = true)) -> "B"
                    cleanRaw.equals(optC, ignoreCase = true) || (optC != null && cleanRaw.isNotBlank() && optC.contains(cleanRaw, ignoreCase = true)) -> "C"
                    cleanRaw.equals(optD, ignoreCase = true) || (optD != null && cleanRaw.isNotBlank() && optD.contains(cleanRaw, ignoreCase = true)) -> "D"
                    else -> null
                }
                // Không xác định được đáp án đúng ⇒ BỎ câu này, không tự gán "A" (đáp án bịa làm học sinh bị chấm sai)
                if (letter == null) continue
                rawCorrect = letter
            } else {
                optA = null
                optB = null
                optC = null
                optD = null
                if (rawCorrect.isBlank() && acceptedList.isNotEmpty()) {
                    rawCorrect = acceptedList.first()
                }
            }

            val exp = obj.optString("explanation")
                .ifBlank { obj.optString("exp") }
                .ifBlank { "Đáp án đúng là $rawCorrect." }
                .trim()

            val fallbackDiffForIdx = selectedDiffs[i % selectedDiffs.size]
            val aiDiff = obj.optString("difficulty").uppercase(Locale.ROOT)
            val diff = if (aiDiff in selectedDiffs) {
                aiDiff
            } else {
                fallbackDiffForIdx
            }

            val opts = if (resolvedType == AppConstants.QuestionType.MULTIPLE_CHOICE) {
                listOfNotNull(optA, optB, optC, optD).map { cleanPlainLine(it) }
            } else {
                emptyList()
            }

            result.add(
                AiQuestionDto(
                    questionText = cleanMarkdownText(qText),
                    questionType = resolvedType,
                    options = opts,
                    correctAnswer = cleanPlainLine(rawCorrect).ifBlank { continue },
                    acceptedAnswers = acceptedList.map { cleanPlainLine(it) },
                    explanation = cleanMarkdownText(exp),
                    difficulty = diff
                )
            )
        }
        return result
    }

    /**
     * Cân lại độ khó cho khớp số câu mỗi mức mà học sinh đã chọn (và tổng điểm đã hiển thị ở PracticeSetupDialog).
     * Ưu tiên giữ nhãn AI gán; chỉ đổi nhãn các câu dư sang mức còn thiếu.
     */
    private fun rebalanceDifficulty(questions: List<AiQuestionDto>, difficultyCsv: String): List<AiQuestionDto> {
        val quota = AiPrompts.splitCountByDifficulty(questions.size, difficultyCsv).toMutableMap()
        val assigned = arrayOfNulls<String>(questions.size)
        questions.forEachIndexed { i, q ->
            val left = quota[q.difficulty] ?: 0
            if (left > 0) {
                assigned[i] = q.difficulty
                quota[q.difficulty] = left - 1
            }
        }
        questions.indices.filter { assigned[it] == null }.forEach { i ->
            val diff = quota.entries.first { it.value > 0 }.key
            assigned[i] = diff
            quota[diff] = quota.getValue(diff) - 1
        }
        return questions.mapIndexed { i, q ->
            val diff = assigned[i]!!
            q.copy(difficulty = diff)
        }
    }

    private suspend fun checkQuota(
        features: List<String>,
        quotaConfigKey: String,
        defaultLimit: Int
    ): AppResult.Error? {
        val limit = configRepository.getInt(quotaConfigKey, defaultLimit)
        val usedToday = aiUsageDao.countSince(features, DateUtils.startOfTodayMillis())
        return if (usedToday >= limit) {
            AppResult.Error(
                code = ErrorCode.QUOTA_EXCEEDED,
                message = "Đã dùng hết $usedToday/$limit lượt hôm nay. Lượt mới sẽ mở lại lúc 00:00."
            )
        } else {
            null
        }
    }

    /** Gọi AI (qua [callGateway]) rồi ghi 1 dòng `ai_usage_logs` thành công. Lỗi ⇒ trả nguyên lỗi, không dữ liệu giả. */
    private suspend fun <T> executeAndLog(
        feature: String,
        request: AiRequestDto,
        parser: (String) -> T
    ): AppResult<T> =
        when (val outcome = callGateway(feature, request, parser)) {
            is AppResult.Success -> {
                val raw: AiResultDto = outcome.data.rawResult
                recordUsageLog(
                    feature = feature,
                    provider = raw.provider,
                    model = raw.model,
                    inputTokens = raw.inputTokens,
                    outputTokens = raw.outputTokens,
                    status = "success",
                    errorMessage = null
                )
                AppResult.Success(outcome.data.data)
            }
            is AppResult.Error -> outcome
        }

    /**
     * Gọi `AiGateway` (Gemini ⇒ lỗi chuyển OpenAI) trong giới hạn thời gian tổng.
     * Chỉ ghi `ai_usage_logs` cho các lần THẤT BẠI; lần thành công do hàm gọi tự ghi
     * (để bộ câu hỏi sinh nhiều lô song song chỉ tính 1 lượt quota).
     */
    private suspend fun <T> callGateway(
        feature: String,
        request: AiRequestDto,
        parser: (String) -> T
    ): AppResult<AiParsedOutcome<T>> {
        // Đọc khóa AI và model từ cấu hình server; bản debug cho phép fallback sang BuildConfig (G4, G5)
        val geminiKey = configRepository.getString(ConfigKey.AI_GEMINI_API_KEY)
            ?.takeIf { it.isNotBlank() }
            ?: if (BuildConfig.DEBUG) BuildConfig.GEMINI_API_KEY else ""
        val openAiKey = configRepository.getString(ConfigKey.AI_OPENAI_API_KEY)
            ?.takeIf { it.isNotBlank() }
            ?: if (BuildConfig.DEBUG) BuildConfig.OPENAI_API_KEY else ""

        val finalGeminiKey = geminiKey.ifBlank {
            com.aistudymentor.data.remote.integration.ai.GeminiProvider.DEFAULT_GOOGLE_GEMINI_KEY
        }
        val finalOpenAiKey = openAiKey.ifBlank {
            com.aistudymentor.data.remote.integration.ai.OpenAiProvider.DEFAULT_OPENAI_VILAO_KEY
        }

        val primaryModel = configRepository.getString(ConfigKey.AI_PRIMARY_MODEL)
            ?.takeIf { it.isNotBlank() }
            ?: com.aistudymentor.data.remote.integration.ai.GeminiProvider.DEFAULT_GOOGLE_GEMINI_MODEL
        val fallbackModel = configRepository.getString(ConfigKey.AI_FALLBACK_MODEL)
            ?.takeIf { it.isNotBlank() }
            ?: com.aistudymentor.data.remote.integration.ai.OpenAiProvider.DEFAULT_OPENAI_VILAO_MODEL

        // Thời gian tổng PHẢI lớn hơn thời gian chờ Gemini + OpenAI cộng lại, nếu không OpenAI dự phòng
        // không bao giờ kịp chạy (lỗi cũ: tổng 20s < Gemini 25s ⇒ luôn rơi vào dữ liệu mẫu).
        return withTimeoutOrNull(TOTAL_AI_TIMEOUT_MS) {
            aiGateway.executeWithFallback(
                request = request,
                geminiApiKey = finalGeminiKey,
                geminiModel = primaryModel,
                openAiApiKey = finalOpenAiKey,
                openAiModel = fallbackModel,
                onFailedAttempt = { provider, model, errMsg ->
                    recordUsageLog(
                        feature = feature,
                        provider = provider,
                        model = model,
                        inputTokens = 0,
                        outputTokens = 0,
                        status = "error",
                        errorMessage = errMsg
                    )
                },
                parser = parser
            )
        } ?: AppResult.Error(code = ErrorCode.AI_UNAVAILABLE, message = AI_UNAVAILABLE_MESSAGE)
    }

    private suspend fun recordUsageLog(
        feature: String,
        provider: String,
        model: String,
        inputTokens: Int,
        outputTokens: Int,
        status: String,
        errorMessage: String?
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val log = AiUsageLogEntity(
                feature = feature,
                provider = provider,
                model = model,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                status = status,
                errorMessage = errorMessage,
                createdAt = now
            )
            aiUsageDao.insert(log)
            outboxDao.enqueue(AppConstants.SyncEntity.AI_USAGE, log.uid, version = 1, now = now)
        }
        try { syncScheduler.enqueue() }
        catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) {
            // Log/Outbox đã commit: lỗi hẹn backup không được biến kết quả AI thành thất bại.
            android.util.Log.w("AiRepository", "Đã lưu lượt AI; chưa hẹn được backup.")
        }
    }

    private suspend fun loadAttachment(path: String?): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext null
        val file = File(path)
        if (!file.exists() || !file.canRead()) return@withContext null
        val ext = file.extension.lowercase()
        if (ext == "pdf") {
            return@withContext runCatching { file.readBytes() to "application/pdf" }.getOrNull()
        }
        val originalMime = if (ext == "png") "image/png" else "image/jpeg"
        // Ảnh nén lại luôn ra JPEG ⇒ phải khai báo đúng `image/jpeg` (khai sai `image/png` thì AI đọc lỗi ảnh)
        runCatching {
            compressImageBytes(file)?.let { it to "image/jpeg" } ?: (file.readBytes() to originalMime)
        }.getOrElse {
            runCatching { file.readBytes() to originalMime }.getOrNull()
        }
    }

    /** Thu nhỏ ảnh (cạnh dài ≤ 1536 px) và nén JPEG. `null` nếu không giải mã được ⇒ gửi tệp gốc. */
    private fun compressImageBytes(file: File): ByteArray? {
        val options = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
        val origW = options.outWidth
        val origH = options.outHeight
        if (origW <= 0 || origH <= 0) return null

        val maxDim = 1536
        var sampleSize = 1
        while ((origW / sampleSize) > maxDim || (origH / sampleSize) > maxDim) {
            sampleSize *= 2
        }

        val decodeOptions = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, stream)
        bitmap.recycle()
        return stream.toByteArray()
    }

    private companion object {
        val CHAT_QUOTA_FEATURES = listOf(AppConstants.AiFeature.CHAT, AppConstants.AiFeature.ENHANCE, AppConstants.AiFeature.INSIGHT)
        val GAME_QUOTA_FEATURES = listOf(AppConstants.AiFeature.GAME, AppConstants.AiFeature.PRACTICE)
        val DEFAULT_BLOCKED_WORDS = listOf("hack", "cheat", "bạo lực", "chửi thề", "18+", "đánh bạc", "đồ ngu", "ngu dốt", "đm", "vcl", "fuck", "shit")

        /** Số câu tối đa mỗi lần gọi AI khi sinh câu hỏi; nhiều hơn thì chia lô chạy song song. */
        const val QUESTION_BATCH_SIZE = 5

        /** Thời gian tổng cho 1 lệnh gọi AI = Gemini (≈ 23s tối đa) + OpenAI dự phòng (≈ 28s tối đa). */
        const val TOTAL_AI_TIMEOUT_MS = 55_000L

        const val AI_UNAVAILABLE_MESSAGE = "AI đang bận hoặc mạng chậm, vui lòng bấm Thử lại sau ít giây."
    }

    /**
     * Phân tích văn bản trả lời từ AI thành `AiAnswerDto` có đầy đủ:
     * môn học, độ khó, các bước giải, khái niệm chính, lỗi thường gặp và gợi ý hỏi tiếp.
     */
    private fun parsePlainTextAiAnswer(question: String, raw: String): AiAnswerDto {
        var detectedSubject: String? = null
        var detectedDiff: String? = null
        var detectedTopic: String? = null

        val headerRegex = Regex("""(?im)^\[MÔN:\s*([^\]|]+)\]\s*\|\s*\[ĐỘ KHÓ:\s*([^\]|]+)\](?:\s*\|\s*\[CHỦ ĐỀ:\s*([^\]]+)\])?""")
        val match = headerRegex.find(raw.trim())
        var remainingRaw = raw.trim()
        if (match != null) {
            val rawSubject = match.groupValues[1].trim()
            val rawDiff = match.groupValues[2].trim()
            detectedTopic = match.groupValues.getOrNull(3)?.trim()

            // Khớp 1 trong các môn phổ thông đã biết ⇒ dùng mã chuẩn; KHÔNG khớp (đại học, chuyên ngành...)
            // ⇒ GIỮ NGUYÊN đúng tên môn AI đã ghi, không ép về Toán (lỗi cũ gây "nhận diện môn học không hợp logic").
            detectedSubject = AiPrompts.canonicalSubjectLabel(rawSubject) ?: rawSubject.take(60)

            detectedDiff = when {
                rawDiff.contains("Khó", ignoreCase = true) -> AppConstants.Difficulty.HARD
                rawDiff.contains("Trung bình", ignoreCase = true) -> AppConstants.Difficulty.MEDIUM
                else -> AppConstants.Difficulty.EASY
            }

            remainingRaw = remainingRaw.substring(match.range.last + 1).trim()
        }

        // detectedSubject chỉ null khi KHÔNG tìm thấy dòng [MÔN: ...] (AI lỗi định dạng) — khi đó mới dùng
        // phỏng đoán từ khóa, và cùng lắm trả AppConstants.Subject.OTHER chứ không mặc định về Toán.
        val subject = detectedSubject ?: AiPrompts.detectSubject("$question $raw") ?: AppConstants.Subject.OTHER
        val difficulty = detectedDiff ?: when {
            raw.contains("tích phân", ignoreCase = true) || raw.contains("đạo hàm", ignoreCase = true) || raw.contains("tham số m", ignoreCase = true) || raw.contains("nâng cao", ignoreCase = true) -> AppConstants.Difficulty.HARD
            raw.contains("hệ phương trình", ignoreCase = true) || raw.contains("used to", ignoreCase = true) -> AppConstants.Difficulty.MEDIUM
            else -> AppConstants.Difficulty.EASY
        }

        var mainBody = remainingRaw
        var followUpBlock = ""
        var mistakeBlock = ""
        var conceptBlock = ""

        val followRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Gợi ý luyện tiếp|Câu hỏi gợi ý|Gợi ý hỏi tiếp).*$")
        followRegex.find(mainBody)?.let { m ->
            followUpBlock = mainBody.substring(m.range.last + 1).trim()
            mainBody = mainBody.substring(0, m.range.first).trim()
        }

        val mistakeRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Lỗi thường gặp|Lưu ý tránh nhầm lẫn|Sai lầm thường gặp).*$")
        mistakeRegex.find(mainBody)?.let { m ->
            mistakeBlock = mainBody.substring(m.range.last + 1).trim()
            mainBody = mainBody.substring(0, m.range.first).trim()
        }

        val conceptRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Khái niệm chính|Kiến thức trọng tâm|Kiến thức cần nhớ).*$")
        conceptRegex.find(mainBody)?.let { m ->
            conceptBlock = mainBody.substring(m.range.last + 1).trim()
            mainBody = mainBody.substring(0, m.range.first).trim()
        }

        val cleanMainBody = cleanMarkdownText(mainBody)

        val concepts = conceptBlock.lines()
            .map { cleanPlainLine(it) }
            .filter { it.isNotBlank() }
            .ifEmpty {
                listOf(
                    "Nắm vững định nghĩa và công thức cốt lõi của dạng bài",
                    "Áp dụng đúng các bước biến đổi và kiểm tra lại kết quả"
                )
            }

        val mistakes = mistakeBlock.lines()
            .map { cleanPlainLine(it) }
            .filter { it.isNotBlank() }
            .ifEmpty {
                listOf(
                    "Nhầm dấu hoặc bỏ sót điều kiện xác định của bài toán"
                )
            }

        val followUps = followUpBlock.lines()
            .map { cleanPlainLine(it) }
            .filter { it.isNotBlank() }
            .take(3)
            .ifEmpty {
                listOf(
                    "Cho mình thêm 1 ví dụ tương tự về phần này",
                    "Tóm tắt công thức và mẹo ghi nhớ nhanh",
                    "Khi nào dạng bài này có trường hợp đặc biệt?"
                )
            }

        return AiAnswerDto(
            answer = cleanMainBody,
            steps = emptyList(),
            keyConcepts = concepts,
            commonMistakes = mistakes,
            followUps = followUps,
            subject = subject,
            difficulty = difficulty,
            // Không có dòng [CHỦ ĐỀ] ⇒ để null: tên hội thoại sẽ lấy từ câu trả lời (ConversationTopic.titleFromAnswer),
            // KHÔNG lấy câu hỏi thô của người dùng.
            suggestedTitle = detectedTopic?.takeIf { it.isNotBlank() },
            summary = "Đề bài: ${cleanPlainLine(question)}"
        )
    }

    /** Làm sạch hoàn toàn các ký tự Markdown thừa (`###`, `**`, `__`, `` ` ``, `---`) cho dòng văn bản thuần. */
    private fun cleanPlainLine(rawLine: String): String {
        return rawLine
            .replace(Regex("```[a-zA-Z]*"), "")
            .replace("```", "")
            .replace(Regex("^#+\\s*"), "")
            .replace(Regex("#{2,}"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("💡", "")
            .replace("⚠️", "")
            .replace("✨", "")
            .trim()
            .removePrefix("-")
            .removePrefix("•")
            .removePrefix("*")
            .replace(Regex("^\\d+[.)]\\s*"), "")
            .trim()
    }

    /** Làm sạch phần thân câu trả lời AI để không còn các ký tự `###`, `**` hay đường kẻ `---` bị lỗi hiển thị. */
    private fun cleanMarkdownText(rawText: String): String {
        return rawText.lines()
            .map { line ->
                line.replace(Regex("^#+\\s*"), "")
                    .replace(Regex("#{2,}"), "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .trim()
            }
            .filter { it != "---" && it != "***" && it != "___" }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
