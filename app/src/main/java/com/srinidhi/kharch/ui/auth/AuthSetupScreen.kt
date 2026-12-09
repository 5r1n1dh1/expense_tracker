package com.srinidhi.kharch.ui.auth

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srinidhi.kharch.R
import com.srinidhi.kharch.data.auth.GoogleUser
import com.srinidhi.kharch.ui.components.GlassButton
import com.srinidhi.kharch.ui.components.GlassButtonVariant
import com.srinidhi.kharch.ui.components.GlassCard
import com.srinidhi.kharch.ui.components.GlassTextField
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.theme.GlassShape
import com.srinidhi.kharch.ui.theme.currentGlassTheme

@Composable
fun AuthSetupScreen(
    state: AuthUiState,
    onSignIn: (Activity) -> Unit,
    onCompleteSetup: (user: GoogleUser, ledgerName: String) -> Unit,
    onJoinLedger: (user: GoogleUser, inviteId: String) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    val activity = LocalContext.current.findActivity()

    FrostedBackdrop(
        modifier = modifier.fillMaxSize(),
        overlay = glass.colors.backdropOverlay,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            when (state) {
                is AuthUiState.Unauthenticated -> {
                    WelcomeSignInContent(
                        isLoading = state.isLoading,
                        errorMessage = state.errorMessage,
                        onSignInClicked = { activity?.let(onSignIn) },
                        onContinueOffline = onDismiss,
                    )
                }
                is AuthUiState.SetupNeeded -> {
                    SetupProcessContent(
                        user = state.user,
                        defaultLedgerName = state.defaultLedgerName,
                        isLoading = state.isLoading,
                        errorMessage = state.errorMessage,
                        onComplete = { name -> onCompleteSetup(state.user, name) },
                        onJoinLedger = { inviteId -> onJoinLedger(state.user, inviteId) },
                        onSignOut = onSignOut,
                    )
                }
                else -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = glass.colors.accentFill)
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeSignInContent(
    isLoading: Boolean,
    errorMessage: String?,
    onSignInClicked: () -> Unit,
    onContinueOffline: () -> Unit,
) {
    val glass = currentGlassTheme()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(glass.colors.accentFill.copy(alpha = 0.22f))
                .border(1.dp, glass.defaultTokens.effectiveInnerStroke, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_cat_payments),
                contentDescription = "Kharch",
                tint = glass.colors.onPrimary,
                modifier = Modifier.size(34.dp),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Kharch",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = glass.colors.onPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Minimal expense ledger with instant\ncross-account cloud sync",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = glass.colors.onSecondary,
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FeatureRow(
                    iconRes = R.drawable.ic_cat_home,
                    title = "Cross-Account Shared Ledger",
                    description = "Track and sync expenses across up to 5 Google accounts.",
                )
                FeatureRow(
                    iconRes = R.drawable.ic_cat_payments,
                    title = "Exact INR Precision",
                    description = "Paise-accurate math with Indian Lakh and Crore formatting.",
                )
                FeatureRow(
                    iconRes = R.drawable.ic_cat_receipt_long,
                    title = "Offline-First Privacy",
                    description = "Log expenses anywhere; changes sync automatically when online.",
                )
            }
        }

        if (errorMessage != null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.colors.expenseAccent,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (isLoading) {
            CircularProgressIndicator(color = glass.colors.accentFill)
        } else {
            GoogleSignInButton(
                onClick = onSignInClicked,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("google_sign_in_button"),
            )
            GlassButton(
                text = "Continue without syncing",
                onClick = onContinueOffline,
                variant = GlassButtonVariant.Ghost,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("continue_offline_button"),
            )
        }
    }
}

