package com.example

import com.example.service.shouldRetryRapidoOfferParse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoParsingPolicyTest {
    @Test
    fun missingAcceptCtaWaitsForNextAccessibilityEventInsteadOfRepeatingWindowScans() {
        assertFalse(
            shouldRetryRapidoOfferParse(
                hasOffer = false,
                offerIncomplete = false,
                lastParserFailureStage = "ACCEPT_NODE_NOT_FOUND"
            )
        )
    }

    @Test
    fun incompleteOfferStillUsesBoundedRetriesAfterAcceptCtaWasFound() {
        assertTrue(
            shouldRetryRapidoOfferParse(
                hasOffer = true,
                offerIncomplete = true,
                lastParserFailureStage = "PARSER_RETURNED_NULL"
            )
        )
        assertFalse(
            shouldRetryRapidoOfferParse(
                hasOffer = true,
                offerIncomplete = false,
                lastParserFailureStage = "PARSER_RETURNED_NULL"
            )
        )
    }

    @Test
    fun nonAcceptParserFailuresRetainExistingBoundedRecovery() {
        assertTrue(
            shouldRetryRapidoOfferParse(
                hasOffer = false,
                offerIncomplete = false,
                lastParserFailureStage = "OFFER_FIELDS_NOT_PARSED"
            )
        )
    }
}
