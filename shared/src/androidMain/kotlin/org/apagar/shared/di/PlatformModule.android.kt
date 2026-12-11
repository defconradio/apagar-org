package org.apagar.shared.di

import org.apagar.shared.data.service.MlKitLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    // On-device Gemini Nano via ML Kit GenAI Prompt API (AICore).
    single<LlmEngine> { MlKitLlmEngine() }
}
