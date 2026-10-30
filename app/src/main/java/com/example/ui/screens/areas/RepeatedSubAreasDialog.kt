package com.example.ui.screens.areas

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.SavedAreaOwner
import com.example.model.findRepeatedSubAreas
import com.example.model.normalizeAreaName
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.PrimaryForest

/**
 * One compact list, no Review sub-screen or toggle switches.
 * Buttons delegate to the same persisted group ON/OFF handlers as the main Areas list.
 */
@Composable
fun RepeatedSubAreasDialog(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    onToggleGroup: (AreaGroupSearchSide, String, Boolean) -> Unit,
    onViewGroup: (SavedAreaOwner) -> Unit,
    onRequestRemove: (SavedAreaOwner, String) -> Unit,
    onDismiss: () -> Unit
) {
    var filter by remember { mutableIntStateOf(0) }
    val repeated = remember(goToGroups, noGoGroups) {
        findRepeatedSubAreas(goToGroups, noGoGroups)
    }
    val visible = repeated.filter { area ->
        val go = area.owners.count { it.side == AreaGroupSearchSide.GO_TO }
        val no = area.owners.count { it.side == AreaGroupSearchSide.NO_GO }
        when (filter) {
            1 -> go > 0 && no > 0
            2 -> go > 1
            3 -> no > 1
            else -> true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find Repeated Sub-Areas", fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "See where a name repeats. Tap ON/OFF to change that group only.",
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf("All", "GO TO ↔ NO GO", "GO TO ↔ GO TO", "NO GO ↔ NO GO")
                        .forEachIndexed { index, label ->
                            TextButton(onClick = { filter = index }) {
                                Text(
                                    label, fontSize = 11.sp,
                                    fontWeight = if (filter == index) FontWeight.Bold else FontWeight.Normal,
                                    color = if (filter == index) PrimaryForest else Color.Gray
                                )
                            }
                        }
                }
                Text("${visible.size} repeated Sub-Area${if (visible.size == 1) "" else "s"}",
                    fontSize = 11.sp)
                if (visible.isEmpty()) {
                    Text("No repeated Sub-Areas in this view.", fontSize = 12.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)
                            .testTag("repeated_subareas_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visible, key = { normalizeAreaName(it.name) }) { item ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${item.name} · ${item.owners.size} groups",
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                item.owners.forEach { owner ->
                                    val isGoTo = owner.side == AreaGroupSearchSide.GO_TO
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "${if (isGoTo) "GO TO" else "NO GO"} · ${owner.groupName}",
                                            fontSize = 11.sp,
                                            color = if (isGoTo) PrimaryForest else CrimsonRed,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = {
                                                onToggleGroup(owner.side, owner.groupId, !owner.isEnabled)
                                            },
                                            modifier = Modifier.testTag(
                                                "repeated_group_action_${owner.side}_${owner.groupId}"
                                            ),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (owner.isEnabled) {
                                                    if (isGoTo) PrimaryForest else CrimsonRed
                                                } else Color.Gray
                                            ),
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                                horizontal = 9.dp, vertical = 1.dp
                                            )
                                        ) {
                                            Text(if (owner.isEnabled) "ON" else "OFF", fontSize = 11.sp)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(onClick = { onViewGroup(owner) }) {
                                            Text("View", fontSize = 11.sp)
                                        }
                                        TextButton(onClick = { onRequestRemove(owner, item.name) }) {
                                            Text("Remove", color = CrimsonRed, fontSize = 11.sp)
                                        }
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
        modifier = Modifier.testTag("find_repeated_subareas_dialog")
    )
}
