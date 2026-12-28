package org.apagar.shared.domain.service

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.withoutUser
import org.apagar.shared.domain.model.SavedAccount

private const val AUTH_PREFS_NAME = "apagar_auth_prefs"
private const val KEY_ACCESS_TOKEN = "sb_access_token"
private const val KEY_PKCE_VERIFIER = "sb_pkce_code_verifier"
private const val KEY_EMAIL_CONFIRM_VERIFIERS = "sb_email_confirm_verifiers"
private const val MAX_EMAIL_CONFIRM_VERIFIERS = 5
private const val KEY_ACCOUNTS = "apagar_saved_accounts"
private const val ANDROID_REDIRECT_ORIGIN = "org.apagar://auth/callback"
private const val KEY_VALUE_PAIR_LIMIT = 2
private const val PKCE_VERIFIER_BYTES = 32

object AndroidAuthBrowserBridge {
    private var appContext: Context? = null
    private var pendingCallbackToken: String? = null
    private var pendingPkceCallback: PkceCallback? = null
    private var pendingError: AuthCallbackError? = null
    private val callbackListeners = mutableListOf<(String) -> Unit>()
    private val pkceListeners = mutableListOf<(PkceCallback) -> Unit>()
    private val errorListeners = mutableListOf<(AuthCallbackError) -> Unit>()

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun handleCallbackUri(uriString: String?) {
        if (uriString.isNullOrBlank() ||
            uriString.substringBefore('#').substringBefore('?') != ANDROID_REDIRECT_ORIGIN
        ) {
            return
        }
        val fragment = uriString.substringAfter("#", missingDelimiterValue = "")
        val query = uriString.substringBefore('#').substringAfter("?", missingDelimiterValue = "")
        val queryParams = parseQueryParams(query)
        val params = parseQueryParams(fragment.ifBlank { query })

        val error = callbackError(queryParams + params)
        if (error != null) {
            deliverError(error)
            return
        }

        dispatchAuthResult(queryParams, params)
    }

    private fun dispatchAuthResult(queryParams: Map<String, String>, params: Map<String, String>) {
        val authCode = (queryParams["code"] ?: params["code"])
            ?.let(::decodeCallbackValue)
            ?.takeIf { it.isNotBlank() }
        val sessionVerifier = prefsOrNull?.getString(KEY_PKCE_VERIFIER, null)
            ?.takeIf { it.isNotBlank() }
        val emailVerifier = if (sessionVerifier == null) {
            loadEmailConfirmationVerifiers().firstOrNull()
        } else {
            null
        }
        val verifier = sessionVerifier ?: emailVerifier
        if (authCode != null && verifier != null) {
            prefsOrNull?.edit()?.remove(KEY_PKCE_VERIFIER)?.apply()
            val callback = PkceCallback(
                authCode = authCode,
                codeVerifier = verifier,
                isEmailConfirmation = emailVerifier != null,
            )
            // Queue a cold start OR deliver to the active screen, never both.
            pendingError = null
            if (pkceListeners.isEmpty()) pendingPkceCallback = callback
            else pkceListeners.toList().forEach { it(callback) }
            return
        }
        val token = params["access_token"]?.let(::decodeCallbackValue)
        when {
            !token.isNullOrBlank() -> {
                pendingError = null
                if (callbackListeners.isEmpty()) pendingCallbackToken = token
                else callbackListeners.toList().forEach { it(token) }
            }
            authCode != null -> deliverError(AuthCallbackError(
                "android_missing_verifier",
                "Abre el enlace en el dispositivo donde empezaste o vuelve a iniciar sesión.",
            ))
        }
    }

    internal fun addErrorListener(listener: (AuthCallbackError) -> Unit): () -> Unit {
        errorListeners.add(listener)
        return { errorListeners.remove(listener) }
    }

    private val deliverError: (AuthCallbackError) -> Unit = { error ->
        if (pendingCallbackToken == null && pendingPkceCallback == null) {
            if (errorListeners.isEmpty()) pendingError = error
            else errorListeners.toList().forEach { it(error) }
        }
    }

    internal fun consumePendingError(): AuthCallbackError? = pendingError.also { pendingError = null }

    internal fun addListener(listener: (String) -> Unit): () -> Unit {
        callbackListeners.add(listener)
        return { callbackListeners.remove(listener) }
    }

    internal fun addPkceListener(listener: (PkceCallback) -> Unit): () -> Unit {
        pkceListeners.add(listener)
        return { pkceListeners.remove(listener) }
    }

    internal val contextOrNull: Context? get() = appContext

    internal val prefsOrNull: SharedPreferences?
        get() = appContext?.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)

    internal fun consumePendingToken(): String? {
        val token = pendingCallbackToken
        pendingCallbackToken = null
        return token
    }

    internal fun consumePendingPkce(): PkceCallback? {
        val callback = pendingPkceCallback
        pendingPkceCallback = null
        return callback
    }

}

private val authJson = Json { ignoreUnknownKeys = true }

actual fun launchAuthRedirect(url: String): Boolean {
    val context = AndroidAuthBrowserBridge.contextOrNull ?: return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}

actual fun readAuthCallbackAccessToken(): String? =
    AndroidAuthBrowserBridge.consumePendingToken()

actual fun saveAuthAccessToken(token: String) {
    AndroidAuthBrowserBridge.prefsOrNull?.edit()?.putString(KEY_ACCESS_TOKEN, token)?.apply()
}

actual fun clearAuthAccessToken() {
    AndroidAuthBrowserBridge.prefsOrNull?.edit()?.remove(KEY_ACCESS_TOKEN)?.apply()
}

actual fun getBrowserOrigin(): String = ANDROID_REDIRECT_ORIGIN

