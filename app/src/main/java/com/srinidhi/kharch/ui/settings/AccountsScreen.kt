package com.srinidhi.kharch.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.srinidhi.kharch.ui.components.GlassButton
import com.srinidhi.kharch.ui.components.GlassButtonVariant
import com.srinidhi.kharch.ui.components.GlassCard
import com.srinidhi.kharch.ui.components.GlassTextField
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.glass.GlassSurface
import com.srinidhi.kharch.ui.theme.GlassShape
import com.srinidhi.kharch.ui.theme.GlassTier
import com.srinidhi.kharch.ui.theme.currentGlassTheme

/** A linked Google account as rendered on the Accounts screen. */
data class AccountMember(
    val uid: String,
    val email: String? = null,
    val displayName: String? = null,
    val photoUri: String? = null,
    val isActive: Boolean = false,
)

/** Everything the Accounts screen renders. */
data class AccountsUiState(
    val ledgerId: String = "",
    val ledgerName: String = "Kharch",
    val memberCount: Int = 0,
    val expenseCount: Int = 0,
    val lastSynced: String = "",
    val members: List<AccountMember> = emptyList(),
    val signedInEmail: String? = null,
    val signedInName: String? = null,
    val isSignedIn: Boolean = false,
    val showChoiceSheet: Boolean = false,
    val pendingLinkEmail: String? = null,
    val availableLedgers: Int = 1,
    val removeBlockedReason: String? = null,
    val isBusy: Boolean = false,
)

@Suppress("LongParameterList", "LongMethod")
@Composable
fun AccountsScreen(
    state: AccountsUiState = AccountsUiState(),
    onSignIn: () -> Unit = {},
    onLinkAccount: () -> Unit = {},
    onRemoveAccount: (String) -> Unit = {},
    onSwitchLedger: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onJoinByInviteId: (String) -> Unit = {},
    onSignOut: () -> Unit = {},
    onChoiceJoin: () -> Unit = {},
    onChoiceStartSeparate: () -> Unit = {},
    onChoiceDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    val context = LocalContext.current
    var inviteInput by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }

    FrostedBackdrop(
        modifier = modifier.fillMaxSize(),
        overlay = glass.colors.backdropOverlay,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Accounts & Shared Ledger",
                style = MaterialTheme.typography.headlineSmall,
                color = glass.colors.onPrimary,
                fontWeight = FontWeight.SemiBold,
            )

            if (!state.isSignedIn) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.colors.onPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Sync expenses automatically across devices and share one live " +
                                "ledger with up to 5 Google accounts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.colors.onSecondary,
                        )
                        GlassButton(
                            text = if (state.isBusy) "Signing in…" else "Sign in with Google",
                            onClick = onSignIn,
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("accounts_sign_in_button"),
                        )
                    }
                }
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = state.ledgerName,
                            style = MaterialTheme.typography.titleLarge,
                            color = glass.colors.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${state.memberCount} member(s) · ${state.expenseCount} " +
                                "expenses · ${state.lastSynced}",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.colors.onSecondary,
                        )
                        if (state.ledgerId.isNotBlank()) {
                            Text(
                                text = "Invite ID: ${state.ledgerId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.colors.onSecondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GlassButton(
                                    text = if (copiedNotice) "Copied!" else "Copy ID",
                                    onClick = {
                                        copyInviteId(context, state.ledgerId)
                                        copiedNotice = true
                                    },
                                    variant = GlassButtonVariant.Ghost,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassButton(
                                    text = "Share invite",
                                    onClick = { shareInviteId(context, state.ledgerName, state.ledgerId) },
                                    variant = GlassButtonVariant.Primary,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("share_invite_button"),
                                )
                            }
                        }
                        GlassButton(
                            text = "Sync now",
                            onClick = onSyncNow,
                            variant = GlassButtonVariant.Ghost,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("accounts_sync_now_button"),
                        )
                    }
                }
            }

            state.members.forEach { member ->
                MemberRow(
                    member = member,
                    canRemove = state.members.size > 1,
                    onRemove = { onRemoveAccount(member.uid) },
                )
            }

            if (state.isSignedIn) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Join another shared ledger",
                            style = MaterialTheme.typography.titleSmall,
                            color = glass.colors.onPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                        GlassTextField(
                            value = inviteInput,
                            onValueChange = { inviteInput = it },
                            label = "Ledger Invite ID",
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("accounts_join_id_input"),
                        )
                        GlassButton(
                            text = "Join shared ledger",
                            onClick = {
                                onJoinByInviteId(inviteInput)
                                inviteInput = ""
                            },
                            enabled = inviteInput.isNotBlank() && !state.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("accounts_join_button"),
                        )
                    }
                }
            }

            if (state.removeBlockedReason != null) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.removeBlockedReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.colors.onSecondary,
                    )
                }
            }

            if (state.isBusy) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = glass.colors.accentFill)
                }
            }

            if (state.isSignedIn) {
                GlassButton(
                    text = "Link another Google account",
                    onClick = onLinkAccount,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_google_account_button"),
                )

                if (state.availableLedgers > 1) {
                    GlassButton(
                        text = "Switch ledger (${state.availableLedgers})",
                        onClick = onSwitchLedger,
                        variant = GlassButtonVariant.Ghost,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                GlassButton(
                    text = "Sign out",
                    onClick = onSignOut,
                    variant = GlassButtonVariant.Ghost,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accounts_sign_out_button"),
                )
            }

            Spacer(modifier = Modifier.height(88.dp))
        }

        if (state.showChoiceSheet) {
            ChoiceSheet(
                accountEmail = state.pendingLinkEmail,
                onJoin = onChoiceJoin,
                onStartSeparate = onChoiceStartSeparate,
                onDismiss = onChoiceDismiss,
            )
        }
    }
}

