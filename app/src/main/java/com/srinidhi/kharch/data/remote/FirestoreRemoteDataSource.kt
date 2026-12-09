package com.srinidhi.kharch.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import com.srinidhi.kharch.data.awaitTask
import com.srinidhi.kharch.data.remote.FirestoreMapper.toMap
import com.srinidhi.kharch.data.remote.dto.CategoryDto
import com.srinidhi.kharch.data.remote.dto.ExpenseDto
import com.srinidhi.kharch.data.remote.dto.SyncMetaDto
import com.srinidhi.kharch.data.remote.dto.WorkspaceDto
import com.srinidhi.kharch.data.workspace.MembershipStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Quota-conscious Firestore remote implementation (plan §6.8, decision D2).
 *
 * Uses watermark-bounded `get()` pulls and batched `set()` writes capped at 400 ops.
 */
@Singleton
class FirestoreRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) : RemoteLedger, MembershipStore {

    // ── Reads ─────────────────────────────────────────────────────────────────

    override suspend fun pullExpenses(
        workspaceId: String,
        afterUpdatedAt: Long,
        limit: Int,
    ): List<ExpenseDto> = runCatching {
        expensesSince(workspaceId, afterUpdatedAt, limit).get().awaitTask()
    }
        .map { snapshot -> snapshot.documents.mapNotNull(::readExpense) }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun pullCategories(
        workspaceId: String,
        afterUpdatedAt: Long,
        limit: Int,
    ): List<CategoryDto> = runCatching {
        FirestoreLayout.categories(firestore, workspaceId)
            .whereGreaterThan(FirestoreLayout.FIELD_UPDATED_AT, afterUpdatedAt)
            .orderBy(FirestoreLayout.FIELD_UPDATED_AT, Query.Direction.ASCENDING)
            .limit(limit.toLong())
            .get()
            .awaitTask()
    }
        .map { snapshot -> snapshot.documents.mapNotNull(::readCategory) }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun pullExpiredTombstones(
        workspaceId: String,
        deletedBeforeMillis: Long,
        limit: Int,
    ): List<ExpenseDto> = runCatching {
        FirestoreLayout.expenses(firestore, workspaceId)
            .whereLessThan(FirestoreLayout.FIELD_DELETED_AT, deletedBeforeMillis)
            .orderBy(FirestoreLayout.FIELD_DELETED_AT, Query.Direction.ASCENDING)
            .limit(limit.toLong())
            .get()
            .awaitTask()
    }
        .map { snapshot -> snapshot.documents.mapNotNull(::readExpense) }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun pullExpiredTombstonedCategories(
        workspaceId: String,
        deletedBeforeMillis: Long,
        limit: Int,
    ): List<CategoryDto> = runCatching {
        FirestoreLayout.categories(firestore, workspaceId)
            .whereLessThan(FirestoreLayout.FIELD_DELETED_AT, deletedBeforeMillis)
            .orderBy(FirestoreLayout.FIELD_DELETED_AT, Query.Direction.ASCENDING)
            .limit(limit.toLong())
            .get()
            .awaitTask()
    }
        .map { snapshot -> snapshot.documents.mapNotNull(::readCategory) }
        .getOrElse { failure -> throw failure.toSyncException() }

    // ── Writes ────────────────────────────────────────────────────────────────

    override suspend fun pushExpenses(workspaceId: String, dtos: List<ExpenseDto>) {
        write(dtos) { batch, dto ->
            batch.set(FirestoreLayout.expense(firestore, workspaceId, dto.id), dto.toMap())
        }
    }

    override suspend fun pushCategories(workspaceId: String, dtos: List<CategoryDto>) {
        write(dtos) { batch, dto ->
            batch.set(FirestoreLayout.category(firestore, workspaceId, dto.id), dto.toMap())
        }
    }

    override suspend fun deleteExpenses(workspaceId: String, ids: List<String>) {
        write(ids) { batch, id ->
            batch.delete(FirestoreLayout.expense(firestore, workspaceId, id))
        }
    }

    override suspend fun deleteCategories(workspaceId: String, ids: List<String>) {
        write(ids) { batch, id ->
            batch.delete(FirestoreLayout.category(firestore, workspaceId, id))
        }
    }

    override suspend fun readMeta(workspaceId: String): SyncMetaDto = runCatching {
        FirestoreLayout.meta(firestore, workspaceId).get().awaitTask()
    }
        .mapCatching { snapshot ->
            if (snapshot.exists()) {
                FirestoreMapper.mapToSyncMetaDto(snapshot.data.orEmpty())
            } else {
                SyncMetaDto()
            }
        }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun writeMeta(workspaceId: String, meta: SyncMetaDto) {
        runCatching {
            FirestoreLayout.meta(firestore, workspaceId).set(meta.toMap()).awaitTask()
        }.getOrElse { failure -> throw failure.toSyncException() }
    }

    // ── Workspace membership (D1) ─────────────────────────────────────────────

