package com.aistudymentor.ui.gamification

import androidx.annotation.DrawableRes
import com.aistudymentor.R
import com.aistudymentor.utils.RewardAvatar

@get:DrawableRes
val RewardAvatar.drawableRes: Int
    get() = when (this) {
        RewardAvatar.OWL -> R.drawable.ic_d_owl
        RewardAvatar.ASTRONAUT -> R.drawable.ic_d_astronaut
    }
