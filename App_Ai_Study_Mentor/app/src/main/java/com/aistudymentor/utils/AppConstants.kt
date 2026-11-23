package com.aistudymentor.utils

/** Hằng số dùng chung — cùng giá trị với backend (06, Mục 11.7). Mỗi người chỉ THÊM dòng vào khối của mình. */
object AppConstants {
    object GameMode     { const val STANDARD = "STANDARD"; const val EXAM = "EXAM"; const val PRACTICE = "PRACTICE" }
    object Difficulty   { const val EASY = "EASY"; const val MEDIUM = "MEDIUM"; const val HARD = "HARD"; const val MIXED = "MIXED" }
    object QuestionType { const val MULTIPLE_CHOICE = "MULTIPLE_CHOICE"; const val FILL_BLANK = "FILL_BLANK"; const val SHORT_ANSWER = "SHORT_ANSWER" }
    object SyncState    { const val PENDING = "PENDING"; const val SYNCING = "SYNCING"; const val FAILED = "FAILED" }   // gửi xong ⇒ xóa dòng Outbox
    object RequestState { const val RECEIVED = "RECEIVED"; const val PROCESSING = "PROCESSING"; const val COMPLETED = "COMPLETED"; const val FAILED = "FAILED" }
    object SyncEntity {
        const val PROFILE = "profile"; const val CONVERSATION = "conversation"; const val MESSAGE = "message"; const val GAME = "game"
        const val ATTEMPT = "attempt"; const val XP = "xp"; const val AI_USAGE = "ai_usage"; const val USER_REWARD = "user_reward"
        const val NOTIFICATION = "notification"; const val FEEDBACK = "feedback"
        val ORDER = listOf(PROFILE, CONVERSATION, MESSAGE, GAME, ATTEMPT, XP, AI_USAGE, USER_REWARD, NOTIFICATION, FEEDBACK)  // cha trước con
    }
    object PushStatus   { const val APPLIED = "APPLIED"; const val IGNORED = "IGNORED"; const val RETRY = "RETRY"; const val REJECTED = "REJECTED" }
    object ErrorCode {
        const val VALIDATION = "VALIDATION_ERROR"; const val UNAUTHORIZED = "UNAUTHORIZED"; const val FORBIDDEN = "FORBIDDEN"
        const val ACCOUNT_LOCKED = "ACCOUNT_LOCKED"; const val PARENT_MISSING = "PARENT_MISSING"
        const val SERVER_ERROR = "SERVER_ERROR"   // server: lỗi không lường trước ⇒ push RETRY (11, Mục 2.6)
        const val QUOTA_EXCEEDED = "QUOTA_EXCEEDED"; const val AI_UNAVAILABLE = "AI_UNAVAILABLE"
        const val NETWORK = "NETWORK"; const val NO_DATA = "NO_DATA"; const val UNKNOWN = "UNKNOWN"
        const val CANCELLED = "CANCELLED"   // của app: người dùng tự hủy (đóng hộp chọn tài khoản Google) ⇒ không báo lỗi
    }
    /** Cấp học (F03) — `users.education_level`. */
    object EducationLevel {
        const val THCS = "THCS"; const val THPT = "THPT"; const val DAIHOC = "DAIHOC"
        val ALL = listOf(THCS, THPT, DAIHOC)
    }
    /**
     * Môn học quan tâm (F04) — `users.subjects`. 11 môn phổ thông (THCS–THPT, chương trình 2018) + `OTHER`
     * ("Môn khác" — học sinh đại học / chuyên ngành không có trong danh sách chọn ở hồ sơ).
     *
     * Đây CHỈ là danh sách để chọn ở màn hồ sơ. Môn học AI gán cho từng câu hỏi/hội thoại
     * (`conversations.subject`) KHÔNG bị giới hạn ở danh sách này — xem `AiPrompts.canonicalSubjectLabel`:
     * khớp 1 trong các môn dưới đây thì lưu mã chuẩn, còn lại (Kinh tế, Luật, Lập trình, Y khoa...)
     * AI tự ghi đúng tên, ứng dụng không ép về `MATH`.
     */
    object Subject {
        const val MATH = "MATH"; const val PHYSICS = "PHYSICS"; const val CHEMISTRY = "CHEMISTRY"; const val BIOLOGY = "BIOLOGY"
        const val LITERATURE = "LITERATURE"; const val ENGLISH = "ENGLISH"; const val HISTORY = "HISTORY"; const val GEOGRAPHY = "GEOGRAPHY"
        const val CIVICS = "CIVICS"; const val INFORMATICS = "INFORMATICS"; const val TECHNOLOGY = "TECHNOLOGY"
        /** Môn/lĩnh vực khác (đại học, chuyên ngành...) — chọn ở hồ sơ, hoặc AI dùng khi không xác định được gì cả. */
        const val OTHER = "OTHER"
        val ALL = listOf(MATH, PHYSICS, CHEMISTRY, BIOLOGY, LITERATURE, ENGLISH, HISTORY, GEOGRAPHY, CIVICS, INFORMATICS, TECHNOLOGY, OTHER)
    }
    /** Phong cách giải thích của AI (F05) — `users.explanation_style`. Chốt lại với nhóm / server nếu khác. */
    object ExplanationStyle {
        const val CONCISE = "concise"; const val STEP_BY_STEP = "step_by_step"; const val EXAMPLE = "example"
        val ALL = listOf(CONCISE, STEP_BY_STEP, EXAMPLE)
    }

