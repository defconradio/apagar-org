package org.apagar.shared.di

import org.apagar.shared.data.repository.InMemoryEvaluationRecordRepository
import org.apagar.shared.data.repository.InMemoryHandoffRepository
import org.apagar.shared.data.repository.InMemorySessionStateRepository
import org.apagar.shared.data.repository.LocalDebtDataRepositoryImpl
import org.apagar.shared.data.repository.SupabaseAuthRepository
import org.apagar.shared.data.repository.SupabaseInvoiceRepository
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.repository.AuthRepository
import org.apagar.shared.domain.repository.DebtDataRepository
import org.apagar.shared.domain.repository.EvaluationRecordRepository
import org.apagar.shared.domain.repository.HandoffRepository
import org.apagar.shared.domain.repository.InvoiceRepository
import org.apagar.shared.domain.repository.SessionStateRepository
import org.apagar.shared.domain.usecase.CalculateDebtInvoiceUseCase
import org.apagar.shared.domain.usecase.ConsolidateHandoffsUseCase
import org.apagar.shared.domain.usecase.DetectContextDriftUseCase
import org.apagar.shared.domain.usecase.DetectOwnershipConflictsUseCase
import org.apagar.shared.domain.usecase.DiagnoseRootCauseUseCase
import org.apagar.shared.domain.usecase.EvaluatePreToolUseUseCase
import org.apagar.shared.domain.usecase.EvaluateRunUseCase
import org.apagar.shared.domain.usecase.ExtractGitPushUseCase
import org.apagar.shared.domain.usecase.PlanOrchestrationUseCase
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.domain.usecase.RecordEvaluationUseCase
import org.apagar.shared.domain.usecase.RecordSessionCheckpointUseCase
import org.apagar.shared.domain.usecase.SelectGuardrailControlUseCase
import org.apagar.shared.presentation.AuthViewModel
import org.apagar.shared.presentation.DebtQuizViewModel
import org.apagar.shared.presentation.InvoiceReceiptViewModel
import org.apagar.shared.presentation.LocalInferenceViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val appModule = module {
    // Data Layer
    single<DebtDataRepository> { LocalDebtDataRepositoryImpl() }
    // GH-600 Domain 3: durable, resumable session state
    single<SessionStateRepository> { InMemorySessionStateRepository() }
    // GH-600 Domain 4: durable evaluation evidence
    single<EvaluationRecordRepository> { InMemoryEvaluationRecordRepository() }
    // GH-600 Domain 5: multi-agent handoff persistence
    single<HandoffRepository> { InMemoryHandoffRepository() }

    // Auth Config
    single<AuthConfig> {
        AuthConfig(
            supabaseUrl = getProperty(
                "SUPABASE_URL",
                getProperty(
                    "NEXT_PUBLIC_SUPABASE_URL",
                    "https://jdoemiefndhijmonsypn.supabase.co"
                )
            ),
            publishableKey = getProperty(
                "SUPABASE_PUBLISHABLE_KEY",
                getProperty(
                    "NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY",
                    "sb_publishable_RPYfXeLEcMqG9cxA6sLkJw_uc-Hxt5I"
                )
            )
        )
    }

    // Local fallback model selection. Blank means "pick the best option this device can run";
    // GEMMA_MODEL_ID pins a specific catalogue entry and GEMMA_MODEL_URL overrides the download
    // source outright, for deployments that mirror the file themselves.
    single<GemmaModelConfig> {
        GemmaModelConfig(
            modelId = getProperty("GEMMA_MODEL_ID", ""),
            modelUrl = getProperty("GEMMA_MODEL_URL", ""),
        )
    }

    // AuthRepository with Supabase implementation
    single<AuthRepository> {
        SupabaseAuthRepository(
            client = get(),
            config = get()
        )
    }

    single<InvoiceRepository> {
        SupabaseInvoiceRepository(
            client = get(),
            config = get()
        )
    }

    // Domain Layer
    factory { CalculateDebtInvoiceUseCase() }
    factory { RecordSessionCheckpointUseCase(repository = get()) }
    factory { DetectContextDriftUseCase() }

    // Local-only on-device inference (Gemini Nano); LlmEngine is provided per platform.
    factory { PrepareLocalInferenceUseCase(engine = get()) }

    // GH-600 Domain 4: evaluation, error analysis, and tuning
    factory { DiagnoseRootCauseUseCase() }
    factory { EvaluateRunUseCase(diagnoseRootCause = get()) }
    factory { RecordEvaluationUseCase(repository = get(), evaluateRun = get()) }

    // GH-600 Domain 5: multi-agent coordination
    factory { DetectOwnershipConflictsUseCase() }
    factory { PlanOrchestrationUseCase() }
    factory { ConsolidateHandoffsUseCase() }

    // GH-600 Domain 6: guardrails and accountability
    factory { ExtractGitPushUseCase() }
    factory { EvaluatePreToolUseUseCase(extractGitPush = get()) }
    factory { SelectGuardrailControlUseCase() }

    // Presentation Layer (lifecycle-scoped via koin-compose-viewmodel)
    viewModelOf(::DebtQuizViewModel)
    // The PKCE factory is bound explicitly: viewModelOf(::AuthViewModel) would resolve it as a
    // Koin dependency and ignore its Kotlin default argument.
    viewModel { AuthViewModel(repository = get()) }
    viewModelOf(::InvoiceReceiptViewModel)
    viewModel { LocalInferenceViewModel(get(), getOrNull(), getOrNull()) }
}
