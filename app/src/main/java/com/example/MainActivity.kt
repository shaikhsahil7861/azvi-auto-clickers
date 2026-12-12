package com.example

import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.AppPreferencesRepository
import com.example.data.AzviRepository
import com.example.data.SupabaseBridge
import com.example.data.attemptAutoSignIn
import com.example.domain.LocalizedStrings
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
import com.example.ui.RechargeScreen
import com.example.ui.ReferScreen
import com.example.ui.RideConfirmationDialog
import com.example.ui.RulesScreen
import com.example.ui.SettingsScreen
import com.example.ui.TeachAcceptScreen
import com.example.ui.theme.AzviTheme
import com.example.viewmodel.AppSettingsViewModel
import com.example.viewmodel.DriverSessionViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private object AzviRoutes {
    const val HOME = "home"
    const val RULES = "rules"
    const val HISTORY = "history"
    const val REFER = "refer"
    const val SETTINGS = "settings"
    const val RECHARGE = "recharge"
    const val LOCATION_FILTER = "location_filter"
    const val TEACH_ACCEPT = "teach_accept"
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
    val scope = rememberCoroutineScope()

    val appSettingsViewModel: AppSettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AppSettingsViewModel(AppPreferencesRepository(app.applicationContext))
            }
        }
    )

    val localSettings by appSettingsViewModel.settings.collectAsStateWithLifecycle()
    val permissions by appSettingsViewModel.permissions.collectAsStateWithLifecycle()
    val strings = remember(localSettings.language) { LocalizedStrings.get(localSettings.language) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        appSettingsViewModel.refreshPermissions(context)
        attemptAutoSignIn(
            context = context,
            credentialManager = CredentialManager.create(context),
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = {},
            scope = scope
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        appSettingsViewModel.refreshPermissions(context)
    }

    var pendingProfileHintEmail by remember { mutableStateOf<String?>(null) }
    var pendingProfileHintMobile by remember { mutableStateOf<String?>(null) }
    var pendingProfileHintReferral by remember { mutableStateOf<String?>(null) }
    var authLegalOverlay by remember { mutableStateOf<String?>(null) }

    val layoutDirection = if (localSettings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        AzviTheme(themeMode = localSettings.themeMode) {
            if (!localSettings.onboardingCompleted) {
                OnboardingScreen(
                    currentLanguage = localSettings.language,
                    strings = strings,
                    permissions = permissions,
                    onSelectLanguage = { appSettingsViewModel.setLanguage(it) },
                    onRefreshPermissions = { appSettingsViewModel.refreshPermissions(context) },
                    onFinishOnboarding = { appSettingsViewModel.completeOnboarding() }
                )
            } else if (currentUser == null) {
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
                        onGoogleSignIn = { emailHint, mobileHint, referralHint, onError, onDone ->
                            pendingProfileHintEmail = emailHint.takeIf { it.isNotBlank() }
                            pendingProfileHintMobile = mobileHint
                            pendingProfileHintReferral = referralHint
                            appSettingsViewModel.signInWithGoogle(
                                context = context,
                                onError = onError,
                                onCancelled = onDone,
                                onSuccess = {
                                    currentUser = Firebase.auth.currentUser
                                    onDone()
                                }
                            )
                        },
                        onOpenTerms = { authLegalOverlay = AzviRoutes.TERMS },
                        onOpenPrivacy = { authLegalOverlay = AzviRoutes.PRIVACY }
                    )
                }
            } else {
                val uid = currentUser!!.uid
                val userEmail = currentUser?.email.orEmpty().ifBlank { pendingProfileHintEmail.orEmpty() }
                key(uid) {
                    AuthenticatedAzviApp(
                        uid = uid,
                        userEmail = userEmail,
                        initialMobile = pendingProfileHintMobile,
                        initialReferral = pendingProfileHintReferral,
                        appSettingsViewModel = appSettingsViewModel,
                        onClearPendingHints = {
                            pendingProfileHintMobile = null
                            pendingProfileHintReferral = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedAzviApp(
    uid: String,
    userEmail: String,
    initialMobile: String?,
    initialReferral: String?,
    appSettingsViewModel: AppSettingsViewModel,
    onClearPendingHints: () -> Unit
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
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                DriverSessionViewModel(
                    repository = AzviRepository(db),
                    prefsRepo = AppPreferencesRepository(app.applicationContext),
                    supabaseBridge = SupabaseBridge(),
                    currentUserId = uid
                )
            }
        }
    )

    val accountState by sessionViewModel.userAccount.collectAsStateWithLifecycle()
    val ridesState by sessionViewModel.acceptedRides.collectAsStateWithLifecycle()
    val referralsState by sessionViewModel.referrals.collectAsStateWithLifecycle()
    val locationFilter by sessionViewModel.locationFilter.collectAsStateWithLifecycle()
    val statusBanner by sessionViewModel.statusBanner.collectAsStateWithLifecycle()

    val monitoringRunning by RideControlCoordinator.monitoringRunning.collectAsStateWithLifecycle()
    val helperRunning by RideControlCoordinator.helperRunning.collectAsStateWithLifecycle()
    val pendingOffer by RideControlCoordinator.pendingConfirmationOffer.collectAsStateWithLifecycle()

    val account = (accountState as? UiState.Success)?.data

    LaunchedEffect(uid) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        sessionViewModel.initializeAccountProfile(
            email = userEmail,
            mobile = initialMobile,
            referredByCode = initialReferral,
            deviceId = deviceId
        )
        onClearPendingHints()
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
            NavHost(
                navController = navController,
                startDestination = AzviRoutes.HOME
            ) {
                composable(AzviRoutes.HOME) {
                    HomeScreen(
                        strings = strings,
                        account = account,
                        filter = localSettings.rideFilterConfig,
                        locationFilter = locationFilter,
                        permissions = permissions,
                        helperRunning = helperRunning,
                        monitoringRunning = monitoringRunning,
                        statusBanner = statusBanner,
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
                        onUpdateFilter = { appSettingsViewModel.saveRideFilter(it) },
                        onOpenPlans = { navController.navigate(AzviRoutes.RECHARGE) },
                        onOpenLocationFilter = { navController.navigate(AzviRoutes.LOCATION_FILTER) },
                        onOpenRideTypes = {
                            navController.navigate(AzviRoutes.RULES) {
                                popUpTo(AzviRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenHelperSetup = { navController.navigate(AzviRoutes.HELPER_SETUP) },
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
                        email = userEmail,
                        localSettings = localSettings,
                        monitoringRunning = monitoringRunning,
                        onOpenPlans = { navController.navigate(AzviRoutes.RECHARGE) },
                        onOpenFilters = {
                            navController.navigate(AzviRoutes.HOME) {
                                popUpTo(AzviRoutes.HOME) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onSelectTheme = { appSettingsViewModel.setThemeMode(it) },
                        onSelectLanguage = { appSettingsViewModel.setLanguage(it) },
                        onSelectAcceptSpeed = { appSettingsViewModel.setAcceptSpeed(it) },
                        onToggleSafeMode = { appSettingsViewModel.setSafeMode(it) },
                        onOpenTeachAccept = { navController.navigate(AzviRoutes.TEACH_ACCEPT) },
                        onToggleFloatingWidget = { appSettingsViewModel.setShowFloatingWidget(it, context) },
                        onChangeWidgetAlpha = { appSettingsViewModel.setWidgetIdleAlpha(it) },
                        onUpdateVoiceSettings = { en, readFare ->
                            appSettingsViewModel.setVoiceAssistant(en, readFare)
                        },
                        onOpenHelperSetup = { navController.navigate(AzviRoutes.HELPER_SETUP) },
                        onToggleHideDebugBanking = { appSettingsViewModel.setHideDebuggingFromBanking(it) },
                        onOpenAbout = { navController.navigate(AzviRoutes.ABOUT) },
                        onLogOut = { appSettingsViewModel.signOut(context) }
                    )
                }

                composable(AzviRoutes.RECHARGE) {
                    RechargeScreen(
                        strings = strings,
                        account = account,
                        cachedShortUserId = localSettings.cachedShortUserId,
                        isLoadingAccount = accountState is UiState.Loading,
                        onRetryConnect = {
                            val devId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
                            sessionViewModel.initializeAccountProfile(userEmail, null, null, devId)
                        },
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

                composable(AzviRoutes.TEACH_ACCEPT) {
                    TeachAcceptScreen(
                        teachPoints = localSettings.teachAcceptPoints,
                        onSavePoint = { appSettingsViewModel.saveTeachAcceptPoint(it) },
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

    pendingOffer?.let { offer ->
        RideConfirmationDialog(
            offer = offer,
            strings = strings,
            onConfirm = { sessionViewModel.confirmAndAcceptPendingOffer(account) },
            onSkip = { sessionViewModel.dismissPendingOffer() }
        )
    }
}

private fun azviTermsParagraphs() = listOf(
    "Azvi Auto Clicker is an independent driver-assistance utility published by AZVIRON TECHNOLOGIES. It is not affiliated with or endorsed by any ride platform.",
    "Confirmation-Only Operation: Azvi evaluates incoming ride offers against your configured filters and displays a confirmation prompt. Azvi never accepts rides on its own without your 1-tap Confirm action.",
    "Free Trial & Subscriptions: New drivers receive 7 free accepted rides. Additional bonus rides may be earned through Refer & Earn (3 free rides per friend). Plans (Normal Rs 9/day, Rs 49/week, Rs 149/month; Premium Rs 15/day, Rs 75/week, Rs 200/month) are purchased via Razorpay on the Azvi website.",
    "Use at Your Own Risk: Third-party ride apps may restrict automation tools. You remain solely responsible for your ride-app account and road safety."
)

private fun azviPrivacyParagraphs() = listOf(
    "AZVIRON TECHNOLOGIES respects driver privacy. Accessibility and overlay permissions remain off until explicitly enabled by you in Android system settings.",
    "Ride Details & History: Only parsed summaries of confirmed accepted rides are stored in your protected Ride History. Raw screen frames are never added to ordinary history records.",
    "Location Privacy: Location filter preferences stay under your account settings, and location is never continuously tracked or sold.",
    "Payments: All plan payments are processed via Razorpay on our website in Chrome Custom Tabs. Azvi never collects or stores card, UPI PIN, or banking credentials, and disables screen reading around payment flows."
)
