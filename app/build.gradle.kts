plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
    alias(libs.plugins.hilt.android.plugin)
}

val pairingServerUrl = providers.gradleProperty("pairingServerUrl")
    .orElse(providers.environmentVariable("DRESSUP_PAIRING_SERVER"))
    .orElse("")
    .get()
    .trim()
    .trimEnd('/')
if (pairingServerUrl.isNotEmpty() && !pairingServerUrl.startsWith("https://")) {
    throw GradleException("pairingServerUrl must be an HTTPS origin.")
}
val pairingServerBuildConfig = "\"${pairingServerUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val releaseSigningEnvironment = listOf(
    "DRESSUP_RELEASE_STORE_FILE",
    "DRESSUP_RELEASE_STORE_PASSWORD",
    "DRESSUP_RELEASE_KEY_ALIAS",
    "DRESSUP_RELEASE_KEY_PASSWORD"
).associateWith { providers.environmentVariable(it).orNull }
val releaseSigningConfigured = releaseSigningEnvironment.values.all { !it.isNullOrBlank() }
val releaseSigningPartiallyConfigured = releaseSigningEnvironment.values.any { !it.isNullOrBlank() } &&
    !releaseSigningConfigured
if (releaseSigningPartiallyConfigured) {
    throw GradleException(
        "Set all four DRESSUP_RELEASE_* signing environment variables, or leave all four unset."
    )
}

android {
    namespace = "com.example.dressup"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.dressup"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "4.0-prod"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "PAIRING_SERVER", pairingServerBuildConfig)
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(releaseSigningEnvironment.getValue("DRESSUP_RELEASE_STORE_FILE")!!)
                storePassword = releaseSigningEnvironment.getValue("DRESSUP_RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigningEnvironment.getValue("DRESSUP_RELEASE_KEY_ALIAS")
                keyPassword = releaseSigningEnvironment.getValue("DRESSUP_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,atomicfu.kotlin_module}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Core Android
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // MediaPipe
    implementation(libs.mediapipe.tasks.vision)

    // Networking
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    // Keep annotation processors able to read metadata emitted by the pinned Kotlin compiler.
    kapt(libs.kotlin.metadata.jvm)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.room.compiler)

    // WorkManager
    implementation(libs.work.runtime.ktx)
    implementation(libs.hilt.work)
    kapt(libs.hilt.work.compiler)

    // Hilt DI
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    kapt(libs.hilt.compiler)

    // DataStore
    implementation(libs.datastore.preferences)

    // Browser
    implementation(libs.browser)

    // Coil
    implementation(libs.coil.compose)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

kapt {
    correctErrorTypes = true
}



tasks.configureEach {
    if (name == "packageRelease" || name == "packageReleaseBundle" || name == "signReleaseBundle") {
        doFirst {
            if (!releaseSigningConfigured) {
                throw GradleException(
                    "Release signing is mandatory. Set all four DRESSUP_RELEASE_* environment variables; unsigned release artifacts are not produced."
                )
            }
        }
    }
}
