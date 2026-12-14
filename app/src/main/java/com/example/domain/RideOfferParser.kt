package com.example.domain

import kotlin.math.abs

object RideOfferParser {

    private val currencyRegex = Regex(
        pattern = """(?:₹|rs\.?|inr)\s*(\d+(?:\.\d+)?)|(\d+(?:\.\d+)?)\s*(?:rs\.?|inr)""",
        option = RegexOption.IGNORE_CASE
    )

    // Add-on vocabulary (A3): English labels + Hindi अतिरिक्त.
    // NOTE (A4): "plus" is deliberately NOT an amount-first label.
    // "₹45 plus ₹10" means base 45, add-on 10 — the amount BEFORE "plus"
    // is the base fare, so only label-before-amount ("plus ₹10") counts.
    // Amount-first ("₹10 add-on") stays valid for true add-on labels.
    // NOTE (A5): the captured amount must not be followed by "km", so
    // "₹45 + ₹10 add-on 2.6 km" never swallows the 2.6 km trip distance
    // as a second add-on.
    private const val ADD_ON_LABEL =
        """(?:add[-\s]?on|extra|tip|bonus|incentive|additional|added|surge|अतिरिक्त)"""

    // (?![A-Za-z]) instead of \b after the label: Java \b is ASCII-only
    // and never matches after Devanagari अतिरिक्त.
    private val addOnSnippetRegex = Regex(
        pattern = """(?:₹|rs\.?|inr)\s*(\d+(?:\.\d+)?)(?![\d.])\s*$ADD_ON_LABEL(?![A-Za-z])|(?:\+|plus|$ADD_ON_LABEL)\s*(?:₹|rs\.?|inr)?\s*(\d+(?:\.\d+)?)(?![\d.])(?!\s*km\b)""",
        option = RegexOption.IGNORE_CASE
    )

    private val addOnLabelRegex = Regex(
        pattern = ADD_ON_LABEL,
        option = RegexOption.IGNORE_CASE
    )

    private val includedMarkerRegex = Regex(
        pattern = """\b(?:incl\.?|including|included|includes)\b""",
        option = RegexOption.IGNORE_CASE
    )

    private val prefixPickupKmRegex = Regex(
        pattern = """(?:pickup|pick[ \t]*up|away|to[ \t]*pickup)[ \t]*[:\-]?[ \t]*(\d+(?:\.\d+)?)[ \t]*km""",
        option = RegexOption.IGNORE_CASE
    )
    private val suffixPickupKmRegex = Regex(
        pattern = """(\d+(?:\.\d+)?)[ \t]*km[ \t]*(?:away|to[ \t]*pickup|pickup)""",
        option = RegexOption.IGNORE_CASE
    )

    private val prefixTripKmRegex = Regex(
        pattern = """(?:trip|drop|ride|distance|dist)[ \t]*[:\-]?[ \t]*(\d+(?:\.\d+)?)[ \t]*km""",
        option = RegexOption.IGNORE_CASE
    )
    private val suffixTripKmRegex = Regex(
        pattern = """(\d+(?:\.\d+)?)[ \t]*km[ \t]*(?:trip|drop|ride)""",
        option = RegexOption.IGNORE_CASE
    )

    private val anyKmRegex = Regex(
        pattern = """(\d+(?:\.\d+)?)\s*km\b""",
        option = RegexOption.IGNORE_CASE
    )

    private val minutesRegex = Regex(
        pattern = """(\d+)\s*(?:min|mins|minute|minutes)\b""",
        option = RegexOption.IGNORE_CASE
    )

