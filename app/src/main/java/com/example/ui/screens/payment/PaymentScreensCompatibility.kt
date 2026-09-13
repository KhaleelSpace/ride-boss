package com.example.ui.screens.payment

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun PaymentFailedScreen(
    onTryAgain: () -> Unit,
    onViewPlans: () -> Unit,
    onContactSupport: () -> Unit,
    modifier: Modifier = Modifier
) = PaymentFailedScreen(
    transaction = null,
    onTryAgain = onTryAgain,
    onViewPlans = onViewPlans,
    onContactSupport = onContactSupport,
    modifier = modifier
)
