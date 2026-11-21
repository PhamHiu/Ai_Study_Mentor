using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>attempt</c> + bảng con <c>quiz_answers</c> (D4: sửa "cần nhớ" ⇒ tăng version lượt làm). Cha = quiz (<c>quizUid</c>).
/// Chỉ nhận lượt đã nộp; thêm / sửa ⇒ thay toàn bộ câu trả lời. D7c: <c>0 ≤ score ≤ totalPoints</c>,
/// <c>0 ≤ pointsEarned ≤ points</c> (kế hoạch S4.4 #5). Server không chấm lại.
/// </summary>
public class AttemptSyncHandler(
    ISyncRowRepository<QuizAttempt> attempts,
    IGameRepository gameData,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    public string Entity => SyncEntity.Attempt;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await attempts.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            attempts.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<AttemptDto>(change.Data);
        if (SyncData.OneOf(dto.Status, "status", AttemptStatus.All) != AttemptStatus.Done)
            throw SyncData.Invalid("Chỉ nhận lượt làm đã nộp (DONE)");
        var quizUid = SyncData.Uid(dto.QuizUid, "quizUid");
        var requestId = SyncData.Uid(dto.RequestId, "requestId");
        var startedAt = SyncData.Time(dto.StartedAt, "startedAt");
        var completedAt = dto.CompletedAt is null ? (DateTime?)null : SyncData.Time(dto.CompletedAt, "completedAt");

        var quiz = await gameData.GetQuizAsync(quizUid, ct) ?? throw SyncRules.ParentMissing();
        if (quiz.UserId != userId) throw SyncRules.Forbidden();
        if (quiz.GameDeleted)
        {
            if (row != null) await attempts.TouchAsync(uid, ct);
            return SyncRules.Result(change, PushStatus.Ignored); // xóa thắng sửa — không tạo con
        }

        var score = dto.Score is { } s ? SyncData.Range(s, "score", 0m, quiz.TotalPoints) : (decimal?)null;
        var questions = await gameData.GetQuestionsAsync(quiz.QuizId, ct);
        if (dto.Answers.Select(a => a.QuestionUid).Distinct().Count() != dto.Answers.Count)
            throw SyncData.Invalid("Câu trả lời trùng câu hỏi");
        var answers = dto.Answers.Select(a =>
        {
            if (!questions.TryGetValue(SyncData.Uid(a.QuestionUid, "answer.questionUid"), out var q))
                throw SyncData.Invalid("Câu hỏi không thuộc quiz");
            return new QuizAnswer
            {
                QuestionId = q.QuestionId,
                SelectedAnswer = a.SelectedAnswer,
                IsCorrect = a.IsCorrect,
                PointsEarned = SyncData.Range(a.PointsEarned, "answer.pointsEarned", 0m, q.Points),
                NeedRemember = a.NeedRemember,
            };
        }).ToList();

        if (row != null)
        {
            if (row.QuizId != quiz.QuizId) throw SyncData.Invalid("Không đổi quiz của lượt làm");
            if (row.IsDeleted || change.RowVersion <= row.RowVersion)
            {
                await attempts.TouchAsync(uid, ct); // D1 / D5
                return SyncRules.Result(change, PushStatus.Ignored);
            }
            await gameData.DeleteAnswersAsync(row.AttemptId, ct);
        }
        else
        {
            if (await gameData.AttemptRequestIdExistsAsync(userId, requestId, ct))
                throw SyncData.Invalid("requestId đã có ở lượt làm khác");
            row = new QuizAttempt { Uid = uid, UserId = userId, QuizId = quiz.QuizId, RequestId = requestId };
            attempts.Add(row);
        }

        row.Status = AttemptStatus.Done;
        row.Score = score;
        row.IsXpRewarded = dto.IsXpRewarded;
        row.StartedAt = startedAt;
        row.CompletedAt = completedAt;
        row.RowVersion = change.RowVersion;
        await unitOfWork.SaveChangesAsync(ct);
        foreach (var answer in answers) answer.AttemptId = row.AttemptId;
        gameData.AddAnswers(answers);
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>Kèm <c>quizUid</c> + <c>answers[]</c> (<c>questionUid</c>), đọc theo lô cho cả trang.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default)
    {
        var page = SyncPage<QuizAttempt>.From(await attempts.GetPageAsync(a => a.UserId == userId, after, limit + 1, ct), limit);
        var d = await gameData.GetAttemptDetailsAsync(page.Rows.Where(a => !a.IsDeleted).ToList(), ct);
        var answersByAttempt = d.Answers.ToLookup(r => r.Answer.AttemptId);
        return page.ToResponse(after, a => a.SyncSeq, rows => rows.Select(a => SyncRules.Item(a, () => new AttemptDto(
            d.QuizUids[a.QuizId].ToString(),
            a.Status,
            a.RequestId.ToString(),
            SyncTime.Format(a.StartedAt),
            answersByAttempt[a.AttemptId].Select(r => new AttemptDto.AnswerDto(
                r.QuestionUid.ToString(), r.Answer.IsCorrect, r.Answer.PointsEarned, r.Answer.SelectedAnswer, r.Answer.NeedRemember)).ToList(),
            a.Score,
            a.IsXpRewarded,
            SyncTime.Format(a.CompletedAt)))));
    }
}
