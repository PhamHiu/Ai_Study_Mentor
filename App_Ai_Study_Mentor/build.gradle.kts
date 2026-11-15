// Top-level build file — khai báo plugin cho cả project (phiên bản ở gradle/libs.versions.toml)
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false      // chỉ ghim phiên bản Kotlin, không áp dụng trong app/
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
}
