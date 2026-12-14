package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Login is Name + Mobile Number + City (no Google sign-in since v1.5.6,
// no email, no password, no OTP).
// v1.5.7: the driver is signed in ANONYMOUSLY WITH SUPABASE
// (POST /auth/v1/signup, empty body — see SupabaseAuth.kt).
// v5: identity is the MOBILE NUMBER, not the anonymous uid. Login and
// every app start run claim_mobile_identity (SupabaseBridge /
// AzviRepository.claimIdentity), which binds the current anonymous
// session to the canonical users row for that number and restores
// profile/plan/counters/history — reinstall included. Name/mobile/city
// persist in DataStore; the session tokens live in private
// SharedPreferences.
// Anonymous sign-ins must be ENABLED in the Supabase dashboard
// (Authentication -> Sign In / Providers); otherwise sign-in fails with
// error code `anonymous_provider_disabled`.
// ---------------------------------------------------------------------------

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
