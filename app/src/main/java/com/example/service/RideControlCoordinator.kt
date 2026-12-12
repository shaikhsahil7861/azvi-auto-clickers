package com.example.service

import com.example.domain.AcceptSpeed
import com.example.domain.DebugOfferLogEntry
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.domain.TeachAcceptPoint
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

    private val _pendingConfirmationOffer = MutableStateFlow<ParsedRideOffer?>(null)
    val pendingConfirmationOffer: StateFlow<ParsedRideOffer?> = _pendingConfirmationOffer.asStateFlow()

    private val _confirmedRideEvents = MutableSharedFlow<ParsedRideOffer>(extraBufferCapacity = 8)
    val confirmedRideEvents: SharedFlow<ParsedRideOffer> = _confirmedRideEvents.asSharedFlow()

    private val _debugLogEvents = MutableSharedFlow<DebugOfferLogEntry>(extraBufferCapacity = 16)
    val debugLogEvents: SharedFlow<DebugOfferLogEntry> = _debugLogEvents.asSharedFlow()

    @Volatile
    var currentRideFilter: RideFilterConfig = RideFilterConfig()

    @Volatile
    var currentLocationFilter: LocationFilterConfig = LocationFilterConfig()

    @Volatile
    var currentTeachPoints: Map<RidePlatform, TeachAcceptPoint> = emptyMap()

    @Volatile
    var currentAcceptSpeed: AcceptSpeed = AcceptSpeed.SAFE

    @Volatile
    var currentSafeMode: Boolean = true

    @Volatile
    var onDriverConfirmTapAction: ((ParsedRideOffer) -> Boolean)? = null

    @Volatile
    var onToggleMonitoringFromOverlay: ((Boolean) -> Unit)? = null

    @Volatile
    var onStopServiceFromOverlay: (() -> Unit)? = null

    @Volatile
    var onOpenSetupFromOverlay: (() -> Unit)? = null

    fun currentBubbleStatus(): BubbleStatus {
        return when {
            !_accessibilityConnected.value -> BubbleStatus.SETUP
            _monitoringRunning.value -> BubbleStatus.RUNNING
            else -> BubbleStatus.STOP
        }
    }

    fun updateMonitoringRunning(running: Boolean) {
        _monitoringRunning.value = running
    }

    fun updateAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
    }

    fun updateOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
    }

    fun updateHelperRunning(running: Boolean) {
        _helperRunning.value = running
    }

    fun updateWidgetIdleAlphaPercent(percent: Int) {
        _widgetIdleAlphaPercent.value = percent.coerceIn(15, 100)
    }

    fun publishMatchingOfferForDriverConfirmation(offer: ParsedRideOffer) {
        _pendingConfirmationOffer.value = offer
    }

    fun dismissPendingOffer() {
        _pendingConfirmationOffer.value = null
    }

    /**
     * Invoked ONLY when the driver explicitly taps the 1-Tap Confirm button.
     */
    fun confirmPendingOffer(): ParsedRideOffer? {
        val offer = _pendingConfirmationOffer.value ?: return null
        _pendingConfirmationOffer.value = null
        onDriverConfirmTapAction?.invoke(offer)
        _confirmedRideEvents.tryEmit(offer)
        return offer
    }

    fun emitDebugLog(entry: DebugOfferLogEntry) {
        _debugLogEvents.tryEmit(entry)
    }
}
