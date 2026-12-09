package com.srinidhi.kharch.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.srinidhi.kharch.R
import com.srinidhi.kharch.sync.SyncCoordinator
import com.srinidhi.kharch.sync.SyncStateHolder
import com.srinidhi.kharch.ui.addedit.AddEditMode
import com.srinidhi.kharch.ui.addedit.AddEditRoute
import com.srinidhi.kharch.ui.auth.AuthSetupScreen
import com.srinidhi.kharch.ui.auth.AuthUiState
import com.srinidhi.kharch.ui.auth.AuthViewModel
import com.srinidhi.kharch.ui.auth.findActivity
import com.srinidhi.kharch.ui.categories.CategoryManagerScreen
import com.srinidhi.kharch.ui.categories.CategoryManagerViewModel
import com.srinidhi.kharch.ui.dashboard.DashboardRoute
import com.srinidhi.kharch.ui.dashboard.DashboardViewModel
import com.srinidhi.kharch.ui.expenses.ExpensesScreen
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.glass.GlassSurface
import com.srinidhi.kharch.ui.settings.AccountsScreen
import com.srinidhi.kharch.ui.settings.AccountsViewModel
import com.srinidhi.kharch.ui.settings.SettingsRoute
import com.srinidhi.kharch.ui.settings.SettingsViewModel
import com.srinidhi.kharch.ui.theme.GlassTier
import com.srinidhi.kharch.ui.theme.currentGlassTheme

