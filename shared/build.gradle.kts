import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.detekt)
}

kotlin {
    jvmToolchain(21)

    // AGP 9: the Android-KMP library plugin replaces androidTarget {} + com.android.library;
    // all Android configuration now lives under kotlin {} instead of a top-level android {} block.
    androidLibrary {
        namespace = "org.apagar.shared"
        compileSdk = 35
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    jvm()

    val xcf = XCFramework("Shared")
    // iOS Intel simulator (iosX64) is omitted: Compose Multiplatform 1.13 no longer publishes
    // iosX64 artifacts, so only arm64 device + Apple-silicon simulator targets are supported.
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
            xcf.add(this)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.koin.core)
            implementation(libs.napier)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.androidx.navigation.compose)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.koin.test)
        }

        androidMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)
        }

        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.datastore.preferences)
        }

        jvmMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.datastore.preferences)
        }

        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "org.apagar.shared.resources"
}

// AGP 9: the top-level android {} block is replaced by kotlin.androidLibrary {} above.
// minSdk lives there too; keep the Android unit-test task wiring below.
// Configure JVM and Android Unit Tests to run across 8 cores
tasks.withType<Test>().configureEach {
    maxParallelForks = 6
}

// GH-600 Domain 4 lint signal: generic detekt with its default rules.
detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(rootProject.files("config/detekt/detekt.yml"))
    // Standard adoption pattern: baseline existing findings so the gate passes today and fails only
    // on new debt. Regenerate with `./gradlew :shared:detektBaseline`.
    baseline = rootProject.file("config/detekt/detekt-baseline.xml")
    // The detekt plugin does not auto-discover Kotlin Multiplatform source sets; point it at them.
    source.setFrom(
        files(
            "src/commonMain/kotlin",
            "src/androidMain/kotlin",
            "src/iosMain/kotlin",
            "src/jvmMain/kotlin",
            "src/wasmJsMain/kotlin",
        )
    )
}
