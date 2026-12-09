package com.srinidhi.kharch.ui.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.export.ConflictStrategy
import com.srinidhi.kharch.data.export.CsvExporter
import com.srinidhi.kharch.data.export.JsonExporter
import com.srinidhi.kharch.data.export.JsonImporter
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.CategoryEntity
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.local.SyncState
import com.srinidhi.kharch.data.local.WorkspaceDao
import com.srinidhi.kharch.data.prefs.GlassIntensityPreference
import com.srinidhi.kharch.data.prefs.Settings
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.prefs.ThemePreference
import com.srinidhi.kharch.data.repository.toDomain
import com.srinidhi.kharch.data.repository.toEntity
import com.srinidhi.kharch.data.workspace.WorkspaceManager
import com.srinidhi.kharch.sync.SyncStateHolder
import com.srinidhi.kharch.sync.SyncStatus
import com.srinidhi.kharch.sync.SyncTrigger
import com.srinidhi.kharch.ui.BuildInfo
import com.srinidhi.kharch.update.UpdateChecker
import com.srinidhi.kharch.update.UpdateResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("LongParameterList")
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: SettingsStore,
    private val workspaceManager: WorkspaceManager,
    private val workspaceDao: WorkspaceDao,
    private val expenseDao: ExpenseDao,
    private val categoryDao: CategoryDao,
    private val syncStateHolder: SyncStateHolder,
    private val syncTrigger: SyncTrigger,
    private val clock: Clock,
) : ViewModel() {

    private val updateStatus = MutableStateFlow<String?>(null)
    private val updateResult = MutableStateFlow<UpdateResult?>(null)
    private val importPreview = MutableStateFlow<String?>(null)

    private val jsonExporter = JsonExporter()
    private val csvExporter = CsvExporter()
    private val jsonImporter = JsonImporter()

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(
            settingsStore.settings,
            workspaceManager.observeWorkspace(),
            expenseDao.observeAllLive(),
            syncStateHolder.status,
        ) { settings, workspace, expenses, syncStatus ->
            SettingsCoreBundle(settings, workspace, expenses.size, syncStatus)
        },
        combine(updateStatus, updateResult, importPreview) { uStatus, uResult, preview ->
            SettingsActionBundle(uStatus, uResult, preview)
        },
    ) { core, actions ->
        val syncLabel = when (val s = core.syncStatus) {
            is SyncStatus.Syncing -> "Syncing…"
            is SyncStatus.Synced -> if (s.pending > 0) "${s.pending} pending" else "Synced"
            is SyncStatus.QuotaLocked -> s.message
            is SyncStatus.Offline -> if (core.settings.activeAuthUid == null) "Not signed in" else "Offline"
        }
        SettingsUiState(
            theme = core.settings.theme,
            glassIntensity = core.settings.glassIntensity,
            highContrast = core.settings.highContrast,
            reduceMotion = core.settings.reduceMotion,
            hapticsEnabled = core.settings.hapticsEnabled,
            ledgerName = core.workspace?.name ?: "Personal Ledger",
            memberCount = core.workspace?.memberUids?.size ?: 0,
            expenseCount = core.expenseCount,
            lastSynced = syncLabel,
            isSyncing = core.syncStatus is SyncStatus.Syncing,
            updateStatus = actions.updateStatus,
            updateResult = actions.updateResult,
            privacyText = "Zero telemetry, zero analytics, and zero ads. Expenses stay in your local " +
                "Room database and sync exclusively to your private Firestore workspace when you sign in.",
            aboutText = "Kharch v${BuildInfo.VERSION_NAME} · Native Kotlin & Jetpack Compose · Open source",
            importPreview = actions.importPreview,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { settingsStore.setTheme(theme) }
    }

    fun setGlassIntensity(intensity: GlassIntensityPreference) {
        viewModelScope.launch { settingsStore.setGlassIntensity(intensity) }
    }

    fun setHighContrast(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHighContrast(enabled) }
    }

    fun setReduceMotion(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setReduceMotion(enabled) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHapticsEnabled(enabled) }
    }

    fun retrySync() {
        syncTrigger.requestForegroundSync()
    }

    fun eraseLedger() {
        viewModelScope.launch {
            val now = clock.nowMillis()
            val live = expenseDao.observeAllLive().firstOrNull().orEmpty()
            live.forEach { entity ->
                expenseDao.softDelete(entity.id, now, SyncState.PENDING_DELETE)
            }
            workspaceDao.clear()
            syncTrigger.onLocalDataChanged()
            importPreview.value = "Erased ${live.size} expenses from this ledger."
        }
    }

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val expenses = expenseDao.observeAllLive().firstOrNull().orEmpty().map { it.toDomain() }
                    val categories = categoryDao.observeAll().firstOrNull().orEmpty()
                        .filter { it.deletedAt == null }
                        .map { it.toDomain() }
                    val bytes = jsonExporter.toByteArray(
                        expenses = expenses,
                        categories = categories,
                        exportedAt = clock.nowMillis(),
                    )
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(bytes)
                    } ?: throw IOException("Unable to open destination file")
                    "Exported ${expenses.size} expenses to JSON."
                } catch (e: IOException) {
                    "JSON export failed: ${e.message}"
                }
            }
            importPreview.value = message
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val expenses = expenseDao.observeAllLive().firstOrNull().orEmpty().map { it.toDomain() }
                    val categoryNames = categoryDao.observeAll().firstOrNull().orEmpty()
                        .associate { it.id to it.name }
                    val bytes = csvExporter.toByteArray(expenses, categoryNames)
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(bytes)
                    } ?: throw IOException("Unable to open destination file")
                    "Exported ${expenses.size} expenses to CSV."
                } catch (e: IOException) {
                    "CSV export failed: ${e.message}"
                }
            }
            importPreview.value = message
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun importJsonFromUri(uri: Uri) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                        it.readText()
                    } ?: throw IOException("Unable to read selected file")
                    val existingExpenses = expenseDao.observeAllLive().firstOrNull().orEmpty().map { it.toDomain() }
                    val existingCategories = categoryDao.observeAll().firstOrNull().orEmpty()
                        .filter { it.deletedAt == null }
                        .map { it.toDomain() }
                    val result = jsonImporter.import(
                        json = raw,
                        strategy = ConflictStrategy.MERGE,
                        existingExpenses = existingExpenses,
                        existingCategories = existingCategories,
                    )
                    result.upsertedCategories.forEach { cat ->
                        val entity = CategoryEntity(
                            id = cat.id,
                            name = cat.name,
                            iconKey = cat.iconKey,
                            colorToken = cat.colorToken,
                            sortOrder = cat.sortOrder,
                            isSystem = cat.isSystem,
                            isHidden = cat.isHidden,
                            deletedAt = null,
                            updatedAt = cat.updatedAt,
                        )
                        if (categoryDao.findById(cat.id) == null) {
                            categoryDao.insertIfAbsent(entity)
                        } else {
                            categoryDao.update(entity)
                        }
                    }
                    result.upsertedExpenses.forEach { exp ->
                        expenseDao.upsert(exp.toEntity(SyncState.PENDING_UPSERT))
                    }
                    syncTrigger.onLocalDataChanged()
                    "Imported ${result.preview.newCount} new, ${result.preview.updatedCount} updated " +
                        "(${result.preview.skippedCount} skipped)."
                } catch (e: Exception) {
                    "Import failed: ${e.message}"
                }
            }
            importPreview.value = message
        }
    }

    fun checkForUpdates() {
        updateStatus.value = "Checking for updates…"
        viewModelScope.launch {
            val checker = UpdateChecker(isOnline = { isNetworkConnected() })
            val result = checker.checkOnce()
            updateResult.value = result
            updateStatus.value = when (result) {
                is UpdateResult.UpToDate,
                is UpdateResult.NoUpdate,
                -> "You're on the latest version (${BuildInfo.VERSION_NAME})."
                is UpdateResult.Offline,
                is UpdateResult.OfflineNoOp,
                -> "Offline — connect to the internet to check for updates."
                is UpdateResult.Available -> "Version ${result.versionName} is available."
                is UpdateResult.UpdateAvailable -> "Version ${result.versionName} is available."
                is UpdateResult.Mandatory -> "Mandatory update ${result.versionName} available."
                is UpdateResult.MandatoryUpdate -> "Mandatory update ${result.versionName} available."
                is UpdateResult.Error -> "Could not check updates: ${result.message}"
                is UpdateResult.Failed -> "Could not check updates: ${result.message}"
            }
        }
    }

    fun dismissUpdateDialog() {
        updateResult.value = null
    }

    private fun isNetworkConnected(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private data class SettingsCoreBundle(
        val settings: Settings,
        val workspace: com.srinidhi.kharch.core.model.Workspace?,
        val expenseCount: Int,
        val syncStatus: SyncStatus,
    )

    private data class SettingsActionBundle(
        val updateStatus: String?,
        val updateResult: UpdateResult?,
        val importPreview: String?,
    )
}
