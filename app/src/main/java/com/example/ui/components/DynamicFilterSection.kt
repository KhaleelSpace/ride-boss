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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.ui.text.input.ImeAction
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
import com.example.ui.theme.rideBossFilterAccent
import com.example.ui.theme.rideBossFilterCardBackground
import com.example.ui.theme.rideBossFilterBorder
import com.example.ui.theme.rideBossFilterSecondaryText
import com.example.ui.theme.rideBossSwitchColors
import com.example.ui.theme.rideBossCardColors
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
        runCatching { com.example.model.DirectSaveText.safeNumber(text) }.isFailure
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
    onPersistRules: (List<DynamicFilterRule>, String, List<DynamicFilterRule>) -> Unit,
    onValidationError: (String) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    masterEnabled: Boolean,
    onMasterEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = rideBossFilterAccent()
    val secondaryText = rideBossFilterSecondaryText()
    var drafts by remember { mutableStateOf(rules.map(Draft::from)) }
    var syncedRules by remember { mutableStateOf(rules) }
    var expanded by remember { mutableStateOf(false) }
    var showDuplicateError by remember { mutableStateOf(false) }
    val host = actionSnackbarHost
    val scope = rememberCoroutineScope()
    val latestRules by rememberUpdatedState(rules)

    // Reconcile saved results without erasing unsaved numeric input or a new blank draft.
    LaunchedEffect(rules) {
        if (syncedRules != rules) {
            val prior = syncedRules.associateBy { it.id }
            val local = drafts.associateBy { it.id }
            val savedIds = rules.map { it.id }.toSet()
            drafts = rules.map { persisted ->
                val draft = local[persisted.id]
                val old = prior[persisted.id]
                if (draft != null && old != null && draft != Draft.from(old))
                    draft.copy(enabled = persisted.enabled) // bulk master must visibly sync every switch
                else Draft.from(persisted)
            } + drafts.filter { it.id !in savedIds && it.id !in prior.keys }
            syncedRules = rules
        }
    }

    fun validateAndPersist(updated: List<DynamicFilterRule>, message: String) {
        if (!DynamicFilterRules.allValid(updated)) {
            onValidationError("Enter at least one filter value.")
            return
        }
        if (DynamicFilterRules.introducesDuplicate(updated, rules, peerRules)) {
            showDuplicateError = true
            return
        }
        if (updated != rules) onPersistRules(updated, message, rules)
    }

    fun commitCriterion(draft: Draft, field: Int) {
        if (draft.malformed()) {
            onValidationError("Enter a valid filter value.")
            return
        }
        val freshRule = draft.rule()
        val stored = rules.firstOrNull { it.id == draft.id }
        val proposed = if (stored == null) freshRule else when (field) {
            0 -> stored.copy(minimumRupees = freshRule.minimumRupees)
            1 -> stored.copy(maxPickupKm = freshRule.maxPickupKm)
            else -> stored.copy(maxDropKm = freshRule.maxDropKm)
        }
        if (!proposed.hasCriteria()) {
            onValidationError(DynamicFilterRules.EMPTY_RULE_MESSAGE)
            return
        }
        val next = if (stored != null) rules.map { if (it.id == draft.id) proposed else it }
        else rules.toMutableList().apply {
            val draftOrder = drafts.map { it.id }
            val insertion = count { draftOrder.indexOf(it.id) < draftOrder.indexOf(draft.id) }
            add(insertion.coerceIn(0, size), proposed)
        }
        validateAndPersist(next, "Filter value updated")
    }

    fun persistOrder() {
        val draftOrder = drafts.map { it.id }
        val ordered = rules.sortedBy { draftOrder.indexOf(it.id).let { idx -> if (idx < 0) Int.MAX_VALUE else idx } }
        validateAndPersist(ordered, "Filters reordered")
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
                color = accent
            )
        }
        if (helper.isNotBlank()) {
            Text(
                text = helper,
                fontSize = 11.sp,
                color = secondaryText,
                lineHeight = 15.sp
            )
        }
        // Master is a persisted bulk action; every individual switch is updated.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (extra) "All Extra Filters" else "All Multiple Filters",
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = accent
            )
            Switch(
                checked = masterEnabled,
                onCheckedChange = onMasterEnabledChange,
                colors = rideBossSwitchColors(),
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
                "Turn all Extra Amount Filters ON or OFF."
            } else {
                "Turn all Multiple Ride Filters ON or OFF."
            },
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = secondaryText,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (extra) "extra_master_helper" else "multiple_master_helper")
        )
        Text(
            text = "${drafts.count { it.enabled }} active",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = secondaryText,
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
                    val palette = rideBossCardColors(if (extra) index + 10 else index)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag((if (extra) "extra_rule_" else "normal_rule_") + draft.id),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = palette.background
                        ),
                        border = BorderStroke(
                            width = if (draft.enabled) 1.5.dp else 1.dp,
                            color = palette.border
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
                                    tint = palette.content,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .pointerInput(draft.id) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dragY = 0f },
                                                onDragEnd = { dragY = 0f; persistOrder() },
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
                                        color = palette.chip,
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
                                            color = palette.content,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (extra) "Extra Filter $visibleNumber" else "Filter $visibleNumber",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.content
                                    )
                                    Text(
                                        text = if (extra) "Green +₹ amount rule" else "Additional ride option",
                                        fontSize = 10.sp,
                                        color = palette.secondary
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (draft.enabled) "ON" else "OFF",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (draft.enabled) palette.content else palette.secondary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Switch(
                                        checked = draft.enabled,
                                        onCheckedChange = { enabled ->
                                            val source = rules.firstOrNull { it.id == draft.id }
                                            if (source == null && (!draft.rule().isValid() || draft.malformed())) {
                                                onValidationError(DynamicFilterRules.EMPTY_RULE_MESSAGE)
                                            } else {
                                                drafts = drafts.map {
                                                    if (it.id == draft.id) it.copy(enabled = enabled) else it
                                                }
                                                val proposed = (source ?: draft.rule()).copy(enabled = enabled)
                                                val updated = if (source != null) {
                                                    rules.map { if (it.id == draft.id) proposed else it }
                                                } else rules + proposed
                                                validateAndPersist(updated, com.example.model.DirectSaveText.individualFilter(
                                                    extra, visibleNumber, enabled
                                                ))
                                            }
                                        },
                                        colors = rideBossSwitchColors(),
                                        modifier = Modifier.scale(0.78f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val deleted = draft
                                            val deletedAt = drafts.indexOfFirst { it.id == deleted.id }
                                            drafts = drafts.filterNot { it.id == deleted.id }
                                            val saved = latestRules.firstOrNull { it.id == deleted.id }
                                            if (saved != null) {
                                                validateAndPersist(latestRules.filterNot { it.id == deleted.id }, "Filter deleted")
                                            }
                                            scope.launch {
                                                if (
                                                    host.showSnackbar(
                                                        message = "Undo filter deletion",
                                                        actionLabel = "UNDO",
                                                        duration = SnackbarDuration.Short
                                                    ) == SnackbarResult.ActionPerformed
                                                ) {
                                                    drafts = drafts.toMutableList().apply {
                                                        add(deletedAt.coerceIn(0, size), deleted)
                                                    }
                                                    if (saved != null) {
                                                        val restored = DynamicFilterRules.restore(
                                                            latestRules, saved, deletedAt
                                                        )
                                                        onPersistRules(
                                                            restored, "Filter restored",
                                                            latestRules.filterNot { it.id == saved.id }
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Delete filter",
                                            tint = Color(0xFFFFC0C0),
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
                                    onCommit = { commitCriterion(drafts.firstOrNull { it.id == draft.id } ?: draft, 0) },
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
                                    onCommit = { commitCriterion(drafts.firstOrNull { it.id == draft.id } ?: draft, 1) },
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
                                    onCommit = { commitCriterion(drafts.firstOrNull { it.id == draft.id } ?: draft, 2) },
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
        }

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
private fun DynamicFilterNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hadFocus by remember { mutableStateOf(false) }
    val currentOnCommit by rememberUpdatedState(onCommit)

    // An edited decimal left focused during app background must not be only a UI draft.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && hadFocus) currentOnCommit()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (hadFocus) currentOnCommit()
        }
    }
    // Debounce while typing: never apply intermediate "0" or "0." to active ride filters.
    LaunchedEffect(value, hadFocus) {
        if (hadFocus && value.isNotBlank() && !value.endsWith(".") &&
            runCatching { com.example.model.DirectSaveText.safeNumber(value) }.isSuccess
        ) {
            delay(600)
            currentOnCommit()
        }
    }
    // The permanent label cannot overlap the outline or paint a strip outside the box.
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { ch -> ch.isDigit() || ch == '.' })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = Color(0xFFF9FAFD),
            unfocusedContainerColor = Color(0xFFF9FAFD),
            focusedLabelColor = rideBossFilterAccent(),
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedBorderColor = rideBossFilterAccent(),
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            cursorColor = rideBossFilterAccent()
        ),
        modifier = Modifier.fillMaxWidth().onFocusChanged { state ->
            if (hadFocus && !state.isFocused) currentOnCommit()
            hadFocus = state.isFocused
        }.testTag(testTag)
        )
    }
}
