using System.Text.Json;

namespace Server_Web_Ai_Study_Mentor.DTOs.Config;

/// <summary>
/// <c>data</c> của <c>GET /config?version=</c> (05 Mục 5.7). <c>Changed = false</c> ⇒ <c>Settings</c>, <c>Rewards</c> = null.
/// <c>Settings</c>: khóa <c>app_settings</c> giữ nguyên (không đổi camelCase), giá trị giữ nguyên kiểu JSON.
/// <c>LatestSeq</c>: <c>sync_seq</c> lớn nhất của user theo từng loại <c>entity</c> (đủ 10 khóa).
/// </summary>
public record ConfigResponseDto(
    bool Changed,
    long Version,
    Dictionary<string, long> LatestSeq,
    Dictionary<string, JsonElement>? Settings = null,
    List<LevelRewardDto>? Rewards = null);
