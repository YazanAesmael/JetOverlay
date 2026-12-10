import kotlinx.validation.api.dump
import kotlinx.validation.api.filterOutNonPublic
import kotlinx.validation.api.loadApiFromJvmClasses
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    id("maven-publish")
    // Applied for its API-dump library only: its own tasks do not attach to AGP's built-in Kotlin, so the
    // apiDump and apiCheck tasks below call the library directly.
    alias(libs.plugins.binary.compatibility.validator)
}

android {
    namespace = "com.yazan.jetoverlay"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        // The library version is inherited from the root project.version configuration
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions {
        // The instrumented tests run in a test APK; give it the same target SDK as a current app.
        targetSdk = 36
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        // Every public declaration must state its visibility, so nothing becomes public API by accident.
        explicitApi()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_18
            // An annotation on a constructor property (such as @DrawableRes on OverlayNotificationConfig.iconResId)
            // applies to the parameter and the property, the rule Kotlin is moving to; this makes it explicit and
            // silences the warning about the change.
            freeCompilerArgs.add("-Xannotation-default-target=param-property")
        }
    }

    buildFeatures {
        compose = true
    }

    // Publish the release variant (used by JitPack: publishToMavenLocal)
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                from(components["release"])
                artifactId = "jetoverlay"
            }
        }
    }
}

dependencies {
    // Only what the library's code uses. Compose types appear in the public API (Dp, Color, ImageVector and the
    // composable content), so Compose UI and runtime are api; the rest stays an implementation detail.
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.runtime)
    api(libs.androidx.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.annotation)

    // The lifecycle, ViewModel store and saved state that OverlayViewWrapper gives each overlay window.
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.savedstate)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}


// ---------------------------------------------------------------------------------------------------------------
// Public API record. `./gradlew :jetoverlay:apiDump` writes the library's public binary API to api/jetoverlay.api;
// `apiCheck` (part of `check`) fails when the compiled API differs from that file, so every API change is a visible,
// reviewed change to the file. Kotlin `internal` declarations are left out, using the Kotlin metadata.
// ---------------------------------------------------------------------------------------------------------------

/** Renders the public API of the class files in [classesDir], in the binary-compatibility-validator format. */
fun renderPublicApi(classesDir: File): String {
    val classFiles = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.sortedBy { it.path }
    val api = classFiles.map { it.inputStream() }.loadApiFromJvmClasses().filterOutNonPublic()
    return StringBuilder().also { api.dump(it) }.toString()
}

abstract class ApiDumpTask : DefaultTask() {
    @get:InputDirectory
    abstract val classes: DirectoryProperty

    @get:OutputFile
    abstract val dumpFile: RegularFileProperty

    @get:Internal
    abstract val render: Property<(File) -> String>

    @TaskAction
    fun write() {
        dumpFile.get().asFile.writeText(render.get()(classes.get().asFile))
    }
}

abstract class ApiCheckTask : DefaultTask() {
    @get:InputDirectory
    abstract val classes: DirectoryProperty

    @get:InputFile
    @get:Optional
    abstract val dumpFile: RegularFileProperty

    @get:Internal
    abstract val render: Property<(File) -> String>

    @TaskAction
    fun check() {
        val file = dumpFile.orNull?.asFile
        val actual = render.get()(classes.get().asFile)
        if (file == null || !file.exists()) {
            throw GradleException("No API dump found. Run ./gradlew :jetoverlay:apiDump and commit jetoverlay/api/.")
        }
        val expected = file.readText()
        if (expected != actual) {
            val expectedLines = expected.lines().toSet()
            val actualLines = actual.lines().toSet()
            val removed = expected.lines().filter { it !in actualLines && it.isNotBlank() }
            val added = actual.lines().filter { it !in expectedLines && it.isNotBlank() }
            throw GradleException(
                "The public API changed. If that is intended, run ./gradlew :jetoverlay:apiDump and commit the file.\n" +
                    removed.joinToString("") { "- $it\n" } + added.joinToString("") { "+ $it\n" }
            )
        }
    }
}

val releaseClasses = layout.buildDirectory.dir("intermediates/built_in_kotlinc/release/compileReleaseKotlin/classes")
val apiFile = layout.projectDirectory.file("api/jetoverlay.api")

tasks.register<ApiDumpTask>("apiDump") {
    group = "verification"
    description = "Writes the library's public API to api/jetoverlay.api."
    dependsOn("compileReleaseKotlin")
    classes.set(releaseClasses)
    dumpFile.set(apiFile)
    render.set(::renderPublicApi)
}

val apiCheck = tasks.register<ApiCheckTask>("apiCheck") {
    group = "verification"
    description = "Fails if the library's public API differs from api/jetoverlay.api."
    dependsOn("compileReleaseKotlin")
    classes.set(releaseClasses)
    dumpFile.set(apiFile)
    render.set(::renderPublicApi)
}

tasks.named("check") { dependsOn(apiCheck) }
