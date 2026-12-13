package com.example.domain

/**
 * Pure prompt-gating logic for the confirmation-only ride alert (14 Dec 2026).
 *
 * The driver must personally tap Confirm for every ride. This logic only
 * decides WHEN the confirm prompt may appear / must disappear:
 *  - a matching offer prompts instantly, once;
 *  - the same offer never re-prompts while it is already pending
 *    (no flicker, no repeated alert for countdown-text changes);
 *  - an offer the driver skipped does not nag again for a cooldown;
 *  - a prompt expires when the offer leaves the ride-app screen or after
 *    a hard timeout, so a stale prompt never lingers.
 * No Android or network code here, so every function is unit-tested.
 */

/** How long a skipped offer stays suppressed before it may prompt again. */
const val PROMPT_DISMISS_COOLDOWN_MS: Long = 20_000L

/** Hard cap on how long a confirm prompt may stay up. */
const val PROMPT_TIMEOUT_MS: Long = 30_000L

/** Consecutive screen analyses without the pending offer before expiry. */
const val PROMPT_SCREEN_MISS_LIMIT: Int = 2

/** Minimum time the offer must be absent from screen before expiry. */
const val PROMPT_SCREEN_MISS_GRACE_MS: Long = 800L

/** Sound + vibration alert repeats at this interval while prompt is up. */
const val PROMPT_ALERT_REPEAT_MS: Long = 3_000L

/** Identical screen text is re-analyzed at most this often (event storms). */
const val SCREEN_ANALYSIS_DEDUPE_MS: Long = 250L

/**
 * True when [offerId] may be published as the pending confirm prompt.
 * First matching offer wins: while any offer is pending, later offers do
 * not replace it — the driver decides on the one already shown.
 */
fun shouldPublishOffer(
    offerId: String,
    pendingOfferId: String?,
    dismissedOfferId: String?,
    dismissedAtMs: Long,
    nowMs: Long
): Boolean {
    if (offerId.isBlank()) return false
    if (pendingOfferId != null) return false
    if (offerId == dismissedOfferId &&
        nowMs - dismissedAtMs < PROMPT_DISMISS_COOLDOWN_MS
    ) {
        return false
    }
    return true
}

/** True when the pending prompt has been up past the hard timeout. */
fun isPromptTimedOut(pendingSinceMs: Long, nowMs: Long): Boolean =
    pendingSinceMs > 0L && nowMs - pendingSinceMs >= PROMPT_TIMEOUT_MS

/**
 * True when the pending offer has left the ride-app screen: it was absent
 * from [consecutiveMisses] analyses spanning at least the grace window.
 * A single missed parse (card animation, partial render) never expires it.
 */
fun shouldExpireFromScreen(
    consecutiveMisses: Int,
    firstMissAtMs: Long,
    nowMs: Long
): Boolean =
    consecutiveMisses >= PROMPT_SCREEN_MISS_LIMIT &&
        firstMissAtMs > 0L &&
        nowMs - firstMissAtMs >= PROMPT_SCREEN_MISS_GRACE_MS

/** True when identical screen text may be analyzed again. */
fun shouldAnalyzeScreen(
    signature: String,
    lastSignature: String,
    lastAnalyzedAtMs: Long,
    nowMs: Long
): Boolean =
    signature != lastSignature ||
        nowMs - lastAnalyzedAtMs >= SCREEN_ANALYSIS_DEDUPE_MS
