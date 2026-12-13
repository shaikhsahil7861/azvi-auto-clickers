package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AcceptedRideDoc
import com.example.data.AppPreferencesRepository
import com.example.data.AzviRepository
import com.example.data.LocalAppSettings
import com.example.data.PaymentDoc
import com.example.data.ReferralRecordDoc
import com.example.data.SharedPreferencesSessionStore
import com.example.data.SupabaseAuthClient
import com.example.data.SupabaseBridge
import com.example.data.UserAccountDoc
import com.example.data.ensureAnonymousSignIn
import com.example.data.signOutUser
import com.example.domain.AppLanguage
import com.example.domain.DebugOfferLogEntry
import com.example.domain.LocalizedStrings
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.RideOfferEvaluator
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.service.AzviOverlayService
import com.example.service.PermissionSnapshot
import com.example.service.PermissionStatusHelper
import com.example.service.RideAppLauncher
import com.example.service.RideControlCoordinator
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class AppSettingsViewModel(
    private val prefsRepo: AppPreferencesRepository
) : ViewModel() {

    val settings: StateFlow<LocalAppSettings> = prefsRepo.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LocalAppSettings()
        )

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    init {
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { local ->
                RideControlCoordinator.currentRideFilter = local.rideFilterConfig
                RideControlCoordinator.alertSoundEnabled = local.alertSoundEnabled
                RideControlCoordinator.alertVibrationEnabled = local.alertVibrationEnabled
                RideControlCoordinator.currentStrings =
                    LocalizedStrings.get(local.language)
                RideControlCoordinator.updateBubbleVisible(local.showFloatingWidget)
                RideControlCoordinator.updateWidgetIdleAlphaPercent(local.widgetIdleAlphaPercent)
                RideControlCoordinator.updateHelperRunning(local.azviHelperConfigured)
            }
        }
        viewModelScope.launch {
            RideControlCoordinator.debugLogEvents.collect { entry ->
                prefsRepo.appendDebugOfferLog(entry)
            }
        }
    }

    fun refreshPermissions(context: Context) {
        val snap = PermissionStatusHelper.inspect(context)
        _permissions.value = snap
        RideControlCoordinator.updateAccessibilityConnected(snap.accessibilityEnabled)
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { prefsRepo.setOnboardingCompleted(true) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setShowFloatingWidget(show: Boolean, context: Context) {
        viewModelScope.launch {
            prefsRepo.setShowFloatingWidget(show)
            // Bubble visibility only — the overlay service keeps running
            // while monitoring so the confirm prompt can always appear.
            RideControlCoordinator.updateBubbleVisible(show)
            if (show && RideControlCoordinator.monitoringRunning.value) {
                startOverlayService(context)
            }
        }
    }

    fun setWidgetIdleAlpha(percent: Int) {
        viewModelScope.launch { prefsRepo.setWidgetIdleAlphaPercent(percent) }
    }

    fun setVoiceAssistant(enabled: Boolean, readoutFare: Boolean) {
        viewModelScope.launch { prefsRepo.setVoiceAssistant(enabled, readoutFare) }
    }

    fun setHideDebuggingFromBanking(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHideDebuggingFromBankingApps(enabled) }
    }

    fun setHelperConfigured(configured: Boolean) {
        viewModelScope.launch { prefsRepo.setAzviHelperConfigured(configured) }
    }

    fun saveRideFilter(config: RideFilterConfig) {
        viewModelScope.launch { prefsRepo.saveRideFilterConfig(config) }
    }

    fun setAlertSoundEnabled(enabled: Boolean) {
        RideControlCoordinator.alertSoundEnabled = enabled
        viewModelScope.launch { prefsRepo.setAlertSoundEnabled(enabled) }
    }

    fun setAlertVibrationEnabled(enabled: Boolean) {
        RideControlCoordinator.alertVibrationEnabled = enabled
        viewModelScope.launch { prefsRepo.setAlertVibrationEnabled(enabled) }
    }

    fun clearDebugOfferLog() {
        viewModelScope.launch { prefsRepo.clearDebugOfferLog() }
    }

    fun startOverlayService(context: Context) {
        val intent = Intent(context, AzviOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopOverlayService(context: Context) {
        context.stopService(Intent(context, AzviOverlayService::class.java))
    }

    /**
     * Login is Name + Mobile Number + City (no Google sign-in since v1.5.6).
     * Signs in anonymously with Supabase (v1.5.7) so the uid-based flow
     * keeps working; the profile is saved separately by
     * initializeAccountProfile. onSuccess receives the Supabase auth uid.
     */
    fun signInAnonymously(
        context: Context,
        onError: (String) -> Unit,
        onSuccess: (String) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        ensureAnonymousSignIn(
            context = appContext,
            sessionStore = SharedPreferencesSessionStore(appContext),
            authClient = SupabaseAuthClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY),
            onAuthSuccess = onSuccess,
            onAuthError = onError,
            scope = viewModelScope
        )
    }

    fun signOut(context: Context, onComplete: () -> Unit = {}) {
        RideControlCoordinator.updateMonitoringRunning(false)
        stopOverlayService(context)
        val appContext = context.applicationContext
        signOutUser(
            context = appContext,
            sessionStore = SharedPreferencesSessionStore(appContext),
            authClient = SupabaseAuthClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY),
            scope = viewModelScope,
            onSignOutComplete = onComplete
        )
    }
}

