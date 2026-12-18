package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount

actual fun launchAuthRedirect(url: String) = Unit
actual fun readAuthCallbackAccessToken(): String? = null
actual fun saveAuthAccessToken(token: String) = Unit
actual fun clearAuthAccessToken() = Unit
actual fun getBrowserOrigin(): String = ""

actual fun loadAccountStore(): AccountStoreState = AccountStoreState()
actual fun saveAccountSession(account: SavedAccount): AccountStoreState = AccountStoreState(account.userId, listOf(account))
actual fun switchActiveAccount(userId: String): AccountStoreState = AccountStoreState()
actual fun signOutActiveAccount(): AccountStoreState = AccountStoreState()
actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}
actual fun pushBrowserHistoryState(route: String) = Unit
actual fun readAuthCallbackError(): AuthCallbackError? = null