actual fun loadAccountStore(): AccountStoreState {
    val raw = AndroidAuthBrowserBridge.prefsOrNull?.getString(KEY_ACCOUNTS, null)
        ?: return AccountStoreState()
    return runCatching { authJson.decodeFromString<AccountStoreState>(raw) }
        .getOrDefault(AccountStoreState())
}

actual fun saveAccountSession(account: SavedAccount): AccountStoreState {
    val current = loadAccountStore()
    val updated = current.accounts.filterNot { it.userId == account.userId } + account
    val nextState = AccountStoreState(activeUserId = account.userId, accounts = updated)
    persistAccountStore(nextState, account.accessToken)
    return nextState
}

actual fun switchActiveAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val account = current.accounts.find { it.userId == userId }
    val nextState = current.copy(activeUserId = account?.userId)
    persistAccountStore(nextState, account?.accessToken)
    return nextState
}

actual fun signOutActiveAccount(): AccountStoreState {
    val current = loadAccountStore()
    val remaining = current.accounts.filterNot { it.userId == current.activeUserId }
    val nextState = AccountStoreState(activeUserId = null, accounts = remaining)
    persistAccountStore(nextState, null)
    return nextState
}

actual fun removeSavedAccount(userId: String): AccountStoreState {
    val current = loadAccountStore()
    val nextState = current.withoutUser(userId)
    val activeToken = nextState.accounts
        .find { it.userId == nextState.activeUserId }
        ?.accessToken
    persistAccountStore(nextState, activeToken)
    return nextState
}

actual fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit = {}
actual fun pushBrowserHistoryState(route: String) = Unit
actual fun replaceBrowserHistoryState(route: String) = Unit
actual fun readAuthCallbackError(): AuthCallbackError? =
    AndroidAuthBrowserBridge.consumePendingError()?.takeIf { loadAccountStore().activeUserId == null }

actual fun addAuthErrorListener(onError: (AuthCallbackError) -> Unit): () -> Unit =
    AndroidAuthBrowserBridge.addErrorListener(onError)

actual suspend fun createPkceChallenge(): PkceChallenge? {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull ?: return null
    val bytes = ByteArray(PKCE_VERIFIER_BYTES)
    SecureRandom().nextBytes(bytes)
    val verifier = Base64.encodeToString(
        bytes,
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
    )
    val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    val challenge = Base64.encodeToString(
        digest,
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
    )
    prefs.edit().putString(KEY_PKCE_VERIFIER, verifier).apply()
    return PkceChallenge(codeVerifier = verifier, codeChallenge = challenge)
}

actual fun readAuthCallbackPkceCode(): PkceCallback? =
    AndroidAuthBrowserBridge.consumePendingPkce()

actual fun addAuthCallbackListener(
    awaitingEmail: () -> String?,
    onToken: (String) -> Unit,
): () -> Unit = AndroidAuthBrowserBridge.addListener(onToken)

actual fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit =
    AndroidAuthBrowserBridge.addPkceListener(onCallback)

actual fun saveEmailConfirmationVerifier(email: String, codeVerifier: String) {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull ?: return
    if (email.isBlank() || codeVerifier.isBlank()) return
    val existing = readEmailConfirmVerifierMap(prefs)
    val forEmail = existing[email].orEmpty().filterNot { it == codeVerifier }
    val updated = existing + (email to (listOf(codeVerifier) + forEmail).take(MAX_EMAIL_CONFIRM_VERIFIERS))
    prefs.edit().putString(KEY_EMAIL_CONFIRM_VERIFIERS, Json.encodeToString(updated)).apply()
}

actual fun loadEmailConfirmationVerifiers(): List<String> {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull ?: return emptyList()
    return readEmailConfirmVerifierMap(prefs).values.flatten()
}

actual fun clearEmailConfirmationVerifiers(email: String) {
    val prefs = AndroidAuthBrowserBridge.prefsOrNull ?: return
    val existing = readEmailConfirmVerifierMap(prefs)
    if (!existing.containsKey(email)) return
    val updated = existing - email
    if (updated.isEmpty()) {
        prefs.edit().remove(KEY_EMAIL_CONFIRM_VERIFIERS).apply()
    } else {
        prefs.edit().putString(KEY_EMAIL_CONFIRM_VERIFIERS, Json.encodeToString(updated)).apply()
    }
}

private fun decodeCallbackValue(raw: String): String = if ('%' in raw) Uri.decode(raw) else raw

private fun parseQueryParams(raw: String): Map<String, String> =
    raw.split("&").mapNotNull { entry ->
        val parts = entry.split("=", limit = KEY_VALUE_PAIR_LIMIT)
        if (parts.size == KEY_VALUE_PAIR_LIMIT) parts[0] to parts[1] else null
    }.toMap()

private fun callbackError(params: Map<String, String>): AuthCallbackError? {
    val code = params["error_code"] ?: params["error"] ?: return null
    return when (code) {
        "otp_expired", "access_denied" -> AuthCallbackError(code, null)
        else -> AuthCallbackError("provider_error", "No se pudo completar el acceso. Vuelve a intentarlo.")
    }
}

private fun readEmailConfirmVerifierMap(
    prefs: SharedPreferences,
): Map<String, List<String>> = prefs.getString(KEY_EMAIL_CONFIRM_VERIFIERS, null)
    ?.let { runCatching { Json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }
    .orEmpty()

private fun persistAccountStore(state: AccountStoreState, activeToken: String?) {
    val editor = AndroidAuthBrowserBridge.prefsOrNull?.edit() ?: return
    editor.putString(KEY_ACCOUNTS, authJson.encodeToString(state))
    if (activeToken == null) {
        editor.remove(KEY_ACCESS_TOKEN)
    } else {
        editor.putString(KEY_ACCESS_TOKEN, activeToken)
    }
    editor.apply()
}
