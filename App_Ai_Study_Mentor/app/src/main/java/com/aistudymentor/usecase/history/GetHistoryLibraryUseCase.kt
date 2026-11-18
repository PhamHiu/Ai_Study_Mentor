package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.utils.AppConstants
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** F19: danh mục lấy từ hội thoại thật, giữ cả môn chuyên ngành và nhóm chưa xác định. */
class GetHistoryLibraryUseCase @Inject constructor(private val repository: IHistoryRepository) {
    operator fun invoke() = repository.searchHistory().map { rows ->
        val subjects = rows.groupingBy { it.subject.orEmpty().trim() }.eachCount()
            .map { (key, count) -> HistorySubject(key, count) }
            .sortedWith(compareBy<HistorySubject> {
                when {
                    it.key.isEmpty() -> Int.MAX_VALUE
                    it.key in AppConstants.Subject.ALL -> AppConstants.Subject.ALL.indexOf(it.key)
                    else -> AppConstants.Subject.ALL.size
                }
            }.thenBy { it.key.lowercase(java.util.Locale.forLanguageTag("vi")) })
        HistoryLibrary(rows, subjects)
    }
}
