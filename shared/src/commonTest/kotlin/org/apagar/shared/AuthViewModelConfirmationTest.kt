package org.apagar.shared

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.AuthProvider
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.AuthSession
import org.apagar.shared.domain.model.AuthUser
import org.apagar.shared.domain.model.SavedAccount
import org.apagar.shared.domain.model.withoutUser
import org.apagar.shared.domain.model.ResendConfirmationResult
import org.apagar.shared.domain.repository.AuthRepository
import org.apagar.shared.domain.service.PkceCallback
import org.apagar.shared.domain.service.PkceChallenge
import org.apagar.shared.presentation.AuthUiState
import org.apagar.shared.presentation.AuthViewModel
import org.apagar.shared.presentation.DeletionState
import org.apagar.shared.presentation.GoogleSignIn
import org.apagar.shared.presentation.GoogleSignInResult
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Covers the email-confirmation flow: signup that needs confirmation parks the UI on the
 * confirmation screen, resend reports its outcome, and sign-in on an unconfirmed account
 * lands on the same screen instead of a generic error.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelConfirmationTest {

    private val testDispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()

    private fun createViewModel(
        repository: AuthRepository,
        pkceChallengeFactory: suspend () -> PkceChallenge? = testPkce,
        initialAccounts: AccountStoreState = AccountStoreState(),
        openProvider: (String) -> Boolean = { false },
    ): AuthViewModel = ViewModelProvider.create(
        store,
        viewModelFactory {
            initializer { AuthViewModel(repository, pkceChallengeFactory, initialAccounts, openProvider) }
        },
    )[AuthViewModel::class]

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        // Unregister platform callbacks before removing the dispatcher used by viewModelScope.
        try {
            store.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Deterministic stand-in for the wasm factory, which awaits a real `crypto.subtle` promise. */
    private val testPkce = suspend {
        PkceChallenge(codeVerifier = "verifier-1", codeChallenge = "challenge-1")
    }

    private class FakeAuthRepository(
        var signUpResult: AuthResult = AuthResult.ConfirmationRequired("pending@apagar.org"),
        var signInResult: AuthResult = AuthResult.Failure("Correo o contraseña incorrectos."),
        var resendResult: ResendConfirmationResult = ResendConfirmationResult.Sent,
    ) : AuthRepository {
        var resendCalls: Int = 0
        var lastResendEmail: String? = null

        var lastSignupChallenge: String? = null
        var exchanges = 0

        var googleRequest: Pair<String, String>? = null
        var restoreFailure: AuthResult.Failure? = null

        override suspend fun signInWithGoogle(idToken: String, nonce: String): AuthResult {
            googleRequest = idToken to nonce
            return signInResult
        }

        var deleteRequest: Pair<String, String>? = null
        var deleteCalls = 0
        var deleteResult: Result<Unit> = Result.success(Unit)

        override suspend fun deleteAccount(userId: String, accessToken: String): Result<Unit> {
            deleteCalls++
            deleteRequest = userId to accessToken
            return deleteResult
        }

        override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult {
            exchanges++
            return if (authCode == "callback" && codeVerifier == "verifier-1") {
                AuthResult.Success(AuthSession("test-session", "", null))
            } else {
                AuthResult.Failure("Invalid callback")
            }
        }

        override suspend fun signUpWithEmail(
            email: String,
            password: String,
            codeChallenge: String?,
            redirectTo: String?,
        ): AuthResult {
            lastSignupChallenge = codeChallenge
            return signUpResult
        }

        override suspend fun signInWithEmail(email: String, password: String): AuthResult = signInResult

        override suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult {
            resendCalls++
            lastResendEmail = email
            return resendResult
        }

        override suspend fun getUser(accessToken: String): AuthResult =
            restoreFailure ?: AuthResult.Success(
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = "",
                    user = AuthUser("user-1", "user@apagar.org"),
                ),
            )

        override fun getOAuthLoginUrl(
            provider: String,
            redirectTo: String,
            codeChallenge: String?
        ): String =
            "https://example.supabase.co/auth/v1/authorize?provider=$provider"

        override fun isConfigured(): Boolean = true
    }

    @Test
    fun providerCallbackSignsInWithoutASecondClick() = runTest(testDispatcher) {
        val repository = FakeAuthRepository()
        var launches = 0
        val viewModel = createViewModel(repository, testPkce) {
            launches++
            true
        }
        repeat(2) { viewModel.launchOAuth(AuthProvider.GOOGLE) }
        advanceUntilIdle()
        assertEquals(1, launches)
        assertIs<AuthUiState.Connecting>(viewModel.uiState.value)
        viewModel.handleCallback(PkceCallback("callback", "verifier-1"))
        advanceUntilIdle()
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        assertEquals(1, repository.exchanges)
        viewModel.dismissEmailConfirmation(signOut = true)
        advanceUntilIdle()
    }

    @Test
    fun providerLaunchFailureDoesNotLeaveAStuckSpinner() = runTest(testDispatcher) {
        val viewModel = createViewModel(FakeAuthRepository(), testPkce) { false }
        viewModel.launchOAuth(AuthProvider.GOOGLE)
        advanceUntilIdle()
        assertIs<AuthUiState.Error>(viewModel.uiState.value)
    }

    @Test
    fun signupNeedingConfirmationParksUiOnConfirmationScreen() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce)

        viewModel.signUp("pending@apagar.org", "password123")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals("pending@apagar.org", state.email)
        assertTrue(!state.isResending)
        assertNull(state.resendMessage)
    }

    @Test
    fun signUpNeverSendsABlankPkceChallenge() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce)

        viewModel.signUp("pending@apagar.org", "password123")
        advanceUntilIdle()

        // A blank challenge would make GoTrue create a PKCE flow state whose verifier could
        // never be verified, breaking the confirmation link entirely.
        assertTrue(repository.lastSignupChallenge?.isBlank() != true)
    }

    @Test
    fun resendConfirmationEmailReportsSuccessAndTargetsTheSameAddress() = runTest {
        val repository = FakeAuthRepository()
        var challenges = 0
        val viewModel = createViewModel(repository, pkceChallengeFactory = {
            challenges++
            testPkce()
        })
        viewModel.signUp("pending@apagar.org", "password123")
        advanceUntilIdle()
        viewModel.resendConfirmationEmail()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, challenges)
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals(1, repository.resendCalls)
        assertEquals("pending@apagar.org", repository.lastResendEmail)
        assertTrue(!state.isResending)
        assertTrue(
            state.resendMessage?.contains("Reenvío solicitado") == true,
            "expected a success message, was: ${state.resendMessage}",
        )
    }

    @Test
    fun resendConfirmationEmailSurfacesRateLimitWithoutLeavingTheScreen() = runTest {
        val repository = FakeAuthRepository(resendResult = ResendConfirmationResult.RateLimited)
        val viewModel = createViewModel(repository, testPkce)

        viewModel.signUp("pending@apagar.org", "password123")
        advanceUntilIdle()
        viewModel.resendConfirmationEmail()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertTrue(
            state.resendMessage?.contains("Espera un minuto") == true,
            "expected a rate-limit message, was: ${state.resendMessage}",
        )
    }

    @Test
    fun signInOnUnconfirmedAccountLandsOnConfirmationScreen() = runTest {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.ConfirmationRequired("pending@apagar.org"),
        )
        val viewModel = createViewModel(repository, testPkce)

        viewModel.signIn("pending@apagar.org", "password123")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals("pending@apagar.org", state.email)
    }

    @Test
    fun confirmationInAnotherBrowserRequiresSuccessfulSignInNotAnotherEmail() = runTest {
        val email = "pending@example.com"
        val repository = FakeAuthRepository(
            signUpResult = AuthResult.ConfirmationRequired(email),
            signInResult = AuthResult.ConfirmationRequired(email),
        )
        val viewModel = createViewModel(repository, testPkce)
        viewModel.signUp(email, "password123")
        advanceUntilIdle()
        viewModel.signIn(email, "password123")
        advanceUntilIdle()
        val pending = assertIs<AuthUiState.AwaitingEmailConfirmation>(viewModel.uiState.value)
        assertTrue(!pending.resendMessage.isNullOrBlank())

        repository.signInResult = AuthResult.Success(AuthSession("test-session", "", null))
        viewModel.signIn(email, "password123")
        advanceUntilIdle()
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        assertEquals(0, repository.resendCalls)
        viewModel.dismissEmailConfirmation(signOut = true)
        advanceUntilIdle()
    }

    @Test
    fun nativeGoogleTokenSkipsTheBrowserAndExchangesTheIdToken() = runTest(testDispatcher) {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.Success(AuthSession("google-session", "", null)),
        )
        var launches = 0
        val viewModel = createViewModel(repository, testPkce) {
            launches++
            true
        }
        viewModel.launchOAuth(
            AuthProvider.GOOGLE,
            GoogleSignIn { GoogleSignInResult.Token("test-token", "test-nonce") },
        )
        advanceUntilIdle()
        assertEquals("test-token" to "test-nonce", repository.googleRequest)
        assertEquals(0, launches)
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        viewModel.dismissEmailConfirmation(signOut = true)
        advanceUntilIdle()
    }

    @Test
    fun nativeGoogleCancellationReturnsToSignedOutWithoutOpeningTheBrowser() =
        runTest(testDispatcher) {
            var launches = 0
            val viewModel = createViewModel(FakeAuthRepository(), testPkce) {
                launches++
                true
            }
            viewModel.launchOAuth(
                AuthProvider.GOOGLE,
                GoogleSignIn { GoogleSignInResult.Cancelled },
            )
            advanceUntilIdle()
            assertEquals(0, launches)
            assertIs<AuthUiState.SignedOut>(viewModel.uiState.value)
        }

    @Test
    fun nativeGoogleFailureSurfacesTheMessageWithoutOpeningTheBrowser() =
        runTest(testDispatcher) {
            var launches = 0
            val viewModel = createViewModel(FakeAuthRepository(), testPkce) {
                launches++
                true
            }
            viewModel.launchOAuth(
                AuthProvider.GOOGLE,
                GoogleSignIn { GoogleSignInResult.Failure("Interrumpido") },
            )
            advanceUntilIdle()
            assertEquals(0, launches)
            assertEquals(AuthUiState.Error("Interrumpido"), viewModel.uiState.value)
        }

    @Test
    fun nativeGoogleUnavailableFallsBackToTheBrowserPkceFlow() = runTest(testDispatcher) {
        var launches = 0
        val viewModel = createViewModel(FakeAuthRepository(), testPkce) {
            launches++
            true
        }
        viewModel.launchOAuth(
            AuthProvider.GOOGLE,
            GoogleSignIn { GoogleSignInResult.Unavailable },
        )
        advanceUntilIdle()
        assertEquals(1, launches)
        assertIs<AuthUiState.Connecting>(viewModel.uiState.value)
    }

    @Test
    fun deleteAccountUsesTheConfirmedIdAndSignsOutThatAccount() = runTest(testDispatcher) {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.Success(
                AuthSession("test-token", "", AuthUser("a", "a@example.org")),
            ),
        )
        val viewModel = createViewModel(repository, testPkce)
        viewModel.signIn("a@example.org", "password123")
        advanceUntilIdle()
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)

        viewModel.deleteAccount("other-user")
        advanceUntilIdle()
        assertNull(repository.deleteRequest)

        viewModel.deleteAccount("a")
        advanceUntilIdle()
        assertEquals("a" to "test-token", repository.deleteRequest)
        assertEquals(DeletionState.Deleted, viewModel.deletion.value)
        assertIs<AuthUiState.SignedOut>(viewModel.uiState.value)
    }

    @Test
    fun deleteAccountIgnoresADuplicateConfirmationWhilePending() = runTest(testDispatcher) {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.Success(
                AuthSession("test-token", "", AuthUser("a", "a@example.org")),
            ),
        )
        val viewModel = createViewModel(repository, testPkce)
        viewModel.signIn("a@example.org", "password123")
        advanceUntilIdle()

        viewModel.deleteAccount("a")
        viewModel.deleteAccount("a")
        advanceUntilIdle()
        assertEquals(1, repository.deleteCalls)
        assertEquals(DeletionState.Deleted, viewModel.deletion.value)
    }

    @Test
    fun deleteAccountFailureKeepsTheSessionAndAllowsRetry() = runTest(testDispatcher) {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.Success(
                AuthSession("test-token", "", AuthUser("a", "a@example.org")),
            ),
        )
        repository.deleteResult = Result.failure(IllegalStateException("HTTP 403"))
        val viewModel = createViewModel(repository, testPkce)
        viewModel.signIn("a@example.org", "password123")
        advanceUntilIdle()

        viewModel.deleteAccount("a")
        advanceUntilIdle()
        assertEquals(DeletionState.Failed, viewModel.deletion.value)
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)

        repository.deleteResult = Result.success(Unit)
        viewModel.deleteAccount("a")
        advanceUntilIdle()
        assertEquals(2, repository.deleteCalls)
        assertEquals(DeletionState.Deleted, viewModel.deletion.value)
        assertIs<AuthUiState.SignedOut>(viewModel.uiState.value)
    }

    @Test
    fun withoutUserRemovesOnlyTheRequestedAccount() {
        val first = SavedAccount("a", "a@example.org", "token-a")
        val second = SavedAccount("b", "b@example.org", "token-b")
        val store = AccountStoreState(activeUserId = "b", accounts = listOf(first, second))

        val remaining = store.withoutUser("a")
        assertEquals("b", remaining.activeUserId)
        assertEquals(listOf(second), remaining.accounts)

        val cleared = store.withoutUser("b")
        assertNull(cleared.activeUserId)
        assertEquals(listOf(first), cleared.accounts)
    }

    @Test
    fun rejectedStoredSessionReturnsToLogin() = runTest(testDispatcher) {
        val repository = FakeAuthRepository().apply {
            restoreFailure = AuthResult.Failure("denied", sessionRejected = true)
        }
        val initial = AccountStoreState("u", listOf(SavedAccount("u", "u@example.org", "stale")))
        val viewModel = createViewModel(repository, initialAccounts = initial)
        advanceUntilIdle()
        assertIs<AuthUiState.SignedOut>(viewModel.uiState.value)
        assertNull(viewModel.accountStore.value.activeUserId)
    }

    @Test
    fun temporaryRestoreFailureKeepsSavedAccount() = runTest(testDispatcher) {
        val repository = FakeAuthRepository().apply {
            restoreFailure = AuthResult.Failure("offline")
        }
        val initial = AccountStoreState("u", listOf(SavedAccount("u", "u@example.org", "stale")))
        val viewModel = createViewModel(repository, initialAccounts = initial)
        advanceUntilIdle()
        assertIs<AuthUiState.Error>(viewModel.uiState.value)
        assertEquals(initial, viewModel.accountStore.value)
    }

    @Test
    fun dismissEmailConfirmationReturnsToSignedOut() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce)

        viewModel.signUp("pending@apagar.org", "password123")
        advanceUntilIdle()
        viewModel.dismissEmailConfirmation()
        advanceUntilIdle()

        assertEquals(AuthUiState.SignedOut, viewModel.uiState.value)
    }
}
