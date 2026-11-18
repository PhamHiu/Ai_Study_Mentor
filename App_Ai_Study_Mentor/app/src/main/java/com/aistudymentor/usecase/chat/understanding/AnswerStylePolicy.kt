package com.aistudymentor.usecase.chat.understanding

import com.aistudymentor.utils.AppConstants
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject

data class AnswerPolicy(
    val explanationStyle: String,
    val promptNote: String,
    val shouldVerifyMath: Boolean,
    val requiresFreshLookup: Boolean
)

/**
 * Chọn phong cách trả lời và ghi chú trình bày từ loại câu hỏi + lựa chọn của học sinh. Luật Kotlin, 0 token.
 * Ưu tiên: yêu cầu trong chính câu hỏi → style UI học sinh chọn → tự động theo loại câu → profile/mặc định.
 */
class AnswerStylePolicy @Inject constructor() {

    fun choose(
        question: String,
        route: QuestionRoute,
        explicitUiStyle: String?,
        profileStyle: String?
    ): AnswerPolicy {
        val q = Normalizer.normalize(question, Normalizer.Form.NFC)
            .lowercase(Locale.forLanguageTag("vi"))

        val explicitInText = when {
            listOf("chỉ cần đáp án", "không cần giải thích", "trả lời ngắn", "ngắn gọn thôi")
                .any(q::contains) -> AppConstants.ExplanationStyle.CONCISE
            listOf("giải từng bước", "từng bước một", "giải chi tiết từng bước")
                .any(q::contains) -> AppConstants.ExplanationStyle.STEP_BY_STEP
            listOf("cho ví dụ", "giải thích dễ hiểu", "lấy ví dụ")
                .any(q::contains) -> AppConstants.ExplanationStyle.EXAMPLE
            else -> null
        }

        val autoStyle = when {
            QuestionIntent.CALCULATION in route.intents ||
                QuestionIntent.PROCESS in route.intents ->
                AppConstants.ExplanationStyle.STEP_BY_STEP
            QuestionIntent.CAUSAL in route.intents ||
                QuestionIntent.ANALYSIS in route.intents ->
                AppConstants.ExplanationStyle.EXAMPLE
            QuestionIntent.DEFINITION in route.intents ||
                QuestionIntent.FACTUAL in route.intents ||
                QuestionIntent.ENUMERATION in route.intents ->
                AppConstants.ExplanationStyle.CONCISE
            else -> profileStyle ?: AppConstants.ExplanationStyle.STEP_BY_STEP
        }

        val style = explicitInText
            ?: explicitUiStyle?.takeIf { it in AppConstants.ExplanationStyle.ALL }
            ?: autoStyle

        val instruction = when {
            QuestionIntent.CALCULATION in route.intents ->
                "Xác định dữ kiện, nêu phép tính/công thức cần thiết, kiểm tra phép tính và đơn vị, kết luận rõ."
            QuestionIntent.FORMULA in route.intents ->
                "Nêu công thức chính xác, ý nghĩa các ký hiệu và điều kiện áp dụng."
            QuestionIntent.CAUSAL in route.intents ->
                "Giải thích nguyên nhân, cơ chế và kết quả theo trình tự hợp lý."
            QuestionIntent.COMPARISON in route.intents ->
                "Đối chiếu theo các tiêu chí giống nhau, khác nhau và kết luận."
            QuestionIntent.CODE in route.intents ->
                "Đưa lời giải code khả dụng và giải thích cách kiểm thử; không khẳng định đã chạy code nếu chưa chạy."
            QuestionIntent.DEFINITION in route.intents ->
                "Bắt đầu bằng định nghĩa ngắn, sau đó giải thích và nêu ví dụ khi hữu ích."
            else ->
                "Trả lời trực tiếp, chính xác, dễ hiểu, chỉ hỏi lại khi thiếu thông tin thiết yếu."
        }

        val extra = if (QuestionIntent.DEFINITION in route.intents &&
            QuestionIntent.CALCULATION in route.intents) {
            " Trả lời CẢ định nghĩa lẫn phép tính, không bỏ sót phần nào."
        } else ""

        return AnswerPolicy(
            explanationStyle = style,
            promptNote = instruction + extra,
            shouldVerifyMath = route.hasMathExpression && (
                QuestionIntent.CALCULATION in route.intents ||
                    QuestionIntent.CAUSAL in route.intents
                ),
            requiresFreshLookup = route.needsFreshLookup
        )
    }
}
