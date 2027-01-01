plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val releaseKeystore: String? = System.getenv("RELEASE_KEYSTORE_FILE")

android {
    namespace = "io.github.mohamedxyz.prayercounter"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.mohamedxyz.prayercounter"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }

    signingConfigs {
        // Throwaway key, public on purpose, so test builds can update each other.
        getByName("debug") {
            storeFile = rootProject.file("signing/dev.keystore")
            storePassword = "android"
            keyAlias = "dev"
            keyPassword = "android"
        }
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["appLabel"] = "Prayer Counter Dev"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            manifestPlaceholders["appLabel"] = "@string/app_name"
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        localeFilters += listOf("en", "ar")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1536m"
            it.maxParallelForks = 3
            it.setForkEvery(1) // Compose keeps static state that leaks between UI tests.
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("screenshots", System.getenv("SCREENSHOT_DIR") ?: "")
        }
    }
    lint {
        abortOnError = true
        // Versions are updated deliberately, and the app ships as an APK, not a Play bundle.
        disable += listOf(
            "AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "AppBundleLocaleChanges",
        )
    }
    dependenciesInfo { includeInApk = false }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.documentfile)
    implementation(libs.adhan)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
