package com.example

import com.example.data.ClaimParseResult
import com.example.data.JsonLite
import com.example.data.applyReferralPayload
import com.example.data.claimFailureMessage
import com.example.data.claimMobileIdentityPayload
import com.example.data.locationFilterFromCacheJson
import com.example.data.locationFilterToCacheJson
import com.example.data.normalizeIndianMobile
import com.example.data.parseApplyReferralResponse
import com.example.data.parseClaimMobileIdentityResponse
import com.example.data.userAccountFromRow
import com.example.domain.CustomArea
import com.example.domain.LocationFilterConfig
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v5 tests (14 Dec 2026): number-based permanent identity
 * (claim_mobile_identity), legacy plan-tier mapping, location-filter
 * enforcement (L1/L2/L3) and add-on fare parsing (A1-A5). Pure Kotlin,
 * no network, no Android framework.
 */
class AzviV5Tests {

    // Fixed "now" so expiry cases never rot: 2026-12-14T00:00:00Z.
    private val now = 1_797_206_400L
    private val future = "2027-01-27T00:00:00+00:00"
    private val past = "2026-01-27T00:00:00+00:00"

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

    // --- Claim identity parsing ---

    @Test
    fun `claim payload carries exactly p_mobile p_name p_city normalised`() {
        val payload = claimMobileIdentityPayload("+91 94234 66908", " Sahil ", " Latur ")
        assertEquals(setOf("p_mobile", "p_name", "p_city"), payload.keys)
        assertEquals("9423466908", payload["p_mobile"])
        assertEquals("Sahil", payload["p_name"])
        assertEquals("Latur", payload["p_city"])
    }

    @Test
    fun `normalizeIndianMobile strips country and trunk prefixes only`() {
        assertEquals("9423466908", normalizeIndianMobile("9423466908"))
        assertEquals("9423466908", normalizeIndianMobile("+919423466908"))
        assertEquals("9423466908", normalizeIndianMobile("09423466908"))
        assertNull(normalizeIndianMobile("12345"))
        assertNull(normalizeIndianMobile(""))
        assertNull(normalizeIndianMobile(null))
    }

    @Test
    fun `claim success parses canonical row plus identity merge info`() {
        val json = JsonLite.parse(
            """
            {
              "id": "uid-new-session",
              "short_id": "AZVIABC123",
              "ref_code": "AZVIABC123",
              "name": "Sahil",
              "mobile": "9423466908",
              "phone": "9423466908",
              "city": "Latur",
              "email": null,
              "plan": "premium_month",
              "plan_tier": "premium",
              "plan_active": false,
              "plan_expires_at": null,
              "plan_expiry": "$future",
              "premium": true,
              "premium_until": "$future",
              "free_rides_used": 7,
              "bonus_rides_available": 3,
              "bonus_rides_used": 1,
              "daily_accepted_count": 12,
              "daily_accepted_date": "2026-12-14",
              "referred_by_code": null,
              "monitoring_enabled": true,
              "blocked": false,
              "created_at": "2026-11-01T00:00:00+00:00",
              "updated_at": "2026-12-14T00:00:00+00:00",
              "_identity": {
                "created": false,
                "sources_merged": 2,
                "rides_moved": 41,
                "payments_moved": 3
              }
            }
            """.trimIndent()
        )
        val parsed = parseClaimMobileIdentityResponse(json, nowEpochSeconds = now)
        assertTrue(parsed is ClaimParseResult.Success)
        parsed as ClaimParseResult.Success
        assertEquals("uid-new-session", parsed.account.id)
        assertEquals("9423466908", parsed.account.mobile)
        assertEquals("Sahil", parsed.account.name)
        assertFalse(parsed.identity.created)
        assertEquals(2, parsed.identity.sourcesMerged)
        assertEquals(41, parsed.identity.ridesMoved)
        assertEquals(3, parsed.identity.paymentsMoved)
        // Legacy premium row restored by number reads as premium, active.
        assertEquals("PREMIUM_MONTH", parsed.account.planTier)
        assertTrue(parsed.account.planActive)
        assertEquals(future, parsed.account.planExpiresAt)
        assertEquals(12L, parsed.account.dailyAcceptedCount)
    }

