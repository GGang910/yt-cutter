import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 버전은 CI가 태그(android-v1.2.3)에서 꺼내 -PappVersion=1.2.3 으로 넘겨줌
val appVersion = (findProperty("appVersion") as String?)?.takeIf { it.isNotBlank() } ?: "0.0.1"
val versionParts = appVersion.split(".").map { it.toIntOrNull() ?: 0 }
val appVersionCode = versionParts.getOrElse(0) { 0 } * 10000 +
    versionParts.getOrElse(1) { 0 } * 100 +
    versionParts.getOrElse(2) { 0 }

// 에뮬레이터 테스트용 빌드에만 x86_64를 넣음 (배포용은 일반 폰 ARM만)
val withX86 = (findProperty("withX86") as String?) == "true"

android {
    namespace = "io.github.ggang910.ytcutter"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.ggang910.ytcutter"
        minSdk = 26
        targetSdk = 35
        versionCode = maxOf(appVersionCode, 1)
        versionName = appVersion
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            if (withX86) abiFilters += "x86_64"
        }
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("YTC_KEYSTORE")
            if (!ks.isNullOrBlank() && file(ks).exists()) {
                // 정식 키 (GitHub Secret)
                storeFile = file(ks)
                storePassword = System.getenv("YTC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("YTC_KEY_ALIAS") ?: "ytcutter"
                keyPassword = System.getenv("YTC_KEYSTORE_PASSWORD")
            } else {
                // 베타용 임시 키
                storeFile = file("beta.keystore")
                storePassword = "ytcutter-beta"
                keyAlias = "beta"
                keyPassword = "ytcutter-beta"
            }
            storeType = "pkcs12"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        // yt-dlp(파이썬)·ffmpeg를 실행 파일로 돌리려면 압축을 풀어서 설치돼야 함
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // yt-dlp + 파이썬 + QuickJS + ffmpeg (안드로이드용)
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
}
