package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.domain.AppLanguage
import com.example.domain.AppStrings
import com.example.service.PermissionSnapshot
import com.example.service.PermissionStatusHelper

@Composable
fun OnboardingScreen(
    currentLanguage: AppLanguage,
    strings: AppStrings,
    permissions: PermissionSnapshot,
    onSelectLanguage: (AppLanguage) -> Unit,
    onRefreshPermissions: () -> Unit,
    onFinishOnboarding: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(1) }

    BackHandler(enabled = step > 1) {
        step -= 1
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (step > 1) {
                    TextButton(
                        onClick = { step -= 1 },
                        modifier = Modifier.testTag("onboarding_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.backLabel
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(if (step == 2) "Language" else strings.backLabel)
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                Text(
                    text = "Step $step of 4",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { step / 4f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            Spacer(Modifier.height(8.dp))

            when (step) {
                1 -> LanguagePickerStep(
                    selected = currentLanguage,
                    strings = strings,
                    onSelect = onSelectLanguage,
                    onContinue = { step = 2 }
                )
                2 -> WelcomeStep(
                    strings = strings,
                    onGetStarted = { step = 3 }
                )
                3 -> DisclosureStep(
                    strings = strings,
                    onAgree = { step = 4 }
                )
                4 -> PermissionsStep(
                    strings = strings,
                    permissions = permissions,
                    onRefreshPermissions = onRefreshPermissions,
                    onFinish = onFinishOnboarding
                )
            }
        }
    }
}

@Composable
private fun LanguagePickerStep(
    selected: AppLanguage,
    strings: AppStrings,
    onSelect: (AppLanguage) -> Unit,
    onContinue: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = strings.onboardingChooseLanguage,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = strings.onboardingChangeLater,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(AppLanguage.entries) { lang ->
                val isSelected = lang == selected
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_lang_${lang.code}")
                        .clickable { onSelect(lang) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = lang.nativeName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = lang.englishName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("onboarding_lang_continue")
        ) {
            Text(strings.continueLabel, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun WelcomeStep(
    strings: AppStrings,
    onGetStarted: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 20.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.azvi_logo),
                contentDescription = "Azvi Auto Clicker logo",
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Azvi Auto Clicker",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.welcomeByline,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = strings.sevenRidesFree,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(20.dp))
            AzviSectionCard {
                Text(
                    text = strings.welcomeDescription,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Ride acceptance is confirmation-only: Azvi alerts you with fare, pickup distance, Rs/km, and drop details, and only acts after you tap Confirm.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onGetStarted,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("onboarding_get_started")
        ) {
            Text(strings.getStarted, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun DisclosureStep(
    strings: AppStrings,
    onAgree: () -> Unit
) {
    val scrollState = rememberScrollState()
    var hasScrolledToEnd by rememberSaveable { mutableStateOf(false) }
    var isChecked by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(scrollState.value, scrollState.maxValue) {
        if (scrollState.maxValue > 0 && scrollState.value >= scrollState.maxValue - 24) {
            hasScrolledToEnd = true
        }
    }

    val disclosureSections = remember {
        listOf(
            "Hands-free interaction assistance" to
                "Azvi Auto Clicker can observe supported ride-app screens and perform the driver-confirmed actions you configure, only after you deliberately enable the Accessibility Service in Android system settings. Azvi never turns Accessibility on by itself.",
            "Real-time request analysis" to
                "The service reads visible ride offer details (fare, add-on amounts, pickup/drop locations, distances, and ride type labels) to compare incoming requests against your saved rules. When screen nodes cannot be read reliably, an on-device screenshot or OCR step may be used. Raw screen frames are never added to your ordinary Ride History records.",
            "Floating quick controls" to
                "If you allow Display Over Other Apps, Azvi shows a compact control bubble so you can check status, pause, resume, stop monitoring, or open the app without leaving your current screen.",
            "Service continuity" to
                "While monitoring is active, Android displays a persistent notification so the service remains reliable in the background. You stay in complete control and can pause or stop monitoring at any moment.",
            "Data privacy & responsible use" to
                "Azvi uses account, subscription, and authorised-device details to provide and secure your service. Confirmed ride summaries may be stored in your protected Ride History and cleared according to retention rules. Limited diagnostics may be sent to investigate reliability issues. Payment credentials are handled exclusively by the external payment provider on our website and are never stored by Azvi. Azvi never sells personal data and never uses Accessibility data for advertising.",
            "Use at your own risk" to
                "Azvi operates alongside third-party ride platforms whose terms may restrict or suspend accounts using automation tools. You use this product entirely at your own risk; AZVIRON TECHNOLOGIES is not liable for any account restriction, suspension, or loss. Always review every offer and keep usage within safe, human-like limits.",
            "Independent product" to
                "Azvi Auto Clicker is an independent driver-assistance product by AZVIRON TECHNOLOGIES. It is not affiliated with, sponsored by, or endorsed by Rapido, Ola, Uber, Bharat Taxi, Porter, inDrive, or any other ride platform. All platform names and trademarks belong to their respective owners.",
            "Your choices" to
                "Accessibility, notifications, screen capture, and overlay permissions remain OFF until you explicitly grant them in system settings, and you may revoke any permission anytime. Azvi automatically suspends screen reading and interaction around supported banking, UPI, and payment flows to protect sensitive information."
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = "Privacy disclosure",
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = strings.disclosureTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasScrolledToEnd) {
                "End reached. Tick the confirmation box below to continue."
            } else {
                "Please scroll to the end of this disclosure before agreeing."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (hasScrolledToEnd) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.height(10.dp))

        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                disclosureSections.forEachIndexed { idx, (title, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${idx + 1}. $title",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Text(
                    text = "End of Accessibility & Privacy Disclosure · AZVIRON TECHNOLOGIES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(enabled = hasScrolledToEnd) { isChecked = !isChecked }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = { if (hasScrolledToEnd) isChecked = it },
                enabled = hasScrolledToEnd,
                modifier = Modifier.testTag("disclosure_checkbox")
            )
            Text(
                text = strings.disclosureCheckbox,
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasScrolledToEnd) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onAgree,
            enabled = hasScrolledToEnd && isChecked,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("disclosure_agree_button")
        ) {
            Text(strings.agreeAndContinue, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PermissionsStep(
    strings: AppStrings,
    permissions: PermissionSnapshot,
    onRefreshPermissions: () -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = strings.permissionsTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = strings.permissionsSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PermissionRowCard(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility Service",
                subtitle = "Reads incoming ride cards and performs driver-confirmed taps only.",
                granted = permissions.accessibilityEnabled,
                onAction = { PermissionStatusHelper.openAccessibilitySettings(context) },
                testTag = "perm_accessibility_button"
            )
            PermissionRowCard(
                icon = Icons.Filled.Layers,
                title = "Display over other apps",
                subtitle = "Shows the floating control bubble and confirmation alert.",
                granted = permissions.overlayEnabled,
                onAction = { PermissionStatusHelper.openOverlaySettings(context) },
                testTag = "perm_overlay_button"
            )
            PermissionRowCard(
                icon = Icons.Filled.NotificationsActive,
                title = "Notifications",
                subtitle = "Keeps monitoring status visible and alerts you of matching rides.",
                granted = permissions.notificationsEnabled,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionStatusHelper.openNotificationSettings(context)
                    }
                },
                testTag = "perm_notifications_button"
            )
            PermissionRowCard(
                icon = Icons.Filled.BatteryChargingFull,
                title = "Battery Optimization",
                subtitle = "Prevents Android from pausing monitoring in the background.",
                granted = permissions.batteryUnrestricted,
                onAction = { PermissionStatusHelper.openBatteryOptimizationSettings(context) },
                testTag = "perm_battery_button"
            )
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("onboarding_finish_button")
        ) {
            Text(strings.finishLabel, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit,
    testTag: String
) {
    AzviSectionCard(
        borderColor = if (granted) {
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (granted) {
                StatusPill(text = "Allowed", isActive = true)
            } else {
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(testTag)
                ) {
                    Text("Allow")
                }
            }
        }
    }
}
