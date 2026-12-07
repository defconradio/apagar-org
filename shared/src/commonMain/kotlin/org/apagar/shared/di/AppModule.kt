package org.apagar.shared.di

import org.apagar.shared.data.repository.LocalDebtDataRepositoryImpl
import org.apagar.shared.data.repository.SupabaseAuthRepository
import org.apagar.shared.data.repository.InMemoryEvaluationRecordRepository
import org.apagar.shared.data.repository.InMemorySessionStateRepository
import org.apagar.shared.data.repository.SupabaseInvoiceRepository
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.repository.AuthRepository
import org.apagar.shared.domain.repository.DebtDataRepository
import org.apagar.shared.domain.repository.EvaluationRecordRepository
import org.apagar.shared.domain.repository.InvoiceRepository
import org.apagar.shared.domain.repository.SessionStateRepository
import org.apagar.shared.domain.usecase.CalculateDebtInvoiceUseCase
import org.apagar.shared.domain.usecase.DetectContextDriftUseCase
import org.apagar.shared.domain.usecase.DiagnoseRootCauseUseCase
import org.apagar.shared.domain.usecase.EvaluateRunUseCase
import org.apagar.shared.domain.usecase.RecordEvaluationUseCase
import org.apagar.shared.domain.usecase.RecordSessionCheckpointUseCase
import org.apagar.shared.presentation.AuthViewModel
import org.apagar.shared.presentation.DebtQuizViewModel
import org.apagar.shared.presentation.InvoiceReceiptViewModel
import org.koin.dsl.module

val appModule = module {
    // Data Layer
    single<DebtDataRepository> { LocalDebtDataRepositoryImpl() }
    // GH-600 Domain 3: durable, resumable session state
    single<SessionStateRepository> { InMemorySessionStateRepository() }
    // GH-600 Domain 4: durable evaluation evidence
    single<EvaluationRecordRepository> { InMemoryEvaluationRecordRepository() }

    // Auth Config
    single<AuthConfig> {
        AuthConfig(
            supabaseUrl = getProperty(
                "SUPABASE_URL",
                "https://jdoemiefndhijmonsypn.supabase.co"
            ),
            publishableKey = getProperty(
                "SUPABASE_PUBLISHABLE_KEY",
                "sb_publishable_RPYfXeLEcMqG9cxA6sLkJw_uc-Hxt5I"
            )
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

    // GH-600 Domain 4: evaluation, error analysis, and tuning
    factory { DiagnoseRootCauseUseCase() }
    factory { EvaluateRunUseCase(diagnoseRootCause = get()) }
    factory { RecordEvaluationUseCase(repository = get(), evaluateRun = get()) }

    // Presentation Layer
    factory {
        DebtQuizViewModel(
            repository = get(),
            calculateDebtInvoiceUseCase = get()
        )
    }
    factory {
        AuthViewModel(
            repository = get(),
            config = get()
        )
    }
    factory {
        InvoiceReceiptViewModel(repository = get())
    }
}
