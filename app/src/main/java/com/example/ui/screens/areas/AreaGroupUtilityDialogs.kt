package com.example.ui.screens.areas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.model.AreaGroupSearchSide
import com.example.model.SavedAreaOwner

/** Explicit cross-side copy/merge decision. Nothing is saved before the tap. */
@Composable
internal fun AreaGroupCopyDialog(
    sourceName: String?,
    sourceSide: AreaGroupSearchSide,
    areaCount: Int,
    matchingTargetEnabledStates: List<Boolean>,
    onCopy: () -> Unit,
    onMerge: () -> Unit,
    onDismiss: () -> Unit
) {
    val target = if (sourceSide == AreaGroupSearchSide.GO_TO) "NO GO" else "GO TO"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Copy Group") },
        text = {
            Text(
                "Copy '${sourceName ?: "Unknown"}' ($areaCount Sub-Areas) to $target? " +
                    "Your original stays unchanged. A new group starts OFF." +
                    if (matchingTargetEnabledStates.isNotEmpty())
                        "\n\nA same-name $target group exists. Merge adds missing Sub-Areas " +
                            "only when that destination is OFF."
                    else ""
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                TextButton(enabled = sourceName != null, onClick = onCopy) {
                    Text("Copy as New")
                }
                if (matchingTargetEnabledStates.isNotEmpty()) {
                    TextButton(
                        enabled = matchingTargetEnabledStates.size == 1 &&
                            matchingTargetEnabledStates.singleOrNull() == false,
                        onClick = onMerge
                    ) { Text("Merge") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Confirm one precise Sub-Area removal, not a whole group deletion. */
@Composable
internal fun AreaSubAreaRemovalDialog(
    owner: SavedAreaOwner,
    subArea: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove Sub-Area?") },
        text = {
            Text("Remove '$subArea' from '${owner.groupName}' only? " +
                "All other groups and Sub-Areas will stay unchanged.")
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Remove") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
