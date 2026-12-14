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

/** Result of a successful claim at login/restore/profile-save. */
data class ClaimLoginOutcome(
    val account: UserAccountDoc,
    val identity: ClaimIdentityInfo,
    val sessionUid: String,
    val referralMessage: String? = null
)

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

    /**
     * Poll loop: fetch now, then on refresh signal or every
     * POLL_INTERVAL_MS. A failed fetch NEVER kills the flow: the last
     * value stays on screen, the error is reported via [onFetchError]
     * (account flow uses it to trigger identity re-claim), and the next
     * cycle retries — a transient network/HTTP error must not blank
     * the account, disable the location filter, or strand the UI in a
     * permanent Error state.
     */
    private fun <T> pollingFlow(
        onFetchError: ((Exception) -> Unit)? = null,
        fetch: suspend () -> T
    ): Flow<T> = flow {
        while (true) {
            try {
                emit(fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFetchError?.invoke(e)
            }
            withTimeoutOrNull(POLL_INTERVAL_MS) { refreshSignal.first() }
        }
    }

    // Location filter local truth (v5): last-known config (seeded from
    // the DataStore cache) and a pending local save the server has not
    // confirmed yet. Fetch errors keep last-known; a pending save is
    // retried on every poll and never silently reverted by server data.
    @Volatile
    private var lastKnownLocationFilter: LocationFilterConfig? = null

    @Volatile
    private var pendingLocationFilter: LocationFilterConfig? = null

    fun seedCachedLocationFilter(config: LocationFilterConfig?, pendingSync: Boolean) {
        if (config != null) {
            lastKnownLocationFilter = config
            if (pendingSync) pendingLocationFilter = config
        }
    }

    /** True while a local location-filter save awaits server confirmation. */
    fun hasPendingLocationFilter(): Boolean = pendingLocationFilter != null

    fun observeUserAccount(
        userId: String,
        onFetchError: ((Exception) -> Unit)? = null
    ): Flow<UserAccountDoc?> = pollingFlow(onFetchError) {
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
        // A local save the server has not confirmed yet wins over server
        // data and is retried here; only a confirmed save clears it, so
        // a failed save never silently reverts on the next poll.
        pendingLocationFilter?.let { pending ->
            try {
                bridge.upsertLocationFilterRow(locationFilterPayload(uid, pending))
                pendingLocationFilter = null
                lastKnownLocationFilter = pending
                return@pollingFlow pending
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@pollingFlow pending
            }
        }
        try {
            val fetched = bridge.fetchLocationFilterRow(uid)?.let { locationFilterFromRow(it) }
            // Server-confirmed row (or confirmed absence) is the truth.
            val config = fetched ?: LocationFilterConfig()
            lastKnownLocationFilter = config
            config
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fetch HTTP/network error: keep last-known config instead of
            // a disabled default (enforcement must not silently drop).
            lastKnownLocationFilter ?: throw e
        }
    }

    suspend fun fetchUserAccount(userId: String): UserAccountDoc? {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        return bridge.fetchUserRow(uid)?.let { userAccountFromRow(it) }
    }

    /**
     * Number-based permanent identity (v5): the ONLY profile write path
     * at login. Anonymous session -> claim_mobile_identity(mobile, name,
     * city) -> canonical account restored/created server-side. There is
     * deliberately no direct INSERT/PATCH fallback and no blank-profile
     * insert: a claim failure is returned to the caller, which keeps the
     * driver on the login screen with entered values intact.
     *
     * When a referral code was entered at login it is applied AFTER a
     * successful claim via apply_referral {p_code}; its ok/reason is
     * returned in [ClaimLoginOutcome.referralMessage] for display and
     * never blocks the login itself.
     */
    suspend fun claimIdentity(
        name: String,
        mobile: String,
        city: String,
        referralCode: String? = null
    ): Result<ClaimLoginOutcome> {
        return try {
            require(name.trim().length >= 2) { "Please enter your name" }
            require(normalizeIndianMobile(mobile) != null) {
                "Please enter a valid 10-digit mobile number"
            }
            require(city.trim().length >= 2) { "Please enter your city" }
            val claim = bridge.claimMobileIdentity(mobile, name, city).getOrThrow()
            var referralMessage: String? = null
            val cleanRef = referralCode?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
            if (cleanRef != null) {
                referralMessage = if (cleanRef.equals(claim.account.referralCode, ignoreCase = true)) {
                    "You cannot apply your own referral code."
                } else {
                    bridge.applyReferral(cleanRef).fold(
                        onSuccess = { it.userMessage },
                        onFailure = { err ->
                            err.localizedMessage
                                ?: "Could not apply referral code. You can retry from Refer & Earn."
                        }
                    )
                }
            }
            Result.success(
                ClaimLoginOutcome(
                    account = claim.account,
                    identity = claim.identity,
                    sessionUid = claim.sessionUid,
                    referralMessage = referralMessage
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.WRITE, "rpc/claim_mobile_identity")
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
        // Local truth first: enforcement uses this config immediately and
        // keeps using it until the server confirms the save.
        lastKnownLocationFilter = config
        pendingLocationFilter = config
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            bridge.upsertLocationFilterRow(locationFilterPayload(uid, config))
            pendingLocationFilter = null
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // pendingLocationFilter stays set: observeLocationFilter
            // retries the save and keeps emitting the local config, so
            // the failure is visible (caller banner) and never silently
            // reverts on the next poll.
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

    /**
     * Profile screen Save (v5): goes through claim_mobile_identity, the
     * same identity path as login. Editing name/city re-claims the same
     * number; changing the number claims that number's identity (its
     * plan/history restore, session may switch uid — the caller must
     * adopt [ClaimLoginOutcome.sessionUid]). Failure is returned to the
     * Profile screen, which shows it inline and keeps entered values
     * for retry — never a transient banner only.
     */
    suspend fun updateProfile(
        name: String,
        mobile: String,
        city: String
    ): Result<ClaimLoginOutcome> = claimIdentity(name, mobile, city)

    /**
     * Refer & Earn apply (v5): apply_referral {p_code} only, ok/reason
     * surfaced verbatim to the driver. No direct referred_by_code patch
     * and no direct referrals insert fallback.
     */
    suspend fun applyFriendReferralCode(
        currentCode: String,
        friendCode: String
    ): Result<ReferralApplyResult> {
        return try {
            val normalized = friendCode.trim().uppercase(Locale.US)
            require(normalized.length in 4..24) { "Referral code must be 4-24 characters" }
            require(!normalized.equals(currentCode, ignoreCase = true)) {
                "You cannot apply your own referral code"
            }
            val result = bridge.applyReferral(normalized).getOrThrow()
            if (result.ok) {
                Result.success(result)
            } else {
                Result.failure(IllegalStateException(result.userMessage))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSupabaseError(e, OperationType.UPDATE, "rpc/apply_referral")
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

    companion object {
        /** Re-fetch interval for the polling flows (plan activation, etc.). */
        const val POLL_INTERVAL_MS = 30_000L
    }
}
