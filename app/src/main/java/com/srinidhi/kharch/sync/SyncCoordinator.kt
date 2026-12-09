package com.srinidhi.kharch.sync

import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.local.OutboxDao
import com.srinidhi.kharch.data.local.SyncState
import com.srinidhi.kharch.data.local.WorkspaceDao
import com.srinidhi.kharch.data.local.WorkspaceEntity
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.remote.FirestoreMapper.toCategoryDto
import com.srinidhi.kharch.data.remote.FirestoreMapper.toEntity as dtoToEntity
import com.srinidhi.kharch.data.remote.FirestoreMapper.toExpense as dtoToExpense
import com.srinidhi.kharch.data.remote.FirestoreMapper.toExpenseDto
import com.srinidhi.kharch.data.remote.RemoteLedger
import com.srinidhi.kharch.data.remote.SyncException
import com.srinidhi.kharch.data.remote.dto.CategoryDto
import com.srinidhi.kharch.data.remote.dto.ExpenseDto
import com.srinidhi.kharch.data.remote.dto.SyncMetaDto
import com.srinidhi.kharch.data.repository.toEntity
import com.srinidhi.kharch.data.repository.toExpense
import com.srinidhi.kharch.domain.sync.ConflictResolver
import com.srinidhi.kharch.domain.sync.LedgerRow
import com.srinidhi.kharch.domain.sync.QuotaDecision
import com.srinidhi.kharch.domain.sync.QuotaGovernor
import com.srinidhi.kharch.domain.sync.QuotaKind
import com.srinidhi.kharch.domain.sync.SyncErrorKind
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Workspace-level sync orchestration (§6.3, §6.8). Pure Kotlin; zero Android/Firebase. */
@Singleton
class SyncCoordinator @Inject constructor(
    private val remote: RemoteLedger,
    private val governor: QuotaGovernor,
    private val clock: Clock,
    private val workspaceDao: WorkspaceDao,
    private val outboxDao: OutboxDao,
    private val expenseDao: ExpenseDao,
    private val categoryDao: CategoryDao,
    private val stateHolder: SyncStateHolder,
    private val settingsStore: SettingsStore,
) {

    private val workspaceMutex = Mutex()

    companion object {
        const val MAX_BATCH_OPS: Int = 400
        const val MAX_PAGE_DOCS: Int = 400
        const val DEBOUNCE_MS: Long = 800L
        private const val SWEEP_INTERVAL_MILLIS: Long = 24L * 60L * 60L * 1000L
    }

    suspend fun requestSync() {
        workspaceMutex.withLock {
            val workspace = resolveActiveWorkspace() ?: return@withLock
            val wid = workspace.id
            val pendingCount = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
            if (governor.currentStatus().isLocked) {
                stateHolder.update { status ->
                    status.copy(
                        syncing = false,
                        pending = pendingCount,
                        quotaMessage = governor.lockMessage(),
                        resetAtMillis = governor.currentStatus().resetAtMillis,
                    )
                }
                return@withLock
            }
            val authorUid = settingsStore.activeAuthUid.firstOrNull()
                ?: workspace.memberUids.firstOrNull()
                ?: "local"
            runSyncCycle(wid, authorUid, pendingCount)
        }
    }

    private suspend fun resolveActiveWorkspace(): WorkspaceEntity? {
        val activeWid = settingsStore.activeWorkspaceId.firstOrNull()
        val selected = activeWid?.let { workspaceDao.findById(it) }?.takeIf { it.id.isNotBlank() }
        return selected ?: workspaceDao.current()
    }

    private suspend fun runSyncCycle(wid: String, authorUid: String, initialPending: Int) {
        try {
            stateHolder.update { status ->
                status.copy(
                    syncing = true,
                    pending = initialPending,
                    offline = false,
                    quotaMessage = null,
                )
            }
            val initialMeta = remote.readMeta(wid)
            val afterPushMeta = pushBatch(wid, authorUid, initialMeta)
            val afterPullMeta = pullBatch(wid, afterPushMeta)
            val finalMeta = sweepTombstonesIfDue(wid, afterPullMeta)
            remote.writeMeta(wid, finalMeta.copy(lastSyncError = null))
            val remaining = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
            stateHolder.update { status ->
                status.copy(
                    syncing = false,
                    pending = remaining,
                    offline = false,
                    quotaMessage = null,
                    lastSyncAtMillis = clock.nowMillis(),
                )
            }
        } catch (e: SyncException) {
            handleSyncException(e)
        } catch (e: IOException) {
            val remaining = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
            stateHolder.update { status ->
                status.copy(syncing = false, pending = remaining, offline = true)
            }
        }
    }

    private suspend fun handleSyncException(error: SyncException) {
        val remaining = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
        when (error.kind) {
            SyncErrorKind.RESOURCE_EXHAUSTED -> {
                governor.onResourceExhausted(QuotaKind.WRITES)
                stateHolder.update { status ->
                    status.copy(
                        syncing = false,
                        pending = remaining,
                        quotaMessage = governor.lockMessage(),
                        resetAtMillis = governor.currentStatus().resetAtMillis,
                    )
                }
            }
            SyncErrorKind.TRANSIENT -> {
                val delayMs = governor.delayForAttempt(1, error.kind) ?: 1000L
                delay(delayMs)
                stateHolder.update { status ->
                    status.copy(syncing = false, pending = remaining, offline = true)
                }
            }
            else -> {
                stateHolder.update { status ->
                    status.copy(syncing = false, pending = remaining, offline = true)
                }
            }
        }
    }

    private suspend fun pushBatch(
        wid: String,
        authorUid: String,
        meta: SyncMetaDto,
    ): SyncMetaDto {
        var latestPushAt = meta.lastPushAt
        var pending = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
        while (pending > 0 && governor.acquireWrite(MAX_BATCH_OPS) is QuotaDecision.Granted) {
            val upserts = outboxDao.queryPendingUpserts(limit = MAX_BATCH_OPS)
            val deletes = outboxDao.queryPendingDeletes(limit = MAX_BATCH_OPS)
            val toPush = (upserts + deletes).take(MAX_BATCH_OPS)
            if (toPush.isEmpty()) break
            val dtos = toPush.map { it.toExpenseDto(authorUid) }
            remote.pushExpenses(wid, dtos)
            outboxDao.markSynced(toPush.map { it.id })
            latestPushAt = maxOf(latestPushAt, clock.nowMillis())
            pending = outboxDao.pendingUpsertCount() + outboxDao.pendingDeleteCount()
        }

        val latestCategoryPushAt = pushCategories(wid, meta.lastCategoryPushAt)
        return meta.copy(
            lastPushAt = latestPushAt,
            lastCategoryPushAt = latestCategoryPushAt,
        )
    }

    private suspend fun pushCategories(wid: String, lastCategoryPushAt: Long): Long {
        val allCategories = categoryDao.observeAll().firstOrNull().orEmpty()
        val dirty = allCategories.filter { it.updatedAt > lastCategoryPushAt }
        if (dirty.isEmpty()) return lastCategoryPushAt
        if (governor.acquireWrite(dirty.size) !is QuotaDecision.Granted) return lastCategoryPushAt
        val dtos = dirty.map { it.toCategoryDto() }
        remote.pushCategories(wid, dtos)
        return maxOf(lastCategoryPushAt, dtos.maxOf { it.updatedAt })
    }

    private suspend fun pullBatch(wid: String, meta: SyncMetaDto): SyncMetaDto {
        var lastPull = meta.lastPulledAt
        while (governor.acquireRead(MAX_PAGE_DOCS) is QuotaDecision.Granted) {
            val expenses = remote.pullExpenses(wid, lastPull, MAX_PAGE_DOCS)
            val categories = remote.pullCategories(wid, lastPull, MAX_PAGE_DOCS)
            if (expenses.isNotEmpty() || categories.isNotEmpty()) {
                applyPull(expenses, categories)
            }
            val nextPull = maxOf(
                lastPull,
                expenses.maxOfOrNull { it.updatedAt } ?: lastPull,
                categories.maxOfOrNull { it.updatedAt } ?: lastPull,
            )
            val exhausted = expenses.size < MAX_PAGE_DOCS && categories.size < MAX_PAGE_DOCS
            if (exhausted || nextPull == lastPull) {
                lastPull = nextPull
                break
            }
            lastPull = nextPull
        }
        return meta.copy(lastPulledAt = lastPull)
    }

    private suspend fun applyPull(
        expenses: List<ExpenseDto>,
        categories: List<CategoryDto>,
    ) {
        for (dto in expenses) {
            val local = expenseDao.findById(dto.id)
            val localRow = local?.let { LedgerRow(it.toExpense(), "local") }
            val remoteRow = LedgerRow(dto.dtoToExpense(), dto.authorUid)
            val merged = ConflictResolver.resolve(localRow, remoteRow)
            merged?.let { expenseDao.upsert(it.expense.toEntity(SyncState.SYNCED)) }
        }
        for (dto in categories) {
            val local = categoryDao.findById(dto.id)
            val entity = dto.dtoToEntity()
            if (local == null) {
                categoryDao.insertIfAbsent(entity)
            } else if (dto.updatedAt > local.updatedAt) {
                categoryDao.update(entity)
            }
        }
    }

    private suspend fun sweepTombstonesIfDue(wid: String, meta: SyncMetaDto): SyncMetaDto {
        val now = clock.nowMillis()
        if (meta.lastSweepAt > 0L && now - meta.lastSweepAt < SWEEP_INTERVAL_MILLIS) {
            return meta
        }
        val cutoff = now - ConflictResolver.TOMBSTONE_RETENTION_MILLIS
        val tombstones = remote.pullExpiredTombstones(wid, cutoff, MAX_BATCH_OPS)
        if (tombstones.isNotEmpty()) {
            remote.deleteExpenses(wid, tombstones.map { it.id })
        }
        return meta.copy(lastSweepAt = now)
    }
}
