import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import org.apagar.shared.App
import org.apagar.shared.WebHomeActions
import org.apagar.shared.di.initKoin
import org.apagar.shared.di.initLogger
import org.apagar.shared.presentation.ui.WebChatLauncher
import org.apagar.shared.presentation.ui.WebHomeLinks
import kotlinx.browser.document
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initLogger()
    initKoin()

    ComposeViewport(document.body!!) {
        App(
            homeLinks = WebHomeActions(
                links = { WebHomeLinks() },
                launcher = { WebChatLauncher(it) },
                replaceRoute = { route ->
                    window.history.replaceState(
                        null,
                        "",
                        if (route.isEmpty()) {
                            window.location.pathname + window.location.search
                        } else {
                            "#$route"
                        }
                    )
                },
            )
        )
    }
}
