package com.example

import com.example.data.paymentFromRow
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.domain.RideStamp
import com.example.domain.cleanUtr
import com.example.domain.isValidUtr
import com.example.domain.parseIsoMillis
import com.example.domain.planLabel
import com.example.domain.rulesSummary
import com.example.domain.ACCEPTED_DETECTION_WINDOW_MS
import com.example.domain.PROMPT_DISMISS_COOLDOWN_MS
import com.example.domain.isAcceptedTripScreen
import com.example.domain.isAwaitingAcceptanceExpired
import com.example.domain.shouldRecordAcceptedRide
import com.example.domain.PROMPT_TIMEOUT_MS
import com.example.domain.isPromptTimedOut
import com.example.domain.scannerAmountText
import com.example.domain.shouldAnalyzeScreen
import com.example.domain.shouldExpireFromScreen
import com.example.domain.shouldPublishOffer
import com.example.domain.todayStats
import com.example.domain.utrSubmitLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure-Kotlin tests for the v1.5.7 UI port (13 Dec 2026): UTR validation,
 * today's accepted count + earnings, Home rules summary, payment rows.
 */
class UiLogicTests {

    // --- UTR validation ---

    @Test
    fun `utr must be exactly 12 digits`() {
        assertTrue(isValidUtr("624412430463"))
        assertTrue(isValidUtr("  624412430463  "))
        assertFalse(isValidUtr("62441243046"))      // 11 digits
        assertFalse(isValidUtr("6244124304631"))    // 13 digits
        assertFalse(isValidUtr("62441243046A"))     // letter
        assertFalse(isValidUtr(""))
        assertFalse(isValidUtr("            "))
    }

    @Test
    fun `cleanUtr keeps digits only and caps at 12`() {
        assertEquals("624412430463", cleanUtr("6244 1243 0463"))
        assertEquals("624412430463", cleanUtr("UTR: 624412430463999"))
        assertEquals("", cleanUtr("abc"))
    }

    @Test
    fun `submit label always shows plan and amount`() {
        assertEquals("Normal · ₹149/month", planLabel(PlanTier.NORMAL_MONTH))
        assertEquals("Submit UTR · Normal · ₹149/month", utrSubmitLabel(PlanTier.NORMAL_MONTH))
        assertEquals("Submit UTR · Premium · ₹15/day", utrSubmitLabel(PlanTier.PREMIUM_DAY))
        assertEquals(6, PlanTier.purchasablePlans.size)
    }

    @Test
    fun `scanner amount text is the exact plan price`() {
        // Static QR: amount is not prefilled, so the screen must show the
        // exact rupees for every purchasable plan.
        assertEquals("₹9", scannerAmountText(PlanTier.NORMAL_DAY))
        assertEquals("₹49", scannerAmountText(PlanTier.NORMAL_WEEK))
        assertEquals("₹149", scannerAmountText(PlanTier.NORMAL_MONTH))
        assertEquals("₹15", scannerAmountText(PlanTier.PREMIUM_DAY))
        assertEquals("₹75", scannerAmountText(PlanTier.PREMIUM_WEEK))
        assertEquals("₹200", scannerAmountText(PlanTier.PREMIUM_MONTH))
    }

    // --- Today's totals ---

