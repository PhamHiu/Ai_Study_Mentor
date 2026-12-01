package com.aistudymentor.data.repository

import android.util.Log
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.AnsweredQuestionRow
import com.aistudymentor.data.local.dao.ConversationDao
import com.aistudymentor.data.local.dao.GameDao
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiPrompts
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.AttachmentSignature
import com.aistudymentor.utils.ConversationTopic
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Clock
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * [Bước 5 — RepositoryImpl] Thực thi [IChatRepository] (06, Mục 5.1, 6.1, 9.2; Chủ: B).
 *
 * Tuân thủ nghiêm ngặt luật A3, A4:
 * - Ghi Room + `outboxDao.enqueue(...)` trong cùng 1 transaction `db.withTransaction`.
 * - Gọi `enqueueAfterCommit()` sau khi ghi xong.
 * - Tuyệt đối không dùng `OnConflictStrategy.REPLACE` trên `conversations` (tránh CASCADE xóa `messages`).
 */
@Singleton
class ChatRepositoryImpl internal constructor(
    private val context: Context,
    private val db: AppDatabase,
    private val conversationDao: ConversationDao,
    private val gamificationDao: GamificationDao,
    private val profileDao: ProfileDao,
    private val gameDao: GameDao,
    private val outboxDao: OutboxDao,
    private val clock: Clock,
    private val scheduleSync: () -> Unit
) : IChatRepository {
    @Inject constructor(
        @ApplicationContext context: Context, db: AppDatabase, conversationDao: ConversationDao,
        gamificationDao: GamificationDao, profileDao: ProfileDao, gameDao: GameDao,
        outboxDao: OutboxDao, syncScheduler: SyncScheduler
    ) : this(context, db, conversationDao, gamificationDao, profileDao, gameDao, outboxDao,
        Clock.systemUTC(), syncScheduler::enqueue)

    private val xpTransactions = GamificationTransactions(db, gamificationDao, profileDao, db.configDao(), outboxDao)
    private class ChatWriteFailure(val failure: AppResult.Error) : RuntimeException(failure.message)

    private fun enqueueAfterCommit() {
        try { scheduleSync() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w("Chat", "Dữ liệu đã lưu, chưa hẹn được backup", e) }
    }


    override fun observeConversations(): Flow<List<ConversationEntity>> =
        conversationDao.observeConversations()

    override fun observeConversation(conversationLocalId: Long): Flow<ConversationEntity?> =
        conversationDao.observeConversation(conversationLocalId)

    override suspend fun getConversation(conversationLocalId: Long): ConversationEntity? =
        conversationDao.getConversation(conversationLocalId)

    override suspend fun getRecentTitles(limit: Int): List<String> = conversationDao.getRecentTitles(limit)

    override suspend fun getSummary(conversationLocalId: Long): String? =
        conversationDao.getSummary(conversationLocalId)?.summary?.let { unpackSummaryText(it) }

    override fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>> =
        conversationDao.observeMessages(conversationLocalId)

    override suspend fun getMessage(messageLocalId: Long): MessageEntity? =
        conversationDao.getMessage(messageLocalId)

    override suspend fun countMessages(conversationLocalId: Long): Int =
        conversationDao.countMessages(conversationLocalId)

    override suspend fun getPendingUserMessages(): List<MessageEntity> =
        conversationDao.getPendingUserMessages()

    override suspend fun resetStuckProcessingMessages() {
        // Chỉ đặt lại câu ĐÃ treo lâu hơn thời gian tối đa của 1 lệnh gọi AI. Trước đây đặt lại mọi câu PROCESSING ⇒ khi
        // Gemini lỗi 1 lần (ghi log + hẹn đồng bộ), SyncWorker chạy ngay, đặt lại câu ĐANG được xử lý rồi gọi AI lần 2
        // song song: câu hỏi báo "Chưa gửi được" dù AI đã trả lời.
        conversationDao.resetStuckProcessingMessages(System.currentTimeMillis() - STUCK_PROCESSING_AFTER_MS)
    }

    override suspend fun saveAttachment(sourceUriString: String): AppResult<AttachedFileInfo> =
        withContext(Dispatchers.IO) {
            try {
                if (sourceUriString.isBlank()) {
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.VALIDATION,
                        "Đường dẫn tệp đính kèm không hợp lệ."
                    )
                }

                // Trường hợp truyền đường dẫn file cục bộ trực tiếp
                val directFile = File(sourceUriString)
                if (directFile.exists() && directFile.isFile) {
                    val size = directFile.length()
                    if (size <= 0L) {
                        return@withContext AppResult.Error(
                            AppConstants.ErrorCode.VALIDATION,
                            "Tệp đính kèm rỗng."
                        )
                    }
                    if (size > AppConstants.Upload.MAX_BYTES) {
                        return@withContext fileTooLarge(directFile.name, size)
                    }
                    val mime = resolveMimeFromName(directFile.name)
                    if (mime !in AppConstants.Upload.ALLOWED_MIME) {
                        return@withContext AppResult.Error(
                            AppConstants.ErrorCode.VALIDATION,
                            "Chỉ hỗ trợ tệp ảnh JPG, PNG hoặc tài liệu PDF."
                        )
                    }
                    val destDir = File(context.filesDir, "attachments").apply { mkdirs() }
                    val ext = extensionForMime(mime)
                    val destFile = if (directFile.parentFile?.absolutePath == destDir.absolutePath) {
                        directFile
                    } else {
                        File(destDir, "${UUID.randomUUID()}.$ext").also { target ->
                            directFile.inputStream().use { input ->
                                FileOutputStream(target).use { output -> input.copyTo(output) }
                            }
                        }
                    }
                    return@withContext AppResult.Success(
                        AttachedFileInfo(
                            localPath = destFile.absolutePath,
                            displayName = directFile.name,
                            sizeBytes = destFile.length(),
                            mimeType = mime
                        )
                    )
                }

                val uri = Uri.parse(sourceUriString)
                val resolver = context.contentResolver

                var displayName = "attachment"
                var declaredSize = -1L
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                                displayName = cursor.getString(nameIdx)
                            }
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                declaredSize = cursor.getLong(sizeIdx)
                            }
                        }
                    }

                val rawMime = resolver.getType(uri)?.lowercase(Locale.ROOT)
                    ?: resolveMimeFromName(displayName)
                val normalizedMime = if (rawMime == "image/jpg") "image/jpeg" else rawMime
                if (normalizedMime !in AppConstants.Upload.ALLOWED_MIME) {
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.VALIDATION,
                        "Định dạng không hỗ trợ. Vui lòng chọn ảnh JPG, PNG hoặc PDF."
                    )
                }

                // Quá 5 MB (ảnh hay PDF) ⇒ từ chối và báo rõ dung lượng; KHÔNG nén ngầm ảnh lớn rồi nhận như trước.
                if (declaredSize < 0L) declaredSize = measureUriSize(uri)
                if (declaredSize > AppConstants.Upload.MAX_BYTES) {
                    return@withContext fileTooLarge(displayName, declaredSize)
                }

                // MIME chỉ đoán theo đuôi tệp ⇒ đối chiếu chữ ký đầu tệp để chặn tệp đổi đuôi (DEF-05)
                val header = ByteArray(AttachmentSignature.HEADER_BYTES)
                val headerLength = resolver.openInputStream(uri)?.use { it.read(header) } ?: -1
                if (headerLength <= 0 || !AttachmentSignature.matches(normalizedMime, header.copyOf(headerLength))) {
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.VALIDATION,
                        "Tệp \"$displayName\" không phải ảnh JPG, PNG hoặc PDF thật. Vui lòng chọn đúng tệp đề bài."
                    )
                }

                val ext = if (normalizedMime.startsWith("image/")) "jpg" else extensionForMime(normalizedMime)
                val destDir = File(context.filesDir, "attachments").apply { mkdirs() }
                val destFile = File(destDir, "${UUID.randomUUID()}.$ext")

                // Đối với ảnh (JPG, PNG): tự động tối ưu hóa và nén ảnh (hỗ trợ cả ảnh chụp camera dung lượng lớn > 5MB)
                if (normalizedMime.startsWith("image/")) {
                    val compressedOk = runCatching { compressImageUriToDest(uri, destFile) }.getOrDefault(false)
                    if (compressedOk && destFile.exists() && destFile.length() > 0) {
                        val finalName = if (displayName.contains('.')) displayName else "$displayName.$ext"
                        return@withContext AppResult.Success(
                            AttachedFileInfo(
                                localPath = destFile.absolutePath,
                                displayName = finalName,
                                sizeBytes = destFile.length(),
                                mimeType = "image/jpeg"
                            )
                        )
                    }
                }

                val inputStream = resolver.openInputStream(uri)
                    ?: return@withContext AppResult.Error(
                        AppConstants.ErrorCode.VALIDATION,
                        "Không thể đọc tệp đã chọn."
                    )

                var copiedBytes = 0L
                inputStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var read = input.read(buffer)
                        while (read >= 0) {
                            copiedBytes += read
                            if (copiedBytes > AppConstants.Upload.MAX_BYTES) {
                                output.close()
                                destFile.delete()
                                return@withContext fileTooLarge(displayName, copiedBytes)
                            }
                            output.write(buffer, 0, read)
                            read = input.read(buffer)
                        }
                    }
                }

                if (copiedBytes <= 0L) {
                    destFile.delete()
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.VALIDATION,
                        "Tệp đính kèm rỗng."
                    )
                }

                val finalName = if (displayName.contains('.')) displayName else "$displayName.$ext"
                AppResult.Success(
                    AttachedFileInfo(
                        localPath = destFile.absolutePath,
                        displayName = finalName,
                        sizeBytes = copiedBytes,
                        mimeType = normalizedMime
                    )
                )
            } catch (e: Exception) {
                AppResult.Error(
                    AppConstants.ErrorCode.VALIDATION,
                    e.message ?: "Không thể đính kèm tệp."
                )
            }
        }

    /** Báo tệp quá giới hạn kèm tên + dung lượng thật (mã `FILE_TOO_LARGE` để ChatViewModel hiện tiêu đề riêng). */
    private fun fileTooLarge(name: String, bytes: Long): AppResult.Error {
        val mb = String.format(Locale("vi"), "%.1f", bytes / 1_048_576.0)
        val limitMb = AppConstants.Upload.MAX_BYTES / 1_048_576L
        return AppResult.Error(
            ERROR_FILE_TOO_LARGE,
            "“${name.take(40)}” nặng $mb MB, vượt giới hạn $limitMb MB. Hãy chọn tệp nhỏ hơn hoặc chụp lại ở độ phân giải thấp hơn."
        )
    }

    /** Đếm byte thật khi hệ thống không báo `SIZE` (một số ứng dụng thư viện / camera). */
    private fun measureUriSize(uri: Uri): Long = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            var total = 0L
            val buf = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > AppConstants.Upload.MAX_BYTES) break   // đã vượt, khỏi đọc hết
            }
            total
        } ?: -1L
    }.getOrDefault(-1L)

    private fun compressImageUriToDest(uri: Uri, destFile: File): Boolean {
        val resolver = context.contentResolver
        val options = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        resolver.openInputStream(uri)?.use { input ->
            android.graphics.BitmapFactory.decodeStream(input, null, options)
        } ?: return false

        val origW = options.outWidth
        val origH = options.outHeight
        if (origW <= 0 || origH <= 0) return false

        val maxDim = 1600
        var sampleSize = 1
        while ((origW / sampleSize) > maxDim || (origH / sampleSize) > maxDim) {
            sampleSize *= 2
        }

        val decodeOptions = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val bitmap = resolver.openInputStream(uri)?.use { input ->
            android.graphics.BitmapFactory.decodeStream(input, null, decodeOptions)
        } ?: return false

        FileOutputStream(destFile).use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        }
        bitmap.recycle()
        return true
    }

    override suspend fun findDuplicateConversation(
        questionText: String,
        excludeConversationLocalId: Long?
    ): DuplicateConversationMatch? {
        val normalizedQuery = normalizeForComparison(questionText)
        if (normalizedQuery.length < 5) return null
        if (tokenizeForComparison(normalizedQuery).isEmpty()) return null

        val summaries = conversationDao.getAllSummaries()
        var bestMatch: DuplicateConversationMatch? = null
        var bestSimilarity = 0f

        for (summaryRow in summaries) {
            if (excludeConversationLocalId != null && summaryRow.conversationLocalId == excludeConversationLocalId) {
                continue
            }
            val conv = conversationDao.getConversation(summaryRow.conversationLocalId) ?: continue
            val cleanSummaryText = unpackSummaryText(summaryRow.summary)
            val firstQuestionLine = cleanSummaryText.lineSequence().firstOrNull()?.removePrefix("Đề bài:")?.trim().orEmpty()
                .ifBlank { conv.title.orEmpty() }

            // Duplicate Detector 0 token: chuẩn hóa nghiêm ngặt + chốt chặn số/toán tử/ý định + Dice trigram.
            val candidate = firstQuestionLine.ifBlank { cleanSummaryText }
            val verdict = com.aistudymentor.utils.DuplicateDetector.compare(questionText, candidate)
            val titleVerdict = com.aistudymentor.utils.DuplicateDetector.compare(questionText, conv.title.orEmpty())
            val best = if (titleVerdict.score > verdict.score) titleVerdict else verdict
            val effectiveSimilarity =
                if (com.aistudymentor.utils.DuplicateDetector.isSuggestable(best)) maxOf(best.score, SEMANTIC_SIMILARITY_THRESHOLD) else 0f

            if (effectiveSimilarity >= SEMANTIC_SIMILARITY_THRESHOLD && effectiveSimilarity > bestSimilarity) {
                val msgCount = conversationDao.countMessages(conv.localId)
                if (msgCount > 0) {
                    val hasBookmark = conv.isFavorite || conversationDao.hasBookmarkedMessage(conv.localId)
                    bestSimilarity = effectiveSimilarity
                    bestMatch = DuplicateConversationMatch(
                        conversation = conv,
                        messageCount = msgCount,
                        hasBookmark = hasBookmark,
                        similarityScore = effectiveSimilarity
                    )
                }
            }
        }
        return bestMatch
    }

    /** Vector câu hỏi cũ giữ trong bộ nhớ (không tính lại tối đa 300 vector mỗi lần hỏi). */
    private val questionVectorCache = java.util.concurrent.ConcurrentHashMap<String, FloatArray>()

    private fun cachedQuestionVector(question: String): FloatArray {
        if (questionVectorCache.size > 600) questionVectorCache.clear()
        return questionVectorCache.getOrPut(question) { embedQuestionVector(question) }
    }

    override suspend fun findSimilarAnswered(questionText: String): SimilarAnswered? {
        val normalizedQuery = normalizeForComparison(questionText)
        if (normalizedQuery.length < 5) return null
        val queryVector = embedQuestionVector(questionText)
        val queryFingerprint = numericFingerprint(questionText)

        var best: AnsweredQuestionRow? = null
        var bestSim = 0f
        for (row in conversationDao.getAnsweredQuestions(ANSWERED_SCAN_LIMIT)) {
            if (row.answerLocalId == null || isGuardMessage(row.question)) continue
            if (row.question == ATTACHMENT_ONLY_QUESTION) continue
            val sim = cosineSimilarity(queryVector, cachedQuestionVector(row.question))
            if (sim > bestSim) { bestSim = sim; best = row }
        }
        val row = best ?: return null
        if (bestSim < SIMILAR_CANDIDATE_MIN) return null

        val answerMsg = conversationDao.getMessage(row.answerLocalId ?: return null) ?: return null
        val parsed = parseStructuredAiMessage(answerMsg.content)
        if (parsed.stepsMarkdown.isBlank()) return null
        val conv = conversationDao.getConversation(row.conversationLocalId)

        val answer = AiAnswerDto(
            answer = parsed.stepsMarkdown,
            steps = emptyList(),
            keyConcepts = parsed.keyConcept.lines()
                .map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotBlank() },
            commonMistakes = parsed.commonMistake.lines()
                .map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotBlank() },
            followUps = parsed.followUps,
            subject = conv?.subject ?: parsed.subject,
            difficulty = parsed.difficulty,
            suggestedTitle = parsed.summary.removePrefix("Đề bài:").trim().ifBlank { conv?.title },
            summary = parsed.summary
        )
        return SimilarAnswered(
            question = row.question,
            conversationLocalId = row.conversationLocalId,
            answer = answer,
            similarity = bestSim,
            numbersMatch = queryFingerprint == numericFingerprint(row.question)
        )
    }

    override suspend fun findSemanticCachedAnswer(
        questionText: String,
        excludeConversationLocalId: Long?
    ): AiAnswerDto? {
        val match = findDuplicateConversation(
            questionText = questionText,
            excludeConversationLocalId = excludeConversationLocalId
        ) ?: return null
        if (match.similarityScore < SEMANTIC_SIMILARITY_THRESHOLD) return null

        // Tự trả lời bằng đáp án cũ CHỈ khi đề bài trùng khít (bỏ qua khoảng trắng / hoa thường / dấu).
        // Giống ≥ 85% là chưa đủ: "2x²-7x+3=0" và "2x²-7x+5=0" gần như giống hệt về chữ nhưng khác đáp án.
        val originalQuestion = unpackSummaryText(conversationDao.getSummary(match.conversation.localId)?.summary.orEmpty())
            .lineSequence().firstOrNull()?.removePrefix("Đề bài:")?.trim().orEmpty()
        if (compactForExactMatch(originalQuestion) != compactForExactMatch(questionText)) return null

        val cachedAiMsg = conversationDao.getLatestAiMessage(match.conversation.localId) ?: return null
        val parsed = parseStructuredAiMessage(cachedAiMsg.content)
        if (parsed.stepsMarkdown.isBlank()) return null

        return AiAnswerDto(
            answer = parsed.stepsMarkdown,
            steps = emptyList(),
            keyConcepts = parsed.keyConcept.lines()
                .map { it.trim().removePrefix("•").removePrefix("-").trim() }
                .filter { it.isNotBlank() },
            commonMistakes = parsed.commonMistake.lines()
                .map { it.trim().removePrefix("•").removePrefix("-").trim() }
                .filter { it.isNotBlank() },
            followUps = parsed.followUps,
            subject = match.conversation.subject ?: parsed.subject,
            difficulty = parsed.difficulty,
            suggestedTitle = match.conversation.title ?: questionText.take(48),
            summary = parsed.summary.ifBlank { "Đề bài: ${questionText.trim()}" }
        )
    }

    override suspend fun setDuplicateOf(conversationLocalId: Long, duplicateOfLocalId: Long?) {
        // `duplicate_of_local_id` chỉ có ở app (không đồng bộ ⇒ không Outbox, không đổi version). Đọc + ghi cả dòng
        // trong CÙNG transaction ⇒ không đè tên / row_version vừa được lệnh sửa khác ghi (P9).
        db.withTransaction {
            val conv = conversationDao.getConversation(conversationLocalId) ?: return@withTransaction
            conversationDao.updateConversation(conv.copy(duplicateOfLocalId = duplicateOfLocalId))
        }
    }

    /**
     * Xóa hội thoại nháp theo D5 (11, Mục 3.7): 1 transaction — đọc hội thoại ⇒ xóa Room (CASCADE tin nhắn)
     * ⇒ dấu xóa Outbox `conversation` (`row_version + 1`). Lúc gửi không còn bản ghi ⇒ gửi `deleted = true`
     * ⇒ server xóa mềm hội thoại + mọi tin nhắn ⇒ máy khác xóa theo. Dòng Outbox của tin nhắn giữ nguyên (cũng gửi xóa).
     */
    override suspend fun deleteDraftConversation(conversationLocalId: Long) {
        val deleted = db.withTransaction {
            val conv = conversationDao.getConversation(conversationLocalId) ?: return@withTransaction false
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.CONVERSATION,
                uid = conv.uid,
                version = conv.rowVersion + 1,   // D5: dấu xóa luôn +1
                now = clock.millis()
            )
            conversationDao.deleteConversation(conversationLocalId)
            true
        }
        if (deleted) enqueueAfterCommit()
    }

    override suspend fun saveQuestion(
        conversationLocalId: Long?,
        questionText: String,
        localAttachmentPath: String?
    ): AppResult<SavedQuestionResult> {
        val trimmedText = questionText.trim()
        if (trimmedText.isBlank() && localAttachmentPath.isNullOrBlank()) {
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "Vui lòng nhập câu hỏi hoặc đính kèm ảnh/PDF đề bài."
            )
        }

        val now = System.currentTimeMillis()
        val result = db.withTransaction {
            val existingConv = if (conversationLocalId != null && conversationLocalId > 0L) {
                conversationDao.getConversation(conversationLocalId)
            } else {
                null
            }

            val isNewConv = existingConv == null
            val convId: Long
            if (existingConv == null) {
                // Chủ đề / môn / tóm tắt CHỈ được ghi sau khi AI trả lời (saveAiAnswerAndRewardXp), dựa trên cả câu hỏi
                // lẫn câu trả lời — không lấy chữ người dùng gõ (có thể là câu bị chặn, hoặc chỉ là ảnh/tệp).
                // Trong lúc chờ AI dùng tên tạm.
                val newConv = ConversationEntity(
                    title = if (localAttachmentPath.isNullOrBlank()) ConversationTopic.TITLE_NEW else ConversationTopic.TITLE_ATTACHMENT,
                    subject = null,
                    isFavorite = false,
                    createdAt = now,
                    updatedAt = now,
                    rowVersion = 1
                )
                convId = conversationDao.insertConversation(newConv)
                outboxDao.enqueue(
                    entity = AppConstants.SyncEntity.CONVERSATION,
                    uid = newConv.uid,
                    version = 1,
                    now = now
                )
            } else {
                convId = existingConv.localId
                val nextVersion = outboxDao.nextVersion(AppConstants.SyncEntity.CONVERSATION, existingConv.uid, existingConv.rowVersion)   // D2
                val updatedConv = existingConv.copy(
                    updatedAt = now,
                    rowVersion = nextVersion
                )
                conversationDao.updateConversation(updatedConv)
                outboxDao.enqueue(
                    entity = AppConstants.SyncEntity.CONVERSATION,
                    uid = updatedConv.uid,
                    version = nextVersion,
                    now = now
                )
            }

            val displayContent = trimmedText.ifBlank { AiPrompts.ATTACHMENT_ONLY_QUESTION }
            val userMsg = MessageEntity(
                conversationLocalId = convId,
                sender = SENDER_USER,
                content = displayContent,
                imageUrl = null,
                bookmark = false,
                requestId = UUID.randomUUID().toString(),
                requestState = AppConstants.RequestState.RECEIVED,
                createdAt = now,
                rowVersion = 1,
                localAttachmentUri = localAttachmentPath
            )
            val msgId = conversationDao.insertMessage(userMsg)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.MESSAGE,
                uid = userMsg.uid,
                version = 1,
                now = now
            )

            SavedQuestionResult(
                conversationLocalId = convId,
                messageLocalId = msgId,
                isNewConversation = isNewConv
            )
        }

        return AppResult.Success(result)
    }

    override suspend fun updateRequestState(
        messageLocalId: Long,
        requestState: String,
        scheduleSync: Boolean
    ) {
        db.withTransaction {
            val current = conversationDao.getMessage(messageLocalId) ?: return@withTransaction
            // Kết quả đã commit không bị caller cũ đổi ngược về PROCESSING/FAILED.
            if (current.requestState != AppConstants.RequestState.COMPLETED ||
                requestState == AppConstants.RequestState.COMPLETED) {
                conversationDao.updateMessageRequestState(messageLocalId, requestState)
            }
        }
        if (scheduleSync) {
            enqueueAfterCommit()
        }
    }

    override suspend fun claimForProcessing(messageLocalId: Long): Boolean =
        conversationDao.claimForProcessing(messageLocalId) == 1

    override suspend fun saveAiAnswerAndRewardXp(
        userMessageLocalId: Long,
        aiAnswer: AiAnswerDto,
        rewardXp: Boolean
    ): AppResult<MessageEntity> = try {
        val savedAiMessage = db.withTransaction {
            val userMsg = conversationDao.getMessage(userMessageLocalId)
                ?: throw ChatWriteFailure(AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy câu hỏi gốc."))
            if (userMsg.sender != SENDER_USER) {
                throw ChatWriteFailure(AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Nguồn phải là câu hỏi của người dùng."))
            }
            // Cùng câu hỏi luôn có cùng UUID trả lời, kể cả hai caller xử lý đồng thời.
            val replyUid = UUID.nameUUIDFromBytes(
                ("aistudymentor:chat-answer:" + userMsg.uid).toByteArray(Charsets.UTF_8)
            ).toString()
            conversationDao.findMessageByUid(replyUid)?.let { return@withTransaction it }
            if (userMsg.requestState == AppConstants.RequestState.COMPLETED) {
                throw ChatWriteFailure(AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Câu hỏi đã có câu trả lời."))
            }
            val conv = conversationDao.getConversation(userMsg.conversationLocalId)
                ?: throw ChatWriteFailure(AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy hội thoại."))
            val now = clock.millis()
            val formattedContent = formatAiAnswerContent(aiAnswer)
            // 1. Đổi trạng thái câu hỏi user sang COMPLETED
            conversationDao.updateMessageRequestState(
                localId = userMsg.localId,
                state = AppConstants.RequestState.COMPLETED
            )

            // 2. Lưu tin nhắn trả lời của AI + xếp hàng outbox MESSAGE
            val aiMsg = MessageEntity(
                uid = replyUid,
                conversationLocalId = conv.localId,
                sender = SENDER_AI,
                content = formattedContent,
                bookmark = false,
                createdAt = now,
                rowVersion = 1
            )
            val aiLocalId = conversationDao.insertMessage(aiMsg)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.MESSAGE,
                uid = aiMsg.uid,
                version = 1,
                now = now
            )

            // 3. Cập nhật conversations (subject, title, updated_at, row_version + 1) + outbox CONVERSATION
            // aiAnswer.subject là nhãn tự do AI trả về (có thể là môn đại học/chuyên ngành, không chỉ 11
            // môn phổ thông) — normalizeSubjectLabel chỉ chuẩn hóa khi khớp, còn lại giữ nguyên, không ép về Toán.
            // Câu chào hỏi / cảm ơn trả lời tại máy giữa một hội thoại đang học ⇒ giữ nguyên môn, tên và tóm tắt cũ
            // (không để "cảm ơn" biến hội thoại "Phương trình bậc hai" thành "Trò chuyện", môn OTHER).
            val keepTopic = aiAnswer.suggestedTitle == ConversationTopic.TITLE_CHITCHAT &&
                conversationDao.countMessages(conv.localId) > 2
            val candidateSubject = if (keepTopic) "" else normalizeSubjectLabel(aiAnswer.subject)
            val resolvedSubject = candidateSubject.ifBlank { conv.subject ?: AiPrompts.detectSubject(userMsg.content) }
            // Tên hội thoại: chỉ do AI đặt dựa trên câu hỏi + câu trả lời (dòng [CHỦ ĐỀ]); đổi khi chuyển môn / chủ đề
            // khác hẳn; tên người dùng đã tự sửa (cờ khoá trong summary) thì không bao giờ bị ghi đè.
            val rawSummaryBefore = conversationDao.getSummary(conv.localId)?.summary.orEmpty()
            val titleLocked = ConversationTopic.isTitleLocked(rawSummaryBefore)
            val newTopic = if (keepTopic) null else ConversationTopic.titleFromAnswer(aiAnswer.suggestedTitle, aiAnswer.answer)
            val topicSimilarity = if (newTopic != null && !ConversationTopic.isPlaceholderTitle(conv.title)) {
                cosineSimilarity(embedQuestionVector(newTopic), embedQuestionVector(conv.title.orEmpty()))
            } else {
                null
            }
            val resolvedTitle = if (newTopic != null &&
                ConversationTopic.shouldReplaceTitle(
                    conv.title, titleLocked, topicSimilarity, conv.subject, resolvedSubject,
                    turns = conversationDao.countMessages(conv.localId) / 2
                )
            ) {
                newTopic
            } else {
                conv.title
            }
            val nextConvVersion = outboxDao.nextVersion(AppConstants.SyncEntity.CONVERSATION, conv.uid, conv.rowVersion)   // D2
            val updatedConv = conv.copy(
                title = resolvedTitle,
                subject = resolvedSubject,
                updatedAt = now,
                rowVersion = nextConvVersion
            )
            conversationDao.updateConversation(updatedConv)

            // 4. Cập nhật conversation_summary (luôn giữ đề bài gốc + vector 256 chiều + tóm tắt mới nhất)
            val currentSummary = unpackSummaryText(rawSummaryBefore)
            // Chỉ gửi ảnh/tệp (không kèm chữ): "đề bài gốc" lấy từ chủ đề AI nhận ra, không phải câu mặc định của app.
            val questionForSummary = if (userMsg.content == ATTACHMENT_ONLY_QUESTION) newTopic ?: userMsg.content else userMsg.content
            val mergedSummary = buildMergedSummary(
                existingSummary = currentSummary,
                questionText = questionForSummary,
                aiSummary = aiAnswer.summary ?: aiAnswer.answer
            )
            val firstQuestionForVector = currentSummary.lineSequence().firstOrNull()?.removePrefix("Đề bài:")?.trim()
                ?.takeIf { it.isNotBlank() } ?: questionForSummary
            if (!keepTopic) {
                conversationDao.upsertSummary(
                    ConversationSummaryEntity(
                        conversationLocalId = conv.localId,
                        // Mang theo cờ khoá tên (nếu có) — ghi lại summary không được làm mất dấu này
                        summary = ConversationTopic.withTitleLock(packSummaryWithVector(mergedSummary, firstQuestionForVector), titleLocked),
                        updatedAt = now
                    )
                )
            }
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.CONVERSATION,
                uid = updatedConv.uid,
                version = nextConvVersion,
                now = now
            )

            if (rewardXp) {
                // Cùng lõi với addXp/settleAttemptXp của D; lỗi XP rollback cả câu trả lời.
                when (val xp = xpTransactions.grant(AppConstants.XpSourceType.CHAT, aiMsg.uid, AppConstants.Xp.CHAT, now)) {
                    is AppResult.Error -> throw ChatWriteFailure(xp)
                    is AppResult.Success -> Unit
                }
            }
            aiMsg.copy(localId = aiLocalId)
        }
        enqueueAfterCommit()
        AppResult.Success(savedAiMessage)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ChatWriteFailure) {
        e.failure
    } catch (e: Exception) {
        Log.e("Chat", "Không thể lưu câu trả lời và XP", e)
        AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không thể lưu câu trả lời. Vui lòng thử lại.")
    }

    override suspend fun saveImprovedAnswer(
        aiMessageLocalId: Long,
        improvedMarkdown: String,
        appendAsExtra: Boolean
    ): AppResult<MessageEntity> {
        val existingMsg = conversationDao.getMessage(aiMessageLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy câu trả lời cần cải thiện.")

        val now = System.currentTimeMillis()
        val parsedOld = parseStructuredAiMessage(existingMsg.content)
        // "Giải thích thêm": giữ nguyên lời giải gốc, phần mới vào mục riêng · "Ngắn gọn hơn": thay lời giải, bỏ phần thêm cũ
        val mergedContent = formatAiAnswerContent(
            AiAnswerDto(
                // Giảng thêm: giữ nguyên lời giải kèm ảnh đúng chỗ · Rút gọn: lời giải mới, ảnh cũ xếp cuối bài.
                answer = if (appendAsExtra) parsedOld.richSteps else
                    (listOf(improvedMarkdown.trim()) + com.aistudymentor.utils.PhotoTag.resolvedTags(parsedOld.richSteps))
                        .joinToString("\n\n"),
                subject = parsedOld.subject,
                difficulty = parsedOld.difficulty,
                steps = emptyList(),
                keyConcepts = if (parsedOld.keyConcept.isNotBlank()) listOf(parsedOld.keyConcept) else emptyList(),
                commonMistakes = if (parsedOld.commonMistake.isNotBlank()) listOf(parsedOld.commonMistake) else emptyList(),
                followUps = parsedOld.followUps,
                summary = parsedOld.summary,
                // Giảng thêm 1 bước vẫn giữ lộ dần; "Ngắn gọn hơn" thay cả lời giải ⇒ hiện thường.
                stepMode = appendAsExtra && parsedOld.stepMode
            ),
            extraExplain = if (appendAsExtra) improvedMarkdown.trim() else null
        )

        val updatedMsg = db.withTransaction {
            // P9: đọc lại trong transaction ⇒ không ghi đè thay đổi khác (vd bookmark) bằng bản đọc ngoài
            val current = conversationDao.getMessage(aiMessageLocalId) ?: existingMsg
            val nextVersion = outboxDao.nextVersion(AppConstants.SyncEntity.MESSAGE, current.uid, current.rowVersion)   // D2
            val msg = current.copy(
                content = mergedContent,
                rowVersion = nextVersion
            )
            conversationDao.updateMessage(msg)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.MESSAGE,
                uid = msg.uid,
                version = nextVersion,
                now = now
            )
            msg
        }

        enqueueAfterCommit()
        return AppResult.Success(updatedMsg)
    }

    override suspend fun toggleMessageBookmark(messageLocalId: Long): AppResult<Boolean> {
        val now = System.currentTimeMillis()
        // P9: đọc + đảo + ghi trong CÙNG transaction ⇒ bấm nhanh nhiều lần không mất lần nào
        val newBookmarkState = db.withTransaction {
            val msg = conversationDao.getMessage(messageLocalId) ?: return@withTransaction null
            val nextVersion = outboxDao.nextVersion(AppConstants.SyncEntity.MESSAGE, msg.uid, msg.rowVersion)   // D2
            val updated = msg.copy(
                bookmark = !msg.bookmark,
                rowVersion = nextVersion
            )
            conversationDao.updateMessage(updated)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.MESSAGE,
                uid = updated.uid,
                version = nextVersion,
                now = now
            )
            updated.bookmark
        } ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy tin nhắn.")

        enqueueAfterCommit()
        return AppResult.Success(newBookmarkState)
    }

    override suspend fun toggleConversationFavorite(conversationLocalId: Long): AppResult<Boolean> {
        val now = System.currentTimeMillis()
        // P9: đọc + đảo + ghi trong CÙNG transaction
        val newFavorite = db.withTransaction {
            val conv = conversationDao.getConversation(conversationLocalId) ?: return@withTransaction null
            val nextVersion = outboxDao.nextVersion(AppConstants.SyncEntity.CONVERSATION, conv.uid, conv.rowVersion)   // D2
            val updated = conv.copy(
                isFavorite = !conv.isFavorite,
                updatedAt = now,
                rowVersion = nextVersion
            )
            conversationDao.updateConversation(updated)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.CONVERSATION,
                uid = updated.uid,
                version = nextVersion,
                now = now
            )
            updated.isFavorite
        } ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy hội thoại.")

        enqueueAfterCommit()
        return AppResult.Success(newFavorite)
    }

    override suspend fun renameConversation(conversationLocalId: Long, newTitle: String): AppResult<String> {
        val title = ConversationTopic.normalizeUserTitle(newTitle)
            ?: return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Tên chủ đề không được để trống.")
        val now = System.currentTimeMillis()
        // P9: đọc bản ghi trong CÙNG transaction với lệnh ghi
        val renamed = db.withTransaction {
            val conv = conversationDao.getConversation(conversationLocalId) ?: return@withTransaction false
            val nextVersion = outboxDao.nextVersion(AppConstants.SyncEntity.CONVERSATION, conv.uid, conv.rowVersion)   // D2
            val updated = conv.copy(title = title, updatedAt = now, rowVersion = nextVersion)
            conversationDao.updateConversation(updated)
            // Khoá tên: cờ nằm ở đầu summary (không đổi bảng Room) ⇒ AI không bao giờ ghi đè tên người dùng đã sửa
            val oldSummary = conversationDao.getSummary(conv.localId)
            conversationDao.upsertSummary(
                ConversationSummaryEntity(
                    conversationLocalId = conv.localId,
                    summary = ConversationTopic.withTitleLock(oldSummary?.summary.orEmpty(), locked = true),
                    updatedAt = now
                )
            )
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.CONVERSATION,
                uid = updated.uid,
                version = nextVersion,
                now = now
            )
            true
        }
        if (!renamed) return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy hội thoại.")

        enqueueAfterCommit()
        return AppResult.Success(title)
    }

    override suspend fun savePracticeFromChat(
        conversationLocalId: Long,
        topic: String,
        difficulty: String,
        questions: List<AiQuestionDto>
    ): AppResult<Long> {
        if (questions.isEmpty()) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Không có câu hỏi luyện tập để lưu.")
        }

        val now = System.currentTimeMillis()
        val selectedDiffList = difficulty.split(",")
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter {
                it in listOf(
                    AppConstants.Difficulty.EASY,
                    AppConstants.Difficulty.MEDIUM,
                    AppConstants.Difficulty.HARD
                )
            }
        val normalizedDifficulty = when {
            selectedDiffList.size > 1 -> AppConstants.Difficulty.MIXED
            selectedDiffList.size == 1 -> selectedDiffList.first()
            difficulty.equals(AppConstants.Difficulty.MIXED, ignoreCase = true) -> AppConstants.Difficulty.MIXED
            else -> AppConstants.Difficulty.MEDIUM
        }

        val quizLocalId = db.withTransaction {
            val game = GameEntity(
                conversationLocalId = conversationLocalId.takeIf { it > 0L },
                gameMode = AppConstants.GameMode.PRACTICE,
                topic = topic.ifBlank { "Luyện tập từ hội thoại" },
                createdAt = now
            )
            val gameId = gameDao.insertGame(game)

            val questionEntities = questions.mapIndexed { index, q ->
                val fallbackDiff = if (selectedDiffList.isNotEmpty()) {
                    selectedDiffList[index % selectedDiffList.size]
                } else {
                    AppConstants.Difficulty.MEDIUM
                }
                val qDiff = when (q.difficulty.uppercase(Locale.ROOT)) {
                    AppConstants.Difficulty.EASY,
                    AppConstants.Difficulty.MEDIUM,
                    AppConstants.Difficulty.HARD -> {
                        val candidate = q.difficulty.uppercase(Locale.ROOT)
                        if (selectedDiffList.isNotEmpty() && candidate !in selectedDiffList) fallbackDiff else candidate
                    }
                    else -> fallbackDiff
                }
                val pts = when (qDiff) {
                    AppConstants.Difficulty.HARD -> 30.0
                    AppConstants.Difficulty.MEDIUM -> 20.0
                    else -> 10.0
                }
                QuestionEntity(
                    quizLocalId = 0L, // sẽ gán sau khi insertQuiz
                    questionText = q.questionText,
                    questionType = q.questionType.ifBlank { AppConstants.QuestionType.MULTIPLE_CHOICE },
                    optionA = q.options.getOrNull(0),
                    optionB = q.options.getOrNull(1),
                    optionC = q.options.getOrNull(2),
                    optionD = q.options.getOrNull(3),
                    correctAnswer = q.correctAnswer,
                    acceptedAnswers = q.acceptedAnswers,
                    explanation = q.explanation,
                    difficultyQuestions = qDiff,
                    points = pts,
                    position = index + 1
                )
            }

            val totalPoints = questionEntities.sumOf { it.points }
            val xpReward = questions.size * AppConstants.Xp.PRACTICE_PER_CORRECT

            val quiz = QuizEntity(
                gameLocalId = gameId,
                title = "Luyện tập: ${topic.ifBlank { "Bài tập tương tự" }}",
                totalPoints = totalPoints,
                timeLimitMinutes = null,
                difficultyQuizzes = normalizedDifficulty,
                xpReward = xpReward,
                createdAt = now
            )
            val createdQuizId = gameDao.insertQuiz(quiz)
            gameDao.insertQuestions(questionEntities.map { it.copy(quizLocalId = createdQuizId) })

            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.GAME,
                uid = game.uid,
                version = 1,
                now = now
            )
            createdQuizId
        }

        enqueueAfterCommit()
        return AppResult.Success(quizLocalId)
    }

    override suspend fun getPracticeQuestions(quizLocalId: Long): List<QuestionEntity> =
        if (quizLocalId > 0L) gameDao.getQuestions(quizLocalId) else emptyList()

    override suspend fun getStudentDisplayName(): String {
        val name = profileDao.get()?.displayName?.trim()
        return if (!name.isNullOrBlank()) name else "Minh Anh"
    }

    override fun triggerManualSync() {
        enqueueAfterCommit()
    }

    override suspend fun saveDifficultQuestionToBookmark(
        conversationLocalId: Long?,
        questionText: String,
        correctAnswer: String,
        explanation: String
    ): AppResult<Long> {
        val now = System.currentTimeMillis()
        val formattedAiContent = formatAiAnswerContent(
            AiAnswerDto(
                answer = "**Câu hỏi luyện tập:** $questionText\n\n**Đáp án đúng:** $correctAnswer\n\n**Cách giải chi tiết:**\n$explanation",
                // Đoán theo nội dung câu hỏi thay vì mặc định Toán — câu hỏi khó có thể thuộc bất kỳ môn nào.
                subject = AiPrompts.detectSubject(questionText) ?: AppConstants.Subject.OTHER,
                difficulty = AppConstants.Difficulty.MEDIUM,
                steps = emptyList(),
                keyConcepts = listOf("Đáp án đúng: $correctAnswer"),
                commonMistakes = emptyList(),
                summary = "Ôn tập câu hỏi khó: ${questionText.take(60)}"
            )
        )

        val msgId = db.withTransaction {
            val existingConv = if (conversationLocalId != null && conversationLocalId > 0L) {
                conversationDao.getConversation(conversationLocalId)
            } else {
                conversationDao.getAllSummaries().firstOrNull()?.let {
                    conversationDao.getConversation(it.conversationLocalId)
                }
            }

            val convId = if (existingConv != null) {
                existingConv.localId
            } else {
                val newConv = ConversationEntity(
                    title = "Bộ ôn tập câu hỏi khó",
                    subject = AiPrompts.detectSubject(questionText) ?: AppConstants.Subject.OTHER,
                    isFavorite = true,
                    createdAt = now,
                    updatedAt = now,
                    rowVersion = 1
                )
                val id = conversationDao.insertConversation(newConv)
                outboxDao.enqueue(
                    entity = AppConstants.SyncEntity.CONVERSATION,
                    uid = newConv.uid,
                    version = 1,
                    now = now
                )
                id
            }

            val bookmarkedMsg = MessageEntity(
                conversationLocalId = convId,
                sender = SENDER_AI,
                content = formattedAiContent,
                bookmark = true,
                createdAt = now,
                rowVersion = 1
            )
            val createdId = conversationDao.insertMessage(bookmarkedMsg)
            outboxDao.enqueue(
                entity = AppConstants.SyncEntity.MESSAGE,
                uid = bookmarkedMsg.uid,
                version = 1,
                now = now
            )
            createdId
        }
        enqueueAfterCommit()
        return AppResult.Success(msgId)
    }

    override suspend fun saveGuardMessage(
        conversationLocalId: Long?,
        encodedContent: String
    ): Long {
        val now = System.currentTimeMillis()
        return db.withTransaction {
            val existingConv = if (conversationLocalId != null && conversationLocalId > 0L) {
                conversationDao.getConversation(conversationLocalId)
            } else {
                null
            }

            val convId = if (existingConv == null) {
                val newConv = ConversationEntity(
                    title = ConversationTopic.TITLE_GUARD,
                    // Hội thoại chỉ chứa thẻ cảnh báo (chặn nội dung / spam) — chưa có môn học thật.
                    subject = AppConstants.Subject.OTHER,
                    isFavorite = false,
                    createdAt = now,
                    updatedAt = now,
                    rowVersion = 1
                )
                conversationDao.insertConversation(newConv)
            } else {
                existingConv.localId
            }

            val guardMsg = MessageEntity(
                conversationLocalId = convId,
                sender = SENDER_USER,
                content = encodedContent,
                imageUrl = null,
                bookmark = false,
                requestId = UUID.randomUUID().toString(),
                requestState = AppConstants.RequestState.FAILED,
                createdAt = now,
                rowVersion = 1,
                localAttachmentUri = null
            )
            conversationDao.insertMessage(guardMsg)
            convId
        }
    }

    private fun resolveMimeFromName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "pdf" -> "application/pdf"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun extensionForMime(mimeType: String): String = when (mimeType) {
        "image/png" -> "png"
        "application/pdf" -> "pdf"
        else -> "jpg"
    }


    private fun buildMergedSummary(
        existingSummary: String,
        questionText: String,
        aiSummary: String
    ): String {
        val baseQuestion = existingSummary.lineSequence().firstOrNull()?.trim().orEmpty()
            .ifBlank { questionText.trim() }
        val cleanAiSummary = aiSummary.trim()
        return if (cleanAiSummary.isBlank() || baseQuestion.contains(cleanAiSummary, ignoreCase = true)) {
            baseQuestion
        } else {
            "$baseQuestion\n$cleanAiSummary"
        }
    }

    /**
     * Chuẩn hóa `aiAnswer.subject` (nhãn tự do AI trả về) để lưu vào `conversations.subject`:
     * khớp 1 trong 11 môn phổ thông đã biết (`AppConstants.Subject`) ⇒ trả mã chuẩn (hiển thị nhất quán);
     * KHÔNG khớp (môn đại học / chuyên ngành khác như Kinh tế, Luật, Lập trình...) ⇒ GIỮ NGUYÊN đúng nhãn
     * AI đã ghi — KHÔNG ép về `MATH`. Trả chuỗi rỗng nếu [rawSubject] rỗng (để nơi gọi tự quyết định mặc định).
     */
    private fun normalizeSubjectLabel(rawSubject: String): String {
        val trimmed = rawSubject.trim()
        if (trimmed.isBlank()) return ""
        val upper = trimmed.uppercase(Locale.ROOT)
        if (upper in AppConstants.Subject.ALL) return upper
        return AiPrompts.canonicalSubjectLabel(trimmed) ?: trimmed.take(60)
    }

    companion object {
        const val SENDER_USER = "user"
        const val SENDER_AI = "ai"
        /** Quá khoảng này mà vẫn `PROCESSING` mới coi là bị treo (lớn hơn thời gian tối đa 1 lệnh gọi AI ≈ 55s). */
        private const val STUCK_PROCESSING_AFTER_MS = 2 * 60 * 1000L
        const val DEFAULT_NEW_TITLE = ConversationTopic.TITLE_NEW
        const val DEFAULT_ATTACHMENT_TITLE = ConversationTopic.TITLE_ATTACHMENT
        /** Nội dung tin nhắn khi học sinh chỉ gửi ảnh/PDF (không phải chủ đề thật — không dùng làm chủ đề luyện tập). */
        const val ATTACHMENT_ONLY_QUESTION = AiPrompts.ATTACHMENT_ONLY_QUESTION

        const val BLOCKED_MESSAGE_PREFIX = "<!--AISM_GUARD_BLOCKED-->"
        const val RATE_LIMIT_MESSAGE_PREFIX = "<!--AISM_GUARD_RATE_LIMIT-->"
        const val QUOTA_MESSAGE_PREFIX = "<!--AISM_GUARD_QUOTA-->"

        fun isGuardMessage(content: String): Boolean =
            content.startsWith(BLOCKED_MESSAGE_PREFIX) ||
                content.startsWith(RATE_LIMIT_MESSAGE_PREFIX) ||
                content.startsWith(QUOTA_MESSAGE_PREFIX)

        private const val META_PREFIX = "<!--AISM_META:"
        private const val META_SUFFIX = "-->"
        private const val SECTION_CONCEPT = "\n\n### 💡 Khái niệm chính\n"
        private const val SECTION_MISTAKE = "\n\n### ⚠️ Lỗi thường gặp\n"
        private const val SECTION_FOLLOWUP = "\n\n### ✨ Gợi ý luyện tiếp\n"
        /** Đánh dấu đầu mục "Giải thích thêm" (F11) — nằm giữa lời giải và các mục khái niệm / lỗi / gợi ý. */
        private const val EXTRA_MARKER = "<!--AISM_EXTRA-->"
        /** Câu trả lời phong cách Từng bước (app gắn lúc lưu) ⇒ giao diện lộ dần từng bước. */
        private const val STEP_MARKER = "<!--AISM_STEPS-->"

        /**
         * Đóng gói `AiAnswerDto` thành chuỗi Markdown chuẩn lưu trong `messages.content`,
         * giữ đầy đủ metadata (môn học, độ khó, khái niệm chính, lỗi thường gặp) để hiển thị
         * đúng bố cục card như Prototype (`#m-chat`).
         */
        fun formatAiAnswerContent(answer: AiAnswerDto, extraExplain: String? = null): String {
            val stepsPart = answer.steps
                .mapIndexed { idx, s ->
                    val clean = s.trim()
                    if (clean.startsWith("**Bước", ignoreCase = true) || clean.startsWith("Bước", ignoreCase = true)) {
                        clean
                    } else {
                        "**Bước ${idx + 1}:** $clean"
                    }
                }
                .filter { it.isNotBlank() }
                .joinToString("\n\n")

            val stepsMarkdown = buildString {
                if (answer.answer.isNotBlank()) {
                    append(answer.answer.trim())
                }
                if (stepsPart.isNotBlank()) {
                    if (isNotEmpty()) append("\n\n")
                    append(stepsPart)
                }
            }.ifBlank { answer.summary.orEmpty() }

            val safeSubject = answer.subject.replace("|", " ").replace("-->", "").trim().ifBlank { AppConstants.Subject.OTHER }
            val safeDiff = answer.difficulty.replace("|", " ").replace("-->", "").trim().ifBlank { "EASY" }
            // Thẻ chủ đề trên bong bóng AI: ưu tiên chủ đề AI ghi, KHÔNG hiện lại nguyên câu hỏi của người dùng
            val safeSummary = (answer.suggestedTitle?.takeIf { it.isNotBlank() } ?: answer.summary ?: answer.answer)
                .replace("|", " ")
                .replace("-->", "")
                .replace("\n", " ")
                .trim()

            val conceptText = answer.keyConcepts.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n• ")
            val mistakeText = answer.commonMistakes.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n• ")
            val followUpText = answer.followUps.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")

            return buildString {
                append("$META_PREFIX$safeSubject|$safeDiff|$safeSummary$META_SUFFIX\n")
                if (answer.stepMode) append(STEP_MARKER).append("\n")
                append(stepsMarkdown)
                if (!extraExplain.isNullOrBlank()) {
                    append("\n\n").append(EXTRA_MARKER).append("\n").append(extraExplain.trim())
                }
                if (conceptText.isNotBlank()) {
                    append(SECTION_CONCEPT)
                    append(if (answer.keyConcepts.size > 1) "• $conceptText" else conceptText)
                }
                if (mistakeText.isNotBlank()) {
                    append(SECTION_MISTAKE)
                    append(if (answer.commonMistakes.size > 1) "• $mistakeText" else mistakeText)
                }
                if (followUpText.isNotBlank()) {
                    append(SECTION_FOLLOWUP)
                    append(followUpText)
                }
            }
        }

        /** Dữ liệu tách ra từ `MessageEntity.content` của tin nhắn AI để bind lên `item_message_ai.xml`. */
        data class ParsedAiMessage(
            val subject: String,
            val difficulty: String,
            val summary: String,
            val stepsMarkdown: String,
            val keyConcept: String,
            val commonMistake: String,
            val followUps: List<String> = emptyList(),
            /** Phần "Giải thích thêm" AI viết khi học sinh bấm nút (rỗng nếu chưa có). */
            val extraExplain: String = "",
            /** Câu trả lời phong cách Từng bước ⇒ lộ dần từng bước với nút "Đã hiểu / Chưa hiểu". */
            val stepMode: Boolean = false,
            /**
             * Lời giải GIỮ NGUYÊN thẻ ảnh thật `<photo>@…</photo>` ở đúng chỗ (để hiện xen giữa bài).
             * [stepsMarkdown] đã bỏ thẻ ảnh ⇒ dùng cho ngữ cảnh gửi AI, xuất tệp, sao chép.
             */
            val richSteps: String = stepsMarkdown
        )

        fun parseStructuredAiMessage(rawContent: String): ParsedAiMessage {
            var working = rawContent.trim()
            // Chỉ dùng khi nội dung KHÔNG có header (tin nhắn hỏng/cũ) — không mặc định về Toán.
            var subject = AppConstants.Subject.OTHER
            var difficulty = AppConstants.Difficulty.EASY
            var summary = ""

            if (working.startsWith(META_PREFIX)) {
                val endIdx = working.indexOf(META_SUFFIX)
                if (endIdx > META_PREFIX.length) {
                    val metaHeader = working.substring(META_PREFIX.length, endIdx)
                    val parts = metaHeader.split("|", limit = 3)
                    if (parts.isNotEmpty() && parts[0].isNotBlank()) subject = parts[0]
                    if (parts.size >= 2 && parts[1].isNotBlank()) difficulty = parts[1]
                    if (parts.size >= 3) summary = parts[2]
                    working = working.substring(endIdx + META_SUFFIX.length).trim()
                }
            }
            val stepMode = working.startsWith(STEP_MARKER)
            if (stepMode) working = working.removePrefix(STEP_MARKER).trim()

            // Có mục "Giải thích thêm" ⇒ lời giải là phần TRƯỚC dấu đánh dấu; các mục cuối được tìm trong phần SAU
            // (tránh nhầm khi lời giải có dòng trùng tên mục như "Khái niệm chính").
            var mainSteps: String? = null
            val extraIdx = working.indexOf(EXTRA_MARKER)
            if (extraIdx >= 0) {
                mainSteps = working.substring(0, extraIdx).trim()
                working = working.substring(extraIdx + EXTRA_MARKER.length).trim()
            }

            var followUps: List<String> = emptyList()
            val followRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Gợi ý luyện tiếp|Câu hỏi gợi ý|Gợi ý hỏi tiếp)[:\\s*]*")
            followRegex.find(working)?.let { m ->
                followUps = working.substring(m.range.last + 1)
                    .lines()
                    .map { stripMarkdownTokens(it).removePrefix("•").removePrefix("-").removePrefix("*").trim() }
                    .filter { it.isNotBlank() }
                working = working.substring(0, m.range.first).trim()
            }

            var commonMistake = ""
            val mistakeRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Lỗi thường gặp|Lưu ý tránh nhầm lẫn|Sai lầm thường gặp)[:\\s*]*")
            mistakeRegex.find(working)?.let { m ->
                commonMistake = stripMarkdownTokens(working.substring(m.range.last + 1).trim())
                working = working.substring(0, m.range.first).trim()
            }

            var keyConcept = ""
            val conceptRegex = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(?:Khái niệm chính|Kiến thức trọng tâm|Kiến thức cần nhớ)[:\\s*]*")
            conceptRegex.find(working)?.let { m ->
                keyConcept = stripMarkdownTokens(working.substring(m.range.last + 1).trim())
                working = working.substring(0, m.range.first).trim()
            }

            // stepsMarkdown: chữ thuần (ngữ cảnh gửi AI, xuất tệp) · richSteps: giữ thẻ ảnh, **từ khóa**, khối code để hiển thị.
            val rawSteps = (mainSteps ?: working).trim()
            return ParsedAiMessage(
                subject = subject,
                difficulty = difficulty,
                summary = summary,
                stepsMarkdown = com.aistudymentor.utils.PhotoTag.strip(stripMarkdownTokens(rawSteps)),
                richSteps = rawSteps,
                keyConcept = keyConcept,
                commonMistake = commonMistake,
                followUps = followUps,
                extraExplain = if (mainSteps != null) working.trim() else "",
                stepMode = stepMode
            )
        }

        private fun stripMarkdownTokens(text: String): String {
            return text
                .replace(Regex("```[a-zA-Z]*"), "")
                .replace("```", "")
                .replace(Regex("(?m)^\\s*#+\\s*"), "")
                .replace(Regex("#{2,}"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim()
        }

        /** Chuẩn hóa rồi bỏ mọi khoảng trắng — dùng so khớp đề bài trùng khít. Rỗng ⇒ chuỗi ngẫu nhiên để không bao giờ khớp. */
        private fun compactForExactMatch(input: String): String =
            normalizeForComparison(input).replace(" ", "").ifEmpty { UUID.randomUUID().toString() }

        fun normalizeForComparison(input: String): String {
            if (input.isBlank()) return ""
            val noDiacritics = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .replace("²", "^2")
                .replace("³", "^3")
                .replace("−", "-")
            return noDiacritics
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9+\\-*/=^\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private val STOP_WORDS = setOf(
            "giai", "giup", "minh", "bai", "nay", "voi", "cho", "hoi", "tim", "la", "gi",
            "nhu", "the", "nao", "cua", "va", "em", "oi", "nhe", "nha", "hay", "cach",
            "lam", "sao", "tai", "vi", "to", "ban", "co", "the", "duoc", "khong"
        )

        fun tokenizeForComparison(normalized: String): Set<String> =
            normalized.split(" ")
                .map { it.trim() }
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .toSet()

        // ── Semantic Vector Embedding (256-dim L2-normalized) & Cosine Similarity (>= 85%) ──

        const val SEMANTIC_SIMILARITY_THRESHOLD = 0.85f

        /** Mã lỗi tệp đính kèm quá lớn (> `AppConstants.Upload.MAX_BYTES`). */
        const val ERROR_FILE_TOO_LARGE = "FILE_TOO_LARGE"

        /** Quét tối đa bấy nhiêu câu hỏi đã trả lời gần nhất khi tìm câu trùng (đủ nhanh, vẫn là dữ liệu trên máy). */
        private const val ANSWERED_SCAN_LIMIT = 300

        /** Dưới mức này coi như câu hoàn toàn khác — không tốn lệnh AI xác nhận. */
        const val SIMILAR_CANDIDATE_MIN = 0.60f

        /** Từ mức này (cùng số liệu) tái dùng đáp án cũ ngay, không cần hỏi AI. */
        const val SIMILAR_REUSE_NOW = 0.92f

        /**
         * "Dấu vân tay số": chỉ giữ chữ số + toán tử so sánh/cộng trừ (đã quy "x²" ⇒ "^2") của câu hỏi. Hai câu cùng chữ nhưng khác số
         * (2x²−7x+3 / 2x²−7x+5) có vân tay khác nhau ⇒ không bao giờ tái dùng đáp án.
         */
        fun numericFingerprint(text: String): String =
            text.lowercase()
                .replace("²", "^2").replace("³", "^3").replace("−", "-").replace("–", "-").replace("×", "*").replace("÷", "/")
                .filter { it.isDigit() || it in "+-*/=<>^" }
        private const val EMBEDDING_DIM = 256
        private const val EMBED_PREFIX = "<!--AISM_EMBED:"
        private const val EMBED_SUFFIX = "-->"

        /**
         * Đóng gói vector embedding 256 chiều vào đầu trường `summary` của `ConversationSummaryEntity`
         * mà không làm thay đổi schema Room Database (tuân thủ 100% quy ước dự án).
         */
        fun packSummaryWithVector(cleanSummary: String, questionForEmbedding: String): String =
            packSummaryWithVector(cleanSummary, embedQuestionVector(questionForEmbedding))

        fun packSummaryWithVector(cleanSummary: String, vector: FloatArray): String {
            val encodedVec = buildString {
                for (i in vector.indices) {
                    val q = (vector[i] * 1000f).roundToInt()
                    if (q != 0) {
                        if (isNotEmpty()) append(',')
                        append(i).append(':').append(q)
                    }
                }
            }
            return if (encodedVec.isNotEmpty()) {
                "$EMBED_PREFIX$encodedVec$EMBED_SUFFIX\n${cleanSummary.trim()}"
            } else {
                cleanSummary.trim()
            }
        }

        /** Tách phần tóm tắt văn bản thuần (bỏ tiền tố vector ẩn `<!--AISM_EMBED:...-->`). */
        fun unpackSummaryText(rawSummary: String): String =
            com.aistudymentor.utils.ConversationSummaryText.unpack(rawSummary)

        /** Giải mã vector embedding 256 chiều đã lưu trong `ConversationSummaryEntity.summary`. */
        fun unpackEmbeddedVector(rawSummary: String): FloatArray? {
            val trimmed = ConversationTopic.stripTitleLock(rawSummary).trim()
            if (!trimmed.startsWith(EMBED_PREFIX)) return null
            val endIdx = trimmed.indexOf(EMBED_SUFFIX)
            if (endIdx <= EMBED_PREFIX.length) return null
            val payload = trimmed.substring(EMBED_PREFIX.length, endIdx).trim()
            if (payload.isEmpty()) return null

            val vec = FloatArray(EMBEDDING_DIM)
            var hasNonZero = false
            for (entry in payload.split(',')) {
                val sep = entry.indexOf(':')
                if (sep > 0) {
                    val idx = entry.substring(0, sep).toIntOrNull() ?: continue
                    val q = entry.substring(sep + 1).toIntOrNull() ?: continue
                    if (idx in 0 until EMBEDDING_DIM && q != 0) {
                        vec[idx] = q / 1000f
                        hasNonZero = true
                    }
                }
            }
            return if (hasNonZero) normalizeVectorL2(vec) else null
        }

        /**
         * Chuyển câu hỏi tiếng Việt / tiếng Anh / biểu thức toán học thành Vector Embedding 256 chiều
         * đã chuẩn hóa L2 (On-Device Feature Hashing + Synonym Canonicalization + N-gram Projection).
         */
        fun embedQuestionVector(rawText: String): FloatArray {
            val vec = FloatArray(EMBEDDING_DIM)
            val canonical = canonicalizeForSemanticEmbedding(rawText)
            if (canonical.isBlank()) return vec

            val tokens = canonical.split(" ")
                .map { it.trim() }
                .filter { it.isNotEmpty() && it !in STOP_WORDS }

            if (tokens.isEmpty()) return vec

            // 1. Unigram semantic tokens (trọng số cao cho biểu thức toán/số và từ khóa học thuật)
            for (token in tokens) {
                val isMathOrFormula = token.any { it.isDigit() || it in "+-*/=^" }
                val weight = if (isMathOrFormula) 3.2f else 2.2f
                accumulateFeature(vec, "tok:$token", weight)
            }

            // 2. Bigram & Order-invariant token pairs (nắm bắt ngữ cảnh cụm từ)
            for (i in 0 until tokens.size - 1) {
                val a = tokens[i]
                val b = tokens[i + 1]
                val ordered = if (a <= b) "$a|$b" else "$b|$a"
                accumulateFeature(vec, "pair:$ordered", 1.5f)
            }

            // 3. Character 3-grams trên chuỗi chuẩn hóa (kháng lỗi chính tả nhẹ & giữ cấu trúc công thức)
            val compact = tokens.joinToString("_")
            if (compact.length >= 3) {
                for (i in 0..compact.length - 3) {
                    val tri = compact.substring(i, i + 3)
                    accumulateFeature(vec, "tri:$tri", 0.65f)
                }
            }

            return normalizeVectorL2(vec)
        }

        /**
         * Tính độ tương đồng Cosine Similarity giữa 2 vector (`0.0f` .. `1.0f`).
         * Khi `cosineSimilarity >= 0.85f` (85%), hai câu hỏi được coi là trùng lặp về mặt ý nghĩa.
         */
        fun cosineSimilarity(vecA: FloatArray, vecB: FloatArray): Float {
            if (vecA.size != vecB.size || vecA.isEmpty()) return 0f
            var dot = 0f
            var normA = 0f
            var normB = 0f
            for (i in vecA.indices) {
                val a = vecA[i]
                val b = vecB[i]
                dot += a * b
                normA += a * a
                normB += b * b
            }
            val denom = sqrt(normA) * sqrt(normB)
            return if (denom > 1e-6f) (dot / denom).coerceIn(0f, 1f) else 0f
        }

        private fun canonicalizeForSemanticEmbedding(raw: String): String {
            var norm = normalizeForComparison(raw)
            if (norm.isBlank()) return ""
            norm = norm
                .replace(Regex("\\b(phuong trinh bac hai|phuong trinh bac 2|pt bac 2|pt bac hai|ptbh)\\b"), "pt_bac_2")
                .replace(Regex("\\b(he phuong trinh|he pt|hpt)\\b"), "he_pt")
                .replace(Regex("\\b(dinh ly viet|he thuc viet|viet)\\b"), "dinh_ly_viet")
                .replace(Regex("\\b(biet thuc delta|biet thuc)\\b"), "delta")
                .replace(Regex("\\b(nguyen nhan|vi sao|tai sao)\\b"), "nguyen_nhan")
                .replace(Regex("\\b(khac nhau|phan biet|so sanh)\\b"), "phan_biet")
                .replace(Regex("(?<=\\d|\\w)\\s*([+\\-*/=^])\\s*(?=\\d|\\w)"), "$1")
            return norm.replace(Regex("\\s+"), " ").trim()
        }

        private fun accumulateFeature(vec: FloatArray, feature: String, weight: Float) {
            val h1 = feature.hashCode()
            val h2 = (h1 xor (h1 ushr 16)) * 0x45d9f3b
            val idx1 = (h1 and 0x7fffffff) % EMBEDDING_DIM
            val idx2 = (h2 and 0x7fffffff) % EMBEDDING_DIM
            val sign1 = if ((h1 and 0x100) == 0) 1f else -1f
            val sign2 = if ((h2 and 0x200) == 0) 1f else -1f
            vec[idx1] += sign1 * weight
            vec[idx2] += sign2 * (weight * 0.5f)
        }

        private fun normalizeVectorL2(vec: FloatArray): FloatArray {
            var sumSq = 0f
            for (v in vec) sumSq += v * v
            val norm = sqrt(sumSq)
            if (norm > 1e-6f) {
                for (i in vec.indices) {
                    vec[i] /= norm
                }
            }
            return vec
        }
    }
}
