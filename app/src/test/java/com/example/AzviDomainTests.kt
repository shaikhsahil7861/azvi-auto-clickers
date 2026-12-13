package com.example

import com.example.domain.AppLanguage
import com.example.domain.CityAreaCatalog
import com.example.domain.CustomArea
import com.example.domain.LocalizedStrings
import com.example.domain.LocationFilterConfig
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.ParsedRideOffer
import com.example.domain.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AzviDomainTests {

    private val ownerDefaults = RideFilterConfig(
        monitoringEnabled = true,
        enabledPlatforms = setOf(RidePlatform.RAPIDO, RidePlatform.OLA),
        minFareRupees = 40.0,
        maxFareRupees = 1500.0,
        maxPickupEnabled = true,
        maxPickupKm = 1.5,
        minRsPerKmEnabled = true,
        minRsPerKm = 20.0
    )

    @Test
    fun `rapido card with add-on computes effective fare for rule evaluation while preserving base fare`() {
        // 30 Nov 2026 screenshot case: Rs 45 + Rs 10 add-on, 2.6 km trip, 1.5 km pickup
        val raw = """
            Rapido Auto
            Rs 45 + Rs 10
            2.6 km
            1.5 km
        """.trimIndent()

        val offer = RideOfferParser.parseOffer(raw, RidePlatform.RAPIDO)
        assertNotNull(offer)
        offer!!

        assertEquals(45.0, offer.baseFareRupees, 0.01)
        assertEquals(10.0, offer.addOnFareRupees, 0.01)
        assertEquals(55.0, offer.effectiveFareRupees, 0.01)
        assertEquals(1.5, offer.pickupKm, 0.01)
        assertEquals(2.6, offer.tripKm, 0.01)
        // 55 / 2.6 = 21.1538 -> 21.2 Rs/km (>= 20 Rs/km rule passes!)
        assertEquals(21.2, offer.rsPerKm, 0.1)

        val result = RideOfferEvaluator.evaluate(offer, ownerDefaults, LocationFilterConfig())
        assertTrue("Expected Rs 55 / 2.6 km = Rs 21.2/km to pass min Rs 20/km", result.matches)
    }

    @Test
    fun `add-on formats do not double count included add-on or pick wrong fare order`() {
        // Separate add-on on same line
        val sep = RideOfferParser.parseOffer("Auto · Rs 100 + Rs 10 add-on · 5.5 km trip · 1.0 km pickup", RidePlatform.OLA)!!
        assertEquals(100.0, sep.baseFareRupees, 0.01)
        assertEquals(10.0, sep.addOnFareRupees, 0.01)
        assertEquals(110.0, sep.effectiveFareRupees, 0.01)
        assertEquals(20.0, sep.rsPerKm, 0.1)
        assertTrue(RideOfferEvaluator.evaluate(sep, ownerDefaults, LocationFilterConfig()).matches)

        // Already included add-on must NOT double count (110, not 120)
        val incl = RideOfferParser.parseOffer("Auto · Rs 110 incl. Rs 10 add-on · 5.5 km trip · 1.0 km pickup", RidePlatform.OLA)!!
        assertEquals(100.0, incl.baseFareRupees, 0.01)
        assertEquals(10.0, incl.addOnFareRupees, 0.01)
        assertEquals(110.0, incl.effectiveFareRupees, 0.01)
        assertTrue(incl.addOnAlreadyIncluded)
        assertEquals(20.0, incl.rsPerKm, 0.1)

        // Reversed ordering ("Rs 10 add-on Rs 100") must still identify Rs 100 as base + Rs 10 add-on = Rs 110
        val reversed = RideOfferParser.parseOffer("Auto · Rs 10 add-on Rs 100 · 5.5 km trip · 1.0 km pickup", RidePlatform.RAPIDO)!!
        assertEquals(100.0, reversed.baseFareRupees, 0.01)
        assertEquals(10.0, reversed.addOnFareRupees, 0.01)
        assertEquals(110.0, reversed.effectiveFareRupees, 0.01)
    }

    @Test
    fun `long trip meeting same min fare and min rs per km passes without artificial trip cap`() {
        val longOffer = RideOfferParser.parseOffer(
            "Auto · Rs 420 · Pickup: 1.2 km · Trip: 18.0 km",
            RidePlatform.RAPIDO
        )!!
        val res = RideOfferEvaluator.evaluate(longOffer, ownerDefaults, LocationFilterConfig())
        assertTrue(res.matches)
    }

    @Test
    fun `distance parser handles unlabelled pairs and labelled overrides`() {
        val unlabelled = RideOfferParser.parseDistances("2.6 km\n1.5 km")
        assertEquals(1.5, unlabelled.first, 0.01)
        assertEquals(2.6, unlabelled.second, 0.01)

        val labelled = RideOfferParser.parseDistances("Pickup: 3.1 km\nTrip: 1.4 km")
        assertEquals(3.1, labelled.first, 0.01)
        assertEquals(1.4, labelled.second, 0.01)
    }

    @Test
    fun `payment and banking screens are always flagged for suppression`() {
        assertTrue(RideOfferParser.isPaymentOrBankingScreen("Enter UPI PIN to pay Rs 149"))
        assertTrue(RideOfferParser.isPaymentOrBankingScreen("Total Rs 149", "com.phonepe.app"))
        assertFalse(RideOfferParser.isPaymentOrBankingScreen("Rapido Auto Rs 55 2.6 km", "com.rapido.rider"))
    }

    @Test
    fun `city catalog has 15 bundled cities with exact area counts and unknown cities return empty`() {
        assertEquals(15, CityAreaCatalog.bundledCities.size)
        assertEquals(12, CityAreaCatalog.getTopAreasForCity("Latur").size)
        assertEquals(14, CityAreaCatalog.getTopAreasForCity("Greater Noida").size)
        assertEquals(12, CityAreaCatalog.getTopAreasForCity("Noida").size)
        assertEquals(10, CityAreaCatalog.getTopAreasForCity("Nashik").size)
        assertEquals(10, CityAreaCatalog.getTopAreasForCity("Solapur").size)

        // Unknown / manually entered cities never fall back to Latur
        assertTrue(CityAreaCatalog.getTopAreasForCity("Nanded").isEmpty())
        assertFalse(CityAreaCatalog.isBundledCity("Nanded"))
    }

    @Test
    fun `location evaluation prioritizes blocked over preferred and never hides unreadable location`() {
        val filter = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            preferredAreas = listOf("Ausa Road", "MIDC Latur"),
            blockedAreas = listOf("Barshi Road"),
            customAreas = listOf(CustomArea("Station Zone", "Railway Station", 2.0)),
            towardsDirection = "Shivaji Chowk",
            towardsMaxKm = 6.0
        )

        val blockedDrop = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip\nPickup: Ausa Road\nDrop: Barshi Road",
            RidePlatform.RAPIDO
        )!!
        val blockedReason = RideOfferEvaluator.evaluateLocation(blockedDrop, filter)
        assertNotNull(blockedReason)
        assertTrue(blockedReason!!.contains("blocked", ignoreCase = true))

        val unreadLocation = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip",
            RidePlatform.RAPIDO
        )!!
        assertNull("Unreadable location must never be hidden", RideOfferEvaluator.evaluateLocation(unreadLocation, filter))

        val validPreferredAndTowards = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip\nPickup: Ausa Road\nDrop: Shivaji Chowk",
            RidePlatform.RAPIDO
        )!!
        assertNull(RideOfferEvaluator.evaluateLocation(validPreferredAndTowards, filter))
    }

    @Test
    fun `fresh install defaults platforms plans and 12 languages match spec`() {
        val defaults = RideFilterConfig()
        assertEquals(setOf(RidePlatform.RAPIDO), defaults.enabledPlatforms)
        assertEquals(40.0, defaults.minFareRupees, 0.01)
        assertEquals(20.0, defaults.minRsPerKm, 0.01)
        assertEquals(1.5, defaults.maxPickupKm, 0.01)
        assertEquals("sinet.startup.inDriver", RidePlatform.INDRIVE.packageNames.first())

        assertEquals(6, PlanTier.purchasablePlans.size)
        assertEquals(30, PlanTier.NORMAL_DAY.dailyRideLimit)
        assertNull(PlanTier.PREMIUM_DAY.dailyRideLimit)
        assertEquals(9, PlanTier.NORMAL_DAY.priceRupees)
        assertEquals(49, PlanTier.NORMAL_WEEK.priceRupees)
        assertEquals(149, PlanTier.NORMAL_MONTH.priceRupees)
        assertEquals(15, PlanTier.PREMIUM_DAY.priceRupees)
        assertEquals(75, PlanTier.PREMIUM_WEEK.priceRupees)
        assertEquals(200, PlanTier.PREMIUM_MONTH.priceRupees)

        assertEquals(12, AppLanguage.entries.size)
        AppLanguage.entries.forEach { lang ->
            val strings = LocalizedStrings.get(lang)
            assertTrue(strings.sevenRidesFree.isNotBlank())
            assertTrue(strings.alertTagline.isNotBlank())
            assertEquals("CONFIRM", strings.confirmRideButton)
            assertEquals("SKIP", strings.skipRideButton)
        }
        // Exact Alert + Driver Confirm tagline in English.
        assertEquals(
            "Azvi alerts you. You confirm the ride.",
            LocalizedStrings.get(AppLanguage.ENGLISH).alertTagline
        )
        // Platform toggles: Rapido ON by default, the rest OFF.
        assertTrue(RidePlatform.RAPIDO.defaultEnabledOnFreshInstall)
        RidePlatform.entries.filter { it != RidePlatform.RAPIDO }.forEach { platform ->
            assertFalse(platform.defaultEnabledOnFreshInstall)
        }
        assertEquals(
            listOf(
                RidePlatform.RAPIDO, RidePlatform.OLA, RidePlatform.UBER,
                RidePlatform.BHARAT_TAXI, RidePlatform.PORTER, RidePlatform.INDRIVE
            ),
            RidePlatform.entries
        )
        // CONFIRM launches the driver app first, not the customer app.
        assertEquals("com.olacabs.oladriver", RidePlatform.OLA.packageNames.first())
        assertEquals("in.theporter.android.driverapp", RidePlatform.PORTER.packageNames.first())
        // Plan limits: Normal 30/day, Premium unlimited.
        assertEquals(30, PlanTier.NORMAL_WEEK.dailyRideLimit)
        assertEquals(30, PlanTier.NORMAL_MONTH.dailyRideLimit)
        assertNull(PlanTier.PREMIUM_WEEK.dailyRideLimit)
        assertNull(PlanTier.PREMIUM_MONTH.dailyRideLimit)
    }

    @Test
    fun `rules defaults fail silently below fare rate or beyond pickup`() {
        val defaults = RideFilterConfig() // Rs 40 / Rs 20 per km / 1.5 km
        fun offer(fare: Double, tripKm: Double, pickupKm: Double) = ParsedRideOffer(
            offerId = "offer-test",
            platform = RidePlatform.RAPIDO,
            rideType = "Auto",
            baseFareRupees = fare,
            addOnFareRupees = 0.0,
            effectiveFareRupees = fare,
            addOnAlreadyIncluded = false,
            pickupKm = pickupKm,
            tripKm = tripKm,
            estimatedMinutes = 15,
            pickupArea = "",
            dropArea = ""
        )
        // Passing offer: Rs 120, 4 km trip (Rs 30/km), 0.8 km pickup.
        assertTrue(
            RideOfferEvaluator.evaluate(offer(120.0, 4.0, 0.8), defaults, LocationFilterConfig()).matches
        )
        // Below min fare Rs 40: no alert.
        assertFalse(
            RideOfferEvaluator.evaluate(offer(35.0, 1.0, 0.5), defaults, LocationFilterConfig()).matches
        )
        // Below min Rs 20/km: no alert.
        assertFalse(
            RideOfferEvaluator.evaluate(offer(100.0, 8.0, 0.5), defaults, LocationFilterConfig()).matches
        )
        // Pickup beyond 1.5 km: no alert.
        assertFalse(
            RideOfferEvaluator.evaluate(offer(120.0, 4.0, 2.0), defaults, LocationFilterConfig()).matches
        )
    }
}
