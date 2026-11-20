using Npgsql;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>
/// SQL chèn 1 dòng tối thiểu (chỉ cột bắt buộc) cho từng bảng — dùng trong test ràng buộc / trigger.
/// Mỗi hàm trả khóa chính của dòng vừa chèn.
/// </summary>
internal static class SqlSeed
{
    public static async Task<object?> ScalarAsync(NpgsqlConnection c, string sql)
    {
        await using var cmd = new NpgsqlCommand(sql, c);
        return await cmd.ExecuteScalarAsync();
    }

    public static async Task<long> LongAsync(NpgsqlConnection c, string sql) =>
        Convert.ToInt64(await ScalarAsync(c, sql));

    public static async Task ExecAsync(NpgsqlConnection c, string sql)
    {
        await using var cmd = new NpgsqlCommand(sql, c);
        await cmd.ExecuteNonQueryAsync();
    }

    private static string N(long? id) => id?.ToString() ?? "NULL";

    /// <summary>
    /// Như thật: tạo tài khoản <c>auth.users</c> trước (script 01 có FK users.auth_user_id → auth.users).
    /// Có trigger 01 ⇒ dòng users đã được tạo, upsert chỉ lấy lại user_id; chưa có 01 ⇒ upsert tạo mới.
    /// </summary>
    public static async Task<long> UserAsync(NpgsqlConnection c)
    {
        var authId = Guid.NewGuid();
        await ExecAsync(c, $"INSERT INTO auth.users (id, email) VALUES ('{authId}', '{authId}@test.vn')");
        return await LongAsync(c,
            "INSERT INTO users (auth_user_id, email, is_minor, total_xp, current_streak, longest_streak) " +
            $"VALUES ('{authId}', '{authId}@test.vn', false, 0, 0, 0) " +
            "ON CONFLICT (auth_user_id) DO UPDATE SET email = EXCLUDED.email RETURNING user_id");
    }

    public static Task<long> ConversationAsync(NpgsqlConnection c, long userId, Guid? uid = null) => LongAsync(c,
        $"INSERT INTO conversations (user_id, uid) VALUES ({userId}, '{uid ?? Guid.NewGuid()}') RETURNING conversation_id");

    public static Task<long> MessageAsync(NpgsqlConnection c, long conversationId, Guid? requestId = null) => LongAsync(c,
        "INSERT INTO messages (conversation_id, uid, sender, content, request_id) " +
        $"VALUES ({conversationId}, gen_random_uuid(), 'user', 'nội dung', {(requestId is null ? "NULL" : $"'{requestId}'")}) RETURNING message_id");

    public static Task SummaryAsync(NpgsqlConnection c, long conversationId) => ExecAsync(c,
        $"INSERT INTO conversation_summary (conversation_id, summary) VALUES ({conversationId}, 'Đề bài: …')");

    public static Task<long> GameAsync(NpgsqlConnection c, long userId, long? conversationId = null) => LongAsync(c,
        $"INSERT INTO games (user_id, conversation_id, uid, game_mode) VALUES ({userId}, {N(conversationId)}, gen_random_uuid(), 'PRACTICE') RETURNING game_id");

    public static Task<long> QuizAsync(NpgsqlConnection c, long userId, long gameId) => LongAsync(c,
        "INSERT INTO quizzes (user_id, game_id, uid, total_points, difficulty_quizzes, xp_reward) " +
        $"VALUES ({userId}, {gameId}, gen_random_uuid(), 100, 'EASY', 20) RETURNING quiz_id");

    public static Task<long> QuestionAsync(NpgsqlConnection c, long quizId) => LongAsync(c,
        "INSERT INTO questions (quiz_id, uid, question_text, question_type, correct_answer, difficulty_questions, points, position) " +
        $"VALUES ({quizId}, gen_random_uuid(), '1 + 1 = ?', 'MULTIPLE_CHOICE', 'A', 'EASY', 10, 1) RETURNING question_id");

