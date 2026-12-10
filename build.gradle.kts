import java.util.Properties

// Load version.properties
val versionProps = Properties()
val versionFile = file("version.properties")
if (versionFile.exists()) {
    versionFile.inputStream().use { versionProps.load(it) }
} else {
    throw GradleException("Could not find version.properties!")
}

// Extract values
val vMajor = versionProps["VERSION_MAJOR"].toString().toInt()
val vMinor = versionProps["VERSION_MINOR"].toString().toInt()
val vPatch = versionProps["VERSION_PATCH"].toString().toInt()
val vCode = versionProps["VERSION_CODE"].toString().toInt()
val vName = "$vMajor.$vMinor.$vPatch"
val groupIdVal = versionProps["GROUP_ID"].toString()

// Share with Sub-modules via 'extra'
extra.apply {
    set("versionCode", vCode)
    set("versionName", vName)
    set("groupId", groupIdVal)
}

// Apply common config to all subprojects
allprojects {
    group = groupIdVal
    version = vName
}

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.android.library) apply false
}

// One command for every test: `./gradlew checkAll`.
// `check` runs the JVM unit tests and lint of each module and needs no device.
// `connectedCheck` runs the instrumented tests on the connected device or emulator (API 26+).
tasks.register("checkAll") {
    group = "verification"
    description = "Runs unit tests, lint and instrumented tests (needs a device) for the library and the demo app."
    dependsOn(":jetoverlay:check", ":app:check", ":jetoverlay:connectedCheck", ":app:connectedCheck")
}

// ---------------------------------------------------------------------------------------------------------------
// Kotlin style (ktlint) and static analysis (detekt), run with the tools' own command-line programs, so no Gradle
// plugin has to support AGP's built-in Kotlin. `./gradlew kotlinStyle` runs both and `check` includes it;
// `./gradlew ktlintFormat` fixes what ktlint can. Findings that existed when the tools were added are listed in
// config/ktlint/baseline.xml and config/detekt/baseline.xml; new code has to pass.
// ---------------------------------------------------------------------------------------------------------------

val ktlint: Configuration by configurations.creating
val detektCli: Configuration by configurations.creating

dependencies {
    ktlint(libs.ktlint.cli) {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) }
    }
    detektCli(libs.detekt.cli)
}

val kotlinSources = listOf("jetoverlay/src", "app/src")
val ktlintBaseline = "config/ktlint/baseline.xml"

fun JavaExec.ktlint(vararg extra: String) {
    group = "verification"
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    // ktlint needs these opens on recent JDKs.
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args(listOf("--relative", "--baseline=$ktlintBaseline") + extra + kotlinSources.map { "$it/**/*.kt" })
    inputs.files(fileTree(".") { kotlinSources.forEach { include("$it/**/*.kt") } }, ".editorconfig")
}

tasks.register<JavaExec>("ktlintCheck") {
    description = "Checks the Kotlin sources against the style in .editorconfig."
    ktlint()
}

tasks.register<JavaExec>("ktlintFormat") {
    description = "Fixes what ktlint can fix in the Kotlin sources."
    ktlint("--format")
}

tasks.register<JavaExec>("detekt") {
    group = "verification"
    description = "Runs detekt's static analysis on the Kotlin sources."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    args(
        "--input", kotlinSources.joinToString(","),
        "--config", "config/detekt/detekt.yml",
        "--build-upon-default-config",
        "--baseline", "config/detekt/baseline.xml",
    )
}

tasks.register("detektBaseline", JavaExec::class) {
    group = "verification"
    description = "Writes every current detekt finding to config/detekt/baseline.xml."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    args(
        "--input", kotlinSources.joinToString(","),
        "--config", "config/detekt/detekt.yml",
        "--build-upon-default-config",
        "--baseline", "config/detekt/baseline.xml",
        "--create-baseline",
    )
}

tasks.register("kotlinStyle") {
    group = "verification"
    description = "Runs ktlint and detekt."
    dependsOn("ktlintCheck", "detekt")
}

subprojects {
    tasks.matching { it.name == "check" }.configureEach { dependsOn(rootProject.tasks.named("kotlinStyle")) }
}
