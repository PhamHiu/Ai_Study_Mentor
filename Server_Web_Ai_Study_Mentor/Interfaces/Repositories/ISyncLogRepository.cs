using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Nhật ký push <c>sync_logs</c> (11 Mục 2.4) — chỉ để Admin xem.</summary>
public interface ISyncLogRepository
{
    void Add(SyncLog log);
}
