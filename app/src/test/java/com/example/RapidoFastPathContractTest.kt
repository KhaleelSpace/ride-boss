package com.example

import java.io.File
import com.example.model.RidePlatform
import com.example.model.RidePopupData
import com.example.model.RuleDecision
import com.example.service.shouldPreserveConfirmedRapidoPopup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the Rapido source-first snapshot route and its final target/session safety checks. */
class RapidoFastPathContractTest {

    private fun source(relative: String): String {
        val path = "src/main/java/com/example/$relative"
        return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    }

    @Test
    fun accessibilityReaderUsesSourceFirstThenVerifiedFullWindowFallback() {
        val service = source("service/RideAccessibilityService.kt")
        val adapter = source("platform/PlatformAdapters.kt")

        assertTrue(service.contains("AccessibilityNodeInfo.obtain(it)"))
        assertTrue(service.contains("pendingEventSource = eventSourceCopy"))
        assertTrue(service.contains("processPlatformHierarchy("))
        assertTrue(service.contains("parseOfferSnapshotFromSubtree("))
        assertTrue(service.contains("findVerifiedRapidoRootFromEventSource(eventSource)"))
        assertTrue(service.contains("sourceWindow.layer < topApplicationLayer"))
        assertTrue(service.contains("RAPIDO_EVENT_SOURCE_WINDOW_ROOT_USED"))
        assertTrue(service.contains("RAPIDO_EVENT_SOURCE_SNAPSHOT_USED"))
        assertTrue(service.contains("RAPIDO_EVENT_SOURCE_FALLBACK_TO_WINDOW"))
        assertTrue(service.contains("recordParseSource(stageOneAttemptId, \"EVENT_SOURCE_SUBTREE\")"))
        assertTrue(service.contains("TYPE_VIEW_CLICKED"))

        val subtreeParser = adapter.substringAfter("fun parseOfferSnapshotFromSubtree(")
            .substringBefore("private fun parseOfferSnapshotInternal(")
        assertTrue(subtreeParser.contains("subtreeRoot.windowId != fullRapidoRoot.windowId"))
        assertTrue(subtreeParser.contains("sourceSubtreeOnly = true"))
        assertFalse(subtreeParser.contains("findAcceptNode(node)"))
    }

    @Test
    fun parserCapturesOneOfferCardAndExactAcceptTargetTogether() {
        val adapter = source("platform/PlatformAdapters.kt")
        assertTrue(adapter.contains("data class RapidoOfferSnapshot("))
        assertTrue(adapter.contains("val acceptNode: AccessibilityNodeInfo"))
        assertTrue(adapter.contains("val orderCardContainer: AccessibilityNodeInfo"))
        assertTrue(adapter.contains("fun parseOfferSnapshot("))
        assertTrue(adapter.contains("findOrderCardSnapshot(acceptNode, node)"))
        assertTrue(adapter.contains("extractContainerTexts(child, parentTexts)"))
        assertTrue(adapter.contains("findAcceptNodeInSubtree(root: AccessibilityNodeInfo)"))
    }

    @Test
    fun parserFailureDiagnosticsAreStageSpecificAndContainNoOfferText() {
        val adapter = source("platform/PlatformAdapters.kt")
        val service = source("service/RideAccessibilityService.kt")

        listOf(
            "SOURCE_SCOPE_MISMATCH",
            "ACCEPT_NODE_NOT_FOUND",
            "ORDER_CARD_NOT_FOUND",
            "ORDER_CARD_TEXT_EMPTY",
            "OFFER_FIELDS_NOT_PARSED"
        ).forEach { stage -> assertTrue(adapter.contains(stage)) }
        assertTrue(service.contains("lastParserFailureStage"))
        assertTrue(service.contains("PARSE_\${lastParserFailureStage}"))
        assertFalse(service.contains("appendLine(offer.pickupArea)"))
        assertFalse(service.contains("appendLine(offer.dropArea)"))
    }

    @Test
    fun firstAcceptUsesRefreshedSameCardTargetAndDefersFullWindowConfirmationRead() {
        val adapter = source("platform/PlatformAdapters.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")

        assertTrue(adapter.contains("fun performAcceptWithSnapshot("))
        assertTrue(adapter.contains("isSnapshotStillCurrent(dispatchRoot, dispatchSnapshot, expectedOffer, executor)"))
        assertTrue(adapter.contains("executor.performAcceptWithPrevalidatedNode("))
        assertTrue(adapter.contains("rootNode.refresh()"))
        assertTrue(adapter.contains("acceptNode.refresh()"))
        assertTrue(adapter.contains("isNodeWithin(snapshot.acceptNode, snapshot.orderCardContainer)"))
        assertTrue(adapter.contains("normalizedLocation(currentOffer.pickupArea) == normalizedLocation(expectedOffer.pickupArea)"))
        assertTrue(adapter.contains("sameNumber(currentOffer.fareInRupees, expectedOffer.fareInRupees)"))
        assertTrue(adapter.contains("sameNumber(currentOffer.baseFareInRupees, expectedOffer.baseFareInRupees)"))
        assertTrue(adapter.contains("sameNumber(currentOffer.extraAmountInRupees, expectedOffer.extraAmountInRupees)"))
        assertTrue(adapter.contains("currentIsMultiStop == expectedOffer.isMultiStopOrder"))

        val fastExecutor = adapter.substringAfter("fun performAcceptWithPrevalidatedNode(")
            .substringBefore("override fun performAcceptAndVerify(rootNode:")
        assertTrue(fastExecutor.contains("RapidoAcceptResult.PendingConfirmation"))
        assertFalse(fastExecutor.contains("checkConfirmationObservation("))
        assertTrue(fastExecutor.contains("[FAST ACCEPT EXACT CTA CLICK]"))
        assertTrue(fastExecutor.contains("[FAST ACCEPT CLICKABLE PARENT FALLBACK]"))
        assertTrue(fastExecutor.contains("isContainerOrOversizedTarget(clickableNode, cardContainer)"))
        val exactCtaClick = fastExecutor.indexOf("acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)")
        val parentFallbackClick = fastExecutor.indexOf("clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)")
        val gestureFallback = fastExecutor.indexOf("dispatchLastResortTap(")
        assertTrue(exactCtaClick >= 0)
        assertTrue(parentFallbackClick > exactCtaClick)
        assertTrue(gestureFallback > parentFallbackClick)
        // Preserve the original semantic Accept-node gesture target from the working executor.
        assertTrue(fastExecutor.contains("acceptNode.getBoundsInScreen(bounds)"))
        assertTrue(fastExecutor.contains("isFreshRapidoAcceptTarget(root, acceptNode)"))
        assertTrue(fastExecutor.contains("belongsToCard(acceptNode)"))

        assertTrue(coordinator.contains("rapidoOfferSnapshot: com.example.platform.RapidoOfferSnapshot? = null"))
        assertTrue(coordinator.contains("adapter.performAcceptWithSnapshot("))
        assertTrue(coordinator.contains("adapter.performAcceptWithResult(rootNode, offer.bookingId)"))
    }

