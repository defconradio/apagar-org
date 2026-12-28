package org.apagar.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.AuthProvider
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.AuthSession
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.ResendConfirmationResult
import org.apagar.shared.domain.model.SavedAccount
import org.apagar.shared.domain.repository.AuthRepository
import org.apagar.shared.domain.service.PkceCallback
import org.apagar.shared.domain.service.clearAuthAccessToken
import org.apagar.shared.domain.service.clearEmailConfirmationVerifiers
import org.apagar.shared.domain.service.PkceChallenge
import org.apagar.shared.domain.service.addAuthCallbackListener
import org.apagar.shared.domain.service.addAuthErrorListener
import org.apagar.shared.domain.service.addPkceCallbackListener
import org.apagar.shared.domain.service.createPkceChallenge
import org.apagar.shared.domain.service.getBrowserOrigin
import org.apagar.shared.domain.service.loadEmailConfirmationVerifiers
import org.apagar.shared.domain.service.readAuthCallbackPkceCode
import org.apagar.shared.domain.service.saveEmailConfirmationVerifier
import org.apagar.shared.domain.service.launchAuthRedirect
import org.apagar.shared.domain.service.readAuthCallbackAccessToken
import org.apagar.shared.domain.service.readAuthCallbackError
import org.apagar.shared.domain.service.saveAuthAccessToken
import org.apagar.shared.domain.service.loadAccountStore
import org.apagar.shared.domain.service.saveAccountSession
import org.apagar.shared.domain.service.switchActiveAccount
import org.apagar.shared.domain.service.removeSavedAccount
import org.apagar.shared.domain.service.signOutActiveAccount as removeActiveAccount

sealed interface AuthUiState {
    data object SignedOut : AuthUiState
    data object Loading : AuthUiState
    data class Connecting(val provider: AuthProvider) : AuthUiState
    data class SignedIn(val session: AuthSession) : AuthUiState
    data class Error(val message: String) : AuthUiState

    /** Signup succeeded; the user must click the confirmation link before signing in. */
    data class AwaitingEmailConfirmation(
        val email: String,
        val isResending: Boolean = false,
        val resendMessage: String? = null
    ) : AuthUiState
}

sealed interface DeletionState {
    data object Idle : DeletionState
    data object Pending : DeletionState
    data object Failed : DeletionState
    data object Deleted : DeletionState
}

