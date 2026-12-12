package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.AcceptSpeed
import com.example.domain.DebugOfferLogEntry
import com.example.domain.ParsedRideOffer
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import kotlin.random.Random

/**
 * Confirmation-only AccessibilityService.
 * Reads visible offer cards on supported ride platforms, evaluates rules on the effective fare,
 * and presents a driver-confirmation prompt.
 * NEVER taps Accept automatically without explicit driver confirmation.
 */
class AzviAccessibilityService : AccessibilityService() {

    private var lastAnalyzedSignature: String = ""
    private var lastAnalyzedAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        RideControlCoordinator.updateAccessibilityConnected(true)
        RideControlCoordinator.onDriverConfirmTapAction = { offer ->
            performDriverConfirmedAcceptTap(offer)
        }
    }

    override fun onDestroy() {
        RideControlCoordinator.updateAccessibilityConnected(false)
        RideControlCoordinator.onDriverConfirmTapAction = null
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

        // Protect banking / UPI / payment screens
        if (RideOfferParser.isPaymentOrBankingScreen(visibleText, pkg)) {
            return
        }

        val now = System.currentTimeMillis()
        val signature = "${platform.id}:${visibleText.hashCode()}"
        if (signature == lastAnalyzedSignature && now - lastAnalyzedAtMs < 1200L) {
            return
        }
        lastAnalyzedSignature = signature
        lastAnalyzedAtMs = now

        val parsed = RideOfferParser.parseOffer(visibleText, platform) ?: return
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
                summary = "${parsed.rideType} · Rs ${parsed.baseFareRupees.toInt()}" +
                    (if (parsed.addOnFareRupees > 0) " (+Rs ${parsed.addOnFareRupees.toInt()})" else "") +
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
            // Show driver-confirm prompt; NEVER tap Accept without driver confirmation
            RideControlCoordinator.publishMatchingOfferForDriverConfirmation(parsed)
        }
    }

    /**
     * Executed ONLY after the driver explicitly confirms the alert.
     */
    private fun performDriverConfirmedAcceptTap(offer: ParsedRideOffer): Boolean {
        val root = rootInActiveWindow ?: return false
        val acceptNode = findAcceptButtonNode(root)
        if (acceptNode != null) {
            val clicked = acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (clicked) return true

            val bounds = Rect()
            acceptNode.getBoundsInScreen(bounds)
            if (!bounds.isEmpty) {
                return dispatchConfirmedGesture(
                    bounds.exactCenterX(),
                    bounds.exactCenterY(),
                    RideControlCoordinator.currentAcceptSpeed,
                    RideControlCoordinator.currentSafeMode
                )
            }
        }

        // Fallback to Teach Accept configured X/Y % coordinates if present
        val teachPoint = RideControlCoordinator.currentTeachPoints[offer.platform]
        if (teachPoint != null && teachPoint.isConfigured) {
            val dm = resources.displayMetrics
            val x = (teachPoint.xPercent / 100f) * dm.widthPixels
            val y = (teachPoint.yPercent / 100f) * dm.heightPixels
            return dispatchConfirmedGesture(
                x,
                y,
                RideControlCoordinator.currentAcceptSpeed,
                RideControlCoordinator.currentSafeMode
            )
        }
        return false
    }

    private fun dispatchConfirmedGesture(
        x: Float,
        y: Float,
        speed: AcceptSpeed,
        safeMode: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val jitterX = if (safeMode) Random.nextFloat() * 6f - 3f else 0f
        val jitterY = if (safeMode) Random.nextFloat() * 6f - 3f else 0f
        val targetX = (x + jitterX).coerceAtLeast(1f)
        val targetY = (y + jitterY).coerceAtLeast(1f)

        val durationMs = when (speed) {
            AcceptSpeed.SAFE -> 140L
            AcceptSpeed.NORMAL -> 95L
            AcceptSpeed.FAST -> 65L
        }

        val path = Path().apply {
            moveTo(targetX, targetY)
            if (safeMode) {
                lineTo(targetX + 1.5f, targetY + 1.5f)
            }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectVisibleText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun walk(current: AccessibilityNodeInfo?) {
            if (current == null) return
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

    private fun findAcceptButtonNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val labels = listOf("accept", "confirm", "take ride", "accept ride", "ok")
        fun walk(current: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (current == null) return null
            val text = (current.text?.toString() ?: current.contentDescription?.toString()).orEmpty().lowercase()
            if (current.isClickable && labels.any { text.contains(it) }) {
                return current
            }
            for (i in 0 until current.childCount) {
                val found = walk(current.getChild(i))
                if (found != null) return found
            }
            return null
        }
        return walk(node)
    }

    private companion object {
        const val TAG = "AzviAccessibility"
    }
}