@Composable
private fun GoogleSignInButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(52.dp)
            .clip(GlassShape.chip)
            .border(1.dp, glass.colors.accentFill.copy(alpha = 0.55f), GlassShape.chip),
        color = glass.colors.accentFill.copy(alpha = 0.2f),
        shape = GlassShape.chip,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "G",
                fontWeight = FontWeight.Black,
                fontSize = 20.sp,
                color = glass.colors.accentFill,
                modifier = Modifier.padding(end = 12.dp),
            )
            Text(
                text = "Sign in with Google",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = glass.colors.onPrimary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupProcessContent(
    user: GoogleUser,
    defaultLedgerName: String,
    isLoading: Boolean,
    errorMessage: String?,
    onComplete: (String) -> Unit,
    onJoinLedger: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val glass = currentGlassTheme()
    val scrollState = rememberScrollState()
    var ledgerName by remember { mutableStateOf(defaultLedgerName) }
    var inviteId by remember { mutableStateOf("") }
    var joiningExisting by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Text(
                text = "Set Up Your Ledger",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = glass.colors.onPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Signed in as ${user.displayName ?: user.label}",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.colors.onSecondary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ModeChip(
                label = "New ledger",
                selected = !joiningExisting,
                onClick = { joiningExisting = false },
                modifier = Modifier.weight(1f),
            )
            ModeChip(
                label = "Join shared",
                selected = joiningExisting,
                onClick = { joiningExisting = true },
                modifier = Modifier.weight(1f),
            )
        }

        if (!joiningExisting) {
            CreateLedgerSection(
                ledgerName = ledgerName,
                onLedgerNameChange = { ledgerName = it },
            )
        } else {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter Shared Ledger ID",
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.colors.onPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Paste the invite ID shared from another signed-in account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.colors.onSecondary,
                    )
                    GlassTextField(
                        value = inviteId,
                        onValueChange = { inviteId = it },
                        label = "Ledger Invite ID",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("join_ledger_id_input"),
                    )
                }
            }
        }

        if (errorMessage != null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.colors.expenseAccent,
                )
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = glass.colors.accentFill)
            }
        } else {
            GlassButton(
                text = if (joiningExisting) "Join Shared Ledger" else "Create & Start Syncing",
                onClick = {
                    if (joiningExisting) onJoinLedger(inviteId) else onComplete(ledgerName)
                },
                enabled = if (joiningExisting) inviteId.isNotBlank() else true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_setup_button"),
            )
            GlassButton(
                text = "Sign out",
                onClick = onSignOut,
                variant = GlassButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateLedgerSection(
    ledgerName: String,
    onLedgerNameChange: (String) -> Unit,
) {
    val glass = currentGlassTheme()
    val suggestions = listOf("Personal Expenses", "Family Ledger", "Home & Bills", "Shared Flat")
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassTextField(
                value = ledgerName,
                onValueChange = onLedgerNameChange,
                label = "Ledger Name",
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ledger_name_input"),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { suggestion ->
                    val isSelected = ledgerName == suggestion
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) {
                                    glass.colors.accentFill.copy(alpha = 0.28f)
                                } else {
                                    glass.colors.accentFill.copy(alpha = 0.08f)
                                },
                            )
                            .border(
                                1.dp,
                                if (isSelected) {
                                    glass.colors.accentFill
                                } else {
                                    glass.defaultTokens.effectiveInnerStroke
                                },
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { onLedgerNameChange(suggestion) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) glass.colors.onPrimary else glass.colors.onSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(GlassShape.chip)
            .background(
                if (selected) {
                    glass.colors.accentFill.copy(alpha = 0.28f)
                } else {
                    glass.colors.accentFill.copy(alpha = 0.06f)
                },
            )
            .border(
                1.dp,
                if (selected) glass.colors.accentFill else glass.defaultTokens.effectiveInnerStroke,
                GlassShape.chip,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) glass.colors.onPrimary else glass.colors.onSecondary,
        )
    }
}

@Composable
private fun FeatureRow(
    iconRes: Int,
    title: String,
    description: String,
) {
    val glass = currentGlassTheme()

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(glass.colors.accentFill.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = glass.colors.onPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = glass.colors.onPrimary,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = glass.colors.onSecondary,
            )
        }
    }
}
