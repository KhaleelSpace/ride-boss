package com.example.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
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

    // Global Toast listener
    LaunchedEffect(Unit) {
        appViewModel.uiToastEvent.collectLatest { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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
        // Splash Screen
        composable(Screen.Splash.route) {
            SplashScreen(
                onSplashFinished = {
                    if (authState is AuthState.LoggedIn) {
                        val loggedInUser = (authState as AuthState.LoggedIn).user
                        if (loggedInUser.canEnterRideBossMain()) {
                            navController.navigate(Screen.Main.route) {
                                popUpTo(Screen.Splash.route) { inclusive = true }
                            }
                        } else {
                            navController.navigate(Screen.Account.route) {
                                popUpTo(Screen.Splash.route) { inclusive = true }
                            }
                        }
                    } else {
                        navController.navigate(Screen.Welcome.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    }
                }
            )
        }

        // Welcome Screen (Public)
        composable(Screen.Welcome.route) {
            WelcomeScreen(
                plans = plans,
                onContinueWithGoogle = {
                    appViewModel.signInWithGoogle(context = context, onSuccess = {
                        val currentUser = appViewModel.currentUser.value
                        if (currentUser != null && currentUser.canEnterRideBossMain()) {
                            navController.navigate(Screen.Main.route) {
                                popUpTo(Screen.Welcome.route) { inclusive = true }
                            }
                        } else {
                            navController.navigate(Screen.Account.route) {
                                popUpTo(Screen.Welcome.route) { inclusive = true }
                            }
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
            val isProfileIncomplete = user != null && user!!.requiresDriverProfileCompletion()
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
                    onNavigateToAdminSettings = { if (user?.isAdminAccount() == true) navController.navigate(Screen.AdminSettings.route) },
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
                    appViewModel.updateDriverProfile(
                        name = name,
                        mobileNumber = mobile,
                        vehicleType = vehicleType,
                        state = state,
                        onSuccess = {
                            navController.navigate(Screen.Main.route) {
                                popUpTo(Screen.Account.route) { inclusive = true }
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

        // Admin-only destination; regular customer accounts cannot open this screen.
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

    // A session takeover is a deliberate action, not a transient toast.
    // Cancel/dismiss leaves the previous device's session active.
    if (authState is AuthState.SessionTakeoverRequired) {
        val state = authState as AuthState.SessionTakeoverRequired
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { appViewModel.cancelSessionTakeover() },
            title = {
                androidx.compose.material3.Text(
                    text = "Ride Boss is active on another device",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = com.example.ui.theme.Slate900
                )
            },
            text = {
                androidx.compose.material3.Text(
                    text = state.message +
                        "\n\nContinue here moves the active Ride Boss session to this phone. Other phones will be signed out when they next connect. " +
                        "Their login and cached account details may be cleared, but saved areas, filters, ride history, app settings and Room data stay on those phones.",
                    color = com.example.ui.theme.Slate700,
                    lineHeight = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp)
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        appViewModel.confirmSessionTakeover {
                            val currentUser = appViewModel.currentUser.value
                            if (currentUser != null && currentUser.canEnterRideBossMain()) {
                                navController.navigate(Screen.Main.route) {
                                    popUpTo(Screen.Welcome.route) { inclusive = true }
                                }
                            } else {
                                navController.navigate(Screen.Account.route) {
                                    popUpTo(Screen.Welcome.route) { inclusive = true }
                                }
                            }
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = com.example.ui.theme.PrimaryForest
                    )
                ) {
                    androidx.compose.material3.Text("Continue here")
                }
            },
            dismissButton = {
                androidx.compose.material3.OutlinedButton(
                    onClick = { appViewModel.cancelSessionTakeover() }
                ) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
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
