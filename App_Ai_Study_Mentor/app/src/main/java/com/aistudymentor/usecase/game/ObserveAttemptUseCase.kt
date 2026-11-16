package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.AttemptDetail
import com.aistudymentor.data.repository.IGameRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Theo dõi 1 lượt làm cho màn Kết quả: điểm, XP, câu hỏi, câu trả lời, đánh dấu "Cần ghi nhớ" (Room Flow). */
class ObserveAttemptUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    operator fun invoke(attemptLocalId: Long): Flow<AttemptDetail?> = gameRepository.observeAttemptDetail(attemptLocalId)
}
