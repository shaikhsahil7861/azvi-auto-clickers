package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.DebugOfferLogEntry
import com.example.domain.ParsedRideOffer
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.shouldAnalyzeScreen
import com.example.domain.shouldExpireFromScreen

/**
 * Confirmation-only AccessibilityService.
 * Reads visible offer cards on supported ride platforms, evaluates rules on
 * the effective fare, and presents a driver-confirmation prompt instantly.
 * NEVER taps Accept automatically — the Accept tap happens only inside
 * [performDriverConfirmedAcceptTap], which runs only after the driver
 * personally taps Confirm on the Azvi prompt.
 */
class AzviAccessibilityService : AccessibilityService() {

    private var lastAnalyzedSignature: String = ""
    private var lastAnalyzedAtMs: Long = 0L

    // Accept target cached at detection time so the driver's Confirm tap
    // acts immediately, with no tree walk in between.
    private var cachedAcceptNode: AccessibilityNodeInfo? = null
    private var cachedAcceptBounds: Rect? = null
    private var cachedForOfferId: String? = null

    // Screen-expiry tracking for the pending prompt.
    private var screenMissCount: Int = 0
    private var firstScreenMissAtMs: Long = 0L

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
        clearCachedAcceptTarget()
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
        if (!shouldAnalyzeScreen(signature, lastAnalyzedSignature, lastAnalyzedAtMs, now)) {
            return
        }
        lastAnalyzedSignature = signature
        lastAnalyzedAtMs = now

        val parsed = RideOfferParser.parseOffer(visibleText, platform)

        // Prompt expiry: the pending offer left this platform's screen.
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
            // Cache the Accept target NOW so Confirm acts with no delay,
            // then show the driver-confirm prompt. NEVER tap Accept here.
            val published = RideControlCoordinator
                .publishMatchingOfferForDriverConfirmation(parsed)
            val pendingId = RideControlCoordinator.pendingConfirmationOffer.value?.offerId
            if (published || pendingId == parsed.offerId) {
                cacheAcceptTarget(root, parsed.offerId)
            }
        }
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
            // Offer gone (taken/expired): prompt disappears, nothing recorded.
            RideControlCoordinator.expirePendingOffer()
            clearCachedAcceptTarget()
            screenMissCount = 0
            firstScreenMissAtMs = 0L
        }
    }

    private fun cacheAcceptTarget(root: AccessibilityNodeInfo, offerId: String) {
        val node = findAcceptButtonNode(root)
        cachedAcceptNode = node
        cachedForOfferId = offerId
        cachedAcceptBounds = node?.let {
            Rect().also { bounds -> it.getBoundsInScreen(bounds) }
                .takeIf { bounds -> !bounds.isEmpty }
        }
    }

    private fun clearCachedAcceptTarget() {
        cachedAcceptNode = null
        cachedAcceptBounds = null
        cachedForOfferId = null
    }

    /**
     * Executed ONLY after the driver explicitly taps Confirm on the prompt.
     * One tap, immediate Accept action — no dialogs or steps in between.
     */
    private fun performDriverConfirmedAcceptTap(offer: ParsedRideOffer): Boolean {
        // 1) Cached Accept node from detection time — fastest path.
        if (cachedForOfferId == offer.offerId) {
            val node = cachedAcceptNode
            if (node != null && runCatching { node.refresh() }.getOrDefault(false) &&
                node.isClickable &&
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ) {
                clearCachedAcceptTarget()
                return true
            }
        }

        // 2) Fresh lookup in the current window.
        val root = rootInActiveWindow
        if (root != null) {
            val acceptNode = findAcceptButtonNode(root)
            if (acceptNode != null &&
                acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ) {
                clearCachedAcceptTarget()
                return true
            }
            if (acceptNode != null) {
                val bounds = Rect()
                acceptNode.getBoundsInScreen(bounds)
                if (!bounds.isEmpty &&
                    dispatchConfirmedGesture(bounds.exactCenterX(), bounds.exactCenterY())
                ) {
                    clearCachedAcceptTarget()
                    return true
                }
            }
        }

        // 3) Cached Accept bounds from detection time.
        val cachedBounds = cachedAcceptBounds
        if (cachedForOfferId == offer.offerId && cachedBounds != null &&
            dispatchConfirmedGesture(
                cachedBounds.exactCenterX(),
                cachedBounds.exactCenterY()
            )
        ) {
            clearCachedAcceptTarget()
            return true
        }

        // 4) Teach Accept configured X/Y % coordinates, if the driver set them.
        val teachPoint = RideControlCoordinator.currentTeachPoints[offer.platform]
        if (teachPoint != null && teachPoint.isConfigured) {
            val dm = resources.displayMetrics
            val x = (teachPoint.xPercent / 100f) * dm.widthPixels
            val y = (teachPoint.yPercent / 100f) * dm.heightPixels
            clearCachedAcceptTarget()
            return dispatchConfirmedGesture(x, y)
        }
        clearCachedAcceptTarget()
        return false
    }

    private fun dispatchConfirmedGesture(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply {
            moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_STROKE_MS))
            .build()
        return dispatchGesture(gesture, null, null)
    }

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

        /** Short single tap stroke for the driver-confirmed Accept tap. */
        const val TAP_STROKE_MS = 40L

        /** Bounds worst-case screen-read latency on huge view trees. */
        const val MAX_NODES_VISITED = 600
    }
}
