using Microsoft.AspNetCore.DataProtection;
using Server_Web_Ai_Study_Mentor.Helpers;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>SA-M2 — <c>AiKeyProtector</c>: khóa AI trong <c>ai_models.api_key</c> lưu dạng mã hóa (Data Protection).</summary>
[Trait("Module", "SA-M2")]
public class M2_AiKeyProtectorTests
{
    private readonly AiKeyProtector _sut = new(new EphemeralDataProtectionProvider());

    [Fact]
    [Trait("Task", "SA-M2-T1")]
    public void Protect_CoTienTo_KhacBanRo_GiaiMaDung()
    {
        var stored = _sut.Protect("sk-thatsu-1234");

        Assert.StartsWith(AiKeyProtector.Prefix, stored);
        Assert.DoesNotContain("sk-thatsu-1234", stored);
        Assert.Equal("sk-thatsu-1234", _sut.Unprotect(stored));
    }

    [Theory]
    [Trait("Task", "SA-M2-T2")]
    [InlineData("sk-ban-ro", "sk-ban-ro")]   // seed / nhập tay bằng SQL: không tiền tố ⇒ dùng nguyên
    [InlineData("", "")]
    [InlineData("enc:v1:hong-khong-giai-duoc", "")]   // bản mã hỏng / khóa Data Protection đã mất ⇒ coi như chưa có khóa
    public void Unprotect_CacTruongHop(string stored, string expected)
    {
        Assert.Equal(expected, _sut.Unprotect(stored));
    }

    [Fact]
    [Trait("Task", "SA-M2-T2")]
    public void Protect_Rong_GiuRong()
    {
        Assert.Equal("", _sut.Protect(""));
        Assert.Equal("", _sut.Protect("   "));
    }

    [Fact]
    [Trait("Task", "SA-M2-T2")]
    public void BoMaHoaKhac_KhongGiaiDuoc_TraRong()
    {
        var other = new AiKeyProtector(new EphemeralDataProtectionProvider());
        Assert.Equal("", other.Unprotect(_sut.Protect("sk-1")));
    }

    [Theory]
    [Trait("Task", "SA-M2-T3")]
    [InlineData("sk-abcdef1234", "••••1234")]
    [InlineData("abc", "••••")]
    [InlineData("", "(chưa có)")]
    public void Mask_ChiHien4KyTuCuoi(string plain, string expected)
    {
        Assert.Equal(expected, AiKeyProtector.Mask(plain));
    }
}
