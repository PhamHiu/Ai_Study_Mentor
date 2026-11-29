using System.Security.Cryptography;
using Microsoft.AspNetCore.DataProtection;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Mã hóa khóa AI lưu trong <c>ai_models.api_key</c> (ASP.NET Data Protection) — khóa không bao giờ rời server.
/// Lưu dạng <c>enc:v1:&lt;bản mã&gt;</c>; giá trị không có tiền tố (seed / nhập tay bằng SQL) vẫn dùng nguyên.
/// Bộ khóa Data Protection mất (đổi máy, xóa thư mục khóa) ⇒ không giải được ⇒ coi như chưa có khóa, Admin nhập lại.
/// </summary>
public class AiKeyProtector(IDataProtectionProvider provider)
{
    public const string Prefix = "enc:v1:";
    private readonly IDataProtector _protector = provider.CreateProtector("AiStudyMentor.AiModels.ApiKey");

    public string Protect(string plain) =>
        string.IsNullOrWhiteSpace(plain) ? "" : Prefix + _protector.Protect(plain.Trim());

    public string Unprotect(string stored)
    {
        if (string.IsNullOrEmpty(stored) || !stored.StartsWith(Prefix, StringComparison.Ordinal)) return stored ?? "";
        try { return _protector.Unprotect(stored[Prefix.Length..]); }
        catch (CryptographicException) { return ""; }
    }

    /// <summary>Hiện trên Web Admin: chỉ 4 ký tự cuối.</summary>
    public static string Mask(string plain) =>
        string.IsNullOrEmpty(plain) ? "(chưa có)" : "••••" + (plain.Length > 4 ? plain[^4..] : "");
}
