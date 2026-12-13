package com.example.service

import com.example.domain.AppStrings
import com.example.domain.DebugOfferLogEntry
import com.example.domain.LocalizedStrings
import com.example.domain.AppLanguage
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.domain.TeachAcceptPoint
import com.example.domain.shouldPublishOffer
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
 * Emitted after the driver personally taps Confirm. [tapDispatched] is true
 * only when the Accept tap was actually performed in the ride app — History
 * and counters record the ride only then (missed/expired offers never do).
 */
data class ConfirmedRideEvent(
    val offer: ParsedRideOffer,
    val tapDispatched: Boolean
)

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

    /** Floating bubble visibility — independent of the prompt overlay. */
    private val _bubbleVisible = MutableStateFlow(true)
    val bubbleVisible: StateFlow<Boolean> = _bubbleVisible.asStateFlow()

    /** True while the heads-up overlay confirm prompt is on screen. */
    private val _overlayPromptShowing = MutableStateFlow(false)
    val overlayPromptShowing: StateFlow<Boolean> = _overlayPromptShowing.asStateFlow()

    private val _pendingConfirmationOffer = MutableStateFlow<ParsedRideOffer?>(null)
    val pendingConfirmationOffer: StateFlow<ParsedRideOffer?> = _pendingConfirmationOffer.asStateFlow()

    private val _confirmedRideEvents = MutableSharedFlow<ConfirmedRideEvent>(extraBufferCapacity = 8)
    val confirmedRideEvents: SharedFlow<ConfirmedRideEvent> = _confirmedRideEvents.asSharedFlow()

    private val _debugLogEvents = MutableSharedFlow<DebugOfferLogEntry>(extraBufferCapacity = 16)
    val debugLogEvents: SharedFlow<DebugOfferLogEntry> = _debugLogEvents.asSharedFlow()

    @Volatile
    var currentRideFilter: RideFilterConfig = RideFilterConfig()

    @Volatile
    var currentLocationFilter: LocationFilterConfig = LocationFilterConfig()

    @Volatile
    var currentTeachPoints: Map<RidePlatform, TeachAcceptPoint> = emptyMap()

    /** Localized strings for the overlay prompt (synced from settings). */
    @Volatile
    var currentStrings: AppStrings = LocalizedStrings.get(AppLanguage.ENGLISH)

    /**
     * Performs the Accept tap in the ride app. Set by the accessibility
     * service; invoked ONLY from [confirmPendingOffer], i.e. only after
     * the driver personally taps Confirm. Returns true when tapped.
     */
    @Volatile
    var onDriverConfirmTapAction: ((ParsedRideOffer) -> Boolean)? = null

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
            // Monitoring off: no prompt may linger.
            _pendingConfirmationOffer.value = null
            pendingSinceMs = 0L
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
     * Publishes a rule-matching offer as the pending confirm prompt.
     * Returns false (prompt unchanged) when another offer is already
     * pending or this offer was just skipped by the driver.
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

    /** Driver tapped Skip: clear the prompt and suppress re-prompt briefly. */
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
     * Invoked ONLY when the driver explicitly taps the 1-Tap Confirm button
     * (overlay prompt or in-app dialog). Performs the Accept tap in the ride
     * app immediately — no extra dialogs or steps after the tap.
     */
    fun confirmPendingOffer(): ParsedRideOffer? {
        val offer = _pendingConfirmationOffer.value ?: return null
        _pendingConfirmationOffer.value = null
        pendingSinceMs = 0L
        val tapDispatched = onDriverConfirmTapAction?.invoke(offer) ?: false
        _confirmedRideEvents.tryEmit(ConfirmedRideEvent(offer, tapDispatched))
        return offer
    }

    fun emitDebugLog(entry: DebugOfferLogEntry) {
        _debugLogEvents.tryEmit(entry)
    }
}
