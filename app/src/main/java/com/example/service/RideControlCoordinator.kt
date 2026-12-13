package com.example.service

import com.example.domain.AppLanguage
import com.example.domain.AppStrings
import com.example.domain.DebugOfferLogEntry
import com.example.domain.LocalizedStrings
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.domain.isAwaitingAcceptanceExpired
import com.example.domain.shouldPublishOffer
import com.example.domain.shouldRecordAcceptedRide
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BubbleStatus(val label: String) {
    SETUP("SETUP"),
    RUNNING("RUNNING"),
    STOP("STOP")
}

/**
 * Emitted ONLY when the ride app's accepted-trip screen is detected
 * (read-only) after the driver tapped CONFIRM on the Azvi alert and then
 * tapped Accept himself in the ride app. History and the daily counter
 * record the ride only then — missed/skipped/expired offers never do.
 * Azvi itself never taps Accept or any button inside a ride app.
 */
data class AcceptedRideDetectedEvent(
    val offer: ParsedRideOffer,
    val detectedAtMs: Long
)

/**
 * Central state for ALERT + DRIVER CONFIRM MODE:
 *  - a rule-matching offer is published as the pending alert;
 *  - CONFIRM only marks the offer "awaiting acceptance" (the caller then
 *    brings the ride app to the foreground so the driver taps Accept
 *    himself) — nothing is recorded yet;
 *  - SKIP / expiry clear the alert and record nothing;
 *  - when the accepted-trip screen is detected in that ride app within
 *    the detection window, exactly one [AcceptedRideDetectedEvent] is
 *    emitted (dedupe by offer id) for History + counting.
 */
object RideControlCoordinator {

    private val _monitoringRunning = MutableStateFlow(false)
    val monitoringRunning: StateFlow<Boolean> = _monitoringRunning.asStateFlow()

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _overlayRunning = MutableStateFlow(false)
    val overlayRunning: StateFlow<Boolean> = _overlayRunning.asStateFlow()

    private val _helperRunning = MutableStateFlow(false)
    val helperRunning: StateFlow<Boolean> = _helperRunning.asStateFlow()

    private val _widgetIdleAlphaPercent = MutableStateFlow(50)
    val widgetIdleAlphaPercent: StateFlow<Int> = _widgetIdleAlphaPercent.asStateFlow()

    /** Floating bubble visibility — independent of the alert overlay. */
    private val _bubbleVisible = MutableStateFlow(true)
    val bubbleVisible: StateFlow<Boolean> = _bubbleVisible.asStateFlow()

    /** True while the full-screen alert overlay is on screen. */
    private val _overlayPromptShowing = MutableStateFlow(false)
    val overlayPromptShowing: StateFlow<Boolean> = _overlayPromptShowing.asStateFlow()

    private val _pendingConfirmationOffer = MutableStateFlow<ParsedRideOffer?>(null)
    val pendingConfirmationOffer: StateFlow<ParsedRideOffer?> = _pendingConfirmationOffer.asStateFlow()

    private val _acceptedRideEvents =
        MutableSharedFlow<AcceptedRideDetectedEvent>(extraBufferCapacity = 8)
    val acceptedRideEvents: SharedFlow<AcceptedRideDetectedEvent> =
        _acceptedRideEvents.asSharedFlow()

    private val _debugLogEvents = MutableSharedFlow<DebugOfferLogEntry>(extraBufferCapacity = 16)
    val debugLogEvents: SharedFlow<DebugOfferLogEntry> = _debugLogEvents.asSharedFlow()

    @Volatile
    var currentRideFilter: RideFilterConfig = RideFilterConfig()

    @Volatile
    var currentLocationFilter: LocationFilterConfig = LocationFilterConfig()

    /** Alert sound toggle (Settings), synced from preferences. */
    @Volatile
    var alertSoundEnabled: Boolean = true

    /** Alert vibration toggle (Settings), synced from preferences. */
    @Volatile
    var alertVibrationEnabled: Boolean = true

    /** Localized strings for the alert overlay (synced from settings). */
    @Volatile
    var currentStrings: AppStrings = LocalizedStrings.get(AppLanguage.ENGLISH)

    @Volatile
    var onToggleMonitoringFromOverlay: ((Boolean) -> Unit)? = null

    @Volatile
    var onStopServiceFromOverlay: (() -> Unit)? = null

    @Volatile
    var onOpenSetupFromOverlay: (() -> Unit)? = null

    @Volatile
    var pendingSinceMs: Long = 0L
        private set

    @Volatile
    private var dismissedOfferId: String? = null

    @Volatile
    private var dismissedAtMs: Long = 0L

    // Offer the driver confirmed on the Azvi alert; Azvi now watches that
    // ride app (read-only) for its accepted-trip screen. Nothing has been
    // recorded yet — recording happens only on accepted-state detection.
    @Volatile
    private var awaitingAcceptanceOffer: ParsedRideOffer? = null

    @Volatile
    private var awaitingSinceMs: Long = 0L

    /** Offer ids already recorded — the same ride never counts twice. */
    private val recordedOfferIds = LinkedHashSet<String>()

    fun currentBubbleStatus(): BubbleStatus {
        return when {
            !_accessibilityConnected.value -> BubbleStatus.SETUP
            _monitoringRunning.value -> BubbleStatus.RUNNING
            else -> BubbleStatus.STOP
        }
    }

