package com.srinidhi.kharch.data.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.srinidhi.kharch.R
import com.srinidhi.kharch.data.awaitTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/**
 * Jetpack Credential Manager Google Sign-In (plan §6.1, decision D3).
 *
 * Uses [GetSignInWithGoogleOption] for interactive sign-in and [GetGoogleIdOption]
 * for silent startup auto sign-in — strictly one option per [GetCredentialRequest]
 * so Android 15/16 (API 35/36) Credential Manager sheets stay responsive.
 */
class GoogleSignInClient internal constructor(
    private val context: Context,
    private val webClientIdProvider: () -> String,
    private val credentialManager: CredentialManager,
    private val exchange: suspend (String) -> AuthResult,
    private val existingSession: () -> FirebaseUser?,
) {

    constructor(context: Context) : this(
        context = context.applicationContext,
        webClientIdProvider = { context.applicationContext.getString(R.string.default_web_client_id) },
        credentialManager = CredentialManager.create(context.applicationContext),
        exchange = ::exchangeWithFirebase,
        existingSession = { kotlin.runCatching { Firebase.auth.currentUser }.getOrNull() },
    )

    /** Live stream of the currently authenticated Google user, or null when signed out. */
    fun observeAuthState(): Flow<GoogleUser?> = callbackFlow {
        val auth = Firebase.auth
        trySend(auth.currentUser?.let(::toGoogleUser))
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.let(::toGoogleUser))
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /** Interactive Google Sign-In using native Jetpack Credential Manager. */
    suspend fun signIn(activity: Activity): GoogleSignInResult {
        val clientId = resolveClientId()
            ?: return GoogleSignInResult.Failed(MISSING_CLIENT_ID)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
        return executeCredentialRequest(activity, request)
    }

    /**
     * Silent auto sign-in on startup for returning users who already authorized an account.
     * Returns [GoogleSignInResult.Cancelled] silently if no authorized account is cached.
     */
    suspend fun attemptSilentSignIn(activity: Activity): GoogleSignInResult {
        val existing = currentUser()
        if (existing != null) return GoogleSignInResult.Success(existing)
        val clientId = resolveClientId() ?: return GoogleSignInResult.Cancelled
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        return executeCredentialRequest(activity, request, treatNoCredentialAsCancel = true)
    }

    /** The account already signed in on this device, or null. */
    fun currentUser(): GoogleUser? = existingSession()?.let(::toGoogleUser)

    /**
     * Clears Credential Manager state and signs out of Firebase inside [NonCancellable]
     * so UI unmount cannot interrupt teardown.
     */
    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
                // Local credential cache may already be empty; proceed to Firebase sign-out.
            } finally {
                Firebase.auth.signOut()
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun executeCredentialRequest(
        activity: Activity,
        request: GetCredentialRequest,
        treatNoCredentialAsCancel: Boolean = false,
    ): GoogleSignInResult = try {
        val response = credentialManager.getCredential(activity, request)
        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val session = exchange(idToken)
            val user = session.user ?: return GoogleSignInResult.Failed(MISSING_FIREBASE_USER)
            GoogleSignInResult.Success(toGoogleUser(user))
        } else {
            GoogleSignInResult.Failed(UNEXPECTED_CREDENTIAL)
        }
    } catch (_: GetCredentialCancellationException) {
        GoogleSignInResult.Cancelled
    } catch (e: NoCredentialException) {
        if (treatNoCredentialAsCancel) {
            GoogleSignInResult.Cancelled
        } else {
            GoogleSignInResult.Failed(e.localizedMessage ?: NO_GOOGLE_ACCOUNT)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        GoogleSignInResult.Failed(e.localizedMessage ?: SIGN_IN_FAILED)
    }

    @Suppress("TooGenericExceptionCaught")
    private fun resolveClientId(): String? = try {
        webClientIdProvider().takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun toGoogleUser(firebaseUser: FirebaseUser): GoogleUser = GoogleUser(
        uid = firebaseUser.uid,
        email = firebaseUser.email,
        displayName = firebaseUser.displayName,
        photoUri = firebaseUser.photoUrl?.toString(),
    )

    companion object {
        private const val MISSING_CLIENT_ID =
            "Google Sign-In configuration missing (default_web_client_id)."
        private const val MISSING_FIREBASE_USER =
            "Firebase returned no user for the Google credential."
        private const val UNEXPECTED_CREDENTIAL = "Unexpected credential type returned."
        private const val NO_GOOGLE_ACCOUNT =
            "No Google account available on this device. Add one in Android Settings."
        private const val SIGN_IN_FAILED = "Google Sign-In failed."

        internal suspend fun exchangeWithFirebase(idToken: String): AuthResult {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            return Firebase.auth.signInWithCredential(credential).awaitTask()
        }
    }
}
