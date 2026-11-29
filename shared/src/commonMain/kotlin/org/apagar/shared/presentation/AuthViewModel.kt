package org.apagar.shared.presentation

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.AuthProvider
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.AuthSession
import org.apagar.shared.domain.repository.AuthRepository
import org.apagar.shared.domain.service.clearAuthAccessToken
import org.apagar.shared.domain.service.getBrowserOrigin
import org.apagar.shared.domain.service.launchAuthRedirect
import org.apagar.shared.domain.service.readAuthCallbackAccessToken
import org.apagar.shared.domain.service.saveAuthAccessToken

sealed interface AuthUiState {
    data object SignedOut : AuthUiState
    data object Loading : AuthUiState
    data class SignedIn(val session: AuthSession) : AuthUiState
    data class Error(val message: String) : AuthUiState
}

class AuthViewModel(
    private val repository: AuthRepository,
    private val config: AuthConfig,
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val viewModelScope = CoroutineScope(SupervisorJob() + dispatcher)

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        val callbackToken = readAuthCallbackAccessToken()
        if (!callbackToken.isNullOrBlank()) {
            viewModelScope.launch {
                when (val result = repository.getUser(callbackToken)) {
                    is AuthResult.Success -> {
                        saveAuthAccessToken(callbackToken)
                        _uiState.update { AuthUiState.SignedIn(result.session) }
                    }
                    is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
                }
            }
        } else if (!repository.isConfigured()) {
            _uiState.update { AuthUiState.Error("Supabase no está configurado") }
        }
    }

    fun signUp(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.signUpWithEmail(email, password)) {
                is AuthResult.Success -> {
                    result.session.accessToken.takeIf { it.isNotBlank()}?.let(::saveAuthAccessToken)
                    _uiState.update { AuthUiState.SignedIn(result.session) }
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.signInWithEmail(email, password)) {
                is AuthResult.Success -> {
                    result.session.accessToken.takeIf { it.isNotBlank()}?.let(::saveAuthAccessToken)
                    _uiState.update { AuthUiState.SignedIn(result.session) }
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun launchOAuth(provider: AuthProvider) {
        launchAuthRedirect(repository.getOAuthLoginUrl(provider.value, getBrowserOrigin()))
    }

    fun signOut() {
        clearAuthAccessToken()
        _uiState.update { AuthUiState.SignedOut }
    }

    fun clear() {
        viewModelScope.cancel()
    }
}
