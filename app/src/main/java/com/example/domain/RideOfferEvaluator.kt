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

        if (filter.zoneFilterEnabled && locationFilter.enabled) {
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
     * Rules (Section 6):
     * - If master locationFilter.enabled is false -> pass.
     * - An offer whose location cannot be read is NEVER hidden -> pass.
     * - Blocked beats preferred.
     */
    fun evaluateLocation(offer: ParsedRideOffer, locationFilter: LocationFilterConfig): String? {
        if (!locationFilter.enabled) return null

        val pickup = offer.pickupArea.trim()
        val drop = offer.dropArea.trim()

        // Never hide an offer whose location cannot be read
        if (pickup.isEmpty() && drop.isEmpty()) return null

        // Blocked beats preferred
        val blockedHit = locationFilter.blockedAreas.firstOrNull { blocked ->
            (pickup.isNotEmpty() && pickup.contains(blocked, ignoreCase = true)) ||
                (drop.isNotEmpty() && drop.contains(blocked, ignoreCase = true))
        }
        if (blockedHit != null) {
            return "Area '$blockedHit' is blocked"
        }

        if (locationFilter.preferredAreas.isNotEmpty() && pickup.isNotEmpty()) {
            val preferredHit = locationFilter.preferredAreas.any { pref ->
                pickup.contains(pref, ignoreCase = true)
            }
            val customHit = locationFilter.customAreas.any { custom ->
                pickup.contains(custom.name, ignoreCase = true) ||
                    pickup.contains(custom.pointLabel, ignoreCase = true)
            }
            if (!preferredHit && !customHit) {
                return "Pickup '$pickup' is outside preferred areas"
            }
        }

        if (locationFilter.towardsDirection.isNotBlank() && drop.isNotEmpty()) {
            val dirMatch = drop.contains(locationFilter.towardsDirection, ignoreCase = true)
            if (!dirMatch) {
                return "Drop '$drop' is not towards ${locationFilter.towardsDirection}"
            }
            if (locationFilter.towardsMaxKm > 0.0 && offer.tripKm > locationFilter.towardsMaxKm) {
                return "Trip ${offer.tripKm} km exceeds towards max ${locationFilter.towardsMaxKm} km"
            }
        }

        return null
    }
}
