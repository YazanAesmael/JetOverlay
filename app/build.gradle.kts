import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The demo APK attached to each GitHub release is signed with the demo key, which the release workflow reads from
// the repository's secrets. Without it (a local build, JitPack), the release build is signed with the debug key.
val demoKeystore: String? = providers.environmentVariable("DEMO_KEYSTORE_PATH").orNull

android {
    namespace = "com.yazan.jetoverlay.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.yazan.jetoverlay"
        minSdk = 26
        targetSdk = 36

        // Read versioning from root project (version.properties)
        versionCode = rootProject.extra["versionCode"] as Int
        versionName = rootProject.extra["versionName"] as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (demoKeystore != null) {
            create("demo") {
                storeFile = file(demoKeystore)
                // A PKCS12 keystore (keytool's default) has one password for the store and the key.
                storePassword = providers.environmentVariable("DEMO_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("DEMO_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("DEMO_KEYSTORE_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            // Shrunk and obfuscated with R8 like a real app's release, so the library is checked under R8 too.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName(if (demoKeystore != null) "demo" else "debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_18
        targetCompatibility = JavaVersion.VERSION_18
    }

    kotlin {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_18
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":jetoverlay"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material.icons.extended)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
