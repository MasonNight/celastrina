import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuiltArtifactsLoader
import dev.celastrina.build.ApkArtwork
import dev.celastrina.build.ReleaseVersion
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile
import javax.inject.Inject

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath(libs.celastrina.build.logic) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// The project TMDB key is a build input, never committed: -PTMDB_API_KEY=..., a line in
// ~/.gradle/gradle.properties, or the TMDB_API_KEY environment variable (how CI passes it).
val tmdbApiKey: String = providers.gradleProperty("TMDB_API_KEY")
    .orElse(providers.environmentVariable("TMDB_API_KEY"))
    .getOrElse("")

// A release build: the release workflow passes the tag that started it (-PreleaseTag=v1.2.3) and every earlier
// release's tag (-PreleasedTags=v1.2.2,v1.2.1). The tag sets the version, and must be higher than every earlier release.
val releaseVersion: ReleaseVersion? = providers.gradleProperty("releaseTag").orNull?.let { tag ->
    val released = providers.gradleProperty("releasedTags").getOrElse("").split(',').map(String::trim).filter(String::isNotEmpty)
    try {
        ReleaseVersion.nextRelease(tag, released)
    } catch (e: IllegalArgumentException) {
        throw GradleException(e.message!!, e)
    }
}

// Published Nightly uses the debug identity with persistent signing, never the local debug key.
val nightlyVersion = providers.gradleProperty("nightlyVersion").orNull
val nightlyCode = providers.gradleProperty("nightlyCode").orNull?.toIntOrNull()
require((nightlyVersion == null) == (nightlyCode == null)) { "Pass nightlyVersion and nightlyCode together" }
if (nightlyVersion != null) {
    require(releaseVersion == null && !providers.gradleProperty("isolatedDeviceCheck").getOrElse("false").toBoolean())
    require(Regex("""\d{4}-\d{2}-\d{2}\.[1-9]\d*-[0-9a-f]{12}""").matches(nightlyVersion))
    require(nightlyCode != null && nightlyCode in 1..2_100_000_000)
    require(nightlyVersion.substringAfter('.').substringBefore('-') == nightlyCode.toString())
}

// The release signing key, which only the release workflow has (docs/release-keystore.md). Without it the release APK
// is left unsigned; the CI gates sign it with a throwaway key.
val releaseKeystore: String? = providers.environmentVariable("CELASTRINA_KEYSTORE").orNull
val releaseKeystoreSecrets = listOf("CELASTRINA_KEYSTORE_PASSWORD", "CELASTRINA_KEY_ALIAS", "CELASTRINA_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull }
val isolatedDeviceCheck = providers.gradleProperty("isolatedDeviceCheck").map(String::toBoolean).getOrElse(false)

android {
    namespace = "dev.celastrina.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.celastrina"
        minSdk = 25
        targetSdk = 35
        versionCode = nightlyCode ?: releaseVersion?.code ?: 1
        versionName = nightlyVersion ?: releaseVersion?.name ?: "0.0.0"
        manifestPlaceholders["appName"] = "Celastrina"
        manifestPlaceholders["appIcon"] = "@mipmap/ic_launcher"
        manifestPlaceholders["appBanner"] = "@drawable/banner"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "TMDB_API_KEY", "\"${tmdbApiKey.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = releaseKeystoreSecrets["CELASTRINA_KEYSTORE_PASSWORD"]
                keyAlias = releaseKeystoreSecrets["CELASTRINA_KEY_ALIAS"]
                keyPassword = releaseKeystoreSecrets["CELASTRINA_KEY_PASSWORD"]
                // minSdk 25 verifies v2; Fire OS 8 refuses v1-only APKs. v3 lets the key be rotated later.
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    // The emulator gate runs the instrumented tests against the minified release APK: -PtestBuildType=release.
    testBuildType = providers.gradleProperty("testBuildType").getOrElse("debug")

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (testBuildType == "release") proguardFiles("proguard-instrumentation.pro")
            signingConfig = signingConfigs.findByName("release")
            if (isolatedDeviceCheck) {
                applicationIdSuffix = ".devicecheck"
                manifestPlaceholders["appName"] = "Celastrina Release Test"
            }
        }
        debug {
            manifestPlaceholders["appIcon"] = "@drawable/nightly_icon"
            manifestPlaceholders["appBanner"] = "@drawable/nightly_banner"
            applicationIdSuffix = if (isolatedDeviceCheck) ".debug.devicecheck" else ".debug"
            if (nightlyVersion != null) {
                versionNameSuffix = null
                signingConfig = signingConfigs.findByName("release")
            }
            manifestPlaceholders["appName"] = if (isolatedDeviceCheck) "Celastrina Debug Test" else "Celastrina Nightly"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // Celastrina ships no native code. Compose's ui-graphics pulls in androidx.graphics:graphics-path,
        // whose .so backs Path.iterator() below API 34 and is loaded only when that is called. Nothing in
        // Celastrina iterates Paths; if a future dependency does, it fails loudly with UnsatisfiedLinkError.
        jniLibs.excludes += "lib/*/libandroidx.graphics.path.so"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        // Lint fails the build on any warning. "A newer version exists" is news, not a defect, and would turn CI red
        // whenever a library ships.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        // The shape rule is for phone launchers. Fire OS shows a sideloaded app's square icon whole in its tile, where
        // a full-bleed square looks right and a transparent margin shows the launcher's grey through.
        disable += "IconLauncherShape"
    }
}

