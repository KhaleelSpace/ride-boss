package com.example.service

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque
import kotlin.math.ceil

/**
 * Stage 1 Rapido diagnostics. Process-memory only; intentionally not persisted or uploaded.
 * Read and clicked-attempt cohorts have independent bounded retention.
 */
object RapidoStageOneTelemetry {
    private const val CAPACITY = 128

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
        val outcome: String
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
    private val mutableSnapshot = MutableStateFlow(snapshotLocked())
    val snapshots: StateFlow<Snapshot> = mutableSnapshot.asStateFlow()

    fun setCollectionEnabled(value: Boolean) = synchronized(lock) {
        enabled = value
        publish()
    }

    /** A relevant Rapido callback that passed the runtime/foreground gates. */
    fun recordEventCallback() = synchronized(lock) {
        if (!enabled) return
        eventCallbacksTotal++
        publish()
    }

    fun recordCoalescedRead() = synchronized(lock) {
        if (!enabled) return
        coalesced++
        publish()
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
        reads.clear()
        clicks.clear()
        clickedAttemptIds.clear()
        eventCallbacksTotal = 0
        attemptsTotal = 0
        attemptsOverwritten = 0
        coalesced = 0
        clicksTotal = 0
        nextId = 1
        publish()
    }

    fun report(snapshot: Snapshot = snapshots.value): String = buildString {
        appendLine("RAPIDO STAGE 1 — real on-device observations (not a speed guarantee)")
        appendLine("Collection ${if (snapshot.enabled) "ON" else "OFF"}; memory only; resets on process death. Capacity: 128 recent reads + 128 clicked attempts (max 256 objects).")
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

    private inline fun updateRead(attemptId: Long?, transform: (ReadSample) -> ReadSample) =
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

    private fun publish() { mutableSnapshot.value = snapshotLocked() }
}
