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
import kotlinx.coroutines.flow.first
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

    private var locationCacheSeeded = false

    init {
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { local ->
                // Cold-start/offline fallback (v5): seed enforcement from
                // the cached location filter until the server fetch lands.
                if (!locationCacheSeeded && local.settingsLoaded) {
                    locationCacheSeeded = true
                    local.locationFilterCache?.let { cached ->
                        RideControlCoordinator.currentLocationFilter = cached
                    }
                }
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

    private fun repositoryFor(context: Context): AzviRepository {
        val appContext = context.applicationContext
        return AzviRepository(
            SupabaseBridge(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY,
                sessionStore = SharedPreferencesSessionStore(appContext)
            )
        )
    }

    /**
     * Login is Name + Mobile Number + City (no Google, no OTP).
     * v5 number-based permanent identity: anonymous sign-in ->
     * claim_mobile_identity(mobile, name, city) -> canonical account.
     * Same number always restores the same profile/plan/history,
     * reinstall included. Identity persists in DataStore on success;
     * on failure onError fires and the login screen keeps entered
     * values for retry. An optional referral code entered at login is
     * applied after the claim; its result message rides along to Home.
     */
    fun loginWithMobileIdentity(
        context: Context,
        name: String,
        mobile: String,
        city: String,
        referralCode: String?,
        onError: (String) -> Unit,
        onSuccess: (uid: String, referralMessage: String?) -> Unit
    ) {
        viewModelScope.launch {
            val result = repositoryFor(context).claimIdentity(name, mobile, city, referralCode)
            result.onSuccess { outcome ->
                prefsRepo.setDriverIdentity(
                    name = outcome.account.name.ifBlank { name },
                    mobile = outcome.account.mobile ?: mobile,
                    city = outcome.account.city.ifBlank { city }
                )
                if (outcome.account.shortId.isNotBlank()) {
                    prefsRepo.setCachedShortUserId(outcome.account.shortId)
                }
                onSuccess(outcome.sessionUid, outcome.referralMessage)
            }.onFailure { err ->
                onError(err.localizedMessage ?: "Login could not be completed. Please try again.")
            }
        }
    }

    /**
     * App start with a stored identity: re-claim the stored number
     * (idempotent restore/refresh). A dead/orphaned session is replaced
     * with a fresh anonymous session inside the claim, so refresh
     * failure never silently orphans the driver into a blank profile.
     */
    fun restoreIdentity(
        context: Context,
        onError: (String) -> Unit,
        onSuccess: (uid: String) -> Unit
    ) {
        viewModelScope.launch {
            val stored = prefsRepo.settingsFlow.first()
            if (stored.driverMobile.isBlank()) {
                onError("No saved mobile number on this phone. Please log in.")
                return@launch
            }
            val result = repositoryFor(context).claimIdentity(
                name = stored.driverName,
                mobile = stored.driverMobile,
                city = stored.driverCity
            )
            result.onSuccess { outcome ->
                prefsRepo.setDriverIdentity(
                    name = outcome.account.name.ifBlank { stored.driverName },
                    mobile = outcome.account.mobile ?: stored.driverMobile,
                    city = outcome.account.city.ifBlank { stored.driverCity }
                )
                if (outcome.account.shortId.isNotBlank()) {
                    prefsRepo.setCachedShortUserId(outcome.account.shortId)
                }
                onSuccess(outcome.sessionUid)
            }.onFailure { err ->
                onError(
                    err.localizedMessage
                        ?: "Could not restore your account. Check internet and try again."
                )
            }
        }
    }

    fun signOut(context: Context, onComplete: () -> Unit = {}) {
        RideControlCoordinator.updateMonitoringRunning(false)
        stopOverlayService(context)
        val appContext = context.applicationContext
        viewModelScope.launch {
            // Clear the stored number first: the app-start restore must
            // never re-claim a number the driver just signed out of.
            prefsRepo.clearDriverIdentity()
            signOutUser(
                context = appContext,
                sessionStore = SharedPreferencesSessionStore(appContext),
                authClient = SupabaseAuthClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY),
                scope = viewModelScope,
                onSignOutComplete = onComplete
            )
        }
    }
}

