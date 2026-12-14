package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AcceptedRideDoc
import com.example.domain.AppStrings
import com.example.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun HistoryScreen(
    strings: AppStrings,
    ridesState: UiState<List<AcceptedRideDoc>>,
    onOpenHiddenOfferLog: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(strings.historyTitle, style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Confirmed rides accepted in the ride app",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Subtle hidden debug log button (missed offers never appear in History)
            IconButton(
                onClick = onOpenHiddenOfferLog,
                modifier = Modifier.testTag("hidden_debug_log_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = "Debug offer log",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when (ridesState) {
            is UiState.Loading -> {
                BoxCenteredLoading()
            }
            is UiState.Error -> {
                AzviSectionCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text(ridesState.message, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            is UiState.Success -> {
                val rides = ridesState.data
                if (rides.isEmpty()) {
                    AzviSectionCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "No rides yet",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No accepted rides yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Only rides you confirm and accept in a ride app appear here. Skipped offers stay in the debug log.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(rides, key = { it.id.ifBlank { it.offerId } }) { ride ->
                            AcceptedRideCard(ride)
                        }
                    }
                }
            }
        }
    }
}

// v1.5.7: confirmedAt is now a Supabase ISO-8601 string, not a Firestore
// Timestamp, so the old .toDate() call no longer compiles. Parse the ISO
// string instead; fall back to the raw value if its format is unexpected.
private fun parseIsoDate(iso: String): Date? {
    // PostgREST timestamptz values can carry 6-digit fractions
    // ("...T11:00:00.123456+00:00"); trim the fraction to milliseconds.
    val normalised = iso.replace(Regex("\\.(\\d{3})\\d+"), ".$1")
    // XXX (not X): X drops the minutes of a "+05:30" offset on this JDK.
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        val parsed = runCatching {
            val format = SimpleDateFormat(pattern, Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            format.parse(normalised)
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

@Composable
private fun AcceptedRideCard(ride: AcceptedRideDoc) {
    val dateStr = ride.confirmedAt?.takeIf { it.isNotBlank() }?.let { iso ->
        parseIsoDate(iso)?.let {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(it)
        } ?: iso
    } ?: "Just now"

    AzviSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${ride.platform} · ${ride.rideType}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                // History headline is the EFFECTIVE fare (v5); the
                // base + add-on breakdown sits under it. Legacy rows
                // with no effective fare fall back to base + add-on.
                val effectiveFare = if (ride.effectiveFareRupees > 0.0) {
                    ride.effectiveFareRupees
                } else {
                    ride.baseFareRupees + ride.addOnFareRupees
                }
                Text(
                    text = "₹${effectiveFare.toInt()}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (ride.addOnFareRupees > 0.0) {
                    Text(
                        text = "₹${ride.baseFareRupees.toInt()} + ₹${ride.addOnFareRupees.toInt()} add-on",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "₹${ride.rsPerKm}/km · Trip ${ride.tripKm} km · Pickup ${ride.pickupKm} km",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (ride.pickupArea.isNotBlank() || ride.dropArea.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = listOfNotNull(
                    ride.pickupArea.takeIf { it.isNotBlank() }?.let { "From: $it" },
                    ride.dropArea.takeIf { it.isNotBlank() }?.let { "Drop: $it" }
                ).joinToString("  •  "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BoxCenteredLoading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
    }
}
