package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.BuildConfig
import com.example.domain.DebugOfferLogEntry
import com.example.domain.RidePlatform
import com.example.domain.TeachAcceptPoint
import com.example.service.PermissionSnapshot
import com.example.service.PermissionStatusHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TeachAcceptScreen(
    teachPoints: Map<RidePlatform, TeachAcceptPoint>,
    onSavePoint: (TeachAcceptPoint) -> Unit,
    onBack: () -> Unit
) {
    var selectedPlatform by remember { mutableStateOf(RidePlatform.RAPIDO) }
    val currentPoint = teachPoints[selectedPlatform] ?: TeachAcceptPoint(selectedPlatform)
    var xPercent by remember(selectedPlatform, currentPoint) { mutableFloatStateOf(currentPoint.xPercent) }
    var yPercent by remember(selectedPlatform, currentPoint) { mutableFloatStateOf(currentPoint.yPercent) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Teach Accept Button") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Last fallback only, on rule-matching offers after you tap Confirm. Map the Accept button position per ride app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RidePlatform.entries.forEach { platform ->
                    FilterChip(
                        selected = platform == selectedPlatform,
                        onClick = { selectedPlatform = platform },
                        label = { Text(platform.displayName) }
                    )
                }
            }

            AzviSectionCard {
                Text("${selectedPlatform.displayName} Target Crosshair", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                val primaryColor = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    drawRect(color = Color(0xFF0A1429))
                    val cx = (xPercent / 100f) * size.width
                    val cy = (yPercent / 100f) * size.height
                    drawCircle(color = primaryColor, radius = 18f, center = Offset(cx, cy))
                    drawLine(primaryColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2f)
                    drawLine(primaryColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 2f)
                }
                Spacer(Modifier.height(10.dp))
                Text("Horizontal X: ${xPercent.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = xPercent, onValueChange = { xPercent = it }, valueRange = 5f..95f)
                Text("Vertical Y: ${yPercent.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = yPercent, onValueChange = { yPercent = it }, valueRange = 10f..95f)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSavePoint(
                            TeachAcceptPoint(
                                platform = selectedPlatform,
                                xPercent = xPercent,
                                yPercent = yPercent,
                                isConfigured = true
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("teach_accept_save_button")
                ) {
                    Text("Save ${selectedPlatform.displayName} Position")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(
    permissions: PermissionSnapshot,
    onRefreshPermissions: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onRefreshPermissions() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Permissions") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Azvi never enables Accessibility by itself. Review and allow each permission in Android settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PermissionRowCard(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility Service",
                subtitle = "Required to read ride offer cards and tap Accept after you confirm.",
                granted = permissions.accessibilityEnabled,
                onAction = { PermissionStatusHelper.openAccessibilitySettings(context) },
                testTag = "settings_perm_accessibility"
            )
            PermissionRowCard(
                icon = Icons.Filled.Layers,
                title = "Display over other apps",
                subtitle = "Shows the floating quick-control bubble and ride confirm alert.",
                granted = permissions.overlayEnabled,
                onAction = { PermissionStatusHelper.openOverlaySettings(context) },
                testTag = "settings_perm_overlay"
            )
            PermissionRowCard(
                icon = Icons.Filled.NotificationsActive,
                title = "Notifications",
                subtitle = "Shows active monitoring status.",
                granted = permissions.notificationsEnabled,
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        PermissionStatusHelper.openNotificationSettings(context)
                    }
                },
                testTag = "settings_perm_notifications"
            )
            PermissionRowCard(
                icon = Icons.Filled.BatteryChargingFull,
                title = "Battery Optimization",
                subtitle = "Set to Unrestricted for reliable monitoring.",
                granted = permissions.batteryUnrestricted,
                onAction = { PermissionStatusHelper.openBatteryOptimizationSettings(context) },
                testTag = "settings_perm_battery"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelperSetupScreen(
    helperConfigured: Boolean,
    onToggleConfigured: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Azvi Helper") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AzviSectionCard {
                Text("Azvi Helper Status", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                StatusPill(
                    text = if (helperConfigured) "Running" else "Not running",
                    isActive = helperConfigured
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Azvi Helper improves driver-confirmed gesture reliability when Accessibility nodes are restricted on certain devices. If banking apps warn about wireless debugging, use 'Hide debugging from banking apps' in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onToggleConfigured(!helperConfigured) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(if (helperConfigured) "Pause Azvi Helper" else "Mark Helper Ready")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfferLogScreen(
    entries: List<DebugOfferLogEntry>,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Debug Offer Log (Hidden)") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onClear) { Text("Clear") }
                }
            )
        }
    ) { innerPadding ->
        if (entries.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp)
            ) {
                Text(
                    text = "No evaluated offers logged yet. Skipped and matched evaluations appear here only, never in Ride History.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMillis))
                    AzviSectionCard(
                        borderColor = if (entry.matched) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${entry.platform.displayName} · $time", style = MaterialTheme.typography.labelMedium)
                            StatusPill(text = if (entry.matched) "MATCH" else "SKIPPED", isActive = entry.matched)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(entry.summary, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Effective ₹${entry.effectiveFareRupees.toInt()} · ₹${entry.rsPerKm}/km · ${entry.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About Azvi Auto Clicker") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AzviSectionCard {
                Text("Azvi Auto Clicker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                Text("Package: ${BuildConfig.APPLICATION_ID}", style = MaterialTheme.typography.bodySmall)
                Text("Legal Entity: AZVIRON TECHNOLOGIES", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Azvi Auto Clicker is a confirmation-only driver assistance tool supporting Rapido, Ola, Uber, Bharat Taxi, Porter, and inDrive. It evaluates fares using effective fare (base + add-on) and requires explicit 1-tap driver confirmation before any ride acceptance tap.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentScreen(
    title: String,
    bodyParagraphs: List<String>,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            bodyParagraphs.forEach { para ->
                Text(para, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "AZVIRON TECHNOLOGIES",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
