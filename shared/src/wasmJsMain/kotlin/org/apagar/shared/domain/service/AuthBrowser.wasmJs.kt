@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.domain.service

import kotlinx.browser.localStorage
import kotlinx.browser.sessionStorage
import kotlinx.browser.window
import kotlin.js.Promise
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.withoutUser
import org.apagar.shared.domain.model.SavedAccount
import org.w3c.dom.StorageEvent
import org.w3c.dom.events.Event

private const val ACCOUNTS_KEY = "apagar_saved_accounts"
private const val PKCE_VERIFIER_KEY = "sb_pkce_code_verifier"
private const val EMAIL_CONFIRM_VERIFIERS_KEY = "sb_email_confirm_verifiers"
private const val MAX_EMAIL_CONFIRM_VERIFIERS = 5
private const val QUERY_PAIR_LIMIT = 2
private const val ACCESS_TOKEN_KEY = "sb_access_token"
private val ALLOWED_REDIRECT_URL = Regex(
    "^https://|^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/|\\?|#|$)"
)

private external fun decodeURIComponent(encodedURI: String): String

private fun decodeParam(raw: String): String =
    runCatching { decodeURIComponent(raw) }.getOrDefault(raw)

private fun jsGeneratePkcePair(): Promise<JsString> = js(
    """(async () => {
        try {
            if (!globalThis.crypto || !globalThis.crypto.getRandomValues || !globalThis.crypto.subtle || !globalThis.TextEncoder) {
                return "";
            }
            const toB64Url = (bytes) => {
                let bin = "";
                for (let i = 0; i < bytes.length; i += 1) {
                    bin += String.fromCharCode(bytes[i]);
                }
                return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
            };
            const randomBytes = new Uint8Array(32);
            globalThis.crypto.getRandomValues(randomBytes);
            const verifier = toB64Url(randomBytes);
            const digest = await globalThis.crypto.subtle.digest(
                "SHA-256",
                new TextEncoder().encode(verifier)
            );
            return verifier + "|" + toB64Url(new Uint8Array(digest));
        } catch (_) {
            return "";
        }
    })()""",
)

actual fun launchAuthRedirect(url: String): Boolean {
    if (!ALLOWED_REDIRECT_URL.containsMatchIn(url)) return false
    return runCatching { window.location.href = url }.isSuccess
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
            window.history.replaceState(null, "", window.location.pathname)
            return accessToken
        }
    }

    return localStorage.getItem(ACCESS_TOKEN_KEY)
}

actual fun saveAuthAccessToken(token: String) {
    localStorage.setItem(ACCESS_TOKEN_KEY, token)
}

actual suspend fun createPkceChallenge(): PkceChallenge? {
    val raw = runCatching { jsGeneratePkcePair().await().toString() }
        .onFailure { error -> if (error is CancellationException) throw error }
        .getOrNull()
        ?.takeIf { it.contains("|") }
    val parts = raw?.split("|", limit = QUERY_PAIR_LIMIT)
    val verifier = parts?.getOrNull(0).orEmpty()
    val challenge = parts?.getOrNull(1).orEmpty()
    if (verifier.isBlank() || challenge.isBlank()) return null
    sessionStorage.setItem(PKCE_VERIFIER_KEY, verifier)
    return PkceChallenge(codeVerifier = verifier, codeChallenge = challenge)
}

