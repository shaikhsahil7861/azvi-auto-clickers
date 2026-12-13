package com.example

import com.example.data.JsonLite
import com.example.data.SupabaseAuthClient
import com.example.data.SupabaseSession
import com.example.data.buildAnonymousSignupBody
import com.example.data.buildRefreshBody
import com.example.data.deriveShortId
import com.example.data.isPlanActiveNow
import com.example.data.isSessionExpired
import com.example.data.locationFilterFromRow
import com.example.data.locationFilterPayload
import com.example.data.parseSessionJson
import com.example.data.paymentInsertPayload
import com.example.data.referralFromRow
import com.example.data.referralInsertPayload
import com.example.data.rideFromRow
import com.example.data.rideInsertPayload
import com.example.data.userAccountFromRow
import com.example.data.userPatchPayload
import com.example.data.userUpsertPayload
import com.example.domain.CustomArea
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-Kotlin tests for the v1.5.7 Supabase layer. No network, no Android
 * framework classes: payload building, response parsing, session handling
 * and plan/limit logic only.
 */
class SupabaseMigrationTests {

    // --- JsonLite ---

    @Test
    fun `jsonLite round-trips nested maps lists numbers and strings`() {
        val payload = mapOf(
            "id" to "abc-123",
            "plan_active" to false,
            "free_rides_used" to 3,
            "fare" to 55.5,
            "areas" to listOf("Ausa Road", "MIDC"),
            "custom" to listOf(mapOf("name" to "Station", "radius_km" to 2.0)),
            "note" to null
        )
        val encoded = JsonLite.encode(payload)
        @Suppress("UNCHECKED_CAST")
        val decoded = JsonLite.parseObject(encoded)!!
        assertEquals("abc-123", decoded["id"])
        assertEquals(false, decoded["plan_active"])
        assertEquals(3L, decoded["free_rides_used"])
        assertEquals(55.5, decoded["fare"])
        assertEquals(listOf("Ausa Road", "MIDC"), decoded["areas"])
        assertNull(decoded["note"])
        @Suppress("UNCHECKED_CAST")
        val custom = (decoded["custom"] as List<Map<String, Any?>>).first()
        assertEquals("Station", custom["name"])
        assertEquals(2.0, custom["radius_km"])
    }

    @Test
    fun `jsonLite parses postgrest array responses`() {
        val rows = JsonLite.parseArray(
            """[{"id":"u1","short_id":"AZVIABC123"},{"id":"u2","plan_active":true}]"""
        )!!
        assertEquals(2, rows.size)
        @Suppress("UNCHECKED_CAST")
        val second = rows[1] as Map<String, Any?>
        assertEquals(true, second["plan_active"])
    }

    @Test
    fun `jsonLite escapes quotes and newlines in strings`() {
        val encoded = JsonLite.encode(mapOf("city" to "Latur \"HQ\"\nRoad"))
        assertTrue(encoded.contains("\\\"HQ\\\""))
        assertTrue(encoded.contains("\\n"))
        assertEquals("Latur \"HQ\"\nRoad", JsonLite.parseObject(encoded)!!["city"])
    }

    // --- Auth session ---

    @Test
    fun `anonymous signup body is an empty json object`() {
        assertEquals("{}", buildAnonymousSignupBody())
    }

    @Test
    fun `refresh body carries the refresh token`() {
        val decoded = JsonLite.parseObject(buildRefreshBody("refresh-xyz"))!!
        assertEquals("refresh-xyz", decoded["refresh_token"])
    }

    @Test
    fun `parseSessionJson reads access token refresh token uid and expiry`() {
        val session = parseSessionJson(
            """{"access_token":"acc-1","refresh_token":"ref-1","expires_in":3600,
                "user":{"id":"uid-42","is_anonymous":true}}""",
            nowEpochSeconds = 1_000_000L
        )!!
        assertEquals("uid-42", session.userId)
        assertEquals("acc-1", session.accessToken)
        assertEquals("ref-1", session.refreshToken)
        assertEquals(1_003_600L, session.expiresAtEpochSeconds)
        assertTrue(session.isAnonymous)
    }

    @Test
    fun `parseSessionJson rejects responses without a token or user id`() {
        assertNull(parseSessionJson("""{"user":{"id":"uid-1"}}"""))
        assertNull(parseSessionJson("""{"access_token":"acc-1","user":{}}"""))
        assertNull(parseSessionJson("not json at all"))
    }

    @Test
    fun `isSessionExpired respects the leeway window`() {
        val session = SupabaseSession("u", "tok", "ref", expiresAtEpochSeconds = 10_000L)
        assertFalse(isSessionExpired(session, nowEpochSeconds = 9_900L))
        assertTrue(isSessionExpired(session, nowEpochSeconds = 9_950L)) // inside 60 s leeway
        assertTrue(isSessionExpired(session, nowEpochSeconds = 10_001L))
        assertTrue(isSessionExpired(session.copy(accessToken = ""), nowEpochSeconds = 1L))
    }