    @Test
    fun `claim error reasons parse distinctly and message clearly`() {
        val invalid = parseClaimMobileIdentityResponse(
            JsonLite.parse("""{"ok": false, "reason": "invalid_mobile"}"""),
            nowEpochSeconds = now
        )
        assertTrue(invalid is ClaimParseResult.Failure)
        assertEquals("invalid_mobile", (invalid as ClaimParseResult.Failure).reason)
        assertTrue(claimFailureMessage("invalid_mobile").contains("10-digit"))

        val bound = parseClaimMobileIdentityResponse(
            JsonLite.parse("""{"ok": false, "reason": "session_bound_to_other_number"}"""),
            nowEpochSeconds = now
        )
        assertTrue(bound is ClaimParseResult.Failure)
        assertEquals(
            "session_bound_to_other_number",
            (bound as ClaimParseResult.Failure).reason
        )

        val malformed = parseClaimMobileIdentityResponse(
            JsonLite.parse("""{"unexpected": true}"""),
            nowEpochSeconds = now
        )
        assertTrue(malformed is ClaimParseResult.Malformed)
    }

    // --- Referral apply ---

    @Test
    fun `apply referral payload is exactly p_code and result surfaces reason`() {
        val payload = applyReferralPayload(" azvib9d1fd ")
        assertEquals(mapOf("p_code" to "AZVIB9D1FD"), payload)

        val ok = parseApplyReferralResponse(JsonLite.parse("""{"ok": true}"""))
        assertTrue(ok.ok)
        assertTrue(ok.userMessage.contains("3 bonus rides"))

        val bad = parseApplyReferralResponse(
            JsonLite.parse("""{"ok": false, "reason": "code_not_found"}""")
        )
        assertFalse(bad.ok)
        assertTrue(bad.userMessage.contains("not found"))

        val own = parseApplyReferralResponse(
            JsonLite.parse("""{"ok": false, "reason": "own_code"}""")
        )
        assertTrue(own.userMessage.contains("own referral code"))
    }

    // --- Plan tier mapping (legacy normal/premium + FREE) ---

    @Test
    fun `legacy premium bool with future premium_until reads premium active`() {
        val account = userAccountFromRow(
            mapOf(
                "id" to "u1",
                "plan_tier" to "premium",
                "premium" to true,
                "premium_until" to future,
                "plan_active" to false
            ),
            nowEpochSeconds = now
        )
        assertEquals("PREMIUM", account.planTier)
        assertTrue(account.planActive)
        assertEquals(future, account.planExpiresAt)
        assertTrue(PlanTier.fromId(account.planTier).isPremium)
        assertNull(PlanTier.fromId(account.planTier).dailyRideLimit)
    }

    @Test
    fun `legacy normal active reads normal tier with 30 per day cap`() {
        val account = userAccountFromRow(
            mapOf(
                "id" to "u2",
                "plan_tier" to "normal",
                "plan_active" to true,
                "plan_expiry" to future
            ),
            nowEpochSeconds = now
        )
        assertEquals("NORMAL", account.planTier)
        assertTrue(account.planActive)
        assertEquals(future, account.planExpiresAt)
        assertEquals(30, PlanTier.fromId(account.planTier).dailyRideLimit)
        assertFalse(PlanTier.fromId(account.planTier).isPremium)
    }

    @Test
    fun `expired legacy premium is inactive and FREE stays free`() {
        val expired = userAccountFromRow(
            mapOf(
                "id" to "u3",
                "plan_tier" to "premium",
                "premium" to true,
                "premium_until" to past,
                "plan_active" to true
            ),
            nowEpochSeconds = now
        )
        assertEquals("PREMIUM", expired.planTier)
        assertFalse(expired.planActive)

        val free = userAccountFromRow(
            mapOf("id" to "u4", "plan_tier" to "FREE", "plan_active" to false),
            nowEpochSeconds = now
        )
        assertEquals("FREE", free.planTier)
        assertFalse(free.planActive)
        assertEquals(7, free.freeRidesRemaining)
    }

    @Test
    fun `specific tiers and plan column still map exactly`() {
        val normalMonth = userAccountFromRow(
            mapOf(
                "id" to "u5",
                "plan_tier" to "NORMAL_MONTH",
                "plan_active" to true,
                "plan_expires_at" to future
            ),
            nowEpochSeconds = now
        )
        assertEquals("NORMAL_MONTH", normalMonth.planTier)
        assertTrue(normalMonth.planActive)

        val fromPlanColumn = userAccountFromRow(
            mapOf(
                "id" to "u6",
                "plan_tier" to "premium",
                "plan" to "premium1day",
                "premium" to true,
                "premium_until" to future
            ),
            nowEpochSeconds = now
        )
        assertEquals("PREMIUM_DAY", fromPlanColumn.planTier)
        assertTrue(fromPlanColumn.planActive)
    }

