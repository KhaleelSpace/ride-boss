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
    ACCESSIBILITY_REQUIRED("ACCESSIBILITY REQUIRED"),
    ACCESSIBILITY_CONNECTING("CONNECTING ACCESSIBILITY"),
    ACCESSIBILITY_UNAVAILABLE("CHECK ACCESSIBILITY")
}

/** Process-local evidence only. The stored preference is intent, never proof of health. */
class RuntimeHealthMonitor(private val clock: () -> Long = { SystemClock.elapsedRealtime() }) {
    private val mutable = MutableStateFlow(RuntimeHealth.STOPPED)
    val state = mutable.asStateFlow()
    @Volatile var requested = false; private set
    private var accessibility = false
    // Enabled in Android Settings != bound by Android. Never report RUNNING for settings alone.
    private var accessibilityPermissionEnabled = false
    private var accessibilityWaitingSince: Long? = null
    private var foreground = false
    private var ready = false
    private var interrupted = false
    private var heartbeat: Long? = null
    private var processingStart: Long? = null
    var lastEvent: Long? = null; private set
    var lastProcessingEnd: Long? = null; private set

    @Synchronized fun request(enabled: Boolean) { requested = enabled; publish() }
    @Synchronized fun accessibility(connected: Boolean) {
        accessibility = connected
        if (connected) accessibilityPermissionEnabled = true // onServiceConnected is authoritative
        if (!connected) { heartbeat = null; ready = false }
        publish()
    }
    /** An Android settings grant helps distinguish late binding from a genuinely missing grant. */
    @Synchronized fun accessibilityPermission(enabled: Boolean) {
        accessibilityPermissionEnabled = enabled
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
        if (requested && !accessibility && accessibilityPermissionEnabled) {
            if (accessibilityWaitingSince == null) accessibilityWaitingSince = clock()
        } else {
            accessibilityWaitingSince = null
        }
        mutable.value = when {
            !requested -> RuntimeHealth.STOPPED
            !accessibility && !accessibilityPermissionEnabled -> RuntimeHealth.ACCESSIBILITY_REQUIRED
            !accessibility && clock() - (accessibilityWaitingSince ?: clock()) < ACCESSIBILITY_BIND_GRACE_MS ->
                RuntimeHealth.ACCESSIBILITY_CONNECTING
            !accessibility -> RuntimeHealth.ACCESSIBILITY_UNAVAILABLE
            !foreground -> RuntimeHealth.RECOVERING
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
        const val ACCESSIBILITY_BIND_GRACE_MS = 20_000L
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
