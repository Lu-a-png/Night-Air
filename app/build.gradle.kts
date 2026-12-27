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
        // Android 7 (celular velho do usuário) é o piso. O libmpv declara
        // minSdk 26 no manifesto dele: o overrideLibrary no manifesto do app
        // deixa instalar no 24/25, e o código só chama o mpv em API >= 26.
        minSdk = 24
        targetSdk = 35
        versionCode = 27
        versionName = "0.2.25-prototipo"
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

    // Assinatura com chave FIXA: sem isso cada compilação gerava uma chave
    // nova e o APK não instalava por cima do anterior.
    //
    // - Release no GitHub Actions: a chave vem dos segredos do repositório
    //   (KEYSTORE_BASE64 decodificado para um arquivo temporário fora do
    //   código) e chega por variáveis de ambiente — KEYSTORE_PATH,
    //   KEYSTORE_PASSWORD, KEY_ALIAS e KEY_PASSWORD. Nenhum valor fica no
    //   repositório.
    // - Debug local: se existir signing/debug.keystore (fora do
    //   repositório), usa essa chave fixa; senão o Gradle gera a chave
    //   debug padrão da máquina.
    // - Sem variáveis de ambiente, o release sai sem assinatura de
    //   propósito: nunca assinar com uma chave qualquer em silêncio.
    val chaveAmbiente = System.getenv("KEYSTORE_PATH")
        ?.takeIf { it.isNotBlank() }
        ?.let { file(it) }
    val chaveLocal = file("../signing/debug.keystore")
    signingConfigs {
        if (chaveAmbiente != null) {
            create("release") {
                storeFile = chaveAmbiente
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
        // O debug usa a MESMA chave fixa: no Actions, a do ambiente; na
        // máquina local, a de signing/. Assim o APK de teste também
        // instala por cima e a etapa debug prova que a chave abre.
        if (chaveAmbiente != null) {
            getByName("debug") {
                storeFile = chaveAmbiente
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        } else if (chaveLocal.exists()) {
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
            if (chaveAmbiente != null) {
                signingConfig = signingConfigs.getByName("release")
            }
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
