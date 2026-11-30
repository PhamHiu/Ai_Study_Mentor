using System.Reflection;
using System.Text.Json;
using System.Text.RegularExpressions;
using Server_Web_Ai_Study_Mentor.DTOs.Account;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.DTOs.Config;
using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S2;

/// <summary>
/// S2-M6 — test hợp đồng app ⇔ server: đọc thẳng DTO Kotlin của app và so với DTO C# (tên, nullable, kiểu, default).
/// Thêm DTO mới ở app (<c>dto/record/</c>, <c>dto/sync/</c>) ⇒ phải thêm 1 dòng vào <see cref="Pairs"/>
/// (test <c>MoiDtoDongBoCuaApp_DeuCoCap</c> tự nhắc).
/// </summary>
[Trait("Module", "S2-M6")]
[Trait("Task", "S2-M6-T1")]
public class M6_ContractTests
{
    /// <summary>(file Kotlin tính từ <c>data/remote/dto/</c>, tên lớp Kotlin — lớp lồng <c>Ngoai.Trong</c>, kiểu C#).</summary>
    private static readonly (string File, string KotlinClass, Type CSharp)[] Pairs =
    [
        ("record/ProfileDto.kt", "ProfileDto", typeof(ProfileDto)),
        ("record/ConversationDto.kt", "ConversationDto", typeof(ConversationDto)),
        ("record/MessageDto.kt", "MessageDto", typeof(MessageDto)),
        ("record/GameBundleDto.kt", "GameBundleDto", typeof(GameBundleDto)),
        ("record/GameBundleDto.kt", "GameBundleDto.QuizDto", typeof(GameBundleDto.QuizDto)),
        ("record/GameBundleDto.kt", "GameBundleDto.QuestionDto", typeof(GameBundleDto.QuestionDto)),
        ("record/AttemptDto.kt", "AttemptDto", typeof(AttemptDto)),
        ("record/AttemptDto.kt", "AttemptDto.AnswerDto", typeof(AttemptDto.AnswerDto)),
        ("record/XpEntryDto.kt", "XpEntryDto", typeof(XpEntryDto)),
        ("record/AiUsageLogDto.kt", "AiUsageLogDto", typeof(AiUsageLogDto)),
        ("record/UserRewardDto.kt", "UserRewardDto", typeof(UserRewardDto)),
        ("record/NotificationDto.kt", "NotificationDto", typeof(NotificationDto)),
        ("record/FeedbackDto.kt", "FeedbackDto", typeof(FeedbackDto)),
        ("config/LevelRewardDto.kt", "LevelRewardDto", typeof(LevelRewardDto)),
        ("gamification/LeaderboardDto.kt", "LeaderboardDto", typeof(LeaderboardDto)),
        ("gamification/LeaderboardDto.kt", "LeaderboardDto.EntryDto", typeof(LeaderboardEntryDto)),
        ("account/UpdateFcmTokenRequestDto.kt", "UpdateFcmTokenRequestDto", typeof(UpdateFcmTokenRequestDto)),
        ("common/ApiResponse.kt", "ApiResponse", typeof(ApiResponse<>)),
        ("sync/SyncChangeDto.kt", "SyncChangeDto", typeof(SyncChangeDto)),
        ("sync/SyncPushRequestDto.kt", "SyncPushRequestDto", typeof(SyncPushRequestDto)),
        ("sync/SyncChangeResultDto.kt", "SyncChangeResultDto", typeof(SyncChangeResultDto)),
        ("sync/SyncPushResultDto.kt", "SyncPushResultDto", typeof(SyncPushResultDto)),
        ("sync/SyncItemDto.kt", "SyncItemDto", typeof(SyncItemDto)),
        ("sync/SyncPullResponseDto.kt", "SyncPullResponseDto", typeof(SyncPullResponseDto)),
        ("config/ConfigResponseDto.kt", "ConfigResponseDto", typeof(ConfigResponseDto)),
        // AI qua server (SA-M1)
        ("ai/AiProxyDtos.kt", "AiChatRequestDto", typeof(AiChatRequestDto)),
        ("ai/AiProxyDtos.kt", "AiDeltaDto", typeof(AiDeltaDto)),
        ("ai/AiProxyDtos.kt", "AiChatDoneDto", typeof(AiChatDoneDto)),
        ("ai/AiProxyDtos.kt", "AiImageRequestDto", typeof(AiImageRequestDto)),
        ("ai/AiProxyDtos.kt", "AiImageResultDto", typeof(AiImageResultDto)),
    ];