    private fun millisAt(tz: TimeZone, year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(tz)
        cal.set(year, month - 1, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun `todayStats counts only same local day rides`() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val now = millisAt(ist, 2026, 12, 13, 22, 0)
        val rides = listOf(
            // 13 Dec 10:00 IST = 04:30 UTC
            RideStamp("2026-12-13T04:30:00.000Z", 55.0),
            // 13 Dec 21:30 IST = 16:00 UTC, with microsecond fraction
            RideStamp("2026-12-13T16:00:00.123456+00:00", 120.0),
            // 12 Dec 23:00 IST = 17:30 UTC on the 12th — yesterday
            RideStamp("2026-12-12T17:30:00.000Z", 80.0),
            // Unparseable / missing timestamps are ignored
            RideStamp("not-a-date", 999.0),
            RideStamp(null, 999.0)
        )
        val stats = todayStats(rides, now, ist)
        assertEquals(2, stats.acceptedCount)
        assertEquals(175.0, stats.earningsRupees, 0.001)
    }

    @Test
    fun `todayStats early morning IST ride counts as today not yesterday`() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val now = millisAt(ist, 2026, 12, 13, 1, 0)
        // 13 Dec 00:30 IST = 12 Dec 19:00 UTC
        val rides = listOf(RideStamp("2026-12-12T19:00:00.000Z", 45.0))
        val stats = todayStats(rides, now, ist)
        assertEquals(1, stats.acceptedCount)
        assertEquals(45.0, stats.earningsRupees, 0.001)
    }

    @Test
    fun `parseIsoMillis handles supabase formats and rejects junk`() {
        assertNotNull(parseIsoMillis("2026-12-13T04:30:00.000Z"))
        assertNotNull(parseIsoMillis("2026-12-13T04:30:00+00:00"))
        assertNotNull(parseIsoMillis("2026-12-13T10:00:00.123456+05:30"))
        assertNull(parseIsoMillis(""))
        assertNull(parseIsoMillis(null))
        assertNull(parseIsoMillis("13/12/2026"))
    }

    // --- Rules summary ---

    @Test
    fun `rulesSummary reflects filter values and enabled toggles`() {
        val summary = rulesSummary(RideFilterConfig())
        assertEquals(40, summary.minFareRupees)
        assertEquals(1500, summary.maxFareRupees)
        assertEquals(20, summary.minRsPerKm)
        assertEquals(1.5, summary.maxPickupKm!!, 0.001)
        assertEquals(listOf("Rapido"), summary.platformNames)

        val custom = rulesSummary(
            RideFilterConfig(
                minFareRupees = 60.0,
                maxFareRupees = 800.0,
                minRsPerKmEnabled = false,
                maxPickupEnabled = false,
                enabledPlatforms = setOf(RidePlatform.RAPIDO, RidePlatform.OLA)
            )
        )
        assertEquals(60, custom.minFareRupees)
        assertEquals(800, custom.maxFareRupees)
        assertNull(custom.minRsPerKm)
        assertNull(custom.maxPickupKm)
        assertEquals(listOf("Rapido", "Ola"), custom.platformNames)
    }

    // --- Payment rows ---

    @Test
    fun `paymentFromRow maps a pending utr submission`() {
        val payment = paymentFromRow(
            mapOf(
                "id" to "pay-1",
                "user_id" to "uid-1",
                "utr" to "624412430463",
                "plan" to "PREMIUM_DAY",
                "amount" to 15L,
                "status" to "pending",
                "created_at" to "2026-12-13T16:00:00.000Z"
            )
        )
        assertEquals("pay-1", payment.id)
        assertEquals("624412430463", payment.utr)
        assertEquals("PREMIUM_DAY", payment.planId)
        assertEquals(15, payment.amountRupees)
        assertEquals("pending", payment.status)
    }

    @Test
    fun `paymentFromRow defaults missing status to pending`() {
        val payment = paymentFromRow(mapOf("utr" to "123456789012"))
        assertEquals("pending", payment.status)
        assertEquals(0, payment.amountRupees)
    }

    // --- Alert gating (Alert + Driver Confirm, instant alert) ---

    @Test
    fun `matching offer publishes instantly when nothing is pending`() {
        assertTrue(
            shouldPublishOffer(
                offerId = "offer-1",
                pendingOfferId = null,
                dismissedOfferId = null,
                dismissedAtMs = 0L,
                nowMs = 10_000L
            )
        )
    }

