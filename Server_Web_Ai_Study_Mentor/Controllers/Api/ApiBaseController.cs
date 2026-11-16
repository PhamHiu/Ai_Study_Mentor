using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Helpers;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary>Gốc của mọi controller <c>/api/v1/*</c>: JWT Supabase + policy <c>Student</c> (05 Mục 8).</summary>
[ApiController]
[Authorize(Policy = AppConstants.Policies.Student)]
public abstract class ApiBaseController : ControllerBase
{
    /// <summary><c>users.user_id</c> của người gọi — mọi truy vấn lọc theo giá trị này (luật L6).</summary>
    protected long CurrentUserId => User.GetUserId();
}