    // --- Location filter L1/L2/L3 ---

    @Test
    fun `L1 location enabled alone enforces even when zone switch was off`() {
        // Pre-fix this needed zoneFilterEnabled=true as well; saving in
        // LocationFilterScreen never set it, so enforcement was off.
        val filter = ownerDefaults.copy(zoneFilterEnabled = false)
        val location = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            blockedAreas = listOf("Barshi Road")
        )
        val offer = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip\nPickup: Barshi Road\nDrop: Shivaji Chowk",
            RidePlatform.RAPIDO
        )!!
        val result = RideOfferEvaluator.evaluate(offer, filter, location)
        assertFalse(result.matches)
        assertTrue(result.reason.contains("blocked", ignoreCase = true))
    }

    @Test
    fun `L2 custom-only filter rejects outside custom area`() {
        val location = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            preferredAreas = emptyList(),
            customAreas = listOf(CustomArea("Station Zone", "Railway Station", 2.0))
        )
        val outside = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip\nPickup: Ausa Road\nDrop: Shivaji Chowk",
            RidePlatform.RAPIDO
        )!!
        assertNotNull(RideOfferEvaluator.evaluateLocation(outside, location))

        val inside = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip\nPickup: Railway Station\nDrop: Shivaji Chowk",
            RidePlatform.RAPIDO
        )!!
        assertNull(RideOfferEvaluator.evaluateLocation(inside, location))
    }

    @Test
    fun `L3 unlabelled address lines enforce blocked and preferred via raw text`() {
        val blocked = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            blockedAreas = listOf("Barshi Road")
        )
        // Bare address lines, no Pickup:/Drop: labels (real card shape).
        val unlabelledBlocked = RideOfferParser.parseOffer(
            "Rapido Auto\nRs 90\nBarshi Road, Latur\nShivaji Chowk\n1.0 km\n3.0 km",
            RidePlatform.RAPIDO
        )!!
        assertEquals("", unlabelledBlocked.pickupArea)
        val blockedResult = RideOfferEvaluator.evaluate(unlabelledBlocked, ownerDefaults, blocked)
        assertFalse(blockedResult.matches)
        assertTrue(blockedResult.reason.contains("blocked", ignoreCase = true))

        val preferred = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            preferredAreas = listOf("Ausa Road")
        )
        val unlabelledPreferred = RideOfferParser.parseOffer(
            "Rapido Auto\nRs 90\nAusa Road, Latur\nShivaji Chowk\n1.0 km\n3.0 km",
            RidePlatform.RAPIDO
        )!!
        assertNull(RideOfferEvaluator.evaluateLocation(unlabelledPreferred, preferred))

        val unlabelledOutside = RideOfferParser.parseOffer(
            "Rapido Auto\nRs 90\nMIDC Area, Latur\nShivaji Chowk\n1.0 km\n3.0 km",
            RidePlatform.RAPIDO
        )!!
        assertNotNull(RideOfferEvaluator.evaluateLocation(unlabelledOutside, preferred))

        // No address text at all: unreadable location is never hidden.
        val unreadable = RideOfferParser.parseOffer(
            "Auto · Rs 90 · 1.0 km pickup · 3.0 km trip",
            RidePlatform.RAPIDO
        )!!
        assertNull(RideOfferEvaluator.evaluateLocation(unreadable, preferred))
    }

    @Test
    fun `location cache json round-trips for offline cold start`() {
        val config = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            preferredAreas = listOf("Ausa Road"),
            blockedAreas = listOf("Barshi Road"),
            customAreas = listOf(CustomArea("Station Zone", "Railway Station", 2.0)),
            towardsDirection = "Shivaji Chowk",
            towardsMaxKm = 6.0
        )
        val restored = locationFilterFromCacheJson(locationFilterToCacheJson(config))
        assertEquals(config, restored)
        assertNull(locationFilterFromCacheJson(null))
        assertNull(locationFilterFromCacheJson("not json"))
    }

    // --- Add-on fare A1-A5 + reference case ---

    @Test
    fun `reference Rs45 plus Rs10 over 2_6 km still passes at 21_2 per km`() {
        val offer = RideOfferParser.parseOffer(
            "Rapido Auto\nRs 45 + Rs 10\n2.6 km\n1.5 km",
            RidePlatform.RAPIDO
        )!!
        assertEquals(45.0, offer.baseFareRupees, 0.01)
        assertEquals(10.0, offer.addOnFareRupees, 0.01)
        assertEquals(55.0, offer.effectiveFareRupees, 0.01)
        assertEquals(21.2, offer.rsPerKm, 0.1)
        assertTrue(RideOfferEvaluator.evaluate(offer, ownerDefaults, LocationFilterConfig()).matches)
    }

    @Test
    fun `A1 total-shown card does not double count`() {
        val offer = RideOfferParser.parseOffer(
            "Auto · Rs 100 + Rs 10 add-on (total Rs 110) · 5.5 km trip · 1.0 km pickup",
            RidePlatform.OLA
        )!!
        assertEquals(100.0, offer.baseFareRupees, 0.01)
        assertEquals(10.0, offer.addOnFareRupees, 0.01)
        assertEquals(110.0, offer.effectiveFareRupees, 0.01)
        assertTrue(offer.addOnAlreadyIncluded)
    }

    @Test
    fun `A2 add-on label on own line keeps the add-on amount`() {
        val labelFirst = RideOfferParser.parseOffer(
            "Rapido Auto\nAdd-on\n₹10\nFare ₹45\n2.6 km trip\n1.5 km pickup",
            RidePlatform.RAPIDO
        )!!
        assertEquals(45.0, labelFirst.baseFareRupees, 0.01)
        assertEquals(10.0, labelFirst.addOnFareRupees, 0.01)
        assertEquals(55.0, labelFirst.effectiveFareRupees, 0.01)

        val amountFirst = RideOfferParser.parseOffer(
            "Rapido Auto\n₹10\nAdd-on\nFare ₹45\n2.6 km trip\n1.5 km pickup",
            RidePlatform.RAPIDO
        )!!
        assertEquals(45.0, amountFirst.baseFareRupees, 0.01)
        assertEquals(10.0, amountFirst.addOnFareRupees, 0.01)
        assertEquals(55.0, amountFirst.effectiveFareRupees, 0.01)
    }

    @Test
    fun `A3 bonus incentive additional added surge and hindi vocabulary`() {
        val cases = listOf(
            "Auto · Fare ₹45 · bonus ₹10 · 2.6 km trip · 1.0 km pickup",
            "Auto · Fare ₹45 · incentive ₹10 · 2.6 km trip · 1.0 km pickup",
            "Auto · Fare ₹45 · additional ₹10 · 2.6 km trip · 1.0 km pickup",
            "Auto · ₹10 added · Fare ₹45 · 2.6 km trip · 1.0 km pickup",
            "Auto · Fare ₹45 · surge ₹10 · 2.6 km trip · 1.0 km pickup",
            "Auto · Fare ₹45 · अतिरिक्त ₹10 · 2.6 km trip · 1.0 km pickup",
            "Auto · ₹10 अतिरिक्त · Fare ₹45 · 2.6 km trip · 1.0 km pickup"
        )
        cases.forEach { raw ->
            val offer = RideOfferParser.parseOffer(raw, RidePlatform.RAPIDO)!!
            assertEquals(raw, 45.0, offer.baseFareRupees, 0.01)
            assertEquals(raw, 10.0, offer.addOnFareRupees, 0.01)
            assertEquals(raw, 55.0, offer.effectiveFareRupees, 0.01)
        }
    }

    @Test
    fun `A4 plus ordering keeps base first and add-on second`() {
        val offer = RideOfferParser.parseOffer(
            "Auto · ₹45 plus ₹10 · 2.6 km trip · 1.0 km pickup",
            RidePlatform.RAPIDO
        )!!
        assertEquals(45.0, offer.baseFareRupees, 0.01)
        assertEquals(10.0, offer.addOnFareRupees, 0.01)
        assertEquals(55.0, offer.effectiveFareRupees, 0.01)
    }

    @Test
    fun `A5 single line add-on does not swallow trailing km number`() {
        val offer = RideOfferParser.parseOffer(
            "Auto ₹45 + ₹10 add-on 2.6 km 1.0 km pickup",
            RidePlatform.RAPIDO
        )!!
        assertEquals(45.0, offer.baseFareRupees, 0.01)
        assertEquals(10.0, offer.addOnFareRupees, 0.01)
        assertEquals(55.0, offer.effectiveFareRupees, 0.01)
        assertEquals(2.6, offer.tripKm, 0.01)
    }
}
