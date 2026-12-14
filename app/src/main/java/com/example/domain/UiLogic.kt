package com.example.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure UI logic for the v1.5.7 UI port (13 Dec 2026): UTR validation,
 * today's accepted count + earnings, and the Home rules summary.
 * No Android or network code here, so every function is unit-tested.
 */

/** A UTR (UPI reference number) is exactly 12 digits. */
fun isValidUtr(utr: String): Boolean {
    val clean = utr.trim()
    return clean.length == 12 && clean.all { it.isDigit() }
}

/** Keeps only digits, capped at the 12-digit UTR length (for the input field). */
fun cleanUtr(raw: String): String = raw.filter { it.isDigit() }.take(12)

/**
 * "Normal · ₹149/month" — plan name with price, used in pickers and dialogs.
 * Generic legacy tiers (price 0, duration not stored server-side) show just
 * the family name instead of an invented price.
 */
fun planLabel(plan: PlanTier): String =
    if (plan.priceRupees > 0) "${plan.title} · ₹${plan.priceRupees}/${plan.durationLabel}"
    else plan.title

/** Submit button label that always shows the plan + amount being paid for. */
fun utrSubmitLabel(plan: PlanTier): String = "Submit UTR · ${planLabel(plan)}"

/**
 * Big exact-amount text for the scanner (QR) payment screen. The PhonePe
 * QR is static — the amount is NOT prefilled — so this text is shown huge
 * above the QR and the driver types it in their UPI app.
 */
fun scannerAmountText(plan: PlanTier): String = "₹${plan.priceRupees}"

/** One confirmed ride reduced to what today's totals need. */
data class RideStamp(
    val isoTimestamp: String?,
    val effectiveFareRupees: Double
)

data class TodayStats(
    val acceptedCount: Int,
    val earningsRupees: Double
)

/**
 * Today's accepted count + earnings from confirmed rides only (History
 * holds Rapido-confirmed rides; missed offers are never recorded).
 * A ride counts when its timestamp falls on the same local calendar day
 * as [nowMillis] in [timeZone]. Unparseable timestamps are ignored.
 */
fun todayStats(
    rides: List<RideStamp>,
    nowMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault()
): TodayStats {
    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
    val todayKey = dayFormat.format(Date(nowMillis))
    var count = 0
    var earnings = 0.0
    for (ride in rides) {
        val millis = parseIsoMillis(ride.isoTimestamp) ?: continue
        if (dayFormat.format(Date(millis)) == todayKey) {
            count++
            earnings += ride.effectiveFareRupees
        }
    }
    return TodayStats(count, earnings)
}

/** Parses Supabase ISO-8601 timestamps (UTC 'Z' or numeric offset) to epoch millis. */
fun parseIsoMillis(iso: String?): Long? {
    val raw = iso?.trim().orEmpty()
    if (raw.isEmpty()) return null
    // Trim >3 fraction digits (Postgres microseconds) down to milliseconds.
    val normalized = raw.replace(Regex("""\.(\d{3})\d+"""), ".$1")
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        try {
            val format = SimpleDateFormat(pattern, Locale.US)
            if (pattern.endsWith("'Z'")) format.timeZone = TimeZone.getTimeZone("UTC")
            return format.parse(normalized)?.time
        } catch (_: Exception) {
            // Try the next pattern.
        }
    }
    return null
}

/** Values shown in the Home rules-summary card (formatted by the UI). */
data class RulesSummary(
    val minFareRupees: Int,
    val maxFareRupees: Int,
    val minRsPerKm: Int?,
    val maxPickupKm: Double?,
    val platformNames: List<String>
)

fun rulesSummary(filter: RideFilterConfig): RulesSummary = RulesSummary(
    minFareRupees = filter.minFareRupees.toInt(),
    maxFareRupees = filter.maxFareRupees.toInt(),
    minRsPerKm = if (filter.minRsPerKmEnabled) filter.minRsPerKm.toInt() else null,
    maxPickupKm = if (filter.maxPickupEnabled) filter.maxPickupKm else null,
    platformNames = RidePlatform.entries
        .filter { it in filter.enabledPlatforms }
        .map { it.displayName }
)
