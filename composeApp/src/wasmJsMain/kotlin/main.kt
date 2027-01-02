import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import org.apagar.shared.App
import org.apagar.shared.di.initKoin
import org.apagar.shared.di.initLogger
import org.apagar.shared.presentation.ui.LocalOpenExternalUrl
import org.jetbrains.skiko.loadBytesFromPath
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js
import org.w3c.dom.HTMLElement

private const val FONT_TIMEOUT_MS = 1000L

@OptIn(ExperimentalWasmJsInterop::class)
private fun showPlayTestDialog(): Unit = js("document.getElementById('play-test').showModal()")

private fun openWebLink(url: String) {
    if (url == document.getElementById("play-install")?.getAttribute("href")) {
        showPlayTestDialog()
    } else {
        window.open(url, "_blank", "noopener,noreferrer")
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initLogger()
    initKoin()

    // Compose replaces its container's children. Keep the native dialog outside it.
    ComposeViewport(document.getElementById("app") as HTMLElement) {
        val fonts = LocalFontFamilyResolver.current
        val ready by produceState(false, fonts) {
            // Register the local fallback before Wasm caches the first text layout.
            runCatching {
                withTimeoutOrNull(FONT_TIMEOUT_MS) {
                    val emoji = loadBytesFromPath("/tweet-emoji.ttf")
                    fonts.preload(FontFamily(Font("TweetEmoji", emoji)))
                }
            }.onFailure { ensureActive() }
            value = true
        }
        if (!ready) return@ComposeViewport
        CompositionLocalProvider(LocalOpenExternalUrl provides ::openWebLink) {
            App()
        }
        LaunchedEffect(Unit) {
            document.getElementById("startup")?.remove()
        }
    }
}
