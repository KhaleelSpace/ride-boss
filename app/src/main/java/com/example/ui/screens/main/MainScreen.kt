package com.example.ui.screens.main

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.database.RideHistoryEntity
import com.example.model.MembershipPlan
import com.example.model.RideFilterConfig
import com.example.model.RideDashboardStats
import com.example.model.RidePeriodStats
import com.example.model.WeeklySummaryData
import com.example.rules.AccessManager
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
import com.example.viewmodel.HistoryFilterChip
import com.example.viewmodel.RideBossViewModel
import java.util.Calendar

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
    val context = LocalContext.current
    var selectedTabName by rememberSaveable { mutableStateOf(BottomTab.HOME.name) }
    var tabHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    val selectedTab = BottomTab.entries.firstOrNull { it.name == selectedTabName } ?: BottomTab.HOME

    fun navigateToTab(tab: BottomTab) {
        if (tab == selectedTab) return
        tabHistory = ArrayList(tabHistory).apply { add(selectedTab.name) }
        selectedTabName = tab.name
    }

    BackHandler(enabled = selectedTab != BottomTab.HOME || tabHistory.isNotEmpty()) {
        if (tabHistory.isNotEmpty()) {
            val previousTabName = tabHistory.last()
            tabHistory = ArrayList(tabHistory.dropLast(1))
            selectedTabName = previousTabName
        } else if (selectedTab != BottomTab.HOME) {
            selectedTabName = BottomTab.HOME.name
        }
    }

    val user by appViewModel.currentUser.collectAsState()
    val plans by appViewModel.membershipPlans.collectAsState()
    val isRunning by appViewModel.isRideBossRunning.collectAsState()
    val runtimeHealth by appViewModel.runtimeHealth.collectAsState()
    val appConfig by appViewModel.appConfig.collectAsState()
    val customerSync by appViewModel.customerSyncUiState.collectAsState()

    val filterConfig by filtersViewModel.filterConfig.collectAsState()
    val dashboardStats by appViewModel.dashboardStats.collectAsState()

    val goToGroups by areasViewModel.goToGroups.collectAsState()
    val noGoAreas by areasViewModel.noGoAreas.collectAsState()

    val weeklySummary by historyViewModel.weeklySummary.collectAsState()
    val historyList by historyViewModel.filteredHistory.collectAsState()
    val selectedChip by historyViewModel.selectedChip.collectAsState()

    val currentUser = user
    val isPremiumAllowed = currentUser?.let { AccessManager.isPremiumAccessAllowed(it) } == true
    val isAdminCustomerSession =
        currentUser?.isAdminTestDevice == true &&
            currentUser.adminRole.isNullOrBlank() &&
            appViewModel.sessionManager.hasAdminTestRootSession()

    // IMPORTANT: never expose or mutate the Admin phone's Hyderabad data while impersonating
    // a customer. Admin Customer Session reads/writes only that customer's server snapshot.
    val customerFilterConfig = customerSync.filterConfig
    val effectiveGoToGroups = if (isAdminCustomerSession) customerSync.goToGroups else goToGroups
    val effectiveNoGoAreas = if (isAdminCustomerSession) customerSync.noGoGroups else noGoAreas
    val effectiveHistory = if (isAdminCustomerSession) {
        filterCustomerHistory(customerSync.history, selectedChip)
    } else {
        historyList
    }
    val effectiveWeeklySummary = if (isAdminCustomerSession) {
        buildCustomerTodaySummary(customerSync.history)
    } else {
        weeklySummary
    }
    val effectiveDashboardStats = if (isAdminCustomerSession) {
        buildCustomerDashboardStats(customerSync.history)
    } else {
        dashboardStats
    }

    // Reset to Home if current screen is locked due to membership expiry or revocation
    LaunchedEffect(isPremiumAllowed) {
        if (!isPremiumAllowed && (selectedTab == BottomTab.FILTERS || selectedTab == BottomTab.AREAS || selectedTab == BottomTab.HISTORY)) {
            selectedTabName = BottomTab.HOME.name
            tabHistory = arrayListOf()
        }
    }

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
                    val isLocked = !isPremiumAllowed && (tab == BottomTab.FILTERS || tab == BottomTab.AREAS || tab == BottomTab.HISTORY)

                    val (icon, label) = when (tab) {
                        BottomTab.HOME -> Pair(Icons.Default.Home, "Home")
                        BottomTab.FILTERS -> Pair(Icons.Default.Tune, "Filters")
                        BottomTab.AREAS -> Pair(Icons.Default.LocationOn, "Areas")
                        BottomTab.HISTORY -> Pair(Icons.Default.History, "History")
                        BottomTab.MORE -> Pair(Icons.Default.Menu, "More")
                    }

                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (isLocked) {
                                Toast.makeText(context, "Active membership required.", Toast.LENGTH_SHORT).show()
                            } else {
                                navigateToTab(tab)
                            }
                        },
                        icon = {
                            Box(
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    modifier = Modifier.size(24.dp)
                                )
                                if (isLocked) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(11.dp)
                                            .background(CrimsonRed, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked",
                                            tint = Color.White,
                                            modifier = Modifier.size(7.dp)
                                        )
                                    }
                                }
                            }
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
                            unselectedIconColor = if (isLocked) Slate400 else Slate500,
                            unselectedTextColor = if (isLocked) Slate500 else Slate600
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
                    HomeScreen(
                        user = user,
                        plans = plans,
                        isRideBossRunning = runtimeHealth == com.example.service.RuntimeHealth.HEALTHY,
                        runtimeHealth = runtimeHealth,
                        requestedRunning = isRunning,
                        isEngineEnabled = appConfig.engineEnabled,
                        dashboardStats = effectiveDashboardStats,
                        onToggleRideBoss = { onMissingPermission ->
                            appViewModel.toggleRideBoss(context, onMissingPermission)
                        },
                        onOpenPermissionSettings = { type ->
                            appViewModel.openPermissionSettings(context, type)
                        },
                        onNavigateToPlans = onNavigateToMembership,
                        onNavigateToFilters = {
                            if (isPremiumAllowed) {
                                navigateToTab(BottomTab.FILTERS)
                            } else {
                                Toast.makeText(context, "Active membership required.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onNavigateToAreas = {
                            if (isPremiumAllowed) {
                                navigateToTab(BottomTab.AREAS)
                            } else {
                                Toast.makeText(context, "Active membership required.", Toast.LENGTH_SHORT).show()
                            }
                        },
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
                    if (isAdminCustomerSession && customerSync.isLoading) {
                        CustomerSyncStatusView("Loading customer Filters…")
                    } else if (isAdminCustomerSession && !customerSync.hasStateSnapshot) {
                        CustomerSyncStatusView(
                            customerSync.errorMessage
                                ?: "This customer's Filters have not synced from their phone yet."
                        )
                    } else {
                        RideFiltersScreen(
                            config = if (isAdminCustomerSession) {
                                customerFilterConfig ?: RideFilterConfig()
                            } else {
                                filterConfig
                            },
                            onApplyChanges = { updatedConfig ->
                                if (isAdminCustomerSession) {
                                    appViewModel.updateAdminCustomerFilter(updatedConfig)
                                } else {
                                    filtersViewModel.applyChanges(updatedConfig)
                                }
                            },
                            goToGroups = effectiveGoToGroups,
                            noGoAreas = effectiveNoGoAreas
                        )
                    }
                }

                BottomTab.AREAS -> {
                    if (isAdminCustomerSession && customerSync.isLoading) {
                        CustomerSyncStatusView("Loading customer Areas…")
                    } else if (isAdminCustomerSession && !customerSync.hasStateSnapshot) {
                        CustomerSyncStatusView(
                            customerSync.errorMessage
                                ?: "This customer's Areas have not synced from their phone yet."
                        )
                    } else {
                        AreasScreen(
                            goToGroups = effectiveGoToGroups,
                            noGoAreas = effectiveNoGoAreas,
                            onCreateGoToGroup = { name, areas, maxP, maxD, minF, maxF, oMaxP, oMaxD, oMinF, oMaxF ->
                                if (isAdminCustomerSession) {
                                    appViewModel.createAdminCustomerGoToGroup(
                                        name, areas, maxP, maxD, minF, maxF,
                                        oMaxP, oMaxD, oMinF, oMaxF
                                    )
                                } else {
                                    areasViewModel.createGoToGroup(
                                        name = name,
                                        areas = areas,
                                        maxPickup = maxP,
                                        maxDrop = maxD,
                                        minFare = minF,
                                        maxFare = maxF,
                                        overrideMaxPickup = oMaxP,
                                        overrideMaxDrop = oMaxD,
                                        overrideMinFare = oMinF,
                                        overrideMaxFare = oMaxF
                                    )
                                }
                            },
                            onUpdateGoToGroup = { group ->
                                if (isAdminCustomerSession) appViewModel.updateAdminCustomerGoToGroup(group)
                                else areasViewModel.updateGoToGroup(group)
                            },
                            onDeleteGoToGroup = { id ->
                                if (isAdminCustomerSession) appViewModel.deleteAdminCustomerGoToGroup(id)
                                else areasViewModel.deleteGoToGroup(id)
                            },
                            onToggleGoToGroup = { id, enabled ->
                                if (isAdminCustomerSession) appViewModel.toggleAdminCustomerGoToGroup(id, enabled)
                                else areasViewModel.toggleGoToGroup(id, enabled)
                            },
                            onCreateNoGoGroup = { name, areas, action ->
                                if (isAdminCustomerSession) appViewModel.createAdminCustomerNoGoGroup(name, areas, action)
                                else areasViewModel.createNoGoGroup(name, areas, action)
                            },
                            onUpdateNoGoGroup = { group ->
                                if (isAdminCustomerSession) appViewModel.updateAdminCustomerNoGoGroup(group)
                                else areasViewModel.updateNoGoGroup(group)
                            },
                            onDeleteNoGoGroup = { id ->
                                if (isAdminCustomerSession) appViewModel.deleteAdminCustomerNoGoGroup(id)
                                else areasViewModel.deleteNoGoGroup(id)
                            },
                            onToggleNoGoGroup = { id, enabled ->
                                if (isAdminCustomerSession) appViewModel.toggleAdminCustomerNoGoGroup(id, enabled)
                                else areasViewModel.toggleNoGoGroup(id, enabled)
                            }
                        )
                    }
                }

                BottomTab.HISTORY -> {
                    if (isAdminCustomerSession && customerSync.isLoading) {
                        CustomerSyncStatusView("Loading customer Ride History…")
                    } else if (isAdminCustomerSession && customerSync.errorMessage != null) {
                        CustomerSyncStatusView(customerSync.errorMessage ?: "Customer Ride History could not be loaded.")
                    } else {
                        RideHistoryScreen(
                            weeklySummary = effectiveWeeklySummary,
                            historyList = effectiveHistory,
                            selectedChip = selectedChip,
                            onSelectChip = { historyViewModel.selectFilterChip(it) },
                            // Customer history viewed by Admin is evidence and stays read-only.
                            onClearHistory = {
                                if (!isAdminCustomerSession) historyViewModel.clearHistory(context)
                            },
                            allowClearHistory = !isAdminCustomerSession
                        )
                    }
                }

                BottomTab.MORE -> {
                    MoreScreen(
                        isAdmin = user?.adminRole.equals("SUPER_ADMIN", ignoreCase = true),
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

@Composable
private fun CustomerSyncStatusView(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            color = Slate600,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun filterCustomerHistory(
    list: List<RideHistoryEntity>,
    chip: HistoryFilterChip
): List<RideHistoryEntity> = when (chip) {
    HistoryFilterChip.ALL -> list
    HistoryFilterChip.ACCEPTED -> list.filter {
        it.decision.startsWith("ACCEPT", ignoreCase = true) ||
            it.decision.contains("SUCCESS", ignoreCase = true)
    }
    HistoryFilterChip.REJECTED -> list.filter {
        val d = it.decision.trim()
        d.equals("REJECTED", ignoreCase = true) ||
            d.equals("RAPIDO REJECTED", ignoreCase = true) ||
            d.equals("MANUAL REJECTED", ignoreCase = true)
    }
    HistoryFilterChip.IGNORED -> list.filter {
        val d = it.decision.trim()
        d.startsWith("IGNORE", ignoreCase = true) ||
            d.equals("AREA_FILTERED", ignoreCase = true) ||
            d.equals("AREA FILTERED", ignoreCase = true) ||
            d.equals("FILTERED", ignoreCase = true) ||
            d.contains("FILTER", ignoreCase = true) ||
            d.contains("FAIL", ignoreCase = true)
    }
    HistoryFilterChip.RAPIDO -> list.filter { it.platform.equals("RAPIDO", ignoreCase = true) }
    HistoryFilterChip.UBER -> list.filter { it.platform.equals("UBER", ignoreCase = true) }
    HistoryFilterChip.OLA -> list.filter { it.platform.equals("OLA", ignoreCase = true) }
}

private fun buildCustomerTodaySummary(records: List<RideHistoryEntity>): WeeklySummaryData {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val today = records.filter { it.timestamp >= cal.timeInMillis }
    val accepted = today.filter {
        it.decision.startsWith("ACCEPT", ignoreCase = true) ||
            it.decision.contains("SUCCESS", ignoreCase = true)
    }
    val rejected = today.count {
        val d = it.decision.trim()
        d.equals("REJECTED", ignoreCase = true) ||
            d.equals("RAPIDO REJECTED", ignoreCase = true) ||
            d.equals("MANUAL REJECTED", ignoreCase = true)
    }
    val areaFiltered = today.count {
        it.decision.equals("AREA_FILTERED", ignoreCase = true) ||
            it.decisionReason.contains("NO GO", ignoreCase = true) ||
            it.decisionReason.contains("does not match any enabled GO TO area", ignoreCase = true)
    }
    val missed = today.count {
        val d = it.decision.trim()
        d.equals("ACCEPT DECISION", ignoreCase = true) ||
            d.equals("ACCEPT_FAILED", ignoreCase = true) ||
            d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
            d.contains("TAKEN BY ANOTHER", ignoreCase = true)
    }
    val ignored = today.count {
        val d = it.decision.trim()
        !(
            d.equals("ACCEPT DECISION", ignoreCase = true) ||
                d.equals("ACCEPT_FAILED", ignoreCase = true) ||
                d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
                d.contains("TAKEN BY ANOTHER", ignoreCase = true)
        ) && (
            d.startsWith("IGNORE", ignoreCase = true) ||
                d.equals("AREA_FILTERED", ignoreCase = true) ||
                d.equals("AREA FILTERED", ignoreCase = true) ||
                d.equals("FILTERED", ignoreCase = true) ||
                d.contains("FILTER", ignoreCase = true) ||
                d.contains("FAIL", ignoreCase = true)
        )
    }
    val total = today.size
    return WeeklySummaryData(
        ridesDetected = total,
        accepted = accepted.size,
        rejected = rejected,
        ignored = ignored,
        areaFiltered = areaFiltered,
        missed = missed,
        acceptanceRatePercent = if (total > 0) accepted.size.toFloat() * 100f / total else 0f,
        totalAcceptedFareRupees = accepted.sumOf { it.fare.toDouble() }.toFloat()
    )
}


private fun buildCustomerDashboardStats(records: List<RideHistoryEntity>): RideDashboardStats {
    fun stats(list: List<RideHistoryEntity>): RidePeriodStats {
        if (list.isEmpty()) return RidePeriodStats()
        val accepted = list.filter {
            it.decision.startsWith("ACCEPT", ignoreCase = true) ||
                it.decision.contains("SUCCESS", ignoreCase = true)
        }
        val rejected = list.count {
            val d = it.decision.trim()
            d.equals("REJECTED", ignoreCase = true) ||
                d.equals("RAPIDO REJECTED", ignoreCase = true) ||
                d.equals("MANUAL REJECTED", ignoreCase = true)
        }
        val areaFiltered = list.count {
            it.decision.equals("AREA_FILTERED", ignoreCase = true) ||
                it.decisionReason.contains("NO GO", ignoreCase = true) ||
                it.decisionReason.contains("does not match any enabled GO TO area", ignoreCase = true)
        }
        val missed = list.count {
            val d = it.decision.trim()
            d.equals("ACCEPT DECISION", ignoreCase = true) ||
                d.equals("ACCEPT_FAILED", ignoreCase = true) ||
                d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
                d.contains("TAKEN BY ANOTHER", ignoreCase = true)
        }
        val ignored = list.count {
            val d = it.decision.trim()
            !(
                d.equals("ACCEPT DECISION", ignoreCase = true) ||
                    d.equals("ACCEPT_FAILED", ignoreCase = true) ||
                    d.equals("TAKEN_BY_ANOTHER", ignoreCase = true) ||
                    d.contains("TAKEN BY ANOTHER", ignoreCase = true)
            ) && (
                d.startsWith("IGNORE", ignoreCase = true) ||
                    d.equals("AREA_FILTERED", ignoreCase = true) ||
                    d.equals("AREA FILTERED", ignoreCase = true) ||
                    d.equals("FILTERED", ignoreCase = true) ||
                    d.contains("FILTER", ignoreCase = true) ||
                    d.contains("FAIL", ignoreCase = true)
            )
        }
        val total = list.size
        return RidePeriodStats(
            ridesDetected = total,
            accepted = accepted.size,
            rejected = rejected,
            ignored = ignored,
            areaFiltered = areaFiltered,
            missed = missed,
            allOrders = total,
            acceptanceRatePercent = if (total > 0) accepted.size.toFloat() * 100f / total else 0f,
            totalAcceptedFareRupees = accepted.sumOf { it.fare.toDouble() }.toFloat()
        )
    }

    val now = System.currentTimeMillis()
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val startOfWeek = now - 7L * 24 * 60 * 60 * 1000

    val realRecords = records.filterNot {
        it.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)
    }
    return RideDashboardStats(
        todayStats = stats(realRecords.filter { it.timestamp >= startOfToday }),
        weekStats = stats(realRecords.filter { it.timestamp >= startOfWeek }),
        totalHistoryCount = realRecords.size
    )
}
