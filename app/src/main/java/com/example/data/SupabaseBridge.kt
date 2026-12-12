package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class SupabaseSyncOutcome(
    val synced: Boolean,
    val message: String,
    val referralCode: String? = null
)

/**
 * Coordinates with the Supabase PostgREST RPC pipeline in the exact required order:
 * 1) app_hello (creates/returns public.users row keyed by auth.uid(), with ref_code)
 * 2) set_profile (saves mobile number)
 * 3) apply_referral (records friend's referral code when provided)
 * Falls back to direct inserts into public.users and public.referrals on HTTP 404 / PGRST202.
 */
class SupabaseBridge(
    private val supabaseUrl: String = "",
    private val supabaseAnonKey: String = "",
    private val client: OkHttpClient = OkHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()

    suspend fun syncSignedInDriver(
        accessToken: String,
        authUid: String,
        email: String,
        mobile: String?,
        deviceId: String,
        referralCodeToApply: String?
    ): SupabaseSyncOutcome = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext SupabaseSyncOutcome(
                synced = false,
                message = "Supabase endpoint not configured in build; synced via Firebase."
            )
        }

        try {
            // 1. app_hello
            val helloBody = JSONObject().apply {
                put("p_uid", authUid)
                put("p_email", email)
                put("p_device_id", deviceId)
            }
            val helloResp = callRpc(accessToken, "app_hello", helloBody)
            if (helloResp.isMissingRpc) {
                insertDirectUser(accessToken, authUid, email, mobile)
            }

            // 2. set_profile
            if (!mobile.isNullOrBlank()) {
                val profileBody = JSONObject().apply {
                    put("p_uid", authUid)
                    put("p_mobile", mobile)
                }
                val profileResp = callRpc(accessToken, "set_profile", profileBody)
                if (profileResp.isMissingRpc) {
                    patchDirectUserMobile(accessToken, authUid, mobile)
                }
            }

            // 3. apply_referral (only when entered)
            if (!referralCodeToApply.isNullOrBlank()) {
                val refBody = JSONObject().apply {
                    put("p_uid", authUid)
                    put("p_referral_code", referralCodeToApply.trim().uppercase())
                }
                val refResp = callRpc(accessToken, "apply_referral", refBody)
                if (refResp.isMissingRpc) {
                    insertDirectReferral(accessToken, authUid, referralCodeToApply.trim().uppercase())
                }
            }

            SupabaseSyncOutcome(
                synced = true,
                message = "Supabase profile synced",
                referralCode = helloResp.bodyJson?.optString("ref_code")?.takeIf { it.isNotBlank() }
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
        val bodyJson: JSONObject?
    )

    private fun callRpc(accessToken: String, rpcName: String, payload: JSONObject): RpcResponse {
        val base = supabaseUrl.trimEnd('/')
        val request = Request.Builder()
            .url("$base/rest/v1/rpc/$rpcName")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val missing = response.code == 404 || body.contains("PGRST202")
            val json = runCatching { JSONObject(body) }.getOrNull()
            return RpcResponse(response.code, body, missing, json)
        }
    }

    private fun insertDirectUser(accessToken: String, authUid: String, email: String, mobile: String?) {
        val base = supabaseUrl.trimEnd('/')
        val payload = JSONObject().apply {
            put("id", authUid)
            put("email", email)
            if (!mobile.isNullOrBlank()) put("mobile", mobile)
        }
        val request = Request.Builder()
            .url("$base/rest/v1/users")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Prefer", "resolution=merge-duplicates")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().close()
    }

    private fun patchDirectUserMobile(accessToken: String, authUid: String, mobile: String) {
        val base = supabaseUrl.trimEnd('/')
        val payload = JSONObject().apply { put("mobile", mobile) }
        val request = Request.Builder()
            .url("$base/rest/v1/users?id=eq.$authUid")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .patch(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().close()
    }

    private fun insertDirectReferral(accessToken: String, authUid: String, code: String) {
        val base = supabaseUrl.trimEnd('/')
        val payload = JSONObject().apply {
            put("referred_user_id", authUid)
            put("referral_code", code)
        }
        val request = Request.Builder()
            .url("$base/rest/v1/referrals")
            .addHeader("apikey", supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().close()
    }
}