    public static Task<long> AttemptAsync(NpgsqlConnection c, long userId, long quizId) => LongAsync(c,
        "INSERT INTO quiz_attempts (quiz_id, user_id, uid, status, request_id, started_at) " +
        $"VALUES ({quizId}, {userId}, gen_random_uuid(), 'DONE', gen_random_uuid(), now()) RETURNING attempt_id");

    public static Task<long> AnswerAsync(NpgsqlConnection c, long attemptId, long questionId) => LongAsync(c,
        $"INSERT INTO quiz_answers (attempt_id, question_id, is_correct, points_earned) VALUES ({attemptId}, {questionId}, true, 10) RETURNING answer_id");

    public static Task<long> XpAsync(NpgsqlConnection c, long userId) => LongAsync(c,
        "INSERT INTO xp_ledger (user_id, uid, source_type, source_ref_uid, xp_amount) " +
        $"VALUES ({userId}, gen_random_uuid(), 'chat', gen_random_uuid(), 5) RETURNING id");

    public static Task<long> LevelRewardAsync(NpgsqlConnection c) => LongAsync(c,
        "INSERT INTO level_rewards (level_required, reward_name, reward_type, reward_value) VALUES (2, 'Avatar', 'avatar', 'avatar_test') RETURNING reward_id");

    public static Task<long> UserRewardAsync(NpgsqlConnection c, long userId, long rewardId) => LongAsync(c,
        $"INSERT INTO user_level_rewards (user_id, reward_id, uid, unlocked_at) VALUES ({userId}, {rewardId}, gen_random_uuid(), now()) RETURNING id");

    public static Task<long> NotificationAsync(NpgsqlConnection c, long userId, long? adminId = null) => LongAsync(c,
        "INSERT INTO notifications (user_id, created_by_admin, uid, type, title, body) " +
        $"VALUES ({userId}, {N(adminId)}, gen_random_uuid(), 'system', 'Tiêu đề', 'Nội dung') RETURNING notification_id");

    public static Task<long> AiModelAsync(NpgsqlConnection c, string provider = "vilao", string model = "model-test") => LongAsync(c,
        $"INSERT INTO ai_models (provider, model, base_url) VALUES ('{provider}', '{model}', 'https://api.vilao.ai/v1') RETURNING model_id");

    public static Task<long> AiUsageAsync(NpgsqlConnection c, long userId, long? modelId = null) => LongAsync(c,
        "INSERT INTO ai_usage_logs (user_id, model_id, uid, feature, provider, model, status) " +
        $"VALUES ({userId}, {N(modelId)}, gen_random_uuid(), 'chat', 'vilao', 'model-test', 'success') RETURNING id");

    public static Task<long> FeedbackAsync(NpgsqlConnection c, long userId) => LongAsync(c,
        $"INSERT INTO feedback (user_id, uid, category, content) VALUES ({userId}, gen_random_uuid(), 'bug', 'Lỗi') RETURNING id");

    public static Task<long> SyncLogAsync(NpgsqlConnection c, long userId) => LongAsync(c,
        "INSERT INTO sync_logs (user_id, item_count, applied_count, ignored_count, retry_count, rejected_count, http_status, duration_ms) " +
        $"VALUES ({userId}, 1, 1, 0, 0, 0, 200, 5) RETURNING id");

    public static Task<object?> AppSettingAsync(NpgsqlConnection c, string key, string jsonValue, long? updatedBy = null) => ScalarAsync(c,
        $"INSERT INTO app_settings (setting_key, setting_value, updated_by) VALUES ('{key}', '{jsonValue}', {N(updatedBy)}) RETURNING setting_key");

    public static Task<long> CountAsync(NpgsqlConnection c, string table, string where = "true") =>
        LongAsync(c, $"SELECT count(*) FROM {table} WHERE {where}");
}
