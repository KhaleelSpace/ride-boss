package com.example.ui.screens.areas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun AreasScreen(
    goToGroups: List<GoToGroup>,
    noGoAreas: List<NoGoArea>,
    onCreateGoToGroup: (name: String, areas: List<String>, minPick: Float, maxPick: Float, minDrop: Float, maxDrop: Float) -> Unit,
    onUpdateGoToGroup: (GoToGroup) -> Unit,
    onDeleteGoToGroup: (String) -> Unit,
    onToggleGoToGroup: (String, Boolean) -> Unit,
    onCreateNoGoArea: (name: String, action: AreaAction) -> Unit,
    onUpdateNoGoArea: (NoGoArea) -> Unit,
    onDeleteNoGoArea: (String) -> Unit,
    onToggleNoGoArea: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var showAddNoGoDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GoToGroup?>(null) }
    var editingNoGo by remember { mutableStateOf<NoGoArea?>(null) }
    var itemToDelete by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("areas_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Screen Header & Tab Selector
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Area Preferences",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Configure preferred GO TO and restricted NO GO zones",
                    fontSize = 13.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(14.dp))

                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = NaturalSageMuted,
                    contentColor = PrimaryForest,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                ) {
                    Tab(
                        selected = selectedTabIndex == 0,
                        onClick = { selectedTabIndex = 0 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Home,
                                    contentDescription = "GO TO",
                                    tint = if (selectedTabIndex == 0) PrimaryForest else Slate400,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "GO TO (${goToGroups.size})",
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedTabIndex == 0) PrimaryForest else Slate600
                                )
                            }
                        },
                        modifier = Modifier.testTag("tab_goto_areas")
                    )

                    Tab(
                        selected = selectedTabIndex == 1,
                        onClick = { selectedTabIndex = 1 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = "NO GO",
                                    tint = if (selectedTabIndex == 1) CrimsonRed else Slate400,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "NO GO (${noGoAreas.size})",
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedTabIndex == 1) CrimsonRed else Slate600
                                )
                            }
                        },
                        modifier = Modifier.testTag("tab_nogo_areas")
                    )
                }
            }

            // Tab Content
            if (selectedTabIndex == 0) {
                // ================= GO TO GROUPS TAB =================
                if (goToGroups.isEmpty()) {
                    EmptyStateView(
                        title = "No GO TO areas added yet",
                        subtitle = "Add destination area groups like Home, Airport, or Tech Park with custom pickup and drop distance limits.",
                        icon = Icons.Default.Home,
                        buttonText = "Add Area Group",
                        onButtonClick = { showAddGroupDialog = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(goToGroups, key = { it.id }) { group ->
                            GoToGroupCard(
                                group = group,
                                onToggle = { onToggleGoToGroup(group.id, it) },
                                onEdit = { editingGroup = group },
                                onDelete = { itemToDelete = Pair(group.id, true) }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(80.dp)) }
                    }
                }
            } else {
                // ================= NO GO AREAS TAB =================
                if (noGoAreas.isEmpty()) {
                    EmptyStateView(
                        title = "No NO GO areas added yet",
                        subtitle = "Add restricted zones where you want Ride Boss to automatically reject, skip, or ignore ride requests.",
                        icon = Icons.Default.Warning,
                        buttonText = "Add Area",
                        onButtonClick = { showAddNoGoDialog = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(noGoAreas, key = { it.id }) { area ->
                            NoGoAreaCard(
                                area = area,
                                onToggle = { onToggleNoGoArea(area.id, it) },
                                onEdit = { editingNoGo = area },
                                onDelete = { itemToDelete = Pair(area.id, false) }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(80.dp)) }
                    }
                }
            }
        }

        // Floating Action Button
        FloatingActionButton(
            onClick = {
                if (selectedTabIndex == 0) {
                    showAddGroupDialog = true
                } else {
                    showAddNoGoDialog = true
                }
            },
            containerColor = PrimaryForest,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_area_fab")
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = "Add")
        }
    }

    // Dialog: Create/Edit GO TO Group
    if (showAddGroupDialog || editingGroup != null) {
        GoToGroupDialog(
            initialGroup = editingGroup,
            onDismiss = {
                showAddGroupDialog = false
                editingGroup = null
            },
            onSave = { name, areas, minP, maxP, minD, maxD ->
                if (editingGroup != null) {
                    onUpdateGoToGroup(
                        editingGroup!!.copy(
                            name = name,
                            areas = areas,
                            minPickupDistanceKm = minP,
                            maxPickupDistanceKm = maxP,
                            minDropDistanceKm = minD,
                            maxDropDistanceKm = maxD
                        )
                    )
                } else {
                    onCreateGoToGroup(name, areas, minP, maxP, minD, maxD)
                }
                showAddGroupDialog = false
                editingGroup = null
            }
        )
    }

    // Dialog: Create/Edit NO GO Area
    if (showAddNoGoDialog || editingNoGo != null) {
        NoGoAreaDialog(
            initialArea = editingNoGo,
            onDismiss = {
                showAddNoGoDialog = false
                editingNoGo = null
            },
            onSave = { name, action ->
                if (editingNoGo != null) {
                    onUpdateNoGoArea(
                        editingNoGo!!.copy(name = name, preferredAction = action)
                    )
                } else {
                    onCreateNoGoArea(name, action)
                }
                showAddNoGoDialog = false
                editingNoGo = null
            }
        )
    }

    // Confirmation Dialog for Area Deletion (GO TO and NO GO)
    itemToDelete?.let { (id, isGoTo) ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = {
                Text(
                    text = "Delete Area",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(text = "Are you sure you want to delete this area?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isGoTo) {
                            onDeleteGoToGroup(id)
                        } else {
                            onDeleteNoGoArea(id)
                        }
                        itemToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { itemToDelete = null }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun GoToGroupCard(
    group: GoToGroup,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(if (group.isEnabled) NaturalSageBorder else Slate200),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (group.isEnabled) ForestSubtle else NaturalSageMuted),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = "Place",
                            tint = if (group.isEnabled) PrimaryForest else Slate400,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = group.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (group.isEnabled) MaterialTheme.colorScheme.onSurface else Slate500
                        )
                        Text(
                            text = "${group.areas.size} areas defined",
                            fontSize = 12.sp,
                            color = Slate600
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit",
                            tint = Slate600,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = CrimsonRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = group.isEnabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest,
                            uncheckedThumbColor = Slate400,
                            uncheckedTrackColor = Slate200
                        )
                    )
                }
            }

            if (group.areas.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    group.areas.take(3).forEach { area ->
                        Surface(
                            color = NaturalSageContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = area,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = NaturalTextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (group.areas.size > 3) {
                        Surface(color = NaturalSageMuted, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = "+${group.areas.size - 3} more",
                                fontSize = 11.sp,
                                color = Slate600,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = Slate200, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            val pickupDisplay = if (group.maxPickupDistanceKm % 1f == 0f) {
                group.maxPickupDistanceKm.toInt().toString()
            } else {
                group.maxPickupDistanceKm.toString()
            }
            val dropDisplay = if (group.maxDropDistanceKm % 1f == 0f) {
                group.maxDropDistanceKm.toInt().toString()
            } else {
                group.maxDropDistanceKm.toString()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Max Pickup: $pickupDisplay km",
                    fontSize = 11.sp,
                    color = Slate600
                )
                Text(
                    text = "Max Drop: $dropDisplay km",
                    fontSize = 11.sp,
                    color = Slate600
                )
            }
        }
    }
}

@Composable
private fun NoGoAreaCard(
    area: NoGoArea,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
            width = 1.dp
        )
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(CrimsonRed.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = "Danger",
                        tint = CrimsonRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = area.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (area.isEnabled) MaterialTheme.colorScheme.onSurface else Slate500
                    )
                    Text(
                        text = "Action: ${area.preferredAction.displayName}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when (area.preferredAction) {
                            AreaAction.REJECT -> CrimsonRed
                            AreaAction.SKIP -> ForestAccent
                            AreaAction.IGNORE -> Slate500
                        }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit",
                        tint = Slate600,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = CrimsonRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Switch(
                    checked = area.isEnabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = CrimsonRed,
                        uncheckedThumbColor = Slate400,
                        uncheckedTrackColor = Slate200
                    )
                )
            }
        }
    }
}

