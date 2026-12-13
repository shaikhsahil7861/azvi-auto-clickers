package com.example.data

import androidx.annotation.Keep
import com.example.domain.CustomArea
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Supabase models (v1.5.7). These replace the Firestore models: same type
// names so call sites are unchanged, but the fields now map 1:1 to the
// snake_case columns of the public.* PostgREST tables, and timestamps are
// plain ISO-8601 strings (no Firebase Timestamp anywhere).
// ---------------------------------------------------------------------------

@Keep
data class UserAccountDoc(
    val id: String = "",
    val userId: String = "",
    val shortId: String = "",
    val email: String = "",
    val mobile: String? = null,
    val name: String = "",
    val city: String = "",
    val planTier: String = "FREE",
    val planActive: Boolean = false,
    val planExpiresAt: String? = null,
    val freeRidesUsed: Long = 0L,
    val bonusRidesAvailable: Long = 0L,
    val bonusRidesUsed: Long = 0L,
    val dailyAcceptedCount: Long = 0L,
    val dailyAcceptedDate: String = "",
    val referralCode: String = "",
    val referredByCode: String? = null,
    val monitoringEnabled: Boolean = false,
    val createdAt: String? = null,
    val updatedAt: String? = null
) {
    val freeRidesRemaining: Int
        get() = (7L - freeRidesUsed).coerceAtLeast(0L).toInt()

    val bonusRidesRemaining: Int
        get() = (bonusRidesAvailable - bonusRidesUsed).coerceAtLeast(0L).toInt()

    val hasUsableAccess: Boolean
        get() = planActive || freeRidesRemaining > 0 || bonusRidesRemaining > 0
}

@Keep
data class ReferralRecordDoc(
    val id: String = "",
    val userId: String = "",
    val friendCode: String = "",
    val friendLabel: String = "",
    val bonusRides: Long = 3L,
    val status: String = "PENDING",
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Keep
data class AcceptedRideDoc(
    val id: String = "",
    val userId: String = "",
    val offerId: String = "",
    val platform: String = "RAPIDO",
    val rideType: String = "Auto",
    val baseFareRupees: Double = 0.0,
    val addOnFareRupees: Double = 0.0,
    val effectiveFareRupees: Double = 0.0,
    val pickupKm: Double = 0.0,
    val tripKm: Double = 0.0,
    val rsPerKm: Double = 0.0,
    val rsPerHour: Double = 0.0,
    val pickupArea: String = "",
    val dropArea: String = "",
    val confirmedAt: String? = null,
    val createdAt: String? = null
)

/** One manual UTR payment record (public.payments); status starts "pending". */
@Keep
data class PaymentDoc(
    val id: String = "",
    val userId: String = "",
    val utr: String = "",
    val planId: String = "",
    val amountRupees: Int = 0,
    val status: String = "pending",
    val createdAt: String? = null
)

@Keep
data class CustomAreaDoc(
    val name: String = "",
    val pointLabel: String = "",
    val radiusKm: Double = 2.0
)

@Keep
data class SavedLocationFilterDoc(
    val enabled: Boolean = false,
    val city: String = "",
    val preferredAreas: List<String> = emptyList(),
    val blockedAreas: List<String> = emptyList(),
    val customAreas: List<CustomAreaDoc> = emptyList(),
    val towardsDirection: String = "",
    val towardsMaxKm: Double = 0.0,
    val updatedAt: String? = null
)

// ---------------------------------------------------------------------------
// Minimal pure-Kotlin JSON (JsonLite). The app talks to Supabase with plain
// OkHttp, and org.json is an Android-framework class that throws in JVM
// unit tests, so payload building / response parsing go through Maps and
// this tiny encoder/decoder instead. Nothing here touches Android.
// ---------------------------------------------------------------------------

object JsonLite {

    fun encode(value: Any?): String = buildString { appendValue(value) }

    private fun StringBuilder.appendValue(value: Any?) {
        when (value) {
            null -> append("null")
            is String -> appendQuoted(value)
            is Boolean, is Number -> append(value.toString())
            is Map<*, *> -> {
                append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) append(',')
                    first = false
                    appendQuoted(k.toString())
                    append(':')
                    appendValue(v)
                }
                append('}')
            }
            is Iterable<*> -> {
                append('[')
                var first = true
                for (item in value) {
                    if (!first) append(',')
                    first = false
                    appendValue(item)
                }
                append(']')
            }
            else -> appendQuoted(value.toString())
        }
    }

    private fun StringBuilder.appendQuoted(s: String) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '' -> append("\\f")
                else -> append(ch)
            }
        }
        append('"')
    }

    /** Parses a JSON value; returns Map / List / String / Long / Double / Boolean / null. */
    fun parse(text: String): Any? = Parser(text).parseValue().also { it }

    fun parseObject(text: String): Map<String, Any?>? = parse(text) as? Map<String, Any?>

    fun parseArray(text: String): List<Any?>? = parse(text) as? List<Any?>

    private class Parser(private val text: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= text.length) return null
            return when (val ch = text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> parseNumber()
            }.also { skipWs() }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // {
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < text.length && text[pos] == '}') { pos++; return map }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                check(pos < text.length && text[pos] == ':') { "Expected ':' in JSON object" }
                pos++
                map[key] = parseValue()
                skipWs()
                when {
                    pos < text.length && text[pos] == ',' -> pos++
                    pos < text.length && text[pos] == '}' -> { pos++; return map }
                    else -> error("Expected ',' or '}' in JSON object")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // [
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < text.length && text[pos] == ']') { pos++; return list }
            while (true) {
                list.add(parseValue())
                skipWs()
                when {
                    pos < text.length && text[pos] == ',' -> pos++
                    pos < text.length && text[pos] == ']' -> { pos++; return list }
                    else -> error("Expected ',' or ']' in JSON array")
                }
            }
        }

        private fun parseString(): String {
            check(pos < text.length && text[pos] == '"') { "Expected string" }
            pos++
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val esc = text[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('')
                            'u' -> {
                                val hex = text.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < text.length && text[pos] in "-+0123456789.eE") pos++
            val raw = text.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e') || raw.contains('E')) {
                raw.toDouble()
            } else {
                raw.toLong()
            }
        }

        private fun expect(word: String) {
            check(text.startsWith(word, pos)) { "Expected '$word'" }
            pos += word.length
        }

        private fun skipWs() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}

