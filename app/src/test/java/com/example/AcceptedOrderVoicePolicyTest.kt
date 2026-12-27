package com.example

import com.example.model.RidePlatform
import com.example.model.RuleDecision
import com.example.service.AcceptedOrderVoicePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcceptedOrderVoicePolicyTest {
    @Test
    fun onlyConfirmedRapidoAcceptsWithVoiceEnabledAndSupportedLanguageAreEligible() {
        assertTrue(
            AcceptedOrderVoicePolicy.isEligible(
                RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, true, "en"
            )
        )
        assertTrue(
            AcceptedOrderVoicePolicy.isEligible(
                RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, true, "hi"
            )
        )
        assertTrue(
            AcceptedOrderVoicePolicy.isEligible(
                RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, true, "te"
            )
        )
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.RAPIDO, RuleDecision.ACCEPT, false, true, "en"))
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.RAPIDO, RuleDecision.REJECT, true, true, "en"))
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, false, "en"))
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.OLA, RuleDecision.ACCEPT, true, true, "en"))
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, true, "fr"))
    }

    @Test
    fun buildsEnglishHindiAndTeluguPhrasesWithConciseDropLocality() {
        assertEquals(
            "Rapido order accepted. Fare 120 rupees. Drop Charminar.",
            AcceptedOrderVoicePolicy.buildAnnouncement("en", 120f, "Charminar")
        )
        assertEquals(
            "Rapido order accepted. Fare 120.5 rupees. Drop Toli Chowki.",
            AcceptedOrderVoicePolicy.buildAnnouncement("en", 120.5f, "Toli Chowki - Flora Arcade, Raghava Colony")
        )
        assertEquals(
            "रैपिडो ऑर्डर स्वीकार हो गया। किराया 120 रुपये। ड्रॉप चारमीनार।",
            AcceptedOrderVoicePolicy.buildAnnouncement("hi", 120f, "चारमीनार")
        )
        assertEquals(
            "రాపిడో ఆర్డర్ యాక్సెప్ట్ అయింది. ఛార్జీ 120 రూపాయలు. డ్రాప్ చార్మినార్.",
            AcceptedOrderVoicePolicy.buildAnnouncement("te", 120f, "చార్మినార్")
        )
    }

    @Test
    fun omitsUnknownDropAndRejectsInvalidFare() {
        assertEquals(
            "Rapido order accepted. Fare 80 rupees.",
            AcceptedOrderVoicePolicy.buildAnnouncement("en", 80f, "Not available")
        )
        assertNull(AcceptedOrderVoicePolicy.buildAnnouncement("en", 0f, "Charminar"))
        assertNull(AcceptedOrderVoicePolicy.buildAnnouncement("en", Float.NaN, "Charminar"))
    }

    @Test
    fun unknownLanguageNormalizesToEnglishForSafePreviewButDoesNotPassEligibility() {
        assertEquals("en", AcceptedOrderVoicePolicy.normalizeLanguage("xx"))
        assertFalse(AcceptedOrderVoicePolicy.isEligible(RidePlatform.RAPIDO, RuleDecision.ACCEPT, true, true, "xx"))
    }
}
