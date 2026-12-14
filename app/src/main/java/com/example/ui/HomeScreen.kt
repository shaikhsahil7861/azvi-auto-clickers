package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.UserAccountDoc
import com.example.domain.AppStrings
import com.example.domain.PlanTier
import com.example.domain.RideFilterConfig
import com.example.domain.planLabel
import com.example.domain.rulesSummary
import com.example.service.PermissionSnapshot

/**
 * Home (v1.5.7 UI port, decluttered): service status + Auto on/off,
 * today's accepted count + earnings, rules summary, and one clearly
 * labelled button each for Rules, Ride Filters, Recharge, UTR Daalo,
 * History, Profile, Refer & Earn and Settings. All filter controls
 * live on the Ride Filters screen now.
 */
@Composable
fun HomeScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    filter: RideFilterConfig,
    permissions: PermissionSnapshot,
    monitoringRunning: Boolean,
    statusBanner: String?,
    identityError: String? = null,
    onRetryIdentity: () -> Unit = {},
    todayAcceptedCount: Int,
    todayEarningsRupees: Double,
    onDismissBanner: () -> Unit,
    onToggleMonitoring: (Boolean) -> Unit,
    onOpenRules: () -> Unit,
    onOpenRideFilters: () -> Unit,
    onOpenPlans: () -> Unit,
    onOpenUtr: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRefer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val planTier = PlanTier.fromId(account?.planTier ?: "FREE")
    val hasActiveAccess = account?.hasUsableAccess ?: true
    val summary = rulesSummary(filter)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        AnimatedEntrance(index = 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Azvi Auto Clicker",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = strings.welcomeByline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = strings.alertTagline,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                StatusPill(
                    text = if (monitoringRunning) strings.runningChip else strings.pausedChip,
                    isActive = monitoringRunning
                )
            }
        }

        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn(tween(300)) + expandVertically(tween(300)),
            exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
        ) {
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
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissBanner) {
                        Text("OK")
                    }
                }
            }
        }

        // Visible + retryable identity/profile error (v5): profile-save
        // or restore failures stay here with Retry until fixed.
        if (identityError != null) {
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                borderColor = MaterialTheme.colorScheme.error
            ) {
                Text(
                    text = identityError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onRetryIdentity,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_identity_retry_button")
                ) {
                    Text("Retry")
                }
            }
        }

        // Service status + Auto on/off (colors animate with the state)
        val monitoringContainer by animateColorAsState(
            targetValue = if (monitoringRunning) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            animationSpec = tween(450),
            label = "monitoringContainer"
        )
        val monitoringBorder by animateColorAsState(
            targetValue = if (monitoringRunning) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outline
            },
            animationSpec = tween(450),
            label = "monitoringBorder"
        )
        AnimatedEntrance(index = 1) {
            AzviSectionCard(
                containerColor = monitoringContainer,
                borderColor = monitoringBorder
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingDot(active = monitoringRunning)
                        Text(
                            text = if (monitoringRunning) strings.monitoringOn else strings.monitoringOff,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (monitoringRunning) {
                            "Matching offers raise a full-screen alert. CONFIRM opens the ride app — you tap Accept yourself."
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
                    modifier = Modifier
                        .pulseWhile(active = monitoringRunning, maxScale = 1.06f)
                        .testTag("home_monitoring_switch")
                )
            }
            }
        }

        // Needs attention card when Accessibility is missing
        AnimatedVisibility(
            visible = !permissions.accessibilityEnabled,
            enter = fadeIn(tween(300)) + expandVertically(tween(300)),
            exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
        ) {
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                borderColor = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .testTag("home_accessibility_attention_card")
                    .animatedClickable(onClick = onOpenPermissions)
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

        // Plan / free-rides line (compact; actions are the buttons below)
        AnimatedEntrance(index = 2) {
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
                        "Plans start from Rs 9/day. Pay on the website or by UPI, then submit your UTR."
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${planLabel(planTier)} Plan Active",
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
        }

        // Today: accepted count + earnings (confirmed rides only)
        AnimatedEntrance(index = 3) {
        AzviSectionCard(modifier = Modifier.testTag("home_today_card")) {
            Text(
                text = strings.todayTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedCounter(
                        value = todayAcceptedCount,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = strings.todayAcceptedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedCounter(
                        value = todayEarningsRupees.toInt(),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                        prefix = "₹"
                    )
                    Text(
                        text = strings.todayEarningsLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }

        // Rules summary (tap opens Rules)
        AnimatedEntrance(index = 4) {
        AzviSectionCard(
            modifier = Modifier
                .testTag("home_rules_summary_card")
                .animatedClickable(onClick = onOpenRules)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Rule,
                        contentDescription = strings.rulesSummaryTitle,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = strings.rulesSummaryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = strings.navRules
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildString {
                    append("Fare ₹${summary.minFareRupees}–₹${summary.maxFareRupees}")
                    summary.minRsPerKm?.let { append(" · Min ₹$it/km") }
                    summary.maxPickupKm?.let { append(" · Pickup ≤ $it km") }
                    if (summary.platformNames.isNotEmpty()) {
                        append(" · ${summary.platformNames.joinToString(", ")}")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        }

        // Labelled buttons — everything else lives behind its own button
        AnimatedEntrance(index = 5) {
            HomeNavButton(
                icon = Icons.AutoMirrored.Filled.Rule,
                label = strings.navRules,
                testTag = "home_rules_button",
                onClick = onOpenRules
            )
        }
        AnimatedEntrance(index = 6) {
            HomeNavButton(
                icon = Icons.Filled.Tune,
                label = strings.rideFiltersTitle,
                testTag = "home_ride_filters_button",
                onClick = onOpenRideFilters
            )
        }
        AnimatedEntrance(index = 7) {
            HomeNavButton(
                icon = Icons.Filled.Paid,
                label = strings.rechargeTitle,
                testTag = "home_recharge_button",
                onClick = onOpenPlans
            )
        }
        AnimatedEntrance(index = 8) {
            HomeNavButton(
                icon = Icons.Filled.ReceiptLong,
                label = strings.utrTitle,
                testTag = "home_utr_button",
                onClick = onOpenUtr
            )
        }
        AnimatedEntrance(index = 9) {
            HomeNavButton(
                icon = Icons.Filled.History,
                label = strings.historyTitle,
                testTag = "home_history_button",
                onClick = onOpenHistory
            )
        }
        AnimatedEntrance(index = 10) {
            HomeNavButton(
                icon = Icons.Filled.Person,
                label = strings.profileTitle,
                testTag = "home_profile_button",
                onClick = onOpenProfile
            )
        }
        AnimatedEntrance(index = 10) {
            HomeNavButton(
                icon = Icons.Filled.CardGiftcard,
                label = strings.referEarnTitle,
                testTag = "home_refer_button",
                onClick = onOpenRefer
            )
        }
        AnimatedEntrance(index = 10) {
            HomeNavButton(
                icon = Icons.Filled.Settings,
                label = strings.settingsTitle,
                testTag = "home_settings_button",
                onClick = onOpenSettings
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun HomeNavButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    AzviSectionCard(
        modifier = Modifier
            .testTag(testTag)
            .animatedClickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = label
            )
        }
    }
}
