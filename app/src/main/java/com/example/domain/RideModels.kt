package com.example.domain

import kotlin.math.roundToInt

enum class RidePlatform(
    val id: String,
    val displayName: String,
    val packageNames: List<String>,
    val defaultEnabledOnFreshInstall: Boolean,
    val supportedRideTypes: List<String>
) {
    RAPIDO(
        id = "RAPIDO",
        displayName = "Rapido",
        packageNames = listOf("com.rapido.rider"),
        defaultEnabledOnFreshInstall = true,
        supportedRideTypes = listOf("Auto", "Bike", "Cab", "Parcel")
    ),
    OLA(
        id = "OLA",
        displayName = "Ola",
        packageNames = listOf("com.olacabs.oladriver", "com.olacabs.customer"),
        defaultEnabledOnFreshInstall = false,
        supportedRideTypes = listOf("Auto", "Bike", "Mini", "Prime", "Sedan", "SUV")
    ),
    UBER(
        id = "UBER",
        displayName = "Uber",
        packageNames = listOf("com.ubercab.driver"),
        defaultEnabledOnFreshInstall = false,
        supportedRideTypes = listOf("UberAuto", "Moto", "UberGo", "Premier", "XL")
    ),
    BHARAT_TAXI(
        id = "BHARAT_TAXI",
        displayName = "Bharat Taxi",
        packageNames = listOf("com.bharattaxi.driver"),
        defaultEnabledOnFreshInstall = false,
        supportedRideTypes = listOf("Auto", "Cab", "Outstation")
    ),
    PORTER(
        id = "PORTER",
        displayName = "Porter",
        packageNames = listOf("in.theporter.android.driverapp", "com.porter.android"),
        defaultEnabledOnFreshInstall = false,
        supportedRideTypes = listOf("2-Wheeler", "3-Wheeler", "Mini Truck")
    ),
    INDRIVE(
        id = "INDRIVE",
        displayName = "inDrive",
        packageNames = listOf("sinet.startup.inDriver"),
        defaultEnabledOnFreshInstall = false,
        supportedRideTypes = listOf("Auto", "Moto", "Ride", "Comfort")
    );

    companion object {
        fun fromId(id: String): RidePlatform =
            entries.firstOrNull { it.id == id } ?: RAPIDO

        fun fromPackageName(pkg: String): RidePlatform? =
            entries.firstOrNull { platform -> platform.packageNames.any { it.equals(pkg, ignoreCase = true) } }
    }
}

enum class PlanTier(
    val id: String,
    val title: String,
    val priceRupees: Int,
    val durationLabel: String,
    val dailyRideLimit: Int?,
    val checkoutSlug: String,
    val isPremium: Boolean
) {
    FREE("FREE", "Free Trial", 0, "7 rides FREE", null, "", false),
    // Legacy server rows (old system) carry plan_tier 'normal' / 'premium'
    // with no duration. These generic tiers represent that family honestly:
    // Normal still caps at 30 confirmed rides/day, Premium is unlimited,
    // and price 0 means "duration/price not stored on the row" — the UI
    // must not invent a ₹/duration for them (see planLabel).
    NORMAL("NORMAL", "Normal", 0, "active plan", 30, "", false),
    PREMIUM("PREMIUM", "Premium", 0, "active plan", null, "", true),
    NORMAL_DAY("NORMAL_DAY", "Normal", 9, "day", 30, "normal_day", false),
    NORMAL_WEEK("NORMAL_WEEK", "Normal", 49, "week", 30, "normal_week", false),
    NORMAL_MONTH("NORMAL_MONTH", "Normal", 149, "month", 30, "normal_month", false),
    PREMIUM_DAY("PREMIUM_DAY", "Premium", 15, "day", null, "premium_day", true),
    PREMIUM_WEEK("PREMIUM_WEEK", "Premium", 75, "week", null, "premium_week", true),
    PREMIUM_MONTH("PREMIUM_MONTH", "Premium", 200, "month", null, "premium_month", true);

    companion object {
        /**
         * Accepts canonical ids plus the legacy lowercase family values
         * ('normal' / 'premium' / 'free') stored by the old system.
         */
        fun fromId(id: String): PlanTier {
            val normalized = id.trim().uppercase().replace('-', '_').replace(' ', '_')
            return entries.firstOrNull { it.id == normalized } ?: FREE
        }
        val purchasablePlans: List<PlanTier> = listOf(
            NORMAL_DAY, NORMAL_WEEK, NORMAL_MONTH,
            PREMIUM_DAY, PREMIUM_WEEK, PREMIUM_MONTH
        )
    }
}