    fun updateMonitoringRunning(running: Boolean) {
        _monitoringRunning.value = running
        if (!running) {
            // Monitoring off: no alert may linger, no stale watch.
            _pendingConfirmationOffer.value = null
            pendingSinceMs = 0L
            clearAwaitingAcceptance()
        }
    }

    fun updateAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
    }

    fun updateOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
        if (!running) {
            _overlayPromptShowing.value = false
        }
    }

    fun updateHelperRunning(running: Boolean) {
        _helperRunning.value = running
    }

    fun updateWidgetIdleAlphaPercent(percent: Int) {
        _widgetIdleAlphaPercent.value = percent.coerceIn(15, 100)
    }

    fun updateBubbleVisible(visible: Boolean) {
        _bubbleVisible.value = visible
    }

    fun updateOverlayPromptShowing(showing: Boolean) {
        _overlayPromptShowing.value = showing
    }

    /**
     * Publishes a rule-matching offer as the pending alert.
     * Returns false (alert unchanged) when another offer is already
     * pending or this offer was just skipped by the driver.
     * Rule-failing offers never reach here — they stay silent.
     */
    fun publishMatchingOfferForDriverConfirmation(offer: ParsedRideOffer): Boolean {
        val now = System.currentTimeMillis()
        val publish = shouldPublishOffer(
            offerId = offer.offerId,
            pendingOfferId = _pendingConfirmationOffer.value?.offerId,
            dismissedOfferId = dismissedOfferId,
            dismissedAtMs = dismissedAtMs,
            nowMs = now
        )
        if (!publish) return false
        pendingSinceMs = now
        _pendingConfirmationOffer.value = offer
        return true
    }

    /** Driver tapped SKIP: clear the alert, suppress re-alert briefly, record nothing. */
    fun dismissPendingOffer() {
        _pendingConfirmationOffer.value?.let { offer ->
            dismissedOfferId = offer.offerId
            dismissedAtMs = System.currentTimeMillis()
        }
        _pendingConfirmationOffer.value = null
        pendingSinceMs = 0L
    }

    /** Offer left the ride-app screen or timed out: clear without recording. */
    fun expirePendingOffer() {
        _pendingConfirmationOffer.value?.let { offer ->
            dismissedOfferId = offer.offerId
            dismissedAtMs = System.currentTimeMillis()
        }
        _pendingConfirmationOffer.value = null
        pendingSinceMs = 0L
    }

    /**
     * Invoked ONLY when the driver taps CONFIRM on the alert (overlay or
     * in-app fallback). This does NOT tap anything in the ride app and
     * does NOT record the ride: it starts the read-only watch for the
     * accepted-trip screen and returns the offer so the caller can bring
     * that ride app to the foreground for the driver's own Accept tap.
     */
    fun confirmPendingOffer(): ParsedRideOffer? {
        val offer = _pendingConfirmationOffer.value ?: return null
        _pendingConfirmationOffer.value = null
        pendingSinceMs = 0L
        awaitingAcceptanceOffer = offer
        awaitingSinceMs = System.currentTimeMillis()
        return offer
    }

    /** Platform whose accepted-trip screen is being watched, if any. */
    fun awaitingAcceptancePlatform(): RidePlatform? = awaitingAcceptanceOffer?.platform

    /**
     * Called by the accessibility service (read-only) when a ride app
     * shows its accepted-trip screen. Emits exactly one recording event
     * if this matches the offer the driver confirmed, inside the
     * detection window, and was not already recorded. Returns the
     * recorded offer, or null when nothing should be recorded.
     */
    fun onAcceptedStateDetected(
        platform: RidePlatform,
        nowMs: Long = System.currentTimeMillis()
    ): ParsedRideOffer? {
        val awaiting = awaitingAcceptanceOffer
        val record = shouldRecordAcceptedRide(
            awaitingOfferId = awaiting?.offerId,
            awaitingPlatform = awaiting?.platform,
            detectedPlatform = platform,
            confirmedAtMs = awaitingSinceMs,
            nowMs = nowMs,
            alreadyRecordedOfferIds = recordedOfferIds
        )
        if (!record || awaiting == null) {
            expireAwaitingAcceptanceIfStale(nowMs)
            return null
        }
        recordedOfferIds.add(awaiting.offerId)
        if (recordedOfferIds.size > MAX_RECORDED_OFFER_IDS) {
            val iterator = recordedOfferIds.iterator()
            while (recordedOfferIds.size > MAX_RECORDED_OFFER_IDS && iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        clearAwaitingAcceptance()
        _acceptedRideEvents.tryEmit(AcceptedRideDetectedEvent(awaiting, nowMs))
        return awaiting
    }

    /** Drops the awaiting-acceptance watch once its window has passed. */
    fun expireAwaitingAcceptanceIfStale(nowMs: Long = System.currentTimeMillis()) {
        if (awaitingAcceptanceOffer != null &&
            isAwaitingAcceptanceExpired(awaitingSinceMs, nowMs)
        ) {
            // Driver never accepted (or detection missed it): nothing recorded.
            clearAwaitingAcceptance()
        }
    }

    private fun clearAwaitingAcceptance() {
        awaitingAcceptanceOffer = null
        awaitingSinceMs = 0L
    }

    fun emitDebugLog(entry: DebugOfferLogEntry) {
        _debugLogEvents.tryEmit(entry)
    }

    private const val MAX_RECORDED_OFFER_IDS = 200
}
