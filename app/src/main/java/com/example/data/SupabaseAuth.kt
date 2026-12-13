package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// ---------------------------------------------------------------------------
// Supabase Auth (GoTrue) over plain HTTP — v1.5.7 replaces Firebase anonymous
// sign-in with this. Verified against Supabase docs (13 Dec 2026):
//   * Anonymous sign-in = POST {url}/auth/v1/signup with an EMPTY JSON body
//     ("{}") and the anon key in the `apikey` header. It only works when
//     "Anonymous sign-ins" is ENABLED in the Supabase dashboard
//     (Authentication -> Sign In / Providers); otherwise GoTrue answers
//     HTTP 422 with error code `anonymous_provider_disabled`.
//   * The response is a session: { access_token, refresh_token,
//     expires_in, user: { id, is_anonymous: true, ... } }.
//     The user id IS auth.uid() and becomes the app's user id (public.users.id).
//   * Refresh = POST {url}/auth/v1/token?grant_type=refresh_token with
//     { "refresh_token": "<refresh_token>" }.
// Anonymous users get the PostgREST `authenticated` role, so the existing
// RPCs/policies granted to `authenticated` keep working.
// ---------------------------------------------------------------------------

data class SupabaseSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val isAnonymous: Boolean = true
)

/** Pure helpers — no Android, no network — covered by unit tests. */

fun buildAnonymousSignupBody(): String = "{}"

fun buildRefreshBody(refreshToken: String): String =
    JsonLite.encode(mapOf("refresh_token" to refreshToken))

fun parseSessionJson(jsonText: String, nowEpochSeconds: Long = System.currentTimeMillis() / 1000): SupabaseSession? {
    val root = runCatching { JsonLite.parseObject(jsonText) }.getOrNull() ?: return null
    val accessToken = (root["access_token"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val refreshToken = (root["refresh_token"] as? String).orEmpty()
    @Suppress("UNCHECKED_CAST")
    val user = root["user"] as? Map<String, Any?> ?: return null
    val userId = (user["id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val expiresIn = asLong(root["expires_in"])
    return SupabaseSession(
        userId = userId,
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtEpochSeconds = nowEpochSeconds + expiresIn,
        isAnonymous = asBool(user["is_anonymous"])
    )
}

fun isSessionExpired(session: SupabaseSession, nowEpochSeconds: Long, leewaySeconds: Long = 60): Boolean =
    session.accessToken.isBlank() || nowEpochSeconds >= session.expiresAtEpochSeconds - leewaySeconds

/** Minimal session persistence. Tokens are stored in private SharedPreferences. */
interface SupabaseSessionStore {
    fun load(): SupabaseSession?
    fun save(session: SupabaseSession)
    fun clear()
}

class SharedPreferencesSessionStore(context: Context) : SupabaseSessionStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): SupabaseSession? {
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        val accessToken = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null).orEmpty()
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (userId.isBlank() || accessToken.isBlank() || expiresAt == 0L) return null
        return SupabaseSession(
            userId = userId,
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSeconds = expiresAt,
            isAnonymous = prefs.getBoolean(KEY_IS_ANONYMOUS, true)
        )
    }

    override fun save(session: SupabaseSession) {
        prefs.edit()
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_ACCESS_TOKEN, session.accessToken)
            .putString(KEY_REFRESH_TOKEN, session.refreshToken)
            .putLong(KEY_EXPIRES_AT, session.expiresAtEpochSeconds)
            .putBoolean(KEY_IS_ANONYMOUS, session.isAnonymous)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "supabase_auth"
        const val KEY_USER_ID = "user_id"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_IS_ANONYMOUS = "is_anonymous"
    }
}

class SupabaseAuthClient(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String,
    private val client: OkHttpClient = OkHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()

    /** Anonymous sign-in: POST /auth/v1/signup with an empty JSON body. */
    suspend fun signInAnonymously(): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Supabase is not configured in this build (SUPABASE_URL / SUPABASE_ANON_KEY missing).")
            )
        }
        try {
            val request = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/auth/v1/signup")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Authorization", "Bearer $supabaseAnonKey")
                .addHeader("Content-Type", "application/json")
                .post(buildAnonymousSignupBody().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(anonymousErrorMessage(response.code, body))
                    )
                }
                val session = parseSessionJson(body)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Supabase sign-in returned an unreadable session.")
                    )
                Result.success(session)
            }
        } catch (e: Exception) {
            Log.w("SupabaseAuth", "Anonymous sign-in failed", e)
            Result.failure(e)
        }
    }

    /** POST /auth/v1/token?grant_type=refresh_token */
    suspend fun refreshSession(session: SupabaseSession): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        if (!isConfigured || session.refreshToken.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Cannot refresh Supabase session (no refresh token).")
            )
        }
        try {
            val request = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=refresh_token")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Authorization", "Bearer $supabaseAnonKey")
                .addHeader("Content-Type", "application/json")
                .post(buildRefreshBody(session.refreshToken).toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Supabase session refresh failed (HTTP ${response.code}). Please sign in again.")
                    )
                }
                val refreshed = parseSessionJson(body)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Supabase refresh returned an unreadable session.")
                    )
                Result.success(refreshed)
            }
        } catch (e: Exception) {
            Log.w("SupabaseAuth", "Session refresh failed", e)
            Result.failure(e)
        }
    }

    /** Best-effort server-side sign-out; local tokens are cleared by the caller regardless. */
    suspend fun signOut(accessToken: String) = withContext(Dispatchers.IO) {
        if (!isConfigured || accessToken.isBlank()) return@withContext
        try {
            val request = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/auth/v1/logout")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Authorization", "Bearer $accessToken")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().close()
        } catch (e: Exception) {
            Log.w("SupabaseAuth", "Server sign-out failed (local session still cleared): ${e.message}")
        }
    }

    companion object {
        /**
         * Maps GoTrue error bodies to a message the driver can act on.
         * Pure function — unit-tested.
         */
        fun anonymousErrorMessage(httpCode: Int, body: String): String {
            if (httpCode == 422 && body.contains("anonymous_provider_disabled")) {
                return "Anonymous sign-ins are disabled in the Supabase dashboard. " +
                    "Enable Authentication -> Sign In / Providers -> Anonymous sign-ins, then try again."
            }
            val parsed = runCatching { JsonLite.parseObject(body) }.getOrNull()
            val msg = (parsed?.get("msg") as? String)
                ?: (parsed?.get("message") as? String)
                ?: (parsed?.get("error_description") as? String)
            return if (!msg.isNullOrBlank()) "Supabase sign-in failed: $msg"
            else "Supabase sign-in failed (HTTP $httpCode). Please try again."
        }
    }
}
