package com.example.service

/**
 * Avoid delayed full-window rescans when the verified Rapido hierarchy has no Accept CTA.
 * A later Accessibility callback will trigger a fresh read if Rapido subsequently adds one.
 * Missing offer fields still use the existing bounded retries because the CTA is already present.
 */
internal fun shouldRetryRapidoOfferParse(
    hasOffer: Boolean,
    offerIncomplete: Boolean,
    lastParserFailureStage: String
): Boolean {
    if (hasOffer) return offerIncomplete
    return lastParserFailureStage != "ACCEPT_NODE_NOT_FOUND"
}
