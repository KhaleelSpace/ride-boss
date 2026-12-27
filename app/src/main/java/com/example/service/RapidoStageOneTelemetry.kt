package com.example.service

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque
import kotlin.math.ceil

/**
 * Stage 1 Rapido diagnostics. Raw read/click samples stay in process memory;
 * compact daily report text is retained privately on-device for seven calendar days.
 * No order details or diagnostics are uploaded.
 */
object RapidoStageOneTelemetry {
    private const val CAPACITY = 128
    private const val HOT_PATH_PUBLISH_INTERVAL_MS = 250L

    data class ReadSample(
        val id: Long,
        val elapsedNanos: Long,
        val eventUptimeMs: Long?,
        val callbackUptimeMs: Long?,
        val scheduledUptimeMs: Long?,
        val readerStartedUptimeMs: Long?,
        val windowRootUptimeMs: Long? = null,
        val offerParsedUptimeMs: Long? = null,
        val rulesEvaluatedUptimeMs: Long? = null,
        val outcome: String,
        val parseSource: String = "NOT_RECORDED"
    )

    data class ClickSample(
        val attemptId: Long,
        val callbackToClickMs: Double?,
        val eventToClickUptimeMs: Double?,
        val eventToWindowRootMs: Double?,
        val windowRootToParsedMs: Double?,
        val parsedToRulesMs: Double?,
        val rulesToDispatchMs: Double?,
        val clickedAtElapsedNanos: Long
    )

    data class Snapshot(
        val enabled: Boolean,
        val eventCallbacksTotal: Long,
        val attemptsTotal: Long,
        val attemptsRetained: Int,
        val attemptsOverwritten: Long,
        val coalesced: Long,
        val clicksTotal: Long,
        val clicksRetained: Int,
        val reads: List<ReadSample>,
        val clicks: List<ClickSample>
    )