// ---------------------------------------------------------------------------
// Pure row <-> model mapping. PostgREST returns snake_case JSON; these
// functions work on plain Maps so they are unit-testable without Android.
// ---------------------------------------------------------------------------

internal fun asString(v: Any?): String = when (v) {
    null -> ""
    is String -> v
    else -> v.toString()
}

internal fun asNullableString(v: Any?): String? = when (v) {
    null -> null
    is String -> v
    else -> v.toString()
}

internal fun asLong(v: Any?): Long = when (v) {
    null -> 0L
    is Number -> v.toLong()
    is String -> v.toLongOrNull() ?: 0L
    is Boolean -> if (v) 1L else 0L
    else -> 0L
}

internal fun asDouble(v: Any?): Double = when (v) {
    null -> 0.0
    is Number -> v.toDouble()
    is String -> v.toDoubleOrNull() ?: 0.0
    else -> 0.0
}

internal fun asBool(v: Any?): Boolean = when (v) {
    is Boolean -> v
    is String -> v.equals("true", ignoreCase = true)
    is Number -> v.toLong() != 0L
    else -> false
}

@Suppress("UNCHECKED_CAST")
internal fun asStringList(v: Any?): List<String> = when (v) {
    null -> emptyList()
    is List<*> -> v.map { it?.toString().orEmpty() }
    is String -> JsonLite.parseArray(v)?.map { it?.toString().orEmpty() } ?: emptyList()
    else -> emptyList()
}

fun deriveShortId(uid: String): String {
    val clean = uid.filter { it.isLetterOrDigit() }.uppercase(Locale.US)
    val suffix = clean.take(6).padEnd(6, '0')
    return "AZVI$suffix"
}

fun todayDateKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun isoNow(): String {
    // SimpleDateFormat (not java.time) so this works on the minSdk 24 devices too.
    val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
    format.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return format.format(Date())
}

private fun parseIsoEpochSeconds(iso: String): Long? {
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        val parsed = runCatching {
            val format = SimpleDateFormat(pattern, Locale.US)
            format.timeZone = java.util.TimeZone.getTimeZone("UTC")
            format.parse(iso)
        }.getOrNull()
        if (parsed != null) return parsed.time / 1000
    }
    return null
}

/** True while the plan flag is on and (when an expiry exists) it is in the future. */
fun isPlanActiveNow(account: UserAccountDoc, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): Boolean {
    if (!account.planActive) return false
    val expiresAt = account.planExpiresAt?.takeIf { it.isNotBlank() } ?: return true
    return parseIsoEpochSeconds(expiresAt)?.let { it > nowEpochSeconds } ?: true
}

