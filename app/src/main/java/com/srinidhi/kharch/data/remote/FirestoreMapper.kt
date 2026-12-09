package com.srinidhi.kharch.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.srinidhi.kharch.core.model.Expense
import com.srinidhi.kharch.core.model.ExpenseKind
import com.srinidhi.kharch.core.model.MagnitudePaise
import com.srinidhi.kharch.data.local.CategoryEntity
import com.srinidhi.kharch.data.local.ExpenseEntity
import com.srinidhi.kharch.data.local.SyncState
import com.srinidhi.kharch.data.remote.dto.CategoryDto
import com.srinidhi.kharch.data.remote.dto.ExpenseDto
import com.srinidhi.kharch.data.remote.dto.SyncMetaDto
import com.srinidhi.kharch.data.remote.dto.WorkspaceDto
import kotlin.math.max

/**
 * Pure mapping functions between Room entities, DTOs, and Firestore field maps.
 */
object FirestoreMapper {

    // ── Expenses ──────────────────────────────────────────────────────────────

    fun ExpenseEntity.toExpenseDto(authorUid: String): ExpenseDto = ExpenseDto(
        id = id,
        name = name,
        amountPaise = amountPaise,
        kind = kind,
        currencyCode = currencyCode,
        categoryId = categoryId,
        dateEpochDay = dateEpochDay,
        note = note,
        linkedExpenseId = linkedExpenseId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        authorUid = authorUid,
    )

    fun ExpenseDto.toEntity(syncState: SyncState): ExpenseEntity = ExpenseEntity(
        id = id,
        name = name,
        amountPaise = amountPaise,
        kind = kind,
        currencyCode = currencyCode,
        categoryId = categoryId,
        dateEpochDay = dateEpochDay,
        note = note,
        linkedExpenseId = linkedExpenseId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        syncState = syncState,
    )

    fun ExpenseDto.toMap(): Map<String, Any?> = buildMap {
        put(FirestoreLayout.FIELD_ID, id)
        put(FirestoreLayout.FIELD_NAME, name)
        put(FirestoreLayout.FIELD_AMOUNT_PAISE, amountPaise)
        put(FirestoreLayout.FIELD_KIND, kind.name)
        put(FirestoreLayout.FIELD_CURRENCY_CODE, currencyCode)
        put(FirestoreLayout.FIELD_CATEGORY_ID, categoryId)
        put(FirestoreLayout.FIELD_DATE_EPOCH_DAY, dateEpochDay)
        if (note != null) put(FirestoreLayout.FIELD_NOTE, note)
        if (linkedExpenseId != null) put(FirestoreLayout.FIELD_LINKED_EXPENSE_ID, linkedExpenseId)
        put(FirestoreLayout.FIELD_CREATED_AT, createdAt)
        put(FirestoreLayout.FIELD_UPDATED_AT, updatedAt)
        if (deletedAt != null) put(FirestoreLayout.FIELD_DELETED_AT, deletedAt)
        put(FirestoreLayout.FIELD_AUTHOR_UID, authorUid)
    }

    @Suppress("CyclomaticComplexMethod", "ReturnCount")
    fun mapToExpenseDto(id: String, fields: Map<String, Any?>): ExpenseDto? {
        val name = fields[FirestoreLayout.FIELD_NAME] as? String ?: return null
        val amountPaise = fields.readLong(FirestoreLayout.FIELD_AMOUNT_PAISE) ?: return null
        val kindName = fields[FirestoreLayout.FIELD_KIND] as? String ?: return null
        val kind = ExpenseKind.entries.firstOrNull { it.name == kindName } ?: return null
        val categoryId = fields[FirestoreLayout.FIELD_CATEGORY_ID] as? String ?: return null
        val dateEpochDay = fields.readLong(FirestoreLayout.FIELD_DATE_EPOCH_DAY) ?: return null
        val createdAt = fields.readLong(FirestoreLayout.FIELD_CREATED_AT) ?: return null
        val updatedAt = fields.readLong(FirestoreLayout.FIELD_UPDATED_AT) ?: return null
        val storedId = fields[FirestoreLayout.FIELD_ID] as? String
        return ExpenseDto(
            id = storedId ?: id,
            name = name,
            amountPaise = amountPaise,
            kind = kind,
            currencyCode = fields[FirestoreLayout.FIELD_CURRENCY_CODE] as? String
                ?: Expense.DEFAULT_CURRENCY,
            categoryId = categoryId,
            dateEpochDay = dateEpochDay,
            note = fields[FirestoreLayout.FIELD_NOTE] as? String,
            linkedExpenseId = fields[FirestoreLayout.FIELD_LINKED_EXPENSE_ID] as? String,
            createdAt = createdAt,
            updatedAt = updatedAt,
            deletedAt = fields.readLong(FirestoreLayout.FIELD_DELETED_AT),
            authorUid = fields[FirestoreLayout.FIELD_AUTHOR_UID] as? String ?: "",
        )
    }

    // ── Categories ────────────────────────────────────────────────────────────

    fun CategoryEntity.toCategoryDto(): CategoryDto = CategoryDto(
        id = id,
        name = name,
        iconKey = iconKey,
        colorToken = colorToken,
        sortOrder = sortOrder,
        isSystem = isSystem,
        isHidden = isHidden,
        deletedAt = deletedAt,
        updatedAt = updatedAt,
    )

