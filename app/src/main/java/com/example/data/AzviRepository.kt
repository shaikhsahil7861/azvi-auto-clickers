package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.PlanTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

// ---------------------------------------------------------------------------
// v1.5.7: the whole data layer is Supabase Postgres via PostgREST
// (SupabaseBridge). Firebase/Firestore is gone.
//
// NO realtime listeners: Firestore snapshots are replaced by SHORT POLLING
// — each observe* flow re-fetches immediately, then every POLL_INTERVAL_MS,
// and immediately again when requestRefresh() is called (Home resume /
// Recharge retry). That is how a plan activation done on the website
// reaches the app. See MIGRATION-13-DEC-2026.md.
// ---------------------------------------------------------------------------

class AzviRepository(
    private val bridge: SupabaseBridge
) {
    constructor(context: Context) : this(
        SupabaseBridge(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY,
            sessionStore = SharedPreferencesSessionStore(context.applicationContext)
        )
    )

    private val refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Trigger an immediate re-fetch on every observe* flow (e.g. Home resume). */
    fun requestRefresh() {
        refreshSignal.tryEmit(Unit)
    }

    private fun requireUserId(): String =
        bridge.currentUid()
            ?: throw IllegalStateException("User must be signed in before accessing Supabase.")

    /** Poll loop: fetch now, then on refresh signal or every POLL_INTERVAL_MS. */
    private fun <T> pollingFlow(fetch: suspend () -> T): Flow<T> = flow {
        while (true) {
            emit(fetch())
            withTimeoutOrNull(POLL_INTERVAL_MS) { refreshSignal.first() }
        }
    }

    fun observeUserAccount(userId: String): Flow<UserAccountDoc?> = pollingFlow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        try {
            bridge.fetchUserRow(uid)?.let { userAccountFromRow(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.GET, "users/$uid")
            throw e
        }
    }

    fun observeAcceptedRides(userId: String): Flow<List<AcceptedRideDoc>> = pollingFlow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        try {
            bridge.fetchRideRows(uid).map { rideFromRow(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.LIST, "rides?user_id=$uid")
            throw e
        }
    }

    fun observeReferrals(userId: String): Flow<List<ReferralRecordDoc>> = pollingFlow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        try {
            bridge.fetchReferralRows(uid).map { referralFromRow(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.LIST, "referrals?referred_user=$uid")
            throw e
        }
    }

    fun observeLocationFilter(userId: String): Flow<LocationFilterConfig> = pollingFlow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        try {
            bridge.fetchLocationFilterRow(uid)?.let { locationFilterFromRow(it) }
                ?: LocationFilterConfig()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.GET, "location_filters?user_id=$uid")
            throw e
        }
    }

    suspend fun fetchUserAccount(userId: String): UserAccountDoc? {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        return bridge.fetchUserRow(uid)?.let { userAccountFromRow(it) }
    }

    suspend fun ensureUserAccount(
        userId: String,
        email: String,
        mobile: String?,
        referredByCode: String?,
        name: String = "",
        city: String = ""
    ): Result<UserAccountDoc> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val existing = bridge.fetchUserRow(uid)?.let { userAccountFromRow(it) }
            if (existing == null) {
                val shortId = deriveShortId(uid)
                val cleanRef = referredByCode?.trim()?.uppercase(Locale.US)
                    ?.takeIf { it.length >= 4 && it != shortId }
                bridge.upsertUserRow(
                    userUpsertPayload(uid, shortId, name, mobile, city, email, cleanRef)
                )
                if (cleanRef != null) {
                    recordReferralEntry(uid, cleanRef, "Joined with friend code")
                }
            } else {
                val cleanRef = referredByCode?.trim()?.uppercase(Locale.US)?.takeIf { it.length >= 4 }
                val effectiveRef =
                    if (existing.referredByCode.isNullOrBlank() && cleanRef != null && cleanRef != existing.referralCode) cleanRef
                    else null
                bridge.patchUserRow(
                    uid,
                    userPatchPayload(
                        name = name.takeIf { it.isNotBlank() },
                        mobile = mobile,
                        city = city.takeIf { it.isNotBlank() },
                        email = email.takeIf { it.isNotBlank() },
                        referredByCode = effectiveRef
                    )
                )
                if (effectiveRef != null) {
                    recordReferralEntry(uid, effectiveRef, "Joined with friend code")
                }
            }

            val account = bridge.fetchUserRow(uid)?.let { userAccountFromRow(it) }
                ?: UserAccountDoc(userId = uid, shortId = deriveShortId(uid), email = email)
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setMonitoringEnabled(userId: String, enabled: Boolean): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            bridge.patchUserRow(
                uid,
                mapOf("monitoring_enabled" to enabled, "updated_at" to isoNow())
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveLocationFilter(userId: String, config: LocationFilterConfig): Result<Unit> {
        val docPath = "location_filters?user_id=$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            bridge.upsertLocationFilterRow(locationFilterPayload(uid, config))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Records a ride ONLY after the accepted-trip screen is detected in
     * the ride app following the driver's own Accept tap (Alert + Driver
     * Confirm mode). Missed/skipped/expired offers are never recorded,
     * so History shows actually-accepted rides only. Each offer id
     * counts once.
     *
     * Note: PostgREST has no multi-table transaction here — the ride insert
     * and the user-counter patch are two sequential calls. If the second
     * fails, the ride row still exists and the counters catch up on the
     * next confirmed ride / refresh.
     */
    suspend fun recordConfirmedAcceptedRide(
        userId: String,
        account: UserAccountDoc,
        offer: ParsedRideOffer
    ): Result<Unit> {
        val docPath = "rides?user_id=$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }

            if (bridge.rideExists(uid, offer.offerId)) {
                // Each offer id counts once
                return Result.success(Unit)
            }

            val today = todayDateKey()
            val newDailyCount = if (account.dailyAcceptedDate == today) {
                account.dailyAcceptedCount + 1L
            } else {
                1L
            }

            bridge.insertRideRow(rideInsertPayload(uid, offer))

            val userUpdates = mutableMapOf<String, Any?>(
                "daily_accepted_count" to newDailyCount,
                "daily_accepted_date" to today,
                "updated_at" to isoNow()
            )

            if (!account.planActive) {
                if (account.freeRidesUsed < 7L) {
                    val nextFreeUsed = account.freeRidesUsed + 1L
                    userUpdates["free_rides_used"] = nextFreeUsed
                    if (nextFreeUsed >= 7L && account.bonusRidesRemaining <= 0) {
                        userUpdates["monitoring_enabled"] = false
                    }
                } else if (account.bonusRidesUsed < account.bonusRidesAvailable) {
                    val nextBonusUsed = account.bonusRidesUsed + 1L
                    userUpdates["bonus_rides_used"] = nextBonusUsed
                    if (nextBonusUsed >= account.bonusRidesAvailable) {
                        userUpdates["monitoring_enabled"] = false
                    }
                }
            }

            bridge.patchUserRow(uid, userUpdates)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /** The driver's own UTR submissions, newest first (pending/approved/rejected). */
    fun observePayments(userId: String): Flow<List<PaymentDoc>> = pollingFlow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        try {
            bridge.fetchPaymentRows(uid).map { paymentFromRow(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.LIST, "payments?user_id=$uid")
            throw e
        }
    }

    /** Profile screen Save: patches name/mobile/city on the driver's users row. */
    suspend fun updateProfile(
        userId: String,
        name: String,
        mobile: String,
        city: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            require(name.trim().length >= 2) { "Please enter your name" }
            require(mobile.filter { it.isDigit() }.length >= 10) { "Please enter a valid mobile number" }
            require(city.trim().isNotEmpty()) { "Please enter your city" }
            bridge.patchUserRow(
                uid,
                userPatchPayload(
                    name = name.trim(), mobile = mobile.trim(), city = city.trim(),
                    email = null, referredByCode = null
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun applyFriendReferralCode(
        userId: String,
        currentCode: String,
        friendCode: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            val normalized = friendCode.trim().uppercase(Locale.US)
            require(normalized.length in 4..24) { "Referral code must be 4-24 characters" }
            require(!normalized.equals(currentCode, ignoreCase = true)) { "You cannot apply your own referral code" }

            bridge.patchUserRow(
                uid,
                mapOf("referred_by_code" to normalized, "updated_at" to isoNow())
            )
            recordReferralEntry(uid, normalized, "Applied friend code")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Manual UTR payment record (public.payments, status "pending").
     * Plan activation itself is done by the backend after verification —
     * this only records the driver's UTR + plan + amount.
     */
    suspend fun submitPaymentUtr(
        userId: String,
        utr: String,
        plan: PlanTier,
        amountRupees: Int
    ): Result<Unit> {
        val docPath = "payments?user_id=$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            require(utr.trim().length in 6..30) { "Please enter a valid UTR / reference number" }
            bridge.insertPaymentRow(paymentInsertPayload(uid, utr, plan.id, amountRupees))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun recordReferralEntry(uid: String, friendCode: String, label: String) {
        bridge.insertReferralRow(referralInsertPayload(uid, friendCode, label))
    }

    companion object {
        /** Re-fetch interval for the polling flows (plan activation, etc.). */
        const val POLL_INTERVAL_MS = 30_000L
    }
}