    @Test
    fun `same offer never re-prompts while already pending`() {
        assertFalse(
            shouldPublishOffer(
                offerId = "offer-1",
                pendingOfferId = "offer-1",
                dismissedOfferId = null,
                dismissedAtMs = 0L,
                nowMs = 10_000L
            )
        )
    }

    @Test
    fun `first pending offer wins over later offers`() {
        assertFalse(
            shouldPublishOffer(
                offerId = "offer-2",
                pendingOfferId = "offer-1",
                dismissedOfferId = null,
                dismissedAtMs = 0L,
                nowMs = 10_000L
            )
        )
    }

    @Test
    fun `skipped offer stays suppressed during cooldown then may prompt`() {
        val dismissedAt = 10_000L
        assertFalse(
            shouldPublishOffer(
                offerId = "offer-1",
                pendingOfferId = null,
                dismissedOfferId = "offer-1",
                dismissedAtMs = dismissedAt,
                nowMs = dismissedAt + PROMPT_DISMISS_COOLDOWN_MS - 1
            )
        )
        assertTrue(
            shouldPublishOffer(
                offerId = "offer-1",
                pendingOfferId = null,
                dismissedOfferId = "offer-1",
                dismissedAtMs = dismissedAt,
                nowMs = dismissedAt + PROMPT_DISMISS_COOLDOWN_MS
            )
        )
        // A different offer is never blocked by the skip cooldown.
        assertTrue(
            shouldPublishOffer(
                offerId = "offer-2",
                pendingOfferId = null,
                dismissedOfferId = "offer-1",
                dismissedAtMs = dismissedAt,
                nowMs = dismissedAt + 1
            )
        )
    }

    @Test
    fun `blank offer id never prompts`() {
        assertFalse(
            shouldPublishOffer(
                offerId = "",
                pendingOfferId = null,
                dismissedOfferId = null,
                dismissedAtMs = 0L,
                nowMs = 10_000L
            )
        )
    }

    @Test
    fun `prompt hard timeout expires stale prompt only`() {
        assertFalse(isPromptTimedOut(pendingSinceMs = 0L, nowMs = 999_999L))
        assertFalse(isPromptTimedOut(pendingSinceMs = 10_000L, nowMs = 10_000L + PROMPT_TIMEOUT_MS - 1))
        assertTrue(isPromptTimedOut(pendingSinceMs = 10_000L, nowMs = 10_000L + PROMPT_TIMEOUT_MS))
    }

    @Test
    fun `screen expiry needs repeated misses across the grace window`() {
        // One missed parse (card animation) never expires the prompt.
        assertFalse(shouldExpireFromScreen(consecutiveMisses = 1, firstMissAtMs = 10_000L, nowMs = 20_000L))
        // Two misses too close together: still within grace.
        assertFalse(shouldExpireFromScreen(consecutiveMisses = 2, firstMissAtMs = 10_000L, nowMs = 10_500L))
        // Two misses spanning the grace window: offer is gone.
        assertTrue(shouldExpireFromScreen(consecutiveMisses = 2, firstMissAtMs = 10_000L, nowMs = 10_900L))
        assertTrue(shouldExpireFromScreen(consecutiveMisses = 5, firstMissAtMs = 10_000L, nowMs = 12_000L))
    }

    @Test
    fun `identical screen text dedupes briefly, new text analyzes instantly`() {
        assertFalse(
            shouldAnalyzeScreen(
                signature = "RAPIDO:123",
                lastSignature = "RAPIDO:123",
                lastAnalyzedAtMs = 10_000L,
                nowMs = 10_100L
            )
        )
        assertTrue(
            shouldAnalyzeScreen(
                signature = "RAPIDO:123",
                lastSignature = "RAPIDO:123",
                lastAnalyzedAtMs = 10_000L,
                nowMs = 10_300L
            )
        )
        // A new offer changes the text: analyze with zero added delay.
        assertTrue(
            shouldAnalyzeScreen(
                signature = "RAPIDO:456",
                lastSignature = "RAPIDO:123",
                lastAnalyzedAtMs = 10_000L,
                nowMs = 10_001L
            )
        )
    }