fun userAccountFromRow(row: Map<String, Any?>): UserAccountDoc {
    val id = asString(row["id"])
    return UserAccountDoc(
        id = id,
        userId = asString(row["user_id"]).ifBlank { id },
        shortId = asString(row["short_id"]),
        email = asString(row["email"]),
        mobile = asNullableString(row["mobile"]),
        name = asString(row["name"]),
        city = asString(row["city"]),
        planTier = asString(row["plan_tier"]).ifBlank { "FREE" },
        planActive = asBool(row["plan_active"]),
        planExpiresAt = asNullableString(row["plan_expires_at"]),
        freeRidesUsed = asLong(row["free_rides_used"]),
        bonusRidesAvailable = asLong(row["bonus_rides_available"]),
        bonusRidesUsed = asLong(row["bonus_rides_used"]),
        dailyAcceptedCount = asLong(row["daily_accepted_count"]),
        dailyAcceptedDate = asString(row["daily_accepted_date"]),
        referralCode = asString(row["ref_code"]).ifBlank { asString(row["referral_code"]) },
        referredByCode = asNullableString(row["referred_by_code"]),
        monitoringEnabled = asBool(row["monitoring_enabled"]),
        createdAt = asNullableString(row["created_at"]),
        updatedAt = asNullableString(row["updated_at"])
    )
}

fun userUpsertPayload(
    uid: String,
    shortId: String,
    name: String,
    mobile: String?,
    city: String,
    email: String,
    referredByCode: String?
): Map<String, Any?> {
    // ONLY the profile columns role `authenticated` may insert (column
    // grants in supabase-156.sql). Plan / counter / timestamp columns are
    // deliberately NOT sent: DB defaults fill them (plan_tier 'FREE',
    // counters 0, created_at/updated_at now()) and the users_guard trigger
    // (supabase-157-users-guard.sql) forces safe values server-side.
    // Sending them caused the 13 Dec 42501 "permission denied for table
    // users" profile-save failure.
    val payload = mutableMapOf<String, Any?>(
        "id" to uid,
        "short_id" to shortId,
        "ref_code" to shortId,
        "name" to name.trim().take(160),
        "city" to city.trim().take(100),
        "monitoring_enabled" to false
    )
    if (!mobile.isNullOrBlank()) payload["mobile"] = mobile.trim().take(20)
    if (email.isNotBlank()) payload["email"] = email.take(160)
    if (!referredByCode.isNullOrBlank()) payload["referred_by_code"] = referredByCode.trim().uppercase(Locale.US)
    return payload
}

fun userPatchPayload(
    name: String?,
    mobile: String?,
    city: String?,
    email: String?,
    referredByCode: String?
): Map<String, Any?> {
    val payload = mutableMapOf<String, Any?>("updated_at" to isoNow())
    if (!name.isNullOrBlank()) payload["name"] = name.trim().take(160)
    if (!mobile.isNullOrBlank()) payload["mobile"] = mobile.trim().take(20)
    if (!city.isNullOrBlank()) payload["city"] = city.trim().take(100)
    if (!email.isNullOrBlank()) payload["email"] = email.take(160)
    if (!referredByCode.isNullOrBlank()) payload["referred_by_code"] = referredByCode.trim().uppercase(Locale.US)
    return payload
}

fun rideFromRow(row: Map<String, Any?>): AcceptedRideDoc {
    val id = asString(row["id"])
    return AcceptedRideDoc(
        id = id,
        userId = asString(row["user_id"]),
        offerId = asString(row["offer_id"]),
        platform = asString(row["platform"]).ifBlank { "RAPIDO" },
        rideType = asString(row["ride_type"]).ifBlank { "Auto" },
        baseFareRupees = asDouble(row["base_fare_rupees"]),
        addOnFareRupees = asDouble(row["add_on_fare_rupees"]),
        effectiveFareRupees = asDouble(row["effective_fare_rupees"]),
        pickupKm = asDouble(row["pickup_km"]),
        tripKm = asDouble(row["trip_km"]),
        rsPerKm = asDouble(row["rs_per_km"]),
        rsPerHour = asDouble(row["rs_per_hour"]),
        pickupArea = asString(row["pickup_area"]),
        dropArea = asString(row["drop_area"]),
        confirmedAt = asNullableString(row["confirmed_at"]),
        createdAt = asNullableString(row["created_at"])
    )
}

