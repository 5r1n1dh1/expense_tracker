package com.srinidhi.kharch.ui.auth

import android.app.Activity
import com.srinidhi.kharch.data.auth.GoogleSignInClient
import com.srinidhi.kharch.data.auth.GoogleSignInResult
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.workspace.WorkspaceManager
import com.srinidhi.kharch.sync.SyncTrigger
import javax.inject.Inject
import javax.inject.Singleton

/** Link another Google account (§6.2) via Credential Manager with join-vs-start choice. */
@Singleton
class LinkAccountFlow @Inject constructor(
    private val signInClient: GoogleSignInClient,
    private val workspaceManager: WorkspaceManager,
    private val settingsStore: SettingsStore,
    private val syncTrigger: SyncTrigger,
) {

    sealed interface LinkResult {
        data class ReadyForChoice(val uid: String, val email: String?) : LinkResult
        data class Joined(val workspaceId: String, val uid: String) : LinkResult
        data class StartedNew(val workspaceId: String, val uid: String) : LinkResult
        data object Cancelled : LinkResult
        data class Failed(val reason: String) : LinkResult
    }

    /** Launches Google account picker via Credential Manager to authenticate a second account. */
    suspend fun authenticateAccount(activity: Activity): LinkResult =
        when (val result = signInClient.signIn(activity)) {
            is GoogleSignInResult.Success -> {
                LinkResult.ReadyForChoice(result.user.uid, result.user.email)
            }
            is GoogleSignInResult.Cancelled -> LinkResult.Cancelled
            is GoogleSignInResult.Failed -> LinkResult.Failed(result.reason)
        }

    @Suppress("TooGenericExceptionCaught")
    suspend fun linkToWorkspace(uid: String, workspaceId: String): LinkResult = try {
        val ws = workspaceManager.joinWorkspaceById(workspaceId, uid)
        settingsStore.setActiveAuth(uid, ws.id)
        syncTrigger.requestForegroundSync()
        LinkResult.Joined(ws.id, uid)
    } catch (e: Exception) {
        LinkResult.Failed(e.message ?: "Failed to link account")
    }

    @Suppress("TooGenericExceptionCaught")
    suspend fun startSeparateLedger(uid: String, name: String = "Shared Ledger"): LinkResult = try {
        val ws = workspaceManager.createWorkspace(uid, name)
        settingsStore.setActiveAuth(uid, ws.id)
        syncTrigger.requestForegroundSync()
        LinkResult.StartedNew(ws.id, uid)
    } catch (e: Exception) {
        LinkResult.Failed(e.message ?: "Failed to start new ledger")
    }
}
