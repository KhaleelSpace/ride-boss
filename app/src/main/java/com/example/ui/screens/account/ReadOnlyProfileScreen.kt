package com.example.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.UserProfile
import com.example.ui.theme.ForestSubtle
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageMuted
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600

@Composable
fun ReadOnlyProfileScreen(
    user: UserProfile?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAdmin = user != null && !user.adminRole.isNullOrBlank()
    val displayName = when {
        user == null -> "Driver"
        isAdmin -> "Ride Boss Admin"
        else -> user.displayName.ifBlank { "Driver" }
    }
    val email = when {
        user == null -> "Not available"
        isAdmin -> "ridebossofficial@gmail.com"
        else -> user.email
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("read_only_profile_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = "My Profile",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isAdmin) "Ride Boss Admin details" else "Read-only driver details",
                    fontSize = 13.sp,
                    color = Slate600
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = PrimaryForest)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(ForestSubtle),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = displayName.take(1).uppercase(),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF00210A)
                    )
                }

                Text(
                    text = displayName,
                    modifier = Modifier.padding(top = 12.dp),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = email,
                    fontSize = 13.sp,
                    color = ForestSubtle
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Badge,
                        contentDescription = null,
                        tint = PrimaryForest,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Profile Information",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                }

                Spacer(modifier = Modifier.size(8.dp))

                if (isAdmin) {
                    ReadOnlyProfileRow("Admin Name", displayName, Icons.Default.Person)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Email ID", email, Icons.Default.Email)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Google Sign-In", "Connected", Icons.Default.Lock)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Role", "Super Admin", Icons.Default.Badge)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Access", "Full Access • No Expiry", Icons.Default.Lock)
                } else {
                    ReadOnlyProfileRow("Driver Name", displayName, Icons.Default.Person)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Email ID", email, Icons.Default.Email)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Google Sign-In", "Connected", Icons.Default.Lock)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Mobile / Phone Number", user?.mobileNumber?.ifBlank { "Not provided" } ?: "Not provided", Icons.Default.Phone)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("State / Region", user?.state?.ifBlank { "Not provided" } ?: "Not provided", Icons.Default.LocationOn)
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow("Vehicle Type", user?.vehicleType?.displayName ?: "Not provided", Icons.Default.DirectionsCar)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = NaturalSageMuted)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = PrimaryForest,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isAdmin) "Admin profile is read-only" else "Profile is read-only",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = if (isAdmin) {
                            "Admin identity is managed securely and does not require driver mobile, state, or vehicle details."
                        } else {
                            "Your saved driver details cannot be edited from the app."
                        },
                        fontSize = 12.sp,
                        color = Slate500
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyProfileRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PrimaryForest,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = Slate600
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = NaturalTextPrimary
            )
        }
    }
}