    override suspend fun readWorkspace(workspaceId: String): WorkspaceDto? = runCatching {
        FirestoreLayout.workspace(firestore, workspaceId).get().awaitTask()
    }
        .mapCatching { snapshot ->
            if (!snapshot.exists()) null else snapshot.toWorkspaceDto()
        }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun findWorkspacesForMember(uid: String): List<WorkspaceDto> = runCatching {
        FirestoreLayout.workspaces(firestore)
            .whereArrayContains(FirestoreLayout.FIELD_MEMBER_UIDS, uid)
            .get()
            .awaitTask()
    }
        .map { snapshot -> snapshot.documents.map { it.toWorkspaceDto() } }
        .getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun createWorkspace(document: WorkspaceDto) {
        runCatching {
            firestore.runTransaction { transaction ->
                val reference = FirestoreLayout.workspace(firestore, document.id)
                val existing = transaction.get(reference)
                if (existing.exists()) {
                    val merged = (FirestoreMapper.readMemberUids(existing) + document.memberUids).distinct()
                    transaction.set(reference, document.copy(memberUids = merged).toMap())
                } else {
                    transaction.set(reference, document.toMap())
                }
            }.awaitTask()
        }.getOrElse { failure -> throw failure.toSyncException() }
    }

    override suspend fun addMember(workspaceId: String, uid: String) {
        runCatching {
            firestore.runTransaction { transaction ->
                val reference = FirestoreLayout.workspace(firestore, workspaceId)
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) throw MissingWorkspaceException(workspaceId)
                val members = FirestoreMapper.readMemberUids(snapshot)
                if (uid !in members) {
                    transaction.update(reference, FirestoreLayout.FIELD_MEMBER_UIDS, members + uid)
                }
            }.awaitTask()
        }.getOrElse { failure -> throw failure.toSyncException() }
    }

    override suspend fun joinWorkspace(workspaceId: String, uid: String): WorkspaceDto = runCatching {
        firestore.runTransaction { transaction ->
            val reference = FirestoreLayout.workspace(firestore, workspaceId)
            val snapshot = transaction.get(reference)
            if (!snapshot.exists()) throw MissingWorkspaceException(workspaceId)
            val members = FirestoreMapper.readMemberUids(snapshot)
            val updatedMembers = if (uid in members) members else members + uid
            if (updatedMembers != members) {
                transaction.update(reference, FirestoreLayout.FIELD_MEMBER_UIDS, updatedMembers)
            }
            snapshot.toWorkspaceDto().copy(memberUids = updatedMembers)
        }.awaitTask()
    }.getOrElse { failure -> throw failure.toSyncException() }

    override suspend fun removeMember(workspaceId: String, uid: String) {
        runCatching {
            firestore.runTransaction { transaction ->
                val reference = FirestoreLayout.workspace(firestore, workspaceId)
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) throw MissingWorkspaceException(workspaceId)
                val remaining = FirestoreMapper.readMemberUids(snapshot) - uid
                if (remaining.isEmpty()) throw LastMemberException(uid)
                transaction.update(reference, FirestoreLayout.FIELD_MEMBER_UIDS, remaining)
            }.awaitTask()
        }.getOrElse { failure -> throw failure.toSyncException() }
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private fun DocumentSnapshot.toWorkspaceDto(): WorkspaceDto = WorkspaceDto(
        id = id,
        name = getString(FirestoreLayout.FIELD_NAME) ?: WorkspaceDefaults.NAME,
        memberUids = FirestoreMapper.readMemberUids(this),
        createdAt = getLong(FirestoreLayout.FIELD_CREATED_AT) ?: 0L,
        schemaVersion = getLong(FirestoreLayout.FIELD_SCHEMA_VERSION)?.toInt()
            ?: WorkspaceDefaults.SCHEMA_VERSION,
    )

    private fun expensesSince(workspaceId: String, afterUpdatedAt: Long, limit: Int): Query =
        FirestoreLayout.expenses(firestore, workspaceId)
            .whereGreaterThan(FirestoreLayout.FIELD_UPDATED_AT, afterUpdatedAt)
            .orderBy(FirestoreLayout.FIELD_UPDATED_AT, Query.Direction.ASCENDING)
            .limit(limit.toLong())

    private fun readExpense(document: DocumentSnapshot): ExpenseDto? =
        FirestoreMapper.mapToExpenseDto(document.id, document.data.orEmpty())

    private fun readCategory(document: DocumentSnapshot): CategoryDto? =
        FirestoreMapper.mapToCategoryDto(document.id, document.data.orEmpty())

    private suspend fun <T> write(items: List<T>, operation: (WriteBatch, T) -> Unit) {
        if (items.isEmpty()) return
        runCatching {
            items.chunked(MAX_BATCH_OPS).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { item -> operation(batch, item) }
                batch.commit().awaitTask()
            }
        }.getOrElse { failure -> throw failure.toSyncException() }
    }

    companion object {
        const val MAX_PAGE_DOCS: Int = 400
        const val MAX_BATCH_OPS: Int = 400
    }
}
