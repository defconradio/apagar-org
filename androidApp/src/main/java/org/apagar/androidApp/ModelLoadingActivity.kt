package org.apagar.androidApp

import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.apagar.shared.presentation.ModelSetupHost
import org.apagar.shared.presentation.ModelSetupProgress
import org.apagar.shared.presentation.SetupStage
import org.apagar.shared.presentation.initializationPulse
import org.koin.android.ext.android.inject

/** Opaque, software-rendered window. No Compose or frame-by-frame animations during OpenCL setup. */
class ModelLoadingActivity : ComponentActivity() {
    private val host by inject<ModelSetupHost>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.model_loading)
        onBackPressedDispatcher.addCallback(this) {
            // JNI initialization cannot be interrupted. Only the optional voice step is cancellable.
            host.active.value?.let { if (it.progress.value.stage == SetupStage.VOICE) it.cancelVoice() }
        }
        lifecycleScope.launch {
            host.active.collectLatest { session ->
                if (session == null) {
                    finish()
                } else {
                    session.progress.collectLatest { render(session, it) }
                }
            }
        }
    }

    private suspend fun render(session: ModelSetupHost.Window, state: ModelSetupProgress) {
        val downloading = state.stage == SetupStage.DOWNLOAD
        val voice = state.stage == SetupStage.VOICE
        findViewById<TextView>(R.id.model_name).text = state.name
        val status = findViewById<TextView>(R.id.model_status)
        status.text = if (downloading) withPercent(state.label, state.percent) else state.label
        findViewById<ProgressBar>(R.id.model_progress).apply {
            isVisible = downloading || voice
            progress = if (voice) max else state.percent ?: 0
        }
        findViewById<TextView>(R.id.voice_status).apply {
            isVisible = state.includeVoice
            text = if (voice) withPercent(state.voiceLabel, state.percent) else state.voiceLabel
        }
        findViewById<ProgressBar>(R.id.voice_progress).apply {
            isVisible = state.includeVoice
            progress = if (voice) state.percent ?: 0 else 0
        }
        findViewById<View>(R.id.cancel_voice).apply {
            isVisible = voice
            setOnClickListener { session.cancelVoice() }
        }
        val dot = findViewById<View>(R.id.loading_dot)
        dot.isVisible = state.stage == SetupStage.INITIALIZE
        if (dot.isVisible) {
            status.doOnPreDraw { it.post { session.initializationDrawn() } }
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                initializationPulse.collect { opacity -> dot.alpha = opacity }
            }
        }
    }

    private fun withPercent(label: String, percent: Int?) =
        if (percent == null) label else getString(R.string.setup_percent, label, percent)
}
