package com.srinidhi.kharch.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.CategoryEntity
import com.srinidhi.kharch.data.repository.toDomain
import com.srinidhi.kharch.domain.category.CategoryRules
import com.srinidhi.kharch.domain.category.DeleteDecision
import com.srinidhi.kharch.domain.category.NameRejection
import com.srinidhi.kharch.domain.category.NameValidation
import com.srinidhi.kharch.sync.SyncTrigger
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CategoryManagerViewModel @Inject constructor(
    private val categoryDao: CategoryDao,
    private val clock: Clock,
    private val syncTrigger: SyncTrigger,
) : ViewModel() {

    private val draft = MutableStateFlow(DraftState())

    val uiState: StateFlow<CategoryManagerUiState> = combine(
        categoryDao.observeAll(),
        categoryDao.observeUsageCounts(),
        draft,
    ) { entities, usages, currentDraft ->
        val usageMap = usages.associate { it.id to it.usageCount }
        val items = entities
            .filter { it.deletedAt == null }
            .sortedBy { it.sortOrder }
            .map { entity ->
                CategoryManagerItem(
                    category = entity.toDomain(),
                    usageCount = usageMap[entity.id] ?: 0,
                )
            }
        CategoryManagerUiState(
            items = items,
            editingId = currentDraft.editingId,
            editingName = currentDraft.editingName,
            nameError = currentDraft.nameError,
            showAddSheet = currentDraft.showAddSheet,
            addName = currentDraft.addName,
            addIconKey = currentDraft.addIconKey,
            addColorToken = currentDraft.addColorToken,
            addNameError = currentDraft.addNameError,
            isBusy = currentDraft.isBusy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CategoryManagerUiState(),
    )

    fun moveUp(id: String) = reorder(id, delta = -1)

    fun moveDown(id: String) = reorder(id, delta = 1)

    private fun reorder(id: String, delta: Int) {
        val list = uiState.value.items.map { it.category.id }.toMutableList()
        val index = list.indexOf(id)
        val target = index + delta
        if (index < 0 || target !in list.indices) return
        val moved = list.removeAt(index)
        list.add(target, moved)
        viewModelScope.launch {
            categoryDao.applyOrder(list, clock.nowMillis())
            syncTrigger.onLocalDataChanged()
        }
    }

    fun startRename(id: String) {
        val item = uiState.value.items.firstOrNull { it.category.id == id } ?: return
        draft.update { it.copy(editingId = id, editingName = item.category.name, nameError = null) }
    }

    fun onRenameChange(name: String) {
        draft.update { it.copy(editingName = name, nameError = null) }
    }

    fun cancelRename() {
        draft.update { it.copy(editingId = null, editingName = "", nameError = null) }
    }

    fun commitRename() {
        val current = draft.value
        val id = current.editingId ?: return
        val existing = uiState.value.items.map { it.category }
        when (val validation = CategoryRules.validateName(existing, id, current.editingName)) {
            is NameValidation.Invalid -> {
                draft.update { it.copy(nameError = rejectionMessage(validation.reason)) }
            }
            is NameValidation.Valid -> {
                viewModelScope.launch {
                    categoryDao.setName(id, validation.name, clock.nowMillis())
                    syncTrigger.onLocalDataChanged()
                    cancelRename()
                }
            }
        }
    }

    fun setHidden(id: String, hidden: Boolean) {
        viewModelScope.launch {
            categoryDao.setHidden(id, hidden, clock.nowMillis())
            syncTrigger.onLocalDataChanged()
        }
    }

    fun deleteCategory(id: String) {
        val item = uiState.value.items.firstOrNull { it.category.id == id } ?: return
        when (CategoryRules.deleteDecision(item.category, item.usageCount)) {
            DeleteDecision.Allowed -> viewModelScope.launch {
                categoryDao.softDelete(id, clock.nowMillis())
                syncTrigger.onLocalDataChanged()
            }
            is DeleteDecision.HideInstead -> setHidden(id, true)
            is DeleteDecision.Rejected -> setHidden(id, true)
        }
    }

    fun openAddSheet() {
        draft.update { it.copy(showAddSheet = true, addName = "", addNameError = null) }
    }

    fun dismissAddSheet() {
        draft.update { it.copy(showAddSheet = false, addName = "", addNameError = null) }
    }

    fun onAddNameChange(name: String) {
        draft.update { it.copy(addName = name, addNameError = null) }
    }

    fun onAddIconSelected(iconKey: String) {
        draft.update { it.copy(addIconKey = iconKey) }
    }

    fun onAddColorSelected(colorToken: String) {
        draft.update { it.copy(addColorToken = colorToken) }
    }

    fun confirmAdd() {
        val current = draft.value
        val existing = uiState.value.items.map { it.category }
        when (val validation = CategoryRules.validateName(existing, null, current.addName)) {
            is NameValidation.Invalid -> {
                draft.update { it.copy(addNameError = rejectionMessage(validation.reason)) }
            }
            is NameValidation.Valid -> {
                viewModelScope.launch {
                    val now = clock.nowMillis()
                    val sortOrder = categoryDao.maxSortOrder() + 1
                    categoryDao.insertIfAbsent(
                        CategoryEntity(
                            id = "usr_${UUID.randomUUID()}",
                            name = validation.name,
                            iconKey = current.addIconKey,
                            colorToken = current.addColorToken,
                            sortOrder = sortOrder,
                            isSystem = false,
                            isHidden = false,
                            deletedAt = null,
                            updatedAt = now,
                        ),
                    )
                    syncTrigger.onLocalDataChanged()
                    dismissAddSheet()
                }
            }
        }
    }

    private fun rejectionMessage(reason: NameRejection): String = when (reason) {
        NameRejection.BLANK -> "Enter a category name."
        NameRejection.TOO_LONG -> "Keep names under ${CategoryRules.NAME_MAX_LENGTH} characters."
        NameRejection.DUPLICATE_NAME -> "A category with this name already exists."
    }

    private data class DraftState(
        val editingId: String? = null,
        val editingName: String = "",
        val nameError: String? = null,
        val showAddSheet: Boolean = false,
        val addName: String = "",
        val addIconKey: String = "more_horiz",
        val addColorToken: String = "category.other",
        val addNameError: String? = null,
        val isBusy: Boolean = false,
    )
}