    // --- Accepted-state detection (History only after driver's own tap) ---

    @Test
    fun `accepted trip screen detected from post-acceptance markers`() {
        assertTrue(isAcceptedTripScreen("Navigate to pickup\nCall customer\nStart trip"))
        assertTrue(isAcceptedTripScreen("Ride accepted\nEnter OTP to start"))
        assertTrue(isAcceptedTripScreen("Heading to pickup\nArrived at pickup"))
    }

    @Test
    fun `offer screen is never an accepted trip screen`() {
        // Incoming offer card: fare + Accept/Decline buttons, no markers.
        assertFalse(isAcceptedTripScreen("Auto\nRs 120\nPickup 0.8 km\nAccept\nDecline"))
        // Even if a marker-like phrase appears, a live Accept button
        // means the offer is still unaccepted.
        assertFalse(isAcceptedTripScreen("Call customer\nAccept\nSkip"))
        assertFalse(isAcceptedTripScreen(""))
        assertFalse(isAcceptedTripScreen("You are online\nWaiting for rides"))
    }

    @Test
    fun `ride recorded only for confirmed offer inside window once`() {
        val confirmedAt = 100_000L
        // Happy path: same platform, inside window, not yet recorded.
        assertTrue(
            shouldRecordAcceptedRide(
                awaitingOfferId = "offer-1",
                awaitingPlatform = RidePlatform.RAPIDO,
                detectedPlatform = RidePlatform.RAPIDO,
                confirmedAtMs = confirmedAt,
                nowMs = confirmedAt + 5_000L,
                alreadyRecordedOfferIds = emptySet()
            )
        )
        // No CONFIRM tapped on the Azvi alert: nothing awaiting, no record.
        assertFalse(
            shouldRecordAcceptedRide(
                awaitingOfferId = null,
                awaitingPlatform = null,
                detectedPlatform = RidePlatform.RAPIDO,
                confirmedAtMs = 0L,
                nowMs = confirmedAt,
                alreadyRecordedOfferIds = emptySet()
            )
        )
        // Accepted screen on a different platform never records this offer.
        assertFalse(
            shouldRecordAcceptedRide(
                awaitingOfferId = "offer-1",
                awaitingPlatform = RidePlatform.RAPIDO,
                detectedPlatform = RidePlatform.OLA,
                confirmedAtMs = confirmedAt,
                nowMs = confirmedAt + 5_000L,
                alreadyRecordedOfferIds = emptySet()
            )
        )
        // Outside the detection window: stale watch, no record.
        assertFalse(
            shouldRecordAcceptedRide(
                awaitingOfferId = "offer-1",
                awaitingPlatform = RidePlatform.RAPIDO,
                detectedPlatform = RidePlatform.RAPIDO,
                confirmedAtMs = confirmedAt,
                nowMs = confirmedAt + ACCEPTED_DETECTION_WINDOW_MS + 1,
                alreadyRecordedOfferIds = emptySet()
            )
        )
        // Same accepted screen re-read later: dedupe, never double-count.
        assertFalse(
            shouldRecordAcceptedRide(
                awaitingOfferId = "offer-1",
                awaitingPlatform = RidePlatform.RAPIDO,
                detectedPlatform = RidePlatform.RAPIDO,
                confirmedAtMs = confirmedAt,
                nowMs = confirmedAt + 5_000L,
                alreadyRecordedOfferIds = setOf("offer-1")
            )
        )
        assertFalse(isAwaitingAcceptanceExpired(confirmedAt, confirmedAt + ACCEPTED_DETECTION_WINDOW_MS))
        assertTrue(isAwaitingAcceptanceExpired(confirmedAt, confirmedAt + ACCEPTED_DETECTION_WINDOW_MS + 1))
        assertFalse(isAwaitingAcceptanceExpired(0L, confirmedAt))
    }
}
