package com.example.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.LocationFilterConfig
import com.example.domain.RideFilterConfig
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
    filter: RideFilterConfig,
    locationFilter: LocationFilterConfig,
    onUpdateFilter: (RideFilterConfig) -> Unit,
    onEvaluateSampleCard: (String, RidePlatform) -> String
) {
    var samplePlatform by remember { mutableStateOf(RidePlatform.RAPIDO) }
    var sampleText by remember {
        mutableStateOf("Auto · Rs 45 + Rs 10 add-on · Pickup 1.5 km · Trip 2.6 km · Drop: Shivaji Chowk")
    }
    var evalFeedback by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Rules & Offer Parser", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Manage ride types per platform, apply owner's recommended preset, and verify add-on fare evaluation.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Owner's rules preset card
        AzviSectionCard(
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        ) {
            Text("Owner's Recommended Rules", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "• Min fare: Rs 40 (effective = base + add-on)\n• Min rate: Rs 20/km (in Rupees)\n• Max pickup: 1.5 km\n• Ride type: Auto only\n• Long rides: Same full-screen alert as any matching ride\n• Azvi alerts you. You confirm the ride.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    onUpdateFilter(
                        filter.copy(
                            minFareRupees = 40.0,
                            maxPickupEnabled = true,
                            maxPickupKm = 1.5,
                            minRsPerKmEnabled = true,
                            minRsPerKm = 20.0,
                            allowedRideTypes = filter.allowedRideTypes + mapOf(
                                RidePlatform.RAPIDO to setOf("Auto"),
                                RidePlatform.OLA to setOf("Auto")
                            )
                        )
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("apply_owner_rules_button")
            ) {
                Text("Apply Owner's Preset")
            }
        }

        // Ride Types per Platform
        AzviSectionCard {
            Text("Manage Ride Types", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            RidePlatform.entries.forEach { platform ->
                Text(
                    text = platform.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                )
                val selectedTypes = filter.allowedRideTypes[platform].orEmpty()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    platform.supportedRideTypes.forEach { type ->
                        val active = type in selectedTypes
                        FilterChip(
                            selected = active,
                            onClick = {
                                val nextSet = if (active) selectedTypes - type else selectedTypes + type
                                onUpdateFilter(
                                    filter.copy(
                                        allowedRideTypes = filter.allowedRideTypes + (platform to nextSet)
                                    )
                                )
                            },
                            label = { Text(type) }
                        )
                    }
                }
            }
        }

        // Add-on Fare Parser & Alert Tester
        AzviSectionCard {
            Text("Add-on Fare Parser & Confirm Tester", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Test how Azvi parses base fare + add-on without double-counting, then triggers the full-screen ride alert if rules match.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(RidePlatform.RAPIDO, RidePlatform.OLA, RidePlatform.UBER, RidePlatform.INDRIVE).forEach { p ->
                    FilterChip(
                        selected = samplePlatform == p,
                        onClick = { samplePlatform = p },
                        label = { Text(p.displayName) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    sampleText = "Auto · Rs 45 + Rs 10 add-on · 1.5 km · 2.6 km · Drop: Shivaji Chowk"
                }) {
                    Text("30 Nov Card (Rs 45+10)")
                }
                OutlinedButton(onClick = {
                    sampleText = "Auto · Rs 100 + Rs 10 add-on · 5.5 km"
                }) {
                    Text("Rs 100 + Rs 10 (5.5 km)")
                }
                OutlinedButton(onClick = {
                    sampleText = "Auto · Rs 110 incl. Rs 10 add-on · 5.5 km"
                }) {
                    Text("Rs 110 incl. Rs 10")
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = sampleText,
                onValueChange = { sampleText = it },
                label = { Text("Ride card text") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("parser_sample_input")
            )

            val parsedPreview = remember(sampleText, samplePlatform) {
                RideOfferParser.parseOffer(sampleText, samplePlatform)
            }
            if (parsedPreview != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Parsed: Base ₹${parsedPreview.baseFareRupees.toInt()} | Add-on ₹${parsedPreview.addOnFareRupees.toInt()} | Effective ₹${parsedPreview.effectiveFareRupees.toInt()} | Pickup ${parsedPreview.pickupKm} km | Trip ${parsedPreview.tripKm} km | ₹${parsedPreview.rsPerKm}/km",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (evalFeedback != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = evalFeedback.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    evalFeedback = onEvaluateSampleCard(sampleText, samplePlatform)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("evaluate_sample_card_button")
            ) {
                Text("Evaluate Offer (Shows Alert if Match)")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
