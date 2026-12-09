package com.srinidhi.kharch.ui.dashboard

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.srinidhi.kharch.core.model.Category
import com.srinidhi.kharch.core.model.Money
import com.srinidhi.kharch.core.money.InrFormatter
import com.srinidhi.kharch.domain.dashboard.YearDashboard
import com.srinidhi.kharch.sync.SyncCoordinator
import com.srinidhi.kharch.sync.SyncStatus
import com.srinidhi.kharch.ui.components.EmptyState
import com.srinidhi.kharch.ui.components.GlassCard
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.theme.GlassShape
import com.srinidhi.kharch.ui.theme.GlassTier
import com.srinidhi.kharch.ui.theme.KharchType
import com.srinidhi.kharch.ui.theme.currentGlassTheme
import kotlin.math.abs

const val CHART_FRAME_TAG: String = "dashboard-chart-frame"
const val CATEGORY_FRAME_TAG: String = "dashboard-category-frame"

private val CONTENT_PADDING = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)
private val CARD_GAP = 16.dp
private const val PARALLAX_GAIN = 0.35f
private const val PARALLAX_ALPHA_FLOOR = 0.4f
private val AXIS_LABEL_OFFSET = (-12).dp

@Suppress("LongParameterList")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onYearChange: (Int) -> Unit,
    onMonthChange: (Int?) -> Unit,
    onSyncRequest: () -> Unit,
    onAddExpense: () -> Unit,
    modifier: Modifier = Modifier,
    syncLabel: String? = null,
    onSyncPillClick: () -> Unit = {},
) {
    val glass = currentGlassTheme()
    var yearSheetVisible by remember { mutableStateOf(false) }
    val swipe = rememberYearSwipeState(
        year = state.year,
        canStepNewer = state.canStepNewer,
        canStepOlder = state.canStepOlder,
        onYearChange = onYearChange,
    )

    FrostedBackdrop(modifier = modifier.fillMaxSize(), overlay = glass.colors.backdropOverlay) {
        PullToRefreshBox(
            isRefreshing = state.isSyncing,
            onRefresh = onSyncRequest,
            modifier = Modifier.fillMaxSize(),
            state = rememberPullToRefreshState(),
        ) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                DashboardHeader(
                    year = state.year,
                    netTotal = state.dashboard.netTotal,
                    grossSpend = state.dashboard.grossSpend,
                    totalRefunds = state.dashboard.totalRefunds,
                    onYearPillClick = { yearSheetVisible = true },
                    syncLabel = syncLabel,
                    onSyncPillClick = onSyncPillClick,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = CONTENT_PADDING,
                    verticalArrangement = Arrangement.spacedBy(CARD_GAP),
                ) {
                    item {
                        MonthlySplitCard(
                            dashboard = state.dashboard,
                            currentMonth = state.currentMonth,
                            selectedMonth = state.selectedMonth,
                            swipeOffset = swipe.visualOffset,
                            thresholdPx = swipe.thresholdPx,
                            swipe = swipe,
                            onMonthChange = onMonthChange,
                            onAddExpense = onAddExpense,
                        )
                    }
                    item {
                        CategorySplitCard(
                            dashboard = state.dashboard,
                            categories = state.displayCategories,
                        )
                    }
                    item {
                        DashboardStatTiles(
                            netTotal = state.dashboard.netTotal,
                            averagePerMonth = state.dashboard.netTotal.averagePerMonth(),
                            highestMonth = highestMonthNet(state.dashboard),
                        )
                    }
                    item {
                        YearOverYearPill(
                            delta = state.dashboard.yoyDelta,
                            previousYear = state.dashboard.year - 1,
                        )
                    }
                }
            }
        }
    }

    if (yearSheetVisible) {
        YearSelectorSheet(
            years = state.selectableYears,
            selectedYear = state.year,
            onYearSelected = { year ->
                onYearChange(year)
                yearSheetVisible = false
            },
            onDismissRequest = { yearSheetVisible = false },
        )
    }

    val detail = state.monthDetail
    if (detail != null) {
        MonthDetailSheet(
            breakdown = detail,
            categories = state.categories,
            onDismissRequest = { onMonthChange(null) },
        )
    }
}

@Composable
fun DashboardRoute(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    onAddExpense: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    syncCoordinator: SyncCoordinator? = null,
    syncStatus: SyncStatus? = null,
    isSignedIn: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel, syncCoordinator) {
        viewModel.syncRequests.collect {
            try {
                syncCoordinator?.requestSync()
            } finally {
                viewModel.onSyncSettled()
            }
        }
    }

    val pillLabel = when {
        !isSignedIn -> "Sign in"
        syncStatus is SyncStatus.Syncing -> "Syncing…"
        syncStatus is SyncStatus.QuotaLocked -> "Quota paused"
        syncStatus is SyncStatus.Synced -> if (syncStatus.pending > 0) "${syncStatus.pending} pending" else "Synced"
        else -> "Offline"
    }

    DashboardScreen(
        state = state,
        onYearChange = viewModel::onYearSelected,
        onMonthChange = viewModel::onMonthSelected,
        onSyncRequest = viewModel::requestSync,
        onAddExpense = onAddExpense,
        syncLabel = pillLabel,
        onSyncPillClick = onOpenAccounts,
        modifier = modifier,
    )
}

