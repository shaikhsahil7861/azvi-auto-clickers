package com.example.service

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.domain.RidePlatform

/**
 * Brings a ride app to the foreground after the driver taps CONFIRM on
 * the Azvi alert, so the driver can tap Accept himself.
 *
 * This ONLY launches the app (its normal launcher intent). Azvi never
 * taps Accept or any other button inside Rapido/Ola/Uber or any ride
 * app — the final tap is always the driver's own.
 */
object RideAppLauncher {

    private const val TAG = "AzviRideAppLauncher"

    /**
     * Launches the first installed package for [platform] (driver app
     * first, see RidePlatform.packageNames). Returns true when an app
     * was brought to the foreground; false when none is installed (the
     * driver is usually already in the ride app, so the alert simply
     * disappears and he taps Accept there).
     */
    fun launchRideApp(context: Context, platform: RidePlatform): Boolean {
        for (pkg in platform.packageNames) {
            val launchIntent = runCatching {
                context.packageManager.getLaunchIntentForPackage(pkg)
            }.getOrNull() ?: continue
            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            val launched = runCatching { context.startActivity(launchIntent) }.isSuccess
            if (launched) return true
            Log.w(TAG, "Could not launch $pkg for ${platform.displayName}")
        }
        return false
    }
}
