package org.apagar.shared

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.apagar.shared.di.initKoin
import org.apagar.shared.domain.repository.DebtDataRepository
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.CalculateDebtInvoiceUseCase
import org.apagar.shared.presentation.AuthViewModel
import org.apagar.shared.presentation.DebtQuizViewModel
import org.apagar.shared.presentation.InvoiceReceiptViewModel
import org.apagar.shared.presentation.LocalInferenceViewModel
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KoinModuleTest {

    private val testDispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        // Koin alone does not clear the ViewModel's process-wide auth callback listeners.
        store.clear()
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test
    fun reopeningChatDoesNotReuseTheClosedEngine() {
        val koin = initKoin {}.koin
        val first = koin.get<LlmEngine>()
        first.close()
        val second = koin.get<LlmEngine>()
        assertNotSame(first, second)
        second.close()
    }

    @Test
    fun koinResolvesCoreAndAppDependencies() {
        val koinApp = initKoin {}
        val json: Json = koinApp.koin.get()
        val httpClient: HttpClient = koinApp.koin.get()
        val repository: DebtDataRepository = koinApp.koin.get()
        val useCase: CalculateDebtInvoiceUseCase = koinApp.koin.get()
        val viewModel: DebtQuizViewModel = koinApp.koin.get()
        val authViewModel = ViewModelProvider.create(
            store,
            viewModelFactory { initializer { koinApp.koin.get<AuthViewModel>() } },
        )[AuthViewModel::class]
        val invoiceViewModel: InvoiceReceiptViewModel = koinApp.koin.get()
        val localInferenceViewModel: LocalInferenceViewModel = koinApp.koin.get()

        assertNotNull(json)
        assertNotNull(httpClient)
        assertTrue(repository.getCountries().isNotEmpty())
        assertNotNull(useCase)
        assertNotNull(viewModel)
        assertNotNull(authViewModel)
        assertNotNull(invoiceViewModel)
        assertNotNull(localInferenceViewModel)

        viewModel.stopTicker()
        httpClient.close()
    }
}
