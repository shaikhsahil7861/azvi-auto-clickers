package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class SupabaseSyncOutcome(
    val synced: Boolean,
    val message: String,
    val referralCode: String? = null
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
            throw IllegalStateException("Supabase $what failed (HTTP ${result.code}): ${result.bodyText.take(300)}")
        }
    }

    // ------------------------------------------------------------------
    // public.users — profile create / read / update (id = auth uid)
    // ------------------------------------------------------------------

    suspend fun fetchUserRow(authUid: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        val result = restGet("users?id=eq.$authUid&select=*")
        if (result != null && result.code !in 200..299) {
            Log.w("SupabaseBridge", "fetchUserRow HTTP ${result.code}: ${result.bodyText.take(200)}")
            return@withContext null
        }
        firstRow(result)
    }

    suspend fun upsertUserRow(payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        // Plain insert: the repository only calls this when the row does not
        // exist yet, so no merge-duplicates behaviour is needed (and the
        // column-level update grant deliberately excludes the plan columns).
        val result = restPost("users", payload, prefer = "return=representation")
        checkOk(result, "save profile")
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

    suspend fun insertReferralRow(payload: Map<String, Any?>) = withContext(Dispatchers.IO) {
        val result = restPost("referrals", payload, prefer = "resolution=merge-duplicates")
        checkOk(result, "record referral")
    }

    // ------------------------------------------------------------------
    // public.location_filters — one row per user (user_id is the key)
    // ------------------------------------------------------------------

    suspend fun fetchLocationFilterRow(authUid: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        val result = restGet("location_filters?user_id=eq.$authUid&select=*")
        if (result != null && result.code !in 200..299) {
            Log.w("SupabaseBridge", "fetchLocationFilterRow HTTP ${result.code}: ${result.bodyText.take(200)}")
            return@withContext null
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
    // RPC pipeline (kept from v1.5.5, now with a real JWT). Order:
    // 1) app_hello  2) set_profile  3) apply_referral
    // Falls back to direct PostgREST upserts on HTTP 404 / PGRST202.
    // ------------------------------------------------------------------

    suspend fun syncSignedInDriver(
        authUid: String,
        email: String,
        mobile: String?,
        deviceId: String,
        referralCodeToApply: String?,
        name: String = "",
        city: String = ""
    ): SupabaseSyncOutcome = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext SupabaseSyncOutcome(
                synced = false,
                message = "Supabase endpoint not configured in build (SUPABASE_URL / SUPABASE_ANON_KEY missing)."
            )
        }
        val accessToken = currentAccessToken()
            ?: return@withContext SupabaseSyncOutcome(
                synced = false,
                message = "Not signed in to Supabase — please sign in again."
            )

        try {
            // 1. app_hello
            val helloBody = mapOf(
                "p_uid" to authUid,
                "p_email" to email,
                "p_device_id" to deviceId
            )
            val helloResp = callRpc(accessToken, "app_hello", helloBody)
            var referralCode: String? = null
            if (helloResp.isMissingRpc) {
                upsertUserRow(
                    userUpsertPayload(authUid, deriveShortId(authUid), name, mobile, city, email, referralCodeToApply)
                )
            } else {
                referralCode = (helloResp.bodyJson as? Map<String, Any?>)
                    ?.get("ref_code")?.toString()?.takeIf { it.isNotBlank() }
            }

            // 2. set_profile
            if (!mobile.isNullOrBlank()) {
                val profileBody = mapOf("p_uid" to authUid, "p_mobile" to mobile)
                val profileResp = callRpc(accessToken, "set_profile", profileBody)
                if (profileResp.isMissingRpc) {
                    patchUserRow(authUid, mapOf("mobile" to mobile))
                }
            }

            // 3. apply_referral (only when entered)
            if (!referralCodeToApply.isNullOrBlank()) {
                val refBody = mapOf(
                    "p_uid" to authUid,
                    "p_referral_code" to referralCodeToApply.trim().uppercase()
                )
                val refResp = callRpc(accessToken, "apply_referral", refBody)
                if (refResp.isMissingRpc) {
                    insertReferralRow(
                        referralInsertPayload(authUid, referralCodeToApply.trim().uppercase(), "Joined with friend code")
                    )
                }
            }

            SupabaseSyncOutcome(
                synced = true,
                message = "Supabase profile synced",
                referralCode = referralCode
            )
        } catch (e: Exception) {
            Log.w("SupabaseBridge", "Supabase sync skipped/failed: ${e.message}")
            SupabaseSyncOutcome(synced = false, message = e.message ?: "Supabase sync unavailable")
        }
    }

    private data class RpcResponse(
        val code: Int,
        val bodyText: String,
        val isMissingRpc: Boolean,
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
            val missing = response.code == 404 || body.contains("PGRST202")
            val json = runCatching { JsonLite.parse(body) }.getOrNull()
            return RpcResponse(response.code, body, missing, json)
        }
    }
}