class DriverSessionViewModel(
    private val repository: AzviRepository,
    private val prefsRepo: AppPreferencesRepository,
    private val supabaseBridge: SupabaseBridge,
    private val currentUserId: String
) : ViewModel() {

    val userAccount: StateFlow<UiState<UserAccountDoc?>> = repository.observeUserAccount(currentUserId)
        .map<UserAccountDoc?, UiState<UserAccountDoc?>> { account ->
            if (account != null && account.shortId.isNotBlank()) {
                prefsRepo.setCachedShortUserId(account.shortId)
            }
            UiState.Success(account)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing user account", error)
            emit(UiState.Error(error.message ?: "Failed to load account"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val acceptedRides: StateFlow<UiState<List<AcceptedRideDoc>>> = repository.observeAcceptedRides(currentUserId)
        .map<List<AcceptedRideDoc>, UiState<List<AcceptedRideDoc>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing rides", error)
            emit(UiState.Error(error.message ?: "Failed to load history"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val referrals: StateFlow<UiState<List<ReferralRecordDoc>>> = repository.observeReferrals(currentUserId)
        .map<List<ReferralRecordDoc>, UiState<List<ReferralRecordDoc>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing referrals", error)
            emit(UiState.Error(error.message ?: "Failed to load referrals"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    /** The driver's own UTR submissions (pending/approved/rejected), newest first. */
    val payments: StateFlow<UiState<List<PaymentDoc>>> = repository.observePayments(currentUserId)
        .map<List<PaymentDoc>, UiState<List<PaymentDoc>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing payments", error)
            emit(UiState.Error(error.message ?: "Failed to load payments"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val locationFilter: StateFlow<LocationFilterConfig> = repository.observeLocationFilter(currentUserId)
        .map { config ->
            RideControlCoordinator.currentLocationFilter = config
            config
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing location filter", error)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = LocationFilterConfig()
        )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        // Single recording path (ALERT + DRIVER CONFIRM MODE): a ride is
        // recorded ONLY when the ride app's accepted-trip screen is
        // detected after the driver's own Accept tap. CONFIRM on the
        // Azvi alert records nothing by itself; skipped/expired/missed
        // offers never reach here, so History shows confirmed rides only.
        viewModelScope.launch {
            RideControlCoordinator.acceptedRideEvents.collect { event ->
                val offer = event.offer
                val account = (userAccount.value as? UiState.Success)?.data
                if (account == null) return@collect
                val res = repository.recordConfirmedAcceptedRide(
                    currentUserId, account, offer
                )
                prefsRepo.markOfferIdSeen(offer.offerId)
                res.onSuccess {
                    _statusBanner.value =
                        "Accepted ${offer.platform.displayName} Rs ${offer.baseFareRupees.toInt()} (logged to History)"
                }.onFailure { err ->
                    _statusBanner.value =
                        err.localizedMessage ?: "Failed to record accepted ride"
                }
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    /**
     * Immediate re-fetch of account / rides / referrals / location filter
     * (called on Home resume and from Recharge retry). Between refreshes
     * the repository polls every 30 s — there are no realtime listeners
     * in this build.
     */
    fun refreshAccount() {
        repository.requestRefresh()
    }

    fun initializeAccountProfile(
        email: String,
        mobile: String?,
        referredByCode: String?,
        deviceId: String,
        name: String = "",
        city: String = ""
    ) {
        viewModelScope.launch {
            val result = repository.ensureUserAccount(
                userId = currentUserId,
                email = email,
                mobile = mobile,
                referredByCode = referredByCode,
                name = name,
                city = city
            )
            result.onSuccess { account ->
                prefsRepo.setCachedShortUserId(account.shortId)
                // Also run Supabase RPC pipeline (app_hello -> set_profile -> apply_referral) if configured.
                // The bridge sends the real Supabase JWT (v1.5.7); no empty token any more.
                supabaseBridge.syncSignedInDriver(
                    authUid = currentUserId,
                    email = email,
                    mobile = mobile,
                    deviceId = deviceId,
                    referralCodeToApply = referredByCode,
                    name = name,
                    city = city
                )
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to initialize driver profile"
            }
        }
    }

    fun toggleMonitoring(
        enabled: Boolean,
        account: UserAccountDoc?,
        currentFilter: RideFilterConfig,
        showFloatingWidget: Boolean,
        context: Context
    ) {
        if (enabled && account != null && !account.hasUsableAccess) {
            _statusBanner.value = "Free rides used up (7/7). Choose a plan on Recharge to turn monitoring on."
            RideControlCoordinator.updateMonitoringRunning(false)
            return
        }
        if (enabled && account != null) {
            val tier = PlanTier.fromId(account.planTier)
            val dailyLimit = tier.dailyRideLimit
            if (account.planActive && dailyLimit != null && account.dailyAcceptedCount >= dailyLimit) {
                _statusBanner.value = "Daily Normal plan limit ($dailyLimit rides/day) reached. Upgrade to Premium for unlimited."
                RideControlCoordinator.updateMonitoringRunning(false)
                return
            }
        }

        viewModelScope.launch {
            val updated = currentFilter.copy(monitoringEnabled = enabled)
            prefsRepo.saveRideFilterConfig(updated)
            RideControlCoordinator.updateMonitoringRunning(enabled)
            repository.setMonitoringEnabled(currentUserId, enabled)

            val serviceIntent = Intent(context, AzviOverlayService::class.java)
            if (enabled) {
                // Overlay service runs whenever monitoring is on so the
                // full-screen ride alert can appear over the ride app.
                // The floating bubble itself follows showFloatingWidget.
                RideControlCoordinator.updateBubbleVisible(showFloatingWidget)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } else {
                context.stopService(serviceIntent)
            }
        }
    }

    fun saveLocationFilter(config: LocationFilterConfig) {
        viewModelScope.launch {
            RideControlCoordinator.currentLocationFilter = config
            val result = repository.saveLocationFilter(currentUserId, config)
            result.onSuccess {
                _statusBanner.value = "Location filter saved (${config.city.ifBlank { "All cities" }})"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save location filter"
            }
        }
    }

    fun applyReferralCode(currentCode: String, friendCode: String) {
        viewModelScope.launch {
            val res = repository.applyFriendReferralCode(currentUserId, currentCode, friendCode)
            res.onSuccess {
                _statusBanner.value = "Referral code applied! 3 bonus rides will be credited once verified."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not apply referral code"
            }
        }
    }

    fun evaluateRideCardSample(
        rawText: String,
        platform: RidePlatform,
        filter: RideFilterConfig,
        locFilter: LocationFilterConfig
    ): String {
        val parsed = RideOfferParser.parseOffer(rawText, platform)
            ?: return "Could not read fare from offer text."
        val eval = RideOfferEvaluator.evaluate(parsed, filter, locFilter)
        val entry = DebugOfferLogEntry(
            id = "${parsed.offerId}_${System.currentTimeMillis()}",
            timestampMillis = System.currentTimeMillis(),
            platform = platform,
            summary = "${parsed.rideType} · Base Rs ${parsed.baseFareRupees.toInt()}" +
                (if (parsed.addOnFareRupees > 0) " (+Rs ${parsed.addOnFareRupees.toInt()} add-on)" else "") +
                " · ${parsed.tripKm} km",
            baseFareRupees = parsed.baseFareRupees,
            addOnFareRupees = parsed.addOnFareRupees,
            effectiveFareRupees = parsed.effectiveFareRupees,
            rsPerKm = parsed.rsPerKm,
            matched = eval.matches,
            reason = eval.reason
        )
        viewModelScope.launch {
            prefsRepo.appendDebugOfferLog(entry)
        }
        if (eval.matches) {
            RideControlCoordinator.publishMatchingOfferForDriverConfirmation(parsed)
        }
        return eval.reason
    }

    /**
     * Driver tapped CONFIRM on the in-app alert fallback. Azvi only
     * brings the ride app to the foreground — the driver taps Accept
     * himself there, and History/counters record the ride only when
     * the accepted-trip screen is detected. Azvi never taps Accept.
     */
    fun confirmPendingOffer(context: Context) {
        val offer = RideControlCoordinator.confirmPendingOffer() ?: return
        RideAppLauncher.launchRideApp(context, offer.platform)
    }

    fun dismissPendingOffer() {
        RideControlCoordinator.dismissPendingOffer()
    }

    /**
     * UTR Daalo: records the driver's UPI payment (12-digit UTR + plan +
     * amount) in public.payments with status "pending". The plan turns on
     * after backend verification. onResult(true, null) on success.
     */
    fun submitUtr(utr: String, plan: PlanTier, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val res = repository.submitPaymentUtr(currentUserId, utr, plan, plan.priceRupees)
            res.onSuccess {
                repository.requestRefresh()
                onResult(true, null)
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "Could not submit UTR. Check internet and try again.")
            }
        }
    }

    /** Profile screen Save: name / mobile / city. onResult(true, null) on success. */
    fun updateProfile(name: String, mobile: String, city: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val res = repository.updateProfile(currentUserId, name, mobile, city)
            res.onSuccess {
                repository.requestRefresh()
                onResult(true, null)
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "Could not save profile. Check internet and try again.")
            }
        }
    }

    private companion object {
        const val TAG = "DriverSessionVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
