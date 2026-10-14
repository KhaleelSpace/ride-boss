package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate600
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Local edit state: do not coerce partially entered decimal values into persisted settings. */
private data class Draft(
    val id: String,
    val enabled: Boolean,
    val min: String,
    val pickup: String,
    val drop: String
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
            rule.id,
            rule.enabled,
            rule.minimumRupees.display(),
            rule.maxPickupKm.display(),
            rule.maxDropKm.display()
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
    masterEnabled: Boolean,
    onMasterEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var drafts by remember(rules) { mutableStateOf(rules.map(Draft::from)) }
    var expanded by remember { mutableStateOf(!extra) }
    var showDuplicateError by remember { mutableStateOf(false) }
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun save() {
        val updated = drafts.map { it.rule() }
        if (updated.any { !it.hasCriteria() }) {
            scope.launch { host.showSnackbar(DynamicFilterRules.EMPTY_RULE_MESSAGE) }
            return
        }
        if (drafts.any { it.malformed() } || !DynamicFilterRules.allValid(updated)) {
            scope.launch { host.showSnackbar("Invalid filter values.") }
            return
        }
        // peerRules contain Main ONLY for Normal filters; Extra rules have no cross-domain peers.
        if (DynamicFilterRules.introducesDuplicate(updated, rules, peerRules)) {
            showDuplicateError = true
            return
        }
        onSave(updated)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = PrimaryForest
            )
        }
        if (helper.isNotBlank()) {
            Text(
                text = helper,
                fontSize = 11.sp,
                color = Slate600,
                lineHeight = 15.sp
            )
        }
        // Group master is an effective gate only: individual draft switches stay intact.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (extra) "All Extra Filters" else "All Multiple Filters",
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = PrimaryForest
            )
            Switch(
                checked = masterEnabled,
                onCheckedChange = onMasterEnabledChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PrimaryForest
                ),
                modifier = Modifier.testTag(if (extra) "master_extra_filters" else "master_multiple_filters")
            )
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
                )
            }
        }
        Text(
            text = if (extra) {
                "Pause/resume all Extra filters without changing individual switches."
            } else {
                "Pause/resume all additional filters without changing individual switches."
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Slate600,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (extra) "extra_master_helper" else "multiple_master_helper")
        )
        Text(
            text = if (masterEnabled) "${drafts.count { it.enabled }} active" else "All filters paused",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Slate600,
            modifier = Modifier.testTag(if (extra) "extra_master_status" else "multiple_master_status")
        )

        if (drafts.size >= DynamicFilterRules.MAX_RULES) {
            Text(
                text = DynamicFilterRules.maximumMessage(extra),
                color = MaterialTheme.colorScheme.error,
                fontSize = 11.sp,
                modifier = Modifier.testTag(
                    if (extra) "extra_filter_max_message" else "normal_filter_max_message"
                )
            )
        }

        if (expanded) {
            drafts.forEachIndexed { index, draft ->
                key(draft.id) {
                    val visibleNumber = index + if (extra) 1 else 2
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag((if (extra) "extra_rule_" else "normal_rule_") + draft.id),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (draft.enabled) {
                                NaturalSageContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            width = if (draft.enabled) 1.5.dp else 1.dp,
                            color = if (draft.enabled) PrimaryForest else Slate300
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var dragY by remember(draft.id) { mutableStateOf(0f) }
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Press and hold, then drag to reorder",
                                    tint = PrimaryForest,
                                    modifier = Modifier
                                        .size(22.dp)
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
                                        }
                                        .padding(end = 4.dp)
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        color = Slate100,
                                        shape = RoundedCornerShape(7.dp)
                                    ) {
                                        Text(
                                            text = if (extra) {
                                                "EXTRA FILTER $visibleNumber"
                                            } else {
                                                "FILTER $visibleNumber"
                                            },
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryForest,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (extra) "Extra Filter $visibleNumber" else "Filter $visibleNumber",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (extra) "Green +₹ amount rule" else "Additional ride option",
                                        fontSize = 10.sp,
                                        color = Slate600
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (draft.enabled) "ON" else "OFF",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (draft.enabled) PrimaryForest else Slate600
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Switch(
                                        checked = draft.enabled,
                                        onCheckedChange = { enabled ->
                                            drafts = drafts.map {
                                                if (it.id == draft.id) it.copy(enabled = enabled) else it
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = PrimaryForest
                                        ),
                                        modifier = Modifier.scale(0.78f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val deleted = draft
                                            val deletedAt = drafts.indexOfFirst { it.id == deleted.id }
                                            drafts = drafts.filterNot { it.id == deleted.id }
                                            scope.launch {
                                                if (
                                                    host.showSnackbar(
                                                        message = "Filter deleted",
                                                        actionLabel = "UNDO",
                                                        duration = SnackbarDuration.Short
                                                    ) == SnackbarResult.ActionPerformed
                                                ) {
                                                    drafts = drafts.toMutableList().apply {
                                                        add(deletedAt.coerceIn(0, size), deleted)
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Delete filter",
                                            tint = CrimsonRed,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DynamicFilterNumberField(
                                    value = draft.min,
                                    onValueChange = { value ->
                                        drafts = drafts.map {
                                            if (it.id == draft.id) it.copy(min = value) else it
                                        }
                                    },
                                    label = if (extra) "Min Extra ₹" else "Min Fare ₹",
                                    testTag = (if (extra) "extra_" else "normal_") + draft.id + "_min",
                                    modifier = Modifier.weight(1f)
                                )
                                DynamicFilterNumberField(
                                    value = draft.pickup,
                                    onValueChange = { value ->
                                        drafts = drafts.map {
                                            if (it.id == draft.id) it.copy(pickup = value) else it
                                        }
                                    },
                                    label = "Max Pickup",
                                    testTag = (if (extra) "extra_" else "normal_") + draft.id + "_pickup",
                                    modifier = Modifier.weight(1f)
                                )
                                DynamicFilterNumberField(
                                    value = draft.drop,
                                    onValueChange = { value ->
                                        drafts = drafts.map {
                                            if (it.id == draft.id) it.copy(drop = value) else it
                                        }
                                    },
                                    label = "Max Drop",
                                    testTag = (if (extra) "extra_" else "normal_") + draft.id + "_drop",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "Press & hold the drag icon to reorder • X to delete • UNDO available",
                fontSize = 10.sp,
                color = Slate600
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackActions = stackDynamicFilterActions(
                    availableWidthDp = maxWidth.value,
                    fontScale = LocalDensity.current.fontScale
                )
                if (stackActions) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AddDynamicFilterButton(
                            extra = extra,
                            enabled = drafts.size < DynamicFilterRules.MAX_RULES,
                            onClick = {
                                if (drafts.size < DynamicFilterRules.MAX_RULES) {
                                    drafts = drafts + Draft.from(DynamicFilterRules.fresh())
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        SaveDynamicFilterButton(
                            extra = extra,
                            onClick = ::save,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AddDynamicFilterButton(
                            extra = extra,
                            enabled = drafts.size < DynamicFilterRules.MAX_RULES,
                            onClick = {
                                if (drafts.size < DynamicFilterRules.MAX_RULES) {
                                    drafts = drafts + Draft.from(DynamicFilterRules.fresh())
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SaveDynamicFilterButton(
                            extra = extra,
                            onClick = ::save,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        SnackbarHost(hostState = host)
    }

    if (showDuplicateError) {
        AlertDialog(
            onDismissRequest = { showDuplicateError = false },
            title = { Text(DynamicFilterRules.DUPLICATE_DIALOG_TITLE) },
            text = {
                Text(
                    "An existing filter has the same Min Fare/Extra, Max Pickup and Max Drop values. Change at least one value."
                )
            },
            confirmButton = {
                Button(onClick = { showDuplicateError = false }) { Text("OK") }
            }
        )
    }
}


/** At 360dp or increased font scaling, keep action labels full-width and uncut. */
internal fun stackDynamicFilterActions(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp < 520f || fontScale > 1.2f

@Composable
private fun AddDynamicFilterButton(
    extra: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 52.dp)
            .testTag(if (extra) "add_extra_filter_button" else "add_normal_filter_button")
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (extra) "ADD EXTRA FILTER" else "ADD FILTER RULE",
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            softWrap = true
        )
    }
}

@Composable
private fun SaveDynamicFilterButton(
    extra: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
        modifier = modifier.heightIn(min = 52.dp)
            .testTag(if (extra) "save_extra_filters_button" else "save_normal_filters_button")
    ) {
        Text(
            text = if (extra) "SAVE EXTRA FILTERS" else "SAVE FILTERS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            softWrap = true
        )
    }
}

@Composable
private fun DynamicFilterNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { ch -> ch.isDigit() || ch == '.' })
        },
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PrimaryForest,
            focusedLabelColor = PrimaryForest,
            cursorColor = PrimaryForest
        ),
        modifier = modifier.testTag(testTag)
    )
}
