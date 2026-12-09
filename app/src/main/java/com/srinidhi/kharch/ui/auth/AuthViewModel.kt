package com.srinidhi.kharch.ui.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.srinidhi.kharch.data.auth.GoogleSignInClient
import com.srinidhi.kharch.data.auth.GoogleUser
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.workspace.WorkspaceManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val signInFlow: SignInFlow,
    private val signInClient: GoogleSignInClient,
    private val workspaceManager: WorkspaceManager,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Loading)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        checkCurrentAuth()
    }

    fun checkCurrentAuth() {
        viewModelScope.launch {
            val user = signInClient.currentUser()
            if (user == null) {
                _uiState.value = AuthUiState.Unauthenticated()
                return@launch
            }
            val wid = workspaceManager.workspaceId()
            _uiState.value = if (wid != null) {
                AuthUiState.Authenticated(user, wid)
            } else {
                AuthUiState.SetupNeeded(user)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun signInWithGoogle(activity: Activity) {
        _uiState.value = AuthUiState.Unauthenticated(isLoading = true)
        viewModelScope.launch {
            try {
                when (val result = signInFlow.signInWithGoogle(activity)) {
                    is SignInFlow.SignInFlowResult.Success -> {
                        _uiState.value = AuthUiState.Authenticated(result.user, result.workspaceId)
                    }
                    is SignInFlow.SignInFlowResult.NeedsSetup -> {
                        _uiState.value = AuthUiState.SetupNeeded(result.user)
                    }
                    is SignInFlow.SignInFlowResult.Cancelled -> {
                        _uiState.value = AuthUiState.Unauthenticated(isLoading = false)
                    }
                    is SignInFlow.SignInFlowResult.Failed -> {
                        _uiState.value = AuthUiState.Unauthenticated(
                            isLoading = false,
                            errorMessage = result.reason,
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Unauthenticated(
                    isLoading = false,
                    errorMessage = e.message ?: "Google Sign-In failed",
                )
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun completeSetup(user: GoogleUser, ledgerName: String) {
        _uiState.value = AuthUiState.SetupNeeded(
            user = user,
            defaultLedgerName = ledgerName,
            isLoading = true,
        )
        viewModelScope.launch {
            try {
                val wid = signInFlow.completeSetup(user.uid, ledgerName)
                _uiState.value = AuthUiState.Authenticated(user, wid)
            } catch (e: Exception) {
                _uiState.value = AuthUiState.SetupNeeded(
                    user = user,
                    defaultLedgerName = ledgerName,
                    isLoading = false,
                    errorMessage = e.message ?: "Failed to create ledger",
                )
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun joinLedger(user: GoogleUser, inviteId: String) {
        _uiState.value = AuthUiState.SetupNeeded(
            user = user,
            isLoading = true,
        )
        viewModelScope.launch {
            try {
                val wid = signInFlow.joinByInviteId(user.uid, inviteId)
                _uiState.value = AuthUiState.Authenticated(user, wid)
            } catch (e: Exception) {
                _uiState.value = AuthUiState.SetupNeeded(
                    user = user,
                    isLoading = false,
                    errorMessage = e.message ?: "Could not find shared ledger",
                )
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            signInClient.signOut()
            settingsStore.clearActiveAuth()
            _uiState.value = AuthUiState.Unauthenticated()
        }
    }
}