    @Test
    fun `anonymous disabled error maps to the dashboard setup message`() {
        val msg = SupabaseAuthClient.anonymousErrorMessage(
            422, """{"code":422,"error_code":"anonymous_provider_disabled","msg":"Anonymous sign-ins are disabled"}"""
        )
        assertTrue(msg.contains("Anonymous sign-ins are disabled"))
        assertTrue(msg.contains("Authentication"))
        val other = SupabaseAuthClient.anonymousErrorMessage(500, """{"msg":"boom"}""")
        assertTrue(other.contains("boom"))
    }

    // --- User profile ---

    @Test
    fun `userAccountFromRow maps snake_case postgrest row`() {
        val account = userAccountFromRow(
            mapOf(
                "id" to "uid-9",
                "short_id" to "AZVIUID9X",
                "ref_code" to "AZVIUID9X",
                "name" to "Sahil",
                "mobile" to "9423466908",
                "city" to "Latur",
                "plan_tier" to "NORMAL_MONTH",
                "plan_active" to true,
                "plan_expires_at" to "2027-01-27T00:00:00Z",
                "free_rides_used" to 7,
                "bonus_rides_available" to 3,
                "bonus_rides_used" to 1,
                "daily_accepted_count" to 12,
                "daily_accepted_date" to "2026-12-13",
                "referred_by_code" to "AZVIB9D1FD",
                "monitoring_enabled" to true
            )
        )
        assertEquals("uid-9", account.id)
        assertEquals("AZVIUID9X", account.shortId)
        assertEquals("AZVIUID9X", account.referralCode)
        assertEquals("NORMAL_MONTH", account.planTier)
        assertTrue(account.planActive)
        assertEquals("2027-01-27T00:00:00Z", account.planExpiresAt)
        assertEquals(0, account.freeRidesRemaining) // 7 used of 7
        assertEquals(2, account.bonusRidesRemaining) // 3 - 1
        assertTrue(account.hasUsableAccess)
        assertEquals(12L, account.dailyAcceptedCount)
    }

    @Test
    fun `fresh account has 7 free rides and no plan`() {
        val account = userAccountFromRow(mapOf("id" to "uid-new"))
        assertEquals("FREE", account.planTier)
        assertFalse(account.planActive)
        assertEquals(7, account.freeRidesRemaining)
        assertEquals(0, account.bonusRidesRemaining)
        assertTrue(account.hasUsableAccess)
        assertEquals("", account.referralCode)
    }

    @Test
    fun `userUpsertPayload keys a new row on auth uid with profile columns only`() {
        val payload = userUpsertPayload(
            uid = "uid-1", shortId = "AZVIUID1X", name = "Sahil",
            mobile = "9423466908", city = "Latur", email = "", referredByCode = "AZVIB9D1FD"
        )
        assertEquals("uid-1", payload["id"])
        assertEquals("AZVIUID1X", payload["short_id"])
        assertEquals("AZVIUID1X", payload["ref_code"])
        assertEquals("AZVIB9D1FD", payload["referred_by_code"])
        assertEquals("9423466908", payload["mobile"])
        // No email is collected at login, so none is sent.
        assertFalse(payload.containsKey("email"))
        // Plan / counter / timestamp columns are NEVER sent: role
        // `authenticated` may not insert them (42501 on 13 Dec 2026);
        // DB defaults + the users_guard trigger own those values.
        listOf(
            "plan_tier", "plan_active", "free_rides_used",
            "bonus_rides_available", "bonus_rides_used",
            "daily_accepted_count", "daily_accepted_date",
            "created_at", "updated_at"
        ).forEach { column ->
            assertFalse("payload must not send $column", payload.containsKey(column))
        }
    }

    @Test
    fun `userPatchPayload only sends provided fields plus updated_at`() {
        val payload = userPatchPayload(
            name = "Sahil", mobile = null, city = "Latur", email = null, referredByCode = null
        )
        assertEquals("Sahil", payload["name"])
        assertEquals("Latur", payload["city"])
        assertFalse(payload.containsKey("mobile"))
        assertFalse(payload.containsKey("plan_tier"))
        assertFalse(payload.containsKey("plan_active"))
        assertNotNull(payload["updated_at"])
    }

    @Test
    fun `deriveShortId is stable and prefixed`() {
        assertEquals("AZVIABC123", deriveShortId("abc123-uuid-xyz"))
        assertEquals(deriveShortId("abc123"), deriveShortId("ABC123"))
        assertTrue(deriveShortId("x").startsWith("AZVI"))
    }