    /** Loại phản hồi (F59) — cùng giá trị với server. */
    object FeedbackCategory {
        const val SUGGESTION = "suggestion"; const val BUG = "bug"; const val FEATURE = "feature"; const val AI_ANSWER = "ai_answer"
        val ALL = listOf(SUGGESTION, BUG, FEATURE, AI_ANSWER)
    }
    /** Trạng thái phản hồi — Admin đổi trên Web Admin. */
    object FeedbackStatus { const val NEW = "new"; const val PROCESSING = "processing"; const val DONE = "done" }
    object Feedback {
        const val MAX_LENGTH = 2000
        /** Tiêu đề nối vào trước nội dung: "tiêu đề: nội dung" (1 cột content ở server; tách ở dấu ":" ĐẦU TIÊN khi hiển thị). */
        const val TITLE_MAX_LENGTH = 80; const val TITLE_SEPARATOR = ": "
        /** Ảnh minh họa chỉ xem trước trên máy, tạm chưa gửi. */
        const val MAX_IMAGES = 5
    }
    object Upload    { const val MAX_BYTES = 5L * 1024 * 1024; val ALLOWED_MIME = listOf("image/jpeg", "image/png", "application/pdf") }
    object AiFeature {
        const val CHAT = "chat"; const val IMAGE_EXTRACT = "image_extract"; const val ENHANCE = "enhance"
        const val GAME = "game"; const val PRACTICE = "practice"; const val INSIGHT = "insight"
    }
    object Xp       { const val CHAT = 5; const val PRACTICE_PER_CORRECT = 5; const val REVIEW = 2; const val RETAKE = 2 }
    /** D: nguồn xp_ledger, dùng chung cho B/C/D (06, Mục 6.1; README, Mục 3.1). */
    object XpSourceType {
        const val CHAT = "chat"
        const val PRACTICE = "practice"
        const val QUIZ = "quiz"
        const val REVIEW = "review"
        const val RETAKE = "retake"
        val ALL = listOf(CHAT, PRACTICE, QUIZ, REVIEW, RETAKE)
    }
    /** D: trạng thái user_level_rewards (06, Mục 6.1). */
    object RewardStatus { const val UNCLAIMED = "unclaimed"; const val CLAIMED = "claimed" }
    // ── C: game · làm bài ──
    /** Trạng thái lượt làm bài — `quiz_attempts.status`. */
    object AttemptStatus { const val IN_PROGRESS = "IN_PROGRESS"; const val DONE = "DONE" }
    /** Nguồn XP — `xp_ledger.source_type` (06, Mục 6.1). Chốt chung với D. */
    object XpSource {
        const val CHAT = "chat"; const val PRACTICE = "practice"; const val QUIZ = "quiz"; const val REVIEW = "review"; const val RETAKE = "retake"
    }
    /**
     * Tên khóa cấu hình trong bảng `app_settings` (06, Mục 6.1 — bảng "Khóa cấu hình").
     * Đọc qua `IConfigRepository`, KHÔNG gõ chuỗi trực tiếp.
     */
    object ConfigKey {
        // Giới hạn request
        const val QUOTA_CHAT_PER_DAY = "quota.chat_per_day"
        const val QUOTA_GAME_PER_DAY = "quota.game_per_day"
        // Game
        const val GAME_MAX_QUESTIONS = "game.max_questions"
        const val GAME_EXAM_MINUTES_PER_QUESTION = "game.exam_minutes_per_question"
        // XP
        const val XP_LEVEL_THRESHOLDS = "xp.level_thresholds"
        const val XP_STAGE_REWARD = "xp.stage_reward"
        // AI
        // AI — 3 vị trí × 4 field (server ghép _base_url / _api_key từ ai_models — GHI NHỚ #9); đọc qua AiSlotConfig
        const val AI_PRIMARY_PROVIDER = "ai.primary_provider"
        const val AI_PRIMARY_BASE_URL = "ai.primary_base_url"
        const val AI_PRIMARY_MODEL = "ai.primary_model"
        const val AI_PRIMARY_API_KEY = "ai.primary_api_key"
        const val AI_FALLBACK_PROVIDER = "ai.fallback_provider"
        const val AI_FALLBACK_BASE_URL = "ai.fallback_base_url"
        const val AI_FALLBACK_MODEL = "ai.fallback_model"
        const val AI_FALLBACK_API_KEY = "ai.fallback_api_key"
        const val AI_IMAGE_PROVIDER = "ai.image_provider"
        const val AI_IMAGE_BASE_URL = "ai.image_base_url"
        const val AI_IMAGE_MODEL = "ai.image_model"
        const val AI_IMAGE_API_KEY = "ai.image_api_key"          // B: khóa model tạo ảnh minh họa
        // Prompt (mặc định nằm trong AiPrompts của B)
        const val PROMPT_CHAT = "prompt.chat"
        const val PROMPT_CHAT_STEP = "prompt.chat.step"          // phong cách Từng bước
        const val PROMPT_CHAT_DETAIL = "prompt.chat.detail"      // phong cách Chi tiết
        const val PROMPT_CHAT_CONCISE = "prompt.chat.concise"    // phong cách Ngắn gọn
        const val PROMPT_IMAGE_EXTRACT = "prompt.image_extract"
        const val PROMPT_IMPROVE = "prompt.improve"
        const val PROMPT_QUESTIONS = "prompt.questions"
        const val PROMPT_INSIGHT = "prompt.insight"
        // Chặn nội dung (F45)
        const val ABUSE_BLOCKED_KEYWORDS = "abuse.blocked_keywords"
        // Phiên bản cấu hình đang có (giai đoạn Đồng bộ)
        const val CONFIG_VERSION = "config.version"
    }

