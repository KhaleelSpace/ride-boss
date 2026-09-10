package com.example.ui.screens.areas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.*

@Composable
fun AreasScreen(
    goToGroups: List<GoToGroup>,
    noGoAreas: List<NoGoGroup>,
    onCreateGoToGroup: (
        name: String,
        areas: List<String>,
        maxPick: Float?,
        maxDrop: Float?,
        minFare: Float?,
        maxFare: Float?,
        overrideMaxPick: Boolean,
        overrideMaxDrop: Boolean,
        overrideMinFare: Boolean,
        overrideMaxFare: Boolean
    ) -> Unit,
    onUpdateGoToGroup: (GoToGroup) -> Unit,
    onDeleteGoToGroup: (String) -> Unit,
    onToggleGoToGroup: (String, Boolean) -> Unit,
    onCreateNoGoGroup: (name: String, areas: List<String>, action: AreaAction) -> Unit,
    onUpdateNoGoGroup: (NoGoGroup) -> Unit,
    onDeleteNoGoGroup: (String) -> Unit,
    onToggleNoGoGroup: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var showAddNoGoDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GoToGroup?>(null) }
    var editingNoGo by remember { mutableStateOf<NoGoGroup?>(null) }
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
                    text = "Manage your preferred destinations and restricted danger zones",
                    fontSize = 13.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(16.dp))

                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = PrimaryForest,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, NaturalSageBorder, RoundedCornerShape(12.dp))
                ) {
                    Tab(
                        selected = selectedTabIndex == 0,
                        onClick = { selectedTabIndex = 0 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Place,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (selectedTabIndex == 0) PrimaryForest else Slate500
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "GO TO (${goToGroups.size})",
                                    fontWeight = if (selectedTabIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTabIndex == 0) PrimaryForest else Slate500
                                )
                            }
                        },
                        modifier = Modifier.testTag("tab_goto")
                    )
                    Tab(
                        selected = selectedTabIndex == 1,
                        onClick = { selectedTabIndex = 1 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (selectedTabIndex == 1) CrimsonRed else Slate500
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "NO GO (${noGoAreas.size})",
                                    fontWeight = if (selectedTabIndex == 1) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTabIndex == 1) CrimsonRed else Slate500
                                )
                            }
                        },
                        modifier = Modifier.testTag("tab_nogo")
                    )
                }
            }

            // Tab Content
            if (selectedTabIndex == 0) {
                // ================= GO TO GROUPS TAB =================
                if (goToGroups.isEmpty()) {
                    EmptyStateView(
                        title = "No GO TO area groups added yet",
                        subtitle = "Create groups of preferred destinations (e.g., Home, Airport) to prioritize high-value rides.",
                        icon = Icons.Default.Place,
                        buttonText = "Add Area Group",
                        onButtonClick = { showAddGroupDialog = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(goToGroups, key = { it.id }) { group ->
                            GoToGroupCard(
                                group = group,
                                onToggle = { isChecked ->
                                    onToggleGoToGroup(group.id, isChecked)
                                },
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
                        title = "No NO GO area groups added yet",
                        subtitle = "Add restricted zones where you want Ride Boss to automatically reject, skip, or ignore ride requests.",
                        icon = Icons.Default.Warning,
                        buttonText = "Add Area Group",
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
                            NoGoGroupCard(
                                group = area,
                                onToggle = { isChecked ->
                                    onToggleNoGoGroup(area.id, isChecked)
                                },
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
            containerColor = if (selectedTabIndex == 0) PrimaryForest else CrimsonRed,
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
            onSave = { name, areas, maxP, maxD, minF, maxF, oMaxP, oMaxD, oMinF, oMaxF ->
                if (editingGroup != null) {
                    onUpdateGoToGroup(
                        editingGroup!!.copy(
                            name = name,
                            areas = areas,
                            maxPickupDistanceKm = maxP,
                            maxDropDistanceKm = maxD,
                            minFareRupees = minF,
                            maxFareRupees = maxF,
                            overrideMaxPickupDistance = oMaxP,
                            overrideMaxDropDistance = oMaxD,
                            overrideMinFare = oMinF,
                            overrideMaxFare = oMaxF
                        )
                    )
                } else {
                    onCreateGoToGroup(name, areas, maxP, maxD, minF, maxF, oMaxP, oMaxD, oMinF, oMaxF)
                }
                showAddGroupDialog = false
                editingGroup = null
            }
        )
    }

    // Dialog: Create/Edit NO GO Group
    if (showAddNoGoDialog || editingNoGo != null) {
        NoGoGroupDialog(
            initialGroup = editingNoGo,
            onDismiss = {
                showAddNoGoDialog = false
                editingNoGo = null
            },
            onSave = { name, areas, action ->
                if (editingNoGo != null) {
                    onUpdateNoGoGroup(
                        editingNoGo!!.copy(
                            name = name,
                            areas = areas,
                            preferredAction = action
                        )
                    )
                } else {
                    onCreateNoGoGroup(name, areas, action)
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
                            onDeleteNoGoGroup(id)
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
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
            width = 1.dp
        )
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(PrimaryForest.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = "Place",
                            tint = PrimaryForest,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = group.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (group.isEnabled) MaterialTheme.colorScheme.onSurface else Slate500
                        )
                        Text(
                            text = "${group.areas.size} sub-areas",
                            fontSize = 12.sp,
                            color = Slate500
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    group.areas.forEach { area ->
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
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = Slate200, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            val pickupDisplay = if (group.overrideMaxPickupDistance) {
                group.maxPickupDistanceKm?.let { "$it km" } ?: "Disabled"
            } else "Global"

            val dropDisplay = if (group.overrideMaxDropDistance) {
                group.maxDropDistanceKm?.let { "$it km" } ?: "Disabled"
            } else "Global"

            val minFareDisplay = if (group.overrideMinFare) {
                group.minFareRupees?.let { "₹${it.toInt()}" } ?: "Disabled"
            } else "Global"

            val maxFareDisplay = if (group.overrideMaxFare) {
                group.maxFareRupees?.let { "₹${it.toInt()}" } ?: "No max limit"
            } else "Global"

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Pickup: $pickupDisplay", fontSize = 11.sp, color = Slate600)
                    Text(text = "Drop: $dropDisplay", fontSize = 11.sp, color = Slate600)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Min Fare: $minFareDisplay", fontSize = 11.sp, color = Slate600)
                    Text(text = "Max Fare: $maxFareDisplay", fontSize = 11.sp, color = Slate600)
                }
            }
        }
    }
}

@Composable
private fun NoGoGroupCard(
    group: NoGoGroup,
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
        Column(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                            text = group.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (group.isEnabled) MaterialTheme.colorScheme.onSurface else Slate500
                        )
                        Text(
                            text = "${group.areas.size} sub-areas",
                            fontSize = 12.sp,
                            color = Slate500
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
                            checkedTrackColor = CrimsonRed,
                            uncheckedThumbColor = Slate400,
                            uncheckedTrackColor = Slate200
                        )
                    )
                }
            }

            if (group.areas.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    group.areas.forEach { areaName ->
                        Box(
                            modifier = Modifier
                                .background(CrimsonRed.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(text = areaName, fontSize = 11.sp, color = NaturalTextPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoToGroupDialog(
    initialGroup: GoToGroup?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        areas: List<String>,
        maxPick: Float?,
        maxDrop: Float?,
        minFare: Float?,
        maxFare: Float?,
        overrideMaxPick: Boolean,
        overrideMaxDrop: Boolean,
        overrideMinFare: Boolean,
        overrideMaxFare: Boolean
    ) -> Unit
) {
    var groupName by remember { mutableStateOf(initialGroup?.name ?: "") }
    var areaInput by remember { mutableStateOf("") }
    var areasList by remember { mutableStateOf(initialGroup?.areas ?: emptyList()) }

    var overrideMaxPickup by remember { mutableStateOf(initialGroup?.overrideMaxPickupDistance ?: false) }
    var maxPickupText by remember {
        mutableStateOf(
            initialGroup?.maxPickupDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }

    var overrideMaxDrop by remember { mutableStateOf(initialGroup?.overrideMaxDropDistance ?: false) }
    var maxDropText by remember {
        mutableStateOf(
            initialGroup?.maxDropDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }

    var overrideMinFare by remember { mutableStateOf(initialGroup?.overrideMinFare ?: false) }
    var minFareText by remember {
        mutableStateOf(
            initialGroup?.minFareRupees?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }

    var overrideMaxFare by remember { mutableStateOf(initialGroup?.overrideMaxFare ?: false) }
    var maxFareText by remember {
        mutableStateOf(
            initialGroup?.maxFareRupees?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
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
                    modifier = Modifier.fillMaxWidth().testTag("input_goto_group_name")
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
                        modifier = Modifier.weight(1f).testTag("input_goto_subarea")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (areaInput.isNotBlank()) {
                                areasList = areasList + areaInput.trim()
                                areaInput = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                        modifier = Modifier.testTag("btn_add_goto_subarea")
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

                // Criterion 1: Maximum Pickup Distance (km)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Maximum Pickup Distance (km)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = if (overrideMaxPickup) "Override ON" else "Use Global", fontSize = 11.sp, color = Slate500)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = overrideMaxPickup,
                            onCheckedChange = { overrideMaxPickup = it },
                            modifier = Modifier.testTag("switch_override_pickup")
                        )
                    }
                }
                OutlinedTextField(
                    value = maxPickupText,
                    onValueChange = { input ->
                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                        if (sanitized.count { it == '.' } <= 1) {
                            maxPickupText = sanitized
                        }
                    },
                    label = { Text("Maximum Pickup Distance (km)") },
                    placeholder = { Text("e.g. 0.8, 1.5 (Blank = disabled)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_max_pickup")
                )

                // Criterion 2: Maximum Drop Distance (km)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Maximum Drop Distance (km)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = if (overrideMaxDrop) "Override ON" else "Use Global", fontSize = 11.sp, color = Slate500)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = overrideMaxDrop,
                            onCheckedChange = { overrideMaxDrop = it },
                            modifier = Modifier.testTag("switch_override_drop")
                        )
                    }
                }
                OutlinedTextField(
                    value = maxDropText,
                    onValueChange = { input ->
                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                        if (sanitized.count { it == '.' } <= 1) {
                            maxDropText = sanitized
                        }
                    },
                    label = { Text("Maximum Drop Distance (km)") },
                    placeholder = { Text("e.g. 15.0 (Blank = disabled)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_max_drop")
                )

                // Criterion 3: Minimum Fare
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Minimum Fare (₹)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = if (overrideMinFare) "Override ON" else "Use Global", fontSize = 11.sp, color = Slate500)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = overrideMinFare,
                            onCheckedChange = { overrideMinFare = it },
                            modifier = Modifier.testTag("switch_override_min_fare")
                        )
                    }
                }
                OutlinedTextField(
                    value = minFareText,
                    onValueChange = { input ->
                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                        if (sanitized.count { it == '.' } <= 1) {
                            minFareText = sanitized
                        }
                    },
                    label = { Text("Minimum Fare") },
                    placeholder = { Text("e.g. 70 (Blank = disabled)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_min_fare")
                )

                // Criterion 4: Maximum Fare
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Maximum Fare (₹)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = if (overrideMaxFare) "Override ON" else "Use Global", fontSize = 11.sp, color = Slate500)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = overrideMaxFare,
                            onCheckedChange = { overrideMaxFare = it },
                            modifier = Modifier.testTag("switch_override_max_fare")
                        )
                    }
                }
                OutlinedTextField(
                    value = maxFareText,
                    onValueChange = { input ->
                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                        if (sanitized.count { it == '.' } <= 1) {
                            maxFareText = sanitized
                        }
                    },
                    label = { Text("Maximum Fare") },
                    placeholder = { Text("e.g. 500 (Blank = no max limit)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_area_max_fare")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (groupName.isNotBlank()) {
                        val parsedMaxPickup = maxPickupText.trim().toFloatOrNull()
                        val parsedMaxDrop = maxDropText.trim().toFloatOrNull()
                        val parsedMinFare = minFareText.trim().toFloatOrNull()
                        val parsedMaxFare = maxFareText.trim().toFloatOrNull()
                        onSave(
                            groupName,
                            areasList,
                            parsedMaxPickup,
                            parsedMaxDrop,
                            parsedMinFare,
                            parsedMaxFare,
                            overrideMaxPickup,
                            overrideMaxDrop,
                            overrideMinFare,
                            overrideMaxFare
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                modifier = Modifier.testTag("btn_save_goto_group")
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
private fun NoGoGroupDialog(
    initialGroup: NoGoGroup?,
    onDismiss: () -> Unit,
    onSave: (name: String, areas: List<String>, action: AreaAction) -> Unit
) {
    var groupName by remember { mutableStateOf(initialGroup?.name ?: "") }
    var areaInput by remember { mutableStateOf("") }
    var areasList by remember { mutableStateOf(initialGroup?.areas ?: emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialGroup == null) "Add NO GO / Restricted Area" else "Edit NO GO Area",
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
                    label = { Text("Group Name") },
                    placeholder = { Text("e.g. Red Zone, Danger Zone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_nogo_group_name")
                )

                // Sub-Area input row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = areaInput,
                        onValueChange = { areaInput = it },
                        label = { Text("Add Sub-Area Name") },
                        placeholder = { Text("e.g. Chandrayangutta") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("input_nogo_subarea")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (areaInput.isNotBlank()) {
                                areasList = areasList + areaInput.trim()
                                areaInput = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                        modifier = Modifier.testTag("btn_add_nogo_subarea")
                    ) {
                        Text("Add", color = Color.White)
                    }
                }

                // Added sub-areas list
                if (areasList.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        areasList.forEach { area ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CrimsonRed.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (groupName.isNotBlank()) {
                        onSave(groupName, areasList, AreaAction.REJECT)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                modifier = Modifier.testTag("btn_save_nogo_group")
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
