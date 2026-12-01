plugins { id("com.android.application") }
android {
    namespace = "edu.hitsz.aircraftwar2026"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "edu.hitsz.aircraftwar2026"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "edu.hitsz.application.Lab5Instrumentation"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // 安卓没有内置 WebSocket 客户端；HTTP 仍然走零依赖的 HttpURLConnection。
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
