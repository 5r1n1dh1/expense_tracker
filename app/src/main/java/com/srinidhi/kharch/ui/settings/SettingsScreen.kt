package com.srinidhi.kharch.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.srinidhi.kharch.core.startup.StartupCrashReporter
import com.srinidhi.kharch.data.prefs.GlassIntensityPreference
import com.srinidhi.kharch.data.prefs.ThemePreference
import com.srinidhi.kharch.ui.BuildInfo
import com.srinidhi.kharch.ui.components.GlassButton
import com.srinidhi.kharch.ui.components.GlassButtonVariant
import com.srinidhi.kharch.ui.components.GlassCard
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.theme.currentGlassTheme
import com.srinidhi.kharch.update.UpdateDialog
import com.srinidhi.kharch.update.UpdateResult

/** Everything the settings screen renders. */
data class SettingsUiState(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val glassIntensity: GlassIntensityPreference = GlassIntensityPreference.EXAGGERATED,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val ledgerName: String = "Kharch",
    val memberCount: Int = 0,
    val expenseCount: Int = 0,
    val lastSynced: String = "",
    val isSyncing: Boolean = false,
    val updateStatus: String? = null,
    val updateResult: UpdateResult? = null,
    val privacyText: String = "",
    val aboutText: String = "",
    val importPreview: String? = null,
)

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    onManageCategories: () -> Unit,
    onOpenAuth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::exportJsonToUri) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let(viewModel::exportCsvToUri) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::importJsonFromUri) }

    SettingsScreen(
        state = state,
        onThemeSelected = viewModel::setTheme,
        onGlassIntensitySelected = viewModel::setGlassIntensity,
        onHighContrastChange = viewModel::setHighContrast,
        onReduceMotionChange = viewModel::setReduceMotion,
        onHapticsChange = viewModel::setHaptics,
        onRetrySync = viewModel::retrySync,
        onEraseLedger = viewModel::eraseLedger,
        onExportJson = { exportJsonLauncher.launch("kharch-backup.json") },
        onExportCsv = { exportCsvLauncher.launch("kharch-expenses.csv") },
        onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/*")) },
        onCheckUpdates = viewModel::checkForUpdates,
        onReportIssue = { shareDiagnosticsReport(context) },
        onManageCategories = onManageCategories,
        onOpenAuth = onOpenAuth,
        onDownloadUpdate = { url -> openUrl(context, url) },
        onDismissUpdate = viewModel::dismissUpdateDialog,
        modifier = modifier,
    )
}

@Suppress("LongParameterList", "LongMethod")
@Composable
fun SettingsScreen(
    state: SettingsUiState = SettingsUiState(),
    onThemeSelected: (ThemePreference) -> Unit = {},
    onGlassIntensitySelected: (GlassIntensityPreference) -> Unit = {},
    onHighContrastChange: (Boolean) -> Unit = {},
    onReduceMotionChange: (Boolean) -> Unit = {},
    onHapticsChange: (Boolean) -> Unit = {},
    onRetrySync: () -> Unit = {},
    onEraseLedger: () -> Unit = {},
    onExportJson: () -> Unit = {},
    onExportCsv: () -> Unit = {},
    onImportJson: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onReportIssue: () -> Unit = {},
    onManageCategories: () -> Unit = {},
    onOpenAuth: () -> Unit = {},
    onDownloadUpdate: (String) -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    var confirmErase by remember { mutableStateOf(false) }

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
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = glass.colors.onPrimary,
                fontWeight = FontWeight.SemiBold,
            )

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Ledger & sync",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.colors.onPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "${state.ledgerName} · ${state.memberCount} member(s)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.colors.onSecondary,
                    )
                    Text(
                        text = "${state.expenseCount} expenses · ${state.lastSynced}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.colors.onSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = if (state.isSyncing) "Syncing…" else "Retry sync",
                            onClick = onRetrySync,
                            enabled = !state.isSyncing,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = "Account setup",
                            onClick = onOpenAuth,
                            variant = GlassButtonVariant.Ghost,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = "Manage categories",
                            onClick = onManageCategories,
                            variant = GlassButtonVariant.Ghost,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manage_categories_button"),
                        )
                        GlassButton(
                            text = "Erase ledger",
                            onClick = { confirmErase = true },
                            variant = GlassButtonVariant.Ghost,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Data",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.colors.onPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = "Export JSON",
                            onClick = onExportJson,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = "Export CSV",
                            onClick = onExportCsv,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    GlassButton(
                        text = "Import JSON",
                        onClick = onImportJson,
                        variant = GlassButtonVariant.Ghost,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.importPreview != null) {
                        Text(
                            text = state.importPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.colors.onSecondary,
                        )
                    }
                    Text(
                        text = "Android Auto Backup is off so your ledger never leaves " +
                            "the device without your explicit export or Firestore sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.colors.onSecondary,
                    )
                }
            }

            AppearanceCard(
                state = state,
                onThemeSelected = onThemeSelected,
                onGlassIntensitySelected = onGlassIntensitySelected,
                onHighContrastChange = onHighContrastChange,
                onReduceMotionChange = onReduceMotionChange,
                onHapticsChange = onHapticsChange,
            )

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Updates & support",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.colors.onPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = "Check updates",
                            onClick = onCheckUpdates,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = "Report issue",
                            onClick = onReportIssue,
                            variant = GlassButtonVariant.Ghost,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (state.updateStatus != null) {
                        Text(
                            text = state.updateStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.colors.onSecondary,
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Privacy & about",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.colors.onPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = state.privacyText.ifBlank {
                            "Nothing leaves the device except your own Firestore sync."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.colors.onSecondary,
                    )
                    Text(
                        text = state.aboutText.ifBlank {
                            "Kharch · open source · v${BuildInfo.VERSION_NAME}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.colors.onSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(88.dp))
        }
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Erase this ledger?") },
            text = {
                Text(
                    "All expenses on this device will be marked deleted and synced. " +
                        "Export JSON first if you want a backup.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmErase = false
                        onEraseLedger()
                    },
                ) {
                    Text("Erase")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmErase = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    val result = state.updateResult
    if (result != null &&
        (result is UpdateResult.Available ||
            result is UpdateResult.UpdateAvailable ||
            result is UpdateResult.Mandatory ||
            result is UpdateResult.MandatoryUpdate)
    ) {
        UpdateDialog(
            result = result,
            onDownload = onDownloadUpdate,
            onInstall = onDownloadUpdate,
            onDismiss = onDismissUpdate,
        )
    }
}

@Composable
private fun AppearanceCard(
    state: SettingsUiState,
    onThemeSelected: (ThemePreference) -> Unit,
    onGlassIntensitySelected: (GlassIntensityPreference) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onReduceMotionChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
) {
    val glass = currentGlassTheme()
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleMedium,
                color = glass.colors.onPrimary,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "Theme",
                style = MaterialTheme.typography.labelLarge,
                color = glass.colors.onPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreference.entries.forEach { option ->
                    GlassButton(
                        text = option.name.lowercase().replaceFirstChar { it.uppercase() },
                        onClick = { onThemeSelected(option) },
                        variant = if (state.theme == option) {
                            GlassButtonVariant.Primary
                        } else {
                            GlassButtonVariant.Ghost
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                text = "Glass intensity",
                style = MaterialTheme.typography.labelLarge,
                color = glass.colors.onPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassIntensityPreference.entries.forEach { option ->
                    GlassButton(
                        text = option.name.lowercase().replaceFirstChar { it.uppercase() },
                        onClick = { onGlassIntensitySelected(option) },
                        variant = if (state.glassIntensity == option) {
                            GlassButtonVariant.Primary
                        } else {
                            GlassButtonVariant.Ghost
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            ToggleRow("High contrast", state.highContrast, onHighContrastChange)
            ToggleRow("Reduce motion", state.reduceMotion, onReduceMotionChange)
            ToggleRow("Haptics", state.hapticsEnabled, onHapticsChange)
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val glass = currentGlassTheme()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = glass.colors.onPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    context.startActivity(intent)
}

private fun shareDiagnosticsReport(context: Context) {
    val crashReport = StartupCrashReporter.readLastReport(context)
    val body = buildString {
        appendLine("Kharch v${BuildInfo.VERSION_NAME} (${BuildInfo.VERSION_CODE})")
        appendLine("Android API ${android.os.Build.VERSION.SDK_INT}")
        if (!crashReport.isNullOrBlank()) {
            appendLine()
            appendLine("Last startup diagnostics:")
            appendLine(crashReport.take(2_000))
        }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Kharch issue report (v${BuildInfo.VERSION_NAME})")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(intent, "Share issue report"))
}