actual fun readAuthCallbackPkceCode(): PkceCallback? {
    val search = window.location.search.removePrefix("?")
    val sessionVerifier = sessionStorage.getItem(PKCE_VERIFIER_KEY)?.takeIf { it.isNotBlank() }
    val emailVerifier = if (sessionVerifier == null) {
        loadEmailConfirmationVerifiers().firstOrNull()
    } else {
        null
    }
    val verifier = sessionVerifier ?: emailVerifier
    val entries = if (search.isNotBlank() && search.contains("code=") && verifier != null) {
        search.split("&").mapNotNull { entry ->
            val parts = entry.split("=", limit = QUERY_PAIR_LIMIT)
            if (parts.size == QUERY_PAIR_LIMIT) parts[0] to parts[1] else null
        }
    } else {
        emptyList()
    }
    val authCode = entries.firstOrNull { it.first == "code" }
        ?.second
        ?.let(::decodeParam)
        ?.takeIf { it.isNotBlank() }
    if (authCode == null || verifier == null) return null
    sessionStorage.removeItem(PKCE_VERIFIER_KEY)
    val remainingQuery = entries
        .filterNot { it.first == "code" || it.first == "state" }
        .joinToString("&") { (k, v) -> "$k=$v" }
    val cleanQuery = if (remainingQuery.isNotBlank()) "?$remainingQuery" else ""
    window.history.replaceState(null, "", "${window.location.pathname}$cleanQuery${window.location.hash}")
    return PkceCallback(
        authCode = authCode,
        codeVerifier = verifier,
        isEmailConfirmation = emailVerifier != null,
    )
}

actual fun addAuthCallbackListener(
    awaitingEmail: () -> String?,
    onToken: (String) -> Unit,
): () -> Unit {
    // A confirmation link may open a second tab. Notify the waiting tab after sign-in succeeds.
    val listener: (Event) -> Unit = listener@{ event ->
        val email = awaitingEmail() ?: return@listener
        val change = event as? StorageEvent ?: return@listener
        if (change.key != ACCESS_TOKEN_KEY || change.storageArea != localStorage) return@listener
        val store = loadAccountStore()
        val account = store.accounts.firstOrNull { it.userId == store.activeUserId } ?: return@listener
        if (account.email.equals(email, ignoreCase = true) && change.newValue == account.accessToken) {
            onToken(account.accessToken)
        }
    }
    window.addEventListener("storage", listener)
    return { window.removeEventListener("storage", listener) }
}

actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit = {}
actual fun addAuthErrorListener(onError: (AuthCallbackError) -> Unit): () -> Unit = {}

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) {
    if (email.isBlank() || codeVerifier.isBlank()) return
    val existing = readEmailConfirmVerifierMap()
    val forEmail = existing[email].orEmpty().filterNot { it == codeVerifier }
    val updated = existing + (email to (listOf(codeVerifier) + forEmail).take(MAX_EMAIL_CONFIRM_VERIFIERS))
    localStorage.setItem(EMAIL_CONFIRM_VERIFIERS_KEY, Json.encodeToString(updated))
}

actual fun loadEmailConfirmationVerifiers(): List<String> =
    readEmailConfirmVerifierMap().values.flatten()

actual fun clearEmailConfirmationVerifiers(email: String) {
    val existing = readEmailConfirmVerifierMap()
    if (!existing.containsKey(email)) return
    val updated = existing - email
    if (updated.isEmpty()) {
        localStorage.removeItem(EMAIL_CONFIRM_VERIFIERS_KEY)
    } else {
        localStorage.setItem(EMAIL_CONFIRM_VERIFIERS_KEY, Json.encodeToString(updated))
    }
}

private fun readEmailConfirmVerifierMap(): Map<String, List<String>> =
    localStorage.getItem(EMAIL_CONFIRM_VERIFIERS_KEY)
        ?.let { runCatching { Json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }
        .orEmpty()

actual fun readAuthCallbackError(): AuthCallbackError? {
    // A successful PKCE read already removed the code. A leftover code cannot be redeemed here.
    if (window.location.search.removePrefix("?").split('&').any { it.startsWith("code=") }) {
        window.history.replaceState(null, "", window.location.pathname)
        return AuthCallbackError("missing_verifier", null)
    }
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

actual fun removeSavedAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val nextState = current.withoutUser(userId)
    localStorage.setItem(ACCOUNTS_KEY, Json.encodeToString(nextState))
    val activeAccount = nextState.accounts.find { it.userId == nextState.activeUserId }
    if (activeAccount == null) {
        localStorage.removeItem(ACCESS_TOKEN_KEY)
    } else {
        localStorage.setItem(ACCESS_TOKEN_KEY, activeAccount.accessToken)
    }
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

actual fun replaceBrowserHistoryState(route: String) {
    val url = if (route.isEmpty()) window.location.pathname + window.location.search else "#$route"
    window.history.replaceState(null, "", url)
}
