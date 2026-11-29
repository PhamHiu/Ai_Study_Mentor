namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>Hằng số dùng chung: role, status, policy, error code…</summary>
public static class AppConstants
{
    public static class Policies { public const string Student = "Student"; public const string Admin = "Admin"; }
    public static class Roles { public const string Student = "student"; public const string Admin = "admin"; }
    public static class UserStatus { public const string Active = "active"; public const string Locked = "locked"; }
    /// <summary>Claim do <c>UserClaimsTransformation</c> gắn (role dùng <c>ClaimTypes.Role</c>).</summary>
    public static class Claims { public const string UserId = "user_id"; public const string Status = "status"; }
    public static class ErrorCodes
    {
        public const string Validation = "VALIDATION_ERROR";
        public const string AccountLocked = "ACCOUNT_LOCKED";
        public const string Forbidden = "FORBIDDEN";
        public const string ParentMissing = "PARENT_MISSING";
        public const string Server = "SERVER_ERROR";
        // AI qua server (= app ErrorCode)
        public const string QuotaExceeded = "QUOTA_EXCEEDED";
        public const string AiUnavailable = "AI_UNAVAILABLE";
        /// <summary>Nhà cung cấp AI trả 402: khóa hết tiền.</summary>
        public const string PaymentRequired = "PAYMENT_REQUIRED";
    }

    // ── Đồng bộ (11, Mục 2.6) — giá trị GIỐNG HỆT app utils/AppConstants.kt (test S2-M1 tự so) ──

    /// <summary>Loại <c>entity</c> đồng bộ. <c>Order</c> = thứ tự cha trước con (app gửi / server xử lý).</summary>
    public static class SyncEntity
    {
        public const string Profile = "profile"; public const string Conversation = "conversation"; public const string Message = "message";
        public const string Game = "game"; public const string Attempt = "attempt"; public const string Xp = "xp";
        public const string AiUsage = "ai_usage"; public const string UserReward = "user_reward";
        public const string Notification = "notification"; public const string Feedback = "feedback";
        public static readonly string[] Order = [Profile, Conversation, Message, Game, Attempt, Xp, AiUsage, UserReward, Notification, Feedback];
        public static readonly string[] All = Order;
    }

    /// <summary>Kết quả từng mục của <c>POST /sync/push</c>.</summary>
    public static class PushStatus
    {
        public const string Applied = "APPLIED"; public const string Ignored = "IGNORED";
        public const string Retry = "RETRY"; public const string Rejected = "REJECTED";
        public static readonly string[] All = [Applied, Ignored, Retry, Rejected];
    }

    public static class Sync
    {
        /// <summary>Số mục tối đa / request push (= app <c>PUSH_BATCH</c>).</summary>
        public const int PushBatch = 100;
        /// <summary>Số mục tối đa / trang pull (= app <c>PULL_LIMIT</c>).</summary>
        public const int PullLimit = 200;
        /// <summary>Giữ dòng đã xóa mềm bao nhiêu ngày trước khi <c>SyncPurgeJob</c> xóa hẳn.</summary>
        public const int TombstoneDays = 30;
        public const int SyncLogDays = 30;
        /// <summary>Pull <c>ai_usage</c> chỉ trả N ngày gần nhất.</summary>
        public const int AiUsagePullDays = 2;
        /// <summary>Lệch đồng hồ app ⇔ server cho phép khi kiểm thời gian.</summary>
        public const int ClockSkewMinutes = 5;
    }

    /// <summary><c>user_level_rewards.status</c>. <c>Rank</c> dùng cho D3 (lấy bậc cao hơn); giá trị lạ ⇒ -1.</summary>
    public static class RewardStatus
    {
        public const string Unclaimed = "unclaimed"; public const string Claimed = "claimed";
        public static readonly string[] All = [Unclaimed, Claimed];
        public static int Rank(string status) => Array.IndexOf(All, status);
    }

    // ── Danh sách giá trị hợp lệ (D7c — handler kiểm field) ──

