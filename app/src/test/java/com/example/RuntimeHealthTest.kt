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
    @Test fun enabledButNotBoundIsConnectingNotPermissionRequired() {
        val m = monitor()
        m.accessibilityPermission(true)
        m.request(true)
        assertEquals(RuntimeHealth.ACCESSIBILITY_CONNECTING, m.state.value)
        assertNotEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun disconnectedWhileSettingsStillEnabledDoesNotFalselyRequirePermission() {
        val m = monitor(); healthy(m); m.accessibility(false)
        assertEquals(RuntimeHealth.ACCESSIBILITY_CONNECTING, m.state.value)
        assertNotEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun unboundAfterGracePromptsCheckServiceButCannotReportRunning() {
        val m = monitor()
        m.accessibilityPermission(true); m.request(true)
        now += RuntimeHealthMonitor.ACCESSIBILITY_BIND_GRACE_MS - 1; m.tick()
        assertEquals(RuntimeHealth.ACCESSIBILITY_CONNECTING, m.state.value)
        now += 1; m.tick()
        assertEquals(RuntimeHealth.ACCESSIBILITY_UNAVAILABLE, m.state.value)
    }
    @Test fun delayedSystemBindingBecomesHealthyOnlyAfterActualCallback() {
        val m = monitor()
        m.accessibilityPermission(true); m.request(true); m.foreground(true); m.probe(true)
        assertNotEquals(RuntimeHealth.HEALTHY, m.state.value)
        m.accessibility(true); m.probe(true)
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
    }
    @Test fun revokedPermissionStillRequiresAccessibility() {
        val m = monitor()
        m.accessibilityPermission(true); m.request(true)
        m.accessibilityPermission(false)
        assertEquals(RuntimeHealth.ACCESSIBILITY_REQUIRED, m.state.value)
    }
    @Test fun realDisconnectAfterPreviouslyHealthyBecomesCheckServiceNotFalseRunning() {
        val m = monitor(); healthy(m); m.accessibility(false)
        now += RuntimeHealthMonitor.ACCESSIBILITY_BIND_GRACE_MS; m.tick()
        assertEquals(RuntimeHealth.ACCESSIBILITY_UNAVAILABLE, m.state.value)
        m.accessibility(true); m.probe(true)
        assertEquals(RuntimeHealth.HEALTHY, m.state.value)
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