    @Test
    fun optimizationDoesNotReplaceExistingFilterEngineOrChangeRejectPath() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val rules = source("rules/RideRuleEngine.kt")
        val adapter = source("platform/PlatformAdapters.kt")

        assertTrue(coordinator.contains("ruleEngine.evaluateRide("))
        assertTrue(rules.contains("val matchedNoGo ="))
        assertTrue(coordinator.contains("filterConfig.isAutoDeclineBadRidesEnabled"))
        assertTrue(coordinator.contains("rejectAdapter.performRejectWithNode(rootNode, offer.bookingId)"))
        assertTrue(adapter.contains("override fun performReject(rootNode: Any?, bookingId: String?)"))
        assertFalse(coordinator.contains("rapidoOfferSnapshot?.let { it.offer } ?: offer"))
    }

    @Test
    fun failedOrTakenByAnotherAcceptIsNotCountedAsDispatchedClick() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val taken = coordinator.substringAfter("is com.example.platform.RapidoAcceptResult.TakenByAnother ->")
            .substringBefore("is com.example.platform.RapidoAcceptResult.Failed ->")
        val failed = coordinator.substringAfter("is com.example.platform.RapidoAcceptResult.Failed ->")
            .substringBefore("\n                        }")
        assertTrue(taken.contains("clicksDispatched = 0"))
        assertTrue(failed.contains("clicksDispatched = 0"))
        assertTrue(failed.contains("[ACCEPT_FAILED] reason="))
        assertFalse(taken.contains("clicksDispatched = 1"))
        assertFalse(failed.contains("clicksDispatched = 1"))
    }

    @Test
    fun accessibilityServiceDeclaresGestureCapabilityForTapFallback() {
        val configPath = listOf(
            File("src/main/res/xml/accessibility_service_config.xml"),
            File("app/src/main/res/xml/accessibility_service_config.xml")
        ).first { it.isFile }
        val config = configPath.readText()

        assertTrue(config.contains("android:canPerformGestures=\"true\""))
    }

    @Test
    fun confirmedRapidoPopupSurvivesAutomationCleanupWhileWindowAttachmentIsPending() {
        val popup = RidePopupData(
            bookingId = "RP_CONFIRMED_POPUP_PENDING_ATTACH",
            platform = RidePlatform.RAPIDO,
            fareInRupees = 53f,
            pickupDistanceKm = 0.8f,
            dropDistanceKm = 2f,
            pickupArea = "Pickup",
            dropArea = "Drop",
            decision = RuleDecision.ACCEPT,
            decisionReason = "Main Filter matched",
            appliedRule = "MAIN_FILTER",
            automationReminder = "Ride Boss is OFF after confirmed acceptance."
        )

        assertTrue(shouldPreserveConfirmedRapidoPopup("automation_off", popup))
        assertTrue(shouldPreserveConfirmedRapidoPopup("automation_off_event", popup))
        assertTrue(shouldPreserveConfirmedRapidoPopup("service_cleanup", popup))

        // Explicit user dismissal and the five-minute expiry must still remove the popup.
        assertFalse(shouldPreserveConfirmedRapidoPopup("user", popup))
        assertFalse(shouldPreserveConfirmedRapidoPopup("close_button", popup))
        assertFalse(shouldPreserveConfirmedRapidoPopup("dismiss_overlay", popup))
        assertFalse(shouldPreserveConfirmedRapidoPopup("countdown_expired", popup))
    }

    @Test
    fun confirmedRapidoPopupCollapsesToAmountBallEvenWithAutomationReminder() {
        val overlay = source("service/RideOverlayManager.kt")
        val countdown = overlay.substringAfter("// After ~4 seconds of initial display")
            .substringBefore("// Reached 00:00")

        assertTrue(overlay.contains("pendingPopupData = popupData"))
        assertTrue(overlay.contains("_activePopup.value ?: pendingPopupData"))
        assertTrue(countdown.contains("remainingSeconds == 296"))
        assertTrue(countdown.contains("collapseToCompact()"))
        assertFalse(countdown.contains("popupData.automationReminder.isNullOrBlank()"))
    }

}