@Composable
private fun MemberRow(
    member: AccountMember,
    canRemove: Boolean,
    onRemove: () -> Unit,
) {
    val glass = currentGlassTheme()

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(glass.colors.accentFill.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials(member),
                    style = MaterialTheme.typography.labelLarge,
                    color = glass.colors.onPrimary,
                    fontWeight = FontWeight.Medium,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = member.email ?: member.uid,
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.colors.onPrimary,
                )
                if (member.displayName != null) {
                    Text(
                        text = member.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.colors.onSecondary,
                    )
                }
                if (member.isActive) {
                    Text(
                        text = "Active account",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.colors.credit,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            if (canRemove) {
                GlassButton(
                    text = "Remove",
                    onClick = onRemove,
                    variant = GlassButtonVariant.Ghost,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
    accountEmail: String?,
    onJoin: () -> Unit,
    onStartSeparate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = currentGlassTheme()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null,
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            tier = GlassTier.Exaggerated,
            shape = GlassShape.sheet,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Join or start a new ledger?",
                    style = MaterialTheme.typography.titleLarge,
                    color = glass.colors.onPrimary,
                )
                Text(
                    text = buildString {
                        if (!accountEmail.isNullOrBlank()) {
                            append("Signed in as $accountEmail. ")
                        }
                        append("Join this shared ledger to sync expenses together, or start a separate ledger.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.colors.onSecondary,
                )
                GlassButton(
                    text = "Join this ledger",
                    onClick = onJoin,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassButton(
                    text = "Start a separate ledger",
                    onClick = onStartSeparate,
                    variant = GlassButtonVariant.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun copyInviteId(context: Context, inviteId: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Kharch Ledger ID", inviteId))
}

private fun shareInviteId(context: Context, ledgerName: String, inviteId: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Join my Kharch ledger: $ledgerName")
        putExtra(
            Intent.EXTRA_TEXT,
            "Join \"$ledgerName\" in Kharch to track shared expenses.\n\nLedger Invite ID: $inviteId",
        )
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share ledger invite"))
}

private fun initials(member: AccountMember): String {
    val source = member.displayName ?: member.email ?: member.uid
    return source.trim().take(1).uppercase()
}
