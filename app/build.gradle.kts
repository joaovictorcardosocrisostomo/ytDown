plugins {
    // AGP 9 já compila Kotlin sozinho; só falta o plugin do Compose
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// O workflow semanal troca este número quando sai versão nova (Python, FFmpeg e QuickJS vêm nela)
val youtubedlAndroid = "0.18.1"

android {
    namespace = "com.victor.ytdown"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.victor.ytdown"
        minSdk = 29
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.$versionCode"
        ndk { abiFilters += listOf("arm64-v8a") }
        val repo = System.getenv("GITHUB_REPOSITORY") ?: "joaovictorcardosocrisostomo/ytDown"
        buildConfigField("String", "REPO", "\"$repo\"")
    }

    // Chave fixa: cada versão nova instala por cima da anterior
    signingConfigs {
        create("fixa") {
            storeFile = file("assinatura.jks")
            storePassword = "ytdownjv"
            keyAlias = "ytdown"
            keyPassword = "ytdownjv"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixa")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }

    // Python e FFmpeg são executados direto da pasta nativa, então precisam ser extraídos na instalação
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/*.so" } }
    lint { checkReleaseBuilds = false }
}

dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroid")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroid")

    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
