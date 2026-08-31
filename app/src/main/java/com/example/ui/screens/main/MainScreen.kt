package com.example.ui.screens.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MembershipPlan
import com.example.ui.navigation.BottomTab
import com.example.ui.screens.areas.AreasScreen
import com.example.ui.screens.filters.RideFiltersScreen
import com.example.ui.screens.history.RideHistoryScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.more.MoreScreen
import com.example.ui.theme.*
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel

@Composable
fun MainScreen(
    appViewModel: RideBossViewModel,
    filtersViewModel: FiltersViewModel,
    areasViewModel: AreasViewModel,
    historyViewModel: HistoryViewModel,
    onNavigateToMembership: () -> Unit,
    onNavigateToPayment: (MembershipPlan) -> Unit,
    onNavigateToPaymentHistory: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToTutorial: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(BottomTab.HOME) }

    val user by appViewModel.currentUser.collectAsState()
    val plans by appViewModel.membershipPlans.collectAsState()
    val isRunning by appViewModel.isRideBossRunning.collectAsState()
    val appConfig by appViewModel.appConfig.collectAsState()

    val filterConfig by filtersViewModel.filterConfig.collectAsState()
    val dashboardStats by appViewModel.dashboardStats.collectAsState()

    val goToGroups by areasViewModel.goToGroups.collectAsState()
    val noGoAreas by areasViewModel.noGoAreas.collectAsState()

    val weeklySummary by historyViewModel.weeklySummary.collectAsState()
    val historyList by historyViewModel.filteredHistory.collectAsState()
    val selectedChip by historyViewModel.selectedChip.collectAsState()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("main_screen"),
        bottomBar = {
            NavigationBar(
                containerColor = Slate100,
                tonalElevation = 0.dp
            ) {
                BottomTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val (icon, label) = when (tab) {
                        BottomTab.HOME -> Pair(Icons.Default.Home, "Home")
                        BottomTab.FILTERS -> Pair(Icons.Default.Tune, "Filters")
                        BottomTab.AREAS -> Pair(Icons.Default.LocationOn, "Areas")
                        BottomTab.HISTORY -> Pair(Icons.Default.History, "History")
                        BottomTab.MORE -> Pair(Icons.Default.Menu, "More")
                    }

                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF00210A),
                            selectedTextColor = PrimaryForest,
                            indicatorColor = ForestSubtle,
                            unselectedIconColor = Slate500,
                            unselectedTextColor = Slate600
                        ),
                        modifier = Modifier.testTag("bottom_nav_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                BottomTab.HOME -> {
                    val context = LocalContext.current
                    HomeScreen(
                        user = user,
                        plans = plans,
                        isRideBossRunning = isRunning,
                        isEngineEnabled = appConfig.engineEnabled,
                        dashboardStats = dashboardStats,
                        onToggleRideBoss = { onMissingPermission ->
                            appViewModel.toggleRideBoss(context, onMissingPermission)
                        },
                        onOpenPermissionSettings = { type ->
                            appViewModel.openPermissionSettings(context, type)
                        },
                        onNavigateToPlans = onNavigateToMembership,
                        onNavigateToFilters = { selectedTab = BottomTab.FILTERS },
                        onNavigateToAreas = { selectedTab = BottomTab.AREAS },
                        onNavigateToContact = onNavigateToContact,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToNativeInfo = onNavigateToNativeInfo,
                        onSelectPlanForPayment = { plan ->
                            appViewModel.selectPlanForPayment(plan)
                            onNavigateToPayment(plan)
                        }
                    )
                }

                BottomTab.FILTERS -> {
                    RideFiltersScreen(
                        config = filterConfig,
                        onUpdateGlobalPickup = { min, max -> filtersViewModel.updateGlobalPickup(min, max) },
                        onUpdateGlobalDrop = { min, max -> filtersViewModel.updateGlobalDrop(min, max) },
                        onToggleGlobalDistance = { enabled -> filtersViewModel.toggleGlobalDistance(enabled) },
                        onUpdateOutOfRangeAction = { action -> filtersViewModel.updateOutOfRangeAction(action) },
                        onUpdateRuleScope = { scope -> filtersViewModel.updateRuleScope(scope) },
                        onTogglePlatform = { plat, enabled -> filtersViewModel.togglePlatform(plat, enabled) },
                        onUpdatePlatformDistance = { plat, minP, maxP, minD, maxD ->
                            filtersViewModel.updatePlatformDistance(plat, minP, maxP, minD, maxD)
                        },
                        onToggleFareFilter = { enabled -> filtersViewModel.toggleFareFilter(enabled) },
                        onUpdateFareFilterSettings = { minF, isMaxFEnabled, maxF, action ->
                            filtersViewModel.updateFareFilterSettings(minF, isMaxFEnabled, maxF, action)
                        }
                    )
                }

                BottomTab.AREAS -> {
                    AreasScreen(
                        goToGroups = goToGroups,
                        noGoAreas = noGoAreas,
                        onCreateGoToGroup = { name, areas, minP, maxP, minD, maxD ->
                            areasViewModel.createGoToGroup(name, areas, minP, maxP, minD, maxD)
                        },
                        onUpdateGoToGroup = { group -> areasViewModel.updateGoToGroup(group) },
                        onDeleteGoToGroup = { id -> areasViewModel.deleteGoToGroup(id) },
                        onToggleGoToGroup = { id, enabled -> areasViewModel.toggleGoToGroup(id, enabled) },
                        onCreateNoGoArea = { name, action -> areasViewModel.createNoGoArea(name, action) },
                        onUpdateNoGoArea = { area -> areasViewModel.updateNoGoArea(area) },
                        onDeleteNoGoArea = { id -> areasViewModel.deleteNoGoArea(id) },
                        onToggleNoGoArea = { id, enabled -> areasViewModel.toggleNoGoArea(id, enabled) }
                    )
                }

                BottomTab.HISTORY -> {
                    RideHistoryScreen(
                        weeklySummary = weeklySummary,
                        historyList = historyList,
                        selectedChip = selectedChip,
                        onSelectChip = { historyViewModel.selectFilterChip(it) }
                    )
                }

                BottomTab.MORE -> {
                    MoreScreen(
                        onNavigateToMembership = onNavigateToMembership,
                        onNavigateToPaymentHistory = onNavigateToPaymentHistory,
                        onNavigateToAccount = onNavigateToAccount,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToContact = onNavigateToContact,
                        onNavigateToTutorial = onNavigateToTutorial,
                        onNavigateToNativeInfo = onNavigateToNativeInfo
                    )
                }
            }
        }
    }
}
