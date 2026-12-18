package org.apagar.shared.domain.service

import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount

private const val ACCOUNTS_KEY = "apagar_saved_accounts"
private const val ACCESS_TOKEN_KEY = "sb_access_token"
private val ALLOWED_REDIRECT_URL = Regex(
    "^https://|^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/|\\?|#|$)"
)

private external fun decodeURIComponent(encodedURI: String): String

private fun decodeParam(raw: String): String =
    runCatching { decodeURIComponent(raw) }.getOrDefault(raw)

actual fun launchAuthRedirect(url: String) {
    if (ALLOWED_REDIRECT_URL.containsMatchIn(url)) {
        window.location.href = url
    }
}

actual fun readAuthCallbackAccessToken(): String? {
    val hash = window.location.hash
    if (hash.startsWith("#") && hash.contains("access_token=")) {
        val params = hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()

        val accessToken = params["access_token"]?.let(::decodeParam)
        if (!accessToken.isNullOrBlank()) {
            saveAuthAccessToken(accessToken)
            window.history.replaceState(null, "", window.location.pathname)
            return accessToken
        }
    }

    return localStorage.getItem(ACCESS_TOKEN_KEY)
}

actual fun saveAuthAccessToken(token: String) {
    localStorage.setItem(ACCESS_TOKEN_KEY, token)
}

actual fun readAuthCallbackError(): AuthCallbackError? {
    val hash = window.location.hash
    val isErrorMessage = hash.startsWith("#") && hash.contains("error")
    val params = if (isErrorMessage) {
        hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()
    } else {
        emptyMap()
    }
    val code = params["error_code"]?.let(::decodeParam) ?: params["error"]?.let(::decodeParam)
    val description = params["error_description"]?.let(::decodeParam)
    return code?.let { resolvedCode ->
        window.history.replaceState(null, "", window.location.pathname)
        AuthCallbackError(code = resolvedCode, description = description)
    }
}

actual fun clearAuthAccessToken() {
    localStorage.removeItem(ACCESS_TOKEN_KEY)
}

actual fun getBrowserOrigin(): String = window.location.origin

actual fun loadAccountStore(): AccountStoreState {
    val raw = localStorage.getItem(ACCOUNTS_KEY) ?: return AccountStoreState()
    return runCatching { Json.decodeFromString<AccountStoreState>(raw) }.getOrDefault(AccountStoreState())
}

actual fun saveAccountSession(account: SavedAccount): AccountStoreState {
    val current = loadAccountStore()
    val updatedList = current.accounts.filterNot { it.userId == account.userId } + account
    val nextState = AccountStoreState(activeUserId = account.userId, accounts = updatedList)
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    localStorage.setItem(ACCESS_TOKEN_KEY, account.accessToken)
    return nextState
}

actual fun switchActiveAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val account = current.accounts.find { it.userId == userId }
    val nextState = current.copy(activeUserId = account?.userId)
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    if (account == null) {
        localStorage.removeItem(ACCESS_TOKEN_KEY)
    } else {
        localStorage.setItem(ACCESS_TOKEN_KEY, account.accessToken)
    }
    return nextState
}

actual fun signOutActiveAccount(): AccountStoreState {
    val current = loadAccountStore()
    val remaining = current.accounts.filterNot { it.userId == current.activeUserId }
    val nextState = AccountStoreState(
        activeUserId = null,
        accounts = remaining
    )
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    localStorage.removeItem(ACCESS_TOKEN_KEY)
    return nextState
}

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit {
    val listener: (org.w3c.dom.events.Event) -> Unit = { onPopState() }
    window.addEventListener("popstate", listener)
    return { window.removeEventListener("popstate", listener) }
}

actual fun pushBrowserHistoryState(route: String) {
    window.history.pushState(null, "", "#$route")
}