/**
 * Checks a built APK against the platform rules every Celastrina build must keep: no native code, minSdk 25,
 * a LEANBACK_LAUNCHER activity, and leanback and touchscreen declared not required. A release APK must also carry
 * a baseline profile, without which home janks on the AFTTI43 until the app is AOT-compiled. `check` runs it on the
 * debug APK; the release pipeline runs `verifyReleaseApk`.
 */
abstract class VerifyApk : DefaultTask() {
    @get:Input abstract val expectedVersionName: Property<String>
    @get:Input abstract val expectedVersionCode: Property<Int>
    @get:Input abstract val expectedPackage: Property<String>
    @get:Input abstract val expectedLabel: Property<String>
    @get:Input abstract val nightlyArtwork: Property<Boolean>
    @get:Input abstract val needsBaselineProfile: Property<Boolean>
    @get:InputFiles abstract val apkFolder: DirectoryProperty
    @get:Internal abstract val artifactsLoader: Property<BuiltArtifactsLoader>
    @get:InputFile abstract val aapt2: RegularFileProperty

    @TaskAction
    fun verify() {
        val apks = checkNotNull(artifactsLoader.get().load(apkFolder.get())) { "No APK in ${apkFolder.get()}" }
            .elements.map { File(it.outputFile) }
        val problems = apks.flatMap { apk -> problemsIn(apk).map { "${apk.name}: $it" } }
        if (problems.isNotEmpty()) throw GradleException("APK breaks Celastrina's platform rules:\n" + problems.joinToString("\n"))
    }

    private fun problemsIn(apk: File): List<String> {
        val entries = ZipFile(apk).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        val nativeCode = entries.filter { it.startsWith("lib/") }
        fun dump(vararg arguments: String): String = ByteArrayOutputStream().also { out ->
            val process = ProcessBuilder(listOf(aapt2.get().asFile.path, "dump") + arguments).redirectErrorStream(true).start()
            process.inputStream.copyTo(out)
            check(process.waitFor() == 0) { "aapt2 failed on $apk: $out" }
        }.toString()
        val badging = dump("badging", apk.path)
        val manifest = dump("xmltree", apk.path, "--file", "AndroidManifest.xml")
        val resources = dump("resources", apk.path)
        return buildList {
            if ("versionName='${expectedVersionName.get()}'" !in badging) add("unexpected versionName")
            if ("versionCode='${expectedVersionCode.get()}'" !in badging) add("unexpected versionCode")
            val packageName = Regex("""^package: name='([^']+)'""", RegexOption.MULTILINE).find(badging)?.groupValues?.get(1)
            if (packageName != expectedPackage.get()) add("package is $packageName, expected ${expectedPackage.get()}")
            if ("application-label:'${expectedLabel.get()}'" !in badging) add("missing application label ${expectedLabel.get()}")
            addAll(ApkArtwork.problems(nightlyArtwork.get(), manifest, resources, entries.toSet()))
            nativeCode.forEach { add("contains native code $it (Celastrina ships none; see the packaging block)") }
            // aapt2 34 prints sdkVersion:'25', aapt2 35 prints minSdkVersion:'25'.
            val minSdk = Regex("""^(?:min)?[sS]dkVersion:'(\d+)'""", RegexOption.MULTILINE).find(badging)?.groupValues?.get(1)
            if (minSdk != "25") add("minSdk is $minSdk, not 25")
            if ("leanback-launchable-activity:" !in badging) add("no LEANBACK_LAUNCHER activity")
            if ("uses-feature-not-required: name='android.software.leanback'" !in badging) add("leanback is not declared not-required")
            if ("uses-feature-not-required: name='android.hardware.touchscreen'" !in badging) add("touchscreen is not declared not-required")
            if (needsBaselineProfile.get() && "assets/dexopt/baseline.prof" !in entries) add("no baseline profile (assets/dexopt/baseline.prof)")
        }
    }
}

