package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.AppPreferencesRepository
import com.example.data.AzviRepository
import com.example.data.SharedPreferencesSessionStore
import com.example.data.SupabaseBridge
import com.example.domain.LocalizedStrings
import com.example.domain.PlanTier
import com.example.domain.RideStamp
import com.example.domain.todayStats
import com.example.service.RideControlCoordinator
import com.example.ui.AboutScreen
import com.example.ui.AuthScreen
import com.example.ui.HelperSetupScreen
import com.example.ui.HistoryScreen
import com.example.ui.HomeScreen
import com.example.ui.LegalDocumentScreen
import com.example.ui.LocationFilterScreen
import com.example.ui.OfferLogScreen
import com.example.ui.OnboardingScreen
import com.example.ui.PermissionsScreen
import com.example.ui.ProfileScreen
import com.example.ui.RechargeScreen
import com.example.ui.ReferScreen
import com.example.ui.RideConfirmationDialog
import com.example.ui.RideFiltersScreen
import com.example.ui.RulesScreen
import com.example.ui.ScannerPaymentScreen
import com.example.ui.SettingsScreen
import com.example.ui.UtrScreen
import com.example.ui.theme.AzviTheme
import com.example.viewmodel.AppSettingsViewModel
import com.example.viewmodel.DriverSessionViewModel
import com.example.viewmodel.UiState
private object AzviRoutes {
    const val HOME = "home"
    const val RULES = "rules"
    const val HISTORY = "history"
    const val REFER = "refer"
    const val SETTINGS = "settings"
    const val RECHARGE = "recharge"
    const val SCANNER_PAYMENT = "scanner_payment"
    const val UTR = "utr"
    const val PROFILE = "profile"
    const val RIDE_FILTERS = "ride_filters"
    const val LOCATION_FILTER = "location_filter"
    const val PERMISSIONS = "permissions"
    const val HELPER_SETUP = "helper_setup"
    const val OFFER_LOG = "offer_log"
    const val ABOUT = "about"
    const val TERMS = "terms"
    const val PRIVACY = "privacy"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AzviRootApp()
        }
    }
}

