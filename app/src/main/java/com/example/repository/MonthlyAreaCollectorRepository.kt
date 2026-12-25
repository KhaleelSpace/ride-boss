package com.example.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.database.MonthlyAreaCollectorDatabase
import com.example.database.ImportedAreaRecord
import com.example.database.LifetimeAreaOrderRecord
import com.example.database.LifetimeAreaOrderState
import com.example.database.MonthlyAreaRecord
import com.example.model.AreaCollectorTextRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LifetimeAreaRecord(
    val canonicalName: String,
    val displayName: String,
    val pickupSeen: Boolean,
    val dropSeen: Boolean,
    val firstPickupAt: Long?,
    val firstDropAt: Long?,
    val lastSeenAt: Long?,
    val importedAt: Long? = null
)

data class LocalityImportPreview(
    val newNames: List<String>,
    val duplicatesInInput: Int,
    val alreadyPresent: Int,
    val invalidEntries: Int
)

data class LocalityImportResult(
    val added: Int,
    val duplicatesInInput: Int,
    val alreadyPresent: Int,
    val invalidEntries: Int
)

internal data class ParsedLocalityImport(
    val names: List<String>,
    val duplicatesInInput: Int,
    val invalidEntries: Int
)

internal fun parseLocalityImportText(rawText: String): ParsedLocalityImport {
    val seen = mutableSetOf<String>()
    val names = mutableListOf<String>()
    var duplicates = 0
    var invalid = 0

    val ignoredHeadings = setOf(
        "PICKUP & DROP AREAS",
        "LIFETIME AREA COLLECTOR",
        "TOTAL LOCALITIES",
        "COPY TITLE NAMES",
        "COPY ALL",
        "EXPORT CSV"
    )

    rawText.lineSequence().forEach { rawLine ->
        var line = rawLine.trim()
        if (line.isEmpty()) return@forEach
        if (line.uppercase(Locale.ROOT) in ignoredHeadings) return@forEach

        line = line
            .replace(Regex("^\\s*\\d+\\s*[.)]\\s*"), "")
            .replace(Regex("^\\s*[-*•]\\s*"), "")
            .trim()

        val title = AreaCollectorTextRules.normalizeTitle(line)
        if (title == null) {
            invalid++
            return@forEach
        }

        val key = AreaCollectorTextRules.canonicalKey(title)
        if (seen.add(key)) {
            names += title
        } else {
            duplicates++
        }
    }

    return ParsedLocalityImport(names, duplicates, invalid)
}

internal fun aggregateLifetimeAreaRecords(
    monthlyRecords: List<MonthlyAreaRecord>,
    importedRecords: List<ImportedAreaRecord> = emptyList(),
    orderRecords: List<LifetimeAreaOrderRecord> = emptyList()
): List<LifetimeAreaRecord> {
    val monthlyByName = monthlyRecords.groupBy { AreaCollectorTextRules.canonicalOcrKey(it.canonicalName) }
    val importedByName = importedRecords.associateBy { it.canonicalName }
    val allNames = monthlyByName.keys + importedByName.keys

    val aggregated = allNames.map { canonicalName ->
        val records = monthlyByName[canonicalName].orEmpty()
        val imported = importedByName[canonicalName]
        val displayRecord = records.minWithOrNull(
            compareBy<MonthlyAreaRecord> { record ->
                listOfNotNull(record.firstPickupAt, record.firstDropAt)
                    .minOrNull() ?: record.lastSeenAt
            }.thenBy { it.monthKey }
                .thenBy { it.displayName }
        )

        LifetimeAreaRecord(
            canonicalName = canonicalName,
            displayName = AreaCollectorTextRules.canonicalOcrDisplayName(displayRecord?.displayName ?: requireNotNull(imported).displayName),
            pickupSeen = records.any { it.pickupSeen },
            dropSeen = records.any { it.dropSeen },
            firstPickupAt = records.mapNotNull { it.firstPickupAt }.minOrNull(),
            firstDropAt = records.mapNotNull { it.firstDropAt }.minOrNull(),
            lastSeenAt = records.maxOfOrNull { it.lastSeenAt },
            importedAt = imported?.importedAt
        )
    }

    // Used only while seeding the one-time baseline from the currently displayed list.
    // Once order metadata exists, baseline rows never move when seen again.
    if (orderRecords.isEmpty()) {
        return aggregated.sortedWith(
            compareByDescending<LifetimeAreaRecord> {
                maxOf(it.lastSeenAt ?: 0L, it.importedAt ?: 0L)
            }.thenBy { it.displayName.lowercase(Locale.ROOT) }
                .thenBy { it.canonicalName }
        )
    }

    val orderByName = orderRecords.associateBy { it.canonicalName }
    return aggregated.sortedWith(
        compareBy<LifetimeAreaRecord> { orderByName[it.canonicalName]?.isBaseline ?: true }
            .thenBy { record ->
                val order = orderByName[record.canonicalName]
                if (order?.isBaseline == true) order.baselinePosition else Long.MAX_VALUE
            }
            .thenByDescending { record ->
                // Immutable first-added timestamp; later OCR sightings cannot promote a row.
                orderByName[record.canonicalName]?.addedAt ?: 0L
            }
            .thenBy { orderByName[it.canonicalName]?.sequence ?: Long.MAX_VALUE }
            .thenBy { it.displayName.lowercase(Locale.ROOT) }
            .thenBy { it.canonicalName }
    )
}

