package com.example.ui.navigation

sealed class Screen(val route: String) {
    data object Splash : Screen("splash")
    data object Welcome : Screen("welcome")
    data object Main : Screen("main")
    data object Membership : Screen("membership")
    data object Payment : Screen("payment")
    data object PaymentProcessing : Screen("payment_processing")
    data object PaymentSuccess : Screen("payment_success")
    data object PaymentPending : Screen("payment_pending")
    data object PaymentFailed : Screen("payment_failed")
    data object Account : Screen("account")
    data object Profile : Screen("profile")
    data object Settings : Screen("settings")
    data object AdminSettings : Screen("admin_settings")
    data object PaymentHistory : Screen("payment_history")
    data object Contact : Screen("contact")
    data object NativeInfo : Screen("native_info")
    data object Tutorial : Screen("tutorial")
    data object MockOrderSimulator : Screen("mock_order_simulator")
}

enum class BottomTab(val route: String, val title: String) {
    HOME("tab_home", "Home"),
    FILTERS("tab_filters", "Filters"),
    AREAS("tab_areas", "Areas"),
    HISTORY("tab_history", "History"),
    MORE("tab_more", "More")
}
