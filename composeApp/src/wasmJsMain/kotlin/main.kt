import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import org.apagar.shared.App
import org.apagar.shared.di.initKoin
import org.apagar.shared.di.initLogger
import org.apagar.shared.presentation.ui.LocalOpenExternalUrl
import kotlinx.browser.document
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initLogger()
    initKoin()

    ComposeViewport(document.body!!) {
        CompositionLocalProvider(
            LocalOpenExternalUrl provides { url: String ->
                window.open(url, "_blank", "noopener,noreferrer")
                Unit
            },
        ) {
            App()
        }
        LaunchedEffect(Unit) {
            document.getElementById("startup")?.remove()
        }
    }
}