class DriverSessionViewModel(
    private val repository: AzviRepository,
    private val prefsRepo: AppPreferencesRepository,
    private val currentUserId: String,
    initialLocationFilter: LocationFilterConfig? = null,
    initialLocationFilterPendingSync: Boolean = false
) : ViewModel() {

    /**
     * Set by MainActivity: invoked when a re-claim/profile-save binds
     * the identity to a different session uid, so the UI re-keys to it.
     */
    @Volatile
    var onIdentityUidChanged: ((String) -> Unit)? = null

    init {
        // Seed enforcement + repository from the DataStore cache so the
        // location filter applies from cold start / offline (v5).
        repository.seedCachedLocationFilter(
            initialLocationFilter,
            initialLocationFilterPendingSync
        )
        initialLocationFilter?.let {
            RideControlCoordinator.currentLocationFilter = it
        }
    }

    val userAccount: StateFlow<UiState<UserAccountDoc?>> = repository.observeUserAccount(
        currentUserId,
        onFetchError = { error ->
            // e.g. uid mismatch after a session swap / refresh failure:
            // re-claim the stored number once to restore identity.
            Log.w(TAG, "Account fetch failed; attempting identity re-claim", error)
            if (!reclaimAttemptedForMissingAccount) {
                reclaimAttemptedForMissingAccount = true
                reclaimIdentity()
            }
        }
    )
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
            // Keep the on-device cache current; pendingSync stays true
            // while a local save still awaits server confirmation.
            prefsRepo.cacheLocationFilter(config, repository.hasPendingLocationFilter())
            config
        }
        .catch { error ->
            if (error is CancellationException) throw error
            // Keep last-known (stateIn retains the previous value /
            // cached initial) instead of dropping to disabled.
            Log.w(TAG, "Error observing location filter", error)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialLocationFilter ?: LocationFilterConfig()
        )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    /**
     * Visible, retryable identity/profile error (v5) — shown on Home
     * with a Retry action, never a transient banner only.
     */
    private val _identityError = MutableStateFlow<String?>(null)
    val identityError: StateFlow<String?> = _identityError.asStateFlow()

    private var reclaimAttemptedForMissingAccount = false
    private var reclaimInProgress = false

    init {
        // Session-orphan recovery (v5): if the account row is absent for
        // this uid (fresh anonymous session after a refresh failure) or
        // loading it errors (uid mismatch after session swap), re-claim
        // the stored mobile number once — that restores the same
        // identity instead of leaving a blank profile.
        viewModelScope.launch {
            userAccount.collect { state ->
                when (state) {
                    is UiState.Success -> {
                        if (state.data != null) {
                            reclaimAttemptedForMissingAccount = false
                            _identityError.value = null
                        } else if (!reclaimAttemptedForMissingAccount) {
                            reclaimAttemptedForMissingAccount = true
                            reclaimIdentity()
                        }
                    }
                    is UiState.Error -> {
                        if (!reclaimAttemptedForMissingAccount) {
                            reclaimAttemptedForMissingAccount = true
                            reclaimIdentity()
                        }
                    }
                    is UiState.Loading -> Unit
                }
            }
        }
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
                    // Effective fare is the headline; base + add-on is
                    // the breakdown (v5 A-fix display rule).
                    val breakdown = if (offer.addOnFareRupees > 0.0) {
                        " (Rs ${offer.baseFareRupees.toInt()} + Rs ${offer.addOnFareRupees.toInt()} add-on)"
                    } else {
                        ""
                    }
                    _statusBanner.value =
                        "Accepted ${offer.platform.displayName} Rs ${offer.effectiveFareRupees.toInt()}$breakdown (logged to History)"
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

    fun setStatusBanner(message: String?) {
        _statusBanner.value = message
    }

    /**
     * Re-claims the stored mobile identity (v5): used by Home/Recharge
     * Retry and by automatic session-orphan recovery. Success refreshes
     * account data and, if the session uid changed, asks MainActivity
     * to re-key. Failure stays visible in [identityError] for retry.
     */
    fun reclaimIdentity() {
        if (reclaimInProgress) return
        reclaimInProgress = true
        viewModelScope.launch {
            try {
                val stored = prefsRepo.settingsFlow.first()
                if (stored.driverMobile.isBlank()) {
                    _identityError.value =
                        "No saved mobile number on this phone. Please log out and log in with your number."
                    return@launch
                }
                val result = repository.claimIdentity(
                    name = stored.driverName,
                    mobile = stored.driverMobile,
                    city = stored.driverCity
                )
                result.onSuccess { outcome ->
                    _identityError.value = null
                    prefsRepo.setDriverIdentity(
                        name = outcome.account.name.ifBlank { stored.driverName },
                        mobile = outcome.account.mobile ?: stored.driverMobile,
                        city = outcome.account.city.ifBlank { stored.driverCity }
                    )
                    if (outcome.account.shortId.isNotBlank()) {
                        prefsRepo.setCachedShortUserId(outcome.account.shortId)
                    }
                    if (outcome.sessionUid != currentUserId) {
                        onIdentityUidChanged?.invoke(outcome.sessionUid)
                    } else {
                        repository.requestRefresh()
                    }
                }.onFailure { err ->
                    _identityError.value = err.localizedMessage
                        ?: "Could not restore your profile. Check internet and tap Retry."
                }
            } finally {
                reclaimInProgress = false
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
            // Single source of truth (v5 L1): config.enabled drives
            // enforcement, the Ride Filters summary and its switch.
            // Apply + cache locally first (pendingSync) so enforcement
            // is immediate and survives offline/cold start.
            RideControlCoordinator.currentLocationFilter = config
            prefsRepo.cacheLocationFilter(config, pendingSync = true)
            val result = repository.saveLocationFilter(currentUserId, config)
            result.onSuccess {
                prefsRepo.cacheLocationFilter(config, pendingSync = false)
                _statusBanner.value = "Location filter saved (${config.city.ifBlank { "All cities" }})"
            }.onFailure { err ->
                // Kept locally + pending: the poll retries the save and
                // the config does not silently revert.
                _statusBanner.value =
                    "Location filter kept on this phone — server save failed, will retry. " +
                        (err.localizedMessage ?: "")
            }
        }
    }

    fun applyReferralCode(currentCode: String, friendCode: String) {
        viewModelScope.launch {
            val res = repository.applyFriendReferralCode(currentCode, friendCode)
            res.onSuccess { result ->
                _statusBanner.value = result.userMessage
                repository.requestRefresh()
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

    /**
     * Profile screen Save (v5): claim-based, so a number change claims
     * that number's identity. onResult(false, message) keeps the
     * entered values on screen with the error inline for retry.
     */
    fun updateProfile(name: String, mobile: String, city: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val res = repository.updateProfile(name, mobile, city)
            res.onSuccess { outcome ->
                _identityError.value = null
                prefsRepo.setDriverIdentity(
                    name = outcome.account.name.ifBlank { name },
                    mobile = outcome.account.mobile ?: mobile,
                    city = outcome.account.city.ifBlank { city }
                )
                if (outcome.account.shortId.isNotBlank()) {
                    prefsRepo.setCachedShortUserId(outcome.account.shortId)
                }
                if (outcome.sessionUid != currentUserId) {
                    onIdentityUidChanged?.invoke(outcome.sessionUid)
                } else {
                    repository.requestRefresh()
                }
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
