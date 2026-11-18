import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // Kotlin do AGP 9 tích hợp sẵn — KHÔNG thêm org.jetbrains.kotlin.android ở đây
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// google-services.json KHÔNG commit: chỉ bật plugin khi đã đặt file vào app/
if (file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

// Đọc cấu hình từ local.properties (KHÔNG commit) — 06, Mục 13
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(key: String, default: String = ""): String =
    "\"" + (localProps.getProperty(key) ?: default) + "\""

android {
    namespace = "com.aistudymentor"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.aistudymentor"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "com.aistudymentor.GamificationTestRunner"


        buildConfigField("String", "SUPABASE_URL", localProp("SUPABASE_URL", "https://example.supabase.co"))
        buildConfigField("String", "SUPABASE_ANON_KEY", localProp("SUPABASE_ANON_KEY"))
        // Đăng nhập Google: Client ID loại "Web application" trên Google Cloud (cũng dán vào Supabase › Providers › Google)
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", localProp("GOOGLE_WEB_CLIENT_ID"))
    }

    buildTypes {
        debug {
            // Emulator gọi backend chạy trên máy (Server_Web_Ai_Study_Mentor: http://localhost:5231)
            buildConfigField("String", "API_BASE_URL", localProp("API_BASE_URL", "http://10.0.2.2:5231/"))
            // Chỉ bản debug được đọc khóa AI từ local.properties để chạy khi chưa có server (G5)
            buildConfigField("String", "GEMINI_API_KEY", localProp("GEMINI_API_KEY"))
            buildConfigField("String", "OPENAI_API_KEY", localProp("OPENAI_API_KEY"))
            // DỮ LIỆU GIẢ (chỉ bản debug): true = đăng nhập giả luôn thành công + bơm dữ liệu mẫu vào Room
            // (src/debug/java/com/aistudymentor/fakedata/). false = đăng nhập Supabase thật. Mọi code xử lý vẫn là code thật.
            // D/F35: opt-in cho bản kiểm tra riêng, không thay package/dữ liệu app thường.
            val verifyF35 = providers.gradleProperty("f35Verification").orNull == "true"
            val verifyF32 = providers.gradleProperty("f32Verification").orNull == "true"
            check(!verifyF35 || !verifyF32) { "Chỉ bật một bản kiểm tra: F35 hoặc F32." }
            buildConfigField("boolean", "F35_VERIFICATION", verifyF35.toString())
            buildConfigField("Boolean", "USE_FAKE_DATA",
                if (verifyF35 || verifyF32) "true" else localProps.getProperty("USE_FAKE_DATA") ?: "true")
            if (verifyF32) {
                // Chỉ in đường dẫn/trạng thái; không in giá trị khóa từ file riêng.
                val configFile = rootProject.file("local.properties")
                val geminiConfigured = !localProps.getProperty("GEMINI_API_KEY").isNullOrBlank()
                val openAiConfigured = !localProps.getProperty("OPENAI_API_KEY").isNullOrBlank()
                logger.lifecycle("F32_CONFIG file={} exists={} gemini={} openai={}",
                    configFile.absolutePath, configFile.isFile, geminiConfigured, openAiConfigured)
                check(geminiConfigured || openAiConfigured) {
                    "F32_CONFIG_MISSING: lưu GEMINI_API_KEY hoặc OPENAI_API_KEY vào file đã chỉ rõ; không commit khóa."
                }
                applicationIdSuffix = ".f32check"
            }
            if (verifyF35) {
                applicationIdSuffix = ".f35check"
                // Kiểm tra phần thưởng offline; bản này không chứa khóa AI.
                buildConfigField("String", "GEMINI_API_KEY", "\"\"")
                buildConfigField("String", "OPENAI_API_KEY", "\"\"")
            }
        }
        release {
            buildConfigField("String", "API_BASE_URL", localProp("API_BASE_URL_RELEASE", "https://api.aistudymentor.example/"))
            // Bản release KHÔNG chứa khóa AI — lấy từ cấu hình server (A6)
            buildConfigField("String", "GEMINI_API_KEY", "\"\"")
            buildConfigField("String", "OPENAI_API_KEY", "\"\"")
            buildConfigField("Boolean", "USE_FAKE_DATA", "false")   // bản release không có dữ liệu giả
            // R8 — rule ở src/main/keepRules/rules.keep
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // D/F31: schema 5 chỉ đóng gói trong test APK để kiểm tra migration giữ dữ liệu.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/io.netty.versions.properties")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    // Nền tảng
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)

    // Fragment & Lifecycle
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Điều hướng
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    // Bất đồng bộ & JSON
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // DI — Hilt (+ Hilt cho WorkManager)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Mạng — server /api/v1/* và REST Gemini / OpenAI
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    // Auth & Storage — Supabase
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.storage)
    implementation(libs.ktor.client.okhttp)
    // Đăng nhập Google (Credential Manager ⇒ ID token ⇒ Supabase)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Lưu cục bộ — Room + SQLCipher
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite.ktx)

    // Đồng bộ nền
    implementation(libs.androidx.work.runtime.ktx)

    // Push — FCM
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    // Ảnh
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)

    // Nội dung AI — Markdown + LaTeX + bảng
    implementation(libs.markwon.core)
    implementation(libs.markwon.ext.latex)
    implementation(libs.markwon.ext.tables)

    // Biểu đồ
    implementation(libs.mpandroidchart)

    // D: danh sách lịch sử / bookmark.
    implementation(libs.androidx.recyclerview)

    // D: unit test và integration test dùng Room thật trong bộ nhớ.
    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)

}
