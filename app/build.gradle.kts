plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Khóa ký không nằm trong repository. Không có khóa thì build ra APK chưa ký.
val keyFile = rootProject.file("signing/tube2mp3.p12")

// -Psmoke: thêm chip x86_64 để chạy trên máy ảo khi kiểm tra, không dùng cho bản giao.
val smoke = project.hasProperty("smoke")

android {
    namespace = "vn.tds.tube2mp3"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.tds.tube2mp3"
        minSdk = 24
        targetSdk = 35
        // Mỗi lần build trên GitHub có số phiên bản cao hơn, nên cài đè được.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.4.$versionCode"
        buildConfigField("boolean", "SMOKE", smoke.toString())
    }

    signingConfigs {
        create("personal") {
            storeFile = keyFile
            storeType = "PKCS12"
            storePassword = "tube2mp3-personal"
            keyAlias = "tube2mp3"
            keyPassword = "tube2mp3-personal"
        }
    }

    buildTypes {
        release {
            // yt-dlp wrapper dùng reflection (Jackson), nên không rút gọn code.
            isMinifyEnabled = false
            if (keyFile.exists()) signingConfig = signingConfigs.getByName("personal")
        }
    }

    splits.abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a")
        if (smoke) include("x86_64")
        isUniversalApk = true
    }

    packaging {
        // Bắt buộc: Python, FFmpeg, QuickJS phải được giải nén ra máy mới chạy được.
        jniLibs {
            useLegacyPackaging = true
            excludes += "lib/x86/**"
            if (!smoke) excludes += "lib/x86_64/**"
        }
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    if (smoke) sourceSets.getByName("main").assets.srcDir(rootProject.file("ci/assets"))
    lint { checkReleaseBuilds = false }
}

dependencies {
    val ytdl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdl")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Phát nhạc nền
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("com.google.guava:guava:33.3.1-android")

    // Google Drive
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
