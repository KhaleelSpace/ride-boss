package com.example.service

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.retryWhen

enum class RuntimeHealth(val label: String) {
    STOPPED("OFF"), STARTING("STARTING"), HEALTHY("RUNNING"),
    RECOVERING("RECOVERING"), DEGRADED("CHECK SERVICE"),
    ACCESSIBILITY_REQUIRED("ACCESSIBILITY REQUIRED")
}

/** Process-local evidence only. The stored preference is intent, never proof of health. */
class RuntimeHealthMonitor(private val clock: () -> Long = { SystemClock.elapsedRealtime() }) {
    private val mutable = MutableStateFlow(RuntimeHealth.STOPPED)
    val state = mutable.asStateFlow()
    @Volatile var requested = false; private set
    private var accessibility = false
    private var foreground = false
    private var ready = false
    private var interrupted = false
    private var heartbeat: Long? = null
    private var processingStart: Long? = null
    private var sessionLeaseRequired = false
    private var sessionLeaseExpiresAt: Long? = null
    var lastEvent: Long? = null; private set
    var lastProcessingEnd: Long? = null; private set

    @Synchronized fun request(enabled: Boolean) { requested = enabled; publish() }
    @Synchronized fun requireSessionLease() {
        sessionLeaseRequired = true
        sessionLeaseExpiresAt = null
        publish()
    }
    @Synchronized fun confirmSessionLease(durationMs: Long = SESSION_LEASE_DURATION_MS) {
        if (sessionLeaseRequired) sessionLeaseExpiresAt = clock() + durationMs
        publish()
    }
    @Synchronized fun invalidateSessionLease() {
        if (sessionLeaseRequired) sessionLeaseExpiresAt = null
        publish()
    }
    @Synchronized fun releaseSessionLease() {
        sessionLeaseRequired = false
        sessionLeaseExpiresAt = null
        publish()
    }
    @Synchronized fun isSessionLeaseValid(): Boolean =
        !sessionLeaseRequired || (sessionLeaseExpiresAt?.let { clock() < it } == true)
    @Synchronized fun accessibility(connected: Boolean) {
        accessibility = connected
        if (!connected) { heartbeat = null; ready = false }
        publish()
    }
    @Synchronized fun foreground(alive: Boolean) { foreground = alive; publish() }
    @Synchronized fun interrupted() { interrupted = true; heartbeat = null; publish() }
    @Synchronized fun event() { lastEvent = clock() }
    @Synchronized fun probe(cacheReady: Boolean) {
        ready = cacheReady
        heartbeat = clock()
        interrupted = false
        publish()
    }
    @Synchronized fun processingStarted() { processingStart = clock(); publish() }
    @Synchronized fun processingEnded() {
        processingStart = null; lastProcessingEnd = clock(); publish()
    }
    @Synchronized fun recovering() { interrupted = true; heartbeat = null; publish() }
    @Synchronized fun tick() { publish() }
    @Synchronized fun isWorkerStale(): Boolean = processingStart?.let { clock() - it >= WORKER_DEADLINE_MS } == true
    private fun publish() {
        mutable.value = when {
            !requested -> RuntimeHealth.STOPPED
            !accessibility -> RuntimeHealth.ACCESSIBILITY_REQUIRED
            !foreground -> RuntimeHealth.RECOVERING
            !isSessionLeaseValid() -> RuntimeHealth.DEGRADED
            isWorkerStale() -> RuntimeHealth.DEGRADED
            interrupted -> RuntimeHealth.RECOVERING
            !ready || heartbeat == null -> RuntimeHealth.STARTING
            clock() - heartbeat!! > HEARTBEAT_STALE_MS -> RuntimeHealth.DEGRADED
            else -> RuntimeHealth.HEALTHY
        }
    }
    companion object {
        const val WORKER_DEADLINE_MS = 10_000L
        const val HEARTBEAT_STALE_MS = 30_000L
        const val SESSION_LEASE_RENEW_INTERVAL_MS = 30_000L
        const val SESSION_LEASE_DURATION_MS = 90_000L
    }
}

object RideRuntime {
    val health = RuntimeHealthMonitor()
}

/** Retry transient upstream failures; cancellation must always stop the collector. */
fun <T> Flow<T>.recoverRuntimeFlow(onFailure: (Throwable) -> Unit = {}): Flow<T> = retryWhen { cause, attempt ->
    if (cause is CancellationException) throw cause
    onFailure(cause)
    delay((1_000L * (1L shl attempt.coerceAtMost(5).toInt())).coerceAtMost(30_000L))
    true
}
