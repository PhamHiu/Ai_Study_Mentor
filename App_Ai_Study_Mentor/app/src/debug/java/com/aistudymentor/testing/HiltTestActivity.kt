package com.aistudymentor.testing

import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * Activity rỗng (chỉ bản debug) để integration test mở 1 Fragment `@AndroidEntryPoint` riêng lẻ
 * (`launchFragmentInHiltContainer` trong androidTest). App không dùng tới.
 */
@AndroidEntryPoint
class HiltTestActivity : AppCompatActivity()
