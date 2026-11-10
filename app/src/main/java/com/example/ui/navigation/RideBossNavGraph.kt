package com.example.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.model.PaymentState
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.repository.AuthState
import com.example.ui.screens.account.AccountScreen
import com.example.ui.screens.account.ReadOnlyProfileScreen
import com.example.ui.screens.contact.ContactScreen
import com.example.ui.screens.main.MainScreen
import com.example.ui.screens.membership.MembershipScreen
import com.example.ui.screens.nativeinfo.NativeArchitectureScreen
import com.example.ui.screens.payment.PaymentFailedScreen
import com.example.ui.screens.payment.PaymentHistoryScreen
import com.example.ui.screens.payment.PaymentPendingScreen
import com.example.ui.screens.payment.PaymentProcessingScreen
import com.example.ui.screens.payment.PaymentScreen
import com.example.ui.screens.payment.PaymentSuccessScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.settings.AdminSettingsScreen
import com.example.ui.screens.simulator.MockOrderSimulatorScreen
import com.example.ui.screens.splash.SplashScreen
import com.example.ui.screens.tutorial.TutorialScreen
import com.example.ui.screens.welcome.WelcomeScreen
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun RideBossNavGraph(
    appViewModel: RideBossViewModel,
    filtersViewModel: FiltersViewModel,
    areasViewModel: AreasViewModel,
    historyViewModel: HistoryViewModel,
    themeMode: String = "SYSTEM",
    onThemeModeChanged: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val authState by appViewModel.authState.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var startupSessionRestorePending by remember { mutableStateOf(false) }
    val user by appViewModel.currentUser.collectAsState()
    val plans by appViewModel.membershipPlans.collectAsState()
    val selectedPlan by appViewModel.selectedPlanForPayment.collectAsState()
    val paymentState by appViewModel.paymentState.collectAsState()
    val currentTransaction by appViewModel.currentTransaction.collectAsState()
    val paymentHistory by appViewModel.paymentHistory.collectAsState()
    val freeTrialUiState by appViewModel.freeTrialUiState.collectAsState()
    val mockOrderSimulation by appViewModel.mockOrderSimulation.collectAsState()
    val isRideBossRunning by appViewModel.isRideBossRunning.collectAsState()
    val runtimeHealth by appViewModel.runtimeHealth.collectAsState()
    val pickupGuardConfig by filtersViewModel.filterConfig.collectAsState()
    val driverProfileSaveState by appViewModel.driverProfileSaveState.collectAsState()
    val signInUiState by appViewModel.signInUiState.collectAsState()

    // Retain legacy app-wide notices; filter/area confirmations belong to MainScreen's
    // in-app Scaffold Snackbar, not duplicate Android system Toasts.
    // Global Toast listener
    LaunchedEffect(Unit) {
        appViewModel.uiToastEvent.collectLatest { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    // If a slow first-launch session restore finishes after the splash timeout,
    // continue automatically from Welcome. Drivers must not have to close/reopen Ride Boss.
    LaunchedEffect(authState, currentRoute, startupSessionRestorePending) {
        val restoredUser = (authState as? AuthState.LoggedIn)?.user
        if (startupSessionRestorePending && restoredUser != null) {
            val destination = if (restoredUser.canEnterRideBossMain()) {
                Screen.Main.route
            } else {
                Screen.Account.route
            }
            val shouldContinue = when (currentRoute) {
                Screen.Welcome.route -> true
                // A cached incomplete profile may be stale. If the authoritative startup
                // refresh confirms it is complete, continue automatically to Main.
                Screen.Account.route -> destination == Screen.Main.route
                else -> false
            }
            if (shouldContinue) {
                startupSessionRestorePending = false
                navController.navigate(destination) {
                    popUpTo(currentRoute!!) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    // Payment state watcher to navigate between payment sub-screens
    LaunchedEffect(paymentState) {
        when (paymentState) {
            PaymentState.PAYMENT_PROCESSING -> navController.navigate(Screen.PaymentProcessing.route) { launchSingleTop = true }
            PaymentState.PAYMENT_SUCCESSFUL -> navController.navigate(Screen.PaymentSuccess.route) { launchSingleTop = true }
            PaymentState.PAYMENT_PENDING -> navController.navigate(Screen.PaymentPending.route) { launchSingleTop = true }
            PaymentState.PAYMENT_FAILED -> navController.navigate(Screen.PaymentFailed.route) { launchSingleTop = true }
            else -> {}
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        modifier = modifier
    ) {
        // Splash Screen. Keep the splash visible while an existing session is
        // being restored; do not mistake the initial SigningIn state for LoggedOut.
        composable(Screen.Splash.route) {
            var minimumSplashElapsed by remember { mutableStateOf(false) }
            SplashScreen(
                onSplashFinished = { minimumSplashElapsed = true }
            )
            LaunchedEffect(minimumSplashElapsed) {
                if (!minimumSplashElapsed) return@LaunchedEffect

                val resolved = withTimeoutOrNull(12_000L) {
                    appViewModel.authState.first { it !is AuthState.SigningIn }
                }
                val resolvedAuthState = resolved ?: appViewModel.authState.value
                val startupUser = (resolvedAuthState as? AuthState.LoggedIn)?.user
                    ?: appViewModel.currentUser.value

                // If a session token exists but restoration is still pending or had a
                // transient error, keep an automatic continuation armed. A late success
                // will navigate from Welcome without requiring an app restart.
                startupSessionRestorePending =
                    appViewModel.sessionManager.isLoggedIn() &&
                        (startupUser == null || startupUser.requiresDriverProfileCompletion())

                val destination = when {
                    startupUser == null -> Screen.Welcome.route
                    startupUser.canEnterRideBossMain() -> Screen.Main.route
                    else -> Screen.Account.route
                }
                navController.navigate(destination) {
                    popUpTo(Screen.Splash.route) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        // Welcome Screen (Public)
        composable(Screen.Welcome.route) {
            WelcomeScreen(
                plans = plans,
                isSigningIn = signInUiState.isSigningIn,
                signInErrorMessage = signInUiState.errorMessage,
                onContinueWithGoogle = {
                    startupSessionRestorePending = false
                    appViewModel.signInWithGoogle(context = context, onSuccess = { signedInUser ->
                        val destination = if (signedInUser.canEnterRideBossMain()) {
                            Screen.Main.route
                        } else {
                            Screen.Account.route
                        }
                        navController.navigate(destination) {
                            popUpTo(Screen.Welcome.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    })
                },
                onSelectPlanBeforeLogin = { plan ->
                    appViewModel.selectPlanForPayment(plan)
                },
                onContactClick = {
                    navController.navigate(Screen.Contact.route)
                }
            )
        }

        // Main Dashboard Screen
        composable(Screen.Main.route) {
            // Read the synchronously published repository snapshot as well as Compose state;
            // this prevents an older collected value from bouncing a just-completed driver back.
            val latestUser = appViewModel.currentUser.value ?: user
            val isProfileIncomplete = latestUser != null && latestUser.requiresDriverProfileCompletion()
            LaunchedEffect(isProfileIncomplete) {
                if (isProfileIncomplete) {
                    navController.navigate(Screen.Account.route) {
                        popUpTo(Screen.Main.route) { inclusive = true }
                    }
                }
            }

            if (!isProfileIncomplete) {
                MainScreen(
                    appViewModel = appViewModel,
                    filtersViewModel = filtersViewModel,
                    areasViewModel = areasViewModel,
                    historyViewModel = historyViewModel,
                    themeMode = themeMode,
                    onThemeModeChanged = onThemeModeChanged,
                    onNavigateToMembership = { navController.navigate(Screen.Membership.route) },
                    onNavigateToPayment = { plan ->
                        appViewModel.selectPlanForPayment(plan)
                        navController.navigate(Screen.Payment.route)
                    },
                    onNavigateToPaymentHistory = { navController.navigate(Screen.PaymentHistory.route) },
                    onNavigateToAccount = { navController.navigate(Screen.Profile.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateToAdminSettings = { if (latestUser?.isAdminAccount() == true) navController.navigate(Screen.AdminSettings.route) },
                    onNavigateToContact = { navController.navigate(Screen.Contact.route) },
                    onNavigateToTutorial = { navController.navigate(Screen.Tutorial.route) },
                    onNavigateToNativeInfo = { navController.navigate(Screen.NativeInfo.route) }
                )
            }
        }

        // Membership Plans & Status Screen
        composable(Screen.Membership.route) {
            MembershipScreen(
                user = user,
                plans = plans,
                freeTrialStatus = freeTrialUiState.status,
                freeTrialLoading = freeTrialUiState.isLoading,
                freeTrialStarting = freeTrialUiState.isStarting,
                freeTrialSyncedElapsedRealtime = freeTrialUiState.syncedElapsedRealtime,
                onRefreshFreeTrial = { appViewModel.refreshFreeTrialStatus() },
                onStartFreeTrial = { appViewModel.startFreeTrial() },
                onSelectPlan = { plan ->
                    appViewModel.selectPlanForPayment(plan)
                    navController.navigate(Screen.Payment.route)
                },
                onBack = { navController.popBackStack() }
            )
        }

        // Payment Order Checkout Screen
        composable(Screen.Payment.route) {
            PaymentScreen(
                plan = selectedPlan,
                transaction = currentTransaction,
                onEnsureOrderCreated = { plan ->
                    appViewModel.ensurePaymentOrderCreated(plan)
                },
                onSubmitUtr = { utr ->
                    appViewModel.submitUtr(utr)
                },
                onGenerateNewQr = { plan ->
                    appViewModel.generateNewPaymentQr(plan)
                },
                onMarkExpired = { orderId ->
                    appViewModel.markPaymentExpired(orderId)
                },
                onBack = { navController.popBackStack() }
            )
        }

        // Payment Processing Screen
        composable(Screen.PaymentProcessing.route) {
            PaymentProcessingScreen(
                onVerifyPayment = {
                    appViewModel.verifyCurrentPayment()
                }
            )
        }

        // Payment Success Screen
        composable(Screen.PaymentSuccess.route) {
            PaymentSuccessScreen(
                user = user,
                transaction = currentTransaction,
                onContinue = {
                    appViewModel.resetPayment()
                    navController.navigate(Screen.Main.route) {
                        popUpTo(Screen.Main.route) { inclusive = true }
                    }
                }
            )
        }

        // Payment Pending Screen
        composable(Screen.PaymentPending.route) {
            PaymentPendingScreen(
                onCheckStatus = {
                    appViewModel.verifyCurrentPayment()
                },
                onContactSupport = {
                    navController.navigate(Screen.Contact.route)
                }
            )
        }

        // Payment Failed Screen
        composable(Screen.PaymentFailed.route) {
            PaymentFailedScreen(
                onTryAgain = {
                    selectedPlan?.let { appViewModel.initiatePayment(it) }
                },
                onViewPlans = {
                    appViewModel.resetPayment()
                    navController.navigate(Screen.Membership.route) {
                        popUpTo(Screen.Main.route)
                    }
                },
                onContactSupport = {
                    navController.navigate(Screen.Contact.route)
                }
            )
        }

        // Payment History Screen
        composable(Screen.PaymentHistory.route) {
            PaymentHistoryScreen(
                payments = paymentHistory,
                onBack = { navController.popBackStack() }
            )
        }

        // Account Screen
        composable(Screen.Account.route) {
            AccountScreen(
                user = user,
                onRetryProfile = { appViewModel.retryAuthenticatedSession() },
                isSavingProfile = driverProfileSaveState.isSaving,
                profileSaveError = driverProfileSaveState.errorMessage,
                onSignOut = {
                    if (user?.isAdminTestDevice == true) {
                        appViewModel.switchGoogleAccount(context) {
                            navController.navigate(Screen.Welcome.route) {
                                popUpTo(Screen.Main.route) { inclusive = true }
                            }
                        }
                    } else {
                        appViewModel.signOut()
                        navController.navigate(Screen.Welcome.route) {
                            popUpTo(Screen.Main.route) { inclusive = true }
                        }
                    }
                },
                onUpdateDriverPreferences = { vehicleType, platforms ->
                    appViewModel.updateDriverPreferences(vehicleType, platforms)
                },
                onSaveProfile = { name, mobile, vehicleType, state ->
                    startupSessionRestorePending = false
                    appViewModel.updateDriverProfile(
                        name = name,
                        mobileNumber = mobile,
                        vehicleType = vehicleType,
                        state = state,
                        onSuccess = { savedProfile ->
                            if (savedProfile.canEnterRideBossMain()) {
                                navController.navigate(Screen.Main.route) {
                                    popUpTo(Screen.Account.route) { inclusive = true }
                                    launchSingleTop = true
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "Your driver profile is still incomplete. Please review the required fields.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                },
                onSetAccountStateForTesting = { status ->
                    appViewModel.setAccountStateForTesting(status)
                },
                onBack = {
                    if (user?.canEnterRideBossMain() == true) {
                        navController.popBackStack()
                    } else {
                        Toast.makeText(context, "Please complete your driver profile to continue", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        // My Profile Screen
        composable(Screen.Profile.route) {
            ReadOnlyProfileScreen(
                user = user,
                onSaveProfile = { name, state, vehicleType ->
                    appViewModel.updateDriverProfile(
                        name = name,
                        mobileNumber = null,
                        vehicleType = vehicleType,
                        state = state
                    )
                },
                onSignOut = {
                    appViewModel.signOut()
                    navController.navigate(Screen.Welcome.route) {
                        popUpTo(Screen.Main.route) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        // Settings Screen
        composable(Screen.Settings.route) {
            SettingsScreen(
                onRelaunchTutorial = {
                    navController.navigate(Screen.Tutorial.route)
                },
                onBack = { navController.popBackStack() },
                isAdmin = user?.isAdminAccount() == true,
                isAdminTestDevice = user?.isAdminTestDevice == true,
                onOpenMockOrderSimulator = {
                    navController.navigate(Screen.MockOrderSimulator.route)
                },
                onSwitchGoogleAccount = {
                    appViewModel.switchGoogleAccount(context) {
                        navController.navigate(Screen.Welcome.route) {
                            popUpTo(Screen.Main.route) { inclusive = true }
                        }
                    }
                },
                onSoundAlertsChanged = { enabled, onApplied ->
                    appViewModel.setSoundAlertsEnabled(enabled, onApplied)
                }
            )
        }

        // Admin-only destination. Never draw Admin controls for regular accounts.
        composable(Screen.AdminSettings.route) {
            val adminAuthorized = user?.isAdminAccount() == true
            LaunchedEffect(adminAuthorized) {
                if (!adminAuthorized) navController.popBackStack()
            }
            if (adminAuthorized) {
                AdminSettingsScreen(
                    isAdmin = true,
                    config = pickupGuardConfig,
                    onSetAdminFlexEnabled = { enabled ->
                        filtersViewModel.setDirectToggle(DirectFilterToggle.ADMIN_FLEX, enabled)
                    },
                    onSaveAdminFlex = { fare, pickup, drop ->
                        filtersViewModel.saveAdminFlexCriteria(fare, pickup, drop)
                    },
                    onSetPickupGuardEnabled = { enabled ->
                        filtersViewModel.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, enabled)
                    },
                    onSavePickupGuardMax = { raw ->
                        filtersViewModel.setDirectNumeric(DirectNumericField.PICKUP_GUARD_MAX, raw)
                    },
                    onSetAdminPickupRejectEnabled = { enabled ->
                        filtersViewModel.setDirectToggle(DirectFilterToggle.ADMIN_PICKUP_REJECT, enabled)
                    },
                    onSaveAdminPickupBlockedLocations = { raw ->
                        filtersViewModel.saveAdminPickupBlockedLocations(raw)
                    },
                    feedback = filtersViewModel.uiToastEvent,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable(Screen.MockOrderSimulator.route) {
            MockOrderSimulatorScreen(
                simulationResult = mockOrderSimulation,
                isRideBossRunning = isRideBossRunning,
                runtimeHealth = runtimeHealth,
                onSimulate = { platform, fare, pickupDistance, dropDistance, pickupArea, dropArea, isBundle ->
                    appViewModel.simulateMockOrder(
                        platform = platform,
                        fareInRupees = fare,
                        pickupDistanceKm = pickupDistance,
                        dropDistanceKm = dropDistance,
                        pickupArea = pickupArea,
                        dropArea = dropArea,
                        isBundleOrder = isBundle
                    )
                },
                onClear = { appViewModel.clearMockOrderSimulation() },
                onBack = {
                    appViewModel.clearMockOrderSimulation()
                    navController.popBackStack()
                }
            )
        }

        // Contact Us Screen
        composable(Screen.Contact.route) {
            ContactScreen(
                onBack = { navController.popBackStack() }
            )
        }

        // Driver Onboarding Tutorial Screen
        composable(Screen.Tutorial.route) {
            TutorialScreen(
                onFinishTutorial = {
                    appViewModel.setTutorialCompleted(true)
                    navController.popBackStack()
                }
            )
        }

        // Native Architecture Specs Screen
        composable(Screen.NativeInfo.route) {
            NativeArchitectureScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }

    // Handle Unauthorized Device State (One-device enforcement)
    if (authState is AuthState.DeviceUnauthorized) {
        val state = authState as AuthState.DeviceUnauthorized
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { appViewModel.signOut() },
            title = {
                androidx.compose.material3.Text(
                    text = "Device Not Authorized",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = com.example.ui.theme.CrimsonRed
                )
            },
            text = {
                androidx.compose.material3.Text(
                    text = state.message,
                    color = com.example.ui.theme.Slate700,
                    lineHeight = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp)
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        navController.navigate(Screen.Contact.route)
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.PrimaryForest)
                ) {
                    androidx.compose.material3.Text("Contact Support")
                }
            },
            dismissButton = {
                androidx.compose.material3.OutlinedButton(
                    onClick = { appViewModel.signOut() }
                ) {
                    androidx.compose.material3.Text("Sign Out")
                }
            }
        )
    }

    // Handle Account Locked / Disabled State
    if (authState is AuthState.AccountLocked) {
        val state = authState as AuthState.AccountLocked
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { appViewModel.signOut() },
            title = {
                androidx.compose.material3.Text(
                    text = "Account Locked",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = com.example.ui.theme.CrimsonRed
                )
            },
            text = {
                androidx.compose.material3.Text(
                    text = state.message,
                    color = com.example.ui.theme.Slate700
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        navController.navigate(Screen.Contact.route)
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.PrimaryForest)
                ) {
                    androidx.compose.material3.Text("Contact Support")
                }
            },
            dismissButton = {
                androidx.compose.material3.OutlinedButton(
                    onClick = { appViewModel.signOut() }
                ) {
                    androidx.compose.material3.Text("Sign Out")
                }
            }
        )
    }
}
