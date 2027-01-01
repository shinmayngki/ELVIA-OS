plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "kr.elvia.navi"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.elvia.navi"
        minSdk = 29                 // 안드로이드 10 이상
        targetSdk = 34
        versionCode = 59
        versionName = "0.2.48"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // 길안내·단속카메라·내비 AI 엔진은 JVM 테스트를 마친 모듈 소스를 그대로 함께 빌드
    sourceSets["main"].java.srcDirs(
        "src/main/kotlin",
        "../../app/guidance/src/main/kotlin",
        "../../app/camera-alert/src/main/kotlin",
        "../../app/navi-ai/src/main/kotlin",
        "../../app/routing/src/main/kotlin",
    )
    sourceSets["main"].assets.srcDirs("src/main/nlu", "src/main/voice", "src/main/warn")   // 0.2.34 명령 이해 AI
    packaging { jniLibs { excludes += listOf("lib/x86/libonnxruntime*", "lib/x86_64/libonnxruntime*", "lib/armeabi-v7a/libonnxruntime*") } }   // 64비트 기기만. 없으면 규칙으로만 동작
    androidResources { noCompress += listOf("pmtiles", "geojson") }
}

dependencies {
    implementation("org.maplibre.gl:android-sdk:13.6.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
