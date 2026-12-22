package org.apagar.shared.di

import org.apagar.shared.data.service.LiteRtLlmEngine
import org.apagar.shared.data.service.MlKitLlmEngine
import org.apagar.shared.data.service.StubLlmEngine
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Qualifier for the Gemini Nano engine, kept separate so the hybrid router can be built from both. */
private val geminiNanoEngine = named("geminiNano")

/** Qualifier for the Gemma fallback engine. */
private val gemmaEngine = named("gemma")

actual val platformModule: Module = module {
    // On-device Gemini Nano via ML Kit GenAI Prompt API (AICore). Only runs on devices whose
    // hardware is on Google's supported matrix and which carry the AICore system service.
    single<LlmEngine>(geminiNanoEngine) { MlKitLlmEngine() }

    // On-device Gemma via LiteRT-LM, used when AICore is absent. The model is downloaded on demand.
    // The Android Context comes from the Koin Android host; it is absent in JVM unit tests, where
    // the engine reports itself as unavailable instead of failing the whole graph.
    single<LlmEngine>(gemmaEngine) {
        val context: android.content.Context? = getOrNull()
        if (context == null) {
            StubLlmEngine()
        } else {
            LiteRtLlmEngine(
                context = context,
                modelUrl = get<GemmaModelConfig>().modelUrl,
            )
        }
    }

    // Prefer Gemini Nano, fall back to Gemma when the device cannot run Nano at all.
    single<LlmEngine> {
        HybridLlmEngine(
            primary = get(geminiNanoEngine),
            fallback = get(gemmaEngine),
        )
    }
}
