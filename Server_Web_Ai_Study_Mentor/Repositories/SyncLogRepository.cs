using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class SyncLogRepository(MentorDbContext db) : ISyncLogRepository
{
    public void Add(SyncLog log) => db.SyncLogs.Add(log);
}
