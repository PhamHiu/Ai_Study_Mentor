import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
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
        testInstrumentationRunner = "com.aistudymentor.HiltTestRunner"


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
            buildConfigField("String", "DEEPSEEK_KEY_MAIN", localProp("DEEPSEEK_KEY_MAIN"))
            buildConfigField("String", "DEEPSEEK_KEY_CONTENT", localProp("DEEPSEEK_KEY_CONTENT"))
            buildConfigField("String", "OPENAI_API_KEY", localProp("OPENAI_API_KEY"))
            buildConfigField("String", "IMAGE_API_KEY", localProp("IMAGE_API_KEY"))
            buildConfigField("String", "IMAGE_MODEL", localProp("IMAGE_MODEL", "bh5/gemini-3.1-flash-lite-image"))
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
                val deepSeekConfigured = !localProps.getProperty("DEEPSEEK_KEY_MAIN").isNullOrBlank() ||
                    !localProps.getProperty("DEEPSEEK_KEY_CONTENT").isNullOrBlank()
                val openAiConfigured = !localProps.getProperty("OPENAI_API_KEY").isNullOrBlank()
                logger.lifecycle("F32_CONFIG file={} exists={} deepseek={} openai={}",
                    configFile.absolutePath, configFile.isFile, deepSeekConfigured, openAiConfigured)
                check(deepSeekConfigured || openAiConfigured) {
                    "F32_CONFIG_MISSING: lưu DEEPSEEK_KEY_MAIN/DEEPSEEK_KEY_CONTENT hoặc OPENAI_API_KEY vào file riêng; không commit khóa."
                }
                applicationIdSuffix = ".f32check"
            }
            if (verifyF35) {
                applicationIdSuffix = ".f35check"
                // Kiểm tra phần thưởng offline; bản này không chứa khóa AI.
                buildConfigField("String", "GEMINI_API_KEY", "\"\"")
                buildConfigField("String", "OPENAI_API_KEY", "\"\"")
                buildConfigField("String", "DEEPSEEK_KEY_MAIN", "\"\"")
                buildConfigField("String", "DEEPSEEK_KEY_CONTENT", "\"\"")
                buildConfigField("String", "IMAGE_API_KEY", "\"\"")
            }
        }
        release {
            buildConfigField("String", "API_BASE_URL", localProp("API_BASE_URL_RELEASE", "https://api.aistudymentor.example/"))
            // Bản release KHÔNG chứa khóa AI — lấy từ cấu hình server (A6)
            buildConfigField("String", "DEEPSEEK_KEY_MAIN", "\"\"")
            buildConfigField("String", "DEEPSEEK_KEY_CONTENT", "\"\"")
            buildConfigField("String", "OPENAI_API_KEY", "\"\"")
            buildConfigField("String", "IMAGE_API_KEY", "\"\"")
            buildConfigField("String", "IMAGE_MODEL", localProp("IMAGE_MODEL", "bh5/gemini-3.1-flash-lite-image"))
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
    // B: đọc chữ trong ảnh/PDF ngay trên máy (kiểm tra câu trùng không tốn lượt AI) — ML Kit Text Recognition, mô hình gói sẵn
    implementation(libs.mlkit.text.recognition)
    // B (Dịch thuật): đọc chữ Trung / Nhật / Hàn trên máy + dịch offline dự phòng khi hết lượt AI
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.mlkit.translate)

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
    implementation(libs.androidx.swiperefreshlayout)   // vuốt xuống để làm mới (đồng bộ)

    // D: unit test và integration test dùng Room thật trong bộ nhớ.
    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)

    // A: test giao diện auth — unit (ViewModel), integration (Fragment), E2E (Espresso + UiAutomator đọc Gmail)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(libs.androidx.fragment.testing)
    androidTestImplementation(libs.androidx.navigation.testing)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.fragment.testing.manifest)

}

// Mermaid (vẽ sơ đồ trong khung chat) là thư viện bên thứ ba ⇒ chỉ KHAI BÁO phiên bản + SHA-256 ở đây,
// build tự tải về assets, không đẩy file lên git (README mục 5.2).
// - Đã có file đúng mã băm ⇒ không cần mạng (build offline vẫn chạy).
// - Tải ra file tạm, đúng mã băm mới thay vào ⇒ tải dở / file hỏng không bao giờ bị coi là đã có.
abstract class DownloadMermaid : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputFile abstract val target: RegularFileProperty

    private fun hashOf(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    @TaskAction
    fun download() {
        val file = target.get().asFile
        val expected = sha256.get().lowercase()
        if (file.isFile && hashOf(file) == expected) return
        file.parentFile.mkdirs()
        val part = File(file.parentFile, file.name + ".part")
        val url = "https://cdn.jsdelivr.net/npm/mermaid@${version.get()}/dist/mermaid.min.js"
        try {
            URI(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
            part.delete()
            throw GradleException("Không tải được Mermaid ${version.get()} từ $url (cần mạng ở lần build đầu): ${e.message}", e)
        }
        val actual = hashOf(part)
        if (actual != expected) {
            part.delete()
            throw GradleException("Mermaid tải về sai SHA-256 (mong đợi $expected, nhận $actual) — đã bỏ file tải về.")
        }
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

val downloadMermaid = tasks.register<DownloadMermaid>("downloadMermaid") {
    version.set("10.9.1")
    sha256.set("61b335a46df05a7ce1c98378f60e5f3e77a7fb608a1056997e8a649304a936d6")
    target.set(layout.projectDirectory.file("src/main/assets/mermaid/mermaid.min.js"))
}
tasks.named("preBuild") { dependsOn(downloadMermaid) }
