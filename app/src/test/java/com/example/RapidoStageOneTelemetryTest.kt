package com.example

import com.example.service.RapidoStageOneTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoStageOneTelemetryTest {

    @Test
    fun firstAcceptDispatchRecordsPipelineStagesOnceAndKeepsSpecificOutcome() {
        RapidoStageOneTelemetry.reset()
        RapidoStageOneTelemetry.setCollectionEnabled(true)
        RapidoStageOneTelemetry.recordEventCallback()

        val attemptId = RapidoStageOneTelemetry.beginRead(
            eventUptimeMs = 100L,
            callbackUptimeMs = 110L,
            scheduledUptimeMs = 112L,
            readerStartedUptimeMs = 120L,
            elapsedNanos = 1_000_000L
        ) ?: error("Enabled collection should create a read attempt")

        RapidoStageOneTelemetry.recordWindowRootAcquired(attemptId, uptimeMs = 125L)
        RapidoStageOneTelemetry.recordOfferParsed(attemptId, uptimeMs = 130L)
        RapidoStageOneTelemetry.recordRulesEvaluated(attemptId, uptimeMs = 140L)
        RapidoStageOneTelemetry.markReadOutcome(attemptId, "OFFER_FORWARDED")
        RapidoStageOneTelemetry.recordFirstAcceptDispatch(
            attemptId,
            clickUptimeMs = 150L,
            clickElapsedNanos = 2_000_000L
        )
        // A retry/recovery callback for the same read must not create another click sample.
        RapidoStageOneTelemetry.recordFirstAcceptDispatch(
            attemptId,
            clickUptimeMs = 170L,
            clickElapsedNanos = 3_000_000L
        )
        RapidoStageOneTelemetry.finishRead(attemptId, "READ_COMPLETE")

        val snapshot = RapidoStageOneTelemetry.snapshots.value
        assertEquals(1L, snapshot.eventCallbacksTotal)
        assertEquals(1L, snapshot.attemptsTotal)
        assertEquals(1L, snapshot.clicksTotal)
        assertEquals(1, snapshot.clicksRetained)
        assertEquals("ACCEPT_DISPATCHED", snapshot.reads.single().outcome)

        val click = snapshot.clicks.single()
        assertEquals(40.0, click.callbackToClickMs!!, 0.0)
        assertEquals(50.0, click.eventToClickUptimeMs!!, 0.0)
        assertEquals(25.0, click.eventToWindowRootMs!!, 0.0)
        assertEquals(5.0, click.windowRootToParsedMs!!, 0.0)
        assertEquals(10.0, click.parsedToRulesMs!!, 0.0)
        assertEquals(10.0, click.rulesToDispatchMs!!, 0.0)

        val report = RapidoStageOneTelemetry.report(snapshot)
        assertTrue(report.contains("Relevant Rapido callbacks=1"))
        assertTrue(report.contains("WINDOW_CALLBACK event→window root: N=1/1 25.000"))
        assertTrue(report.contains("WINDOW_CALLBACK window root→offer parsed: N=1/1 5.000"))
        assertTrue(report.contains("RULE_EVALUATION parsed→rules evaluated: N=1/1 10.000"))
        assertTrue(report.contains("ACCEPT_DISPATCH rules evaluated→dispatch: N=1/1 10.000"))
    }

    @Test
    fun parserSourceIsRecordedInTheLocalReportWithoutOrderContent() {
        RapidoStageOneTelemetry.reset()
        RapidoStageOneTelemetry.setCollectionEnabled(true)
        val attemptId = RapidoStageOneTelemetry.beginRead(
            eventUptimeMs = 100L,
            callbackUptimeMs = 110L,
            scheduledUptimeMs = 112L,
            readerStartedUptimeMs = 120L,
            elapsedNanos = 1_000_000L
        ) ?: error("Enabled collection should create a read attempt")

        RapidoStageOneTelemetry.recordParseSource(attemptId, "EVENT_SOURCE_SUBTREE")
        RapidoStageOneTelemetry.markReadOutcome(attemptId, "OFFER_FORWARDED")

        val snapshot = RapidoStageOneTelemetry.snapshots.value
        assertEquals("EVENT_SOURCE_SUBTREE", snapshot.reads.single().parseSource)
        assertTrue(RapidoStageOneTelemetry.report(snapshot).contains("Parser source (retained reads): EVENT_SOURCE_SUBTREE=1"))
    }

    @Test
    fun collectionOffDoesNotRecordNewCallbacksReadsOrClicks() {
        RapidoStageOneTelemetry.reset()
        RapidoStageOneTelemetry.setCollectionEnabled(false)
        RapidoStageOneTelemetry.recordEventCallback()
        RapidoStageOneTelemetry.recordCoalescedRead()

        val attemptId = RapidoStageOneTelemetry.beginRead(
            eventUptimeMs = 100L,
            callbackUptimeMs = 110L,
            scheduledUptimeMs = 112L,
            readerStartedUptimeMs = 120L,
            elapsedNanos = 1_000_000L
        )

        assertNull(attemptId)
        val snapshot = RapidoStageOneTelemetry.snapshots.value
        assertFalse(snapshot.enabled)
        assertEquals(0L, snapshot.eventCallbacksTotal)
        assertEquals(0L, snapshot.attemptsTotal)
        assertEquals(0L, snapshot.clicksTotal)
        // Do not leak the disabled state into other tests sharing this process.
        RapidoStageOneTelemetry.setCollectionEnabled(true)
    }
}
