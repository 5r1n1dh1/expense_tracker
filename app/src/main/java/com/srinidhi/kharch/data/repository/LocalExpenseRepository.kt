package com.srinidhi.kharch.data.repository

import com.srinidhi.kharch.core.model.Category
import com.srinidhi.kharch.core.model.Expense
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.CategoryEntity
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.local.SyncState
import com.srinidhi.kharch.domain.expense.CategoryCatalog
import com.srinidhi.kharch.domain.expense.ExpenseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Offline-first Room expense repository that marks every mutation pending in the outbox
 * and notifies [onDataChanged] so sync and home-screen widgets update immediately.
 */
class LocalExpenseRepository(
    private val dao: ExpenseDao,
    private val clock: Clock,
    private val onDataChanged: () -> Unit = {},
) : ExpenseRepository {

    override fun observeAll(): Flow<List<Expense>> =
        dao.observeAllLive().map { rows -> rows.map { row -> row.toDomain() } }

    override fun observeBetween(fromEpochDay: Long, toEpochDayExclusive: Long): Flow<List<Expense>> =
        dao.observeLiveBetween(fromEpochDay, toEpochDayExclusive)
            .map { rows -> rows.map { row -> row.toDomain() } }

    override suspend fun findById(id: String): Expense? = dao.findById(id)?.toDomain()

    override suspend fun recentInCategory(categoryId: String, limit: Int): List<Expense> =
        dao.observeLiveInCategories(listOf(categoryId))
            .first()
            .map { row -> row.toDomain() }
            .take(limit)

    override suspend fun save(expense: Expense) {
        dao.upsert(expense.toEntity())
        onDataChanged()
    }

    override suspend fun softDelete(id: String, deletedAtMillis: Long) {
        dao.softDelete(id, deletedAtMillis, SyncState.PENDING_DELETE)
        onDataChanged()
    }

    override suspend fun restore(id: String) {
        val row = dao.findById(id) ?: return
        val revived = row.copy(
            deletedAt = null,
            updatedAt = clock.nowMillis(),
            syncState = SyncState.PENDING_UPSERT,
        )
        dao.upsert(revived)
        onDataChanged()
    }

    override suspend fun moveToCategory(id: String, categoryId: String, updatedAtMillis: Long) {
        val row = dao.findById(id) ?: return
        dao.upsert(
            row.copy(
                categoryId = categoryId,
                updatedAt = updatedAtMillis,
                syncState = SyncState.PENDING_UPSERT,
            ),
        )
        onDataChanged()
    }
}

/** Category read model backed by the Room database, excluding tombstones. */
class RoomCategoryCatalog(private val dao: CategoryDao) : CategoryCatalog {

    override fun observeAll(): Flow<List<Category>> =
        dao.observeAll().map { rows -> rows.filterAlive().map(CategoryEntity::toDomain) }

    override fun observeVisible(): Flow<List<Category>> =
        dao.observeVisible().map { rows -> rows.filterAlive().map(CategoryEntity::toDomain) }

    private fun List<CategoryEntity>.filterAlive(): List<CategoryEntity> =
        filter { row -> row.deletedAt == null }
}