    /// <summary>J3 — field server trả thêm mà app bỏ qua được. Hiện: không có.</summary>
    // keyRef / quotaGroup: ghi bởi AI proxy để kiểm toán và gộp quota; app không đọc (bỏ qua field lạ) — PR #74
    private static readonly HashSet<(Type, string)> ServerExtraAllowed =
        [(typeof(AiUsageLogDto), "keyRef"), (typeof(AiUsageLogDto), "quotaGroup")];

    /// <summary>
    /// Field app luôn gửi (không null) nhưng server để nullable CHỈ để tự trả 400 khi thiếu — không ảnh hưởng JSON app đọc.
    /// </summary>
    private static readonly HashSet<(Type, string)> ServerNullableForValidation = [(typeof(SyncPushRequestDto), "changes")];

    private static readonly NullabilityInfoContext Nullability = new();

    public static TheoryData<string, string> Cap
    {
        get
        {
            var data = new TheoryData<string, string>();
            foreach (var p in Pairs) data.Add(p.File, p.KotlinClass);
            return data;
        }
    }

    [Theory]
    [MemberData(nameof(Cap))]
    public void DtoApp_KhopServer(string file, string kotlinClass)
    {
        var pair = Pairs.Single(p => p.File == file && p.KotlinClass == kotlinClass);
        var kt = KotlinSource.ReadClasses("data/remote/dto/" + file).Single(c => c.Name == kotlinClass);
        var cs = pair.CSharp;
        var props = cs.GetProperties(BindingFlags.Public | BindingFlags.Instance)
            .ToDictionary(p => JsonNamingPolicy.CamelCase.ConvertName(p.Name));
        var ctorParams = PrimaryConstructor(cs)?.GetParameters()
            .ToDictionary(p => JsonNamingPolicy.CamelCase.ConvertName(p.Name!));
        var errors = new List<string>();

        // 1. Cùng tập tên field
        foreach (var f in kt.Fields.Where(f => !props.ContainsKey(f.Name)))
            errors.Add($"server thiếu field '{f.Name}'");
        foreach (var name in props.Keys.Where(n => kt.Fields.All(f => f.Name != n) && !ServerExtraAllowed.Contains((cs, n))))
            errors.Add($"server thừa field '{name}' (app không có)");

        foreach (var f in kt.Fields.Where(f => props.ContainsKey(f.Name)))
        {
            var prop = props[f.Name];
            // 2. Cùng nullable (theo thuộc tính — thứ server thực sự giữ / ghi ra) — gồm J4
            var csNullable = Nullability.Create(prop).ReadState == NullabilityState.Nullable;
            if (csNullable != f.Nullable && !(csNullable && ServerNullableForValidation.Contains((cs, f.Name))))
                errors.Add($"'{f.Name}': app {(f.Nullable ? "nullable" : "không null")} ⇔ server {(csNullable ? "nullable" : "không null")}");

            // 3. Kiểu tương thích
            // rowVersion: app Int (khớp Room), server long (khớp cột) — 11 Mục 2.6
            var rowVersionIntLong = f.Name == "rowVersion" && f.Type == "Int" && prop.PropertyType == typeof(long);
            if (!rowVersionIntLong && !TypeMatches(f.Type, prop.PropertyType, file))
                errors.Add($"'{f.Name}': kiểu app '{f.Type}' ⇔ server '{prop.PropertyType.Name}'");

            // 4. Default (J1) — app bỏ field bằng default ⇒ server phải có CÙNG default
            if (ctorParams != null)
            {
                var param = ctorParams.GetValueOrDefault(f.Name);
                if (param == null) errors.Add($"'{f.Name}': không có trong constructor record");
                else if (DefaultError(f, param, csNullable) is { } err) errors.Add($"'{f.Name}': {err}");
            }
            else if (f.HasDefault && (f.Default != "null" || !csNullable))
                errors.Add($"'{f.Name}': app default '{f.Default}' — lớp thường chỉ hỗ trợ default null + nullable");
        }

        Assert.True(errors.Count == 0, $"{kotlinClass} ⇔ {cs.Name}:\n  " + string.Join("\n  ", errors));
    }

