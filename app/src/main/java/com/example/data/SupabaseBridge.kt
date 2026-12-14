package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * A PostgREST/Auth HTTP failure, kept distinct from "row absent" so
 * callers never mistake a server/network error for an empty result
 * (v5: that confusion caused misleading blank-profile inserts).
 */
class SupabaseHttpException(
    val httpCode: Int,
    val responseBody: String,
    what: String
) : IllegalStateException("Supabase $what failed (HTTP $httpCode): ${responseBody.take(300)}")

/** Successful claim_mobile_identity: canonical account + session uid. */
data class ClaimOutcome(
    val account: UserAccountDoc,
    val identity: ClaimIdentityInfo,
    val sessionUid: String
)

private data class RestResult(
    val code: Int,
    val bodyText: String,
    val json: Any?
)

/**
 * Single gateway to Supabase (v1.5.7): GoTrue auth + PostgREST tables.
 * No Firebase, no supabase-kt SDK — plain OkHttp, same as the v1.5.5 bridge.
 *
 * Session handling: the bridge owns a [SupabaseAuthClient] + session store.
 * Every PostgREST call sends the user's JWT as `Authorization: Bearer
 * <access_token>` (this is what closes the old gap where the RPCs were
 * called with an empty token). An expired token is refreshed once and the
 * call retried; a 401 after refresh means the session is gone and the
 * caller must sign in again.
 *
 * There are NO realtime listeners in this build. Plan activation and other
 * server-side changes reach the app by short polling (see AzviRepository:
 * re-fetch on Home resume + every 30 s while the account is observed).
 */
