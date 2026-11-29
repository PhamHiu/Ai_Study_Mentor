using System.Text.RegularExpressions;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>SA-M1 — hằng số mới của AI qua server (mytask/plan/AI_proxy_chitiet.md): giống hệt app <c>utils/AppConstants.kt</c>.</summary>
[Trait("Module", "SA-M1")]
[Trait("Task", "SA-M1-T1")]
public class M1_AiConstantsTests
{
    private static KotlinObject Kt(string objectName) => KotlinSource.ReadObject("utils/AppConstants.kt", objectName);

    [Fact]
    public void AiFeature_CoImageGen_KhopApp()
    {
        Assert.Equal("image_gen", C.AiFeature.ImageGen);
        Assert.Contains(C.AiFeature.ImageGen, C.AiFeature.All);
        Assert.Equal(C.AiFeature.ImageGen, Kt("AiFeature").Consts["IMAGE_GEN"]);
    }

    [Fact]
    public void AiFeature_ChatDuocGoi_KhongGomImageGen()
    {
        // /ai/chat nhận mọi tính năng văn bản; image_gen chỉ đi qua /ai/image
        Assert.Equal(["chat", "image_extract", "enhance", "game", "practice", "insight", "assist"], C.AiFeature.Chatable);
    }

    [Fact]
    public void AiFeature_Assist_KhopApp_KhongTinhQuota()
    {
        // Gọi phụ (đặt tên hội thoại, gợi ý trọng tâm luyện tập): trước đây app không ghi log thành công ⇒ không trừ lượt
        Assert.Equal("assist", C.AiFeature.Assist);
        Assert.Equal(C.AiFeature.Assist, Kt("AiFeature").Consts["ASSIST"]);
        Assert.DoesNotContain(C.AiFeature.Assist, C.AiFeature.ChatQuota.Concat(C.AiFeature.GameQuota));
    }

    [Fact]
    public void AiFeature_NhomQuota_KhopApp()
    {
        // App: AiRepositoryImpl.CHAT_QUOTA_FEATURES / GAME_QUOTA_FEATURES (đếm). Kiểm hạn mức nào: chỉ `game` theo
        // quota.game_per_day; mọi tính năng khác (kể cả practice) theo quota.chat_per_day — giữ đúng hành vi app.
        Assert.Equal(["chat", "enhance", "insight"], C.AiFeature.ChatQuota);
        Assert.Equal(["game", "practice"], C.AiFeature.GameQuota);
    }

    [Fact]
    public void MaLoiAi_KhopApp()
    {
        var app = Kt("ErrorCode").Consts;
        Assert.Equal(C.ErrorCodes.QuotaExceeded, app["QUOTA_EXCEEDED"]);
        Assert.Equal(C.ErrorCodes.AiUnavailable, app["AI_UNAVAILABLE"]);
        Assert.Equal(C.ErrorCodes.PaymentRequired, app["PAYMENT_REQUIRED"]);
    }

    [Fact]
    public void QuotaMacDinh_KhopApp()
    {
        // object Defaults có listOf số ⇒ KotlinSource.ReadObject không đọc được; tìm thẳng 2 hằng
        var kt = File.ReadAllText(Path.Combine(RepoPaths.AppSourceRoot, "utils", "AppConstants.kt"));
        int Const(string name) => int.Parse(Regex.Match(kt, $@"const val {name} = (\d+)").Groups[1].Value);
        Assert.Equal(C.AiProxy.DefaultChatPerDay, Const("CHAT_PER_DAY"));
        Assert.Equal(C.AiProxy.DefaultGamePerDay, Const("GAME_PER_DAY"));
    }
}