class MonthlyAreaCollectorRepository private constructor(context: Context) {
    private val database = MonthlyAreaCollectorDatabase.getInstance(context.applicationContext)
    private val dao = database.monthlyAreaCollectorDao()

    fun observeLifetimeAreas(): Flow<List<LifetimeAreaRecord>> = flow {
        ensureLifetimeOrderInitialized()
        emitAll(
            combine(
                dao.observeAllRecords(),
                dao.observeImportedAreas(),
                dao.observeLifetimeOrder()
            ) { monthly, imported, order ->
                aggregateLifetimeAreaRecords(monthly, imported, order)
            }
        )
    }

    /** Seed the currently displayed lifetime list once, before any post-upgrade writes. */
    private suspend fun ensureLifetimeOrderInitialized() {
        database.withTransaction { ensureLifetimeOrderInitializedInTransaction() }
    }

    private suspend fun ensureLifetimeOrderInitializedInTransaction() {
        if (dao.getLifetimeAreaOrderState() != null) return

        val existing = aggregateLifetimeAreaRecords(
            dao.getAllMonthlyRecords(),
            dao.getAllImportedAreaRecords()
        )
        existing.forEachIndexed { index, area ->
            dao.insertLifetimeAreaOrder(
                LifetimeAreaOrderRecord(
                    canonicalName = area.canonicalName,
                    sequence = index.toLong(),
                    isBaseline = true,
                    baselinePosition = index.toLong(),
                    addedAt = 0L
                )
            )
        }
        dao.insertLifetimeAreaOrderState(
            LifetimeAreaOrderState(initializedAt = System.currentTimeMillis())
        )
    }

    /** Existing order rows are immutable on repeat OCR/import sightings. */
    private suspend fun insertNewLifetimeOrderIfMissing(canonicalName: String, addedAtMillis: Long) {
        if (dao.getLifetimeAreaOrder(canonicalName) != null) return
        val nextSequence = dao.getMaxLifetimeOrderSequence() + 1L
        dao.insertLifetimeAreaOrder(
            LifetimeAreaOrderRecord(
                canonicalName = canonicalName,
                sequence = nextSequence,
                isBaseline = false,
                baselinePosition = -1L,
                addedAt = addedAtMillis
            )
        )
    }

    /** Delete only the selected lifetime locality from every month and imported names. */
    suspend fun deleteLocality(canonicalName: String) {
        val selected = canonicalName.trim()
        require(selected.isNotBlank()) { "Locality name cannot be blank." }
        val keys = linkedSetOf(
            selected,
            AreaCollectorTextRules.canonicalKey(selected),
            AreaCollectorTextRules.canonicalOcrKey(selected)
        )
        database.withTransaction {
            ensureLifetimeOrderInitializedInTransaction()
            keys.filter { it.isNotBlank() }.forEach { key ->
                dao.deleteMonthlyByCanonicalName(key)
                dao.deleteImportedByCanonicalName(key)
                dao.deleteLifetimeAreaOrder(key)
            }
        }
    }