    public static class GameMode
    {
        public const string Standard = "STANDARD"; public const string Exam = "EXAM"; public const string Practice = "PRACTICE";
        public static readonly string[] All = [Standard, Exam, Practice];
    }
    public static class Difficulty
    {
        public const string Easy = "EASY"; public const string Medium = "MEDIUM"; public const string Hard = "HARD"; public const string Mixed = "MIXED";
        public static readonly string[] All = [Easy, Medium, Hard, Mixed];
    }
    public static class QuestionType
    {
        public const string MultipleChoice = "MULTIPLE_CHOICE"; public const string FillBlank = "FILL_BLANK"; public const string ShortAnswer = "SHORT_ANSWER";
        public static readonly string[] All = [MultipleChoice, FillBlank, ShortAnswer];
    }
    public static class AttemptStatus
    {
        public const string InProgress = "IN_PROGRESS"; public const string Done = "DONE";
        public static readonly string[] All = [InProgress, Done];
    }
    public static class XpSourceType
    {
        public const string Chat = "chat"; public const string Practice = "practice"; public const string Quiz = "quiz";
        public const string Review = "review"; public const string Retake = "retake";
        public static readonly string[] All = [Chat, Practice, Quiz, Review, Retake];
    }
    public static class AiFeature
    {
        public const string Chat = "chat"; public const string ImageExtract = "image_extract"; public const string Enhance = "enhance";
        public const string Game = "game"; public const string Practice = "practice"; public const string Insight = "insight";
        /// <summary>Tạo ảnh minh họa (<c>POST /ai/image</c>) — có log, không tính quota.</summary>
        public const string ImageGen = "image_gen";
        /// <summary>Gọi phụ (đặt tên hội thoại, gợi ý trọng tâm luyện tập) — có log, không tính quota.</summary>
        public const string Assist = "assist";
        public static readonly string[] All = [Chat, ImageExtract, Enhance, Game, Practice, Insight, ImageGen, Assist];
        /// <summary>Tính năng gọi được qua <c>POST /ai/chat</c>.</summary>
        public static readonly string[] Chatable = [Chat, ImageExtract, Enhance, Game, Practice, Insight, Assist];
        /// <summary>Đếm lượt cho <c>quota.chat_per_day</c> (= app <c>CHAT_QUOTA_FEATURES</c>).</summary>
        public static readonly string[] ChatQuota = [Chat, Enhance, Insight];
        /// <summary>Đếm lượt cho <c>quota.game_per_day</c> (= app <c>GAME_QUOTA_FEATURES</c>).</summary>
        public static readonly string[] GameQuota = [Game, Practice];
    }

    /// <summary>AI qua server (<c>POST /api/v1/ai/*</c>).</summary>
    public static class AiProxy
    {
        public const string QuotaChatKey = "quota.chat_per_day";
        public const string QuotaGameKey = "quota.game_per_day";
        /// <summary>= app <c>Defaults.CHAT_PER_DAY</c> / <c>GAME_PER_DAY</c> (khi thiếu khóa cấu hình).</summary>
        public const int DefaultChatPerDay = 30;
        public const int DefaultGamePerDay = 10;
    }
    public static class FeedbackCategory
    {
        public const string Suggestion = "suggestion"; public const string Bug = "bug"; public const string Feature = "feature"; public const string AiAnswer = "ai_answer";
        public static readonly string[] All = [Suggestion, Bug, Feature, AiAnswer];
    }
    public static class FeedbackStatus
    {
        public const string New = "new"; public const string Processing = "processing"; public const string Done = "done";
        public static readonly string[] All = [New, Processing, Done];
    }
    /// <summary><c>notifications.type</c> (ERD). App chưa có object tương ứng.</summary>
    public static class NotificationType
    {
        public const string Reminder = "reminder"; public const string Quiz = "quiz"; public const string Reward = "reward";
        public const string Streak = "streak"; public const string System = "system";
        public static readonly string[] All = [Reminder, Quiz, Reward, Streak, System];
    }
    /// <summary><c>notifications.status</c> (SDD OD-12): chỉ có đã lên lịch và đã gửi, không có bản nháp. Pull chỉ trả <c>sent</c>.</summary>
    public static class NotificationStatus
    {
        public const string Scheduled = "scheduled"; public const string Sent = "sent";
    }
    public static class EducationLevel
    {
        public const string Thcs = "THCS"; public const string Thpt = "THPT"; public const string DaiHoc = "DAIHOC";
        public static readonly string[] All = [Thcs, Thpt, DaiHoc];
    }
    /// <summary><c>messages.request_state</c>.</summary>
    public static class RequestState
    {
        public const string Received = "RECEIVED"; public const string Processing = "PROCESSING";
        public const string Completed = "COMPLETED"; public const string Failed = "FAILED";
        public static readonly string[] All = [Received, Processing, Completed, Failed];
    }

    /// <summary>Khóa <c>app_settings</c> cho <c>GET /config</c> (05, Mục 5.7).</summary>
    public static class SettingKeys
    {
        public const string ConfigVersion = "config.version";
        /// <summary>Chỉ trả cho app các khóa có tiền tố này.</summary>
        public static readonly string[] AppPrefixes = ["quota.", "game.", "xp.", "ai.", "prompt.", "abuse."];
        /// <summary>Vị trí AI: <c>ai.&lt;vị trí&gt;_provider/_model</c> ⇒ dòng <c>ai_models</c> (base_url, khóa — chỉ server dùng).</summary>
        public static readonly string[] AiSlots = ["primary", "fallback", "image"];
    }
}
