using System.Text.Json;

namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary>
/// 1 mục của <c>POST /sync/push</c> (11, Mục 2.6). <c>Data</c> = DTO bản ghi của loại <c>Entity</c> (<c>DTOs/Records/</c>),
/// giữ nguyên JSON để handler tự đọc. Xóa ⇒ <c>Deleted = true</c>, <c>Data = {}</c>.
/// App không gửi <c>deleted</c> khi = false ⇒ default false (J1). <c>RowVersion</c>: app <c>Int</c>, server <c>long</c> (khớp cột).
/// </summary>
public record SyncChangeDto(string Entity, string Uid, long RowVersion, JsonElement Data, bool Deleted = false);
