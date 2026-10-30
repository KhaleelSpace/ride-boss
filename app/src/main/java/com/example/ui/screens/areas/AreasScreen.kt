package com.example.ui.screens.areas

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.CopyAll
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.model.findDuplicateSubAreaConflict
import com.example.model.findAreaGroupSaveConflict
import com.example.model.reorderSubArea
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AreaAction
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.SavedAreaOwner
import com.example.model.RideFilterConfig
import com.example.model.NoGoGroup
import com.example.model.findAreaGroupSearchMatches
import com.example.model.isDuplicateSubArea
import com.example.model.normalizeAreaName
import com.example.model.parseBulkSubAreaNames
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.*

/** Read-only GO TO summary of saved Normal filters; no Area-owned preferences. */
internal data class GoToNormalFilterSummary(
    val name: String,
    val enabled: Boolean,
    val minFare: Float?,
    val maxPickupKm: Float?,
    val maxDropKm: Float?
)

internal fun goToNormalFilterSummaries(config: RideFilterConfig): List<GoToNormalFilterSummary> =
    listOf(
        GoToNormalFilterSummary(
            name = "Main Filter",
            enabled = config.isMainFilterEnabled,
            minFare = config.fareFilterConfig.minFareRupees,
            maxPickupKm = config.distanceFilterConfig.maxPickupDistanceKm,
            maxDropKm = config.distanceFilterConfig.maxDropDistanceKm
        )
    ) + config.effectiveNormalFilters().mapIndexed { index, rule ->
        GoToNormalFilterSummary(
            name = "Filter ${index + 2}",
            enabled = rule.enabled,
            minFare = rule.minimumRupees,
            maxPickupKm = rule.maxPickupKm,
            maxDropKm = rule.maxDropKm
        )
    }

/** The Extra Amount family shares authoritative saved filterConfig with Ride Filters. */
internal data class GoToExtraFilterSummary(
    val name: String,
    val enabled: Boolean,
    val minExtra: Float?,
    val maxPickupKm: Float?,
    val maxDropKm: Float?
)

internal fun goToExtraFilterSummaries(config: RideFilterConfig): List<GoToExtraFilterSummary> =
    config.extraAmountFilters.mapIndexed { index, rule ->
        GoToExtraFilterSummary(
            name = "Extra Filter ${index + 1}",
            enabled = rule.enabled,
            minExtra = rule.minimumRupees,
            maxPickupKm = rule.maxPickupKm,
            maxDropKm = rule.maxDropKm
        )
    }

internal fun goToExtraFiltersMasterStatus(config: RideFilterConfig): String =
    if (config.extraAmountFilters.isNotEmpty() && config.extraAmountFilters.all { it.enabled })
        "All Extra Filters · ON"
    else "All Extra Filters · OFF"

// This label and the individual filter rows are recomputed from the same saved config.
internal fun goToMultipleFiltersMasterStatus(config: RideFilterConfig): String =
    if (config.effectiveNormalFilters().isNotEmpty() &&
        config.effectiveNormalFilters().all { it.enabled })
        "All Multiple Filters · ON"
    else "All Multiple Filters · OFF"

