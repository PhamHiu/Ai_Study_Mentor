package com.aistudymentor.ui.theme

import androidx.annotation.StyleRes
import com.aistudymentor.R
import com.aistudymentor.utils.RewardTheme

@get:StyleRes
val RewardTheme.styleRes: Int
    get() = when (this) {
        RewardTheme.DEFAULT -> R.style.Theme_App_Ai_Study_Mentor
        RewardTheme.OCEAN -> R.style.Theme_App_Ai_Study_Mentor_Ocean
        RewardTheme.GALAXY -> R.style.Theme_App_Ai_Study_Mentor_Galaxy
    }
