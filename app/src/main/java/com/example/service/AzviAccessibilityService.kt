package com.example.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.DebugOfferLogEntry
import com.example.domain.ParsedRideOffer
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.isAcceptedTripScreen
import com.example.domain.shouldAnalyzeScreen
import com.example.domain.shouldExpireFromScreen

/**
 * ALERT + DRIVER CONFIRM MODE — read-only AccessibilityService.
 *
 * Reads visible offer cards on supported ride platforms, evaluates the
 * driver's rules on the effective fare, and raises the full-screen
 * alert instantly when the rules pass (rule-failing offers stay silent).
 *
 * Azvi NEVER taps Accept or any button inside Rapido/Ola/Uber or any
 * ride app: there is no click, gesture or node-action code in this
 * service at all. The driver taps CONFIRM on the Azvi alert, Azvi only
 * brings the ride app to the foreground, and the driver taps Accept
 * himself. Afterwards this service watches (read-only) for the ride
 * app's accepted-trip screen; only then is the ride recorded to
 * History and counted.
 */
class AzviAccessibilityService : AccessibilityService() {

    private var lastAnalyzedSignature: String = ""
    private var lastAnalyzedAtMs: Long = 0L

    // Screen-expiry tracking for the pending alert.
    private var screenMissCount: Int = 0
    private var firstScreenMissAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        RideControlCoordinator.updateAccessibilityConnected(true)
    }

    override fun onDestroy() {
        RideControlCoordinator.updateAccessibilityConnected(false)
        super.onDestroy()
    }

    override fun onInterrupt() {
        Log.w(TAG, "AzviAccessibilityService interrupted")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!RideControlCoordinator.monitoringRunning.value) return

        val pkg = event.packageName?.toString().orEmpty()
        val platform = RidePlatform.fromPackageName(pkg) ?: return
        val filter = RideControlCoordinator.currentRideFilter
        if (platform !in filter.enabledPlatforms) return

        val root = rootInActiveWindow ?: return
        val visibleText = collectVisibleText(root)
        if (visibleText.isBlank()) return

        // Protect banking / UPI / payment screens: never read them.
        if (RideOfferParser.isPaymentOrBankingScreen(visibleText, pkg)) {
            return
        }

        val now = System.currentTimeMillis()
        val signature = "${platform.id}:${visibleText.hashCode()}"
        if (!shouldAnalyzeScreen(signature, lastAnalyzedSignature, lastAnalyzedAtMs, now)) {
            return
        }
        lastAnalyzedSignature = signature
        lastAnalyzedAtMs = now

        // Accepted-state detection (read-only): after the driver tapped
        // CONFIRM on the Azvi alert and Accept himself in the ride app,
        // the accepted-trip screen appears. Only then is the ride
        // recorded (History + counter), exactly once per offer.
        RideControlCoordinator.expireAwaitingAcceptanceIfStale(now)
        if (RideControlCoordinator.awaitingAcceptancePlatform() == platform &&
            isAcceptedTripScreen(visibleText)
        ) {
            RideControlCoordinator.onAcceptedStateDetected(platform, now)
            return
        }

        val parsed = RideOfferParser.parseOffer(visibleText, platform)

        // Alert expiry: the pending offer left this platform's screen
        // (taken by another driver or expired) — alert auto-dismisses,
        // nothing is recorded.
        trackPendingOfferOnScreen(platform, parsed, now)

        if (parsed == null) return
        val result = RideOfferEvaluator.evaluate(
            offer = parsed,
            filter = filter,
            locationFilter = RideControlCoordinator.currentLocationFilter
        )

        RideControlCoordinator.emitDebugLog(
            DebugOfferLogEntry(
                id = "${parsed.offerId}_$now",
                timestampMillis = now,
                platform = platform,
                summary = "${parsed.rideType} · Rs ${parsed.effectiveFareRupees.toInt()}" +
                    (if (parsed.addOnFareRupees > 0) {
                        " (Rs ${parsed.baseFareRupees.toInt()} + Rs ${parsed.addOnFareRupees.toInt()} add-on)"
                    } else {
                        ""
                    }) +
                    " · ${parsed.tripKm} km",
                baseFareRupees = parsed.baseFareRupees,
                addOnFareRupees = parsed.addOnFareRupees,
                effectiveFareRupees = parsed.effectiveFareRupees,
                rsPerKm = parsed.rsPerKm,
                matched = result.matches,
                reason = result.reason
            )
        )

        if (result.matches) {
            // Rules pass: raise the full-screen alert instantly.
            // Azvi alerts you. You confirm the ride.
            RideControlCoordinator.publishMatchingOfferForDriverConfirmation(parsed)
        }
        // Rules fail: stay silent — no alert, no count, nothing recorded.
    }

    private fun trackPendingOfferOnScreen(
        platform: RidePlatform,
        parsed: ParsedRideOffer?,
        nowMs: Long
    ) {
        val pending = RideControlCoordinator.pendingConfirmationOffer.value
        if (pending == null || pending.platform != platform) {
            screenMissCount = 0
            firstScreenMissAtMs = 0L
            return
        }
        if (parsed != null && parsed.offerId == pending.offerId) {
            screenMissCount = 0
            firstScreenMissAtMs = 0L
            return
        }
        if (screenMissCount == 0) {
            firstScreenMissAtMs = nowMs
        }
        screenMissCount++
        if (shouldExpireFromScreen(screenMissCount, firstScreenMissAtMs, nowMs)) {
            // Offer gone (taken/expired): alert disappears, nothing recorded.
            RideControlCoordinator.expirePendingOffer()
            screenMissCount = 0
            firstScreenMissAtMs = 0L
        }
    }

    /** Read-only visible-text collection. Never clicks or gestures. */
    private fun collectVisibleText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        var visited = 0
        fun walk(current: AccessibilityNodeInfo?) {
            if (current == null || visited >= MAX_NODES_VISITED) return
            visited++
            current.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                sb.append(it).append('\n')
            }
            current.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                sb.append(it).append('\n')
            }
            for (i in 0 until current.childCount) {
                walk(current.getChild(i))
            }
        }
        walk(node)
        return sb.toString()
    }

    private companion object {
        const val TAG = "AzviAccessibility"

        /** Bounds worst-case screen-read latency on huge view trees. */
        const val MAX_NODES_VISITED = 600
    }
}
