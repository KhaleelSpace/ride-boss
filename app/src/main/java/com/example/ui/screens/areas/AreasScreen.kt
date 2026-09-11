package com.example.ui.screens.areas

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.example.model.checkDuplicateSubAreaConflict
import com.example.model.reorderSubArea
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AreaAction
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.isDuplicateSubArea
import com.example.model.normalizeAreaName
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
            allGoToGroups = goToGroups,
            allNoGoGroups = noGoAreas,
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
            allGoToGroups = goToGroups,
            allNoGoGroups = noGoAreas,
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

            val hasOverride = group.overrideMinFare || group.overrideMaxPickupDistance || group.overrideMaxDropDistance || group.overrideMaxFare
            val filterStatus = if (hasOverride) "Filters: Override" else "Filters: Global"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = filterStatus,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasOverride) PrimaryForest else Slate600
                )
            }

            if (hasOverride) {
                Spacer(modifier = Modifier.height(4.dp))
                val minFareDisplay = group.minFareRupees?.let { "₹${it.toInt()}" } ?: "Disabled"
                val pickupDisplay = group.maxPickupDistanceKm?.let { "$it km" } ?: "Disabled"
                val dropDisplay = group.maxDropDistanceKm?.let { "$it km" } ?: "Disabled"
                val maxFareDisplay = group.maxFareRupees?.let { "₹${it.toInt()}" } ?: "No max limit"

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Min Fare: $minFareDisplay", fontSize = 11.sp, color = Slate600)
                        Text(text = "Max Pickup: $pickupDisplay", fontSize = 11.sp, color = Slate600)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Max Drop: $dropDisplay", fontSize = 11.sp, color = Slate600)
                        Text(text = "Max Fare: $maxFareDisplay", fontSize = 11.sp, color = Slate600)
                    }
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
private fun DraggableSubAreaList(
    areasList: List<String>,
    onAreasReordered: (List<String>) -> Unit,
    onEditSubArea: (Int, String) -> Unit,
    onDeleteSubArea: (String) -> Unit,
    isNoGo: Boolean,
    scrollState: ScrollState? = null,
    testTagPrefix: String
) {
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    var itemHeightPx by remember { mutableFloatStateOf(0f) }
    var containerBounds by remember { mutableStateOf<Rect?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var autoScrollJob by remember { mutableStateOf<Job?>(null) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }

    val currentAreasList by rememberUpdatedState(areasList)
    val onReorderedState by rememberUpdatedState(onAreasReordered)

    fun startOrUpdateAutoScroll(speed: Float) {
        autoScrollSpeed = speed
        if (speed == 0f) {
            autoScrollJob?.cancel()
            autoScrollJob = null
            return
        }
        if (autoScrollJob == null || autoScrollJob?.isActive == false) {
            autoScrollJob = coroutineScope.launch {
                while (isActive && draggedIndex != null && scrollState != null) {
                    val currentSpeed = autoScrollSpeed
                    if (currentSpeed == 0f) break
                    if (currentSpeed < 0f && !scrollState.canScrollBackward) break
                    if (currentSpeed > 0f && !scrollState.canScrollForward) break

                    val scrolled = scrollState.scrollBy(currentSpeed)

                    // As viewport scrolls under the dragged item, adjust dragOffsetY to trigger reordering
                    val effectiveItemHeight = if (itemHeightPx > 0f) itemHeightPx else with(density) { 44.dp.toPx() }
                    val threshold = effectiveItemHeight * 0.5f
                    var currentIdx = draggedIndex ?: break
                    var list = currentAreasList

                    if (scrolled != 0f) {
                        dragOffsetY += scrolled
                    }

                    while (effectiveItemHeight > 0f && dragOffsetY > threshold && currentIdx < list.size - 1) {
                        val nextIdx = currentIdx + 1
                        list = reorderSubArea(list, currentIdx, nextIdx)
                        onReorderedState(list)
                        draggedIndex = nextIdx
                        currentIdx = nextIdx
                        dragOffsetY -= effectiveItemHeight
                    }
                    while (effectiveItemHeight > 0f && dragOffsetY < -threshold && currentIdx > 0) {
                        val prevIdx = currentIdx - 1
                        list = reorderSubArea(list, currentIdx, prevIdx)
                        onReorderedState(list)
                        draggedIndex = prevIdx
                        currentIdx = prevIdx
                        dragOffsetY += effectiveItemHeight
                    }

                    delay(16)
                }
                autoScrollJob = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                containerBounds = coordinates.boundsInWindow()
            },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        areasList.forEachIndexed { index, area ->
            val isDragging = draggedIndex == index
            val rowZIndex = if (isDragging) 10f else 1f
            val rowOffset = if (isDragging) dragOffsetY else 0f

            val normalBg = if (isNoGo) CrimsonRed.copy(alpha = 0.08f) else NaturalSageMuted
            val draggingBg = if (isNoGo) CrimsonRed.copy(alpha = 0.16f) else NaturalSageMuted.copy(alpha = 0.95f)
            val borderColor = if (isDragging) {
                if (isNoGo) CrimsonRed.copy(alpha = 0.5f) else PrimaryForest.copy(alpha = 0.5f)
            } else Color.Transparent

            var rowTopInWindow by remember { mutableFloatStateOf(0f) }
            val currentIndex by rememberUpdatedState(index)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(rowZIndex)
                    .graphicsLayer {
                        translationY = rowOffset
                        shadowElevation = if (isDragging) with(density) { 6.dp.toPx() } else 0f
                        shape = RoundedCornerShape(8.dp)
                        clip = false
                    }
                    .background(if (isDragging) draggingBg else normalBg, RoundedCornerShape(8.dp))
                    .border(if (isDragging) 1.5.dp else 0.dp, borderColor, RoundedCornerShape(8.dp))
                    .onGloballyPositioned { coordinates ->
                        val h = coordinates.size.height.toFloat()
                        if (h > 0f) {
                            val spacingPx = with(density) { 4.dp.toPx() }
                            itemHeightPx = h + spacingPx
                        }
                        rowTopInWindow = coordinates.positionInWindow().y
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Draggable label area (excluding Edit/Delete buttons)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                        .testTag("${testTagPrefix}_drag_target_$index")
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggedIndex = currentIndex
                                    dragOffsetY = 0f
                                    autoScrollSpeed = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val effectiveItemHeight = if (itemHeightPx > 0f) itemHeightPx else with(density) { 44.dp.toPx() }
                                    val threshold = effectiveItemHeight * 0.5f
                                    var currentIdx = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                    var list = currentAreasList

                                    while (effectiveItemHeight > 0f && dragOffsetY > threshold && currentIdx < list.size - 1) {
                                        val nextIdx = currentIdx + 1
                                        list = reorderSubArea(list, currentIdx, nextIdx)
                                        onReorderedState(list)
                                        draggedIndex = nextIdx
                                        currentIdx = nextIdx
                                        dragOffsetY -= effectiveItemHeight
                                    }
                                    while (effectiveItemHeight > 0f && dragOffsetY < -threshold && currentIdx > 0) {
                                        val prevIdx = currentIdx - 1
                                        list = reorderSubArea(list, currentIdx, prevIdx)
                                        onReorderedState(list)
                                        draggedIndex = prevIdx
                                        currentIdx = prevIdx
                                        dragOffsetY += effectiveItemHeight
                                    }

                                    // Continuous edge auto-scrolling when dragging in long scrollable lists
                                    if (scrollState != null && containerBounds != null) {
                                        val bounds = containerBounds!!
                                        if (bounds.height > 0) {
                                            val pointerWindowY = rowTopInWindow + dragOffsetY + change.position.y
                                            val edgeMargin = with(density) { 70.dp.toPx() }
                                            val topZone = bounds.top + edgeMargin
                                            val bottomZone = bounds.bottom - edgeMargin

                                            if (pointerWindowY < topZone && scrollState.canScrollBackward) {
                                                val fraction = ((topZone - pointerWindowY) / edgeMargin).coerceIn(0.1f, 1.0f)
                                                val targetSpeed = -((10f + fraction * 22f))
                                                startOrUpdateAutoScroll(targetSpeed)
                                            } else if (pointerWindowY > bottomZone && scrollState.canScrollForward) {
                                                val fraction = ((pointerWindowY - bottomZone) / edgeMargin).coerceIn(0.1f, 1.0f)
                                                val targetSpeed = 10f + fraction * 22f
                                                startOrUpdateAutoScroll(targetSpeed)
                                            } else {
                                                startOrUpdateAutoScroll(0f)
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    startOrUpdateAutoScroll(0f)
                                    draggedIndex = null
                                    dragOffsetY = 0f
                                },
                                onDragCancel = {
                                    startOrUpdateAutoScroll(0f)
                                    draggedIndex = null
                                    dragOffsetY = 0f
                                }
                            )
                        }
                ) {
                    Text(
                        text = area,
                        fontSize = 13.sp,
                        fontWeight = if (isDragging) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isDragging) (if (isNoGo) CrimsonRed else PrimaryForest) else NaturalTextPrimary
                    )
                }

                // Edit and Delete controls
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Edit Sub-Area
                    IconButton(
                        onClick = { onEditSubArea(index, area) },
                        modifier = Modifier.size(28.dp).testTag("btn_edit_${testTagPrefix}_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Sub-Area",
                            tint = PrimaryForest,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    // Delete Sub-Area
                    IconButton(
                        onClick = { onDeleteSubArea(area) },
                        modifier = Modifier.size(28.dp).testTag("btn_delete_${testTagPrefix}_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Delete Sub-Area",
                            tint = CrimsonRed,
                            modifier = Modifier.size(16.dp)
                        )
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
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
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
    val context = LocalContext.current
    var groupName by remember { mutableStateOf(initialGroup?.name ?: "") }
    var areaInput by remember { mutableStateOf("") }
    var areaError by remember { mutableStateOf<String?>(null) }
    var areasList by remember { mutableStateOf(initialGroup?.areas ?: emptyList()) }

    // Sub-area editing state
    var editingSubAreaIndex by remember { mutableStateOf<Int?>(null) }
    var editingSubAreaText by remember { mutableStateOf("") }
    var editingSubAreaError by remember { mutableStateOf<String?>(null) }

    // Sub-area delete confirmation state
    var subAreaToDelete by remember { mutableStateOf<String?>(null) }

    // Unified Override: Min Fare, Max Pickup, Max Drop, Max Fare
    var isOverride by remember {
        mutableStateOf(
            initialGroup?.let {
                it.overrideMinFare || it.overrideMaxPickupDistance || it.overrideMaxDropDistance || it.overrideMaxFare
            } ?: false
        )
    }
    var minFareText by remember {
        mutableStateOf(
            initialGroup?.minFareRupees?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }
    var maxPickupText by remember {
        mutableStateOf(
            initialGroup?.maxPickupDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }
    var maxDropText by remember {
        mutableStateOf(
            initialGroup?.maxDropDistanceKm?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }
    var maxFareText by remember {
        mutableStateOf(
            initialGroup?.maxFareRupees?.let {
                if (it % 1f == 0f) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }

    // Add sub-area handler with duplicate checking
    fun handleAddSubArea() {
        val trimmed = areaInput.trim()
        if (trimmed.isBlank()) {
            areaError = "Please enter an area name"
            Toast.makeText(context, "Please enter an area name", Toast.LENGTH_SHORT).show()
            return
        }
        val conflict = checkDuplicateSubAreaConflict(
            candidate = trimmed,
            currentList = areasList,
            allGoToGroups = allGoToGroups.filter { it.id != initialGroup?.id },
            allNoGoGroups = allNoGoGroups,
            isCandidateGoTo = true
        )
        if (conflict != null) {
            val msg = conflict.userMessage
            areaError = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return
        }
        areasList = areasList + trimmed
        areaInput = ""
        areaError = null
    }

    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialGroup == null) "Add GO TO Area Group" else "Edit GO TO Areas",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name (e.g. Home, Airport)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_goto_group_name")
                )

                // 2 & 3. GO TO Filters heading + Helper text
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "GO TO Filters",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Use Global filters or set custom limits for this area",
                        fontSize = 12.sp,
                        color = Slate500
                    )
                }

                // 4. ONE Use Global / Override toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Use Global",
                        fontSize = 13.sp,
                        fontWeight = if (!isOverride) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isOverride) PrimaryForest else Slate500
                    )
                    Switch(
                        checked = isOverride,
                        onCheckedChange = { isOverride = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest,
                            uncheckedThumbColor = Slate400,
                            uncheckedTrackColor = Slate200
                        ),
                        modifier = Modifier.testTag("switch_goto_filter_override")
                    )
                    Text(
                        text = "Override",
                        fontSize = 13.sp,
                        fontWeight = if (isOverride) FontWeight.Bold else FontWeight.Medium,
                        color = if (isOverride) PrimaryForest else Slate500
                    )
                }

                // 5. Four GO TO filter inputs
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth >= 360.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = minFareText,
                                    onValueChange = { input ->
                                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                        if (sanitized.count { it == '.' } <= 1) {
                                            minFareText = sanitized
                                        }
                                    },
                                    enabled = isOverride,
                                    label = { Text("Min Fare") },
                                    placeholder = { Text("e.g. 70 (Blank = disabled)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("input_area_min_fare")
                                )
                                OutlinedTextField(
                                    value = maxPickupText,
                                    onValueChange = { input ->
                                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                        if (sanitized.count { it == '.' } <= 1) {
                                            maxPickupText = sanitized
                                        }
                                    },
                                    enabled = isOverride,
                                    label = { Text("Max Pickup (km)") },
                                    placeholder = { Text("e.g. 0.8, 1.5 (Blank = disabled)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("input_area_max_pickup")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = maxDropText,
                                    onValueChange = { input ->
                                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                        if (sanitized.count { it == '.' } <= 1) {
                                            maxDropText = sanitized
                                        }
                                    },
                                    enabled = isOverride,
                                    label = { Text("Max Drop (km)") },
                                    placeholder = { Text("e.g. 15.0 (Blank = disabled)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("input_area_max_drop")
                                )
                                OutlinedTextField(
                                    value = maxFareText,
                                    onValueChange = { input ->
                                        val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                        if (sanitized.count { it == '.' } <= 1) {
                                            maxFareText = sanitized
                                        }
                                    },
                                    enabled = isOverride,
                                    label = { Text("Max Fare") },
                                    placeholder = { Text("e.g. 500 (Blank = no max limit)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("input_area_max_fare")
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = minFareText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) {
                                        minFareText = sanitized
                                    }
                                },
                                enabled = isOverride,
                                label = { Text("Min Fare") },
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
                            OutlinedTextField(
                                value = maxPickupText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) {
                                        maxPickupText = sanitized
                                    }
                                },
                                enabled = isOverride,
                                label = { Text("Max Pickup (km)") },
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
                            OutlinedTextField(
                                value = maxDropText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) {
                                        maxDropText = sanitized
                                    }
                                },
                                enabled = isOverride,
                                label = { Text("Max Drop (km)") },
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
                            OutlinedTextField(
                                value = maxFareText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) {
                                        maxFareText = sanitized
                                    }
                                },
                                enabled = isOverride,
                                label = { Text("Max Fare") },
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
                    }
                }

                HorizontalDivider(color = Slate200, thickness = 1.dp)

                // 6 & 7. Sub-Areas heading & Drag helper text
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (areasList.isNotEmpty()) "Sub-Areas (${areasList.size})" else "Sub-Areas",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (areasList.size >= 2) {
                        Text(
                            text = "Press & hold, then drag to reorder",
                            fontSize = 12.sp,
                            color = Slate500
                        )
                    }
                }

                // 8. Add Sub-Area Input Row
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = areaInput,
                            onValueChange = {
                                areaInput = it
                                if (areaError != null) areaError = null
                            },
                            label = { Text("Add Sub-Area Name") },
                            isError = areaError != null,
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_goto_subarea")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { handleAddSubArea() },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                            modifier = Modifier.testTag("btn_add_goto_subarea")
                        ) {
                            Text("Add", color = Color.White)
                        }
                    }
                    if (areaError != null) {
                        Text(
                            text = areaError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }

                // 9. Existing Sub-Area list with Drag-and-Drop Reorder, Edit, and Delete
                if (areasList.isNotEmpty()) {
                    DraggableSubAreaList(
                        areasList = areasList,
                        onAreasReordered = { areasList = it },
                        onEditSubArea = { index, area ->
                            editingSubAreaIndex = index
                            editingSubAreaText = area
                            editingSubAreaError = null
                        },
                        onDeleteSubArea = { area ->
                            subAreaToDelete = area
                        },
                        isNoGo = false,
                        scrollState = scrollState,
                        testTagPrefix = "subarea"
                    )
                }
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
                            isOverride,
                            isOverride,
                            isOverride,
                            isOverride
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

    // Sub-Area Editing Dialog
    if (editingSubAreaIndex != null) {
        AlertDialog(
            onDismissRequest = { editingSubAreaIndex = null },
            title = { Text("Edit Sub-Area", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editingSubAreaText,
                        onValueChange = {
                            editingSubAreaText = it
                            editingSubAreaError = null
                        },
                        label = { Text("Sub-Area Name") },
                        isError = editingSubAreaError != null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_edit_subarea")
                    )
                    if (editingSubAreaError != null) {
                        Text(
                            text = editingSubAreaError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = editingSubAreaText.trim()
                        val originalName = areasList.getOrNull(editingSubAreaIndex!!) ?: ""
                        if (trimmed.isBlank()) {
                            editingSubAreaError = "Please enter an area name"
                            Toast.makeText(context, "Please enter an area name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val conflict = checkDuplicateSubAreaConflict(
                            candidate = trimmed,
                            currentList = areasList,
                            allGoToGroups = allGoToGroups.filter { it.id != initialGroup?.id },
                            allNoGoGroups = allNoGoGroups,
                            excludeOriginalName = originalName,
                            isCandidateGoTo = true
                        )
                        if (conflict != null) {
                            val msg = conflict.userMessage
                            editingSubAreaError = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val updated = areasList.toMutableList()
                        updated[editingSubAreaIndex!!] = trimmed
                        areasList = updated
                        editingSubAreaIndex = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    modifier = Modifier.testTag("btn_save_edit_subarea")
                ) {
                    Text("Save", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingSubAreaIndex = null }) {
                    Text("Cancel", color = Slate600)
                }
            }
        )
    }

    // Sub-Area Deletion Confirmation Dialog
    if (subAreaToDelete != null) {
        AlertDialog(
            onDismissRequest = { subAreaToDelete = null },
            title = { Text("Delete Area", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete this area?") },
            confirmButton = {
                Button(
                    onClick = {
                        areasList = areasList.filter { it != subAreaToDelete }
                        subAreaToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("btn_confirm_delete_subarea")
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { subAreaToDelete = null },
                    modifier = Modifier.testTag("btn_cancel_delete_subarea")
                ) {
                    Text("Cancel", color = Slate600)
                }
            }
        )
    }
}

@Composable
private fun NoGoGroupDialog(
    initialGroup: NoGoGroup?,
    onDismiss: () -> Unit,
    allGoToGroups: List<GoToGroup> = emptyList(),
    allNoGoGroups: List<NoGoGroup> = emptyList(),
    onSave: (name: String, areas: List<String>, action: AreaAction) -> Unit
) {
    val context = LocalContext.current
    var groupName by remember { mutableStateOf(initialGroup?.name ?: "") }
    var areaInput by remember { mutableStateOf("") }
    var areaError by remember { mutableStateOf<String?>(null) }
    var areasList by remember { mutableStateOf(initialGroup?.areas ?: emptyList()) }

    // Sub-area editing state
    var editingSubAreaIndex by remember { mutableStateOf<Int?>(null) }
    var editingSubAreaText by remember { mutableStateOf("") }
    var editingSubAreaError by remember { mutableStateOf<String?>(null) }

    // Sub-area delete confirmation state
    var subAreaToDelete by remember { mutableStateOf<String?>(null) }

    // Add sub-area handler with duplicate checking
    fun handleAddSubArea() {
        val trimmed = areaInput.trim()
        if (trimmed.isBlank()) {
            areaError = "Please enter an area name"
            Toast.makeText(context, "Please enter an area name", Toast.LENGTH_SHORT).show()
            return
        }
        val conflict = checkDuplicateSubAreaConflict(
            candidate = trimmed,
            currentList = areasList,
            allGoToGroups = allGoToGroups,
            allNoGoGroups = allNoGoGroups.filter { it.id != initialGroup?.id },
            isCandidateGoTo = false
        )
        if (conflict != null) {
            val msg = conflict.userMessage
            areaError = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return
        }
        areasList = areasList + trimmed
        areaInput = ""
        areaError = null
    }

    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialGroup == null) "Add NO GO / Restricted Area" else "Edit NO GO Area / Restricted Area",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(scrollState),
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

                // Sub-Area Input Row
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = areaInput,
                            onValueChange = {
                                areaInput = it
                                if (areaError != null) areaError = null
                            },
                            label = { Text("Add Sub-Area Name") },
                            placeholder = { Text("e.g. Chandrayangutta") },
                            isError = areaError != null,
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_nogo_subarea")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { handleAddSubArea() },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                            modifier = Modifier.testTag("btn_add_nogo_subarea")
                        ) {
                            Text("Add", color = Color.White)
                        }
                    }
                    if (areaError != null) {
                        Text(
                            text = areaError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }

                // Added Sub-Areas List with Drag-and-Drop Reorder, Edit, and Delete
                if (areasList.isNotEmpty()) {
                    Text(
                        text = "Sub-Areas (${areasList.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Slate700
                    )
                    DraggableSubAreaList(
                        areasList = areasList,
                        onAreasReordered = { areasList = it },
                        onEditSubArea = { index, area ->
                            editingSubAreaIndex = index
                            editingSubAreaText = area
                            editingSubAreaError = null
                        },
                        onDeleteSubArea = { area ->
                            subAreaToDelete = area
                        },
                        isNoGo = true,
                        scrollState = scrollState,
                        testTagPrefix = "nogo_subarea"
                    )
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

    // Sub-Area Editing Dialog
    if (editingSubAreaIndex != null) {
        AlertDialog(
            onDismissRequest = { editingSubAreaIndex = null },
            title = { Text("Edit Sub-Area", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editingSubAreaText,
                        onValueChange = {
                            editingSubAreaText = it
                            editingSubAreaError = null
                        },
                        label = { Text("Sub-Area Name") },
                        isError = editingSubAreaError != null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_edit_nogo_subarea")
                    )
                    if (editingSubAreaError != null) {
                        Text(
                            text = editingSubAreaError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = editingSubAreaText.trim()
                        val originalName = areasList.getOrNull(editingSubAreaIndex!!) ?: ""
                        if (trimmed.isBlank()) {
                            editingSubAreaError = "Please enter an area name"
                            Toast.makeText(context, "Please enter an area name", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val conflict = checkDuplicateSubAreaConflict(
                            candidate = trimmed,
                            currentList = areasList,
                            allGoToGroups = allGoToGroups,
                            allNoGoGroups = allNoGoGroups.filter { it.id != initialGroup?.id },
                            excludeOriginalName = originalName,
                            isCandidateGoTo = false
                        )
                        if (conflict != null) {
                            val msg = conflict.userMessage
                            editingSubAreaError = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val updated = areasList.toMutableList()
                        updated[editingSubAreaIndex!!] = trimmed
                        areasList = updated
                        editingSubAreaIndex = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                    modifier = Modifier.testTag("btn_save_edit_nogo_subarea")
                ) {
                    Text("Save", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingSubAreaIndex = null }) {
                    Text("Cancel", color = Slate600)
                }
            }
        )
    }

    // Sub-Area Deletion Confirmation Dialog
    if (subAreaToDelete != null) {
        AlertDialog(
            onDismissRequest = { subAreaToDelete = null },
            title = { Text("Delete Area", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete this area?") },
            confirmButton = {
                Button(
                    onClick = {
                        areasList = areasList.filter { it != subAreaToDelete }
                        subAreaToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("btn_confirm_delete_nogo_subarea")
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { subAreaToDelete = null },
                    modifier = Modifier.testTag("btn_cancel_delete_nogo_subarea")
                ) {
                    Text("Cancel", color = Slate600)
                }
            }
        )
    }
}