    suspend fun previewLocalityImport(rawText: String): LocalityImportPreview {
        val parsed = parseLocalityImportText(rawText)
        val existing = (
            dao.getMonthlyCanonicalNames() + dao.getImportedCanonicalNames()
        ).toHashSet()

        val newNames = parsed.names.filter { name ->
            AreaCollectorTextRules.canonicalKey(name) !in existing
        }

        val alreadyPresent = parsed.names.size - newNames.size

        return LocalityImportPreview(
            newNames = newNames,
            duplicatesInInput = parsed.duplicatesInInput,
            alreadyPresent = alreadyPresent,
            invalidEntries = parsed.invalidEntries
        )
    }

    suspend fun importLocalities(
        rawText: String,
        importedAtMillis: Long = System.currentTimeMillis()
    ): LocalityImportResult {
        val parsed = parseLocalityImportText(rawText)

        return database.withTransaction {
            ensureLifetimeOrderInitializedInTransaction()
            val existing = (
                dao.getMonthlyCanonicalNames() + dao.getImportedCanonicalNames()
            ).toHashSet()

            val newNames = parsed.names.filter { name ->
                existing.add(AreaCollectorTextRules.canonicalKey(name))
            }

            newNames.forEach { name ->
                val key = AreaCollectorTextRules.canonicalKey(name)
                dao.insertImportedIfMissing(
                    ImportedAreaRecord(
                        canonicalName = key,
                        displayName = name,
                        importedAt = importedAtMillis
                    )
                )
                insertNewLifetimeOrderIfMissing(key, importedAtMillis)
            }

            LocalityImportResult(
                added = newNames.size,
                duplicatesInInput = parsed.duplicatesInInput,
                alreadyPresent = parsed.names.size - newNames.size,
                invalidEntries = parsed.invalidEntries
            )
        }
    }

    // Retained for compatibility and historical database access.
    fun observeMonth(monthKey: String) = dao.observeMonth(monthKey)
    fun observeMonths() = dao.observeMonths()

    fun currentMonthKey(atMillis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat(MONTH_KEY_PATTERN, Locale.US).format(Date(atMillis))

    suspend fun recordTitles(
        pickupTitle: String?,
        dropTitle: String?,
        atMillis: Long = System.currentTimeMillis()
    ) {
        val safePickup = pickupTitle?.let(AreaCollectorTextRules::normalizeOcrTitle)
        val safeDrop = dropTitle?.let(AreaCollectorTextRules::normalizeOcrTitle)
        if (safePickup == null && safeDrop == null) return

        // Monthly rows remain unchanged; the Lifetime view aggregates them across months.
        val monthKey = currentMonthKey(atMillis)
        database.withTransaction {
            ensureLifetimeOrderInitializedInTransaction()
            safePickup?.let { title ->
                val key = AreaCollectorTextRules.canonicalKey(title)
                insertNewLifetimeOrderIfMissing(AreaCollectorTextRules.canonicalOcrKey(title), atMillis)
                dao.insertIfMissing(
                    MonthlyAreaRecord(monthKey, key, title, false, false, null, null, atMillis)
                )
                dao.markPickup(monthKey, key, atMillis)
            }

            safeDrop?.let { title ->
                val key = AreaCollectorTextRules.canonicalKey(title)
                insertNewLifetimeOrderIfMissing(AreaCollectorTextRules.canonicalOcrKey(title), atMillis)
                dao.insertIfMissing(
                    MonthlyAreaRecord(monthKey, key, title, false, false, null, null, atMillis)
                )
                dao.markDrop(monthKey, key, atMillis)
            }
        }
    }

    companion object {
        private const val MONTH_KEY_PATTERN = "yyyy-MM"

        @Volatile
        private var INSTANCE: MonthlyAreaCollectorRepository? = null

        fun getInstance(context: Context): MonthlyAreaCollectorRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: MonthlyAreaCollectorRepository(context.applicationContext)
                    .also { INSTANCE = it }
            }
    }
}