@Composable
private fun GoToGroupDialog(
    initialGroup: GoToGroup?,
    onDismiss: () -> Unit,
    onSave: (name: String, areas: List<String>, minPick: Float, maxPick: Float, minDrop: Float, maxDrop: Float) -> Unit
) {
    var groupName by remember { mutableStateOf(initialGroup?.name ?: "") }
    var areaInput by remember { mutableStateOf("") }
    var areasList by remember { mutableStateOf(initialGroup?.areas ?: emptyList()) }
    var maxPickupText by remember {
        mutableStateOf(
            initialGroup?.maxPickupDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: "10.0"
        )
    }
    var maxDropText by remember {
        mutableStateOf(
            initialGroup?.maxDropDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: "35.0"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialGroup == null) "Add GO TO Area Group" else "Edit Group",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name (e.g. Home, Airport)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Area input row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = areaInput,
                        onValueChange = { areaInput = it },
                        label = { Text("Add Sub-Area Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (areaInput.isNotBlank()) {
                                areasList = areasList + areaInput.trim()
                                areaInput = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
                    ) {
                        Text("Add", color = Color.White)
                    }
                }

                // Added areas list
                if (areasList.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        areasList.forEach { area ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NaturalSageMuted, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = area, fontSize = 12.sp, color = NaturalTextPrimary)
                                IconButton(
                                    onClick = { areasList = areasList.filter { it != area } },
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove",
                                        tint = Slate600,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = Slate200, thickness = 1.dp)

                // Manual Decimal Distance Boxes
                OutlinedTextField(
                    value = maxPickupText,
                    onValueChange = { maxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Maximum Pickup Distance (km)") },
                    placeholder = { Text("e.g. 0.3, 0.6, 1.5, 3.5") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_max_pickup")
                )

                OutlinedTextField(
                    value = maxDropText,
                    onValueChange = { maxDropText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Maximum Drop Distance (km)") },
                    placeholder = { Text("e.g. 3.5, 5.5, 7.5, 15.0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_max_drop")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (groupName.isNotBlank()) {
                        val parsedMaxPickup = maxPickupText.trim().toFloatOrNull() ?: 10f
                        val parsedMaxDrop = maxDropText.trim().toFloatOrNull() ?: 35f
                        onSave(groupName, areasList, 0f, parsedMaxPickup, 0f, parsedMaxDrop)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
            ) {
                Text("Save Group", color = Color.White)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", color = Slate600)
            }
        }
    )
}

@Composable
private fun NoGoAreaDialog(
    initialArea: NoGoArea?,
    onDismiss: () -> Unit,
    onSave: (name: String, action: AreaAction) -> Unit
) {
    var areaName by remember { mutableStateOf(initialArea?.name ?: "") }
    var selectedAction by remember { mutableStateOf(initialArea?.preferredAction ?: AreaAction.REJECT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialArea == null) "Add NO GO / Restricted Area" else "Edit NO GO Area",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = areaName,
                    onValueChange = { areaName = it },
                    label = { Text("Area Name (e.g. Downtown Red Zone)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Preferred Action for this Area:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate700
                )

                AreaAction.entries.forEach { action ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedAction == action,
                            onClick = { selectedAction = action },
                            colors = RadioButtonDefaults.colors(selectedColor = CrimsonRed)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = action.displayName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (areaName.isNotBlank()) {
                        onSave(areaName, selectedAction)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed)
            ) {
                Text("Save Area", color = Color.White)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", color = Slate600)
            }
        }
    )
}