@Composable
fun AzviRootApp() {
    val context = LocalContext.current

    val appSettingsViewModel: AppSettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AppSettingsViewModel(AppPreferencesRepository(app.applicationContext))
            }
        }
    )

    val localSettings by appSettingsViewModel.settings.collectAsStateWithLifecycle()
    val strings = remember(localSettings.language) { LocalizedStrings.get(localSettings.language) }

    // v5 number-based permanent identity: the mobile number stored in
    // DataStore is the identity. Every app start re-claims it
    // (claim_mobile_identity) before Home — restoring the same
    // profile/plan/history even if the anonymous session died or the
    // app was reinstalled (driver re-enters the number once). No stored
    // number -> login screen; a blank profile is never inserted.
    val sessionStore = remember { SharedPreferencesSessionStore(context.applicationContext) }
    var currentUid by remember { mutableStateOf<String?>(null) }
    var restoring by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var useDifferentNumber by remember { mutableStateOf(false) }
    var loginNotice by remember { mutableStateOf<String?>(null) }
    var authLegalOverlay by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        appSettingsViewModel.refreshPermissions(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        appSettingsViewModel.refreshPermissions(context)
    }

    LaunchedEffect(
        localSettings.settingsLoaded,
        localSettings.onboardingCompleted,
        localSettings.driverMobile,
        currentUid,
        useDifferentNumber,
        restoreError
    ) {
        if (localSettings.settingsLoaded &&
            localSettings.onboardingCompleted &&
            localSettings.driverMobile.isNotBlank() &&
            currentUid == null &&
            !useDifferentNumber &&
            !restoring &&
            restoreError == null
        ) {
            restoring = true
            appSettingsViewModel.restoreIdentity(
                context = context,
                onError = { message ->
                    restoring = false
                    restoreError = message
                },
                onSuccess = { uid ->
                    restoring = false
                    currentUid = uid
                }
            )
        }
    }

    val layoutDirection = if (localSettings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        AzviTheme(themeMode = localSettings.themeMode) {
            when {
                !localSettings.settingsLoaded -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                }
                !localSettings.onboardingCompleted -> {
                    OnboardingScreen(
                        currentLanguage = localSettings.language,
                        strings = strings,
                        onSelectLanguage = { appSettingsViewModel.setLanguage(it) },
                        onFinishOnboarding = { appSettingsViewModel.completeOnboarding() }
                    )
                }
                currentUid != null -> {
                    val uid = currentUid!!
                    key(uid) {
                        AuthenticatedAzviApp(
                            uid = uid,
                            sessionStore = sessionStore,
                            appSettingsViewModel = appSettingsViewModel,
                            loginNotice = loginNotice,
                            onConsumeLoginNotice = { loginNotice = null },
                            onIdentityUidChanged = { newUid -> currentUid = newUid },
                            onSignOut = {
                                // Clears session + stored identity, then
                                // back to the Name + Mobile + City login.
                                appSettingsViewModel.signOut(context) {
                                    currentUid = null
                                    useDifferentNumber = false
                                    restoreError = null
                                }
                            }
                        )
                    }
                }
                localSettings.driverMobile.isBlank() || useDifferentNumber -> {
                    when (authLegalOverlay) {
                        AzviRoutes.TERMS -> LegalDocumentScreen(
                            title = "Terms of Service",
                            bodyParagraphs = azviTermsParagraphs(),
                            onBack = { authLegalOverlay = null }
                        )
                        AzviRoutes.PRIVACY -> LegalDocumentScreen(
                            title = "Privacy Policy",
                            bodyParagraphs = azviPrivacyParagraphs(),
                            onBack = { authLegalOverlay = null }
                        )
                        else -> AuthScreen(
                            strings = strings,
                            initialName = localSettings.driverName,
                            initialMobile = localSettings.driverMobile,
                            initialCity = localSettings.driverCity,
                            onContinue = { name, mobile, city, referralCode, onError, onDone ->
                                appSettingsViewModel.loginWithMobileIdentity(
                                    context = context,
                                    name = name,
                                    mobile = mobile,
                                    city = city,
                                    referralCode = referralCode,
                                    onError = onError,
                                    onSuccess = { uid, referralMessage ->
                                        loginNotice = referralMessage
                                        useDifferentNumber = false
                                        restoreError = null
                                        currentUid = uid
                                        onDone()
                                    }
                                )
                            },
                            onOpenTerms = { authLegalOverlay = AzviRoutes.TERMS },
                            onOpenPrivacy = { authLegalOverlay = AzviRoutes.PRIVACY }
                        )
                    }
                }
                else -> {
                    // Stored number present: restoring identity (or a
                    // visible, retryable restore failure).
                    IdentityRestoreScreen(
                        errorMessage = restoreError,
                        onRetry = { restoreError = null },
                        onUseDifferentNumber = {
                            restoreError = null
                            useDifferentNumber = true
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun IdentityRestoreScreen(
    errorMessage: String?,
    onRetry: () -> Unit,
    onUseDifferentNumber: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            if (errorMessage == null) {
                androidx.compose.material3.CircularProgressIndicator()
                Text(
                    text = "Restoring your Azvi account…",
                    modifier = Modifier.padding(top = 16.dp)
                )
            } else {
                Text(
                    text = errorMessage,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.error
                )
                androidx.compose.material3.Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .testTag("identity_restore_retry_button")
                ) {
                    Text("Retry")
                }
                androidx.compose.material3.TextButton(
                    onClick = onUseDifferentNumber,
                    modifier = Modifier.testTag("identity_use_different_number_button")
                ) {
                    Text("Use a different number")
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedAzviApp(
    uid: String,
    sessionStore: SharedPreferencesSessionStore,
    appSettingsViewModel: AppSettingsViewModel,
    loginNotice: String?,
    onConsumeLoginNotice: () -> Unit,
    onIdentityUidChanged: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val localSettings by appSettingsViewModel.settings.collectAsStateWithLifecycle()
    val permissions by appSettingsViewModel.permissions.collectAsStateWithLifecycle()
    val strings = remember(localSettings.language) { LocalizedStrings.get(localSettings.language) }

    val sessionViewModel: DriverSessionViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                // v1.5.7: Supabase only. Config comes from .env via the
                // Secrets Gradle plugin (SUPABASE_URL / SUPABASE_ANON_KEY);
                // placeholders in .env.example until Sk adds the real values.
                val supabaseBridge = SupabaseBridge(
                    supabaseUrl = BuildConfig.SUPABASE_URL,
                    supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY,
                    sessionStore = sessionStore
                )
                DriverSessionViewModel(
                    repository = AzviRepository(supabaseBridge),
                    prefsRepo = AppPreferencesRepository(app.applicationContext),
                    currentUserId = uid,
                    initialLocationFilter = localSettings.locationFilterCache,
                    initialLocationFilterPendingSync = localSettings.locationFilterPendingSync
                )
            }
        }
    )

    val accountState by sessionViewModel.userAccount.collectAsStateWithLifecycle()
    val ridesState by sessionViewModel.acceptedRides.collectAsStateWithLifecycle()
    val referralsState by sessionViewModel.referrals.collectAsStateWithLifecycle()
    val paymentsState by sessionViewModel.payments.collectAsStateWithLifecycle()
    val locationFilter by sessionViewModel.locationFilter.collectAsStateWithLifecycle()
    val statusBanner by sessionViewModel.statusBanner.collectAsStateWithLifecycle()
    val identityError by sessionViewModel.identityError.collectAsStateWithLifecycle()

    val monitoringRunning by RideControlCoordinator.monitoringRunning.collectAsStateWithLifecycle()
    val helperRunning by RideControlCoordinator.helperRunning.collectAsStateWithLifecycle()
    val pendingOffer by RideControlCoordinator.pendingConfirmationOffer.collectAsStateWithLifecycle()
    val overlayPromptShowing by RideControlCoordinator.overlayPromptShowing.collectAsStateWithLifecycle()

    val account = (accountState as? UiState.Success)?.data
    val payments = (paymentsState as? UiState.Success)?.data.orEmpty()

    // Today's accepted count + earnings from confirmed rides only
    // (History holds rides actually accepted in the ride app; missed offers never recorded).
    val today = remember(ridesState) {
        val rides = (ridesState as? UiState.Success)?.data.orEmpty()
        todayStats(
            rides = rides.map { RideStamp(it.confirmedAt ?: it.createdAt, it.effectiveFareRupees) },
            nowMillis = System.currentTimeMillis()
        )
    }

    // Re-fetch account / rides / referrals on Home resume so a plan
    // activated on the website shows up without waiting for the 30 s poll.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        sessionViewModel.refreshAccount()
    }

    // Referral result from login (if a code was entered) shows once on Home.
    LaunchedEffect(loginNotice) {
        if (!loginNotice.isNullOrBlank()) {
            sessionViewModel.setStatusBanner(loginNotice)
            onConsumeLoginNotice()
        }
    }

    DisposableEffect(sessionViewModel, onIdentityUidChanged) {
        sessionViewModel.onIdentityUidChanged = onIdentityUidChanged
        onDispose { sessionViewModel.onIdentityUidChanged = null }
    }

    // Force monitoring off if plan ends and free/bonus rides are used up
    LaunchedEffect(account?.hasUsableAccess, account?.planActive) {
        if (account != null && !account.hasUsableAccess && monitoringRunning) {
            sessionViewModel.toggleMonitoring(
                enabled = false,
                account = account,
                currentFilter = localSettings.rideFilterConfig,
                showFloatingWidget = localSettings.showFloatingWidget,
                context = context
            )
        }
    }

    DisposableEffect(account, localSettings.rideFilterConfig, localSettings.showFloatingWidget) {
        RideControlCoordinator.onToggleMonitoringFromOverlay = { next ->
            sessionViewModel.toggleMonitoring(
                enabled = next,
                account = account,
                currentFilter = localSettings.rideFilterConfig,
                showFloatingWidget = localSettings.showFloatingWidget,
                context = context
            )
        }
        RideControlCoordinator.onStopServiceFromOverlay = {
            sessionViewModel.toggleMonitoring(
                enabled = false,
                account = account,
                currentFilter = localSettings.rideFilterConfig,
                showFloatingWidget = localSettings.showFloatingWidget,
                context = context
            )
        }
        onDispose {
            RideControlCoordinator.onToggleMonitoringFromOverlay = null
            RideControlCoordinator.onStopServiceFromOverlay = null
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AzviRoutes.HOME

    val bottomTabs = remember(strings) {
        listOf(
            BottomTab(AzviRoutes.HOME, strings.navHome, Icons.Filled.Home, "nav_home"),
            BottomTab(AzviRoutes.RULES, strings.navRules, Icons.AutoMirrored.Filled.Rule, "nav_rules"),
            BottomTab(AzviRoutes.HISTORY, strings.navHistory, Icons.Filled.History, "nav_history"),
            BottomTab(AzviRoutes.REFER, strings.navRefer, Icons.Filled.CardGiftcard, "nav_refer"),
            BottomTab(AzviRoutes.SETTINGS, strings.navSettings, Icons.Filled.Settings, "nav_settings")
        )
    }
    val showBottomBar = bottomTabs.any { it.route == currentRoute }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(AzviRoutes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Animated screen transitions (UI v2): forward slides in from
            // the right, back slides out to the right, always with a fade.
            NavHost(
                navController = navController,
                startDestination = AzviRoutes.HOME,
                enterTransition = {
                    slideInHorizontally(animationSpec = tween(320)) { it / 3 } +
                        fadeIn(animationSpec = tween(320))
                },
                exitTransition = {
                    slideOutHorizontally(animationSpec = tween(320)) { -it / 4 } +
                        fadeOut(animationSpec = tween(320))
                },
                popEnterTransition = {
                    slideInHorizontally(animationSpec = tween(320)) { -it / 4 } +
                        fadeIn(animationSpec = tween(320))
                },
                popExitTransition = {
                    slideOutHorizontally(animationSpec = tween(320)) { it / 3 } +
                        fadeOut(animationSpec = tween(320))
                }
            ) {
                composable(AzviRoutes.HOME) {
                    // Bottom-tab destinations navigate like tab taps so the
                    // back stack stays clean; secondary screens push normally.
                    fun openTab(route: String) {
                        navController.navigate(route) {
                            popUpTo(AzviRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    HomeScreen(
                        strings = strings,
                        account = account,
                        filter = localSettings.rideFilterConfig,
                        permissions = permissions,
                        monitoringRunning = monitoringRunning,
                        statusBanner = statusBanner,
                        identityError = identityError,
                        onRetryIdentity = { sessionViewModel.reclaimIdentity() },
                        todayAcceptedCount = today.acceptedCount,
                        todayEarningsRupees = today.earningsRupees,
                        onDismissBanner = { sessionViewModel.clearBanner() },
                        onToggleMonitoring = { next ->
                            sessionViewModel.toggleMonitoring(
                                enabled = next,
                                account = account,
                                currentFilter = localSettings.rideFilterConfig,
                                showFloatingWidget = localSettings.showFloatingWidget,
                                context = context
                            )
                        },
                        onOpenRules = { openTab(AzviRoutes.RULES) },
                        onOpenRideFilters = { navController.navigate(AzviRoutes.RIDE_FILTERS) },
                        onOpenPlans = { navController.navigate(AzviRoutes.RECHARGE) },
                        onOpenUtr = { navController.navigate(AzviRoutes.UTR) },
                        onOpenHistory = { openTab(AzviRoutes.HISTORY) },
                        onOpenProfile = { navController.navigate(AzviRoutes.PROFILE) },
                        onOpenRefer = { openTab(AzviRoutes.REFER) },
                        onOpenSettings = { openTab(AzviRoutes.SETTINGS) },
                        onOpenPermissions = { navController.navigate(AzviRoutes.PERMISSIONS) }
                    )
                }

                composable(AzviRoutes.RULES) {
                    RulesScreen(
                        filter = localSettings.rideFilterConfig,
                        locationFilter = locationFilter,
                        onUpdateFilter = { appSettingsViewModel.saveRideFilter(it) },
                        onEvaluateSampleCard = { rawText, platform ->
                            sessionViewModel.evaluateRideCardSample(
                                rawText = rawText,
                                platform = platform,
                                filter = localSettings.rideFilterConfig,
                                locFilter = locationFilter
                            )
                        }
                    )
                }

                composable(AzviRoutes.HISTORY) {
                    HistoryScreen(
                        strings = strings,
                        ridesState = ridesState,
                        onOpenHiddenOfferLog = { navController.navigate(AzviRoutes.OFFER_LOG) }
                    )
                }

                composable(AzviRoutes.REFER) {
                    ReferScreen(
                        strings = strings,
                        account = account,
                        cachedShortUserId = localSettings.cachedShortUserId,
                        referralsState = referralsState,
                        onApplyFriendCode = { code ->
                            val myCode = account?.referralCode ?: localSettings.cachedShortUserId
                            sessionViewModel.applyReferralCode(myCode, code)
                        }
                    )
                }

                composable(AzviRoutes.SETTINGS) {
                    SettingsScreen(
                        strings = strings,
                        account = account,
                        email = "",
                        localSettings = localSettings,
                        monitoringRunning = monitoringRunning,
                        onOpenProfile = { navController.navigate(AzviRoutes.PROFILE) },
                        onOpenPlans = { navController.navigate(AzviRoutes.RECHARGE) },
                        onOpenFilters = { navController.navigate(AzviRoutes.RIDE_FILTERS) },
                        onSelectTheme = { appSettingsViewModel.setThemeMode(it) },
                        onSelectLanguage = { appSettingsViewModel.setLanguage(it) },
                        onToggleAlertSound = { appSettingsViewModel.setAlertSoundEnabled(it) },
                        onToggleAlertVibration = { appSettingsViewModel.setAlertVibrationEnabled(it) },
                        onToggleFloatingWidget = { appSettingsViewModel.setShowFloatingWidget(it, context) },
                        onChangeWidgetAlpha = { appSettingsViewModel.setWidgetIdleAlpha(it) },
                        onUpdateVoiceSettings = { en, readFare ->
                            appSettingsViewModel.setVoiceAssistant(en, readFare)
                        },
                        onOpenHelperSetup = { navController.navigate(AzviRoutes.HELPER_SETUP) },
                        onToggleHideDebugBanking = { appSettingsViewModel.setHideDebuggingFromBanking(it) },
                        onOpenAbout = { navController.navigate(AzviRoutes.ABOUT) },
                        onLogOut = onSignOut
                    )
                }

                composable(AzviRoutes.RECHARGE) {
                    RechargeScreen(
                        strings = strings,
                        account = account,
                        cachedShortUserId = localSettings.cachedShortUserId,
                        isLoadingAccount = accountState is UiState.Loading,
                        onRetryConnect = {
                            sessionViewModel.reclaimIdentity()
                            sessionViewModel.refreshAccount()
                        },
                        onSelectPlan = { plan ->
                            navController.navigate("${AzviRoutes.SCANNER_PAYMENT}/${plan.id}")
                        },
                        onOpenUtr = { navController.navigate(AzviRoutes.UTR) },
                        onBack = { navController.popBackStack() }
                    )
                }

                // Scanner (QR) payment: plan selected on Recharge -> QR +
                // exact amount -> UTR Daalo with the plan preselected and
                // UTR submission mandatory.
                composable(
                    route = "${AzviRoutes.SCANNER_PAYMENT}/{planId}",
                    arguments = listOf(navArgument("planId") { type = NavType.StringType })
                ) { entry ->
                    val plan = PlanTier.fromId(entry.arguments?.getString("planId").orEmpty())
                    ScannerPaymentScreen(
                        strings = strings,
                        plan = plan,
                        shortUserId = account?.shortId?.takeIf { it.isNotBlank() }
                            ?: localSettings.cachedShortUserId,
                        onPaymentDone = { paidPlan ->
                            navController.navigate(
                                "${AzviRoutes.UTR}?planId=${paidPlan.id}&mandatory=true"
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = "${AzviRoutes.UTR}?planId={planId}&mandatory={mandatory}",
                    arguments = listOf(
                        navArgument("planId") {
                            type = NavType.StringType
                            defaultValue = PlanTier.NORMAL_MONTH.id
                        },
                        navArgument("mandatory") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    UtrScreen(
                        strings = strings,
                        payments = payments,
                        onSubmitUtr = { utr, plan, onResult ->
                            sessionViewModel.submitUtr(utr, plan, onResult)
                        },
                        onBack = { navController.popBackStack() },
                        initialPlan = PlanTier.fromId(
                            entry.arguments?.getString("planId").orEmpty()
                        ),
                        utrMandatory = entry.arguments?.getBoolean("mandatory") ?: false
                    )
                }

                composable(AzviRoutes.PROFILE) {
                    ProfileScreen(
                        strings = strings,
                        account = account,
                        cachedShortUserId = localSettings.cachedShortUserId,
                        onSaveProfile = { name, mobile, city, onResult ->
                            sessionViewModel.updateProfile(name, mobile, city, onResult)
                        },
                        onOpenRefer = {
                            navController.navigate(AzviRoutes.REFER) {
                                popUpTo(AzviRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onSignOut = onSignOut,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.RIDE_FILTERS) {
                    RideFiltersScreen(
                        strings = strings,
                        filter = localSettings.rideFilterConfig,
                        locationFilter = locationFilter,
                        permissions = permissions,
                        helperRunning = helperRunning,
                        onUpdateFilter = { appSettingsViewModel.saveRideFilter(it) },
                        onToggleLocationFilter = { enabled ->
                            sessionViewModel.saveLocationFilter(
                                locationFilter.copy(enabled = enabled)
                            )
                        },
                        onOpenLocationFilter = { navController.navigate(AzviRoutes.LOCATION_FILTER) },
                        onOpenRideTypes = {
                            navController.navigate(AzviRoutes.RULES) {
                                popUpTo(AzviRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenHelperSetup = { navController.navigate(AzviRoutes.HELPER_SETUP) },
                        onOpenPermissions = { navController.navigate(AzviRoutes.PERMISSIONS) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.LOCATION_FILTER) {
                    LocationFilterScreen(
                        strings = strings,
                        initialConfig = locationFilter,
                        onSave = { config -> sessionViewModel.saveLocationFilter(config) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.PERMISSIONS) {
                    PermissionsScreen(
                        permissions = permissions,
                        onRefreshPermissions = { appSettingsViewModel.refreshPermissions(context) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.HELPER_SETUP) {
                    HelperSetupScreen(
                        helperConfigured = localSettings.azviHelperConfigured,
                        onToggleConfigured = { appSettingsViewModel.setHelperConfigured(it) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.OFFER_LOG) {
                    OfferLogScreen(
                        entries = localSettings.debugOfferLog,
                        onClear = { appSettingsViewModel.clearDebugOfferLog() },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.ABOUT) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }

                composable(AzviRoutes.TERMS) {
                    LegalDocumentScreen(
                        title = "Terms of Service",
                        bodyParagraphs = azviTermsParagraphs(),
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AzviRoutes.PRIVACY) {
                    LegalDocumentScreen(
                        title = "Privacy Policy",
                        bodyParagraphs = azviPrivacyParagraphs(),
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }

    // In-app fallback alert — the full-screen overlay alert over the
    // ride app is primary; show this only when the overlay is not on
    // screen (e.g. overlay permission missing). CONFIRM only opens the
    // ride app; the driver taps Accept himself.
    if (!overlayPromptShowing) {
        pendingOffer?.let { offer ->
            RideConfirmationDialog(
                offer = offer,
                strings = strings,
                onConfirm = { sessionViewModel.confirmPendingOffer(context) },
                onSkip = { sessionViewModel.dismissPendingOffer() }
            )
        }
    }
}

private fun azviTermsParagraphs() = listOf(
    "Azvi Auto Clicker is an independent driver-assistance utility published by AZVIRON TECHNOLOGIES. It is not affiliated with or endorsed by any ride platform.",
    "Alert + Driver Confirm Operation: Azvi evaluates incoming ride offers against your configured filters and displays a full-screen alert for matching offers. Azvi alerts you. You confirm the ride. Azvi never taps Accept or any button inside a ride app — CONFIRM only opens the ride app so you can tap Accept yourself.",
    "Free Trial & Subscriptions: New drivers receive 7 free accepted rides. Additional bonus rides may be earned through Refer & Earn (3 free rides per friend). Plans (Normal Rs 9/day, Rs 49/week, Rs 149/month; Premium Rs 15/day, Rs 75/week, Rs 200/month) are purchased via Razorpay on the Azvi website.",
    "Use at Your Own Risk: Third-party ride apps may restrict automation tools. You remain solely responsible for your ride-app account and road safety."
)

private fun azviPrivacyParagraphs() = listOf(
    "AZVIRON TECHNOLOGIES respects driver privacy. Accessibility and overlay permissions remain off until explicitly enabled by you in Android system settings.",
    "Ride Details & History: Only parsed summaries of rides actually accepted in the ride app are stored in your protected Ride History. Missed, skipped or expired offers are never recorded. Raw screen frames are never added to ordinary history records.",
    "Location Privacy: Location filter preferences stay under your account settings, and location is never continuously tracked or sold.",
    "Payments: All plan payments are processed via Razorpay on our website in Chrome Custom Tabs. Azvi never collects or stores card, UPI PIN, or banking credentials, and disables screen reading around payment flows."
)
