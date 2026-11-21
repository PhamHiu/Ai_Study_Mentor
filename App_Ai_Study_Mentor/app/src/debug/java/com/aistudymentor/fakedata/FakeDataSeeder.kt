package com.aistudymentor.fakedata

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.seed.DefaultRewardCatalog
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BƠM DỮ LIỆU GIẢ vào Room (chỉ bản debug, `USE_FAKE_DATA=true`) — đủ các bảng nghiệp vụ để B, C, D
 * mở màn hình nào cũng có dữ liệu thử.
 *
 * Quy tắc:
 * - Ghi qua Dao THẬT của dự án, đúng ràng buộc (khóa ngoại, `uid`, `row_version`) như dữ liệu thật.
 * - Bộ dữ liệu gốc chỉ nạp khi chưa có hồ sơ; fixture Progress bổ sung một lần bằng UID marker.
 *   Không xóa/ghi đè hồ sơ, XP hoặc phần thưởng đang thử trên máy.
 * - KHÔNG ghi `outbox`: coi như dữ liệu đã có trên server (giống vừa khôi phục) ⇒ không bị đẩy lên server.
 * - KHÔNG ghi `app_settings`: để app dùng cấu hình mặc định (`AppConstants.Defaults`) như khi chưa có server.
 *
 * Muốn bơm lại từ đầu: xóa dữ liệu app (Settings ⇒ Apps ⇒ AI Study Mentor ⇒ Clear storage).
 */
