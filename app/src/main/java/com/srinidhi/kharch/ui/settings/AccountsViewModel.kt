package com.srinidhi.kharch.ui.settings

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.srinidhi.kharch.data.auth.GoogleSignInClient
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.workspace.RemovalOutcome
import com.srinidhi.kharch.data.workspace.WorkspaceManager
import com.srinidhi.kharch.sync.SyncStateHolder
import com.srinidhi.kharch.sync.SyncStatus
import com.srinidhi.kharch.sync.SyncTrigger
import com.srinidhi.kharch.ui.auth.LinkAccountFlow
import com.srinidhi.kharch.ui.auth.SignInFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val workspaceManager: WorkspaceManager,
    private val signInClient: GoogleSignInClient,
    private val signInFlow: SignInFlow,
    private val linkAccountFlow: LinkAccountFlow,
    private val expenseDao: ExpenseDao,
    private val settingsStore: SettingsStore,
    private val syncStateHolder: SyncStateHolder,
    private val syncTrigger: SyncTrigger,
) : ViewModel() {

    private val pendingLinkUid = MutableStateFlow<String?>(null)
    private val pendingLinkEmail = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val isBusy = MutableStateFlow(false)

    val uiState: StateFlow<AccountsUiState> = combine(
        combine(
            workspaceManager.observeWorkspace(),
            workspaceManager.observeAllWorkspaces(),
            workspaceManager.activeAuthUid,
            signInClient.observeAuthState(),
        ) { workspace, allWorkspaces, activeUid, authUser ->
            AccountDataBundle(workspace, allWorkspaces, activeUid, authUser)
        },
        combine(
            expenseDao.observeAllLive(),
            syncStateHolder.status,
            pendingLinkUid,
            statusMessage,
            isBusy,
        ) { expenses, syncStatus, linkUid, message, busy ->
            AccountStatusBundle(expenses.size, syncStatus, linkUid, message, busy)
        },
    ) { data, status ->
        val user = data.authUser ?: signInClient.currentUser()
        val workspace = data.workspace
        val members = workspace?.memberUids?.map { uid ->
            val isActive = uid == data.activeUid || uid == user?.uid
            AccountMember(
                uid = uid,
                email = if (uid == user?.uid) user.email else null,
                displayName = if (uid == user?.uid) user.displayName else null,
                photoUri = if (uid == user?.uid) user.photoUri else null,
                isActive = isActive,
            )
        }.orEmpty()

        val syncLabel = when (val s = status.syncStatus) {
            is SyncStatus.Syncing -> "Syncing…"
            is SyncStatus.Synced -> if (s.pending > 0) "${s.pending} pending" else "Synced"
            is SyncStatus.QuotaLocked -> "Quota paused"
            is SyncStatus.Offline -> if (user == null) "Local only" else "Ready to sync"
        }

        AccountsUiState(
            ledgerId = workspace?.id.orEmpty(),
            ledgerName = workspace?.name ?: "Personal Ledger",
            memberCount = workspace?.memberUids?.size ?: 0,
            expenseCount = status.expenseCount,
            lastSynced = syncLabel,
            members = members,
            signedInEmail = user?.email,
            signedInName = user?.displayName,
            isSignedIn = user != null,
            showChoiceSheet = status.pendingLinkUid != null,
            pendingLinkEmail = pendingLinkEmail.value,
            availableLedgers = data.allWorkspaces.size.coerceAtLeast(1),
            removeBlockedReason = status.message,
            isBusy = status.busy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountsUiState(),
    )

    fun signInWithGoogle(activity: Activity) {
        if (isBusy.value) return
        isBusy.value = true
        statusMessage.value = null
        viewModelScope.launch {
            try {
                when (val result = signInFlow.signInWithGoogle(activity)) {
                    is SignInFlow.SignInFlowResult.Success -> {
                        statusMessage.value = "Signed in and syncing ledger"
                    }
                    is SignInFlow.SignInFlowResult.NeedsSetup -> {
                        signInFlow.completeSetup(result.user.uid, "Personal Ledger")
                        statusMessage.value = "Ledger created and syncing"
                    }
                    is SignInFlow.SignInFlowResult.Cancelled -> Unit
                    is SignInFlow.SignInFlowResult.Failed -> {
                        statusMessage.value = result.reason
                    }
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    fun onLinkAccountClicked(activity: Activity) {
        if (isBusy.value) return
        isBusy.value = true
        statusMessage.value = null
        viewModelScope.launch {
            try {
                when (val result = linkAccountFlow.authenticateAccount(activity)) {
                    is LinkAccountFlow.LinkResult.ReadyForChoice -> {
                        pendingLinkEmail.value = result.email
                        pendingLinkUid.value = result.uid
                    }
                    is LinkAccountFlow.LinkResult.Cancelled -> Unit
                    is LinkAccountFlow.LinkResult.Failed -> statusMessage.value = result.reason
                    is LinkAccountFlow.LinkResult.Joined -> statusMessage.value = "Account linked"
                    is LinkAccountFlow.LinkResult.StartedNew -> statusMessage.value = "New ledger started"
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    fun dismissChoice() {
        pendingLinkUid.value = null
        pendingLinkEmail.value = null
    }

    fun joinLedger() {
        val uid = pendingLinkUid.value ?: return
        dismissChoice()
        viewModelScope.launch {
            isBusy.value = true
            try {
                val wid = workspaceManager.workspaceId()
                if (wid == null) {
                    val res = linkAccountFlow.startSeparateLedger(uid, "Shared Ledger")
                    statusMessage.value = when (res) {
                        is LinkAccountFlow.LinkResult.Failed -> res.reason
                        else -> "Ledger created and syncing"
                    }
                } else {
                    val res = linkAccountFlow.linkToWorkspace(uid, wid)
                    statusMessage.value = when (res) {
                        is LinkAccountFlow.LinkResult.Failed -> res.reason
                        else -> "Account joined this shared ledger"
                    }
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    fun startSeparateLedger() {
        val uid = pendingLinkUid.value ?: signInClient.currentUser()?.uid ?: return
        dismissChoice()
        viewModelScope.launch {
            isBusy.value = true
            try {
                when (val res = linkAccountFlow.startSeparateLedger(uid, "New Ledger")) {
                    is LinkAccountFlow.LinkResult.Failed -> statusMessage.value = res.reason
                    else -> statusMessage.value = "Started a separate ledger"
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun joinByInviteId(inviteId: String) {
        val cleanId = inviteId.trim()
        if (cleanId.isEmpty()) return
        viewModelScope.launch {
            val user = signInClient.currentUser()
            if (user == null) {
                statusMessage.value = "Sign in with Google first to join a shared ledger."
                return@launch
            }
            isBusy.value = true
            statusMessage.value = null
            try {
                signInFlow.joinByInviteId(user.uid, cleanId)
                statusMessage.value = "Joined shared ledger — syncing expenses"
            } catch (e: Exception) {
                statusMessage.value = e.message ?: "Could not join ledger ID"
            } finally {
                isBusy.value = false
            }
        }
    }

    fun switchToNextLedger() {
        viewModelScope.launch {
            val all = workspaceManager.observeAllWorkspaces().firstOrNull().orEmpty()
            if (all.size <= 1) return@launch
            val currentId = workspaceManager.workspaceId()
            val idx = all.indexOfFirst { it.id == currentId }
            val next = all[(idx + 1) % all.size]
            workspaceManager.switchWorkspace(next.id)
            syncTrigger.requestForegroundSync()
            statusMessage.value = "Switched to ${next.name}"
        }
    }

    fun syncNow() {
        if (signInClient.currentUser() == null) {
            statusMessage.value = "Sign in with Google to sync across devices."
            return
        }
        syncTrigger.requestForegroundSync()
    }

    fun removeAccount(uid: String) {
        viewModelScope.launch {
            when (workspaceManager.removeAccount(uid)) {
                is RemovalOutcome.LastMember -> {
                    statusMessage.value = "Cannot remove the only member of the ledger."
                }
                is RemovalOutcome.Removed -> {
                    statusMessage.value = "Member removed"
                }
                is RemovalOutcome.NoWorkspace -> {
                    statusMessage.value = null
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            signInClient.signOut()
            settingsStore.clearActiveAuth()
            statusMessage.value = "Signed out (local expenses kept safely on device)"
        }
    }

    private data class AccountDataBundle(
        val workspace: com.srinidhi.kharch.core.model.Workspace?,
        val allWorkspaces: List<com.srinidhi.kharch.core.model.Workspace>,
        val activeUid: String?,
        val authUser: com.srinidhi.kharch.data.auth.GoogleUser?,
    )

    private data class AccountStatusBundle(
        val expenseCount: Int,
        val syncStatus: SyncStatus,
        val pendingLinkUid: String?,
        val message: String?,
        val busy: Boolean,
    )
}
