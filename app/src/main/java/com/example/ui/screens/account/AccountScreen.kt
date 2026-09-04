package com.example.ui.screens.account

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricRickshaw
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TwoWheeler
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AccountStatus
import com.example.model.RidePlatform
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.model.isValidIndianMobile
import com.example.model.normalizeIndianMobile
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(
    user: UserProfile?,
    onSignOut: () -> Unit,
    onUpdateDriverPreferences: (VehicleType, Set<RidePlatform>) -> Unit = { _, _ -> },
    onSaveProfile: (String, String, VehicleType, String) -> Unit = { _, _, _, _ -> },
    onSetAccountStateForTesting: (AccountStatus) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isProfileIncomplete = user != null && !user.hasCompletedProfile()

    // Block back navigation if mandatory profile fields are incomplete
    BackHandler(enabled = isProfileIncomplete) {
        Toast.makeText(context, "Please complete your driver profile to continue", Toast.LENGTH_SHORT).show()
    }

    var expandedDropdown by remember { mutableStateOf(false) }

    // Driver Profile Editable State
    var driverName by remember(user?.displayName) { mutableStateOf(user?.displayName ?: "") }
    var mobileNumber by remember(user?.mobileNumber) { mutableStateOf(user?.mobileNumber ?: "") }
    var selectedVehicleType by remember(user?.vehicleType) { mutableStateOf(user?.vehicleType ?: VehicleType.AUTO_RICKSHAW) }
    var selectedState by remember(user?.state) { mutableStateOf(user?.state ?: "") }
    var stateDropdownExpanded by remember { mutableStateOf(false) }

    // Validation error states
    var nameError by remember { mutableStateOf<String?>(null) }
    var mobileError by remember { mutableStateOf<String?>(null) }
    var stateError by remember { mutableStateOf<String?>(null) }

    val indianStates = listOf(
        "Andhra Pradesh", "Assam", "Bihar", "Chhattisgarh", "Delhi (NCR)",
        "Gujarat", "Haryana", "Karnataka", "Kerala", "Madhya Pradesh",
        "Maharashtra", "Odisha", "Punjab", "Rajasthan", "Tamil Nadu",
        "Telangana", "Uttar Pradesh", "West Bengal"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("account_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isProfileIncomplete) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = if (isProfileIncomplete) "Complete Driver Profile" else "Driver Profile",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (user != null) {
            // Incomplete Profile Notification Banner
            if (isProfileIncomplete) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = Color(0xFFD97706),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Profile Completion Required",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color(0xFF92400E)
                            )
                            Text(
                                text = "Please complete all mandatory fields (*) to start using Ride Boss.",
                                fontSize = 12.sp,
                                color = Color(0xFFB45309)
                            )
                        }
                    }
                }
            }
            // Google Account Profile Header Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = PrimaryForest),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(ForestSubtle)
                            .border(2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = user.displayName.take(1).uppercase(),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF00210A)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = user.displayName,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Text(
                        text = user.email,
                        fontSize = 13.sp,
                        color = ForestSubtle
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    StatusBadge(
                        accountStatus = user.accountStatus,
                        membershipStatus = user.membershipStatus
                    )
                }
            }

            // Driver Profile Information Card (Name, Google Email, Mobile Number, Vehicle, State)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Badge,
                            contentDescription = "Driver Details",
                            tint = PrimaryForest,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Driver Information",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = NaturalTextPrimary
                        )
                    }

                    // Driver Name (Mandatory)
                    OutlinedTextField(
                        value = driverName,
                        onValueChange = {
                            driverName = it
                            if (it.trim().isNotBlank()) {
                                nameError = null
                            }
                        },
                        label = { Text("Driver Full Name *") },
                        placeholder = { Text("Enter your full name") },
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = PrimaryForest)
                        },
                        isError = nameError != null,
                        supportingText = {
                            if (nameError != null) {
                                Text(nameError!!, color = MaterialTheme.colorScheme.error)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("driver_name_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    // Google Email (Login ID - Read Only)
                    OutlinedTextField(
                        value = user.email,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Google Email (Secure Login)") },
                        leadingIcon = {
                            Icon(Icons.Default.Email, contentDescription = null, tint = PrimaryForest)
                        },
                        trailingIcon = {
                            Text(
                                text = "Verified",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForest,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = NaturalSageMuted.copy(alpha = 0.5f)
                        )
                    )

                    // Mobile Number (Mandatory - 10-digit Indian Mobile)
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { input ->
                            val filtered = input.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }
                            mobileNumber = filtered
                            if (isValidIndianMobile(filtered)) {
                                mobileError = null
                            }
                        },
                        label = { Text("Mobile Number *") },
                        placeholder = { Text("10-digit mobile number (e.g. 9876543210)") },
                        leadingIcon = {
                            Icon(Icons.Default.Phone, contentDescription = null, tint = PrimaryForest)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        isError = mobileError != null,
                        supportingText = {
                            if (mobileError != null) {
                                Text(mobileError!!, color = MaterialTheme.colorScheme.error)
                            } else {
                                Text("10-digit Indian mobile number", fontSize = 11.sp, color = Slate500)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mobile_number_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    // State / Region Selection (Mandatory)
                    ExposedDropdownMenuBox(
                        expanded = stateDropdownExpanded,
                        onExpandedChange = { stateDropdownExpanded = !stateDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedState,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Operating State *") },
                            placeholder = { Text("Select your operating state") },
                            leadingIcon = {
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = PrimaryForest)
                            },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = stateDropdownExpanded)
                            },
                            isError = stateError != null,
                            supportingText = {
                                if (stateError != null) {
                                    Text(stateError!!, color = MaterialTheme.colorScheme.error)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .testTag("operating_state_dropdown"),
                            shape = RoundedCornerShape(12.dp)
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
                                        stateError = null
                                        stateDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Save Profile Button
                    Button(
                        onClick = {
                            val trimmedName = driverName.trim()
                            val trimmedMobile = mobileNumber.trim()
                            val normalizedMobile = normalizeIndianMobile(trimmedMobile)
                            val trimmedState = selectedState.trim()

                            var hasError = false

                            if (trimmedName.isBlank()) {
                                nameError = "Please enter Driver Full Name"
                                hasError = true
                            } else {
                                nameError = null
                            }

                            if (trimmedMobile.isBlank()) {
                                mobileError = "Please enter 10-digit mobile number"
                                hasError = true
                            } else if (!isValidIndianMobile(trimmedMobile)) {
                                mobileError = "Please enter a valid 10-digit mobile number"
                                hasError = true
                            } else {
                                mobileError = null
                            }

                            if (trimmedState.isBlank()) {
                                stateError = "Please select your operating state"
                                hasError = true
                            } else {
                                stateError = null
                            }

                            if (hasError) {
                                Toast.makeText(context, "Please complete all required fields correctly", Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            onSaveProfile(
                                trimmedName,
                                normalizedMobile,
                                selectedVehicleType,
                                trimmedState
                            )
                            onUpdateDriverPreferences(selectedVehicleType, user.preferredPlatforms)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_driver_profile_btn"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Profile Details", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Driver Configuration: Vehicle Type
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
                    Text(
                        text = "Vehicle Category",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = "Select your vehicle type: Auto, Bike, or Car",
                        fontSize = 12.sp,
                        color = Slate600
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VehicleType.entries.forEach { vType ->
                            val isSelected = selectedVehicleType == vType
                            val icon: ImageVector = when (vType) {
                                VehicleType.AUTO_RICKSHAW -> Icons.Default.ElectricRickshaw
                                VehicleType.CAR -> Icons.Default.DirectionsCar
                                VehicleType.BIKE -> Icons.Default.TwoWheeler
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        selectedVehicleType = vType
                                        onUpdateDriverPreferences(vType, user.preferredPlatforms)
                                    }
                                    .testTag("vehicle_type_${vType.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) PrimaryForest else NaturalSageMuted,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isSelected) PrimaryForestDark else NaturalSageBorder
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = vType.displayName,
                                        tint = if (isSelected) Color.White else PrimaryForest,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = vType.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) Color.White else NaturalTextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Driver Configuration: Preferred Platforms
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
                    Text(
                        text = "Preferred Platforms",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = "Choose which ride-hailing apps Ride Boss monitors for you",
                        fontSize = 12.sp,
                        color = Slate600
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RidePlatform.entries.forEach { platform ->
                            val isSelected = user.preferredPlatforms.contains(platform)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val currentPlatforms = user.preferredPlatforms.toMutableSet()
                                    if (isSelected) {
                                        if (currentPlatforms.size > 1) {
                                            currentPlatforms.remove(platform)
                                        }
                                    } else {
                                        currentPlatforms.add(platform)
                                    }
                                    onUpdateDriverPreferences(user.vehicleType, currentPlatforms)
                                },
                                label = {
                                    Text(
                                        text = platform.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestSubtle,
                                    selectedLabelColor = Color(0xFF00210A),
                                    selectedLeadingIconColor = Color(0xFF00210A),
                                    containerColor = NaturalSageMuted,
                                    labelColor = NaturalTextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = NaturalSageBorder,
                                    selectedBorderColor = PrimaryForest
                                ),
                                modifier = Modifier.testTag("driver_platform_${platform.id}")
                            )
                        }
                    }
                }
            }

            // Membership & Device Details Card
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
                            imageVector = Icons.Default.PhonelinkLock,
                            contentDescription = "Device Binding",
                            tint = PrimaryForest,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Membership & Device Status",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val planDisplay = user.currentPlanName ?: "No Active Plan"
                    val expiryDisplay = if (user.expiryDate != null) {
                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(user.expiryDate))
                    } else "N/A"

                    InfoRow(label = "Current Plan", value = planDisplay)
                    InfoRow(label = "Plan Expiry", value = expiryDisplay)
                    InfoRow(label = "Installation ID", value = user.deviceId.take(16) + "...")
                    InfoRow(label = "Device Binding", value = if (user.isDeviceAuthorized) "Server-side Bound & Authorized" else "Unauthorized")
                    InfoRow(label = "Auth Provider", value = "Google Sign-In")
                }
            }

            // Administrative Account Status Switcher (Testing & Review Feature)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NaturalSageMuted),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Account Status Switcher (Review / Testing)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = "Simulate lifecycle states for validation and testing:",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    ExposedDropdownMenuBox(
                        expanded = expandedDropdown,
                        onExpandedChange = { expandedDropdown = !expandedDropdown }
                    ) {
                        OutlinedTextField(
                            value = user.accountStatus.displayName,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedDropdown) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = expandedDropdown,
                            onDismissRequest = { expandedDropdown = false }
                        ) {
                            AccountStatus.entries.forEach { status ->
                                DropdownMenuItem(
                                    text = { Text(status.displayName) },
                                    onClick = {
                                        onSetAccountStateForTesting(status)
                                        expandedDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Sign Out Button
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("account_signout_btn"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRed),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.Default.ExitToApp,
                    contentDescription = "Sign Out",
                    tint = CrimsonRed
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sign Out from Ride Boss",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = Slate600)
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NaturalTextPrimary)
    }
}
