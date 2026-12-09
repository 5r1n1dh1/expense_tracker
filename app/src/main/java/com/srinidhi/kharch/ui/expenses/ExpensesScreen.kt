package com.srinidhi.kharch.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.srinidhi.kharch.R
import com.srinidhi.kharch.core.model.Money
import com.srinidhi.kharch.core.money.InrFormatter
import com.srinidhi.kharch.domain.expense.EmptyStateReason
import com.srinidhi.kharch.ui.components.EmptyState
import com.srinidhi.kharch.ui.components.GlassButton
import com.srinidhi.kharch.ui.components.GlassButtonVariant
import com.srinidhi.kharch.ui.components.GlassTextField
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.glass.GlassSurface
import com.srinidhi.kharch.ui.theme.GlassShape
import com.srinidhi.kharch.ui.theme.GlassTier
import com.srinidhi.kharch.ui.theme.KharchType
import com.srinidhi.kharch.ui.theme.currentGlassTheme
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

private const val UNDO_WINDOW_MILLIS = 8_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    modifier: Modifier = Modifier,
    viewModel: ExpensesViewModel = hiltViewModel(),
    onEditExpense: (String) -> Unit = {},
    onAddExpense: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val glass = currentGlassTheme()
    var filterSheetOpen by remember { mutableStateOf(false) }

    val pendingDelete = state.pendingDelete
    LaunchedEffect(pendingDelete?.expense?.id) {
        if (pendingDelete != null) {
            delay(UNDO_WINDOW_MILLIS)
            viewModel.onUndoWindowExpired()
        }
    }

    val categoriesById = remember(state.categories) {
        state.categories.associateBy { it.id }
    }

    FrostedBackdrop(
        modifier = modifier.fillMaxSize(),
        overlay = glass.colors.backdropOverlay,
    ) {
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                ExpensesTopHeader(
                    query = state.searchQuery,
                    hasActiveFilters = state.hasStructuredFilters,
                    onQueryChange = viewModel::onSearchQueryChange,
                    onQueryClear = viewModel::onSearchQueryCleared,
                    onFilterClick = { filterSheetOpen = true },
                    onClearFilters = viewModel::onFiltersCleared,
                )

                if (state.hasRows) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.sections.forEach { section ->
                            val monthName = Month.of(section.yearMonth.month)
                                .getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                            item(key = "hdr-${section.yearMonth.year}-${section.yearMonth.month}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$monthName ${section.yearMonth.year}",
                                        style = KharchType.sectionLabel,
                                        color = glass.colors.onSecondary,
                                    )
                                    Text(
                                        text = InrFormatter.Default.format(Money(section.netPaise)),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = glass.colors.onPrimary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            items(
                                items = section.expenses,
                                key = { expense -> expense.id },
                            ) { expense ->
                                ExpenseRow(
                                    expense = expense,
                                    category = categoriesById[expense.categoryId],
                                    onClick = { onEditExpense(expense.id) },
                                    onDelete = { viewModel.onDeleteRequested(expense.id) },
                                )
                            }
                        }
                    }
                } else if (!state.loading) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val notice = state.emptyNotice
                        val isFiltered = notice != null && notice.reason != EmptyStateReason.LEDGER_EMPTY
                        EmptyState(
                            headline = if (isFiltered) "No matching expenses" else "No expenses yet",
                            subline = if (isFiltered) {
                                "Try clearing your search or filters"
                            } else {
                                "Tap + to record your first expense"
                            },
                            actionLabel = if (isFiltered) "Clear filters" else "Add expense",
                            onAction = if (isFiltered) viewModel::onFiltersCleared else onAddExpense,
                        )
                    }
                }
            }

            if (pendingDelete != null) {
                UndoDeleteBanner(
                    expenseName = pendingDelete.expense.name,
                    onUndo = viewModel::onUndoDelete,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 96.dp),
                )
            }
        }
    }

    if (filterSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { filterSheetOpen = false },
            sheetState = sheetState,
            containerColor = Color.Transparent,
            dragHandle = null,
        ) {
            FilterSheet(
                filter = state.filter,
                categories = state.categories,
                onFilterChange = viewModel::applyFilter,
                onClear = viewModel::onFiltersCleared,
                onDismiss = { filterSheetOpen = false },
            )
        }
    }
}

@Composable
private fun ExpensesTopHeader(
    query: String,
    hasActiveFilters: Boolean,
    onQueryChange: (String) -> Unit,
    onQueryClear: () -> Unit,
    onFilterClick: () -> Unit,
    onClearFilters: () -> Unit,
) {
    val glass = currentGlassTheme()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Expenses",
                style = MaterialTheme.typography.headlineSmall,
                color = glass.colors.onPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasActiveFilters || query.isNotBlank()) {
                    GlassSurface(
                        modifier = Modifier
                            .clip(GlassShape.chip)
                            .clickable(role = Role.Button, onClick = onClearFilters),
                        tier = GlassTier.Inset,
                        shape = GlassShape.chip,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.colors.onSecondary,
                        )
                    }
                }
                GlassSurface(
                    modifier = Modifier
                        .clip(GlassShape.chip)
                        .clickable(role = Role.Button, onClick = onFilterClick)
                        .testTag("expenses_filter_button"),
                    tier = if (hasActiveFilters) GlassTier.Exaggerated else GlassTier.Regular,
                    shape = GlassShape.chip,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_filter),
                            contentDescription = "Filter expenses",
                            tint = if (hasActiveFilters) glass.colors.accentFill else glass.colors.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (hasActiveFilters) "Filtered" else "Filter",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.colors.onPrimary,
                        )
                    }
                }
            }
        }

        GlassTextField(
            value = query,
            onValueChange = onQueryChange,
            label = "Search expenses or notes",
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = glass.colors.onSecondary,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = onQueryClear) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear search",
                            tint = glass.colors.onSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("expenses_search_input"),
        )
    }
}

@Composable
private fun UndoDeleteBanner(
    expenseName: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        tier = GlassTier.Exaggerated,
        shape = GlassShape.card,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Deleted \"$expenseName\"",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.colors.onPrimary,
                modifier = Modifier.weight(1f),
            )
            GlassButton(
                text = "Undo",
                onClick = onUndo,
                variant = GlassButtonVariant.Primary,
                modifier = Modifier.testTag("undo_delete_button"),
            )
        }
    }
}
