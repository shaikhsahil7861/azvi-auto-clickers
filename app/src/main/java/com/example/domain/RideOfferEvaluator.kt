package com.example.domain

object RideOfferEvaluator {

    fun evaluate(
        offer: ParsedRideOffer,
        filter: RideFilterConfig,
        locationFilter: LocationFilterConfig
    ): OfferEvaluationResult {
        if (offer.platform !in filter.enabledPlatforms) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "${offer.platform.displayName} monitoring is off"
            )
        }

        val allowedTypes = filter.allowedRideTypes[offer.platform].orEmpty()
        if (allowedTypes.isNotEmpty() && allowedTypes.none { it.equals(offer.rideType, ignoreCase = true) }) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Ride type ${offer.rideType} not in allowed list (${allowedTypes.joinToString()})"
            )
        }

        val effectiveFare = offer.effectiveFareRupees
        if (effectiveFare < filter.minFareRupees) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Effective fare Rs ${effectiveFare.toInt()} below min Rs ${filter.minFareRupees.toInt()}"
            )
        }
        if (effectiveFare > filter.maxFareRupees) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Effective fare Rs ${effectiveFare.toInt()} above max Rs ${filter.maxFareRupees.toInt()}"
            )
        }

        if (filter.maxPickupEnabled && offer.pickupKm > filter.maxPickupKm) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Pickup ${offer.pickupKm} km exceeds max ${filter.maxPickupKm} km"
            )
        }

        if (filter.minRsPerKmEnabled && offer.tripKm > 0.0 && offer.rsPerKm < filter.minRsPerKm) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Rs ${offer.rsPerKm}/km below min Rs ${filter.minRsPerKm.toInt()}/km"
            )
        }

        if (filter.minRsPerHourEnabled && offer.estimatedMinutes > 0 && offer.rsPerHour < filter.minRsPerHour) {
            return OfferEvaluationResult(
                offer = offer,
                matches = false,
                reason = "Rs ${offer.rsPerHour.toInt()}/hr below min Rs ${filter.minRsPerHour.toInt()}/hr"
            )
        }

        // L1 (v5): locationFilter.enabled is the SINGLE source of truth.
        // The old gate also required filter.zoneFilterEnabled, a second
        // switch that saving in LocationFilterScreen never set, so the
        // driver flow "enable -> pick areas -> Save" silently never
        // enforced. zoneFilterEnabled is now only a legacy mirror and is
        // deliberately ignored here.
        if (locationFilter.enabled) {
            val locationReason = evaluateLocation(offer, locationFilter)
            if (locationReason != null) {
                return OfferEvaluationResult(
                    offer = offer,
                    matches = false,
                    reason = locationReason
                )
            }
        }

        return OfferEvaluationResult(
            offer = offer,
            matches = true,
            reason = "Matched (Effective Rs ${effectiveFare.toInt()}, Rs ${offer.rsPerKm}/km)"
        )
    }

    /**
     * Returns null if allowed, or rejection reason string.
     * Rules (Section 6, v5 L2/L3 fixes):
     * - If master locationFilter.enabled is false -> pass.
     * - An offer whose location cannot be read at all (no labelled
     *   pickup/drop AND no raw card text) is NEVER hidden -> pass.
     * - Blocked beats preferred.
     * - L3: real ride cards usually show bare address lines with no
     *   Pickup:/From:/Drop:/To: labels, so labelled parsing alone left
     *   pickup/drop empty and the filter rarely fired. Area names are
     *   therefore ALSO matched (case-insensitive) against the full raw
     *   offer text. Blocked: a hit anywhere in pickup/drop/raw rejects.
     *   Preferred/custom are pickup-side rules, but when the pickup side
     *   is unknown a raw-text hit is accepted as evidence the ride is in
     *   a wanted area (it may occasionally be the drop side mentioning
     *   the area — an accepted trade-off so unlabelled cards enforce at
     *   all); no hit anywhere in a readable card means outside the
     *   wanted areas and rejects.
     * - L2: the custom-area check stands on its own — a custom-only
     *   filter (no preferred areas) enforces exactly like preferred.
     */
    fun evaluateLocation(offer: ParsedRideOffer, locationFilter: LocationFilterConfig): String? {
        if (!locationFilter.enabled) return null

        val pickup = offer.pickupArea.trim()
        val drop = offer.dropArea.trim()
        val raw = offer.rawText.trim()
        // A card that shows only fare/km/platform lines carries no
        // readable location: never hide it. A card with bare address
        // lines IS readable even without Pickup:/Drop: labels (L3).
        val locationReadable = pickup.isNotEmpty() || drop.isNotEmpty() ||
            hasReadableLocationText(raw)
        if (!locationReadable) return null

        fun mentions(haystack: String, area: String): Boolean =
            area.isNotBlank() && haystack.isNotEmpty() &&
                haystack.contains(area.trim(), ignoreCase = true)

        // Blocked beats preferred — labelled sides and raw text (L3).
        val blockedHit = locationFilter.blockedAreas.firstOrNull { blocked ->
            mentions(pickup, blocked) || mentions(drop, blocked) || mentions(raw, blocked)
        }
        if (blockedHit != null) {
            return "Area '$blockedHit' is blocked"
        }

        // Preferred + custom (L2: custom-only enforces too).
        val wantedNames = locationFilter.preferredAreas.filter { it.isNotBlank() } +
            locationFilter.customAreas.flatMap { listOf(it.name, it.pointLabel) }
                .filter { it.isNotBlank() }
        if (wantedNames.isNotEmpty()) {
            val hit = when {
                pickup.isNotEmpty() -> wantedNames.any { mentions(pickup, it) }
                // Pickup side unknown: raw-text match (see KDoc, L3).
                raw.isNotEmpty() -> wantedNames.any { mentions(raw, it) }
                // Only a drop side is readable: pickup cannot be judged,
                // never hide the offer.
                else -> true
            }
            if (!hit) {
                val where = pickup.ifBlank { "card location" }
                return "Pickup '$where' is outside preferred areas"
            }
        }

        if (locationFilter.towardsDirection.isNotBlank()) {
            val direction = locationFilter.towardsDirection.trim()
            val towardsHit = when {
                drop.isNotEmpty() -> mentions(drop, direction)
                raw.isNotEmpty() -> mentions(raw, direction)
                else -> true
            }
            if (!towardsHit) {
                val where = drop.ifBlank { "card location" }
                return "Drop '$where' is not towards $direction"
            }
            if (locationFilter.towardsMaxKm > 0.0 && offer.tripKm > locationFilter.towardsMaxKm) {
                return "Trip ${offer.tripKm} km exceeds towards max ${locationFilter.towardsMaxKm} km"
            }
        }

        return null
    }

    private val genericCardWords = setOf(
        "rapido", "ola", "uber", "bharat", "taxi", "porter", "indrive",
        "auto", "bike", "cab", "moto", "mini", "prime", "sedan", "suv",
        "parcel", "xl", "comfort", "ride", "trip", "pickup", "drop",
        "from", "to", "km", "min", "mins", "minute", "minutes", "fare",
        "total", "add", "on", "plus", "extra", "tip", "bonus",
        "incentive", "additional", "added", "surge", "accept", "reject",
        "confirm", "skip", "new", "request", "booking", "customer",
        "driver", "away", "distance", "est", "estimated", "approx",
        "rs", "inr", "incl", "including", "included", "towards",
        "destination", "location", "cash", "online", "payment", "pay"
    )

    /**
     * True when the raw card text contains something that looks like an
     * address/area line once fare, distance, platform and other generic
     * card words are stripped. "Auto · Rs 90 · 1.0 km pickup · 3.0 km
     * trip" -> false (unreadable, never hidden); a bare "Barshi Road,
     * Latur" line -> true (readable, filter enforces via raw match).
     */
    fun hasReadableLocationText(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val words = rawText.lowercase()
            .replace(Regex("""(?:₹|rs\.?|inr)\s*\d+(?:\.\d+)?"""), " ")
            .split(Regex("""[^a-z\u0900-\u097F]+"""))
            .filter { it.isNotBlank() && it !in genericCardWords }
        return words.joinToString("").length >= 4
    }
}