    fun CategoryDto.toEntity(): CategoryEntity = CategoryEntity(
        id = id,
        name = name,
        iconKey = iconKey,
        colorToken = colorToken,
        sortOrder = sortOrder,
        isSystem = isSystem,
        isHidden = isHidden,
        deletedAt = deletedAt,
        updatedAt = updatedAt,
    )

    fun CategoryDto.toMap(): Map<String, Any?> = buildMap {
        put(FirestoreLayout.FIELD_ID, id)
        put(FirestoreLayout.FIELD_NAME, name)
        put(FirestoreLayout.FIELD_ICON_KEY, iconKey)
        put(FirestoreLayout.FIELD_COLOR_TOKEN, colorToken)
        put(FirestoreLayout.FIELD_SORT_ORDER, sortOrder)
        put(FirestoreLayout.FIELD_IS_SYSTEM, isSystem)
        put(FirestoreLayout.FIELD_IS_HIDDEN, isHidden)
        if (deletedAt != null) put(FirestoreLayout.FIELD_DELETED_AT, deletedAt)
        put(FirestoreLayout.FIELD_UPDATED_AT, updatedAt)
    }

    fun mapToCategoryDto(id: String, fields: Map<String, Any?>): CategoryDto? {
        val name = fields[FirestoreLayout.FIELD_NAME] as? String ?: return null
        val iconKey = fields[FirestoreLayout.FIELD_ICON_KEY] as? String ?: return null
        val colorToken = fields[FirestoreLayout.FIELD_COLOR_TOKEN] as? String ?: return null
        val updatedAt = fields.readLong(FirestoreLayout.FIELD_UPDATED_AT) ?: return null
        val storedId = fields[FirestoreLayout.FIELD_ID] as? String
        return CategoryDto(
            id = storedId ?: id,
            name = name,
            iconKey = iconKey,
            colorToken = colorToken,
            sortOrder = fields.readInt(FirestoreLayout.FIELD_SORT_ORDER) ?: 0,
            isSystem = fields[FirestoreLayout.FIELD_IS_SYSTEM] as? Boolean ?: false,
            isHidden = fields[FirestoreLayout.FIELD_IS_HIDDEN] as? Boolean ?: false,
            deletedAt = fields.readLong(FirestoreLayout.FIELD_DELETED_AT),
            updatedAt = updatedAt,
        )
    }

    fun readMemberUids(snapshot: DocumentSnapshot): List<String> =
        (snapshot.get(FirestoreLayout.FIELD_MEMBER_UIDS) as? List<*>)
            ?.filterIsInstance<String>()
            .orEmpty()

    // ── Workspace document ────────────────────────────────────────────────────

    fun WorkspaceDto.toMap(): Map<String, Any?> = mapOf(
        FirestoreLayout.FIELD_ID to id,
        FirestoreLayout.FIELD_NAME to name,
        FirestoreLayout.FIELD_MEMBER_UIDS to memberUids,
        FirestoreLayout.FIELD_CREATED_AT to createdAt,
        FirestoreLayout.FIELD_SCHEMA_VERSION to schemaVersion,
    )

    fun latestCategoryUpdatedAt(dtos: List<CategoryDto>): Long =
        dtos.fold(0L) { highest, dto -> max(highest, dto.updatedAt) }

    // ── Sync meta ─────────────────────────────────────────────────────────────

    fun SyncMetaDto.toMap(): Map<String, Any?> = buildMap {
        put(FirestoreLayout.FIELD_LAST_PULLED_AT, lastPulledAt)
        put(FirestoreLayout.FIELD_LAST_PUSH_AT, lastPushAt)
        put(FirestoreLayout.FIELD_LAST_CATEGORY_PUSH_AT, lastCategoryPushAt)
        put(FirestoreLayout.FIELD_LAST_SWEEP_AT, lastSweepAt)
        if (lastSyncError != null) put(FirestoreLayout.FIELD_LAST_SYNC_ERROR, lastSyncError)
    }

    fun mapToSyncMetaDto(fields: Map<String, Any?>): SyncMetaDto = SyncMetaDto(
        lastPulledAt = fields.readLong(FirestoreLayout.FIELD_LAST_PULLED_AT) ?: 0L,
        lastPushAt = fields.readLong(FirestoreLayout.FIELD_LAST_PUSH_AT) ?: 0L,
        lastCategoryPushAt = fields.readLong(FirestoreLayout.FIELD_LAST_CATEGORY_PUSH_AT) ?: 0L,
        lastSweepAt = fields.readLong(FirestoreLayout.FIELD_LAST_SWEEP_AT) ?: 0L,
        lastSyncError = fields[FirestoreLayout.FIELD_LAST_SYNC_ERROR] as? String,
    )

    fun ExpenseDto.toExpense(): Expense = Expense(
        id = id,
        name = name,
        amount = MagnitudePaise(amountPaise),
        kind = kind,
        currencyCode = currencyCode,
        categoryId = categoryId,
        dateEpochDay = dateEpochDay,
        note = note,
        linkedExpenseId = linkedExpenseId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

    fun latestUpdatedAt(dtos: List<ExpenseDto>): Long =
        dtos.fold(0L) { highest, dto -> max(highest, dto.updatedAt) }

    private fun Map<String, Any?>.readLong(key: String): Long? = (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.readInt(key: String): Int? = (this[key] as? Number)?.toInt()
}
