package com.example.ui.screens.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.BuildConfig
import com.example.model.MembershipPlan
import com.example.model.AREAS_VALIDATION_NOTICE_MS
import com.example.model.isAreasValidationNotice
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.RideFilterFamilyMode
import com.example.model.DynamicFilterRule
import com.example.rules.AccessManager
import com.example.repository.UserDataSyncRepository
import com.example.ui.navigation.BottomTab
import com.example.ui.screens.areas.AreasScreen
import com.example.ui.screens.filters.RideFiltersScreen
import com.example.ui.screens.history.RideHistoryScreen
import com.example.ui.screens.diagnostics.DriverDiagnosticsScreen
import com.example.ui.screens.collector.AreaCollectorScreen
import com.example.ui.screens.insights.DriverInsightsScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.home.resolveRideBossUpdateUrl
import com.example.ui.screens.home.shouldShowOptionalRideBossUpdatePrompt
import com.example.ui.screens.home.UpdateRequiredScreen
import com.example.ui.screens.more.MoreScreen
import com.example.ui.theme.*
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

private const val RIDE_BOSS_UPDATE_NOTICE_PREFERENCES = "ride_boss_update_notice"
private const val RIDE_BOSS_UPDATE_NOTICE_DISMISSED_VERSION = "dismissed_version_code"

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
    onNavigateToAdminSettings: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToTutorial: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    themeMode: String = "SYSTEM",
    onThemeModeChanged: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTabName by rememberSaveable { mutableStateOf(BottomTab.HOME.name) }
    var tabHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var showDriverInsights by rememberSaveable { mutableStateOf(false) }
    var showDriverDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showAreaCollector by rememberSaveable { mutableStateOf(false) }

    val selectedTab = BottomTab.entries.firstOrNull { it.name == selectedTabName } ?: BottomTab.HOME

    fun navigateToTab(tab: BottomTab) {
        if (tab == selectedTab) return
        tabHistory = ArrayList(tabHistory).apply { add(selectedTab.name) }
        selectedTabName = tab.name
    }

    BackHandler(enabled = selectedTab != BottomTab.HOME || tabHistory.isNotEmpty() || showDriverInsights || showDriverDiagnostics || showAreaCollector) {
        if (selectedTab == BottomTab.MORE && showAreaCollector) {
            showAreaCollector = false
        } else if (selectedTab == BottomTab.MORE && showDriverInsights) {
            showDriverInsights = false
        } else if (selectedTab == BottomTab.MORE && showDriverDiagnostics) {
            showDriverDiagnostics = false
        } else if (tabHistory.isNotEmpty()) {
            val previousTabName = tabHistory.last()
            tabHistory = ArrayList(tabHistory.dropLast(1))
            selectedTabName = previousTabName
        } else if (selectedTab != BottomTab.HOME) {
            selectedTabName = BottomTab.HOME.name
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab != BottomTab.MORE) {
            showDriverInsights = false
            showDriverDiagnostics = false
            showAreaCollector = false
        }
    }

    val user by appViewModel.currentUser.collectAsState()
    val plans by appViewModel.membershipPlans.collectAsState()
    val isRunning by appViewModel.isRideBossRunning.collectAsState()
    val runtimeHealth by appViewModel.runtimeHealth.collectAsState()
    val appConfig by appViewModel.appConfig.collectAsState()
    val userDataConflict by appViewModel.userDataConflictState.collectAsState()
    val hasSavedLocalBackup by appViewModel.hasSavedLocalDataBackup.collectAsState()
    var confirmKeepDeviceVersion by remember { mutableStateOf(false) }

    val filterConfig by filtersViewModel.filterConfig.collectAsState()
    val dashboardStats by appViewModel.dashboardStats.collectAsState()

    val goToGroups by areasViewModel.goToGroups.collectAsState()
    val noGoAreas by areasViewModel.noGoAreas.collectAsState()

    val weeklySummary by historyViewModel.weeklySummary.collectAsState()
    val historyList by historyViewModel.filteredHistory.collectAsState()
    val allHistory by historyViewModel.allHistory.collectAsState()
    val selectedChip by historyViewModel.selectedChip.collectAsState()

    val currentUser = user
    val isPremiumAllowed = currentUser?.let { AccessManager.isPremiumAccessAllowed(it) } == true
    val isAdminAccount = currentUser?.isAdminAccount() == true
    val forceUpdateRequired = currentUser != null &&
        !isAdminAccount &&
        !appConfig.versionPolicy.allowsInstalledVersion(BuildConfig.VERSION_CODE)

    val updateNoticePreferences = remember(context) {
        context.getSharedPreferences(RIDE_BOSS_UPDATE_NOTICE_PREFERENCES, Context.MODE_PRIVATE)
    }
    var dismissedUpdateVersionCode by remember {
        mutableIntStateOf(
            updateNoticePreferences.getInt(RIDE_BOSS_UPDATE_NOTICE_DISMISSED_VERSION, 0)
        )
    }
    var showOptionalUpdatePrompt by rememberSaveable { mutableStateOf(false) }
    val latestUpdateVersionCode = appConfig.versionPolicy.latestVersionCode

    LaunchedEffect(latestUpdateVersionCode, forceUpdateRequired, dismissedUpdateVersionCode) {
        showOptionalUpdatePrompt = shouldShowOptionalRideBossUpdatePrompt(
            installedVersionCode = BuildConfig.VERSION_CODE,
            latestVersionCode = latestUpdateVersionCode,
            lastDismissedVersionCode = dismissedUpdateVersionCode,
            forceUpdateRequired = forceUpdateRequired
        )
    }

    val dismissOptionalUpdatePrompt = {
        updateNoticePreferences.edit()
            .putInt(RIDE_BOSS_UPDATE_NOTICE_DISMISSED_VERSION, latestUpdateVersionCode)
            .apply()
        dismissedUpdateVersionCode = latestUpdateVersionCode
        showOptionalUpdatePrompt = false
    }
    val keepManualSyncConflict = UserDataSyncRepository.requiresManualConflictResolution(
        currentUser?.email,
        currentUser?.adminRole
    )

    val actionSnackbarHost = remember { SnackbarHostState() }
    var noticeCounter by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<Pair<Int, String>?>(null) }
    LaunchedEffect(filtersViewModel, areasViewModel) {
        launch {
            filtersViewModel.uiToastEvent.collect { message ->
                noticeCounter += 1
                notice = noticeCounter to message
            }
        }
        launch {
            areasViewModel.uiToastEvent.collect { message ->
                noticeCounter += 1
                notice = noticeCounter to message
            }
        }
    }
    LaunchedEffect(notice) {
        val shown = notice
        if (shown != null) {
            delay(
            when {
                isAreasValidationNotice(shown.second) -> AREAS_VALIDATION_NOTICE_MS
                shown.second.startsWith("Time-Based Filters", ignoreCase = true) -> 3_000L
                else -> 1_800L
            }
        )
            if (notice == shown) notice = null
        }
    }

    // Reset to Home if current screen is locked due to membership expiry or revocation
    LaunchedEffect(isPremiumAllowed) {
        if (!isPremiumAllowed && (selectedTab == BottomTab.FILTERS || selectedTab == BottomTab.AREAS || selectedTab == BottomTab.HISTORY)) {
            selectedTabName = BottomTab.HOME.name
            tabHistory = arrayListOf()
        }
    }

    if (forceUpdateRequired) {
        UpdateRequiredScreen(
            installedVersionCode = BuildConfig.VERSION_CODE,
            requiredVersionCode = appConfig.versionPolicy.minSupportedVersion,
            message = appConfig.versionPolicy.updateMessage,
            onUpdate = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(resolveRideBossUpdateUrl(appConfig.versionPolicy.updateUrl))))
                }.onFailure {
                    Toast.makeText(context, "Could not open the Ride Boss update link.", Toast.LENGTH_LONG).show()
                }
            },
            modifier = modifier
        )
    } else {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("main_screen"),
        // Main page backgrounds are drawn by each screen so the scenic backdrop
        // remains visible between cards instead of being covered by Scaffold.
        containerColor = Color.Transparent,
        snackbarHost = {
            Column {
                SnackbarHost(hostState = actionSnackbarHost)
                notice?.let { (_, message) ->
                    Snackbar(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(message)
                    }
                }

            }
        },
        bottomBar = {
            NavigationBar(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(26.dp)),
                containerColor = rideBossSoftSurface(
                    Color(0xFFF9FCFA),
                    Color(0xFF17232B)
                ),
                tonalElevation = 8.dp
            ) {
                BottomTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val isLocked = !isPremiumAllowed && (tab == BottomTab.FILTERS || tab == BottomTab.AREAS || tab == BottomTab.HISTORY)

                    // Option C: locally bundled detailed vectors, with the existing
                    // selection, membership locks, labels and navigation behavior.
                    val (iconRes, label) = when (tab) {
                        BottomTab.HOME -> Pair(R.drawable.nav_premium_home, "Home")
                        BottomTab.FILTERS -> Pair(R.drawable.nav_premium_filters, "Filters")
                        BottomTab.AREAS -> Pair(R.drawable.nav_premium_areas, "Areas")
                        BottomTab.HISTORY -> Pair(R.drawable.nav_premium_history, "History")
                        BottomTab.MORE -> Pair(R.drawable.nav_premium_more, "More")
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
                                    painter = painterResource(id = iconRes),
                                    contentDescription = label,
                                    // Preserve the layered colors of all five premium vectors
                                    // even when a tab is not selected. A grey tint flattens
                                    // each detailed icon into a faint single-color silhouette.
                                    // The selection pill and text still distinguish the active tab.
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(28.dp)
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
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = rideBossSoftSurface(Color(0xFFD7EBDD), Color(0xFF254834)),
                            unselectedIconColor = if (isLocked) Slate400 else MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = if (isLocked) Slate500 else MaterialTheme.colorScheme.onSurfaceVariant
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
                        onSetAdminFlexEnabled = { enabled ->
                            filtersViewModel.setDirectToggle(DirectFilterToggle.ADMIN_FLEX, enabled)
                        },
                        onSaveAdminFlex = filtersViewModel::saveAdminFlexCriteria,
                        onSetPickupGuardEnabled = { enabled ->
                            filtersViewModel.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, enabled)
                        },
                        onSavePickupGuardMax = { raw ->
                            filtersViewModel.setDirectNumeric(DirectNumericField.PICKUP_GUARD_MAX, raw)
                        },
                        onSetAdminPickupRejectEnabled = { enabled ->
                            filtersViewModel.setDirectToggle(DirectFilterToggle.ADMIN_PICKUP_REJECT, enabled)
                        },
                        onSaveAdminPickupBlockedLocations = filtersViewModel::saveAdminPickupBlockedLocations,
                        onSaveTimeBasedFilters = filtersViewModel::saveTimeBasedFilters,
                        onSetTimeBasedFiltersMasterEnabled = filtersViewModel::setTimeBasedFiltersMasterEnabled,
                        onActivateStandardFilterFamily = filtersViewModel::activateStandardFilterFamily,
                        onActivateTimeBasedFilterFamily = filtersViewModel::activateTimeBasedFilterFamily,
                        plans = plans,
                        isRideBossRunning = runtimeHealth == com.example.service.RuntimeHealth.HEALTHY,
                        filterConfig = filterConfig,
                        onSetToggle = filtersViewModel::setDirectToggle,
                        onCommitNumber = filtersViewModel::setDirectNumeric,
                        onPersistDynamic = filtersViewModel::setDirectDynamicRules,
                        onValidationError = filtersViewModel::reportValidationError,
                        actionSnackbarHost = actionSnackbarHost,
                        runtimeHealth = runtimeHealth,
                        requestedRunning = isRunning,
                        themeMode = themeMode,
                        onThemeModeChanged = onThemeModeChanged,
                        isEngineEnabled = appConfig.engineEnabled,
                        updateAvailable = appConfig.versionPolicy.isUpdateAvailable(BuildConfig.VERSION_CODE),
                        updateUrl = appConfig.versionPolicy.updateUrl,
                        dashboardStats = dashboardStats,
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
                        onNavigateToHistory = {
                            if (isPremiumAllowed) {
                                navigateToTab(BottomTab.HISTORY)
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
                    RideFiltersScreen(
                        config = filterConfig,
                        onSetToggle = filtersViewModel::setDirectToggle,
                        onCommitNumber = filtersViewModel::setDirectNumeric,
                        onPersistDynamic = filtersViewModel::setDirectDynamicRules,
                        onValidationError = filtersViewModel::reportValidationError,
                        actionSnackbarHost = actionSnackbarHost,
                        goToGroups = goToGroups,
                        noGoAreas = noGoAreas,
                        timeBasedModeActive = filterConfig.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED,
                        onActivateStandardFilterFamily = filtersViewModel::activateStandardFilterFamily
                    )
                }

                BottomTab.AREAS -> {
                    AreasScreen(
                        goToGroups = goToGroups,
                        noGoAreas = noGoAreas,
                        filterConfig = filterConfig,
                        onCreateGoToGroup = { name, areas, maxP, maxD, minF, maxF, oMaxP, oMaxD, oMinF, oMaxF ->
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
                        },
                        onUpdateGoToGroup = { group -> areasViewModel.updateGoToGroup(group) },
                        onDeleteGoToGroup = { id -> areasViewModel.deleteGoToGroup(id) },
                        onToggleGoToGroup = { id, enabled -> areasViewModel.toggleGoToGroup(id, enabled) },
                        onReorderGoToGroups = { orderedIds -> areasViewModel.reorderGoToGroups(orderedIds) },
                        onCreateNoGoGroup = { name, areas, action -> areasViewModel.createNoGoGroup(name, areas, action) },
                        onUpdateNoGoGroup = { group -> areasViewModel.updateNoGoGroup(group) },
                        onDeleteNoGoGroup = { id -> areasViewModel.deleteNoGoGroup(id) },
                        onToggleNoGoGroup = { id, enabled -> areasViewModel.toggleNoGoGroup(id, enabled) },
                        onReorderNoGoGroups = { orderedIds -> areasViewModel.reorderNoGoGroups(orderedIds) },
                        onToggleGoToMaster = areasViewModel::toggleAllGoToGroups,
                        onToggleNoGoMaster = areasViewModel::toggleAllNoGoGroups,
                        onCopyGroupToOpposite = areasViewModel::copyGroupToOpposite,
                        onRemoveRepeatedSubArea = areasViewModel::removeRepeatedSubArea,
                        onValidationError = filtersViewModel::reportValidationError
                    )
                }

                BottomTab.HISTORY -> {
                    RideHistoryScreen(
                        weeklySummary = weeklySummary,
                        historyList = historyList,
                        selectedChip = selectedChip,
                        onSelectChip = { historyViewModel.selectFilterChip(it) },
                        onClearHistory = { historyViewModel.clearHistory(context) },
                        allHistory = allHistory,
                        onDeleteAcceptedRecord = { recordId ->
                            historyViewModel.deleteAcceptedHistoryRecord(recordId, context)
                        }
                    )
                }

                BottomTab.MORE -> {
                    if (showAreaCollector) {
                        AreaCollectorScreen(onBack = { showAreaCollector = false })
                    } else if (showDriverInsights) {
                        DriverInsightsScreen(
                            historyList = allHistory,
                            onBack = { showDriverInsights = false }
                        )
                    } else if (showDriverDiagnostics) {
                        DriverDiagnosticsScreen(
                            runtimeHealth = runtimeHealth,
                            requestedRunning = isRunning,
                            engineEnabled = appConfig.engineEnabled,
                            onBack = { showDriverDiagnostics = false }
                        )
                    } else {
                        MoreScreen(
                            onNavigateToMembership = onNavigateToMembership,
                            onNavigateToPaymentHistory = onNavigateToPaymentHistory,
                            onNavigateToAccount = onNavigateToAccount,
                            onNavigateToSettings = onNavigateToSettings,
                            onNavigateToAdminSettings = onNavigateToAdminSettings,
                            isAdmin = currentUser?.isAdminAccount() == true,
                            hasSavedLocalBackup = hasSavedLocalBackup,
                            onRestoreSavedLocalBackup = appViewModel::restoreSavedUserDataSnapshot,
                            onNavigateToContact = onNavigateToContact,
                            onNavigateToTutorial = onNavigateToTutorial,
                            onNavigateToInsights = {
                                showDriverDiagnostics = false
                                showDriverInsights = true
                            },
                            onNavigateToDiagnostics = {
                                showDriverInsights = false
                                showAreaCollector = false
                                showDriverDiagnostics = true
                            },
                            onNavigateToAreaCollector = {
                                showDriverInsights = false
                                showDriverDiagnostics = false
                                showAreaCollector = true
                            },
                            onNavigateToNativeInfo = onNavigateToNativeInfo
                        )
                    }
                }
            }
        }

        // Keep the destructive, full-snapshot choice visible only to Admin/Super Admin
        // and the two approved Phase 1 pilot accounts. Other customers auto-sync the website
        // snapshot after the device snapshot has been safely archived by the repository.
        if (keepManualSyncConflict) {
            userDataConflict?.let { conflict ->
                val localBelongsToAnotherAccount =
                    conflict.localOwnerUserId != null &&
                        conflict.localOwnerUserId != conflict.userId
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Settings changed on both devices") },
                    text = {
                        Text(
                            if (localBelongsToAnotherAccount) {
                                "This phone still has settings owned by another Ride Boss account. " +
                                    "They will not be uploaded to this account. Choose the website version only if you want to switch this phone to the current account; the previous account's local copy is archived first."
                            } else {
                                "Your website and this device have different saved versions. " +
                                    "Choose which complete snapshot to keep; neither version will be merged automatically."
                            }
                        )
                    },
                    confirmButton = {
                        Column(horizontalAlignment = Alignment.End) {
                            if (conflict.hasSavedLocalArchive) {
                                TextButton(onClick = appViewModel::restoreSavedUserDataSnapshot) {
                                    Text("Restore Archived Copy")
                                }
                            }
                            TextButton(
                                enabled = !localBelongsToAnotherAccount,
                                onClick = { confirmKeepDeviceVersion = true }
                            ) {
                                Text("Keep This Device Version")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = appViewModel::useWebsiteDataVersion) {
                            Text("Use Website Version")
                        }
                    }
                )
            }
        }

        if (keepManualSyncConflict && confirmKeepDeviceVersion) {
            AlertDialog(
                onDismissRequest = { confirmKeepDeviceVersion = false },
                title = { Text("Replace the website version?") },
                text = {
                    Text(
                        "This uploads the complete current device snapshot against the latest website revision. " +
                            "If the website changes again, you will be asked to resolve the conflict again."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmKeepDeviceVersion = false
                            appViewModel.keepDeviceDataVersionConfirmed()
                        }
                    ) {
                        Text("Confirm Upload")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmKeepDeviceVersion = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showOptionalUpdatePrompt && !forceUpdateRequired) {
            AlertDialog(
                modifier = Modifier.testTag("optional_update_dialog"),
                onDismissRequest = dismissOptionalUpdatePrompt,
                title = {
                    Text(
                        "Ride Boss Update Available",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        "A newer Ride Boss release (build $latestUpdateVersionCode) is available. " +
                            "Tap UPDATE NOW to open the official Telegram release post, download the APK, " +
                            "then open it and tap Install. Keep your existing Ride Boss app installed; " +
                            "do not uninstall it or clear its data."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dismissOptionalUpdatePrompt()
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(resolveRideBossUpdateUrl(appConfig.versionPolicy.updateUrl))
                                    )
                                )
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    "Could not open the Ride Boss update link.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    ) {
                        Text("UPDATE NOW")
                    }
                },
                dismissButton = {
                    TextButton(onClick = dismissOptionalUpdatePrompt) {
                        Text("LATER")
                    }
                }
            )
        }
    }
    }
}
