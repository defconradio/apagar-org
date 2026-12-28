package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount

actual fun launchAuthRedirect(url: String): Boolean = false
actual fun readAuthCallbackAccessToken(): String? = null
actual fun saveAuthAccessToken(token: String) = Unit
actual fun clearAuthAccessToken() = Unit
actual fun getBrowserOrigin(): String = ""

actual fun loadAccountStore(): AccountStoreState = AccountStoreState()
actual fun saveAccountSession(account: SavedAccount): AccountStoreState = AccountStoreState(account.userId, listOf(account))
actual fun switchActiveAccount(userId: String): AccountStoreState = AccountStoreState()
actual fun signOutActiveAccount(): AccountStoreState = AccountStoreState()
actual fun removeSavedAccount(userId: String): AccountStoreState = AccountStoreState()
actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}
actual fun pushBrowserHistoryState(route: String) = Unit
actual fun replaceBrowserHistoryState(route: String) = Unit
actual fun readAuthCallbackError(): AuthCallbackError? = null
actual suspend fun createPkceChallenge(): PkceChallenge? = null
actual fun readAuthCallbackPkceCode(): PkceCallback? = null
actual fun addAuthCallbackListener(awaitingEmail: () -> String?, onToken: (String) -> Unit): () -> Unit = {}
actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit = {}
actual fun addAuthErrorListener(onError: (AuthCallbackError) -> Unit): () -> Unit = {}
actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) = Unit
actual fun loadEmailConfirmationVerifiers(): List<String> = emptyList()
actual fun clearEmailConfirmationVerifiers(email: String) = Unit
