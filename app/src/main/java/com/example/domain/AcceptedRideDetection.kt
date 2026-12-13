package com.example.domain

/**
 * Pure accepted-state detection logic for ALERT + DRIVER CONFIRM MODE
 * (14 Dec 2026).
 *
 * Azvi NEVER taps Accept (or any button) inside a ride app. The driver
 * taps CONFIRM on the Azvi alert, Azvi only brings the ride app to the
 * foreground, and the driver taps Accept himself. A ride enters History
 * and the daily counter ONLY when the ride app then shows its
 * accepted-trip screen, detected here read-only from accessibility text.
 *
 * Heuristic honesty: ride apps do not expose a structured "accepted"
 * signal, so detection is text-based. An accepted-trip screen is
 * recognised by strong post-acceptance markers (navigate to pickup,
 * start trip, call customer, enter OTP, ...) AND the absence of a
 * standalone Accept/Decline offer button. If a platform words its
 * accepted screen differently, the ride simply is not logged — it is
 * never guessed, and a missed/skipped/expired offer is never recorded.
 * No Android or network code here, so every function is unit-tested.
 */

/**
 * After the driver taps CONFIRM on the Azvi alert, Azvi watches that
 * platform for this long for the accepted-trip screen. Generous because
 * the driver may take a few seconds to tap Accept himself; bounded so a
 * later, unrelated accepted screen is never attributed to this offer.
 */
const val ACCEPTED_DETECTION_WINDOW_MS: Long = 120_000L

/**
 * Strong post-acceptance markers. These appear on accepted-trip screens
 * (navigate/start/call/OTP), not on incoming-offer cards.
 */
private val ACCEPTED_TRIP_MARKERS = listOf(
    "navigate to pickup",
    "start navigation",
    "heading to pickup",
    "on the way to pickup",
    "on your way to pickup",
    "arrived at pickup",
    "i have arrived",
    "reached pickup",
    "start trip",
    "start ride",
    "begin trip",
    "enter otp",
    "ask for otp",
    "otp to start",
    "pickup otp",
    "call customer",
    "call rider",
    "call passenger",
    "ride accepted",
    "trip accepted",
    "booking accepted",
    "you accepted",
    "accepted ride",
    "trip started",
    "ride started",
    "on trip",
    "end trip",
    "complete trip"
)

/** Standalone offer-button labels: their presence means "still an offer". */
private val OFFER_BUTTON_LABELS = setOf(
    "accept",
    "accept ride",
    "decline",
    "reject",
    "skip"
)

/**
 * True when [visibleText] looks like a ride app's accepted-trip screen:
 * at least one strong post-acceptance marker and no standalone
 * Accept/Decline offer button still on screen. Read-only text check —
 * this never interacts with the ride app.
 */
fun isAcceptedTripScreen(visibleText: String): Boolean {
    if (visibleText.isBlank()) return false
    val lower = visibleText.lowercase()
    val hasMarker = ACCEPTED_TRIP_MARKERS.any { lower.contains(it) }
    if (!hasMarker) return false
    val hasOfferButton = lower.lines().any { line ->
        line.trim().trim('.', '!', ':') in OFFER_BUTTON_LABELS
    }
    return !hasOfferButton
}

/**
 * True when an accepted-trip screen seen at [nowMs] on
 * [detectedPlatform] should record the offer the driver confirmed at
 * [confirmedAtMs]: same platform, inside the detection window, and not
 * already recorded (the same accepted screen re-read on later
 * accessibility events must never double-count).
 */
fun shouldRecordAcceptedRide(
    awaitingOfferId: String?,
    awaitingPlatform: RidePlatform?,
    detectedPlatform: RidePlatform,
    confirmedAtMs: Long,
    nowMs: Long,
    alreadyRecordedOfferIds: Set<String>
): Boolean {
    if (awaitingOfferId.isNullOrBlank() || awaitingPlatform == null) return false
    if (detectedPlatform != awaitingPlatform) return false
    if (confirmedAtMs <= 0L || nowMs < confirmedAtMs) return false
    if (nowMs - confirmedAtMs > ACCEPTED_DETECTION_WINDOW_MS) return false
    if (awaitingOfferId in alreadyRecordedOfferIds) return false
    return true
}

/** True when the awaiting-acceptance watch has outlived its window. */
fun isAwaitingAcceptanceExpired(confirmedAtMs: Long, nowMs: Long): Boolean =
    confirmedAtMs > 0L && nowMs - confirmedAtMs > ACCEPTED_DETECTION_WINDOW_MS