@Composable
fun AreasScreen(
    goToGroups: List<GoToGroup>,
    noGoAreas: List<NoGoGroup>,
    filterConfig: RideFilterConfig,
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
    onReorderGoToGroups: (List<String>) -> Unit,
    onCreateNoGoGroup: (name: String, areas: List<String>, action: AreaAction) -> Unit,
    onUpdateNoGoGroup: (NoGoGroup) -> Unit,
    onDeleteNoGoGroup: (String) -> Unit,
    onToggleNoGoGroup: (String, Boolean) -> Unit,
    onReorderNoGoGroups: (List<String>) -> Unit,
    onToggleGoToMaster: (Boolean) -> Unit,
    onToggleNoGoMaster: (Boolean) -> Unit,
    onCopyGroupToOpposite: (AreaGroupSearchSide, String, Boolean) -> Unit,
    onRemoveRepeatedSubArea: (AreaGroupSearchSide, String, String) -> Unit,
    onValidationError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var showAddNoGoDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<GoToGroup?>(null) }
    var editingNoGo by remember { mutableStateOf<NoGoGroup?>(null) }
    var itemToDelete by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showRepeatedSubAreas by remember { mutableStateOf(false) }
    var showSubAreaSearch by remember { mutableStateOf(false) }
    var copyRequest by remember { mutableStateOf<Pair<AreaGroupSearchSide, String>?>(null) }
    var removalRequest by remember { mutableStateOf<Pair<SavedAreaOwner, String>?>(null) }
    var areaSearchQuery by remember { mutableStateOf("") }

    val areaSearchMatches = remember(areaSearchQuery, goToGroups, noGoAreas) {
        findAreaGroupSearchMatches(
            query = areaSearchQuery,
            goToGroups = goToGroups,
            noGoGroups = noGoAreas
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("areas_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Compact shared GO TO / NO GO controls: keep the group list prominent.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(PrimaryForest)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Area Preferences",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "AREA RULES",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForest
                            )
                        }
                        Text(
                            text = "GO TO: Preferred drops • NO GO: Blocked drops.",
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            color = Slate600
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))

                // Keep full-size 48dp tap targets while removing surrounding whitespace.
                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = PrimaryForest,
                    modifier = Modifier
                        .height(48.dp)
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
                        modifier = Modifier.height(48.dp).testTag("tab_goto")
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
                        modifier = Modifier.height(48.dp).testTag("tab_nogo")
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))

                // Master means all individual switches ON, not a temporary pause.
                val selectedGoTo = selectedTabIndex == 0
                val states = if (selectedGoTo) goToGroups.map { it.isEnabled }
                    else noGoAreas.map { it.isEnabled }
                val masterOn = states.isNotEmpty() && states.all { it }
                val activeCount = if (selectedGoTo) goToGroups.count { it.isEnabled }
                    else noGoAreas.count { it.isEnabled }
                val totalCount = if (selectedGoTo) goToGroups.size else noGoAreas.size
                val masterColor = if (selectedGoTo) PrimaryForest else CrimsonRed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .testTag(if (selectedGoTo) "go_to_master_row" else "no_go_master_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (selectedGoTo) "All GO TO Groups" else "All NO GO Groups",
                                color = masterColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$activeCount/$totalCount Active",
                                color = Slate500,
                                fontSize = 11.sp,
                                modifier = Modifier.testTag(
                                    if (selectedGoTo) "go_to_master_status" else "no_go_master_status"
                                )
                            )
                        }
                        Text(
                            text = if (selectedGoTo) {
                                "Turn all GO TO groups ON or OFF."
                            } else {
                                "Turn all NO GO groups ON or OFF."
                            },
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = Slate500,
                            modifier = Modifier.testTag(
                                if (selectedGoTo) "go_to_master_helper" else "no_go_master_helper"
                            )
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = masterOn,
                        onCheckedChange = { checked ->
                            // Fresh Room/DataStore conflict audit runs before the bulk write.
                            if (selectedGoTo) onToggleGoToMaster(checked)
                            else onToggleNoGoMaster(checked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = masterColor,
                            checkedThumbColor = Color.White
                        ),
                        modifier = Modifier.testTag(
                            if (selectedGoTo) "go_to_master_switch" else "no_go_master_switch"
                        )
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))

                // Compact, equal-width touch targets fit narrow Android screens.
                // Both search actions inspect GO TO and NO GO regardless of selected tab.
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("area_find_action_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            showSubAreaSearch = !showSubAreaSearch
                            if (!showSubAreaSearch) areaSearchQuery = ""
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            .testTag("find_sub_area_button"),
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 5.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = masterColor
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (showSubAreaSearch) "Close Search" else "Find Sub-Area",
                            fontSize = 11.sp,
                            maxLines = 2,
                            lineHeight = 13.sp,
                            color = masterColor
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showSubAreaSearch = false
                            areaSearchQuery = ""
                            showRepeatedSubAreas = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            .testTag("find_repeated_subareas_button"),
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 5.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CopyAll,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = masterColor
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Find Repeated",
                            fontSize = 11.sp,
                            maxLines = 2,
                            lineHeight = 13.sp,
                            color = masterColor
                        )
                    }
                }

                // Existing search and group navigation remain unchanged when expanded.
                if (showSubAreaSearch) {
                    Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, NaturalSageBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = areaSearchQuery,
                        onValueChange = { areaSearchQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .semantics { contentDescription = "Find Sub-Area" }
                            .testTag("input_area_search"),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (areaSearchQuery.isEmpty()) {
                                    Text(
                                        text = if (selectedGoTo) {
                                            "Find Sub-Area (e.g. Charminar)"
                                        } else {
                                            "Find Sub-Area (e.g. Golconda)"
                                        },
                                        fontSize = 13.sp,
                                        color = Slate500
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }

                if (areaSearchQuery.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))

                    if (areaSearchMatches.isEmpty()) {
                        Text(
                            text = "No matching area found",
                            fontSize = 11.sp,
                            color = Slate500,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("area_search_empty")
                        )
                    } else {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("area_search_results"),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                                width = 1.dp
                            )
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .padding(vertical = 4.dp)
                            ) {
                                items(
                                    items = areaSearchMatches,
                                    key = { match -> "${match.side}_${match.groupId}" }
                                ) { match ->
                                    val sideLabel = if (match.side == AreaGroupSearchSide.GO_TO) "GO TO" else "NO GO"
                                    val stateLabel = if (match.isEnabled) "ON" else "OFF"
                                    val sideColor = if (match.side == AreaGroupSearchSide.GO_TO) PrimaryForest else CrimsonRed

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                when (match.side) {
                                                    AreaGroupSearchSide.GO_TO -> {
                                                        goToGroups.firstOrNull { it.id == match.groupId }?.let { group ->
                                                            selectedTabIndex = 0
                                                            editingGroup = group
                                                        }
                                                    }
                                                    AreaGroupSearchSide.NO_GO -> {
                                                        noGoAreas.firstOrNull { it.id == match.groupId }?.let { group ->
                                                            selectedTabIndex = 1
                                                            editingNoGo = group
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("area_search_result_${match.groupId}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$sideLabel · ${match.groupName} · $stateLabel",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = sideColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                } // end expandable Find Sub-Area search
            }

            Text(
                text = "Press & hold, then Drag & reorder",
                fontSize = 10.sp,
                color = Slate500,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 0.dp)
                    .testTag("area_group_reorder_helper")
            )
            Spacer(modifier = Modifier.height(3.dp))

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
                    DraggableAreaGroupList(
                        items = goToGroups,
                        keyOf = { it.id },
                        onOrderCommitted = onReorderGoToGroups,
                        testTagPrefix = "goto_group"
                    ) { group, cardModifier, dragHandleModifier ->
                        GoToGroupCard(
                            group = group,
                            onToggle = { isChecked ->
                                onToggleGoToGroup(group.id, isChecked)
                            },
                            onEdit = { editingGroup = group },
                            onDelete = { itemToDelete = Pair(group.id, true) },
                            onCopy = { copyRequest = AreaGroupSearchSide.GO_TO to group.id },
                            modifier = cardModifier,
                            dragHandleModifier = dragHandleModifier
                        )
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
                    DraggableAreaGroupList(
                        items = noGoAreas,
                        keyOf = { it.id },
                        onOrderCommitted = onReorderNoGoGroups,
                        testTagPrefix = "nogo_group"
                    ) { area, cardModifier, dragHandleModifier ->
                        NoGoGroupCard(
                            group = area,
                            onToggle = { isChecked ->
                                onToggleNoGoGroup(area.id, isChecked)
                            },
                            onEdit = { editingNoGo = area },
                            onDelete = { itemToDelete = Pair(area.id, false) },
                            onCopy = { copyRequest = AreaGroupSearchSide.NO_GO to area.id },
                            modifier = cardModifier,
                            dragHandleModifier = dragHandleModifier
                        )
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
            filterConfig = filterConfig,
            onValidationError = onValidationError,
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
                            maxFareRupees = null,
                            overrideMaxPickupDistance = oMaxP,
                            overrideMaxDropDistance = oMaxD,
                            overrideMinFare = oMinF,
                            overrideMaxFare = false
                        )
                    )
                } else {
                    onCreateGoToGroup(name, areas, maxP, maxD, minF, null, oMaxP, oMaxD, oMinF, false)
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
            filterConfig = filterConfig,
            onValidationError = onValidationError,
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

    if (showRepeatedSubAreas) {
        RepeatedSubAreasDialog(
            goToGroups = goToGroups,
            noGoGroups = noGoAreas,
            onToggleGroup = { side, id, enabled ->
                if (side == AreaGroupSearchSide.GO_TO) onToggleGoToGroup(id, enabled)
                else onToggleNoGoGroup(id, enabled)
            },
            onViewGroup = { owner ->
                showRepeatedSubAreas = false
                if (owner.side == AreaGroupSearchSide.GO_TO) {
                    goToGroups.firstOrNull { it.id == owner.groupId }?.let {
                        selectedTabIndex = 0
                        editingGroup = it
                    }
                } else {
                    noGoAreas.firstOrNull { it.id == owner.groupId }?.let {
                        selectedTabIndex = 1
                        editingNoGo = it
                    }
                }
            },
            onRequestRemove = { owner, name ->
                showRepeatedSubAreas = false
                removalRequest = owner to name
            },
            onDismiss = { showRepeatedSubAreas = false }
        )
    }

    removalRequest?.let { (owner, name) ->
        AreaSubAreaRemovalDialog(
            owner = owner,
            subArea = name,
            onConfirm = {
                onRemoveRepeatedSubArea(owner.side, owner.groupId, name)
                removalRequest = null
            },
            onDismiss = { removalRequest = null }
        )
    }

    copyRequest?.let { (side, groupId) ->
        val source = if (side == AreaGroupSearchSide.GO_TO) goToGroups.firstOrNull { it.id == groupId }
        else null
        val noGoSource = if (side == AreaGroupSearchSide.NO_GO) noGoAreas.firstOrNull { it.id == groupId }
        else null
        val name = source?.name ?: noGoSource?.name
        val areaCount = source?.areas?.size ?: noGoSource?.areas?.size ?: 0
        val destinationStates = if (name == null) emptyList<Boolean>()
        else if (side == AreaGroupSearchSide.GO_TO) noGoAreas
            .filter { normalizeAreaName(it.name) == normalizeAreaName(name) }.map { it.isEnabled }
        else goToGroups
            .filter { normalizeAreaName(it.name) == normalizeAreaName(name) }.map { it.isEnabled }
        AreaGroupCopyDialog(
            sourceName = name,
            sourceSide = side,
            areaCount = areaCount,
            matchingTargetEnabledStates = destinationStates,
            onCopy = {
                onCopyGroupToOpposite(side, groupId, false)
                copyRequest = null
            },
            onMerge = {
                onCopyGroupToOpposite(side, groupId, true)
                copyRequest = null
            },
            onDismiss = { copyRequest = null }
        )
    }

}

@Composable
private fun <T> DraggableAreaGroupList(
    items: List<T>,
    keyOf: (T) -> String,
    onOrderCommitted: (List<String>) -> Unit,
    testTagPrefix: String,
    itemContent: @Composable (T, Modifier, Modifier) -> Unit
) {
    var displayItems by remember { mutableStateOf(items) }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var orderChanged by remember { mutableStateOf(false) }
    var pendingOrderIds by remember { mutableStateOf<List<String>?>(null) }
    val itemHeightsPx = remember { mutableStateMapOf<String, Float>() }
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    var containerBounds by remember { mutableStateOf<Rect?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var autoScrollJob by remember { mutableStateOf<Job?>(null) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }

    val currentItems by rememberUpdatedState(items)
    val currentKeyOf by rememberUpdatedState(keyOf)
    val currentOnOrderCommitted by rememberUpdatedState(onOrderCommitted)
    val spacingPx = with(density) { 12.dp.toPx() }
    val defaultItemHeightPx = with(density) { 140.dp.toPx() }

    LaunchedEffect(items) {
        val externalIds = items.map { keyOf(it) }
        val pending = pendingOrderIds

        when {
            pending == null -> displayItems = items
            externalIds == pending -> {
                displayItems = items
                pendingOrderIds = null
            }
            externalIds.toSet() != pending.toSet() -> {
                // A group was added/deleted while an order update was pending.
                displayItems = items
                pendingOrderIds = null
            }
            else -> {
                // Preserve the locally-dragged order while refreshing each group's
                // latest data (including isEnabled), so direct toggle changes are
                // reflected immediately even before the persisted order re-emits.
                val latestById = items.associateBy { keyOf(it) }
                displayItems = displayItems.mapNotNull { displayed ->
                    latestById[keyOf(displayed)]
                }
            }
        }
    }

    fun moveDraggedItemIfNeeded() {
        val activeKey = draggedKey ?: return
        var list = displayItems
        var currentIndex = list.indexOfFirst { currentKeyOf(it) == activeKey }
        if (currentIndex == -1) return

        while (currentIndex < list.lastIndex) {
            val currentId = currentKeyOf(list[currentIndex])
            val nextId = currentKeyOf(list[currentIndex + 1])
            val currentHeight = itemHeightsPx[currentId] ?: defaultItemHeightPx
            val nextHeight = itemHeightsPx[nextId] ?: defaultItemHeightPx
            val centerDistance = (currentHeight + nextHeight) / 2f + spacingPx
            if (dragOffsetY <= centerDistance) break

            val mutable = list.toMutableList()
            val moved = mutable.removeAt(currentIndex)
            mutable.add(currentIndex + 1, moved)
            list = mutable
            displayItems = mutable
            currentIndex += 1
            dragOffsetY -= centerDistance
            orderChanged = true
        }

        while (currentIndex > 0) {
            val currentId = currentKeyOf(list[currentIndex])
            val previousId = currentKeyOf(list[currentIndex - 1])
            val currentHeight = itemHeightsPx[currentId] ?: defaultItemHeightPx
            val previousHeight = itemHeightsPx[previousId] ?: defaultItemHeightPx
            val centerDistance = (currentHeight + previousHeight) / 2f + spacingPx
            if (dragOffsetY >= -centerDistance) break

            val mutable = list.toMutableList()
            val moved = mutable.removeAt(currentIndex)
            mutable.add(currentIndex - 1, moved)
            list = mutable
            displayItems = mutable
            currentIndex -= 1
            dragOffsetY += centerDistance
            orderChanged = true
        }
    }

    fun startOrUpdateAutoScroll(speed: Float) {
        autoScrollSpeed = speed
        if (speed == 0f) {
            autoScrollJob?.cancel()
            autoScrollJob = null
            return
        }

        if (autoScrollJob == null || autoScrollJob?.isActive == false) {
            autoScrollJob = coroutineScope.launch {
                while (isActive && draggedKey != null) {
                    val currentSpeed = autoScrollSpeed
                    if (currentSpeed == 0f) break
                    if (currentSpeed < 0f && !scrollState.canScrollBackward) break
                    if (currentSpeed > 0f && !scrollState.canScrollForward) break

                    val scrolled = scrollState.scrollBy(currentSpeed)
                    if (scrolled != 0f) {
                        dragOffsetY += scrolled
                        moveDraggedItemIfNeeded()
                    }
                    delay(16)
                }
                autoScrollJob = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .onGloballyPositioned { coordinates ->
                containerBounds = coordinates.boundsInWindow()
            }
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        displayItems.forEach { item ->
            val itemKey = currentKeyOf(item)
            androidx.compose.runtime.key(itemKey) {
                val isDragging = draggedKey == itemKey
                var itemTopInWindow by remember(itemKey) { mutableFloatStateOf(0f) }

                val cardModifier = Modifier
                    .zIndex(if (isDragging) 10f else 1f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        shadowElevation = if (isDragging) with(density) { 8.dp.toPx() } else 0f
                        shape = RoundedCornerShape(14.dp)
                        clip = false
                    }
                    .onGloballyPositioned { coordinates ->
                        itemHeightsPx[itemKey] = coordinates.size.height.toFloat()
                        itemTopInWindow = coordinates.positionInWindow().y
                    }

                // Keep drag gesture handling away from Edit/Delete/Switch so those
                // controls remain directly clickable. Long-press the group identity
                // area (icon/name/count) to start reordering the whole card.
                val dragHandleModifier = Modifier
                    .testTag("${testTagPrefix}_drag_target_${itemKey}")
                    .pointerInput(itemKey) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggedKey = itemKey
                                dragOffsetY = 0f
                                orderChanged = false
                                autoScrollSpeed = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetY += dragAmount.y
                                moveDraggedItemIfNeeded()

                                val bounds = containerBounds
                                if (bounds != null && bounds.height > 0f) {
                                    val pointerWindowY = itemTopInWindow + dragOffsetY + change.position.y
                                    val edgeMargin = with(density) { 80.dp.toPx() }
                                    val topZone = bounds.top + edgeMargin
                                    val bottomZone = bounds.bottom - edgeMargin

                                    if (pointerWindowY < topZone && scrollState.canScrollBackward) {
                                        val fraction = ((topZone - pointerWindowY) / edgeMargin).coerceIn(0.1f, 1f)
                                        startOrUpdateAutoScroll(-(12f + fraction * 26f))
                                    } else if (pointerWindowY > bottomZone && scrollState.canScrollForward) {
                                        val fraction = ((pointerWindowY - bottomZone) / edgeMargin).coerceIn(0.1f, 1f)
                                        startOrUpdateAutoScroll(12f + fraction * 26f)
                                    } else {
                                        startOrUpdateAutoScroll(0f)
                                    }
                                }
                            },
                            onDragEnd = {
                                startOrUpdateAutoScroll(0f)
                                if (orderChanged) {
                                    val orderedIds = displayItems.map { currentKeyOf(it) }
                                    pendingOrderIds = orderedIds
                                    currentOnOrderCommitted(orderedIds)
                                }
                                draggedKey = null
                                dragOffsetY = 0f
                                orderChanged = false
                            },
                            onDragCancel = {
                                startOrUpdateAutoScroll(0f)
                                displayItems = currentItems
                                draggedKey = null
                                dragOffsetY = 0f
                                orderChanged = false
                            }
                        )
                    }

                itemContent(item, cardModifier, dragHandleModifier)
            }
        }

        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun GoToGroupCard(
    group: GoToGroup,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = dragHandleModifier.weight(1f)
                ) {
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
                    IconButton(onClick = onCopy, modifier = Modifier.size(32.dp).testTag("copy_area_group")) {
                        Icon(imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Group", tint = Slate600,
                            modifier = Modifier.size(17.dp))
                    }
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

            val hasOverride = group.overrideMinFare || group.overrideMaxPickupDistance || group.overrideMaxDropDistance
            val filterStatus = if (hasOverride) "Settings: Custom" else "Settings: Filters"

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
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = dragHandleModifier.weight(1f)
                ) {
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
                    IconButton(onClick = onCopy, modifier = Modifier.size(32.dp).testTag("copy_area_group")) {
                        Icon(imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Group", tint = Slate600,
                            modifier = Modifier.size(17.dp))
                    }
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
    filterConfig: RideFilterConfig,
    onValidationError: (String) -> Unit,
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

    // Filter Settings = all active override flags false. Legacy Max Fare no longer selects custom mode.
    var isOverride by remember {
        mutableStateOf(
            initialGroup?.let {
                it.overrideMinFare || it.overrideMaxPickupDistance || it.overrideMaxDropDistance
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
    // Add one or many pasted sub-areas while preserving duplicate/cross-category rules.
    fun handleAddSubArea() {
        val candidates = parseBulkSubAreaNames(areaInput)
        if (candidates.isEmpty()) {
            areaError = "Please enter one or more area names"
            Toast.makeText(context, "Please enter one or more area names", Toast.LENGTH_SHORT).show()
            return
        }

        var updatedAreas = areasList
        var skippedCount = 0
        var firstConflictMessage: String? = null
        var firstAdvisory: String? = null

        candidates.forEach { candidate ->
            val conflict = findDuplicateSubAreaConflict(
                candidate = candidate,
                currentList = updatedAreas,
                allGoToGroups = allGoToGroups.filter { it.id != initialGroup?.id },
                allNoGoGroups = allNoGoGroups,
                isCandidateGoTo = true,
                oppositeMasterEnabled = filterConfig.noGoGroupsMasterEnabled
            )
            if (conflict?.isBlocking != true) {
                updatedAreas = updatedAreas + candidate
                if (conflict != null && firstAdvisory == null) firstAdvisory = conflict.userMessage
            } else {
                skippedCount += 1
                if (firstConflictMessage == null) firstConflictMessage = conflict.userMessage
            }
        }

        val addedCount = updatedAreas.size - areasList.size
        if (addedCount == 0) {
            val msg = firstConflictMessage ?: "No new Sub-Areas to add"
            areaError = msg
            onValidationError(msg)
            return
        }

        areasList = updatedAreas
        areaInput = ""
        areaError = if (skippedCount > 0) {
            "Added $addedCount Sub-Area${if (addedCount == 1) "" else "s"}; skipped $skippedCount duplicate/conflicting ${if (skippedCount == 1) "entry" else "entries"}"
        } else {
            null
        }

        (firstConflictMessage ?: firstAdvisory)?.let(onValidationError)
        if ((candidates.size > 1 || skippedCount > 0) &&
            firstConflictMessage == null && firstAdvisory == null) {
            val message = buildString {
                append("Added $addedCount Sub-Area")
                if (addedCount != 1) append("s")
                if (skippedCount > 0) append("; skipped $skippedCount duplicate/conflicting ${if (skippedCount == 1) "entry" else "entries"}")
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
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
                        text = "Use your filter settings or set different rules for this area.",
                        fontSize = 12.sp,
                        color = Slate500
                    )
                }

                // 4. Simple Home/Custom setting choice for drivers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { isOverride = false },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("btn_use_main_settings"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isOverride) PrimaryForest else Slate200,
                            contentColor = if (!isOverride) Color.White else PrimaryForestDark
                        )
                    ) {
                        Text(
                            text = "USE FILTER SETTINGS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }

                    Button(
                        onClick = { isOverride = true },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("btn_set_area_settings"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isOverride) PrimaryForest else Slate200,
                            contentColor = if (isOverride) Color.White else PrimaryForestDark
                        )
                    ) {
                        Text(
                            text = "CUSTOM AREA SETTINGS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                }

                // Read-only live saved Main, Multiple and Extra filters; no Area-owned fields.
                if (!isOverride) {
                    fun displayFare(value: Float?): String = value?.let { "₹${it.toInt()}" } ?: "—"
                    fun displayKm(value: Float?): String = value?.let { "${it} km" } ?: "—"

                    val configuredFilters = goToNormalFilterSummaries(filterConfig)
                    val configuredExtraFilters = goToExtraFilterSummaries(filterConfig)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(NaturalSageContainer, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Orders matching any enabled filter will be accepted for this GO TO Area.",
                            fontSize = 11.sp,
                            color = Slate600
                        )
                        Text(
                            text = "Manage filter values from Home or Filters.",
                            fontSize = 11.sp,
                            color = Slate600
                        )
                        Text(
                            text = goToMultipleFiltersMasterStatus(filterConfig),
                            fontSize = 11.sp,
                            color = Slate600,
                            modifier = Modifier.testTag("go_to_multiple_filters_master_status")
                        )
                        Text(
                            text = "Min Fare  •  Max Pickup  •  Max Drop",
                            fontSize = 11.sp,
                            color = Slate600
                        )
                        configuredFilters.forEach { filter ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${filter.name} · ${if (filter.enabled) "ON" else "OFF"}",
                                    modifier = Modifier.weight(1f),
                                    fontSize = 11.sp,
                                    color = if (filter.enabled) PrimaryForest else Slate500
                                )
                                Text(
                                    text = "${displayFare(filter.minFare)} · ${displayKm(filter.maxPickupKm)} · ${displayKm(filter.maxDropKm)}",
                                    fontSize = 11.sp,
                                    color = if (filter.enabled) NaturalTextPrimary else Slate500
                                )
                            }
                        }
                        Text(
                            text = goToExtraFiltersMasterStatus(filterConfig),
                            fontSize = 11.sp,
                            color = Slate600,
                            modifier = Modifier.testTag("go_to_extra_filters_master_status")
                        )
                        if (configuredExtraFilters.isNotEmpty()) {
                            Text(
                                text = "Min Green +₹ Extra  •  Max Pickup  •  Max Drop",
                                fontSize = 11.sp,
                                color = Slate600
                            )
                        }
                        configuredExtraFilters.forEachIndexed { index, filter ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .testTag("go_to_extra_filter_${index + 1}"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${filter.name} · ${if (filter.enabled) "ON" else "OFF"}",
                                    modifier = Modifier.weight(1f),
                                    fontSize = 11.sp,
                                    color = if (filter.enabled) PrimaryForest else Slate500
                                )
                                Text(
                                    text = "${displayFare(filter.minExtra)} · ${displayKm(filter.maxPickupKm)} · ${displayKm(filter.maxDropKm)}",
                                    fontSize = 11.sp,
                                    color = if (filter.enabled) NaturalTextPrimary else Slate500
                                )
                            }
                        }
                    }
                } else {
                    // CUSTOM AREA SETTINGS: exactly the same three criteria as a normal filter.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = minFareText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) minFareText = sanitized
                                },
                                label = { Text("Min Fare", fontSize = 11.sp) },
                                placeholder = { Text("70", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("input_area_min_fare")
                            )
                            OutlinedTextField(
                                value = maxPickupText,
                                onValueChange = { input ->
                                    val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                    if (sanitized.count { it == '.' } <= 1) maxPickupText = sanitized
                                },
                                label = { Text("Max Pickup", fontSize = 11.sp) },
                                placeholder = { Text("0.8 km", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("input_area_max_pickup")
                            )
                        }
                        OutlinedTextField(
                            value = maxDropText,
                            onValueChange = { input ->
                                val sanitized = input.filter { ch -> ch.isDigit() || ch == '.' }
                                if (sanitized.count { it == '.' } <= 1) maxDropText = sanitized
                            },
                            label = { Text("Max Drop", fontSize = 11.sp) },
                            placeholder = { Text("5 km", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag("input_area_max_drop")
                        )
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
                            label = { Text("Add Sub-Area Name(s)") },
                            placeholder = { Text("Paste one or many: Mecca Masjid, Birla Mandir - John Church") },
                            isError = areaError != null,
                            singleLine = false,
                            maxLines = 3,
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
                    } else {
                        Text(
                            text = "Bulk paste supported: comma, line break, semicolon, pipe, bullet, or spaced dash ( - ).",
                            color = Slate500,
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
                        val conflict = findAreaGroupSaveConflict(
                            candidateAreas = areasList,
                            originalAreas = initialGroup?.areas ?: emptyList(),
                            allGoToGroups = allGoToGroups.filter { it.id != initialGroup?.id },
                            allNoGoGroups = allNoGoGroups,
                            isCandidateGoTo = true,
                            oppositeMasterEnabled = filterConfig.noGoGroupsMasterEnabled
                        )
                        if (conflict?.isBlocking == true) {
                            onValidationError(conflict.userMessage)
                            return@Button
                        }
                        val parsedMaxPickup = maxPickupText.trim().toFloatOrNull()
                        val parsedMaxDrop = maxDropText.trim().toFloatOrNull()
                        val parsedMinFare = minFareText.trim().toFloatOrNull()
                        onSave(
                            groupName,
                            areasList,
                            parsedMaxPickup,
                            parsedMaxDrop,
                            parsedMinFare,
                            null,
                            isOverride,
                            isOverride,
                            isOverride,
                            false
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
                        val conflict = findDuplicateSubAreaConflict(
                            candidate = trimmed,
                            currentList = areasList,
                            allGoToGroups = allGoToGroups.filter { it.id != initialGroup?.id },
                            allNoGoGroups = allNoGoGroups,
                            excludeOriginalName = originalName,
                            isCandidateGoTo = true,
                            oppositeMasterEnabled = filterConfig.noGoGroupsMasterEnabled
                        )
                        if (conflict?.isBlocking == true) {
                            val msg = conflict.userMessage
                            editingSubAreaError = msg
                            onValidationError(msg)
                            return@Button
                        }
                        if (conflict != null) onValidationError(conflict.userMessage)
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
    filterConfig: RideFilterConfig,
    onValidationError: (String) -> Unit,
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

    // Add one or many pasted sub-areas while preserving duplicate/cross-category rules.
    fun handleAddSubArea() {
        val candidates = parseBulkSubAreaNames(areaInput)
        if (candidates.isEmpty()) {
            areaError = "Please enter one or more area names"
            Toast.makeText(context, "Please enter one or more area names", Toast.LENGTH_SHORT).show()
            return
        }

        var updatedAreas = areasList
        var skippedCount = 0
        var firstConflictMessage: String? = null
        var firstAdvisory: String? = null

        candidates.forEach { candidate ->
            val conflict = findDuplicateSubAreaConflict(
                candidate = candidate,
                currentList = updatedAreas,
                allGoToGroups = allGoToGroups,
                allNoGoGroups = allNoGoGroups.filter { it.id != initialGroup?.id },
                isCandidateGoTo = false,
                oppositeMasterEnabled = filterConfig.goToGroupsMasterEnabled
            )
            if (conflict?.isBlocking != true) {
                updatedAreas = updatedAreas + candidate
                if (conflict != null && firstAdvisory == null) firstAdvisory = conflict.userMessage
            } else {
                skippedCount += 1
                if (firstConflictMessage == null) firstConflictMessage = conflict.userMessage
            }
        }

        val addedCount = updatedAreas.size - areasList.size
        if (addedCount == 0) {
            val msg = firstConflictMessage ?: "No new Sub-Areas to add"
            areaError = msg
            onValidationError(msg)
            return
        }

        areasList = updatedAreas
        areaInput = ""
        areaError = if (skippedCount > 0) {
            "Added $addedCount Sub-Area${if (addedCount == 1) "" else "s"}; skipped $skippedCount duplicate/conflicting ${if (skippedCount == 1) "entry" else "entries"}"
        } else {
            null
        }

        (firstConflictMessage ?: firstAdvisory)?.let(onValidationError)
        if ((candidates.size > 1 || skippedCount > 0) &&
            firstConflictMessage == null && firstAdvisory == null) {
            val message = buildString {
                append("Added $addedCount Sub-Area")
                if (addedCount != 1) append("s")
                if (skippedCount > 0) append("; skipped $skippedCount duplicate/conflicting ${if (skippedCount == 1) "entry" else "entries"}")
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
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
                            label = { Text("Add Sub-Area Name(s)") },
                            placeholder = { Text("Paste one or many: Bandhpet, Rukawatpet - Seemaguda") },
                            isError = areaError != null,
                            singleLine = false,
                            maxLines = 3,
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
                    } else {
                        Text(
                            text = "Bulk paste supported: comma, line break, semicolon, pipe, bullet, or spaced dash ( - ).",
                            color = Slate500,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                }

                // Added Sub-Areas List with Drag-and-Drop Reorder, Edit, and Delete
                if (areasList.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Sub-Areas (${areasList.size})",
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
                        val conflict = findAreaGroupSaveConflict(
                            candidateAreas = areasList,
                            originalAreas = initialGroup?.areas ?: emptyList(),
                            allGoToGroups = allGoToGroups,
                            allNoGoGroups = allNoGoGroups.filter { it.id != initialGroup?.id },
                            isCandidateGoTo = false,
                            oppositeMasterEnabled = filterConfig.goToGroupsMasterEnabled
                        )
                        if (conflict?.isBlocking == true) {
                            onValidationError(conflict.userMessage)
                            return@Button
                        }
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
                        val conflict = findDuplicateSubAreaConflict(
                            candidate = trimmed,
                            currentList = areasList,
                            allGoToGroups = allGoToGroups,
                            allNoGoGroups = allNoGoGroups.filter { it.id != initialGroup?.id },
                            excludeOriginalName = originalName,
                            isCandidateGoTo = false,
                            oppositeMasterEnabled = filterConfig.goToGroupsMasterEnabled
                        )
                        if (conflict?.isBlocking == true) {
                            val msg = conflict.userMessage
                            editingSubAreaError = msg
                            onValidationError(msg)
                            return@Button
                        }
                        if (conflict != null) onValidationError(conflict.userMessage)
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
