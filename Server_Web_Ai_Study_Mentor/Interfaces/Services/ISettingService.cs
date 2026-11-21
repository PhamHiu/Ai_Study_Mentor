using Server_Web_Ai_Study_Mentor.DTOs.Config;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

public interface ISettingService
{
    /// <summary>
    /// <c>GET /config</c> (05 Mục 5.7): <paramref name="version"/> = bản app đang có. Bằng <c>config.version</c> hiện tại ⇒
    /// <c>Changed = false</c>, không gửi settings / rewards; khác (hoặc null) ⇒ gửi đủ. Luôn kèm <c>LatestSeq</c> của user.
    /// </summary>
    Task<ConfigResponseDto> GetConfigAsync(long userId, long? version, CancellationToken ct = default);
}