    @Test
    fun `isPlanActiveNow honours expiry`() {
        val active = userAccountFromRow(
            mapOf("id" to "u", "plan_active" to true, "plan_expires_at" to "2027-01-27T00:00:00Z")
        )
        assertTrue(isPlanActiveNow(active, nowEpochSeconds = 1_700_000_000L))
        assertFalse(isPlanActiveNow(active, nowEpochSeconds = 1_900_000_000L))
        val noExpiry = active.copy(planExpiresAt = null)
        assertTrue(isPlanActiveNow(noExpiry, nowEpochSeconds = 1_900_000_000L))
        val inactive = active.copy(planActive = false)
        assertFalse(isPlanActiveNow(inactive, nowEpochSeconds = 1_700_000_000L))
    }

    // --- Rides (History = confirmed only) ---

    private fun sampleOffer() = ParsedRideOffer(
        offerId = "offer-1",
        platform = RidePlatform.RAPIDO,
        rideType = "Auto",
        baseFareRupees = 45.0,
        addOnFareRupees = 10.0,
        effectiveFareRupees = 55.0,
        addOnAlreadyIncluded = false,
        pickupKm = 1.5,
        tripKm = 2.6,
        estimatedMinutes = 12,
        pickupArea = "Ausa Road",
        dropArea = "Shivaji Chowk"
    )

    @Test
    fun `rideInsertPayload carries the confirmed offer with user id`() {
        val payload = rideInsertPayload("uid-1", sampleOffer())
        assertEquals("uid-1", payload["user_id"])
        assertEquals("offer-1", payload["offer_id"])
        assertEquals("RAPIDO", payload["platform"])
        assertEquals(45.0, payload["base_fare_rupees"])
        assertEquals(10.0, payload["add_on_fare_rupees"])
        assertEquals(55.0, payload["effective_fare_rupees"])
        assertEquals("Ausa Road", payload["pickup_area"])
        assertNotNull(payload["confirmed_at"])
    }

    @Test
    fun `rideFromRow parses a history row`() {
        val ride = rideFromRow(
            mapOf(
                "id" to "r1", "user_id" to "uid-1", "offer_id" to "offer-1",
                "platform" to "RAPIDO", "base_fare_rupees" to 45,
                "effective_fare_rupees" to 55.0, "pickup_km" to 1.5, "trip_km" to 2.6
            )
        )
        assertEquals("offer-1", ride.offerId)
        assertEquals(45.0, ride.baseFareRupees, 0.01)
        assertEquals(55.0, ride.effectiveFareRupees, 0.01)
        assertEquals(1.5, ride.pickupKm, 0.01)
    }

    // --- Referrals ---

    @Test
    fun `referralInsertPayload grants 3 bonus rides and stays pending`() {
        val payload = referralInsertPayload("uid-1", "azvib9d1fd", "Joined with friend code")
        assertEquals("uid-1", payload["referred_user"])
        assertEquals("AZVIB9D1FD", payload["code"])
        assertEquals(3, payload["bonus_rides"])
        assertEquals("PENDING", payload["status"])
    }

    @Test
    fun `referralFromRow reads the legacy column names too`() {
        val referral = referralFromRow(
            mapOf("id" to "r1", "referred_user" to "uid-1", "code" to "AZVIB9D1FD", "status" to "PENDING")
        )
        assertEquals("uid-1", referral.userId)
        assertEquals("AZVIB9D1FD", referral.friendCode)
        assertEquals(3L, referral.bonusRides)
        assertEquals("PENDING", referral.status)
    }

    // --- Location filter ---

    @Test
    fun `location filter payload round-trips through row mapping`() {
        val config = LocationFilterConfig(
            enabled = true,
            city = "Latur",
            preferredAreas = listOf("Ausa Road"),
            blockedAreas = listOf("Barshi Road"),
            customAreas = listOf(CustomArea("Station Zone", "Railway Station", 2.0)),
            towardsDirection = "Shivaji Chowk",
            towardsMaxKm = 6.0
        )
        val payload = locationFilterPayload("uid-1", config)
        assertEquals("uid-1", payload["user_id"])
        assertEquals(true, payload["enabled"])
        val restored = locationFilterFromRow(payload)
        assertEquals(config.enabled, restored.enabled)
        assertEquals("Latur", restored.city)
        assertEquals(listOf("Ausa Road"), restored.preferredAreas)
        assertEquals(listOf("Barshi Road"), restored.blockedAreas)
        assertEquals(1, restored.customAreas.size)
        assertEquals("Station Zone", restored.customAreas.first().name)
        assertEquals(2.0, restored.customAreas.first().radiusKm, 0.01)
        assertEquals("Shivaji Chowk", restored.towardsDirection)
        assertEquals(6.0, restored.towardsMaxKm, 0.01)
    }

    // --- Payments ---

    @Test
    fun `paymentInsertPayload starts pending with utr plan and amount`() {
        val payload = paymentInsertPayload("uid-1", "123456789012", "NORMAL_DAY", 9)
        assertEquals("uid-1", payload["user_id"])
        assertEquals("123456789012", payload["utr"])
        assertEquals("NORMAL_DAY", payload["plan"])
        assertEquals(9, payload["amount"])
        assertEquals("pending", payload["status"])
    }
}
