plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "br.night.proto"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "br.night.proto"
        // Android 7 (celular velho do o usuário) é o piso. O libmpv declara
        // minSdk 26 no manifesto dele: o overrideLibrary no manifesto do app
        // deixa instalar no 24/25, e o código só chama o mpv em API >= 26.
        minSdk = 24
        targetSdk = 35
        versionCode = 17
        versionName = "0.2.15-prototipo"
    }

    // Um APK por arquitetura: o projetor e o celular velho podem ser 32-bit,
    // o celular principal é 64-bit. Ninguém carrega a biblioteca do outro.
    flavorDimensions += "abi"
    productFlavors {
        create("arm64") {
            dimension = "abi"
            ndk { abiFilters += listOf("arm64-v8a") }
        }
        create("v7a") {
            dimension = "abi"
            ndk { abiFilters += listOf("armeabi-v7a") }
        }
    }

    // Chave de teste FIXA do protótipo: sem isso cada compilação gerava uma
    // chave debug nova e o APK não instalava por cima do anterior.
    // Chave de teste local opcional (fora do repositório): se o arquivo
    // existir, usa; senão o Gradle gera a chave debug padrão.
    val chaveLocal = file("../signing/debug.keystore")
    if (chaveLocal.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = chaveLocal
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.08.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Motor principal: Media3/ExoPlayer 1.9.0 (alinhado com a extensão
    // FFmpeg de áudio abaixo, que é construída contra o Media3 1.9.0).
    val media3 = "1.9.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Extensão FFmpeg só de áudio (AC3/EAC3/DTS) — artefato público do
    // projeto Jellyfin, minSdk 23. Entra por reflexão do Media3 quando o
    // modo de extensão está ligado; sem ela, áudio AC3 depende do aparelho.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")

    // Motor de reserva: libmpv (mesmo artefato público que o Night TV usa).
    implementation("tv.own.owntv:libmpv:2026.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