@Suppress("TooManyFunctions")
class AuthViewModel(
    private val repository: AuthRepository,
    /**
     * Builds the PKCE challenge used to keep session tokens out of the confirmation link's URL
     * fragment. On wasm this awaits a real browser `crypto.subtle` promise, so it is injectable
     * to keep tests deterministic across platforms.
     */
    private val pkceChallengeFactory: suspend () -> PkceChallenge? = { createPkceChallenge() },
    initialAccounts: AccountStoreState = loadAccountStore(),
    private val openProvider: (String) -> Boolean = ::launchAuthRedirect,
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _accountStore = MutableStateFlow(initialAccounts)
    val accountStore: StateFlow<AccountStoreState> = _accountStore.asStateFlow()

    private val _deletion = MutableStateFlow<DeletionState>(DeletionState.Idle)
    val deletion = _deletion.asStateFlow()

    private val removeCallbackListener: () -> Unit
    private val removePkceListener: () -> Unit
    private val removeErrorListener: () -> Unit

    init {
        removeCallbackListener = addAuthCallbackListener(
            awaitingEmail = { (_uiState.value as? AuthUiState.AwaitingEmailConfirmation)?.email },
        ) { token ->
            completeCallbackAuth { repository.getUser(token) }
        }
        removePkceListener = addPkceCallbackListener(::handleCallback)
        removeErrorListener = addAuthErrorListener { error ->
            _uiState.update { state ->
                if (state is AuthUiState.SignedIn) state else AuthUiState.Error(error.userMessage())
            }
        }
        val pkceCallback = readAuthCallbackPkceCode()
        val callbackError = if (pkceCallback == null) readAuthCallbackError() else null
        val callbackToken = if (pkceCallback == null && callbackError == null) readAuthCallbackAccessToken() else null
        when {
            pkceCallback != null -> handleCallback(pkceCallback)
            !callbackToken.isNullOrBlank() -> completeCallbackAuth {
                repository.getUser(callbackToken)
            }
            callbackError != null ->
                _uiState.update { AuthUiState.Error(callbackError.userMessage()) }
            else -> {
                val activeAccount = _accountStore.value.accounts.find {
                    it.userId == _accountStore.value.activeUserId
                }
                if (activeAccount != null) {
                    restoreAccount(activeAccount)
                } else if (!repository.isConfigured()) {
                    _uiState.update { AuthUiState.Error("Supabase no está configurado") }
                }
            }
        }
    }

    override fun onCleared() {
        removeCallbackListener()
        removePkceListener()
        removeErrorListener()
        super.onCleared()
    }

    private fun restoreAccount(account: SavedAccount) {
        _uiState.value = AuthUiState.Loading
        viewModelScope.launch {
            val result = repository.getUser(account.accessToken)
            if (_uiState.value != AuthUiState.Loading ||
                _accountStore.value.activeUserId != account.userId
            ) {
                return@launch
            }
            when (result) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> _uiState.value = AuthUiState.SignedOut
                is AuthResult.Failure -> {
                    if (result.sessionRejected) {
                        _accountStore.value = removeSavedAccount(account.userId)
                        _uiState.value = AuthUiState.SignedOut
                    } else {
                        _uiState.value = AuthUiState.Error(result.message)
                    }
                }
            }
        }
    }

    internal fun handleCallback(callback: PkceCallback) = completeCallbackAuth {
        if (callback.isEmailConfirmation) {
            val candidates = (listOf(callback.codeVerifier) + loadEmailConfirmationVerifiers()).distinct()
            repository.exchangeEmailConfirmationCode(callback.authCode, candidates)
        } else {
            repository.exchangePkceCode(callback.authCode, callback.codeVerifier)
        }
    }

    private fun completeCallbackAuth(fetchSession: suspend () -> AuthResult) {
        _uiState.value = AuthUiState.Loading
        viewModelScope.launch {
            when (val result = fetchSession()) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> {
                    clearAuthAccessToken()
                    _uiState.update { AuthUiState.Error("Debes confirmar tu correo antes de iniciar sesión.") }
                }
                is AuthResult.Failure -> {
                    clearAuthAccessToken()
                    _uiState.update { AuthUiState.Error(result.message) }
                }
            }
        }
    }

    fun signUp(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            // A PKCE challenge keeps the confirmation link from carrying the session token in its
            // URL fragment; the verifier is persisted so the callback can redeem the code.
            val pkce = pkceChallengeFactory()
            when (
                val result = repository.signUpWithEmail(
                    email = email,
                    password = password,
                    codeChallenge = pkce?.codeChallenge,
                    redirectTo = getBrowserOrigin(),
                )
            ) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> {
                    pkce?.let { saveEmailConfirmationVerifier(result.email, it.codeVerifier) }
                    _uiState.update { AuthUiState.AwaitingEmailConfirmation(email = result.email) }
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    /** Resends the signup confirmation email while the user waits on the confirmation screen. */
    fun resendConfirmationEmail() {
        val current = _uiState.value as? AuthUiState.AwaitingEmailConfirmation ?: return
        if (current.isResending) return
        _uiState.update { current.copy(isResending = true, resendMessage = null) }
        viewModelScope.launch {
            // Resend does not submit a new challenge. Keep the verifier for the original link.
            val result = repository.resendConfirmationEmail(current.email)
            _uiState.update { state ->
                val awaiting = state as? AuthUiState.AwaitingEmailConfirmation ?: return@update state
                if (awaiting.email != current.email) return@update state
                awaiting.copy(
                    isResending = false,
                    resendMessage = when (result) {
                        ResendConfirmationResult.Sent ->
                            "Reenvío solicitado. Revisa tu bandeja de entrada y la carpeta de spam."
                        ResendConfirmationResult.RateLimited ->
                            "Ya enviamos un correo hace poco. Espera un minuto antes de reintentar."
                        is ResendConfirmationResult.Failure -> result.message
                    }
                )
            }
        }
    }

    fun signIn(email: String, password: String) {
        val previous = _uiState.value
        if (previous is AuthUiState.Loading || previous is AuthUiState.SignedIn) return
        val confirming = previous is AuthUiState.AwaitingEmailConfirmation
        _uiState.value = AuthUiState.Loading
        viewModelScope.launch {
            when (val result = repository.signInWithEmail(email, password)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> _uiState.update {
                    AuthUiState.AwaitingEmailConfirmation(
                        email = email,
                        resendMessage = if (confirming) "Aún no se ha confirmado tu correo. Abre el enlace." else null,
                    )
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun launchOAuth(provider: AuthProvider, googleSignIn: GoogleSignIn? = null) {
        if (_uiState.value is AuthUiState.Connecting || _uiState.value is AuthUiState.Loading) return
        val pending = AuthUiState.Connecting(provider)
        _uiState.value = pending
        viewModelScope.launch {
            if (provider == AuthProvider.GOOGLE && googleSignIn != null) {
                val result = googleSignIn.request()
                if (_uiState.value !== pending) return@launch
                if (handleNativeGoogleResult(result)) return@launch
            }
            val launched = runCatching {
                val pkce = pkceChallengeFactory() ?: return@runCatching false
                if (_uiState.value !== pending) return@launch
                val url = repository.getOAuthLoginUrl(provider.value, getBrowserOrigin(), pkce.codeChallenge)
                openProvider(url)
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)
            if (!launched && _uiState.value === pending) {
                _uiState.value = AuthUiState.Error("No se pudo abrir el proveedor. Inténtalo en el navegador.")
            }
        }
    }

    /** Applies a finished native Google request; returns false when the browser flow must run. */
    private fun handleNativeGoogleResult(result: GoogleSignInResult): Boolean = when (result) {
        GoogleSignInResult.Cancelled -> {
            _uiState.value = AuthUiState.SignedOut
            true
        }
        is GoogleSignInResult.Failure -> {
            _uiState.value = AuthUiState.Error(result.message)
            true
        }
        is GoogleSignInResult.Token -> {
            completeCallbackAuth {
                repository.signInWithGoogle(result.idToken, result.nonce)
            }
            true
        }
        GoogleSignInResult.Unavailable -> false
    }

    fun resetDeletion() {
        if (_deletion.value != DeletionState.Pending) _deletion.value = DeletionState.Idle
    }

    fun deleteAccount(confirmedId: String) {
        val current = (_uiState.value as? AuthUiState.SignedIn)?.session ?: return
        val valid = confirmedId.isNotBlank() && confirmedId == current.user?.id &&
            current.accessToken.isNotBlank()
        if (!valid || _deletion.value == DeletionState.Pending) return
        _deletion.value = DeletionState.Pending
        viewModelScope.launch {
            val result = repository.deleteAccount(confirmedId, current.accessToken)
            if (result.isFailure) {
                _deletion.value = DeletionState.Failed
                return@launch
            }
            val remaining = removeSavedAccount(confirmedId)
            current.user?.email?.let(::clearEmailConfirmationVerifiers)
            if ((_uiState.value as? AuthUiState.SignedIn)?.session?.user?.id == confirmedId) {
                _accountStore.value = remaining
                _uiState.value = AuthUiState.SignedOut
                _deletion.value = DeletionState.Deleted
            } else {
                _deletion.value = DeletionState.Idle
            }
        }
    }

    fun switchAccount(userId: String) {
        val account = _accountStore.value.accounts.find { it.userId == userId } ?: return
        val nextStore = switchActiveAccount(userId)
        _accountStore.update { nextStore }
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.getUser(account.accessToken)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired,
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error("No se pudo cambiar de cuenta.") }
            }
        }
    }

    /** Returning to the form must not sign out an account or invalidate an emailed link. */
    fun dismissEmailConfirmation(signOut: Boolean = false) {
        if (!signOut) {
            _uiState.value = AuthUiState.SignedOut
            return
        }
        (_uiState.value as? AuthUiState.AwaitingEmailConfirmation)?.email
            ?.let(::clearEmailConfirmationVerifiers)
        val activeToken = (_uiState.value as? AuthUiState.SignedIn)?.session?.accessToken
            ?: _accountStore.value.accounts
                .find { it.userId == _accountStore.value.activeUserId }
                ?.accessToken
        val nextStore = removeActiveAccount()
        _accountStore.update { nextStore }
        clearAuthAccessToken()
        _uiState.update { AuthUiState.SignedOut }
        if (!activeToken.isNullOrBlank()) {
            viewModelScope.launch { repository.signOut(activeToken) }
        }
    }

    private fun persistSignedInSession(session: AuthSession) {
        val userId = session.user?.id.orEmpty()
        val email = session.user?.email.orEmpty()
        if (userId.isNotBlank() && email.isNotBlank()) {
            val nextStore = saveAccountSession(
                SavedAccount(userId = userId, email = email, accessToken = session.accessToken)
            )
            _accountStore.update { nextStore }
        }
        session.accessToken.takeIf { it.isNotBlank() }?.let(::saveAuthAccessToken)
        // The confirmation link has served its purpose; drop the verifiers it could have used.
        email.takeIf { it.isNotBlank() }?.let(::clearEmailConfirmationVerifiers)
        _uiState.update { AuthUiState.SignedIn(session) }
    }

    val activeAccessToken: String?
        get() = (uiState.value as? AuthUiState.SignedIn)?.session?.accessToken
}
