package com.srinidhi.kharch.sync

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.WorkManager
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.widget.KharchWidget
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * Process-wide trigger for post-mutation sync and Glance home-screen widget refresh.
 *
 * Never invoked from Application.onCreate() so WorkManager initializes lazily (AGENTS.md rule 5).
 */
@Singleton
class SyncTrigger @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: SettingsStore,
    private val coordinator: SyncCoordinator,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun onLocalDataChanged() {
        scope.launch {
            refreshWidget()
            val uid = settingsStore.activeAuthUid.firstOrNull()
            if (uid != null) {
                runCatchingWorkManager {
                    SyncWorker.enqueueExpedited(WorkManager.getInstance(context))
                }
            }
        }
    }

    fun requestForegroundSync() {
        scope.launch {
            val uid = settingsStore.activeAuthUid.firstOrNull() ?: return@launch
            if (uid.isNotBlank()) {
                coordinator.requestSync()
                refreshWidget()
            }
        }
    }

    fun schedulePeriodicSync() {
        runCatchingWorkManager {
            SyncWorker.enqueuePeriodic(WorkManager.getInstance(context))
        }
    }

    suspend fun refreshWidget() {
        try {
            KharchWidget().updateAll(context)
        } catch (_: IllegalStateException) {
            // Widget host unavailable in unit/headless contexts.
        } catch (_: IOException) {
            // Transient Glance DataStore failure; next mutation retries.
        }
    }

    private inline fun runCatchingWorkManager(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalStateException) {
            // WorkManager not initialized in JVM tests.
        }
    }
}
