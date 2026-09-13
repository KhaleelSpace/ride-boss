package com.example.ui.screens.payment

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp

@Composable
fun QrCodeImage(content: String, size: Dp) =
    com.example.ui.components.QrCodeImage(content = content, size = size)

@Composable
fun EmptyStateView(title: String, subtitle: String, icon: ImageVector, modifier: Modifier) =
    com.example.ui.components.EmptyStateView(
        modifier = modifier,
        icon = icon,
        title = title,
        subtitle = subtitle
    )
