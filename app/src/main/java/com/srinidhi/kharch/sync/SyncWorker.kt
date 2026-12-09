package com.srinidhi.kharch.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.remote.SyncException
import com.srinidhi.kharch.domain.sync.QuotaGovernor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.firstOrNull

/**
 * WorkManager periodic (15 min) and expedited sync worker (§6.3, §3.1).
 *
 * [HiltWorker] + [AssistedInject] is required: KharchApp supplies the
 * HiltWorkerFactory via WorkManager Configuration.Provider.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val coordinator: SyncCoordinator,
    private val settingsStore: SettingsStore,
    private val governor: QuotaGovernor,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val activeUid = settingsStore.activeAuthUid.firstOrNull()
        if (activeUid == null) return Result.success()
        if (governor.currentStatus().isLocked) return Result.retry()
        return try {
            coordinator.requestSync()
            Result.success()
        } catch (e: SyncException) {
            if (e.kind.name == "TRANSIENT") Result.retry() else Result.failure()
        } catch (e: IOException) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "kharch_sync_periodic"
        private const val EXPEDITED_NAME = "kharch_sync_expedited"

        fun enqueueExpedited(manager: WorkManager) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .addTag(EXPEDITED_NAME)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            manager.enqueueUniqueWork(EXPEDITED_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun enqueuePeriodic(manager: WorkManager) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .addTag(WORK_NAME)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
