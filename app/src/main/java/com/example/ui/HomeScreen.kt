package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.UserAccountDoc
import com.example.domain.AppStrings
import com.example.domain.LocationFilterConfig
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.service.PermissionSnapshot

@Composable
fun HomeScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    filter: RideFilterConfig,
    locationFilter: LocationFilterConfig,
    permissions: PermissionSnapshot,
    helperRunning: Boolean,
    monitoringRunning: Boolean,
    statusBanner: String?,
    onDismissBanner: () -> Unit,
    onToggleMonitoring: (Boolean) -> Unit,
    onUpdateFilter: (RideFilterConfig) -> Unit,
    onOpenPlans: () -> Unit,
    onOpenLocationFilter: () -> Unit,
    onOpenRideTypes: () -> Unit,
    onOpenHelperSetup: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    var minFareText by remember(filter.minFareRupees) {
        mutableStateOf(filter.minFareRupees.toInt().toString())
    }
    var maxFareText by remember(filter.maxFareRupees) {
        mutableStateOf(filter.maxFareRupees.toInt().toString())
    }
    var maxPickupText by remember(filter.maxPickupKm) {
        mutableStateOf(filter.maxPickupKm.toString())
    }
    var minRsPerKmText by remember(filter.minRsPerKm) {
        mutableStateOf(filter.minRsPerKm.toInt().toString())
    }
    var minRsPerHourText by remember(filter.minRsPerHour) {
        mutableStateOf(filter.minRsPerHour.toInt().toString())
    }

    val planTier = PlanTier.fromId(account?.planTier ?: "FREE")
    val hasActiveAccess = account?.hasUsableAccess ?: true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.rideFiltersTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = strings.rideFiltersSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(
                text = if (monitoringRunning) strings.runningChip else strings.pausedChip,
                isActive = monitoringRunning
            )
        }

        if (statusBanner != null) {
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                borderColor = MaterialTheme.colorScheme.primary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissBanner) {
                        Text("OK")
                    }
                }
            }
        }

        // Big Monitoring Toggle
        AzviSectionCard(
            containerColor = if (monitoringRunning) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            borderColor = if (monitoringRunning) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outline
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (monitoringRunning) strings.monitoringOn else strings.monitoringOff,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (monitoringRunning) {
                            "Confirmation-only: matching offers prompt 1-Tap Confirm."
                        } else {
                            "Turn on to watch selected ride apps using your rules."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = monitoringRunning,
                    onCheckedChange = onToggleMonitoring,
                    modifier = Modifier.testTag("home_monitoring_switch")
                )
            }
        }

        // Needs attention card when Accessibility or other critical permission is missing
        if (!permissions.accessibilityEnabled) {
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                borderColor = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .testTag("home_accessibility_attention_card")
                    .clickable(onClick = onOpenPermissions)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Accessibility required",
                        tint = MaterialTheme.colorScheme.error
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Accessibility access required",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Enable access for ride monitoring",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open settings",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        // Plan & Free rides banner
        if (account == null || !account.planActive) {
            val freeUsed = account?.freeRidesUsed ?: 0L
            val bonusLeft = account?.bonusRidesRemaining ?: 0
            val showNoActivePlan = !hasActiveAccess
            AzviSectionCard(
                containerColor = if (showNoActivePlan) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                borderColor = if (showNoActivePlan) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                }
            ) {
                Text(
                    text = if (showNoActivePlan) {
                        strings.noActivePlanTitle
                    } else {
                        "Free trial · ${freeUsed.coerceAtMost(7L)}/7 free rides used" +
                            if (bonusLeft > 0) " + $bonusLeft bonus rides" else ""
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (showNoActivePlan) {
                        "Rapido, Ola and Uber monitoring are off. They start automatically once a plan is active."
                    } else {
                        "Razorpay checkout is live on the Azvi website. Plans start from Rs 9/day and activate automatically."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onOpenPlans,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_view_plans_button")
                ) {
                    Text(strings.viewPlans)
                }
            }
        } else {
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                borderColor = MaterialTheme.colorScheme.primary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${planTier.title} Plan Active (₹${planTier.priceRupees}/${planTier.durationLabel})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        val limitLabel = planTier.dailyRideLimit?.let {
                            "Daily rides: ${account.dailyAcceptedCount}/$it"
                        } ?: "Unlimited daily rides (${account.dailyAcceptedCount} today)"
                        Text(
                            text = limitLabel,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = onOpenPlans) { Text("Manage") }
                }
            }
        }

        // Platform Toggles
        AzviSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.DirectionsCar, contentDescription = "Platforms", tint = MaterialTheme.colorScheme.primary)
                Text("Platforms", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Fresh install starts with Rapido ON. Enable additional apps below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            RidePlatform.entries.forEachIndexed { idx, platform ->
                val enabled = platform in filter.enabledPlatforms
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(platform.displayName, style = MaterialTheme.typography.bodyLarge)
                        if (platform == RidePlatform.BHARAT_TAXI) {
                            Text(
                                text = "Use Teach Accept to map Accept button if needed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            val next = if (checked) {
                                filter.enabledPlatforms + platform
                            } else {
                                filter.enabledPlatforms - platform
                            }
                            onUpdateFilter(filter.copy(enabledPlatforms = next))
                        },
                        modifier = Modifier.testTag("platform_toggle_${platform.id}")
                    )
                }
                if (idx < RidePlatform.entries.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        // Universal Fare Filter
        AzviSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Paid, contentDescription = "Universal fare filter", tint = MaterialTheme.colorScheme.primary)
                Text("Universal Fare Filter (Effective Fare)", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Accept fares between Rs ${filter.minFareRupees.toInt()} – Rs ${filter.maxFareRupees.toInt()} (includes add-on).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = minFareText,
                    onValueChange = { raw ->
                        minFareText = raw.filter { it.isDigit() }
                        val parsed = minFareText.toDoubleOrNull()
                        if (parsed != null) {
                            onUpdateFilter(filter.copy(minFareRupees = parsed))
                        }
                    },
                    label = { Text("Minimum Fare (Rs)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("min_fare_input")
                )
                OutlinedTextField(
                    value = maxFareText,
                    onValueChange = { raw ->
                        maxFareText = raw.filter { it.isDigit() }
                        val parsed = maxFareText.toDoubleOrNull()
                        if (parsed != null) {
                            onUpdateFilter(filter.copy(maxFareRupees = parsed))
                        }
                    },
                    label = { Text("Maximum Fare (Rs)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("max_fare_input")
                )
            }
        }

        // Max Pickup Range & Minimum Rs/km & Minimum Rs/hour
        AzviSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Speed, contentDescription = "Distance & rate rules", tint = MaterialTheme.colorScheme.primary)
                Text("Distance & Rate Rules", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))

            // Max Pickup
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Max pickup range (km)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(
                    checked = filter.maxPickupEnabled,
                    onCheckedChange = { onUpdateFilter(filter.copy(maxPickupEnabled = it)) },
                    modifier = Modifier.testTag("max_pickup_switch")
                )
            }
            if (filter.maxPickupEnabled) {
                OutlinedTextField(
                    value = maxPickupText,
                    onValueChange = { raw ->
                        maxPickupText = raw.filter { it.isDigit() || it == '.' }
                        maxPickupText.toDoubleOrNull()?.let {
                            onUpdateFilter(filter.copy(maxPickupKm = it))
                        }
                    },
                    label = { Text("Pickup distance limit (km)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("max_pickup_input")
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // Minimum Rs per km (in RUPEES on effective fare)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Minimum Rs per km", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Evaluated in RUPEES on effective fare (base + add-on)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = filter.minRsPerKmEnabled,
                    onCheckedChange = { onUpdateFilter(filter.copy(minRsPerKmEnabled = it)) },
                    modifier = Modifier.testTag("min_rs_per_km_switch")
                )
            }
            if (filter.minRsPerKmEnabled) {
                OutlinedTextField(
                    value = minRsPerKmText,
                    onValueChange = { raw ->
                        minRsPerKmText = raw.filter { it.isDigit() || it == '.' }
                        minRsPerKmText.toDoubleOrNull()?.let {
                            onUpdateFilter(filter.copy(minRsPerKm = it))
                        }
                    },
                    label = { Text("Min Rs/km (Rupees)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("min_rs_per_km_input")
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

            // Minimum Rs per hour
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Minimum Rs per hour", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Evaluated on effective fare",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = filter.minRsPerHourEnabled,
                    onCheckedChange = { onUpdateFilter(filter.copy(minRsPerHourEnabled = it)) },
                    modifier = Modifier.testTag("min_rs_per_hour_switch")
                )
            }
            if (filter.minRsPerHourEnabled) {
                OutlinedTextField(
                    value = minRsPerHourText,
                    onValueChange = { raw ->
                        minRsPerHourText = raw.filter { it.isDigit() || it == '.' }
                        minRsPerHourText.toDoubleOrNull()?.let {
                            onUpdateFilter(filter.copy(minRsPerHour = it))
                        }
                    },
                    label = { Text("Min Rs/hour (Rupees)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("min_rs_per_hour_input")
                )
            }
        }

        // Zone Filter & Ride Types
        AzviSectionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLocationFilter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Zone filter", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Zone Filter", style = MaterialTheme.typography.titleMedium)
                        val locSummary = if (locationFilter.enabled) {
                            val cityLabel = locationFilter.city.ifBlank { "Any city" }
                            "$cityLabel · ${locationFilter.preferredAreas.size} preferred · ${locationFilter.blockedAreas.size} blocked"
                        } else {
                            "Choose areas to avoid or go to"
                        }
                        Text(
                            text = locSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = filter.zoneFilterEnabled,
                    onCheckedChange = { onUpdateFilter(filter.copy(zoneFilterEnabled = it)) },
                    modifier = Modifier.testTag("home_zone_filter_switch")
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onOpenRideTypes)
                    .testTag("home_ride_types_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = "Ride types", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Ride types", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Manage Rapido and Ola ride types",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open ride types")
            }
        }

        // Helper & Permissions Status
        AzviSectionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onOpenHelperSetup)
                    .testTag("home_helper_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Build, contentDescription = "Azvi Helper", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Azvi Helper", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Set up Helper to enable smooth gesture assistance",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    text = if (helperRunning) "Running" else "Not running",
                    isActive = helperRunning
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onOpenPermissions)
                    .testTag("home_permissions_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Security, contentDescription = "Permissions", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Permissions", style = MaterialTheme.typography.titleMedium)
                        val missingText = if (permissions.missingCount == 0) {
                            "All 4 permissions allowed"
                        } else {
                            "Not allowed: ${permissions.missingLabels.joinToString(", ")}"
                        }
                        Text(
                            text = missingText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (permissions.missingCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                if (permissions.missingCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "${permissions.missingCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open permissions")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
