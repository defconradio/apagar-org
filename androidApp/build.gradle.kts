import com.android.build.api.artifact.MultipleArtifact
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
}


val googleWebClientId = providers.gradleProperty("GOOGLE_ID").orElse(providers.environmentVariable("GOOGLE_ID")).orElse(providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText.map { text ->
    text.lineSequence().map { it.trim().removePrefix("export ") }.firstOrNull { it.substringBefore('=').trim() == "GOOGLE_ID" }?.substringAfter('=')?.trim()?.trim('"', '\'').orEmpty()
}).orElse("").get().takeIf { it.matches(Regex("[0-9]+-[A-Za-z0-9_-]+[.]apps[.]googleusercontent[.]com")) }.orEmpty()

val withNativeSymbols = providers.gradleProperty("nativeSymbols").isPresent

android {
    if (withNativeSymbols) {
        ndkVersion = "27.3.13750724"
        ndkPath = providers.environmentVariable("ANDROID_NDK_HOME").orNull
            ?: error("Set ANDROID_NDK_HOME to Android NDK r27d for -PnativeSymbols.")
    }
    compileSdk = 36
    namespace = "org.apagar.androidApp"

    defaultConfig {
        applicationId = "org.apagar.androidApp"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26 // Matches shared: ML Kit GenAI Prompt API (AICore) requires API 26+
        targetSdk = 36
        versionCode = 9
        versionName = "0.1.0-alpha.10"
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
    }

    buildTypes {
        getByName("release") {
            if (withNativeSymbols) ndk.debugSymbolLevel = "FULL"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    lint {
        abortOnError = true
    }

    packaging {
        jniLibs {
            keepDebugSymbols.add("**/libandroidx.graphics.path.so")
            keepDebugSymbols.add("**/libdatastore_shared_counter.so")
            // Already stripped by Google. Re-stripping changes ELF padding and makes
            // AGP emit a spurious .dbg with no symbols or line information.
            keepDebugSymbols.add("**/liblitertlm_jni.so")
            // LiteRT-LM 0.21 ships no 32-bit JNI bridge. Keep AndroidX on all ABIs.
            excludes += setOf(
                "lib/armeabi-v7a/libLiteRt.so",
                "lib/armeabi-v7a/libLiteRtClGlAccelerator.so",
                "lib/armeabi-v7a/liblitert_jni.so",
            )
        }
    }
}

abstract class PrepareNativeSymbols : Exec() {
    @get:OutputDirectory
    abstract val metadata: DirectoryProperty
}

// The checked-in JNI binaries are stripped. AGP cannot recover their DWARF itself.
if (withNativeSymbols) {
    androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
        val prepare = tasks.register<PrepareNativeSymbols>("prepareReleaseNativeSymbols") {
            val script = rootProject.file("scripts/prepare_android_symbols.sh")
            inputs.file(script)
            inputs.dir("src/main/jniLibs")
            inputs.files(rootProject.files("build/voice-tools/symbols", "build/llama-tools/symbols"))
            commandLine("bash", script)
            argumentProviders.add(CommandLineArgumentProvider { listOf(metadata.get().asFile.absolutePath) })
        }
        variant.artifacts.use(prepare).wiredWith(PrepareNativeSymbols::metadata)
            .toAppendTo(MultipleArtifact.NATIVE_DEBUG_METADATA)
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    // Shared KMP Module
    implementation(projects.shared)

    // Android Host & Compose Entry Point
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // Compose UI/Foundation used by MainActivity to draw the system-bar strips
    // (versions managed by the compose BOM declared below).
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)

    // Dependency Injection (Koin Android)
    implementation(libs.koin.android)

    // Native Google sign-in (Credential Manager + Google ID token)
    implementation(libs.androidx.credentials.core)
    implementation(libs.androidx.credentials.play)
    implementation(libs.google.identity)

    // Logging
    implementation(libs.napier)

    // Compose Tooling (Debug only)
    implementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)


    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.litertlm.android)
    androidTestImplementation(libs.kotlinx.coroutines.core)
    androidTestImplementation(libs.androidx.espresso.core)

    // Static Analysis
    detektPlugins(libs.compose.rules.detekt)
}

detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(rootProject.files("config/detekt/detekt.yml"))
    baseline = rootProject.file("config/detekt/detekt-baseline.xml")
    source.setFrom(files("src/main/java"))
}