    [Fact]
    public void MoiDtoDongBoCuaApp_DeuCoCap()
    {
        var dtoRoot = Path.Combine(RepoPaths.AppSourceRoot, "data", "remote", "dto");
        var missing = new[] { "record", "sync" }
            .Select(d => Path.Combine(dtoRoot, d))
            .Where(Directory.Exists)
            .SelectMany(d => Directory.GetFiles(d, "*.kt"))
            .Select(path => Path.GetRelativePath(dtoRoot, path).Replace('\\', '/'))
            .SelectMany(file => KotlinSource.ReadClasses("data/remote/dto/" + file).Select(c => (file, c.Name)))
            .Where(k => !Pairs.Any(p => p.File == k.file && p.KotlinClass == k.Name))
            .ToList();

        Assert.True(missing.Count == 0, "DTO app chưa có cặp C# trong Pairs: " + string.Join(", ", missing));
    }

    /// <summary>Constructor chính của record (nhiều tham số nhất, không phải copy-constructor); lớp thường ⇒ null.</summary>
    private static ConstructorInfo? PrimaryConstructor(Type t)
    {
        var isRecord = t.GetMethod("<Clone>$") != null;
        return isRecord
            ? t.GetConstructors().Where(c => c.GetParameters() is not [var p] || p.ParameterType != t)
                .OrderByDescending(c => c.GetParameters().Length).First()
            : null;
    }

    private static bool TypeMatches(string kotlinType, Type cs, string file)
    {
        cs = Nullable.GetUnderlyingType(cs) ?? cs;
        var list = Regex.Match(kotlinType, @"^List<(.+)>$");
        if (list.Success)
            return cs.IsGenericType && cs.GetGenericTypeDefinition() == typeof(List<>)
                && TypeMatches(list.Groups[1].Value, cs.GetGenericArguments()[0], file);
        var map = Regex.Match(kotlinType, @"^Map<String,(.+)>$");
        if (map.Success)
            return cs.IsGenericType && cs.GetGenericTypeDefinition() == typeof(Dictionary<,>)
                && cs.GetGenericArguments()[0] == typeof(string)
                && TypeMatches(map.Groups[1].Value, cs.GetGenericArguments()[1], file);

        return kotlinType switch
        {
            "String" => cs == typeof(string),
            "Int" => cs == typeof(int),
            "Long" => cs == typeof(long),
            "Boolean" => cs == typeof(bool),
            "Double" => cs == typeof(decimal) || cs == typeof(double),
            // JSON giữ nguyên: server đọc JsonElement, ghi object (kiểu thật lúc chạy)
            "JsonElement" => cs == typeof(JsonElement) || cs == typeof(object),
            _ when cs.IsGenericParameter => cs.Name == kotlinType,
            // Lớp lồng / lớp khác cùng file ⇒ kiểu C# ở cặp tương ứng
            _ => Pairs.Any(p => p.File == file && (p.KotlinClass == kotlinType || p.KotlinClass.EndsWith("." + kotlinType)) && p.CSharp == cs)
                // DTO ở file khác (vd ConfigResponseDto.rewards ⇒ LevelRewardDto): khớp đúng tên lớp cấp ngoài
                || Pairs.Any(p => p.KotlinClass == kotlinType && p.CSharp == cs),
        };
    }

    private static string? DefaultError(KotlinField f, ParameterInfo param, bool propNullable)
    {
        if (!f.HasDefault)
            return param.HasDefaultValue ? $"server có default '{param.DefaultValue}' nhưng app bắt buộc" : null;
        if (!param.HasDefaultValue)
            return $"app default '{f.Default}' (app không gửi khi bằng default) nhưng server bắt buộc";

        var d = param.DefaultValue;
        return f.Default! switch
        {
            "null" => d == null ? null : $"app default null ⇔ server '{d}'",
            // List rỗng: C# không có hằng [] ⇒ tham số default null + thuộc tính `?? []` (không null)
            "emptyList()" => d == null && !propNullable ? null : "app emptyList() ⇔ server phải là tham số default null + thuộc tính không null (?? [])",
            "true" or "false" => d is bool b && b == (f.Default == "true") ? null : $"app default {f.Default} ⇔ server '{d}'",
            var s when s.StartsWith('"') => d is string str && "\"" + str + "\"" == s ? null : $"app default {s} ⇔ server '{d}'",
            var s when long.TryParse(s, out var n) => d != null && Convert.ToInt64(d) == n ? null : $"app default {s} ⇔ server '{d}'",
            var s => $"default Kotlin '{s}' chưa hỗ trợ so (bổ sung test)",
        };
    }
}
