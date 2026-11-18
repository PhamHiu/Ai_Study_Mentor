package com.aistudymentor.usecase.chat.understanding

/** Ý định của câu hỏi (không phải môn học). Một câu có thể mang nhiều ý định. */
enum class QuestionIntent {
    DEFINITION, CALCULATION, FORMULA, CAUSAL,
    FACTUAL, PROCESS, COMPARISON, ANALYSIS,
    ENUMERATION, CODE, FOLLOW_UP, GENERAL
}

data class QuestionRoute(
    val intents: Set<QuestionIntent>,
    val hasMathExpression: Boolean,
    val needsFreshLookup: Boolean,
    val isAmbiguous: Boolean
)
