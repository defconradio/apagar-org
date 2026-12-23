package org.apagar.shared.di

import org.apagar.shared.data.service.StubLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    // iOS on-device model is out of scope; the stub keeps Android/iOS DI parity.
    factory<LlmEngine> { StubLlmEngine() }
}
