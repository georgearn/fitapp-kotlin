plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.secrets)
}

android {
    namespace = "com.example.fitapp"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.georgearn.fitapp"
        minSdk = 33
        targetSdk = 37
        versionCode = 4
        versionName = "2.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += "arm64-v8a"
        }

        val envKey = System.getenv("GEMINI_API_KEY") ?: ""
        buildConfigField("String", "GEMINI_API_KEY", "\"$envKey\"")
    }

    signingConfigs {
        getByName("debug") {
            // debug.keystore is gitignored. A checkout without it (cloud, fresh clone)
            // keeps AGP's default per-machine debug key instead of failing the build.
            val localDebugKey = file("${rootDir}/debug.keystore")
            if (localDebugKey.exists()) {
                storeFile = localDebugKey
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        create("release") {
            val userHome = System.getProperty("user.home")
            val defaultKeystore = file("$userHome/.android-keystores/android-release.jks")
            val rootKeystore = file("${rootDir}/release.keystore")

            storeFile = when {
                System.getenv("FLET_ANDROID_SIGNING_KEY_STORE")?.let { file(it).exists() } == true -> file(System.getenv("FLET_ANDROID_SIGNING_KEY_STORE"))
                defaultKeystore.exists() -> defaultKeystore
                rootKeystore.exists() -> rootKeystore
                else -> file("${rootDir}/debug.keystore")
            }
            // Passwords come from the environment only (build-release.ps1 loads them from
            // a file outside the repo). Without them a release build fails at signing,
            // which is intended; debug builds don't need them.
            storePassword = System.getenv("FLET_ANDROID_SIGNING_KEY_STORE_PASSWORD")
            keyAlias = System.getenv("FLET_ANDROID_SIGNING_KEY_ALIAS") ?: "androidrelease"
            keyPassword = System.getenv("FLET_ANDROID_SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // "full" = AI-wired build (rule-based Variations generator + AI Coach:
    // Cloud Gemini / on-device Gemini Nano). "lite" = no generation features
    // at all, Manual Builder only. Same codebase, same fixes to shared code —
    // just run assembleFullDebug/assembleLiteDebug (or *Release) for either.
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
        }
        create("lite") {
            dimension = "edition"
            applicationIdSuffix = ".lite"
            versionNameSuffix = "-lite"
        }
    }
}

secrets {
    propertiesFileName = ".env"
    defaultPropertiesFileName = ".env.example"
    ignoreList.add("GEMINI_API_KEY")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    // Frosted backdrop blur for the floating tab bar. All Haze artifacts share one version.
    implementation(libs.haze)
    implementation(libs.haze.blur)
    // Home screen widgets (Quick Generate, Exercise of the Day)
    implementation(libs.androidx.glance.appwidget)

    implementation(libs.coil)
    implementation(libs.coil.gif)
    // Animated AVIF playback: Android's platform ImageDecoder only shows the AVIF
    // keyframe (AVIF isn't in its animated-decode API, unlike GIF/WebP), so exercise
    // animations need a decoder that reads the "avis" frame sequence itself.
    implementation(libs.apng4android.avif)
    // apng4android's AVIF decoder needs Animatable2Compat. On "full" it rides in
    // transitively via mlkit genai-prompt -> appcompat; "lite" doesn't pull that
    // chain, so declare it directly for both flavors.
    implementation("androidx.vectordrawable:vectordrawable-animated:1.1.0")
    // implementation(libs.retrofit)
    // implementation(libs.retrofit.converter.serialization)
    implementation(libs.okhttp)
    // implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    // On-device Gemini Nano / AI Core (ML Kit GenAI Prompt API). Needs a device
    // with AI Core support; requires minSdk 26+ (this app's minSdk is 33).
    // "full" flavor only — the "lite" flavor has no AI features and doesn't
    // pull this in at all.
    "fullImplementation"("com.google.mlkit:genai-prompt:1.0.0")
}
