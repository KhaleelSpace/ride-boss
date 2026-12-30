package com.example.service

/**
 * Permit one fresh-root retry when Rapido has not exposed its Accept CTA yet.
 * The caller bounds this to one retry per callback so transient UI-tree updates
 * can recover without restoring repeated full-window scans.
 */
internal fun shouldRetryRapidoOfferParse(
    hasOffer: Boolean,
    offerIncomplete: Boolean,
    lastParserFailureStage: String
): Boolean {
    if (hasOffer) return offerIncomplete
    return lastParserFailureStage != "PARSER_RETURNED_NULL"
}