    private val pickupAreaRegex = Regex(
        pattern = """(?:pickup|from)\s*[:\-]\s*([^\n•|]+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val dropAreaRegex = Regex(
        pattern = """(?:drop|to)\s*[:\-]\s*([^\n•|]+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val paymentKeywords = listOf(
        "upi", "pin", "cvv", "otp", "card number", "netbanking", "pay now",
        "phonepe", "gpay", "google pay", "paytm", "razorpay", "enter mpin"
    )

    fun isPaymentOrBankingScreen(rawText: String, packageName: String = ""): Boolean {
        val lowerText = rawText.lowercase()
        val lowerPkg = packageName.lowercase()
        if (lowerPkg.contains("phonepe") || lowerPkg.contains("paisa") ||
            lowerPkg.contains("paytm") || lowerPkg.contains("bank") ||
            lowerPkg.contains("upi")
        ) {
            return true
        }
        return paymentKeywords.any { keyword ->
            Regex("""\b${Regex.escape(keyword)}\b""").containsMatchIn(lowerText)
        }
    }

    fun parseOffer(
        rawText: String,
        platform: RidePlatform = RidePlatform.RAPIDO,
        offerId: String = "offer_${abs(rawText.hashCode())}"
    ): ParsedRideOffer? {
        if (rawText.isBlank()) return null

        val fareInfo = parseFareComponents(rawText) ?: return null
        val (pickupKm, tripKm) = parseDistances(rawText)
        val estimatedMinutes = minutesRegex.find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: if (tripKm > 0.0) ((tripKm / 22.0) * 60.0).toInt().coerceAtLeast(5) else 15

        val rideType = detectRideType(rawText, platform)
        val pickupArea = pickupAreaRegex.find(rawText)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val dropArea = dropAreaRegex.find(rawText)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        return ParsedRideOffer(
            offerId = offerId,
            platform = platform,
            rideType = rideType,
            baseFareRupees = fareInfo.baseFareRupees,
            addOnFareRupees = fareInfo.addOnFareRupees,
            effectiveFareRupees = fareInfo.effectiveFareRupees,
            addOnAlreadyIncluded = fareInfo.alreadyIncluded,
            pickupKm = pickupKm,
            tripKm = tripKm,
            estimatedMinutes = estimatedMinutes,
            pickupArea = pickupArea,
            dropArea = dropArea,
            rawText = rawText
        )
    }

    data class FareComponents(
        val baseFareRupees: Double,
        val addOnFareRupees: Double,
        val effectiveFareRupees: Double,
        val alreadyIncluded: Boolean
    )

    /**
     * A2: some cards put the add-on label on its own line with the amount
     * on the next line ("Add-on\n₹10\nFare ₹45"), or the amount first and
     * the label alone on the next line ("₹10\nAdd-on\nFare ₹45"). Join
     * those pairs before fare-line filtering, otherwise the label line is
     * dropped and the add-on amount is lost / read as a plain fare.
     */
    private fun joinAddOnLabelLines(lines: List<String>): List<String> {
        val joined = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val next = lines.getOrNull(i + 1)
            val lineIsLabelOnly = addOnLabelRegex.containsMatchIn(line) &&
                !currencyRegex.containsMatchIn(line) &&
                line.none { it.isDigit() }
            val nextIsLabelOnly = next != null && addOnLabelRegex.containsMatchIn(next) &&
                !currencyRegex.containsMatchIn(next) &&
                next.none { it.isDigit() }
            when {
                // "Add-on" + "₹10" -> "Add-on ₹10"
                lineIsLabelOnly && next != null -> {
                    joined.add("$line $next")
                    i += 2
                }
                // "₹10" + "Add-on" -> "₹10 Add-on"
                nextIsLabelOnly && currencyRegex.containsMatchIn(line) -> {
                    joined.add("$line $next")
                    i += 2
                }
                else -> {
                    joined.add(line)
                    i += 1
                }
            }
        }
        return joined
    }

    fun parseFareComponents(rawText: String): FareComponents? {
        val lines = joinAddOnLabelLines(
            rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        )
        val fareLines = lines.filter { line ->
            currencyRegex.containsMatchIn(line) || addOnSnippetRegex.containsMatchIn(line)
        }
        val targetText = if (fareLines.isNotEmpty()) fareLines.joinToString(" ") else rawText

        val alreadyIncluded = includedMarkerRegex.containsMatchIn(targetText)

        // Extract add-on amount(s) explicitly labelled as add-on / plus /
        // extra / tip / bonus / incentive / additional / added / surge /
        // अतिरिक्त. Overlapping matches (e.g. "+ ₹10" inside
        // "+ ₹10 add-on") count once.
        var addOnAmount = 0.0
        val addOnRanges = mutableListOf<IntRange>()
        addOnSnippetRegex.findAll(targetText).forEach { match ->
            val overlapsAccepted = addOnRanges.any { range ->
                match.range.first <= range.last && range.first <= match.range.last
            }
            if (overlapsAccepted) return@forEach
            val num = (match.groupValues[1].ifEmpty { match.groupValues[2] }).toDoubleOrNull()
            if (num != null && num > 0.0) {
                addOnAmount += num
                addOnRanges.add(match.range)
            }
        }

        // Collect all currency candidates that are NOT inside an add-on snippet
        val fareCandidates = mutableListOf<Double>()
        currencyRegex.findAll(targetText).forEach { match ->
            val overlapsAddOn = addOnRanges.any { range ->
                match.range.first >= range.first && match.range.last <= range.last
            }
            if (!overlapsAddOn) {
                val num = (match.groupValues[1].ifEmpty { match.groupValues[2] }).toDoubleOrNull()
                if (num != null && num > 0.0) {
                    fareCandidates.add(num)
                }
            }
        }

        // Fallback if add-on regex overlapped a candidate (e.g. "Rs 10 add-on Rs 100")
        if (fareCandidates.isEmpty()) {
            val allCurrencies = currencyRegex.findAll(targetText)
                .mapNotNull { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toDoubleOrNull() }
                .filter { it > 0.0 }
                .toList()
            if (allCurrencies.isNotEmpty()) {
                val maxCandidate = allCurrencies.max()
                fareCandidates.add(maxCandidate)
                if (addOnAmount == maxCandidate && allCurrencies.size > 1) {
                    addOnAmount = allCurrencies.min()
                }
            }
        }

        val primaryFare = fareCandidates.maxOrNull() ?: return null

        // A1: total-shown cards print base, add-on AND the total, e.g.
        // "Rs 100 + Rs 10 add-on (total Rs 110)". Candidates are then
        // [100, 110] with add-on 10; taking max as base would double-count
        // to 120. If some other candidate + add-on equals the max, the max
        // IS the effective total and base = total - add-on.
        val totalShown = addOnAmount > 0.0 && fareCandidates.any { candidate ->
            candidate < primaryFare && abs(candidate + addOnAmount - primaryFare) < 0.01
        }

        return if ((alreadyIncluded || totalShown) && addOnAmount > 0.0 && primaryFare >= addOnAmount) {
            // "Rs 110 incl. Rs 10 add-on" -> effective = 110, base = 100, addOn = 10 (no double-counting!)
            FareComponents(
                baseFareRupees = primaryFare - addOnAmount,
                addOnFareRupees = addOnAmount,
                effectiveFareRupees = primaryFare,
                alreadyIncluded = true
            )
        } else {
            // "Rs 100 + Rs 10 add-on" or "Rs 10 add-on Rs 100" or "Rs 45 + Rs 10"
            FareComponents(
                baseFareRupees = primaryFare,
                addOnFareRupees = addOnAmount,
                effectiveFareRupees = primaryFare + addOnAmount,
                alreadyIncluded = false
            )
        }
    }

    fun parseDistances(rawText: String): Pair<Double, Double> {
        val labelledPickup = prefixPickupKmRegex.find(rawText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: suffixPickupKmRegex.find(rawText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val labelledTrip = prefixTripKmRegex.find(rawText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: suffixTripKmRegex.find(rawText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        if (labelledPickup != null && labelledTrip != null) {
            return labelledPickup to labelledTrip
        }

        val allDistances = anyKmRegex.findAll(rawText)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .filter { it >= 0.0 }
            .toList()

        if (labelledPickup != null) {
            val remainingTrip = allDistances.firstOrNull { abs(it - labelledPickup) > 0.01 } ?: 0.0
            return labelledPickup to remainingTrip
        }
        if (labelledTrip != null) {
            val remainingPickup = allDistances.firstOrNull { abs(it - labelledTrip) > 0.01 } ?: 0.0
            return remainingPickup to labelledTrip
        }

        return when (allDistances.size) {
            0 -> 0.0 to 0.0
            1 -> 0.0 to allDistances[0]
            else -> {
                // Unlabelled pair: smaller is pickup, larger is trip (Section 7 rule)
                val firstTwo = allDistances.take(2)
                val minVal = firstTwo.min()
                val maxVal = firstTwo.max()
                minVal to maxVal
            }
        }
    }

    private fun detectRideType(rawText: String, platform: RidePlatform): String {
        val lower = rawText.lowercase()
        val candidates = platform.supportedRideTypes + listOf("Auto", "Bike", "Moto", "Cab", "Mini", "Prime", "Parcel")
        return candidates.firstOrNull { lower.contains(it.lowercase()) }
            ?: platform.supportedRideTypes.firstOrNull()
            ?: "Auto"
    }
}
