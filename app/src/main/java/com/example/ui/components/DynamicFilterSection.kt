package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.ui.theme.PrimaryForest
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Local edit state: do not coerce partially entered decimal values into persisted settings. */
private data class Draft(
    val id: String, val enabled: Boolean,
    val min: String, val pickup: String, val drop: String
) {
    private fun number(s: String): Float? = s.trim().takeIf(String::isNotEmpty)?.toFloatOrNull()
    fun malformed(): Boolean = listOf(min, pickup, drop).any { text ->
        text.isNotBlank() && (number(text)?.let { !it.isFinite() || it < 0f } ?: true)
    }
    fun rule() = DynamicFilterRule(id, enabled, number(min), number(pickup), number(drop))
    companion object {
        private fun Float?.display() = this?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: ""
        fun from(rule: DynamicFilterRule) = Draft(
            rule.id, rule.enabled, rule.minimumRupees.display(),
            rule.maxPickupKm.display(), rule.maxDropKm.display()
        )
    }
}

@Composable
fun DynamicFilterSection(
    title: String,
    helper: String,
    extra: Boolean,
    rules: List<DynamicFilterRule>,
    peerRules: List<DynamicFilterRule>,
    onSave: (List<DynamicFilterRule>) -> Unit,
    modifier: Modifier = Modifier
) {
    var drafts by remember(rules) { mutableStateOf(rules.map(Draft::from)) }
    var expanded by remember { mutableStateOf(!extra) }
    var showDuplicateError by remember { mutableStateOf(false) }
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun save() {
        val updated = drafts.map { it.rule() }
        if (drafts.any { it.malformed() } || !DynamicFilterRules.allValid(updated)) {
            scope.launch { host.showSnackbar("Invalid settings: enabled filters need at least one valid value.") }
            return
        }
        // Preserve duplicates that were already in saved legacy filters, but reject new duplicates.
        val original = (rules + peerRules).associateBy { it.id }
        val together = updated + peerRules
        val duplicateAdded = together.indices.any { i ->
            (i + 1 until together.size).any { j ->
                val a = together[i]
                val b = together[j]
                if (!a.hasCriteria() || !b.hasCriteria() ||
                    a.normalizedCriteria() != b.normalizedCriteria()) false
                else {
                    val prevA = original[a.id]
                    val prevB = original[b.id]
                    !(prevA != null && prevB != null &&
                        prevA.normalizedCriteria() == a.normalizedCriteria() &&
                        prevB.normalizedCriteria() == b.normalizedCriteria())
                }
            }
        }
        if (duplicateAdded) {
            showDuplicateError = true
            return
        }
        onSave(updated)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = PrimaryForest)
                Text(helper, style = MaterialTheme.typography.bodySmall)
                Text(drafts.count { it.enabled }.toString() + " active",
                    style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand")
            }
        }

        if (expanded) {
            drafts.forEachIndexed { index, draft ->
                key(draft.id) {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag(
                            (if (extra) "extra_rule_" else "normal_rule_") + draft.id),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                var dragY by remember(draft.id) { mutableStateOf(0f) }
                                Icon(
                                    Icons.Default.DragHandle,
                                    contentDescription = "Press and hold, then drag to reorder",
                                    modifier = Modifier
                                        .pointerInput(draft.id) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dragY = 0f },
                                                onDragEnd = { dragY = 0f },
                                                onDragCancel = { dragY = 0f }
                                            ) { change, amount ->
                                                change.consume()
                                                dragY += amount.y
                                                if (abs(dragY) > 95f) {
                                                    val from = drafts.indexOfFirst { it.id == draft.id }
                                                    val to = from + if (dragY > 0f) 1 else -1
                                                    if (from in drafts.indices && to in drafts.indices) {
                                                        drafts = drafts.toMutableList().apply {
                                                            add(to, removeAt(from))
                                                        }
                                                    }
                                                    dragY = 0f
                                                }
                                            }
                                        }.padding(end = 8.dp)
                                )
                                Text(
                                    (if (extra) "Extra Filter " else "Filter ") +
                                        (index + if (extra) 1 else 2),
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Bold
                                )
                                Switch(
                                    checked = draft.enabled,
                                    onCheckedChange = { enabled ->
                                        drafts = drafts.map {
                                            if (it.id == draft.id) it.copy(enabled = enabled) else it
                                        }
                                    }
                                )
                                IconButton(onClick = {
                                    val deleted = draft
                                    val deletedAt = drafts.indexOfFirst { it.id == deleted.id }
                                    drafts = drafts.filterNot { it.id == deleted.id }
                                    scope.launch {
                                        if (host.showSnackbar("Filter deleted", "UNDO",
                                                duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                                        ) {
                                            drafts = drafts.toMutableList().apply {
                                                add(deletedAt.coerceIn(0, size), deleted)
                                            }
                                        }
                                    }
                                }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete filter")
                                }
                            }
                            OutlinedTextField(
                                value = draft.min,
                                onValueChange = { value ->
                                    drafts = drafts.map {
                                        if (it.id == draft.id) it.copy(min = value) else it
                                    }
                                },
                                label = { Text(if (extra) "Min Extra Amount (₹)" else "Min Fare (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draft.pickup,
                                onValueChange = { value ->
                                    drafts = drafts.map {
                                        if (it.id == draft.id) it.copy(pickup = value) else it
                                    }
                                },
                                label = { Text("Max Pickup (km)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = draft.drop,
                                onValueChange = { value ->
                                    drafts = drafts.map {
                                        if (it.id == draft.id) it.copy(drop = value) else it
                                    }
                                },
                                label = { Text("Max Drop (km)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            Text("Press and hold the drag handle to reorder; use Delete → UNDO to restore.",
                style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (drafts.size < DynamicFilterRules.MAX_RULES) {
                        drafts = drafts + Draft.from(DynamicFilterRules.fresh())
                    }
                }, enabled = drafts.size < DynamicFilterRules.MAX_RULES,
                    modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("ADD FILTER")
                }
                Button(onClick = ::save, modifier = Modifier.weight(1f),
                    enabled = drafts.size <= DynamicFilterRules.MAX_RULES) {
                    Text("SAVE FILTERS")
                }
            }
        }
        SnackbarHost(hostState = host)
    }
    if (showDuplicateError) {
        AlertDialog(
            onDismissRequest = { showDuplicateError = false },
            title = { Text("Duplicate filter settings") },
            text = { Text("An existing filter has the same Min Fare/Extra, Max Pickup and Max Drop values. Change at least one value.") },
            confirmButton = {
                Button(onClick = { showDuplicateError = false }) { Text("OK") }
            }
        )
    }
}
