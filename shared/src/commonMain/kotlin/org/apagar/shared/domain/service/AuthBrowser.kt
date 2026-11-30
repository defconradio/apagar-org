package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount

expect fun launchAuthRedirect(url: String)
expect fun getBrowserOrigin(): String
expect fun readAuthCallbackAccessToken(): String?
expect fun saveAuthAccessToken(token: String)
expect fun clearAuthAccessToken()
expect fun loadAccountStore(): AccountStoreState
expect fun saveAccountSession(account: SavedAccount): AccountStoreState
expect fun switchActiveAccount(userId: String): AccountStoreState
expect fun signOutActiveAccount(): AccountStoreState
expect fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit
expect fun pushBrowserHistoryState(route: String)
