package com.example

import com.example.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeHealthTest {
    private var now = 0L
    private fun monitor() = RuntimeHealthMonitor { now }
    private fun healthy(m: RuntimeHealthMonitor) {
        m.request(true); m.accessibility(true); m.foreground(true); m.probe(true)
    }
    @Test fun requestedOnDeadForegroundIsNotRunning() {
        val m = monitor(); m.request(true); m.accessibility(true); m.probe(true)
        assertEquals(RuntimeHealth.RECOVERING, m.state.value)
    }
    @Test fun healthyRequiresAllEvidence() {
        val m = monitor(); healthy(m)
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
        assertEquals("RUNNING", m.state.value.label)
    }
    @Test fun interruptImmediatelyRevokesHealth() {
        val m = monitor(); healthy(m); m.interrupted()
        assertEquals(RuntimeHealth.RECOVERING, m.state.value)
    }
    @Test fun disconnectedRequiresAccessibility() {
        val m = monitor(); healthy(m); m.accessibility(false)
        assertEquals(RuntimeHealth.ACCESSIBILITY_REQUIRED, m.state.value)
    }
    @Test fun unexpectedForegroundStopRevokesHealth() {
        val m = monitor(); healthy(m); m.foreground(false)
        assertNotEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun staleWorkerCannotBeHealedByHeartbeatAlone() {
        val m = monitor(); healthy(m); m.processingStarted()
        now += RuntimeHealthMonitor.WORKER_DEADLINE_MS
        m.probe(true)
        assertEquals(RuntimeHealth.DEGRADED, m.state.value)
        m.processingEnded(); m.probe(true)
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun staleHeartbeatRevokesRunning() {
        val m = monitor(); healthy(m)
        now += RuntimeHealthMonitor.HEARTBEAT_STALE_MS + 1; m.tick()
        assertEquals(RuntimeHealth.DEGRADED, m.state.value)
    }
    @Test fun idleDriverDoesNotNeedOrdersToBeHealthy() {
        val m = monitor(); healthy(m)
        repeat(100) { now += 10_000; m.probe(true) }
        assertNull(m.lastEvent)
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun recreationDoesNotRestoreHealthy() {
        val m = monitor(); healthy(m)
        val recreated = monitor(); recreated.request(true)
        assertEquals(RuntimeHealth.ACCESSIBILITY_REQUIRED, recreated.state.value)
    }
    @Test fun stoppedWinsOverOldServiceEvidence() {
        val m = monitor(); healthy(m); m.request(false); m.probe(true)
        assertEquals(RuntimeHealth.STOPPED, m.state.value)
    }
    @Test fun failedRulesCannotReportHealthy() {
        val m = monitor(); healthy(m); m.probe(false)
        assertNotEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun transientCollectorFailureRestartsWithBackoff() = runTest {
        var attempts = 0
        val values = mutableListOf<Int>()
        val source = flow {
            attempts++
            if (attempts < 3) throw java.io.IOException("temporary")
            emit(42)
        }
        val job = launch { source.recoverRuntimeFlow().collect { values += it } }
        runCurrent(); assertEquals(1, attempts)
        advanceTimeBy(999); runCurrent(); assertEquals(1, attempts)
        advanceUntilIdle()
        assertEquals(3, attempts); assertEquals(listOf(42), values)
        job.join()
    }
    @Test fun sessionLeaseMustBeServerConfirmedBeforeLiveRuntimeIsHealthy() {
        val m = monitor()
        m.request(true)
        m.accessibility(true)
        m.foreground(true)
        m.probe(true)
        m.requireSessionLease()
        assertFalse(m.isSessionLeaseValid())
        assertEquals(RuntimeHealth.DEGRADED, m.state.value)

        m.confirmSessionLease()
        assertTrue(m.isSessionLeaseValid())
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)

        now += RuntimeHealthMonitor.SESSION_LEASE_DURATION_MS
        m.tick()
        assertFalse(m.isSessionLeaseValid())
        assertEquals(RuntimeHealth.DEGRADED, m.state.value)
    }

    @Test fun successfulRevalidationRenewsExpiredLeaseWithoutRecreatingRuntime() {
        val m = monitor()
        healthy(m)
        m.requireSessionLease()
        m.confirmSessionLease()
        now += RuntimeHealthMonitor.SESSION_LEASE_DURATION_MS + 1
        m.tick()
        assertFalse(m.isSessionLeaseValid())
        m.confirmSessionLease()
        assertTrue(m.isSessionLeaseValid())
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
    }

    @Test fun sessionLeaseRenewalIntervalIsLessThanLeaseDuration() {
        assertTrue(
            RuntimeHealthMonitor.SESSION_LEASE_RENEW_INTERVAL_MS <
                RuntimeHealthMonitor.SESSION_LEASE_DURATION_MS
        )
    }

    @Test fun cancellationDoesNotRestartCollector() = runTest {
        var attempts = 0
        val job = launch {
            flow<Int> { attempts++; throw CancellationException("stop") }
                .recoverRuntimeFlow().collect()
        }
        advanceUntilIdle()
        assertEquals(1, attempts); assertTrue(job.isCancelled)
    }
}
