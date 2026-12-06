package com.example.ui.screens.areas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.SavedAreaOwner
import com.example.model.findAllSubAreasForReview
import com.example.model.filterSubAreasForReview
import com.example.model.normalizeAreaNameCrossCategory
import com.example.model.normalizeAreaName
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.PrimaryForest

/**
 * One compact Find & Review screen for both tabs.
 * Repeated Only is the default; All Areas searches even single-occurrence names.
 * No changes occur until an explicit ON/OFF, View, or confirmed Remove action.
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
    var repeatedOnly by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    val allAreas = remember(goToGroups, noGoGroups) {
        findAllSubAreasForReview(goToGroups, noGoGroups)
    }
    val searchKey = normalizeAreaNameCrossCategory(searchQuery)
    val visible = remember(allAreas, repeatedOnly, searchKey) {
        filterSubAreasForReview(allAreas, searchQuery, repeatedOnly)
    }
    // Keep the dialog usable in short phone windows and with large display fonts.
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.36f)
        .dp.coerceAtLeast(112.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & Review Sub-Areas", fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search any Sub-Area") },
                    placeholder = { Text("e.g. Charminar, Abids") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("review_subareas_search")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Repeated Only", "All Areas").forEachIndexed { index, label ->
                        val selected = repeatedOnly == (index == 0)
                        OutlinedButton(
                            onClick = { repeatedOnly = index == 0 },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                .testTag(if (index == 0) "review_repeated_only" else "review_all_areas"),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text(label, fontSize = 11.sp, maxLines = 2, lineHeight = 13.sp)
                        }
                    }
                }
                Text(
                    if (!repeatedOnly && searchKey.isEmpty())
                        "Enter a Sub-Area to search GO TO and NO GO groups."
                    else "${visible.size} matching Sub-Area${if (visible.size == 1) "" else "s"}",
                    fontSize = 11.sp
                )
                if (visible.isEmpty()) {
                    if (repeatedOnly || searchKey.isNotEmpty()) {
                        Text("No matching Sub-Areas found.", fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = listMaxHeight)
                            .testTag("repeated_subareas_list"),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(visible, key = { normalizeAreaName(it.name) }) { item ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    "${item.name} · ${item.owners.size} ${if (item.owners.size == 1) "group" else "groups"}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                item.owners.forEach { owner ->
                                    val isGoTo = owner.side == AreaGroupSearchSide.GO_TO
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "${if (isGoTo) "GO TO" else "NO GO"} · ${owner.groupName}",
                                            fontSize = 11.sp,
                                            color = if (isGoTo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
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
                                                    if (isGoTo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                                } else MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                            contentPadding = PaddingValues(
                                                horizontal = 9.dp, vertical = 2.dp
                                            )
                                        ) {
                                            Text(if (owner.isEnabled) "ON" else "OFF", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        modifier = Modifier.testTag("find_review_subareas_dialog")
    )
}
