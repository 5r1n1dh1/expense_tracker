package com.srinidhi.kharch.data.workspace

import com.srinidhi.kharch.core.model.Workspace
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.local.SyncState
import com.srinidhi.kharch.data.local.WorkspaceDao
import com.srinidhi.kharch.data.local.WorkspaceEntity
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.remote.dto.WorkspaceDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shared ledger, and the heart of decision D1: **one workspace, many Google accounts.**
 */
@Singleton
class WorkspaceManager @Inject constructor(
    private val workspaceDao: WorkspaceDao,
    private val expenseDao: ExpenseDao,
    private val categoryDao: CategoryDao,
    private val settingsStore: SettingsStore,
    private val membershipStore: MembershipStore,
    private val clock: Clock,
) {
    /** The active ledger row, preferring the pointer in SettingsStore. */
    suspend fun current(): WorkspaceEntity? {
        val pointer = settingsStore.activeWorkspaceId.first()
        if (pointer != null) {
            workspaceDao.findById(pointer)?.let { return it }
        }
        return workspaceDao.current()
    }

    /** The active ledger as a domain model, or `null` before the first sign-in. */
    suspend fun currentWorkspace(): Workspace? = current()?.toModel()

    /** Emits the active ledger, respecting [SettingsStore.activeWorkspaceId]. */
    fun observeWorkspace(): Flow<Workspace?> = combine(
        workspaceDao.observeAll(),
        settingsStore.activeWorkspaceId,
    ) { all, activeId ->
        val selected = if (activeId != null) {
            all.firstOrNull { it.id == activeId } ?: all.firstOrNull()
        } else {
            all.firstOrNull()
        }
        selected?.toModel()
    }

    /** Emits every workspace mirrored locally. */
    fun observeAllWorkspaces(): Flow<List<Workspace>> =
        workspaceDao.observeAll().map { list -> list.map { it.toModel() } }

    /** Which Google identity is signed in. Display only — it filters nothing (§5.3). */
    val activeAuthUid: Flow<String?> = settingsStore.activeAuthUid

    /** The ledger id this device points at, for the "Switch ledger" control (§6.2). */
    suspend fun workspaceId(): String? = current()?.id

    /**
     * Discovers any cloud workspaces this Google account already belongs to and mirrors them locally.
     * Returns the first discovered workspace, or `null` if this account has no cloud ledger yet.
     */
    suspend fun discoverCloudWorkspace(uid: String): Workspace? {
        val remoteWorkspaces = membershipStore.findWorkspacesForMember(uid)
        if (remoteWorkspaces.isEmpty()) return null
        remoteWorkspaces.forEach { dto ->
            workspaceDao.upsert(dto.toEntity())
        }
        val primary = remoteWorkspaces.maxByOrNull { it.createdAt } ?: remoteWorkspaces.first()
        settingsStore.setActiveAuth(uid, primary.id)
        return primary.toEntity().toModel()
    }

    /**
     * Joins an existing shared ledger by its [workspaceId] (invite code) so multiple Google
     * accounts track and sync the exact same expenses.
     */
    suspend fun joinWorkspaceById(workspaceId: String, uid: String): Workspace {
        val trimmedId = workspaceId.trim()
        require(trimmedId.isNotEmpty()) { "Enter a valid ledger invite ID." }
        val joined = membershipStore.joinWorkspace(trimmedId, uid)
        val entity = joined.toEntity()
        workspaceDao.upsert(entity)
        settingsStore.setActiveAuth(uid, entity.id)
        return entity.toModel()
    }

    /** Switches the active workspace pointer when a user has multiple ledgers. */
    suspend fun switchWorkspace(workspaceId: String) {
        if (workspaceDao.findById(workspaceId) != null) {
            settingsStore.setWorkspaceId(workspaceId)
        }
    }

    /**
     * Resolves the ledger for a freshly signed-in account (§6.1 step 3).
     */
    suspend fun ensureWorkspace(uid: String): Workspace {
        val existing = current()
            ?: return discoverCloudWorkspace(uid)
                ?: createWorkspace(uid, WorkspaceEntity.DEFAULT_NAME)
        return if (existing.isMember(uid)) {
            settingsStore.setActiveAuth(uid, existing.id)
            existing.toModel()
        } else {
            linkAccount(existing, uid)
        }
    }

    /** Creates a fresh, empty ledger with [uid] as its only member. */
    suspend fun createWorkspace(uid: String, name: String = WorkspaceEntity.DEFAULT_NAME): Workspace {
        val workspace = WorkspaceEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { WorkspaceEntity.DEFAULT_NAME },
            memberUids = listOf(uid),
            createdAt = clock.nowMillis(),
            schemaVersion = CLOUD_SCHEMA_VERSION,
        )
        membershipStore.createWorkspace(workspace.toDto())
        workspaceDao.upsert(workspace)
        settingsStore.setActiveAuth(uid, workspace.id)
        return workspace.toModel()
    }

    /** Appends [uid] to an existing ledger's member list (§6.2). */
    suspend fun linkAccount(workspaceId: String, uid: String): Workspace {
        val workspace = workspaceDao.findById(workspaceId) ?: current()
            ?: error("Cannot link $uid: there is no ledger to link it to")
        return linkAccount(workspace, uid)
    }

    /** Removes a member from the ledger (§6.2). Refused for the last remaining member. */
    suspend fun removeAccount(uid: String): RemovalOutcome {
        val workspace = current() ?: return RemovalOutcome.NoWorkspace
        val remaining = workspace.memberUids - uid
        if (remaining.isEmpty()) {
            return RemovalOutcome.LastMember(uid)
        }
        val updated = workspace.copy(memberUids = remaining)
        membershipStore.removeMember(updated.id, uid)
        workspaceDao.upsert(updated)
        if (settingsStore.activeAuthUid.first() == uid) {
            settingsStore.clearActiveAuth()
        }
        return RemovalOutcome.Removed(updated.toModel())
    }

    /** Tombstones every expense and category for a full wipe (§6.2). */
    suspend fun eraseLedger(): EraseOutcome {
        val workspace = current() ?: return EraseOutcome.NoWorkspace
        val deletedAt = clock.nowMillis()
        val live = expenseDao.observeAllLive().first()
        live.forEach { expenseDao.softDelete(it.id, deletedAt, SyncState.PENDING_DELETE) }
        val liveCategories = categoryDao.observeAll().first().filter { it.deletedAt == null }
        liveCategories.forEach { categoryDao.softDelete(it.id, deletedAt) }
        return EraseOutcome.Erased(workspace.id, live.size, liveCategories.size)
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private suspend fun linkAccount(workspace: WorkspaceEntity, uid: String): Workspace {
        if (workspace.isMember(uid)) {
            settingsStore.setActiveAuth(uid, workspace.id)
            return workspace.toModel()
        }
        val joined = membershipStore.joinWorkspace(workspace.id, uid)
        val updated = joined.toEntity()
        workspaceDao.upsert(updated)
        settingsStore.setActiveAuth(uid, updated.id)
        return updated.toModel()
    }

    private fun WorkspaceEntity.toModel(): Workspace = Workspace(
        id = id,
        name = name,
        memberUids = memberUids,
        createdAt = createdAt,
        schemaVersion = schemaVersion,
    )

    private fun WorkspaceEntity.toDto(): WorkspaceDto = WorkspaceDto(
        id = id,
        name = name,
        memberUids = memberUids,
        createdAt = createdAt,
        schemaVersion = schemaVersion,
    )

    private fun WorkspaceDto.toEntity(): WorkspaceEntity = WorkspaceEntity(
        id = id,
        name = name,
        memberUids = memberUids,
        createdAt = createdAt,
        schemaVersion = schemaVersion,
    )

    private fun WorkspaceEntity.isMember(uid: String): Boolean = uid in memberUids

    companion object {
        const val CLOUD_SCHEMA_VERSION: Int = 1
    }
}

sealed interface RemovalOutcome {
    data class Removed(val workspace: Workspace) : RemovalOutcome
    data class LastMember(val uid: String) : RemovalOutcome
    data object NoWorkspace : RemovalOutcome
}

sealed interface EraseOutcome {
    data class Erased(
        val workspaceId: String,
        val expenses: Int,
        val categories: Int,
    ) : EraseOutcome

    data object NoWorkspace : EraseOutcome
}
