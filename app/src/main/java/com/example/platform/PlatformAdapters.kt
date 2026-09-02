package com.example.platform

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import java.util.UUID
import java.util.regex.Pattern

interface PlatformAdapter {
    val platform: RidePlatform
    val packageName: String
    val isAppInstalled: Boolean

    fun isMatchingPackage(pkg: String): Boolean
    fun parseRideEvent(rawPayload: Any): RideRuleInput?
    fun parseNodeTexts(texts: List<String>): RideRuleInput?
    suspend fun performAccept(bookingId: String): Boolean
    suspend fun performReject(bookingId: String): Boolean
    suspend fun performSkip(bookingId: String): Boolean
}

abstract class BasePlatformAdapter : PlatformAdapter {

    protected fun extractFare(text: String): Float? {
        val patterns = listOf(
            Regex("""(?:₹|Rs\.?|INR)\s*([0-9]{1,5}(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE),
            Regex("""([0-9]{1,5}(?:\.[0-9]{1,2})?)\s*(?:₹|Rs\.?|INR)""", RegexOption.IGNORE_CASE)
        )
        for (pat in patterns) {
            val match = pat.find(text)
            if (match != null) {
                val value = match.groupValues[1].toFloatOrNull()
                if (value != null && value in 10f..10000f) {
                    return value
                }
            }
        }
        return null
    }

    protected fun extractDistances(text: String): Pair<Float?, Float?> {
        val pickupRegex = Regex("""(?:pickup|pick\s*up|away|to\s*pickup)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)
        val dropRegex = Regex("""(?:drop|trip|distance|destination|to\s*drop)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)

        var pickupKm: Float? = pickupRegex.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        var dropKm: Float? = dropRegex.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()

        if (pickupKm == null || dropKm == null) {
            val generalDistRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\b""", RegexOption.IGNORE_CASE)
            val matches = generalDistRegex.findAll(text).mapNotNull { it.groupValues[1].toFloatOrNull() }.toList()
            if (pickupKm == null && dropKm == null) {
                if (matches.size >= 2) {
                    pickupKm = matches[0]
                    dropKm = matches[1]
                } else if (matches.size == 1) {
                    val lower = text.lowercase()
                    if (lower.contains("away") || lower.contains("pickup") || lower.contains("pick up")) {
                        pickupKm = matches[0]
                    } else if (lower.contains("drop") || lower.contains("trip") || lower.contains("destination")) {
                        dropKm = matches[0]
                    }
                }
            } else if (pickupKm == null && matches.isNotEmpty()) {
                pickupKm = matches.firstOrNull { it != dropKm }
            } else if (dropKm == null && matches.isNotEmpty()) {
                dropKm = matches.firstOrNull { it != pickupKm }
            }
        }

        return Pair(pickupKm, dropKm)
    }

    protected fun extractLocations(texts: List<String>): Pair<String, String> {
        val nonLocationKeywords = listOf(
            "uber", "driver", "rapido", "captain", "ola", "partner", "rider",
            "accept", "decline", "reject", "skip", "ignore", "incoming", "offer", "request",
            "auto", "bike", "cab", "cash", "online", "offline", "earnings", "trip", "pickup", "drop"
        )
        val candidates = texts.filter { candidate ->
            val lower = candidate.lowercase().trim()
            candidate.isNotBlank() &&
            !candidate.contains("₹") &&
            !candidate.contains("rs.", ignoreCase = true) &&
            !candidate.contains("inr", ignoreCase = true) &&
            !Regex("""^(?:trip\s*)?[0-9]+(?:\.[0-9]+)?\s*(?:km|kms|kilometers|m|mins?|sec)?(?:\s*away)?$""", RegexOption.IGNORE_CASE).matches(lower) &&
            !Regex("""^[0-9\s:.,|/#+-]+$""").matches(candidate) &&
            nonLocationKeywords.none { lower == it || lower == "$it driver" || lower == "$it partner" || lower == "$it captain" } &&
            candidate.length > 2
        }

        val pickup = candidates.getOrNull(0) ?: "Pickup Location"
        val drop = candidates.getOrNull(1) ?: (if (candidates.size == 1) "Destination" else "Drop Location")
        return Pair(pickup, drop)
    }
}

class RapidoAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.RAPIDO
    override val packageName: String = "com.rapido.rider"

    override fun isMatchingPackage(pkg: String): Boolean {
        return pkg.contains("rapido", ignoreCase = true)
    }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? {
        return when (rawPayload) {
            is String -> parseNodeTexts(rawPayload.split("\n", " | ", ","))
            is List<*> -> parseNodeTexts(rawPayload.mapNotNull { it?.toString() })
            is Map<*, *> -> {
                val fare = (rawPayload["fare"] as? Number)?.toFloat()
                    ?: (rawPayload["fare"] as? String)?.toFloatOrNull()
                    ?: 0f
                val pickupDist = (rawPayload["pickupDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["pickupDistance"] as? String)?.toFloatOrNull()
                val dropDist = (rawPayload["dropDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["dropDistance"] as? String)?.toFloatOrNull()
                val pickup = (rawPayload["pickupArea"] as? String) ?: "Pickup Area"
                val drop = (rawPayload["dropArea"] as? String) ?: "Drop Area"
                val bookingId = (rawPayload["bookingId"] as? String) ?: "RP_${UUID.randomUUID().toString().take(8)}"

                RideRuleInput(
                    platform = platform,
                    fareInRupees = fare,
                    pickupDistanceKm = pickupDist,
                    pickupArea = pickup,
                    dropDistanceKm = dropDist,
                    dropArea = drop,
                    bookingId = bookingId
                )
            }
            else -> null
        }
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val cleanTexts = texts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanTexts.isEmpty()) return null

        var fare: Float? = null
        for (node in cleanTexts) {
            val f = extractFare(node)
            if (f != null) {
                fare = f
                break
            }
        }
        if (fare == null) {
            val combined = cleanTexts.joinToString(" | ")
            fare = extractFare(combined)
        }
        if (fare == null || fare <= 0f) {
            return null
        }

        var pickupDist: Float? = null
        var dropDist: Float? = null

        val pickupRegex = Regex("""(?:pickup|pick\s*up|away|to\s*pickup)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)
        val pickupSuffixRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\s*(?:away|pickup|to\s*pickup)""", RegexOption.IGNORE_CASE)
        val dropRegex = Regex("""(?:drop|trip|distance|destination|to\s*drop)[\s:]*([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)?""", RegexOption.IGNORE_CASE)
        val dropSuffixRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\s*(?:drop|trip|to\s*drop)""", RegexOption.IGNORE_CASE)

        for (node in cleanTexts) {
            if (pickupDist == null) {
                val pMatch = pickupRegex.find(node) ?: pickupSuffixRegex.find(node)
                if (pMatch != null) {
                    pickupDist = pMatch.groupValues[1].toFloatOrNull()
                }
            }
            if (dropDist == null) {
                val dMatch = dropRegex.find(node) ?: dropSuffixRegex.find(node)
                if (dMatch != null) {
                    dropDist = dMatch.groupValues[1].toFloatOrNull()
                }
            }
        }

        val combined = cleanTexts.joinToString(" | ")
        if (pickupDist == null) {
            val pMatch = pickupRegex.find(combined) ?: pickupSuffixRegex.find(combined)
            if (pMatch != null) {
                pickupDist = pMatch.groupValues[1].toFloatOrNull()
            }
        }
        if (dropDist == null) {
            val dMatch = dropRegex.find(combined) ?: dropSuffixRegex.find(combined)
            if (dMatch != null) {
                dropDist = dMatch.groupValues[1].toFloatOrNull()
            }
        }

        if (pickupDist == null || dropDist == null) {
            val generalDistRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:km|kms|kilometers)\b""", RegexOption.IGNORE_CASE)
            val foundDistances = mutableListOf<Float>()
            for (node in cleanTexts) {
                generalDistRegex.findAll(node).forEach { m ->
                    m.groupValues[1].toFloatOrNull()?.let { foundDistances.add(it) }
                }
            }
            if (foundDistances.isEmpty()) {
                generalDistRegex.findAll(combined).forEach { m ->
                    m.groupValues[1].toFloatOrNull()?.let { foundDistances.add(it) }
                }
            }

            if (pickupDist == null && dropDist == null) {
                if (foundDistances.size >= 2) {
                    pickupDist = foundDistances[0]
                    dropDist = foundDistances[1]
                } else if (foundDistances.size == 1) {
                    val lowerCombined = combined.lowercase()
                    if (lowerCombined.contains("drop") || lowerCombined.contains("trip")) {
                        dropDist = foundDistances[0]
                    } else if (lowerCombined.contains("pickup") || lowerCombined.contains("away")) {
                        pickupDist = foundDistances[0]
                    }
                }
            } else if (pickupDist == null && foundDistances.isNotEmpty()) {
                pickupDist = foundDistances.firstOrNull { it != dropDist }
            } else if (dropDist == null && foundDistances.isNotEmpty()) {
                dropDist = foundDistances.firstOrNull { it != pickupDist }
            }
        }

        val (pickupArea, dropArea) = extractLocations(cleanTexts)
        val bookingId = "RP_${(fare.toInt() * 31 + (pickupDist ?: 0f).hashCode() * 17 + (dropDist ?: 0f).hashCode()) and 0x7FFFFFFF}"

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = bookingId
        )
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

class UberAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.UBER
    override val packageName: String = "com.ubercab.driver"

    override fun isMatchingPackage(pkg: String): Boolean {
        return pkg.contains("ubercab", ignoreCase = true) || pkg.contains("uber", ignoreCase = true)
    }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? {
        return when (rawPayload) {
            is String -> parseNodeTexts(rawPayload.split("\n", " | ", ","))
            is List<*> -> parseNodeTexts(rawPayload.mapNotNull { it?.toString() })
            is Map<*, *> -> {
                val fare = (rawPayload["fare"] as? Number)?.toFloat()
                    ?: (rawPayload["fare"] as? String)?.toFloatOrNull()
                    ?: 0f
                val pickupDist = (rawPayload["pickupDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["pickupDistance"] as? String)?.toFloatOrNull()
                val dropDist = (rawPayload["dropDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["dropDistance"] as? String)?.toFloatOrNull()
                val pickup = (rawPayload["pickupArea"] as? String) ?: "Pickup Location"
                val drop = (rawPayload["dropArea"] as? String) ?: "Drop Location"
                val bookingId = (rawPayload["bookingId"] as? String) ?: "UB_${UUID.randomUUID().toString().take(8)}"

                RideRuleInput(
                    platform = platform,
                    fareInRupees = fare,
                    pickupDistanceKm = pickupDist,
                    pickupArea = pickup,
                    dropDistanceKm = dropDist,
                    dropArea = drop,
                    bookingId = bookingId
                )
            }
            else -> null
        }
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val combined = texts.joinToString(" ")
        val fare = extractFare(combined) ?: return null
        val (pickupDist, dropDist) = extractDistances(combined)
        val (pickupArea, dropArea) = extractLocations(texts)

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = "UB_${System.currentTimeMillis() % 100000}"
        )
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

class OlaAdapter(
    override val isAppInstalled: Boolean = true
) : BasePlatformAdapter() {
    override val platform: RidePlatform = RidePlatform.OLA
    override val packageName: String = "com.olacabs.partner"

    override fun isMatchingPackage(pkg: String): Boolean {
        return pkg.contains("ola", ignoreCase = true) || pkg.contains("olacabs", ignoreCase = true)
    }

    override fun parseRideEvent(rawPayload: Any): RideRuleInput? {
        return when (rawPayload) {
            is String -> parseNodeTexts(rawPayload.split("\n", " | ", ","))
            is List<*> -> parseNodeTexts(rawPayload.mapNotNull { it?.toString() })
            is Map<*, *> -> {
                val fare = (rawPayload["fare"] as? Number)?.toFloat()
                    ?: (rawPayload["fare"] as? String)?.toFloatOrNull()
                    ?: 0f
                val pickupDist = (rawPayload["pickupDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["pickupDistance"] as? String)?.toFloatOrNull()
                val dropDist = (rawPayload["dropDistance"] as? Number)?.toFloat()
                    ?: (rawPayload["dropDistance"] as? String)?.toFloatOrNull()
                val pickup = (rawPayload["pickupArea"] as? String) ?: "Pickup Location"
                val drop = (rawPayload["dropArea"] as? String) ?: "Drop Location"
                val bookingId = (rawPayload["bookingId"] as? String) ?: "OLA_${UUID.randomUUID().toString().take(8)}"

                RideRuleInput(
                    platform = platform,
                    fareInRupees = fare,
                    pickupDistanceKm = pickupDist,
                    pickupArea = pickup,
                    dropDistanceKm = dropDist,
                    dropArea = drop,
                    bookingId = bookingId
                )
            }
            else -> null
        }
    }

    override fun parseNodeTexts(texts: List<String>): RideRuleInput? {
        val combined = texts.joinToString(" ")
        val fare = extractFare(combined) ?: return null
        val (pickupDist, dropDist) = extractDistances(combined)
        val (pickupArea, dropArea) = extractLocations(texts)

        return RideRuleInput(
            platform = platform,
            fareInRupees = fare,
            pickupDistanceKm = pickupDist,
            pickupArea = pickupArea,
            dropDistanceKm = dropDist,
            dropArea = dropArea,
            bookingId = "OLA_${System.currentTimeMillis() % 100000}"
        )
    }

    override suspend fun performAccept(bookingId: String): Boolean = false
    override suspend fun performReject(bookingId: String): Boolean = false
    override suspend fun performSkip(bookingId: String): Boolean = false
}

/**
 * Central Offer Detector registry for all supported driver platforms.
 */
class RideOfferDetector(
    private val adapters: List<PlatformAdapter> = listOf(
        RapidoAdapter(),
        UberAdapter(),
        OlaAdapter()
    )
) {
    fun getAdapterForPackage(packageName: String): PlatformAdapter? {
        return adapters.firstOrNull { it.isMatchingPackage(packageName) }
    }

    fun getAdapterForPlatform(platform: RidePlatform): PlatformAdapter? {
        return adapters.firstOrNull { it.platform == platform }
    }

    fun detectOffer(packageName: String, texts: List<String>): RideRuleInput? {
        val adapter = getAdapterForPackage(packageName) ?: return null
        return adapter.parseNodeTexts(texts)
    }

    fun detectOfferFromPayload(packageName: String, payload: Any): RideRuleInput? {
        val adapter = getAdapterForPackage(packageName) ?: return null
        return adapter.parseRideEvent(payload)
    }
}