@Suppress("LongParameterList")
@Composable
private fun MonthlySplitCard(
    dashboard: YearDashboard,
    currentMonth: Int?,
    selectedMonth: Int?,
    swipeOffset: Float,
    thresholdPx: Float,
    swipe: YearSwipeState,
    onMonthChange: (Int?) -> Unit,
    onAddExpense: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    val axis = BarChartMath.axis(dashboard.hasNegativeMonth)
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag(CHART_FRAME_TAG)
            .chartSwipeGesture(swipe),
        tier = GlassTier.Exaggerated,
        shape = GlassShape.panel,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = "Monthly split",
            style = KharchType.sectionLabel,
            color = glass.colors.onSecondary,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(modifier = Modifier.fillMaxWidth().height(CHART_TRACK_HEIGHT)) {
            MonthlyBarChart(
                dashboard = dashboard,
                currentMonth = currentMonth,
                selectedMonth = selectedMonth,
                onMonthSelected = { month -> onMonthChange(month) },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = swipeOffset * PARALLAX_GAIN
                        val fade = 1f - abs(swipeOffset) / (thresholdPx * 4f)
                        alpha = fade.coerceAtLeast(PARALLAX_ALPHA_FLOOR)
                    },
            )
            if (dashboard.hasNegativeMonth) {
                Text(
                    text = "−₹",
                    style = MaterialTheme.typography.labelLarge,
                    color = glass.colors.credit,
                    modifier = Modifier
                        .align(if (axis.centred) Alignment.CenterEnd else Alignment.BottomEnd)
                        .offset(y = AXIS_LABEL_OFFSET)
                        .padding(horizontal = 6.dp),
                )
            }
            if (dashboard.isEmpty) {
                EmptyChartOverlay(onAddExpense = onAddExpense)
            }
        }
    }
}

@Composable
private fun CategorySplitCard(
    dashboard: YearDashboard,
    categories: List<Category>,
    modifier: Modifier = Modifier,
) {
    val glass = currentGlassTheme()
    val labels = remember(categories) { categories.associate { category -> category.id to category.name } }
    val colours = remember(categories) {
        categories.associate { category -> category.id to categoryColour(category.colorToken) }
    }
    val slices = remember(dashboard.categoryNet, labels, colours) {
        donutSlices(categoryNet = dashboard.categoryNet, labels = labels, colours = colours)
    }

    GlassCard(
        modifier = modifier.fillMaxWidth().testTag(CATEGORY_FRAME_TAG),
        tier = GlassTier.Exaggerated,
        shape = GlassShape.panel,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = "By category",
            style = KharchType.sectionLabel,
            color = glass.colors.onSecondary,
        )
        Spacer(modifier = Modifier.height(16.dp))
        CategoryDonut(
            slices = slices,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            centreContent = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Net",
                        style = KharchType.caption,
                        color = glass.colors.onSecondary,
                    )
                    Text(
                        text = InrFormatter.Default.format(dashboard.netTotal),
                        style = KharchType.amountRow,
                        color = glass.colors.onPrimary,
                        maxLines = 1,
                    )
                }
            },
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (slices.isEmpty()) {
            Text(
                text = "Nothing tracked yet",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.colors.onSecondary,
            )
        } else {
            CategoryLegend(slices = slices)
        }
    }
}

@Composable
private fun BoxScope.EmptyChartOverlay(onAddExpense: () -> Unit) {
    val glass = currentGlassTheme()
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            headline = "Nothing tracked yet",
            subline = "Tap + to add your first expense",
            actionLabel = "Add expense",
            onAction = onAddExpense,
            orbSize = 56.dp,
            orbContent = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "₹",
                        style = MaterialTheme.typography.headlineSmall,
                        color = glass.colors.onPrimary,
                    )
                }
            },
        )
    }
}

private fun highestMonthNet(dashboard: YearDashboard): Money {
    val peak = BarChartMath.peakMonth(dashboard) ?: return Money(0L)
    return dashboard.netForMonth(peak)
}

private fun Modifier.chartSwipeGesture(swipe: YearSwipeState): Modifier =
    this.then(
        Modifier.pointerInput(swipe) {
            detectHorizontalDragGestures(
                onDragStart = { swipe.reset() },
                onDragEnd = { swipe.commit() },
                onDragCancel = { swipe.reset() },
            ) { _, delta -> swipe.drag(delta) }
        },
    )
