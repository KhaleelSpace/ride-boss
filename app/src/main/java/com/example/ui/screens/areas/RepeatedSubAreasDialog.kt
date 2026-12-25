package com.example.ui.screens.areas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AreaGroupSearchSide
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.SavedAreaOwner
import com.example.model.LocalitySuffixGrouping
import com.example.model.findAllSubAreasForReview
import com.example.model.filterSubAreasForReview
import com.example.model.normalizeAreaNameCrossCategory
import com.example.model.normalizeAreaName
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.PrimaryForest

private val ReviewDialogBackground = Color(0xFFF3EDF4)
private val ReviewCardBorder = Color(0xFFE8E1EA)
private val ReviewMutedText = Color(0xFF77817D)
private val ReviewDeleteBackground = Color(0xFFFFF0EF)

/**
 * SmartDrivo-inspired search and review UI for saved GO TO and NO GO sub-areas.
 * Repeated Only is the default; All Areas searches even single-occurrence names.
 * The X action requests the existing confirmed removal flow; no direct mutation occurs here.
 */
@Composable
fun RepeatedSubAreasDialog(
    goToGroups: List<GoToGroup>,
    noGoGroups: List<NoGoGroup>,
    onToggleGroup: (AreaGroupSearchSide, String, Boolean) -> Unit,
    onRequestRemove: (SavedAreaOwner, String) -> Unit,
    onDismiss: () -> Unit
) {
    var repeatedOnly by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    val allAreas = remember(goToGroups, noGoGroups) {
        findAllSubAreasForReview(goToGroups, noGoGroups)
    }
    val searchKey = normalizeAreaNameCrossCategory(searchQuery)
    val filteredAreas: List<com.example.model.RepeatedSubArea> =
        filterSubAreasForReview(allAreas, searchQuery, repeatedOnly)
    val visible: List<com.example.model.RepeatedSubArea> =
        LocalitySuffixGrouping.sortedBySuffix(filteredAreas) { it.name }

    val dialogMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f)
        .dp.coerceAtLeast(320.dp)
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.52f)
        .dp.coerceAtLeast(150.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = dialogMaxHeight)
                .testTag("find_review_subareas_dialog"),
            shape = RoundedCornerShape(30.dp),
            colors = CardDefaults.cardColors(containerColor = ReviewDialogBackground),
            border = BorderStroke(1.dp, ReviewCardBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Text(
                    text = "Find & Review Sub-Areas",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF202824)
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search any Sub-Area") },
                    placeholder = { Text("e.g. Charminar, Abids") },
                    singleLine = true,
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("review_subareas_search")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReviewModeButton(
                        label = "Repeated Only",
                        selected = repeatedOnly,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("review_repeated_only"),
                        onClick = { repeatedOnly = true }
                    )
                    ReviewModeButton(
                        label = "All Areas",
                        selected = !repeatedOnly,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("review_all_areas"),
                        onClick = { repeatedOnly = false }
                    )
                }

                Text(
                    text = if (!repeatedOnly && searchKey.isEmpty()) {
                        "Enter a Sub-Area to search GO TO and NO GO groups."
                    } else {
                        "${visible.size} matching Sub-Area${if (visible.size == 1) "" else "s"}"
                    },
                    fontSize = 12.sp,
                    color = ReviewMutedText,
                    modifier = Modifier.testTag("review_subareas_result_count")
                )

                if (visible.isEmpty()) {
                    Text(
                        text = if (!repeatedOnly && searchKey.isEmpty()) {
                            "Search saved areas across both GO TO and NO GO."
                        } else {
                            "No matching Sub-Areas found."
                        },
                        fontSize = 13.sp,
                        color = ReviewMutedText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = listMaxHeight)
                            .testTag("repeated_subareas_list"),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = 2.dp)
                    ) {
                        items(visible, key = { normalizeAreaName(it.name) }) { item ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("review_area_card_${normalizeAreaName(item.name).replace(" ", "_")}"),
                                shape = RoundedCornerShape(17.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                border = BorderStroke(1.dp, ReviewCardBorder),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Text(
                                        text = "${item.name} · ${item.owners.size} ${if (item.owners.size == 1) "group" else "groups"}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF202824)
                                    )
                                    Text(
                                        text = "Matching groups",
                                        fontSize = 11.sp,
                                        color = ReviewMutedText
                                    )

                                    item.owners.forEachIndexed { index, owner ->
                                        val isGoTo = owner.side == AreaGroupSearchSide.GO_TO
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("review_area_owner_${owner.side}_${owner.groupId}"),
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(1.dp)
                                            ) {
                                                Text(
                                                    text = "${if (isGoTo) "GO TO" else "NO GO"} · ${owner.groupName}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isGoTo) PrimaryForest else MaterialTheme.colorScheme.error
                                                )
                                            }

                                            Button(
                                                onClick = {
                                                    onToggleGroup(owner.side, owner.groupId, !owner.isEnabled)
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 34.dp)
                                                    .testTag("repeated_group_action_${owner.side}_${owner.groupId}"),
                                                shape = RoundedCornerShape(99.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (owner.isEnabled) {
                                                        if (isGoTo) PrimaryForest else MaterialTheme.colorScheme.error
                                                    } else Color(0xFFE9EEF0),
                                                    contentColor = if (owner.isEnabled) {
                                                        Color.White
                                                    } else Color(0xFF68747A)
                                                ),
                                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 3.dp)
                                            ) {
                                                Text(
                                                    if (owner.isEnabled) "ON" else "OFF",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            IconButton(
                                                onClick = { onRequestRemove(owner, item.name) },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(ReviewDeleteBackground)
                                                    .testTag("review_remove_area_${owner.side}_${owner.groupId}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Remove ${item.name} from ${owner.groupName}",
                                                    tint = CrimsonRed,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                        if (index < item.owners.lastIndex) {
                                            HorizontalDivider(color = ReviewCardBorder.copy(alpha = 0.75f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            "Done",
                            color = PrimaryForest,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewModeButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 46.dp),
        shape = RoundedCornerShape(99.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) PrimaryForest else Color.Transparent,
            contentColor = if (selected) Color.White else PrimaryForest
        ),
        border = BorderStroke(
            1.dp,
            if (selected) PrimaryForest else Color(0xFFD5CDD8)
        )
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}