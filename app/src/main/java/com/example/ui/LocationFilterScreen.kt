package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.AppStrings
import com.example.domain.CityAreaCatalog
import com.example.domain.CustomArea
import com.example.domain.LocationFilterConfig
import com.example.service.PermissionStatusHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LocationFilterScreen(
    strings: AppStrings,
    initialConfig: LocationFilterConfig,
    onSave: (LocationFilterConfig) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var enabled by remember(initialConfig) { mutableStateOf(initialConfig.enabled) }
    var selectedCity by remember(initialConfig) { mutableStateOf(initialConfig.city) }
    var manualCityInput by remember(initialConfig) { mutableStateOf(initialConfig.city) }
    var gpsStatusMsg by remember { mutableStateOf<String?>(null) }
    var cityMenuExpanded by remember { mutableStateOf(false) }

    var addToPreferred by rememberSaveable { mutableStateOf(true) }
    var areaSearchQuery by remember { mutableStateOf("") }
    var preferredAreas by remember(initialConfig) { mutableStateOf(initialConfig.preferredAreas) }
    var blockedAreas by remember(initialConfig) { mutableStateOf(initialConfig.blockedAreas) }
    var customAreas by remember(initialConfig) { mutableStateOf(initialConfig.customAreas) }
    var towardsDirection by remember(initialConfig) { mutableStateOf(initialConfig.towardsDirection) }
    var towardsMaxKmText by remember(initialConfig) {
        mutableStateOf(if (initialConfig.towardsMaxKm > 0) initialConfig.towardsMaxKm.toString() else "")
    }
    var showCustomAreaDialog by remember { mutableStateOf(false) }

    val topAreas = remember(selectedCity) { CityAreaCatalog.getTopAreasForCity(selectedCity) }
    val isBundled = remember(selectedCity) { CityAreaCatalog.isBundledCity(selectedCity) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.locationFilterTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            onSave(
                                LocationFilterConfig(
                                    enabled = enabled,
                                    city = selectedCity.trim(),
                                    preferredAreas = preferredAreas,
                                    blockedAreas = blockedAreas,
                                    customAreas = customAreas,
                                    towardsDirection = towardsDirection.trim(),
                                    towardsMaxKm = towardsMaxKmText.toDoubleOrNull() ?: 0.0
                                )
                            )
                            onBack()
                        },
                        modifier = Modifier.testTag("location_save_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Master Toggle
            AzviSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Location Filter", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "When OFF, no location filtering happens. Blocked always beats Preferred; unreadable locations are never hidden.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.testTag("location_master_switch")
                    )
                }
            }

            // City selection: Bundled dropdown + Detect from GPS + Manual city entry
            AzviSectionCard {
                Text("City", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { cityMenuExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("location_city_dropdown")
                        ) {
                            Text(
                                text = selectedCity.ifBlank { "Select bundled city" },
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Open city list")
                        }
                        DropdownMenu(
                            expanded = cityMenuExpanded,
                            onDismissRequest = { cityMenuExpanded = false }
                        ) {
                            CityAreaCatalog.bundledCities.forEach { cityName ->
                                DropdownMenuItem(
                                    text = { Text(cityName) },
                                    onClick = {
                                        selectedCity = cityName
                                        manualCityInput = cityName
                                        gpsStatusMsg = null
                                        cityMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val detected = PermissionStatusHelper.detectCityIfPermitted(context)
                                if (detected != null) {
                                    selectedCity = detected
                                    manualCityInput = detected
                                    gpsStatusMsg = "Detected: $detected"
                                } else {
                                    gpsStatusMsg = "Could not detect city from GPS. Enter your city manually below."
                                }
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("location_detect_gps_button")
                    ) {
                        Icon(Icons.Filled.GpsFixed, contentDescription = "Detect from GPS", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Detect from GPS")
                    }
                }

                if (gpsStatusMsg != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = gpsStatusMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualCityInput,
                        onValueChange = { manualCityInput = it },
                        label = { Text("Manual city name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("location_manual_city_input")
                    )
                    Button(
                        onClick = {
                            // Save exact typed string — never silently fall back to Latur
                            val typed = manualCityInput.trim()
                            if (typed.isNotEmpty()) {
                                selectedCity = typed
                                gpsStatusMsg = null
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("location_use_city_button")
                    ) {
                        Text("Use this city")
                    }
                }
            }

            // Top areas for city
            AzviSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (selectedCity.isBlank()) "Top Areas" else "Top Areas · $selectedCity",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.height(8.dp))

                Text(
                    text = "Add to:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = addToPreferred,
                        onClick = { addToPreferred = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("add_to_preferred_tab")
                    ) {
                        Text("Preferred")
                    }
                    SegmentedButton(
                        selected = !addToPreferred,
                        onClick = { addToPreferred = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("add_to_blocked_tab")
                    ) {
                        Text("Blocked")
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (selectedCity.isBlank()) {
                    Text(
                        text = "Select a bundled city or enter a city name above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (!isBundled || topAreas.isEmpty()) {
                    Text(
                        text = "No top areas — No bundled area list for \"$selectedCity\". You can add custom areas below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        topAreas.forEach { area ->
                            val alreadyAdded = area in preferredAreas || area in blockedAreas
                            FilterChip(
                                selected = alreadyAdded,
                                enabled = !alreadyAdded,
                                onClick = {
                                    if (!alreadyAdded) {
                                        if (addToPreferred) {
                                            preferredAreas = preferredAreas + area
                                        } else {
                                            blockedAreas = blockedAreas + area
                                        }
                                    }
                                },
                                leadingIcon = if (alreadyAdded) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Added",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(area) },
                                modifier = Modifier.testTag("top_area_chip_$area")
                            )
                        }
                    }
                }
            }

            // Preferred & Blocked Areas (searchable chips)
            AzviSectionCard {
                OutlinedTextField(
                    value = areaSearchQuery,
                    onValueChange = { areaSearchQuery = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search areas") },
                    label = { Text("Search preferred / blocked areas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                Text("Preferred Pickup Areas (${preferredAreas.size})", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                val filteredPref = preferredAreas.filter {
                    areaSearchQuery.isBlank() || it.contains(areaSearchQuery, ignoreCase = true)
                }
                if (filteredPref.isEmpty()) {
                    Text("None selected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredPref.forEach { area ->
                            InputChip(
                                selected = true,
                                onClick = { preferredAreas = preferredAreas - area },
                                label = { Text(area) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Blocked Areas (${blockedAreas.size})", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                val filteredBlocked = blockedAreas.filter {
                    areaSearchQuery.isBlank() || it.contains(areaSearchQuery, ignoreCase = true)
                }
                if (filteredBlocked.isEmpty()) {
                    Text("None blocked", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredBlocked.forEach { area ->
                            InputChip(
                                selected = true,
                                onClick = { blockedAreas = blockedAreas - area },
                                label = { Text(area) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }

            // Custom Areas
            AzviSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Custom Areas (${customAreas.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { showCustomAreaDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add custom area", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (customAreas.isEmpty()) {
                    Text(
                        text = "Add custom areas by name, landmark point, and radius.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    customAreas.forEach { area ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${area.name} (${area.pointLabel}, ${area.radiusKm} km)", style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { customAreas = customAreas - area }) {
                                Icon(Icons.Filled.Close, contentDescription = "Delete custom area")
                            }
                        }
                    }
                }
            }

            // Towards Filter
            AzviSectionCard {
                Text("Towards Filter", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = towardsDirection,
                    onValueChange = { towardsDirection = it },
                    label = { Text("Destination direction / area") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = towardsMaxKmText,
                    onValueChange = { towardsMaxKmText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Max distance (km)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Your location is never tracked. These area preferences sync to your Azvi account (Supabase) so they restore with your mobile number, and a copy stays cached on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showCustomAreaDialog) {
        var name by remember { mutableStateOf("") }
        var point by remember { mutableStateOf("") }
        var radius by remember { mutableStateOf("2.0") }

        AlertDialog(
            onDismissRequest = { showCustomAreaDialog = false },
            title = { Text("Add Custom Area") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Area name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = point,
                        onValueChange = { point = it },
                        label = { Text("Landmark / point") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = radius,
                        onValueChange = { radius = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Radius (km)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            customAreas = customAreas + CustomArea(
                                name = name.trim(),
                                pointLabel = point.trim().ifBlank { name.trim() },
                                radiusKm = radius.toDoubleOrNull() ?: 2.0
                            )
                            showCustomAreaDialog = false
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomAreaDialog = false }) { Text("Cancel") }
            }
        )
    }
}