class SupabaseBridge(
    private val supabaseUrl: String = "",
    private val supabaseAnonKey: String = "",
    private val client: OkHttpClient = OkHttpClient(),
    private val sessionStore: SupabaseSessionStore? = null
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val authClient = SupabaseAuthClient(supabaseUrl, supabaseAnonKey, client)

    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()

    /** Current signed-in uid (auth.uid()), or null when signed out. */
    fun currentUid(): String? = sessionStore?.load()?.userId

    /** Current valid access token, refreshing the stored session if needed. */
    suspend fun currentAccessToken(): String? {
        val session = ensureSession().getOrNull() ?: return null
        return session.accessToken
    }

    /**
     * Returns a usable session: stored + still valid, else refreshed, else a
     * fresh anonymous sign-in. Returns failure when Supabase is not
     * configured or the network/auth call fails.
     */
    suspend fun ensureSession(): Result<SupabaseSession> {
        val store = sessionStore
            ?: return Result.failure(IllegalStateException("No Supabase session store configured."))
        val now = System.currentTimeMillis() / 1000
        val stored = store.load()
        if (stored != null && !isSessionExpired(stored, now)) {
            return Result.success(stored)
        }
        if (stored != null && stored.refreshToken.isNotBlank()) {
            val refreshed = authClient.refreshSession(stored)
            if (refreshed.isSuccess) {
                val session = refreshed.getOrThrow()
                store.save(session)
                return Result.success(session)
            }
            Log.w("SupabaseBridge", "Refresh failed, falling back to fresh anonymous sign-in")
        }
        val fresh = authClient.signInAnonymously()
        if (fresh.isSuccess) store.save(fresh.getOrThrow())
        return fresh
    }

    // ------------------------------------------------------------------
    // Low-level PostgREST helpers (all on Dispatchers.IO)
    // ------------------------------------------------------------------

    private fun baseUrl(): String = supabaseUrl.trimEnd('/')

    private fun restRequest(
        accessToken: String,
        method: String,
        pathAndQuery: String,
        bodyJson: String?,
        prefer: String? = null
    ): Request {
        val builder = Request.Builder()
            .url("${baseUrl()}/rest/v1/$pathAndQuery")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
        if (prefer != null) builder.addHeader("Prefer", prefer)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post((bodyJson ?: "{}").toRequestBody(jsonMediaType))
            "PATCH" -> builder.patch((bodyJson ?: "{}").toRequestBody(jsonMediaType))
            "DELETE" -> builder.delete()
            else -> error("Unsupported method $method")
        }
        return builder.build()
    }

    private fun execute(request: Request): RestResult {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val json = runCatching { JsonLite.parse(body) }.getOrNull()
            return RestResult(response.code, body, json)
        }
    }

    /**
     * Runs [block] with a valid access token; on HTTP 401 refreshes the
     * session once and retries. Returns null when there is no session.
     */
    private suspend fun <T> withAuth(block: (String) -> T): T? {
        val first = ensureSession().getOrNull() ?: return null
        val result = block(first.accessToken)
        if (result is RestResult && result.code == 401 && first.refreshToken.isNotBlank()) {
            val refreshed = authClient.refreshSession(first).getOrNull()
            if (refreshed != null) {
                sessionStore?.save(refreshed)
                return block(refreshed.accessToken)
            }
        }
        return result
    }

    private suspend fun restGet(pathAndQuery: String): RestResult? =
        withAuth { token -> execute(restRequest(token, "GET", pathAndQuery, null)) }

    private suspend fun restPost(pathAndQuery: String, payload: Map<String, Any?>, prefer: String? = null): RestResult? =
        withAuth { token -> execute(restRequest(token, "POST", pathAndQuery, JsonLite.encode(payload), prefer)) }

    private suspend fun restPatch(pathAndQuery: String, payload: Map<String, Any?>): RestResult? =
        withAuth { token -> execute(restRequest(token, "PATCH", pathAndQuery, JsonLite.encode(payload))) }

    @Suppress("UNCHECKED_CAST")
    private fun firstRow(result: RestResult?): Map<String, Any?>? {
        val rows = result?.json as? List<*> ?: return null
        return rows.firstOrNull() as? Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    private fun allRows(result: RestResult?): List<Map<String, Any?>> {
        val rows = result?.json as? List<*> ?: return emptyList()
        return rows.mapNotNull { it as? Map<String, Any?> }
    }

    private fun checkOk(result: RestResult?, what: String) {
        if (result == null) throw IllegalStateException("No Supabase session — sign in again to $what.")
        if (result.code !in 200..299) {
            throw SupabaseHttpException(result.code, result.bodyText, what)
        }
    }

    /**
     * Signs the current session out (best-effort server-side, local
     * always) and starts a fresh anonymous session. Used when the
     * stored session is bound to a different mobile number than the one
     * being claimed, and when a refresh failure orphans the old uid —
     * re-claiming the stored number on the fresh session restores the
     * same identity instead of creating a blank profile.
     */
    suspend fun signOutAndFreshAnonymousSession(): Result<SupabaseSession> {
        val store = sessionStore
            ?: return Result.failure(IllegalStateException("No Supabase session store configured."))
        val old = store.load()
        store.clear()
        if (old != null) authClient.signOut(old.accessToken)
        val fresh = authClient.signInAnonymously()
        if (fresh.isSuccess) store.save(fresh.getOrThrow())
        return fresh
    }

    // ------------------------------------------------------------------
    // Number-based permanent identity (v5): claim_mobile_identity is the
    // ONLY profile write path at login. See SupabaseModels for contract.
    // ------------------------------------------------------------------

    /**
     * Anonymous sign-in (or reuse/refresh the stored session) ->
     * claim_mobile_identity(mobile, name, city). On
     * session_bound_to_other_number: sign out, fresh anonymous sign-in,
     * retry the claim exactly once. invalid_mobile and other failures
     * are returned as Result.failure with a driver-facing message; the
     * caller stays on the login screen with entered values kept.
     */
    suspend fun claimMobileIdentity(
        mobile: String,
        name: String,
        city: String
    ): Result<ClaimOutcome> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Supabase endpoint not configured in build (SUPABASE_URL / SUPABASE_ANON_KEY missing)."
                )
            )
        }
        val normalized = normalizeIndianMobile(mobile)
            ?: return@withContext Result.failure(
                IllegalArgumentException(claimFailureMessage("invalid_mobile"))
            )
        try {
            var session = ensureSession().getOrThrow()
            var parsed = callClaimRpc(session.accessToken, normalized, name, city)
            if (parsed is ClaimParseResult.Failure &&
                parsed.reason == "session_bound_to_other_number"
            ) {
                Log.w("SupabaseBridge", "Session bound to another number; fresh session + one claim retry")
                session = signOutAndFreshAnonymousSession().getOrThrow()
                parsed = callClaimRpc(session.accessToken, normalized, name, city)
            }
            when (parsed) {
                is ClaimParseResult.Success -> Result.success(
                    ClaimOutcome(
                        account = parsed.account,
                        identity = parsed.identity,
                        sessionUid = session.userId
                    )
                )
                is ClaimParseResult.Failure -> Result.failure(
                    IllegalStateException(claimFailureMessage(parsed.reason))
                )
                is ClaimParseResult.Malformed -> Result.failure(
                    IllegalStateException("Could not save your profile: ${parsed.message} Please try again.")
                )
            }
        } catch (e: Exception) {
            Log.w("SupabaseBridge", "claim_mobile_identity failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun callClaimRpc(
        accessToken: String,
        mobile: String,
        name: String,
        city: String
    ): ClaimParseResult {
        val response = callRpc(
            accessToken,
            "claim_mobile_identity",
            claimMobileIdentityPayload(mobile, name, city)
        )
        val parsed = parseClaimMobileIdentityResponse(response.bodyJson)
        // {ok:false, reason:...} is a contract answer, not a transport
        // error, whatever HTTP status carried it.
        if (parsed is ClaimParseResult.Failure) return parsed
        if (response.code !in 200..299) {
            throw SupabaseHttpException(response.code, response.bodyText, "claim_mobile_identity")
        }
        return parsed
    }

    /**
     * apply_referral with the real signature: body {p_code} only; the
     * server resolves the caller from auth.uid(). No direct referrals
     * insert fallback. ok/reason is surfaced to the driver.
     */
    suspend fun applyReferral(code: String): Result<ReferralApplyResult> =
        withContext(Dispatchers.IO) {
            try {
                val session = ensureSession().getOrThrow()
                val response = callRpc(session.accessToken, "apply_referral", applyReferralPayload(code))
                val parsed = parseApplyReferralResponse(response.bodyJson)
                if (response.code !in 200..299 && parsed.reason == null) {
                    throw SupabaseHttpException(response.code, response.bodyText, "apply_referral")
                }
                Result.success(parsed)
            } catch (e: Exception) {
                Log.w("SupabaseBridge", "apply_referral failed: ${e.message}")
                Result.failure(e)
            }
        }

    // ------------------------------------------------------------------
    // public.users — read / counter+monitoring patch (id = auth uid).
    // Profile writes go through claim_mobile_identity above, never a
    // direct INSERT/PATCH of name/mobile/city.
    // ------------------------------------------------------------------

    /**
     * Returns the users row, or null ONLY when the server confirms no
     * row exists (HTTP 200, empty array). HTTP/network/session errors
     * throw, distinctly from row-absent (v5 fix).
     */
    suspend fun fetchUserRow(authUid: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        val result = restGet("users?id=eq.$authUid&select=*")
            ?: throw IllegalStateException("No Supabase session — sign in again to load your profile.")
        if (result.code !in 200..299) {
            throw SupabaseHttpException(result.code, result.bodyText, "fetch profile")
        }
        firstRow(result)
    }

    suspend fun patchUserRow(authUid: String, payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val result = restPatch("users?id=eq.$authUid", payload)
        checkOk(result, "update profile")
    }

    // ------------------------------------------------------------------
    // public.rides — confirmed accepted rides only
    // ------------------------------------------------------------------

    suspend fun fetchRideRows(authUid: String, limit: Int = 200): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        val result = restGet("rides?user_id=eq.$authUid&order=created_at.desc&limit=$limit")
        if (result != null && result.code !in 200..299) {
            Log.w("SupabaseBridge", "fetchRideRows HTTP ${result.code}: ${result.bodyText.take(200)}")
            return@withContext emptyList()
        }
        allRows(result)
    }

    suspend fun rideExists(authUid: String, offerId: String): Boolean = withContext(Dispatchers.IO) {
        val encoded = offerId.replace(" ", "%20")
        val result = restGet("rides?user_id=eq.$authUid&offer_id=eq.$encoded&select=id&limit=1")
        firstRow(result) != null
    }

    suspend fun insertRideRow(payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val result = restPost("rides", payload)
        checkOk(result, "record accepted ride")
    }

    // ------------------------------------------------------------------
    // public.referrals — Refer & Earn (3 free rides each side, on verify)
    // ------------------------------------------------------------------

    suspend fun fetchReferralRows(authUid: String): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        val result = restGet("referrals?referred_user=eq.$authUid&order=created_at.desc")
        if (result != null && result.code !in 200..299) {
            Log.w("SupabaseBridge", "fetchReferralRows HTTP ${result.code}: ${result.bodyText.take(200)}")
            return@withContext emptyList()
        }
        allRows(result)
    }

    // ------------------------------------------------------------------
    // public.location_filters — one row per user (user_id is the key)
    // ------------------------------------------------------------------

    /**
     * Null ONLY when the server confirms no location-filter row exists.
     * HTTP/session errors throw so the repository keeps the last-known
     * config instead of silently falling back to a disabled default.
     */
    suspend fun fetchLocationFilterRow(authUid: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        val result = restGet("location_filters?user_id=eq.$authUid&select=*")
            ?: throw IllegalStateException("No Supabase session — sign in again to load location filter.")
        if (result.code !in 200..299) {
            throw SupabaseHttpException(result.code, result.bodyText, "fetch location filter")
        }
        firstRow(result)
    }

    suspend fun upsertLocationFilterRow(payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val result = restPost("location_filters", payload, prefer = "resolution=merge-duplicates,return=representation")
        checkOk(result, "save location filter")
    }

    // ------------------------------------------------------------------
    // public.payments — manual UTR records (status starts "pending";
    // activation is done by the backend after verification)
    // ------------------------------------------------------------------

    suspend fun insertPaymentRow(payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val result = restPost("payments", payload)
        checkOk(result, "submit payment")
    }

    suspend fun fetchPaymentRows(authUid: String, limit: Int = 50): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        val result = restGet("payments?user_id=eq.$authUid&order=created_at.desc&limit=$limit")
        if (result != null && result.code !in 200..299) {
            Log.w("SupabaseBridge", "fetchPaymentRows HTTP ${result.code}: ${result.bodyText.take(200)}")
            return@withContext emptyList()
        }
        allRows(result)
    }

    // ------------------------------------------------------------------
    // RPC transport (claim_mobile_identity / apply_referral above).
    // ------------------------------------------------------------------

    private data class RpcResponse(
        val code: Int,
        val bodyText: String,
        val bodyJson: Any?
    )

    private fun callRpc(accessToken: String, rpcName: String, payload: Map<String, Any?>): RpcResponse {
        val request = Request.Builder()
            .url("${baseUrl()}/rest/v1/rpc/$rpcName")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .post(JsonLite.encode(payload).toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val json = runCatching { JsonLite.parse(body) }.getOrNull()
            return RpcResponse(response.code, body, json)
        }
    }
}