data class CustomArea(
    val name: String,
    val pointLabel: String,
    val radiusKm: Double
)

data class LocationFilterConfig(
    val enabled: Boolean = false,
    val city: String = "",
    val preferredAreas: List<String> = emptyList(),
    val blockedAreas: List<String> = emptyList(),
    val customAreas: List<CustomArea> = emptyList(),
    val towardsDirection: String = "",
    val towardsMaxKm: Double = 0.0
)

data class RideFilterConfig(
    val monitoringEnabled: Boolean = false,
    val enabledPlatforms: Set<RidePlatform> = setOf(RidePlatform.RAPIDO),
    val minFareRupees: Double = 40.0,
    val maxFareRupees: Double = 1500.0,
    val maxPickupEnabled: Boolean = true,
    val maxPickupKm: Double = 1.5,
    val minRsPerKmEnabled: Boolean = true,
    val minRsPerKm: Double = 20.0,
    val minRsPerHourEnabled: Boolean = false,
    val minRsPerHour: Double = 250.0,
    /**
     * Legacy mirror of LocationFilterConfig.enabled, kept only so old
     * stored preferences still parse. It is NOT an enforcement gate any
     * more (v5 L1 fix): locationFilter.enabled is the single source of
     * truth, and RideOfferEvaluator ignores this flag. Saving the
     * location filter keeps this mirror in sync for display compat.
     */
    val zoneFilterEnabled: Boolean = false,
    val allowedRideTypes: Map<RidePlatform, Set<String>> = mapOf(
        RidePlatform.RAPIDO to setOf("Auto"),
        RidePlatform.OLA to setOf("Auto"),
        RidePlatform.UBER to setOf("UberAuto"),
        RidePlatform.BHARAT_TAXI to setOf("Auto"),
        RidePlatform.PORTER to setOf("3-Wheeler"),
        RidePlatform.INDRIVE to setOf("Auto")
    )
)

data class ParsedRideOffer(
    val offerId: String,
    val platform: RidePlatform,
    val rideType: String,
    val baseFareRupees: Double,
    val addOnFareRupees: Double,
    val effectiveFareRupees: Double,
    val addOnAlreadyIncluded: Boolean,
    val pickupKm: Double,
    val tripKm: Double,
    val estimatedMinutes: Int,
    val pickupArea: String,
    val dropArea: String,
    val rawText: String = ""
) {
    val rsPerKm: Double
        get() = if (tripKm > 0.0) ((effectiveFareRupees / tripKm) * 10.0).roundToInt() / 10.0 else 0.0

    val rsPerHour: Double
        get() = if (estimatedMinutes > 0) {
            ((effectiveFareRupees / estimatedMinutes) * 60.0).roundToInt().toDouble()
        } else {
            0.0
        }
}

data class OfferEvaluationResult(
    val offer: ParsedRideOffer,
    val matches: Boolean,
    val reason: String
)

data class DebugOfferLogEntry(
    val id: String,
    val timestampMillis: Long,
    val platform: RidePlatform,
    val summary: String,
    val baseFareRupees: Double,
    val addOnFareRupees: Double,
    val effectiveFareRupees: Double,
    val rsPerKm: Double,
    val matched: Boolean,
    val reason: String
)
