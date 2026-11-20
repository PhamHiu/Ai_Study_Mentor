package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IChatXpRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf

/** Nhãn XP là dữ liệu phụ: lỗi đọc chỉ ẩn nhãn, không chặn đọc/gửi tin Chat. */
class ObserveChatXpUseCase @Inject constructor(private val repository: IChatXpRepository) {
    operator fun invoke(conversationLocalId: Long): Flow<Map<String, Long>> =
        if (conversationLocalId <= 0) flowOf(emptyMap()) else
            repository.observeMessageXp(conversationLocalId).catch { cause ->
                if (cause is CancellationException) throw cause
                // Không giữ số cũ hoặc giả là +5 khi không xác minh được ledger.
                emit(emptyMap())
            }
}