/**
 * The app's navigation graph (plan §7.1).
 *
 * Hosts every destination behind a single edge-to-edge [Scaffold] with a frosted glass nav bar
 * and a floating glass add button.
 */
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    syncCoordinator: SyncCoordinator? = null,
    syncStateHolder: SyncStateHolder? = null,
    isSignedIn: Boolean = false,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showChrome = currentDestination?.hasRoute<Routes.AddEdit>() != true &&
        currentDestination?.hasRoute<Routes.Auth>() != true &&
        currentDestination?.hasRoute<Routes.Categories>() != true

    val syncStatus = syncStateHolder?.statusState?.collectAsStateWithLifecycle()?.value

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showChrome) {
                GlassBottomBar(
                    navController = navController,
                    currentDestination = currentDestination,
                )
            }
        },
        floatingActionButton = {
            if (showChrome) {
                MorphingAddFab(onClick = { navController.navigate(Routes.AddEdit()) })
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.Dashboard,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (showChrome) padding.calculateBottomPadding() else 0.dp),
        ) {
            composable<Routes.Dashboard> {
                val viewModel: DashboardViewModel = hiltViewModel()
                DashboardRoute(
                    viewModel = viewModel,
                    onAddExpense = { navController.navigate(Routes.AddEdit()) },
                    onOpenAccounts = {
                        navController.navigate(Routes.Accounts) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    syncCoordinator = syncCoordinator,
                    syncStatus = syncStatus,
                    isSignedIn = isSignedIn,
                )
            }
            composable<Routes.Expenses> {
                ExpensesScreen(
                    onEditExpense = { id ->
                        navController.navigate(Routes.AddEdit(mode = AddEditMode.EDIT, expenseId = id))
                    },
                    onAddExpense = { navController.navigate(Routes.AddEdit()) },
                )
            }
            composable<Routes.AddEdit> { entry ->
                val route = entry.toRoute<Routes.AddEdit>()
                val glass = currentGlassTheme()
                FrostedBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    overlay = glass.colors.backdropOverlay,
                ) {
                    Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                        AddEditRoute(
                            mode = route.mode,
                            expenseId = route.expenseId,
                            dateEpochDay = route.dateEpochDay ?: 0L,
                            quickAdd = route.quickAdd,
                            onDismiss = { navController.popBackStack() },
                            onManageCategories = { navController.navigate(Routes.Categories) },
                        )
                    }
                }
            }
            composable<Routes.Settings> {
                val viewModel: SettingsViewModel = hiltViewModel()
                SettingsRoute(
                    viewModel = viewModel,
                    onManageCategories = { navController.navigate(Routes.Categories) },
                    onOpenAuth = { navController.navigate(Routes.Auth) },
                )
            }
            composable<Routes.Accounts> {
                val viewModel: AccountsViewModel = hiltViewModel()
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val activity = LocalContext.current.findActivity()
                AccountsScreen(
                    state = state,
                    onSignIn = { activity?.let(viewModel::signInWithGoogle) },
                    onLinkAccount = { activity?.let(viewModel::onLinkAccountClicked) },
                    onRemoveAccount = viewModel::removeAccount,
                    onSwitchLedger = viewModel::switchToNextLedger,
                    onSyncNow = viewModel::syncNow,
                    onJoinByInviteId = viewModel::joinByInviteId,
                    onSignOut = viewModel::signOut,
                    onChoiceJoin = viewModel::joinLedger,
                    onChoiceStartSeparate = viewModel::startSeparateLedger,
                    onChoiceDismiss = viewModel::dismissChoice,
                )
            }
            composable<Routes.Categories> {
                val viewModel: CategoryManagerViewModel = hiltViewModel()
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                CategoryManagerScreen(
                    state = state,
                    onMoveUp = viewModel::moveUp,
                    onMoveDown = viewModel::moveDown,
                    onStartRename = viewModel::startRename,
                    onRenameChange = viewModel::onRenameChange,
                    onRenameCommit = viewModel::commitRename,
                    onRenameCancel = viewModel::cancelRename,
                    onHideToggle = viewModel::setHidden,
                    onDelete = viewModel::deleteCategory,
                    onAddClick = viewModel::openAddSheet,
                    onAddNameChange = viewModel::onAddNameChange,
                    onAddIconSelected = viewModel::onAddIconSelected,
                    onAddColorSelected = viewModel::onAddColorSelected,
                    onAddConfirm = viewModel::confirmAdd,
                    onAddDismiss = viewModel::dismissAddSheet,
                )
            }
            composable<Routes.Auth> {
                val authViewModel: AuthViewModel = hiltViewModel()
                val authState by authViewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(authState) {
                    if (authState is AuthUiState.Authenticated) {
                        navController.popBackStack()
                    }
                }
                AuthSetupScreen(
                    state = authState,
                    onSignIn = authViewModel::signInWithGoogle,
                    onCompleteSetup = authViewModel::completeSetup,
                    onJoinLedger = authViewModel::joinLedger,
                    onSignOut = authViewModel::signOut,
                    onDismiss = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun GlassBottomBar(
    navController: NavHostController,
    currentDestination: NavDestination?,
) {
    val glass = currentGlassTheme()
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = glass.colors.accentFill,
        selectedTextColor = glass.colors.onPrimary,
        unselectedIconColor = glass.colors.onSecondary,
        unselectedTextColor = glass.colors.onSecondary,
        indicatorColor = glass.colors.accentFill.copy(alpha = 0.16f),
    )

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        tier = GlassTier.Exaggerated,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            modifier = Modifier.navigationBarsPadding(),
        ) {
            NavigationBarItem(
                selected = currentDestination?.hasRoute<Routes.Dashboard>() == true,
                onClick = { navigateTab(navController, Routes.Dashboard) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_cat_home),
                        contentDescription = "Dashboard",
                    )
                },
                label = { Text(text = "Dashboard") },
                colors = itemColors,
            )
            NavigationBarItem(
                selected = currentDestination?.hasRoute<Routes.Expenses>() == true,
                onClick = { navigateTab(navController, Routes.Expenses) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_cat_receipt_long),
                        contentDescription = "Expenses",
                    )
                },
                label = { Text(text = "Expenses") },
                colors = itemColors,
            )
            NavigationBarItem(
                selected = currentDestination?.hasRoute<Routes.Accounts>() == true,
                onClick = { navigateTab(navController, Routes.Accounts) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_cat_favorite),
                        contentDescription = "Accounts",
                    )
                },
                label = { Text(text = "Accounts") },
                colors = itemColors,
            )
            NavigationBarItem(
                selected = currentDestination?.hasRoute<Routes.Settings>() == true,
                onClick = { navigateTab(navController, Routes.Settings) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_cat_more_horiz),
                        contentDescription = "Settings",
                    )
                },
                label = { Text(text = "Settings") },
                colors = itemColors,
            )
        }
    }
}

private fun navigateTab(navController: NavHostController, route: Any) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id)
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun MorphingAddFab(onClick: () -> Unit) {
    val glass = currentGlassTheme()
    FloatingActionButton(
        onClick = onClick,
        containerColor = Color.Transparent,
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        shape = CircleShape,
        modifier = Modifier.testTag("add_expense_fab"),
    ) {
        GlassSurface(
            tier = GlassTier.Exaggerated,
            shape = CircleShape,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = "Add expense",
                tint = glass.colors.onPrimary,
                modifier = Modifier
                    .padding(14.dp)
                    .size(26.dp),
            )
        }
    }
}