/**
 * Payload for one accepted ride. Only rides actually accepted in the
 * ride app (accepted-trip screen detected after the driver's own tap)
 * are ever recorded here — missed offers are never inserted, so
 * History shows accepted rides only.
 */
fun rideInsertPayload(uid: String, offer: ParsedRideOffer): Map<String, Any?> = mapOf(
    "user_id" to uid,
    "offer_id" to offer.offerId.take(128),
    "platform" to offer.platform.id,
    "ride_type" to offer.rideType.take(40),
    "base_fare_rupees" to offer.baseFareRupees,
    "add_on_fare_rupees" to offer.addOnFareRupees,
    "effective_fare_rupees" to offer.effectiveFareRupees,
    "pickup_km" to offer.pickupKm,
    "trip_km" to offer.tripKm,
    "rs_per_km" to offer.rsPerKm,
    "rs_per_hour" to offer.rsPerHour,
    "pickup_area" to offer.pickupArea.take(120),
    "drop_area" to offer.dropArea.take(120),
    "confirmed_at" to isoNow(),
    "created_at" to isoNow()
)

fun referralFromRow(row: Map<String, Any?>): ReferralRecordDoc = ReferralRecordDoc(
    id = asString(row["id"]),
    userId = asString(row["referred_user"]).ifBlank { asString(row["user_id"]) },
    friendCode = asString(row["code"]).ifBlank { asString(row["referral_code"]) },
    friendLabel = asString(row["friend_label"]),
    bonusRides = asLong(row["bonus_rides"]).let { if (it == 0L) 3L else it },
    status = asString(row["status"]).ifBlank { "PENDING" },
    createdAt = asNullableString(row["created_at"]),
    updatedAt = asNullableString(row["updated_at"])
)

/** Refer & Earn: 3 free rides per friend, both sides. Status stays PENDING until verified. */
fun referralInsertPayload(uid: String, friendCode: String, label: String): Map<String, Any?> = mapOf(
    "referred_user" to uid,
    "code" to friendCode.trim().uppercase(Locale.US),
    "friend_label" to label.take(60),
    "bonus_rides" to 3,
    "status" to "PENDING",
    "created_at" to isoNow(),
    "updated_at" to isoNow()
)

fun locationFilterFromRow(row: Map<String, Any?>): LocationFilterConfig {
    @Suppress("UNCHECKED_CAST")
    val customAreas = (row["custom_areas"] as? List<*>)
        ?.mapNotNull { it as? Map<String, Any?> }
        ?.map {
            CustomArea(
                name = asString(it["name"]),
                pointLabel = asString(it["point_label"]),
                radiusKm = asDouble(it["radius_km"])
            )
        } ?: emptyList()
    return LocationFilterConfig(
        enabled = asBool(row["enabled"]),
        city = asString(row["city"]),
        preferredAreas = asStringList(row["preferred_areas"]),
        blockedAreas = asStringList(row["blocked_areas"]),
        customAreas = customAreas,
        towardsDirection = asString(row["towards_direction"]),
        towardsMaxKm = asDouble(row["towards_max_km"])
    )
}

fun locationFilterPayload(uid: String, config: LocationFilterConfig): Map<String, Any?> = mapOf(
    "user_id" to uid,
    "enabled" to config.enabled,
    "city" to config.city.take(80),
    "preferred_areas" to config.preferredAreas.take(50),
    "blocked_areas" to config.blockedAreas.take(50),
    "custom_areas" to config.customAreas.take(20).map {
        mapOf(
            "name" to it.name,
            "point_label" to it.pointLabel,
            "radius_km" to it.radiusKm
        )
    },
    "towards_direction" to config.towardsDirection.take(80),
    "towards_max_km" to config.towardsMaxKm.coerceIn(0.0, 500.0),
    "updated_at" to isoNow()
)

/** Manual UTR payment record: plan activation itself is done by the backend after verification. */
fun paymentInsertPayload(uid: String, utr: String, planId: String, amountRupees: Int): Map<String, Any?> = mapOf(
    "user_id" to uid,
    "utr" to utr.trim(),
    "plan" to planId,
    "amount" to amountRupees,
    "status" to "pending",
    "created_at" to isoNow()
)

fun paymentFromRow(row: Map<String, Any?>): PaymentDoc = PaymentDoc(
    id = asString(row["id"]),
    userId = asString(row["user_id"]),
    utr = asString(row["utr"]),
    planId = asString(row["plan"]),
    amountRupees = asDouble(row["amount"]).toInt(),
    status = asString(row["status"]).ifBlank { "pending" },
    createdAt = asNullableString(row["created_at"])
)
