namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>Hằng số dùng chung: role, status, policy, error code…</summary>
public static class AppConstants
{
    public static class Policies { public const string Student = "Student"; public const string Admin = "Admin"; }
    public static class Roles { public const string Student = "student"; public const string Admin = "admin"; }
    public static class UserStatus { public const string Active = "active"; public const string Locked = "locked"; }
    /// <summary>Claim do <c>UserClaimsTransformation</c> gắn (role dùng <c>ClaimTypes.Role</c>).</summary>
    public static class Claims { public const string UserId = "user_id"; public const string Status = "status"; }
    public static class ErrorCodes
    {
        public const string Validation = "VALIDATION_ERROR";
        public const string AccountLocked = "ACCOUNT_LOCKED";
        public const string Forbidden = "FORBIDDEN";
        public const string ParentMissing = "PARENT_MISSING";
        public const string Server = "SERVER_ERROR";
    }
}