/**
 * Packages the test Extension Repository as instrumented test assets.
 */
abstract class ExtensionTestAssets : DefaultTask() {
    @get:InputFiles abstract val testRepository: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @get:Inject abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            into(outputDir)
            from(testRepository) { into("test-repository") }
        }
    }
}

val extensionTestRepository: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

val extensionTestAssets = tasks.register<ExtensionTestAssets>("extensionTestAssets") {
    testRepository.from(extensionTestRepository)
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

androidComponents {
    onVariants { variant ->
        tasks.register<VerifyApk>("verify${variant.name.replaceFirstChar(Char::uppercase)}Apk") {
            group = "verification"
            description = "Checks the ${variant.name} APK against Celastrina's platform rules."
            expectedVersionName.set(nightlyVersion ?: releaseVersion?.name ?: "0.0.0")
            expectedVersionCode.set(nightlyCode ?: releaseVersion?.code ?: 1)
            expectedPackage.set("dev.celastrina" + when {
                variant.buildType == "debug" && isolatedDeviceCheck -> ".debug.devicecheck"
                variant.buildType == "debug" -> ".debug"
                isolatedDeviceCheck -> ".devicecheck"
                else -> ""
            })
            expectedLabel.set(when {
                variant.buildType == "debug" && isolatedDeviceCheck -> "Celastrina Debug Test"
                variant.buildType == "debug" -> "Celastrina Nightly"
                isolatedDeviceCheck -> "Celastrina Release Test"
                else -> "Celastrina"
            })
            nightlyArtwork.set(variant.buildType == "debug")
            needsBaselineProfile.set(variant.buildType == "release")
            apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
            artifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            aapt2.set(
                androidComponents.sdkComponents.sdkDirectory.map {
                    // The SDK ships aapt2.exe on Windows, where Build from source (INSTALL.md) may run.
                    val aapt2Name = if (System.getProperty("os.name").startsWith("Windows")) "aapt2.exe" else "aapt2"
                    it.file("build-tools/${android.buildToolsVersion}/$aapt2Name")
                },
            )
        }
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(extensionTestAssets, ExtensionTestAssets::outputDir)
    }
}

tasks.named("check") { dependsOn("verifyDebugApk") }

// Run by the release workflow with -PreleaseTag (and -PreleasedTags): fails on a tag that isn't the next release, and
// prints the version it names.
tasks.register("printReleaseVersion") {
    description = "Prints the version -PreleaseTag names, after checking it is higher than every -PreleasedTags release."
    val name = checkNotNull(releaseVersion) { "Pass -PreleaseTag=vMAJOR.MINOR.PATCH" }.name
    doLast { println(name) }
}

// A release build can't go without the project TMDB key or the signing key.
val verifyReleaseInputs by tasks.registering {
    description = "Fails a release build (-PreleaseTag) that lacks TMDB_API_KEY or the signing key."
    val missing = buildList {
        if (tmdbApiKey.isBlank()) add("TMDB_API_KEY")
        if (releaseKeystore.isNullOrBlank()) add("CELASTRINA_KEYSTORE")
        releaseKeystoreSecrets.filterValues { it.isNullOrEmpty() }.keys.forEach(::add)
    }
    doLast { if (missing.isNotEmpty()) throw GradleException("A release build needs ${missing.joinToString()}") }
}
if (releaseVersion != null || nightlyVersion != null) tasks.named("preBuild") { dependsOn(verifyReleaseInputs) }

dependencies {
    implementation(project(":core"))
    // Bundled for Extensions to link against (ADR 0001); the app's shims extend it.
    implementation(libs.cloudstream.library)
    // Some Extensions link AppCompat and Fragment types while registering their providers.
    implementation(libs.appcompat)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.coil.compose)
    // Installs the baseline profile (src/main/baseline-prof.txt merged with the libraries' own) on first launch.
    implementation(libs.profileinstaller)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)
    implementation(libs.okhttp)

    testImplementation(kotlin("test-junit"))

    extensionTestRepository(project(path = ":test-extension", configuration = "testRepositoryElements"))

    // Seam 2: drives the configuration ContentProvider on a device the way the agent does. Run on the TV with
    // `connectedDebugAndroidTest`. CI's emulator runs ExtensionLoadingTest against the minified release APK.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(kotlin("test-junit"))
    // CloudStream's shared HTTP client, which ExtensionLoadingTest routes to recordings; the app has it at run time.
    androidTestImplementation(libs.nicehttp)
}
