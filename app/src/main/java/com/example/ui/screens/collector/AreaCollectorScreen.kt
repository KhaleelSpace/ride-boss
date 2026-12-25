package com.example.ui.screens.collector

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.example.repository.LifetimeAreaRecord
import com.example.repository.LocalityImportPreview
import com.example.repository.MonthlyAreaCollectorRepository
import com.example.model.LocalitySuffixGrouping
import com.example.ui.components.RideBossBrandHeader
import com.example.ui.theme.rideBossColorfulPageBackground
import com.example.ui.theme.rideBossConceptCardBorder
import com.example.ui.theme.rideBossConceptCardSurface
import com.example.ui.theme.rideBossAreaGroupColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AreaCollectorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val repository = remember(context.applicationContext) {
        MonthlyAreaCollectorRepository.getInstance(context.applicationContext)
    }
    val areas by repository.observeLifetimeAreas().collectAsState(initial = emptyList())
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingCsv by remember { mutableStateOf("") }
    val importScope = rememberCoroutineScope()
    var showAddLocalitiesDialog by rememberSaveable { mutableStateOf(false) }
    var importText by rememberSaveable { mutableStateOf("") }
    var importPreview by remember { mutableStateOf<LocalityImportPreview?>(null) }
    var importBusy by remember { mutableStateOf(false) }
    var pendingDeleteArea by remember { mutableStateOf<LifetimeAreaRecord?>(null) }
    var deletingLocality by remember { mutableStateOf(false) }

    fun previewImportedNames() {
        if (importText.isBlank()) {
            Toast.makeText(context, "Paste locality names first.", Toast.LENGTH_SHORT).show()
            importPreview = null
            return
        }

        if (importBusy) return
        importBusy = true

        importScope.launch {
            try {
                importPreview = repository.previewLocalityImport(importText)
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    "Could not preview localities: ${error.message ?: "Unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                importBusy = false
            }
        }
    }

    fun confirmImportedNames() {
        if (importBusy) return
        if (importPreview?.newNames.isNullOrEmpty()) return

        importBusy = true
        importScope.launch {
            try {
                val result = repository.importLocalities(importText)
                Toast.makeText(
                    context,
                    "Added ${result.added}. Already present: ${result.alreadyPresent}. " +
                        "Repeated: ${result.duplicatesInInput}. Invalid: ${result.invalidEntries}.",
                    Toast.LENGTH_LONG
                ).show()

                importText = ""
                importPreview = null
                showAddLocalitiesDialog = false
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    "Import failed: ${error.message ?: "Unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                importBusy = false
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) {
            Toast.makeText(context, "CSV export cancelled.", Toast.LENGTH_SHORT).show()
        } else {
            val result = runCatching {
                val output = context.contentResolver.openOutputStream(uri, "wt")
                    ?: error("Could not open the selected file.")
                output.bufferedWriter(Charsets.UTF_8).use { it.write(pendingCsv) }
            }
            Toast.makeText(
                context,
                if (result.isSuccess) "Lifetime CSV exported." else "CSV export failed.",
                Toast.LENGTH_SHORT
            ).show()
        }
        pendingCsv = ""
    }

    val filteredAreas = remember(areas, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) areas
        else areas.filter { it.displayName.contains(query, ignoreCase = true) }
    }
    val filteredNames = filteredAreas.map(LifetimeAreaRecord::displayName)

    fun copy(value: String, message: String) {
        if (value.isBlank()) {
            Toast.makeText(context, "No areas to copy.", Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun exportCsv() {
        if (filteredAreas.isEmpty()) {
            Toast.makeText(context, "No lifetime areas to export.", Toast.LENGTH_SHORT).show()
            return
        }
        val csv = buildString {
            appendLine("Locality,Pickup Seen,Drop Seen,First Pickup,First Drop,Last Seen")
            filteredAreas.forEach { area ->
                appendLine(
                    csvRow(
                        area.displayName,
                        area.pickupSeen.toString(),
                        area.dropSeen.toString(),
                        area.firstPickupAt?.let(::formatTimestamp).orEmpty(),
                        area.firstDropAt?.let(::formatTimestamp).orEmpty(),
                        area.lastSeenAt?.let(::formatTimestamp).orEmpty()
                    )
                )
            }
        }
        pendingCsv = csv
        exportCsvLauncher.launch("RideBoss-Lifetime-Areas.csv")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .rideBossColorfulPageBackground()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Text("Lifetime Area Collector", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        RideBossBrandHeader()
        Text(
            "Automatically collect verified Rapido Pickup and Drop locality titles across all months.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
                width = 1.dp
            )
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "TOTAL LOCALITIES",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(areas.size.toString(), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Unique locality names collected over the lifetime of this installation.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search Locality") }
        )

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                importText = ""
                importPreview = null
                showAddLocalitiesDialog = true
            }
        ) {
            Text("+ Add Localities")
        }

        Text("New localities first Â· Date Modified, Newest First Â· Existing order preserved", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AreaListCard(
            title = "PICKUP & DROP AREAS",
            areas = filteredAreas,
            emptyMessage = if (searchQuery.isBlank()) {
                "No Rapido localities collected yet."
            } else {
                "No localities match your search."
            },
            copyLabel = "Copy Title Names",
            onCopy = { copy(LocalitySuffixGrouping.formatSorted(filteredNames), "Title names copied.") },
            onDelete = { pendingDeleteArea = it }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    copy(
                        buildString {
                            appendLine("PICKUP & DROP AREAS")
                            appendLine(LocalitySuffixGrouping.formatSorted(filteredNames))
                        },
                        "All area names copied."
                    )
                }
            ) { Text("Copy All") }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = ::exportCsv) {
                Icon(Icons.Default.Download, contentDescription = null)
                Text("Export CSV", modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (showAddLocalitiesDialog) {
            AlertDialog(
                onDismissRequest = {
                    if (!importBusy) showAddLocalitiesDialog = false
                },
                title = { Text("Add Localities") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Paste locality names shared by another Ride Boss user. " +
                                "Use one locality per line. Existing and repeated names are skipped.",
                            fontSize = 13.sp
                        )

                        OutlinedTextField(
                            value = importText,
                            onValueChange = {
                                importText = it
                                importPreview = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 5,
                            maxLines = 8,
                            label = { Text("Paste locality names") }
                        )

                        TextButton(
                            enabled = !importBusy,
                            onClick = {
                                importText = clipboard.getText()?.text.orEmpty()
                                importPreview = null
                            }
                        ) {
                            Text("Paste from Clipboard")
                        }

                        importPreview?.let { preview ->
                            Divider(color = MaterialTheme.colorScheme.outlineVariant)

                            Text(
                                "New localities: ${preview.newNames.size}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("Already in your list: ${preview.alreadyPresent}")
                            Text("Repeated in pasted list: ${preview.duplicatesInInput}")
                            Text("Invalid entries skipped: ${preview.invalidEntries}")

                            if (preview.newNames.isNotEmpty()) {
                                Text(
                                    "New names:",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                val previewNames = preview.newNames.take(8).joinToString("\n")
                                Text(
                                    previewNames +
                                        if (preview.newNames.size > 8) {
                                            "\n...and ${preview.newNames.size - 8} more"
                                        } else {
                                            ""
                                        },
                                    fontSize = 12.sp
                                )
                            } else {
                                Text(
                                    "No new localities to add.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            enabled = !importBusy,
                            onClick = ::previewImportedNames
                        ) {
                            Text("Preview")
                        }

                        Button(
                            enabled = !importBusy &&
                                importPreview?.newNames?.isNotEmpty() == true,
                            onClick = ::confirmImportedNames
                        ) {
                            Text(
                                if (importBusy) "Please wait..."
                                else "Import ${importPreview?.newNames?.size ?: 0}"
                            )
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !importBusy,
                        onClick = { showAddLocalitiesDialog = false }
                    ) {
                        Text("Close")
                    }
                }
            )
        }
        pendingDeleteArea?.let { area ->
            AlertDialog(
                onDismissRequest = { if (!deletingLocality) pendingDeleteArea = null },
                title = { Text("Delete locality?") },
                text = { Text("Are you sure you want to delete ${area.displayName}?") },
                confirmButton = {
                    TextButton(
                        enabled = !deletingLocality,
                        onClick = {
                            if (!deletingLocality) {
                                deletingLocality = true
                                importScope.launch {
                                    try {
                                        repository.deleteLocality(area.canonicalName)
                                        Toast.makeText(context, "${area.displayName} deleted.", Toast.LENGTH_SHORT).show()
                                        pendingDeleteArea = null
                                    } catch (error: Exception) {
                                        Toast.makeText(
                                            context,
                                            "Could not delete ${area.displayName}: ${error.message ?: "Unknown error"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } finally {
                                        deletingLocality = false
                                    }
                                }
                            }
                        }
                    ) { Text(if (deletingLocality) "Deleting..." else "Yes") }
                },
                dismissButton = {
                    TextButton(
                        enabled = !deletingLocality,
                        onClick = { pendingDeleteArea = null }
                    ) { Text("Cancel") }
                }
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun AreaListCard(
    title: String,
    areas: List<LifetimeAreaRecord>,
    emptyMessage: String,
    copyLabel: String,
    onCopy: () -> Unit,
    onDelete: (LifetimeAreaRecord) -> Unit
) {
    val sortedAreas = remember(areas) {
        LocalitySuffixGrouping.sortedBySuffix(areas) { it.displayName }
    }


    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
            width = 1.dp
        )
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    title,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                TextButton(onClick = onCopy) { Text(copyLabel) }
            }
            Divider(color = MaterialTheme.colorScheme.outlineVariant)
            if (areas.isEmpty()) {
                Text(emptyMessage, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            } else {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    sortedAreas.forEachIndexed { index, area ->
        val rowPalette = rideBossAreaGroupColors(noGo = false, paletteIndex = 0)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(rowPalette.background)
                .border(1.dp, rowPalette.border, RoundedCornerShape(10.dp))
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                area.displayName,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = rowPalette.content
            )
            IconButton(onClick = { onDelete(area) }) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Delete ${area.displayName}",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
        if (index < sortedAreas.lastIndex) {
            Text("\n", fontSize = 1.sp, lineHeight = 1.sp, color = MaterialTheme.colorScheme.background)
        }
    }
}
                    }
                }
            }
        }
    }

private fun formatTimestamp(atMillis: Long): String =
    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(atMillis))

private fun csvRow(vararg values: String): String =
    values.joinToString(",") { value -> "\"${value.replace("\"", "\"\"")}\"" }
