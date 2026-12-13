package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Login is Name + Mobile Number + City (no Google sign-in since v1.5.6,
// no email, no password, no OTP).
// v1.5.7: the driver is signed in ANONYMOUSLY WITH SUPABASE
// (POST /auth/v1/signup, empty body — see SupabaseAuth.kt). The Supabase
// auth uid becomes the app's user id; the profile (name, mobile, city) is
// saved to public.users by AzviRepository.ensureUserAccount. The session
// (access + refresh token) is stored in private SharedPreferences so a
// returning driver goes straight to Home.
// Anonymous sign-ins must be ENABLED in the Supabase dashboard
// (Authentication -> Sign In / Providers); otherwise sign-in fails with
// error code `anonymous_provider_disabled`.
// ---------------------------------------------------------------------------

fun ensureAnonymousSignIn(
    context: Context,
    sessionStore: SupabaseSessionStore,
    authClient: SupabaseAuthClient,
    onAuthSuccess: (String) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    scope.launch {
        try {
            val now = System.currentTimeMillis() / 1000
            val stored = sessionStore.load()
            if (stored != null && !isSessionExpired(stored, now)) {
                onAuthSuccess(stored.userId)
                return@launch
            }
            if (stored != null && stored.refreshToken.isNotBlank()) {
                val refreshed = authClient.refreshSession(stored)
                if (refreshed.isSuccess) {
                    val session = refreshed.getOrThrow()
                    sessionStore.save(session)
                    onAuthSuccess(session.userId)
                    return@launch
                }
                Log.w("Auth", "Supabase refresh failed; signing in anonymously again")
            }
            val fresh = authClient.signInAnonymously()
            if (fresh.isSuccess) {
                val session = fresh.getOrThrow()
                sessionStore.save(session)
                onAuthSuccess(session.userId)
            } else {
                throw fresh.exceptionOrNull()
                    ?: IllegalStateException("Sign-in could not be completed. Please try again.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Anonymous sign-in failed", e)
            onAuthError(e.localizedMessage ?: "Sign-in could not be completed. Please try again.")
        }
    }
}

fun signOutUser(
    context: Context,
    sessionStore: SupabaseSessionStore,
    authClient: SupabaseAuthClient,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        try {
            val stored = sessionStore.load()
            if (stored != null) {
                authClient.signOut(stored.accessToken)
            }
        } catch (e: Exception) {
            Log.w("Auth", "Supabase sign-out failed: ${e.message}")
        } finally {
            sessionStore.clear()
            onSignOutComplete()
        }
    }
}
