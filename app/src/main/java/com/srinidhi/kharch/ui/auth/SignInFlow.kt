package com.srinidhi.kharch.ui.auth

import android.app.Activity
import com.srinidhi.kharch.data.auth.GoogleSignInClient
import com.srinidhi.kharch.data.auth.GoogleSignInResult
import com.srinidhi.kharch.data.auth.GoogleUser
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.workspace.WorkspaceManager
import com.srinidhi.kharch.sync.SyncTrigger
import javax.inject.Inject
import javax.inject.Singleton

/** First-run and account onboarding sign-in flow using Jetpack Credential Manager. */
@Singleton
class SignInFlow @Inject constructor(
    private val signInClient: GoogleSignInClient,
    private val settingsStore: SettingsStore,
    private val workspaceManager: WorkspaceManager,
    private val syncTrigger: SyncTrigger,
) {

    sealed interface SignInFlowResult {
        data class Success(val user: GoogleUser, val workspaceId: String) : SignInFlowResult
        data class NeedsSetup(val user: GoogleUser) : SignInFlowResult
        data object Cancelled : SignInFlowResult
        data class Failed(val reason: String) : SignInFlowResult
    }

    /** Launches interactive Google Sign-In via Credential Manager and discovers any shared ledger. */
    suspend fun signInWithGoogle(activity: Activity): SignInFlowResult =
        when (val result = signInClient.signIn(activity)) {
            is GoogleSignInResult.Success -> resolveSignedInUser(result.user)
            is GoogleSignInResult.Cancelled -> SignInFlowResult.Cancelled
            is GoogleSignInResult.Failed -> SignInFlowResult.Failed(result.reason)
        }

    /** Attempts silent sign-in for returning users who already authorized Google Sign-In. */
    suspend fun trySilentSignIn(activity: Activity): SignInFlowResult {
        val current = signInClient.currentUser()
        if (current != null) return resolveSignedInUser(current)
        return when (val result = signInClient.attemptSilentSignIn(activity)) {
            is GoogleSignInResult.Success -> resolveSignedInUser(result.user)
            is GoogleSignInResult.Cancelled -> SignInFlowResult.Cancelled
            is GoogleSignInResult.Failed -> SignInFlowResult.Failed(result.reason)
        }
    }

    /** Creates a new shared ledger with [ledgerName], activates auth, and triggers sync. */
    suspend fun completeSetup(uid: String, ledgerName: String): String {
        val name = ledgerName.trim().ifEmpty { "Personal Expenses" }
        val workspace = workspaceManager.createWorkspace(uid, name)
        settingsStore.setActiveAuth(uid, workspace.id)
        syncTrigger.schedulePeriodicSync()
        syncTrigger.requestForegroundSync()
        return workspace.id
    }

    /** Joins an existing shared ledger by its invite ID, activates auth, and pulls shared data. */
    suspend fun joinByInviteId(uid: String, inviteId: String): String {
        val workspace = workspaceManager.joinWorkspaceById(inviteId, uid)
        settingsStore.setActiveAuth(uid, workspace.id)
        syncTrigger.schedulePeriodicSync()
        syncTrigger.requestForegroundSync()
        return workspace.id
    }

    private suspend fun resolveSignedInUser(user: GoogleUser): SignInFlowResult {
        val discovered = workspaceManager.discoverCloudWorkspace(user.uid)
        if (discovered != null) {
            settingsStore.setActiveAuth(user.uid, discovered.id)
            syncTrigger.schedulePeriodicSync()
            syncTrigger.requestForegroundSync()
            return SignInFlowResult.Success(user, discovered.id)
        }
        val localWid = workspaceManager.workspaceId()
        if (localWid != null) {
            val workspace = workspaceManager.ensureWorkspace(user.uid)
            settingsStore.setActiveAuth(user.uid, workspace.id)
            syncTrigger.schedulePeriodicSync()
            syncTrigger.requestForegroundSync()
            return SignInFlowResult.Success(user, workspace.id)
        }
        return SignInFlowResult.NeedsSetup(user)
    }
}
