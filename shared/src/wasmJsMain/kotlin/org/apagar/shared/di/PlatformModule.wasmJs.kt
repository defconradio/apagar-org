package org.apagar.shared.di

import org.apagar.shared.data.service.BrowserLlmEngine
import org.apagar.shared.data.service.ChromePromptLlmEngine
import org.apagar.shared.data.service.WebModelSelection
import org.apagar.shared.data.service.isSecureContext
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    factory<LlmEngine> {
        HybridLlmEngine(
            primary = ChromePromptLlmEngine(),
            fallback = BrowserLlmEngine(),
            selection = WebModelSelection,
            initialInstructions = WebModelSelection.instructions(),
            persistInstructions = WebModelSelection::saveInstructions,
            unavailableSummary = if (isSecureContext()) {
                "No hay IA local disponible. Abre «Modelos locales» para ver qué necesita cada modelo."
            } else {
                "La IA local requiere HTTPS o localhost. Abre https://apagar.org en un navegador compatible."
            },
        )
    }
}
