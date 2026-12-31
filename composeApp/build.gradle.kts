import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
}
kotlin {
    val projectDirPath = project.projectDir.path
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "composeApp.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                    static(projectDirPath)
                }
            }
        }
        binaries.executable()
    }
    sourceSets {
        wasmJsMain { resources.srcDir(rootProject.file("shared/gguf")) }
        wasmJsMain.dependencies {
            implementation(npm("@wllama/wllama", "4.1.0"))
            implementation(npm("@wllama/wllama-compat", "4.1.0"))
            implementation(npm("@noble/hashes", "2.5.1"))
            implementation(npm("@mlc-ai/web-llm", "0.2.89"))
            implementation(projects.shared)
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
        }
    }
}
detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(rootProject.files("config/detekt/detekt.yml"))
    baseline = rootProject.file("config/detekt/detekt-baseline.xml")
    source.setFrom(files("src/wasmJsMain/kotlin"))
}
dependencies {
    detektPlugins(libs.compose.rules.detekt)
}