@Singleton
class FakeDataSeeder @Inject constructor(
    private val db: AppDatabase,
    private val attachmentSamples: HistoryAttachmentSampleSeeder? = null,
    private val rewardVerification: RewardVerificationSeeder? = null
) {
    private val mutex = Mutex()

    /** Hội thoại nguồn của game Practice (gán ở bước B, dùng ở bước C). */
    private var firstConversationLocalId: Long? = null

    /** Bộ gốc khi trống + fixture bổ sung idempotent cho tài khoản demo. */
    suspend fun seedIfEmpty(): Boolean = mutex.withLock {
        val now = System.currentTimeMillis()
        val baseAdded = db.withTransaction {
            val empty = db.profileDao().get() == null
            if (empty) seedAll(now)
            empty
        }
        // Fixture tự quản lý transaction; không thu Flow snapshot bên trong transaction ngoài.
        val progressAdded = ProgressSampleSeeder(db).seedIfMissing(now)
        val attachmentsAdded = attachmentSamples?.seedIfMissing(now) == true
        // Constructor một tham số của test cũ không tự nạp fixture F35.
        val rewardsAdded = rewardVerification?.seedIfMissing(
            com.aistudymentor.BuildConfig.F35_VERIFICATION,
            com.aistudymentor.BuildConfig.APPLICATION_ID, now) == true
        val changed = baseAdded || progressAdded || attachmentsAdded || rewardsAdded
        if (changed) logRowCounts()
        changed
    }

    /** In số dòng từng bảng ra Logcat (tag `FakeData`) để kiểm tra nhanh dữ liệu giả đã vào DB. */
    private fun logRowCounts() {
        val sql = db.openHelper.readableDatabase
        sql.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' " +
            "AND name NOT IN ('android_metadata','room_master_table') ORDER BY name").use { c ->
            while (c.moveToNext()) {
                val table = c.getString(0)
                sql.query("SELECT COUNT(*) FROM `$table`").use { r -> r.moveToFirst(); Log.i(TAG, "$table: ${r.getInt(0)} dòng") }
            }
        }
    }

    private suspend fun seedAll(now: Long) {
        val xpLedger = seedConversationsAndAi(now)
        val attemptXp = seedGames(now)
        seedGamification(now, xpLedger + attemptXp)
        seedNotificationsAndFeedback(now)
    }

    // ── B: hội thoại · tin nhắn · tóm tắt · nhật ký AI ───────────────────

    /** @return các dòng XP do hỏi AI sinh ra (cộng vào xp_ledger ở bước D). */
    private suspend fun seedConversationsAndAi(now: Long): List<XpLedgerEntity> {
        val dao = db.conversationDao()
        val xp = mutableListOf<XpLedgerEntity>()

        data class Sample(val title: String, val subject: String, val question: String, val answer: String, val daysAgo: Int, val bookmark: Boolean)
        val samples = listOf(
            Sample(
                "Giải phương trình x² − 5x + 6 = 0", AppConstants.Subject.MATH,
                "Giải phương trình x² − 5x + 6 = 0",
                "**Bước 1.** Tính Δ = b² − 4ac = 25 − 24 = 1.\n\n**Bước 2.** x = (5 ± 1) / 2 ⇒ **x₁ = 3**, **x₂ = 2**.\n\n" +
                    "**Khái niệm chính:** công thức nghiệm phương trình bậc hai.\n\n**Lỗi thường gặp:** quên dấu trừ của b.",
                daysAgo = 2, bookmark = true
            ),
            Sample(
                "Định luật II Newton", AppConstants.Subject.PHYSICS,
                "Định luật II Newton phát biểu thế nào?",
                "Gia tốc của vật tỉ lệ thuận với lực tác dụng và tỉ lệ nghịch với khối lượng: **F = m·a**.\n\n" +
                    "**Ví dụ:** m = 2 kg, F = 10 N ⇒ a = 5 m/s².",
                daysAgo = 1, bookmark = false
            ),
            Sample(
                "Thì hiện tại hoàn thành", AppConstants.Subject.ENGLISH,
                "Khi nào dùng thì hiện tại hoàn thành?",
                "Dùng cho hành động **đã xảy ra nhưng còn liên quan tới hiện tại**: *I have finished my homework.*\n\n" +
                    "Cấu trúc: **S + have/has + V3**.",
                daysAgo = 0, bookmark = false
            )
        )

        samples.forEach { s ->
            val at = now - s.daysAgo * DAY
            val convId = dao.insertConversation(ConversationEntity(title = s.title, subject = s.subject, createdAt = at, updatedAt = at + MINUTE))
            if (firstConversationLocalId == null) firstConversationLocalId = convId
            dao.insertMessage(MessageEntity(
                conversationLocalId = convId, sender = "user", content = s.question,
                requestId = UUID.randomUUID().toString(), requestState = AppConstants.RequestState.COMPLETED, createdAt = at
            ))
            val aiMessage = MessageEntity(conversationLocalId = convId, sender = "ai", content = s.answer, bookmark = s.bookmark, createdAt = at + MINUTE)
            dao.insertMessage(aiMessage)
            dao.upsertSummary(ConversationSummaryEntity(convId, "Đề bài: ${s.question}", at + MINUTE))

            db.aiUsageDao().insert(AiUsageLogEntity(
                feature = AppConstants.AiFeature.CHAT, provider = "gemini", model = "gemini-2.5-flash",
                inputTokens = 420, outputTokens = 610, status = "success", createdAt = at + MINUTE
            ))
            xp += XpLedgerEntity(sourceType = "chat", sourceRefUid = aiMessage.uid, xpAmount = AppConstants.Xp.CHAT, createdAt = at + MINUTE)
        }
        return xp
    }

    // ── C: game · màn · câu hỏi · lượt làm · câu trả lời ─────────────────

    /** @return dòng XP của lượt làm bài đã nộp. */
    private suspend fun seedGames(now: Long): List<XpLedgerEntity> {
        val gameDao = db.gameDao()
        val createdAt = now - 2 * DAY

        // Game STANDARD 3 màn × 10 câu (điểm 10 / 20 / 30 mỗi câu ⇒ 100 / 200 / 300)
        val gameId = gameDao.insertGame(GameEntity(gameMode = AppConstants.GameMode.STANDARD, topic = "Phân số", createdAt = createdAt))
        val stages = listOf(Triple(Difficulty.EASY, 10.0, 20), Triple(Difficulty.MEDIUM, 20.0, 40), Triple(Difficulty.HARD, 30.0, 60))
        val quizIds = stages.mapIndexed { index, (difficulty, points, xpReward) ->
            val quizId = gameDao.insertQuiz(QuizEntity(
                gameLocalId = gameId, title = "Phân số — Màn ${index + 1}", totalPoints = points * 10,
                difficultyQuizzes = difficulty, xpReward = xpReward, createdAt = createdAt
            ))
            gameDao.insertQuestions((1..10).map { n -> fractionQuestion(quizId, n, difficulty, points) })
            quizId
        }

        // Game EXAM 1 màn có giờ
        val examId = gameDao.insertGame(GameEntity(gameMode = AppConstants.GameMode.EXAM, topic = "Đạo hàm", createdAt = now - DAY))
        val examQuizId = gameDao.insertQuiz(QuizEntity(
            gameLocalId = examId, title = "Exam", totalPoints = 60.0, timeLimitMinutes = 3,
            difficultyQuizzes = Difficulty.MIXED, xpReward = 50, createdAt = now - DAY
        ))
        gameDao.insertQuestions(listOf(
            QuestionEntity(quizLocalId = examQuizId, questionText = "Đạo hàm của x² là?", questionType = QuestionType.MULTIPLE_CHOICE,
                optionA = "x", optionB = "2x", optionC = "x²", optionD = "2", correctAnswer = "B",
                explanation = "(xⁿ)' = n·xⁿ⁻¹ ⇒ (x²)' = 2x.", difficultyQuestions = Difficulty.EASY, points = 10.0, position = 1),
            QuestionEntity(quizLocalId = examQuizId, questionText = "Đạo hàm của sin x là ____", questionType = QuestionType.FILL_BLANK,
                correctAnswer = "cos x", acceptedAnswers = listOf("cosx"), explanation = "(sin x)' = cos x.",
                difficultyQuestions = Difficulty.MEDIUM, points = 20.0, position = 2),
            QuestionEntity(quizLocalId = examQuizId, questionText = "Đạo hàm của hằng số bằng bao nhiêu?", questionType = QuestionType.SHORT_ANSWER,
                correctAnswer = "0", acceptedAnswers = listOf("không", "bằng 0"), explanation = "Hằng số không đổi ⇒ đạo hàm bằng 0.",
                difficultyQuestions = Difficulty.HARD, points = 30.0, position = 3)
        ))

        // Game PRACTICE tạo từ hội thoại đầu tiên
        val practiceId = gameDao.insertGame(GameEntity(
            gameMode = AppConstants.GameMode.PRACTICE, topic = "Phương trình bậc hai",
            conversationLocalId = firstConversationLocalId, createdAt = now - DAY
        ))
        val practiceQuizId = gameDao.insertQuiz(QuizEntity(
            gameLocalId = practiceId, title = "Practice", totalPoints = 20.0, difficultyQuizzes = Difficulty.EASY, xpReward = 0, createdAt = now - DAY
        ))
        gameDao.insertQuestions(listOf(
            QuestionEntity(quizLocalId = practiceQuizId, questionText = "Δ của x² − 4x + 4 = 0 bằng ____", questionType = QuestionType.FILL_BLANK,
                correctAnswer = "0", explanation = "Δ = 16 − 16 = 0 ⇒ nghiệm kép.", difficultyQuestions = Difficulty.EASY, points = 10.0, position = 1),
            QuestionEntity(quizLocalId = practiceQuizId, questionText = "Nghiệm của x² − 9 = 0?", questionType = QuestionType.SHORT_ANSWER,
                correctAnswer = "x = ±3", acceptedAnswers = listOf("3 và -3", "±3"), explanation = "x² = 9 ⇒ x = ±3.",
                difficultyQuestions = Difficulty.EASY, points = 10.0, position = 2)
        ))

        // Lượt làm Màn 1 đã nộp: đúng 8/10 ⇒ 80 điểm, lượt đầu ⇒ +20 XP
        val quiz1 = quizIds.first()
        val questions = gameDao.getQuestions(quiz1)
        val attempt = QuizAttemptEntity(
            quizLocalId = quiz1, status = "DONE", score = 80.0, isXpRewarded = true,
            startedAt = createdAt + HOUR, completedAt = createdAt + HOUR + 6 * MINUTE, xpEarned = 20
        )
        val attemptId = db.attemptDao().insertAttempt(attempt)
        questions.forEachIndexed { i, q ->
            val correct = i < 8
            db.attemptDao().upsertAnswer(QuizAnswerEntity(
                attemptLocalId = attemptId, questionLocalId = q.localId,
                selectedAnswer = if (correct) q.correctAnswer else "A", isCorrect = correct,
                pointsEarned = if (correct) q.points else 0.0, needRemember = !correct
            ))
        }
        // Lượt đang làm dở ở Màn 2 (để thử "làm tiếp")
        db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quizIds[1], status = "IN_PROGRESS", startedAt = now - HOUR))

        return listOf(XpLedgerEntity(sourceType = "quiz", sourceRefUid = attempt.uid, xpAmount = 20, createdAt = attempt.completedAt!!))
    }

    /** Câu phân số thứ [n]: luân phiên 3 loại câu hỏi. */
    private fun fractionQuestion(quizId: Long, n: Int, difficulty: String, points: Double): QuestionEntity {
        val sum = "${2 * n}/10"
        return when (n % 3) {
            0 -> QuestionEntity(quizLocalId = quizId, questionText = "Tính $n/10 + $n/10 = ?", questionType = QuestionType.MULTIPLE_CHOICE,
                // D = lỗi hay gặp "cộng cả tử và mẫu"; KHÔNG dùng "$n/5" vì $n/5 = ${2 * n}/10 (2 đáp án đúng)
                optionA = sum, optionB = "$n/20", optionC = "${n * n}/10", optionD = "${2 * n}/20", correctAnswer = "A",
                explanation = "Cùng mẫu thì cộng tử: $n + $n = ${2 * n}.", difficultyQuestions = difficulty, points = points, position = n)
            1 -> QuestionEntity(quizLocalId = quizId, questionText = "$n/10 + $n/10 = ____", questionType = QuestionType.FILL_BLANK,
                correctAnswer = sum, explanation = "Giữ mẫu 10, cộng tử số.", difficultyQuestions = difficulty, points = points, position = n)
            else -> QuestionEntity(quizLocalId = quizId, questionText = "Rút gọn ${2 * n}/${4 * n}", questionType = QuestionType.SHORT_ANSWER,
                correctAnswer = "1/2", acceptedAnswers = listOf("0.5", "0,5"), explanation = "Chia cả tử và mẫu cho ${2 * n}.",
                difficultyQuestions = difficulty, points = points, position = n)
        }
    }

    // ── D: XP · danh mục phần thưởng · phần thưởng đã mở · hồ sơ ─────────

    private suspend fun seedGamification(now: Long, earned: List<XpLedgerEntity>) {
        val dao = db.gamificationDao()

        // XP: các lần hỏi AI + làm bài ở trên, thêm ôn tập và XP những ngày trước ⇒ streak 3 ngày
        val ledger = earned + listOf(
            XpLedgerEntity(sourceType = "review", sourceRefUid = UUID.randomUUID().toString(), xpAmount = AppConstants.Xp.REVIEW, createdAt = now - HOUR),
            XpLedgerEntity(sourceType = "chat", sourceRefUid = UUID.randomUUID().toString(), xpAmount = 40, createdAt = now - 2 * DAY + HOUR),
            XpLedgerEntity(sourceType = "quiz", sourceRefUid = UUID.randomUUID().toString(), xpAmount = 40, createdAt = now - DAY + HOUR)
        )
        ledger.forEach { dao.insertXp(it) }
        val totalXp = ledger.sumOf { it.xpAmount }.toLong()     // = 15 + 20 + 2 + 40 + 40 = 117 ⇒ Lv2 (mốc 100)

        // Dùng cùng cấu hình sản phẩm với tài khoản thật; XP/trạng thái giả chỉ nằm ở debug.
        if (dao.countLevelRewards() == 0) dao.insertDefaultLevelRewards(DefaultRewardCatalog.entries)
        // Đã lên Lv2 ⇒ mở reward Lv2, chưa nhận
        dao.insertUserReward(UserLevelRewardEntity(rewardId = 1, status = "unclaimed", unlockedAt = now - DAY + HOUR))

        // Hồ sơ đã onboarding ⇒ app mở thẳng Home
        db.profileDao().insert(ProfileEntity(
            userUid = FakeAccount.USER_UID, email = FakeAccount.EMAIL, displayName = FakeAccount.DISPLAY_NAME,
            educationLevel = AppConstants.EducationLevel.THPT,
            explanationStyle = AppConstants.ExplanationStyle.STEP_BY_STEP,
            subjects = listOf(AppConstants.Subject.MATH, AppConstants.Subject.PHYSICS, AppConstants.Subject.ENGLISH),
            totalXp = totalXp, level = 2, currentStreak = 3, longestStreak = 5, updatedAt = now
        ))
    }

    // ── Thông báo · phản hồi ─────────────────────────────────────────────

    private suspend fun seedNotificationsAndFeedback(now: Long) {
        db.notificationDao().insert(NotificationEntity(
            uid = UUID.randomUUID().toString(), type = "reminder", title = "Đến giờ ôn tập rồi!",
            body = "Bạn còn 2 câu cần ôn lại ở game Phân số.", sentAt = now - HOUR, createdAt = now - HOUR
        ))
        db.notificationDao().insert(NotificationEntity(
            uid = UUID.randomUUID().toString(), type = "system", title = "Chào mừng đến AI Study Mentor",
            body = "Hãy thử hỏi AI một bài tập bất kỳ nhé.", isRead = true, sentAt = now - 3 * DAY, createdAt = now - 3 * DAY, rowVersion = 2
        ))
        db.feedbackDao().insert(FeedbackEntity(
            category = AppConstants.FeedbackCategory.SUGGESTION, content = "Mong có chế độ tối cho buổi tối.",
            status = AppConstants.FeedbackStatus.DONE, adminNote = "Cảm ơn bạn! Đã đưa vào kế hoạch.",
            createdAt = now - 3 * DAY, updatedAt = now - 2 * DAY
        ))
    }

    private companion object {
        const val TAG = "FakeData"
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
