plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("kotlin-kapt") // <-- necesario para Room (kapt)
}

android {
    namespace = "com.example.mecatrack"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.mecatrack"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 🔹 Leer API Key de Gemini desde local.properties
        // En tu archivo local.properties debes tener:
        // GEMINI_API_KEY=TU_API_KEY_AQUI
        val geminiKey: String = project.findProperty("GEMINI_API_KEY") as String? ?: ""
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }

    buildFeatures {
        compose = true
        buildConfig = true   // 🔥 Esto hace que se genere la clase BuildConfig
    }
}

//repositories {
//    google()
//    mavenCentral()
//}

dependencies {
    // Compose + core (ya tenías estas, mantenlas)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    // Lifecycle / ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.6.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.1")

    // 🔹 ViewModel para usarlo directamente con Compose (ChatViewModel)
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.6.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Room (persistencia)
    implementation("androidx.room:room-runtime:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")

    // (Opcionales que tenías - si no las necesitas puedes remover)
    implementation("com.karumi:dexter:6.2.3")
    implementation("com.github.wendykierp:JTransforms:3.1")
    implementation("androidx.compose.material:material-icons-extended")

    // 🔹 Cliente HTTP para llamar a la API de Gemini
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
