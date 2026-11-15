using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Services;

public class AccountService(IUserRepository users, IUnitOfWork unitOfWork) : IAccountService
{
    public Task UpdateFcmTokenAsync(long userId, string fcmToken, CancellationToken ct = default) =>
        unitOfWork.ExecuteForUserAsync(userId, async () =>
        {
            var user = await users.GetByIdAsync(userId, ct)
                       ?? throw new AppException(StatusCodes.Status403Forbidden, AppConstants.ErrorCodes.Forbidden, "Không tìm thấy tài khoản");
            if (user.FcmToken == fcmToken) return;
            user.FcmToken = fcmToken;
            await unitOfWork.SaveChangesAsync(ct);
        }, ct);
}