    private val lock = Any()
    private val reads = ArrayDeque<ReadSample>(CAPACITY)
    private val clicks = ArrayDeque<ClickSample>(CAPACITY)
    private var enabled = true
    private var nextId = 1L
    private var eventCallbacksTotal = 0L
    private var attemptsTotal = 0L
    private var attemptsOverwritten = 0L
    private var coalesced = 0L
    private var clicksTotal = 0L
    private val clickedAttemptIds = mutableSetOf<Long>()
    private const val ARCHIVE_PREFS = "rapido_stage_one_daily_archive"
    private const val ARCHIVE_KEY = "reports"
    private const val ARCHIVE_DAYS = 7
    private var archiveContext: Context? = null
    private var sessionId = UUID.randomUUID().toString()
    private var pendingArchiveWrite: ScheduledFuture<*>? = null
    private var pendingHotPathPublish: ScheduledFuture<*>? = null
    private val archiveExecutor = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "rideboss-rapido-archive").apply { isDaemon = true }
    }

    data class ArchivedReport(
        val dateKey: String,
        val sessionId: String,
        val updatedAtMillis: Long,
        val report: String
    )

    private val mutableArchivedReports = MutableStateFlow<List<ArchivedReport>>(emptyList())
    val archivedReports: StateFlow<List<ArchivedReport>> = mutableArchivedReports.asStateFlow()
    private val mutableSnapshot = MutableStateFlow(snapshotLocked())
    val snapshots: StateFlow<Snapshot> = mutableSnapshot.asStateFlow()

    /** Loads the private on-device report archive. Call once from app/service startup. */
    fun initialize(context: Context) = synchronized(lock) {
        if (archiveContext != null) return
        val appContext = context.applicationContext
        archiveContext = appContext
        val loaded = readArchive(appContext)
        val retained = retainSevenDays(loaded)
        mutableArchivedReports.value = retained
        if (retained.size != loaded.size) writeArchive(appContext, retained)
    }

    fun setCollectionEnabled(value: Boolean) = synchronized(lock) {
        enabled = value
        publish()
    }

    /**
     * Returns day-separated reports. The current app process contributes a live report;
     * prior process sessions are read from the seven-day private archive.
     */
    fun reportForPeriod(period: String, snapshot: Snapshot = snapshots.value): String {
        val today = dateKey(0)
        val yesterday = dateKey(-1)
        val from = when (period.uppercase(Locale.ROOT)) {
            "YESTERDAY" -> yesterday
            "WEEK" -> dateKey(-(ARCHIVE_DAYS - 1))
            else -> today
        }
        val through = if (period.equals("YESTERDAY", ignoreCase = true)) yesterday else today
        val entries = mutableArchivedReports.value
            .filter {
                it.dateKey in from..through &&
                    !(it.dateKey == today && it.sessionId == sessionId)
            }
            .toMutableList()

        val hasLiveData = snapshot.eventCallbacksTotal > 0L ||
            snapshot.attemptsTotal > 0L || snapshot.clicksTotal > 0L || snapshot.coalesced > 0L
        if (today in from..through && hasLiveData) {
            entries += ArchivedReport(today, sessionId, System.currentTimeMillis(), report(snapshot))
        }

        val ordered = entries.sortedWith(compareBy<ArchivedReport> { it.dateKey }.thenBy { it.updatedAtMillis })
        return buildString {
            appendLine("RAPIDO STAGE 1 — $period report")
            appendLine("Retained locally for up to seven calendar days. No order/customer details are stored or uploaded.")
            appendLine("Each date/session section is kept separate; percentiles are per session and are not pooled.")
            if (ordered.isEmpty()) {
                appendLine("No observations saved for this period yet. Leave collection ON while genuine Rapido offers arrive.")
            } else {
                ordered.forEachIndexed { index, entry ->
                    appendLine()
                    appendLine("===== ${entry.dateKey} • Session ${index + 1} =====")
                    append(entry.report)
                }
            }
        }
    }

    /** A relevant Rapido callback that passed the runtime/foreground gates. */
    fun recordEventCallback() = synchronized(lock) {
        if (!enabled) return
        eventCallbacksTotal++
        scheduleHotPathPublishLocked()
    }

    fun recordCoalescedRead() = synchronized(lock) {
        if (!enabled) return
        coalesced++
        scheduleHotPathPublishLocked()
    }

    fun beginRead(
        eventUptimeMs: Long?,
        callbackUptimeMs: Long?,
        scheduledUptimeMs: Long? = null,
        readerStartedUptimeMs: Long? = SystemClock.uptimeMillis(),
        elapsedNanos: Long = SystemClock.elapsedRealtimeNanos()
    ): Long? = synchronized(lock) {
        if (!enabled) return null
        val id = nextId++
        attemptsTotal++
        if (reads.size == CAPACITY) {
            reads.removeFirst()
            attemptsOverwritten++
        }
        reads.addLast(
            ReadSample(
                id = id,
                elapsedNanos = elapsedNanos,
                eventUptimeMs = eventUptimeMs,
                callbackUptimeMs = callbackUptimeMs,
                scheduledUptimeMs = scheduledUptimeMs,
                readerStartedUptimeMs = readerStartedUptimeMs,
                outcome = "READING"
            )
        )
        publish()
        id
    }

    fun recordWindowRootAcquired(
        attemptId: Long?,
        uptimeMs: Long = SystemClock.uptimeMillis()
    ) = updateRead(attemptId) { it.copy(windowRootUptimeMs = uptimeMs) }

    fun recordOfferParsed(
        attemptId: Long?,
        uptimeMs: Long = SystemClock.uptimeMillis()
    ) = updateRead(attemptId) { it.copy(offerParsedUptimeMs = uptimeMs) }

    fun recordRulesEvaluated(
        attemptId: Long?,
        uptimeMs: Long = SystemClock.uptimeMillis()
    ) = updateRead(attemptId) { it.copy(rulesEvaluatedUptimeMs = uptimeMs) }

    /** Records which parser source actually produced the validated offer, without storing UI text. */
    fun recordParseSource(attemptId: Long?, source: String) {
        val safeSource = source.takeIf {
            it in setOf(
                "EVENT_SOURCE_SUBTREE",
                "FULL_WINDOW_NO_EVENT_SOURCE",
                "FULL_WINDOW_SOURCE_FALLBACK",
                "FULL_WINDOW_RETRY"
            )
        } ?: "OTHER"
        updateRead(attemptId) { it.copy(parseSource = safeSource) }
    }

    fun markReadOutcome(attemptId: Long?, outcome: String) =
        updateRead(attemptId) { it.copy(outcome = outcome) }

    /**
     * Completes a read without overwriting a more specific outcome recorded by the pipeline.
     * This keeps root/parser/duplicate/forwarded outcomes useful in Admin Settings.
     */
    fun finishRead(attemptId: Long?, fallbackOutcome: String) =
        updateRead(attemptId) {
            if (it.outcome == "READING") it.copy(outcome = fallbackOutcome) else it
        }

    /** Call exactly once at the first real Accept ACTION dispatch for an attempt. */
    fun recordFirstAcceptDispatch(
        attemptId: Long?,
        clickUptimeMs: Long = SystemClock.uptimeMillis(),
        clickElapsedNanos: Long = SystemClock.elapsedRealtimeNanos()
    ) = synchronized(lock) {
        if (!enabled || attemptId == null || !clickedAttemptIds.add(attemptId)) return
        val source = reads.firstOrNull { it.id == attemptId }
        clicksTotal++
        if (clicks.size == CAPACITY) {
            val evicted = clicks.removeFirst()
            clickedAttemptIds.remove(evicted.attemptId)
        }
        fun delta(start: Long?, end: Long?): Double? =
            if (start == null || end == null) null
            else (end - start).toDouble().takeIf { it >= 0.0 }

        clicks.addLast(
            ClickSample(
                attemptId = attemptId,
                callbackToClickMs = delta(source?.callbackUptimeMs, clickUptimeMs),
                eventToClickUptimeMs = delta(source?.eventUptimeMs, clickUptimeMs),
                eventToWindowRootMs = delta(source?.eventUptimeMs, source?.windowRootUptimeMs),
                windowRootToParsedMs = delta(source?.windowRootUptimeMs, source?.offerParsedUptimeMs),
                parsedToRulesMs = delta(source?.offerParsedUptimeMs, source?.rulesEvaluatedUptimeMs),
                rulesToDispatchMs = delta(source?.rulesEvaluatedUptimeMs, clickUptimeMs),
                clickedAtElapsedNanos = clickElapsedNanos
            )
        )
        updateReadLocked(attemptId) { it.copy(outcome = "ACCEPT_DISPATCHED") }
        publish()
    }

    fun reset() = synchronized(lock) {
        // Queue the completed session immediately so a fresh session cannot cancel its archive.
        pendingArchiveWrite?.cancel(false)
        pendingArchiveWrite = null
        pendingHotPathPublish?.cancel(false)
        pendingHotPathPublish = null
        archiveSnapshotLocked(snapshotLocked())
        reads.clear()
        clicks.clear()
        clickedAttemptIds.clear()
        eventCallbacksTotal = 0
        attemptsTotal = 0
        attemptsOverwritten = 0
        coalesced = 0
        clicksTotal = 0
        nextId = 1
        sessionId = UUID.randomUUID().toString()
        publish()
    }

    fun report(snapshot: Snapshot = snapshots.value): String = buildString {
        appendLine("RAPIDO STAGE 1 — real on-device observations (not a speed guarantee)")
        appendLine("Collection ${if (snapshot.enabled) "ON" else "OFF"}; live counters are session-memory; report snapshots are archived locally for up to seven calendar days. Capacity: 128 recent reads + 128 clicked attempts (max 256 objects).")
        appendLine("Relevant Rapido callbacks=${snapshot.eventCallbacksTotal}")
        appendLine("Attempts total=${snapshot.attemptsTotal} retained=${snapshot.attemptsRetained} overwritten=${snapshot.attemptsOverwritten} coalesced=${snapshot.coalesced}")
        appendLine("Clicked retained=${snapshot.clicksRetained} total=${snapshot.clicksTotal}; idle/recovery reads cannot evict click samples.")
        appendLine("Attempts are fresh reads, NOT unique offers. Only the first actual Accept dispatch per attempt enters click metrics; recovery/duplicates do not fabricate clicks.")
        appendLine("ms: N / p50 / p95 / p99 (nearest-rank). N/A=missing or invalid, never zero-filled.")
        appendLine("ALL_ACCEPT_DISPATCHES callback→dispatch return: ${summary(snapshot.clicks.mapNotNull { it.callbackToClickMs }, snapshot.clicks.size)}")
        appendLine("ALL_ACCEPT_DISPATCHES event→dispatch return (uptime): ${summary(snapshot.clicks.mapNotNull { it.eventToClickUptimeMs }, snapshot.clicks.size)}")
        appendLine("WINDOW_CALLBACK event→window root: ${summary(snapshot.clicks.mapNotNull { it.eventToWindowRootMs }, snapshot.clicks.size)}")
        appendLine("WINDOW_CALLBACK window root→offer parsed: ${summary(snapshot.clicks.mapNotNull { it.windowRootToParsedMs }, snapshot.clicks.size)}")
        appendLine("RULE_EVALUATION parsed→rules evaluated: ${summary(snapshot.clicks.mapNotNull { it.parsedToRulesMs }, snapshot.clicks.size)}")
        appendLine("ACCEPT_DISPATCH rules evaluated→dispatch: ${summary(snapshot.clicks.mapNotNull { it.rulesToDispatchMs }, snapshot.clicks.size)}")
        appendLine("Event→callback (uptime): ${summary(snapshot.reads.mapNotNull { sample -> sample.eventUptimeMs?.let { e -> sample.callbackUptimeMs?.let { c -> (c - e).toDouble().takeIf { it >= 0 } } } }, snapshot.reads.size)}")
        appendLine("Callback→scheduled: ${summary(snapshot.reads.mapNotNull { sample -> sample.callbackUptimeMs?.let { c -> sample.scheduledUptimeMs?.let { s -> (s - c).toDouble().takeIf { it >= 0 } } } }, snapshot.reads.size)}")
        appendLine("Callback→reader started: ${summary(snapshot.reads.mapNotNull { sample -> sample.callbackUptimeMs?.let { c -> sample.readerStartedUptimeMs?.let { r -> (r - c).toDouble().takeIf { it >= 0 } } } }, snapshot.reads.size)}")
        appendLine("Read outcomes (retained reads): ${snapshot.reads.groupingBy { it.outcome }.eachCount().toSortedMap().entries.joinToString { "${it.key}=${it.value}" }}")
        appendLine("Parser source (retained reads): ${snapshot.reads.groupingBy { it.parseSource }.eachCount().toSortedMap().entries.joinToString { "${it.key}=${it.value}" }}")
        appendLine("Click cohort: first successful Accept ACTION_CLICK / verified gesture dispatch only; confirmation proof remains separate from dispatch timing.")
    }

    private fun summary(values: List<Double>, cohortSize: Int = values.size): String {
        if (values.isEmpty()) return "N=0/$cohortSize N/A / N/A / N/A"
        val sorted = values.filter { it.isFinite() && it >= 0 }.sorted()
        if (sorted.isEmpty()) return "N=0/$cohortSize N/A / N/A / N/A"
        fun percentile(p: Double): String {
            val rank = ceil(p * sorted.size).toInt().coerceAtLeast(1)
            return "%.3f".format(java.util.Locale.US, sorted[rank - 1])
        }
        return "N=${sorted.size}/$cohortSize ${percentile(.50)} / ${percentile(.95)} / ${percentile(.99)}"
    }

    private fun updateRead(attemptId: Long?, transform: (ReadSample) -> ReadSample) =
        synchronized(lock) {
            if (!enabled || attemptId == null) return@synchronized
            updateReadLocked(attemptId, transform)
            publish()
        }

    private fun updateReadLocked(attemptId: Long, transform: (ReadSample) -> ReadSample) {
        val updated = reads.map { if (it.id == attemptId) transform(it) else it }
        reads.clear()
        updated.forEach(reads::addLast)
    }

    private fun snapshotLocked() = Snapshot(
        enabled, eventCallbacksTotal, attemptsTotal, reads.size, attemptsOverwritten,
        coalesced, clicksTotal, clicks.size, reads.toList(), clicks.toList()
    )

    private fun publish() {
        val snapshot = snapshotLocked()
        mutableSnapshot.value = snapshot
        scheduleArchiveLocked(snapshot)
    }

    // Accessibility callbacks can arrive in large bursts. Keep counters exact under the lock,
    // but publish UI/archive snapshots at most four times per second off the callback path.
    private fun scheduleHotPathPublishLocked() {
        if (pendingHotPathPublish?.isDone == false) return
        pendingHotPathPublish = archiveExecutor.schedule({
            synchronized(lock) {
                pendingHotPathPublish = null
                publish()
            }
        }, HOT_PATH_PUBLISH_INTERVAL_MS, TimeUnit.MILLISECONDS)
    }

    private fun archiveSnapshotLocked(snapshot: Snapshot) {
        val context = archiveContext ?: return
        val hasData = snapshot.eventCallbacksTotal > 0L ||
            snapshot.attemptsTotal > 0L || snapshot.clicksTotal > 0L || snapshot.coalesced > 0L
        if (!hasData) return
        val date = dateKey(0)
        val id = sessionId
        val reportText = report(snapshot)
        archiveExecutor.execute {
            synchronized(lock) {
                val updated = mutableArchivedReports.value.toMutableList()
                val entry = ArchivedReport(date, id, System.currentTimeMillis(), reportText)
                val index = updated.indexOfFirst { it.dateKey == date && it.sessionId == id }
                if (index >= 0) updated[index] = entry else updated += entry
                writeArchive(context, retainSevenDays(updated))
            }
        }
    }

    private fun scheduleArchiveLocked(snapshot: Snapshot = snapshotLocked()) {
        val context = archiveContext ?: return
        val hasData = snapshot.eventCallbacksTotal > 0L ||
            snapshot.attemptsTotal > 0L || snapshot.clicksTotal > 0L || snapshot.coalesced > 0L
        if (!hasData) return
        val date = dateKey(0)
        val id = sessionId
        pendingArchiveWrite?.cancel(false)
        pendingArchiveWrite = archiveExecutor.schedule({
            // Report formatting and percentile sorting stay off the Accessibility callback thread.
            val reportText = report(snapshot)
            synchronized(lock) {
                val updated = mutableArchivedReports.value.toMutableList()
                val entry = ArchivedReport(date, id, System.currentTimeMillis(), reportText)
                val existingIndex = updated.indexOfFirst {
                    it.dateKey == date && it.sessionId == id
                }
                if (existingIndex >= 0) updated[existingIndex] = entry else updated += entry
                val retained = retainSevenDays(updated)
                writeArchive(context, retained)
            }
        }, 400, TimeUnit.MILLISECONDS)
    }

    private fun readArchive(context: Context): List<ArchivedReport> = runCatching {
        val raw = context.getSharedPreferences(ARCHIVE_PREFS, Context.MODE_PRIVATE)
            .getString(ARCHIVE_KEY, null) ?: return emptyList()
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val date = item.optString("date")
                val id = item.optString("session")
                val updated = item.optLong("updated")
                val text = item.optString("report")
                if (date.isNotBlank() && id.isNotBlank() && text.isNotBlank()) {
                    add(ArchivedReport(date, id, updated, text))
                }
            }
        }
    }.getOrElse { emptyList() }

    private fun writeArchive(context: Context, reports: List<ArchivedReport>) {
        val array = JSONArray()
        reports.forEach { entry ->
            array.put(
                JSONObject()
                    .put("date", entry.dateKey)
                    .put("session", entry.sessionId)
                    .put("updated", entry.updatedAtMillis)
                    .put("report", entry.report)
            )
        }
        context.getSharedPreferences(ARCHIVE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(ARCHIVE_KEY, array.toString())
            .commit()
        mutableArchivedReports.value = reports
    }

    private fun retainSevenDays(reports: List<ArchivedReport>): List<ArchivedReport> {
        val oldest = dateKey(-(ARCHIVE_DAYS - 1))
        val today = dateKey(0)
        return reports.filter { it.dateKey in oldest..today }
            .distinctBy { "${it.dateKey}:${it.sessionId}" }
            .sortedWith(compareBy<ArchivedReport> { it.dateKey }.thenBy { it.updatedAtMillis })
    }

    private fun dateKey(offsetDays: Int): String {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, offsetDays)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(calendar.timeInMillis))
    }
}
