package org.apagar.shared.di

import android.content.Context
import org.apagar.shared.data.repository.InMemoryLocalModelSelectionRepository
import org.apagar.shared.data.repository.LocalModelSelectionRepository
import org.apagar.shared.data.service.AndroidSpeechEngine
import org.apagar.shared.data.service.LiteRtLlmEngine
import org.apagar.shared.data.service.MlKitLlmEngine
import org.apagar.shared.data.service.StubLlmEngine
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.repository.LocalModelSelectionRepository as SelectionRepository
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.presentation.ModelSetupHost
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Qualifier for the Gemini Nano engine, kept separate so the hybrid router can be built from both. */
private val geminiNanoEngine = named("geminiNano")

/** Qualifier for the Gemma fallback engine. */
private val gemmaEngine = named("gemma")
private const val GLOBAL_PROMPT = "global_prompt"

// Only the Android application host provides the microphone and the native loading screen.
val androidHostModule = module {
    single { ModelSetupHost() }
    factory<SpeechRecognitionEngine> { AndroidSpeechEngine(get()) }
}

actual val platformModule: Module = module {
    // On-device Gemini Nano via ML Kit GenAI Prompt API (AICore). Only runs on devices whose
    // hardware is on Google's supported matrix and which carry the AICore system service.
    // A chat ViewModel closes its engine on disposal. Never reuse its closed clients.
    factory<LlmEngine>(geminiNanoEngine) { MlKitLlmEngine() }

    // The user's choice of on-device model. It has to outlive the process, because re-downloading
    // a multi-gigabyte model after a preference was lost would waste the user's data allowance.
    single<SelectionRepository> {
        val context: android.content.Context? = getOrNull()
        if (context == null) {
            InMemoryLocalModelSelectionRepository()
        } else {
            LocalModelSelectionRepository(context)
        }
    }

    // On-device Gemma via LiteRT-LM, used when AICore is absent. The model is downloaded on demand.
    // The Android Context comes from the Koin Android host; it is absent in JVM unit tests, where
    // the engine reports itself as unavailable instead of failing the whole graph.
    factory<LlmEngine>(gemmaEngine) {
        val context: android.content.Context? = getOrNull()
        if (context == null) {
            StubLlmEngine()
        } else {
            LiteRtLlmEngine(
                context = context,
                config = get<GemmaModelConfig>(),
                selectionRepository = get<SelectionRepository>(),
            )
        }
    }

    // Prefer Gemini Nano, fall back to Gemma when the device cannot run Nano at all.
    factory<LlmEngine> {
        val preferences = getOrNull<Context>()?.getSharedPreferences("local_ai", Context.MODE_PRIVATE)
        HybridLlmEngine(
            primary = get(geminiNanoEngine),
            fallback = get(gemmaEngine),
            selection = get<SelectionRepository>(),
            initialPrompt = preferences?.getString(GLOBAL_PROMPT, null).orEmpty(),
            persistPrompt = { value ->
                preferences?.edit()?.putString(GLOBAL_PROMPT, value.ifEmpty { null })?.apply()
                preferences != null
            },
        )
    }
}
