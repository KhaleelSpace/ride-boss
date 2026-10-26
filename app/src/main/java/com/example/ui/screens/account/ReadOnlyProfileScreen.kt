package com.example.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.ElectricRickshaw
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadOnlyProfileScreen(
    user: UserProfile?,
    onSaveProfile: (String, String, VehicleType) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialName = user?.displayName?.ifBlank { "Driver" } ?: "Driver"
    val email = user?.email?.ifBlank { "Not available" } ?: "Not available"
    val mobile = user?.mobileNumber?.ifBlank { "Not provided" } ?: "Not provided"
    val initialState = user?.state?.ifBlank { "" } ?: ""
    val initialVehicleType = user?.vehicleType ?: VehicleType.AUTO_RICKSHAW

    var driverName by remember(user?.userId, user?.displayName) { mutableStateOf(initialName) }
    var selectedState by remember(user?.userId, user?.state) { mutableStateOf(initialState) }
    var selectedVehicleType by remember(user?.userId, user?.vehicleType) { mutableStateOf(initialVehicleType) }
    var stateDropdownExpanded by remember { mutableStateOf(false) }
    var confirmSignOut by remember(user?.userId) { mutableStateOf(false) }

    val indianStates = listOf(
        "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh",
        "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand",
        "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur",
        "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab",
        "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana", "Tripura",
        "Uttar Pradesh", "Uttarakhand", "West Bengal",
        "Andaman and Nicobar Islands", "Chandigarh",
        "Dadra and Nagar Haveli and Daman and Diu", "Delhi (NCT)",
        "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry"
    )

    val trimmedName = driverName.trim()
    val trimmedState = selectedState.trim()
    val hasChanges = trimmedName != initialName.trim() ||
        trimmedState != initialState.trim() ||
        selectedVehicleType != initialVehicleType
    val canSave = user != null && trimmedName.isNotBlank() && trimmedState.isNotBlank() && hasChanges

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("profile_screen"),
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
                    text = "Update your driver details",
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
                        text = trimmedName.ifBlank { "D" }.take(1).uppercase(),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF00210A)
                    )
                }

                Text(
                    text = trimmedName.ifBlank { "Driver" },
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

                Spacer(modifier = Modifier.size(12.dp))

                OutlinedTextField(
                    value = driverName,
                    onValueChange = { driverName = it },
                    label = { Text("Driver Name") },
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null, tint = PrimaryForest)
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_driver_name_input")
                )

                Spacer(modifier = Modifier.size(12.dp))

                ExposedDropdownMenuBox(
                    expanded = stateDropdownExpanded,
                    onExpandedChange = { stateDropdownExpanded = !stateDropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedState,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("State / Region") },
                        leadingIcon = {
                            Icon(Icons.Default.LocationOn, contentDescription = null, tint = PrimaryForest)
                        },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateDropdownExpanded)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("profile_state_input")
                    )

                    ExposedDropdownMenu(
                        expanded = stateDropdownExpanded,
                        onDismissRequest = { stateDropdownExpanded = false }
                    ) {
                        indianStates.forEach { stateName ->
                            DropdownMenuItem(
                                text = { Text(stateName) },
                                onClick = {
                                    selectedState = stateName
                                    stateDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.size(14.dp))

                Text(
                    text = "Vehicle Type",
                    fontSize = 12.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.size(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VehicleType.entries.forEach { vehicleType ->
                        val icon = when (vehicleType) {
                            VehicleType.AUTO_RICKSHAW -> Icons.Default.ElectricRickshaw
                            VehicleType.CAR -> Icons.Default.DirectionsCar
                            VehicleType.BIKE -> Icons.Default.TwoWheeler
                        }
                        FilterChip(
                            selected = selectedVehicleType == vehicleType,
                            onClick = { selectedVehicleType = vehicleType },
                            label = {
                                Text(
                                    text = vehicleType.displayName,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    softWrap = true
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestSubtle,
                                selectedLabelColor = PrimaryForestDark,
                                selectedLeadingIconColor = PrimaryForestDark
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.size(16.dp))
                HorizontalDivider(color = Slate200)

                ReadOnlyProfileRow("Email ID", email, Icons.Default.Email)
                HorizontalDivider(color = Slate200)
                ReadOnlyProfileRow("Google Sign-In", "Connected", Icons.Default.Lock)
                HorizontalDivider(color = Slate200)
                ReadOnlyProfileRow("Mobile / Phone Number", mobile, Icons.Default.Phone)

                Spacer(modifier = Modifier.size(16.dp))

                Button(
                    onClick = {
                        onSaveProfile(trimmedName, trimmedState, selectedVehicleType)
                    },
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_profile_changes_btn")
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Profile Changes", fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Membership",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = NaturalTextPrimary
                )
                Spacer(modifier = Modifier.size(8.dp))

                val planName = when {
                    user?.isAdminAccount() == true -> user.currentPlanName ?: "Ride Boss Admin"
                    user?.isLifetimeFree == true -> user.currentPlanName ?: "Free User"
                    else -> user?.currentPlanName ?: "No Active Plan"
                }

                ReadOnlyProfileRow("Current Plan", planName, Icons.Default.CardMembership)
                HorizontalDivider(color = Slate200)
                ReadOnlyProfileRow(
                    "Membership",
                    if (user?.isAdminAccount() == true) "Admin Access" else user?.membershipStatus?.displayName ?: "No Active Plan",
                    Icons.Default.VerifiedUser
                )

                if (user?.isAdminAccount() == true) {
                    HorizontalDivider(color = Slate200)
                    ReadOnlyProfileRow(
                        "Admin Role",
                        user.adminRole?.trim()?.uppercase() ?: "ADMIN",
                        Icons.Default.AdminPanelSettings
                    )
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
                        text = "Account identity stays protected",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = "Email ID and Mobile / Phone Number cannot be edited from My Profile.",
                        fontSize = 12.sp,
                        color = Slate500
                    )
                }
            }
        }

        // One universal Sign Out action, only on My Profile (not duplicated in Settings).
        if (user != null) {
            OutlinedButton(
                onClick = { confirmSignOut = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_sign_out_btn"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRed)
            ) {
                Text("Sign Out", color = CrimsonRed, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (confirmSignOut && user != null) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out of Ride Boss?") },
            text = { Text("Ride Boss automation will stop. Your saved settings and device authorization will remain unchanged.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                    modifier = Modifier.testTag("profile_sign_out_confirm_btn")
                ) {
                    Text("Sign Out", color = CrimsonRed)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmSignOut = false },
                    modifier = Modifier.testTag("profile_sign_out_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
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
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = "Read only",
            tint = Slate500,
            modifier = Modifier.size(16.dp)
        )
    }
}
