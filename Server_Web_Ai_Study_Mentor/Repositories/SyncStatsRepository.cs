using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class SyncStatsRepository(MentorDbContext db) : ISyncStatsRepository
{
    public async Task<Dictionary<string, long>> GetLatestSeqAsync(long userId, CancellationToken ct = default)
    {
        // 1 câu SQL cho cả 10 loại. profile = dòng users của chính user; messages không có user_id ⇒ JOIN conversations.
        var rows = await db.Database.SqlQuery<EntitySeq>($"""
            SELECT 'profile' AS entity, COALESCE(MAX(sync_seq), 0) AS seq FROM users WHERE user_id = {userId}
            UNION ALL SELECT 'conversation', COALESCE(MAX(sync_seq), 0) FROM conversations WHERE user_id = {userId}
            UNION ALL SELECT 'message', COALESCE(MAX(m.sync_seq), 0) FROM messages m
                      JOIN conversations c ON c.conversation_id = m.conversation_id WHERE c.user_id = {userId}
            UNION ALL SELECT 'game', COALESCE(MAX(sync_seq), 0) FROM games WHERE user_id = {userId}
            UNION ALL SELECT 'attempt', COALESCE(MAX(sync_seq), 0) FROM quiz_attempts WHERE user_id = {userId}
            UNION ALL SELECT 'xp', COALESCE(MAX(sync_seq), 0) FROM xp_ledger WHERE user_id = {userId}
            UNION ALL SELECT 'ai_usage', COALESCE(MAX(sync_seq), 0) FROM ai_usage_logs WHERE user_id = {userId}
            UNION ALL SELECT 'user_reward', COALESCE(MAX(sync_seq), 0) FROM user_level_rewards WHERE user_id = {userId}
            UNION ALL SELECT 'notification', COALESCE(MAX(sync_seq), 0) FROM notifications WHERE user_id = {userId}
            UNION ALL SELECT 'feedback', COALESCE(MAX(sync_seq), 0) FROM feedback WHERE user_id = {userId}
            """).ToListAsync(ct);

        var byEntity = rows.ToDictionary(r => r.Entity, r => r.Seq);
        return AppConstants.SyncEntity.Order.ToDictionary(e => e, e => byEntity.GetValueOrDefault(e));
    }

    private sealed class EntitySeq
    {
        public string Entity { get; set; } = null!;
        public long Seq { get; set; }
    }
}
