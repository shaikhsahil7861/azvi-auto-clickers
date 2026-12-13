package com.example.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.LocalAppSettings
import com.example.data.UserAccountDoc
import com.example.domain.AppLanguage
import com.example.domain.AppStrings
import com.example.domain.PlanTier
import com.example.ui.theme.ThemeMode
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    email: String,
    localSettings: LocalAppSettings,
    monitoringRunning: Boolean,
    onOpenProfile: () -> Unit,
    onOpenPlans: () -> Unit,
    onOpenFilters: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleAlertSound: (Boolean) -> Unit,
    onToggleAlertVibration: (Boolean) -> Unit,
    onToggleFloatingWidget: (Boolean) -> Unit,
    onChangeWidgetAlpha: (Int) -> Unit,
    onUpdateVoiceSettings: (Boolean, Boolean) -> Unit,
    onOpenHelperSetup: () -> Unit,
    onToggleHideDebugBanking: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onLogOut: () -> Unit
) {
    val context = LocalContext.current
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }

    var problemText by remember { mutableStateOf("") }
    var selectedScreenshots by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && selectedScreenshots.size < 3) {
            selectedScreenshots = selectedScreenshots + uri
        }
    }

    val planTier = PlanTier.fromId(account?.planTier ?: "FREE")
    val planStatusText = if (account?.planActive == true) {
        "${planTier.title} (₹${planTier.priceRupees}/${planTier.durationLabel})"
    } else {
        "Free (${account?.freeRidesUsed ?: 0}/7 used)"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(strings.settingsTitle, style = MaterialTheme.typography.headlineMedium)

        // Header Card
        AzviSectionCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            borderColor = MaterialTheme.colorScheme.primary
        ) {
            Text(
                text = "Azvi Auto Clicker — $planStatusText — ${if (monitoringRunning) "monitoring on" else "monitoring off"}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            // Login is Name + Mobile + City (no email), so show those here.
            Text(
                text = listOfNotNull(
                    account?.name?.takeIf { it.isNotBlank() },
                    account?.mobile?.takeIf { it.isNotBlank() },
                    account?.city?.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { email },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        // Main Settings Rows
        AzviSectionCard {
            SettingsActionRow(
                icon = Icons.Filled.Person,
                title = strings.profileTitle,
                subtitle = listOfNotNull(
                    account?.name?.takeIf { it.isNotBlank() },
                    account?.mobile?.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { strings.profileTitle },
                onClick = onOpenProfile,
                testTag = "settings_profile_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.CreditCard,
                title = "Plan & Payments",
                subtitle = planStatusText,
                onClick = onOpenPlans,
                testTag = "settings_plans_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.DarkMode,
                title = "Theme",
                subtitle = localSettings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() },
                onClick = { showThemeDialog = true },
                testTag = "settings_theme_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.Language,
                title = "App language",
                subtitle = "${localSettings.language.nativeName} (${localSettings.language.englishName})",
                onClick = { showLanguageSheet = true },
                testTag = "settings_language_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.Tune,
                title = "Preferences",
                subtitle = "Universal filter · Min & Max",
                onClick = onOpenFilters,
                testTag = "settings_preferences_row"
            )
        }

        // Ride Alert (ALERT + DRIVER CONFIRM MODE): Azvi alerts, the
        // driver confirms. No tapping settings exist — Azvi never taps
        // Accept or any button inside a ride app.
        AzviSectionCard {
            Text("Ride Alert", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.alertTagline,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Full-screen alert with fare, Rs/km, pickup distance and drop area when an offer passes your rules. CONFIRM opens the ride app — you tap Accept yourself. Rules and platform toggles (Rapido, Ola, Uber, Bharat Taxi, Porter, inDrive) are in Ride Filters.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.VolumeUp, contentDescription = "Alert sound", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Alert sound", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Loud alarm while the ride alert is on screen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = localSettings.alertSoundEnabled,
                    onCheckedChange = onToggleAlertSound,
                    modifier = Modifier.testTag("settings_alert_sound_switch")
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Vibration, contentDescription = "Alert vibration", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Alert vibration", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Strong vibration while the ride alert is on screen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = localSettings.alertVibrationEnabled,
                    onCheckedChange = onToggleAlertVibration,
                    modifier = Modifier.testTag("settings_alert_vibration_switch")
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show floating widget", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Show the on-screen control bubble",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = localSettings.showFloatingWidget,
                    onCheckedChange = onToggleFloatingWidget,
                    modifier = Modifier.testTag("settings_floating_widget_switch")
                )
            }

            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Widget visibility when not touched", style = MaterialTheme.typography.titleSmall)
                    Text("${localSettings.widgetIdleAlphaPercent}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = localSettings.widgetIdleAlphaPercent.toFloat(),
                    onValueChange = { onChangeWidgetAlpha(it.roundToInt()) },
                    valueRange = 15f..100f,
                    modifier = Modifier.testTag("settings_widget_alpha_slider")
                )
                Text(
                    text = "A few seconds after you stop touching it, the floating widget fades to this level so others don't easily notice it. Touch it to see it fully.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Voice, Helper, Banking Debug, About
        AzviSectionCard {
            SettingsActionRow(
                icon = Icons.Filled.RecordVoiceOver,
                title = "Voice Assistant",
                subtitle = if (localSettings.voiceAssistantEnabled) "Manage voice settings (Enabled)" else "Manage voice settings (Muted)",
                onClick = { showVoiceDialog = true },
                testTag = "settings_voice_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.Build,
                title = "Azvi Helper",
                subtitle = if (localSettings.azviHelperConfigured) "Configured — tap to manage" else "Not set up — tap to set up",
                onClick = onOpenHelperSetup,
                testTag = "settings_helper_row"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Security, contentDescription = "Banking privacy", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Hide debugging from banking apps", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Turns off wireless debugging so banking apps run, while the helper keeps working. Turn off if your helper stops.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = localSettings.hideDebuggingFromBankingApps,
                    onCheckedChange = onToggleHideDebugBanking,
                    modifier = Modifier.testTag("settings_hide_debug_banking_switch")
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Filled.Info,
                title = "About",
                subtitle = "About Azvi Auto Clicker — Version ${BuildConfig.VERSION_NAME}",
                onClick = onOpenAbout,
                testTag = "settings_about_row"
            )
        }

        // Report a problem
        AzviSectionCard {
            Text("Report a problem", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Write what went wrong. Send opens WhatsApp with your message and app details, so we can help you faster.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = problemText,
                onValueChange = { problemText = it },
                placeholder = { Text("Describe your problem...") },
                minLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_report_problem_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = selectedScreenshots.size < 3,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_add_screenshot_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = "Add screenshot", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add screenshot (${selectedScreenshots.size}/3)")
                }
                Button(
                    onClick = {
                        val details = buildString {
                            append("Azvi Auto Clicker v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
                            append("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})\n")
                            append("User ID: ${account?.shortId ?: "N/A"}\n")
                            append("Plan: $planStatusText\n")
                            append("Screenshots attached: ${selectedScreenshots.size}\n\n")
                            append(problemText.ifBlank { "No description entered." })
                        }
                        val wa = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/?text=${Uri.encode(details)}")
                        )
                        runCatching { context.startActivity(wa) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_send_whatsapp_button")
                ) {
                    Text("Send on WhatsApp")
                }
            }
        }

        // Contact us & Follow us
        AzviSectionCard {
            Text("Contact us", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))
                        runCatching { context.startActivity(dial) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Call", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Call")
                }
                Button(
                    onClick = {
                        val wa = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/?text=${Uri.encode("Hi Azvi Support, I need assistance.")}")
                        )
                        runCatching { context.startActivity(wa) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("WhatsApp")
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Follow us for daily updates", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "WhatsApp" to "https://azvi-auto-clicker.pages.dev",
                    "Instagram" to "https://azvi-auto-clicker.pages.dev",
                    "YouTube" to "https://azvi-auto-clicker.pages.dev",
                    "Telegram" to "https://azvi-auto-clicker.pages.dev",
                    "Facebook" to "https://azvi-auto-clicker.pages.dev"
                ).forEach { (label, url) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Log Out
        AzviSectionCard(
            borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
            modifier = Modifier
                .testTag("settings_logout_row")
                .clickable(onClick = onLogOut)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Log Out", tint = MaterialTheme.colorScheme.error)
                Text(
                    text = "Log Out",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        Text(
            text = "Azvi Auto Clicker v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(16.dp))
    }

    if (showLanguageSheet) {
        LanguagePickerBottomSheet(
            selectedLanguage = localSettings.language,
            onSelectLanguage = onSelectLanguage,
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        OutlinedButton(
                            onClick = {
                                onSelectTheme(mode)
                                showThemeDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            }
        )
    }

    if (showVoiceDialog) {
        var voiceOn by remember { mutableStateOf(localSettings.voiceAssistantEnabled) }
        var fareReadout by remember { mutableStateOf(localSettings.voiceReadoutFare) }
        AlertDialog(
            onDismissRequest = { showVoiceDialog = false },
            title = { Text("Voice Assistant") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Voice alerts for matching rides")
                        Switch(checked = voiceOn, onCheckedChange = { voiceOn = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speak fare & Rs/km")
                        Switch(checked = fareReadout, onCheckedChange = { fareReadout = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateVoiceSettings(voiceOn, fareReadout)
                    showVoiceDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoiceDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open")
    }
}
