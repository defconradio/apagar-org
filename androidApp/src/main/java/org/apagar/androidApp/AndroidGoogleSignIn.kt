package org.apagar.androidApp

import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.MessageDigest
import java.util.UUID
import org.apagar.shared.presentation.GoogleSignIn
import org.apagar.shared.presentation.GoogleSignInResult

internal class AndroidGoogleSignIn(
    private val activity: ComponentActivity,
) : GoogleSignIn {

    override suspend fun request(): GoogleSignInResult {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank() || activity.isFinishing || activity.isDestroyed) {
            return GoogleSignInResult.Unavailable
        }
        val nonce = UUID.randomUUID().toString()
        val digest = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray())
        val hash = digest.joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(clientId).setNonce(hash).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val token = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleSignInResult.Token(token.idToken, nonce)
            } else {
                GoogleSignInResult.Unavailable
            }
        } catch (error: GetCredentialException) {
            error.toSignInResult()
        } catch (_: GoogleIdTokenParsingException) {
            GoogleSignInResult.Failure(
                "No se pudo leer la respuesta de Google. " +
                    "Actualiza Servicios de Google Play y vuelve a intentarlo.",
            )
        }
    }
}

// Provider exceptions do not establish a root cause (for example a missing SHA registration),
// so unknown and provider-configuration failures fall back to the browser instead of a message.
internal fun GetCredentialException.toSignInResult(): GoogleSignInResult = when (this) {
    is GetCredentialCancellationException -> GoogleSignInResult.Cancelled
    is GetCredentialInterruptedException -> GoogleSignInResult.Failure(
        "Se interrumpió el acceso con Google. Vuelve a intentarlo.",
    )
    else -> GoogleSignInResult.Unavailable
}