    /** Giá trị mặc định khi chưa tải được cấu hình từ server (06, Mục 6.1; 09, Mục 4.2). */
    object Defaults {
        const val CHAT_PER_DAY = 30
        const val GAME_PER_DAY = 10
        const val MAX_QUESTIONS = 20
        const val EXAM_MINUTES_PER_QUESTION = 1
        /** Mốc XP lên Lv2, Lv3, Lv4, Lv5; sau Lv5 mỗi mốc ×2 (LevelCalculator của D xử lý). */
        val LEVEL_THRESHOLDS = listOf(100, 250, 500, 1000)
        /** XP khi hoàn thành màn: STANDARD màn 1 / 2 / 3 · EXAM. */
        val STAGE_REWARD = listOf(20, 40, 60, 50)
        val BLOCKED_KEYWORDS = emptyList<String>()
    }
    object Sync     { const val MAX_RETRY = 5; const val PUSH_BATCH = 100; const val PULL_LIMIT = 200; const val WORK_NAME = "sync"; const val TOMBSTONE_DAYS = 30 }   // TOMBSTONE_DAYS = server (11 Mục 3.7)
    /** Thông báo push (06, Mục 9.4). `type` cùng giá trị server gửi trong data FCM và cột `notifications.type`. */
    object Notification {
        const val TYPE_REMINDER = "reminder"; const val TYPE_MISTAKE = "mistake"; const val TYPE_MOTIVATION = "motivation"
        const val TYPE_SUMMARY = "summary"; const val TYPE_SYSTEM = "system"
        val CHANNEL_TYPES = listOf(TYPE_REMINDER, TYPE_MISTAKE, TYPE_MOTIVATION, TYPE_SUMMARY, TYPE_SYSTEM)
        const val CHANNEL_PREFIX = "notify_"   // id channel = CHANNEL_PREFIX + type
        // Khóa trong phần `data` của tin FCM
        const val DATA_TITLE = "title"; const val DATA_BODY = "body"; const val DATA_TYPE = "type"
        // Bấm thông báo ⇒ MainActivity nhận extra EXTRA_OPEN = OPEN_INBOX (mở hộp thư khi có NotificationFragment)
        const val EXTRA_OPEN = "open"; const val OPEN_INBOX = "notifications"
    }
    object NavArgs {
        const val OPEN_CAMERA = "openCamera"
        const val CONVERSATION_LOCAL_ID = "conversationLocalId"; const val GAME_ID = "gameId"
        const val QUIZ_ID = "quizId"; const val ATTEMPT_LOCAL_ID = "attemptLocalId"
        // D → C: chủ đề gợi ý từ nhận xét, chỉ mở form, chưa gọi AI tạo game.
        const val SUGGESTED_GAME_TOPIC = "suggestedGameTopic"
    }
}
