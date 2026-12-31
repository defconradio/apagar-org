package org.apagar.androidApp

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.apagar.shared.App
import org.apagar.shared.presentation.ModelSetupHost
import org.apagar.shared.presentation.LocalGoogleSignIn
import org.apagar.shared.domain.service.AndroidAuthBrowserBridge
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.koin.android.ext.android.inject

/** Opacity of the ink used to tint the system-bar strips. */
private const val SYSTEM_BAR_ALPHA = 0.92f

class MainActivity : ComponentActivity() {
    private val modelSetup by inject<ModelSetupHost>()
    private var opening: ModelSetupHost.Window? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // White system icons: the strips drawn below fill the system-bar areas with the ink color,
        // the same color as the in-app footer.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) AndroidAuthBrowserBridge.handleCallbackUri(intent?.dataString)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                modelSetup.active.filterNotNull().collect { request ->
                    opening = request
                    startActivity(Intent(this@MainActivity, ModelLoadingActivity::class.java))
                }
            }
        }

        // Debug signing keys need not be registered for native Google sign-in; use browser OAuth.
        val googleSignIn = if (BuildConfig.DEBUG) null else AndroidGoogleSignIn(this)
        setContent {
            CompositionLocalProvider(LocalGoogleSignIn provides googleSignIn) {
                Box(modifier = Modifier.fillMaxSize()) {
                    App()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(HeroInk.copy(alpha = SYSTEM_BAR_ALPHA))
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsBottomHeight(WindowInsets.navigationBars)
                            .background(HeroInk.copy(alpha = SYSTEM_BAR_ALPHA))
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        opening?.chatStopped()
        opening = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AndroidAuthBrowserBridge.handleCallbackUri(intent.dataString)
    }
}
