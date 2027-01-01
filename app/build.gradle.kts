plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// -Psmoke: bản chạy thử trên máy ảo, có người chơi máy. Không dùng cho bản giao.
val smoke = project.hasProperty("smoke")

android {
    namespace = "vn.tds.nhocxuongtan"
    compileSdk = 35
    defaultConfig {
        applicationId = "vn.tds.nhocxuongtan"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.$versionCode"
        buildConfigField("boolean", "SMOKE", smoke.toString())
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    androidResources { noCompress += listOf("ogg", "webp") }
    lint { checkReleaseBuilds = false }
}

dependencies { testImplementation("junit:junit:4.13.2") }
