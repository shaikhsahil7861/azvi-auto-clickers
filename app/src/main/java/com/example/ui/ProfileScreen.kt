package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.UserAccountDoc
import com.example.domain.AppStrings
import com.example.domain.PlanTier
import com.example.domain.planLabel

/**
 * Profile (v1.5.7 UI port): editable name / mobile / city with Save,
 * plan status, free rides left, User ID + copy, referral code +
 * Refer & Earn, and Sign out. Reachable from Home and Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    cachedShortUserId: String,
    onSaveProfile: (String, String, String, (Boolean, String?) -> Unit) -> Unit,
    onOpenRefer: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    // Entered values are kept across account refreshes and save
    // failures (v5): fields initialise once and only auto-fill while
    // still blank, so a failed save never wipes what the driver typed.
    var name by rememberSaveable { mutableStateOf(account?.name.orEmpty()) }
    var mobile by rememberSaveable { mutableStateOf(account?.mobile.orEmpty()) }
    var city by rememberSaveable { mutableStateOf(account?.city.orEmpty()) }
    LaunchedEffect(account?.name) {
        if (name.isBlank() && !account?.name.isNullOrBlank()) name = account.name.orEmpty()
    }
    LaunchedEffect(account?.mobile) {
        if (mobile.isBlank() && !account?.mobile.isNullOrBlank()) mobile = account.mobile.orEmpty()
    }
    LaunchedEffect(account?.city) {
        if (city.isBlank() && !account?.city.isNullOrBlank()) city = account.city.orEmpty()
    }
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val planTier = PlanTier.fromId(account?.planTier ?: "FREE")
    val userId = account?.shortId?.takeIf { it.isNotBlank() } ?: cachedShortUserId
    val referralCode = account?.referralCode?.takeIf { it.isNotBlank() } ?: userId

    fun copyToClipboard(label: String, value: String) {
        if (value.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.profileTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Editable profile fields
            AnimatedEntrance(index = 0) {
            AzviSectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = strings.profileTitle,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = strings.profileTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; saved = false; errorMessage = null },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = mobile,
                    onValueChange = {
                        mobile = it.filter { ch -> ch.isDigit() || ch == '+' }
                        saved = false
                        errorMessage = null
                    },
                    label = { Text("Mobile Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_mobile_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it; saved = false; errorMessage = null },
                    label = { Text("City") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_city_input")
                )
                if (errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (saved) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = strings.profileSaved,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = strings.profileSaved,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                val saveInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val digits = mobile.filter { it.isDigit() }
                        val cleanMobile = when {
                            digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
                            digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
                            else -> digits
                        }
                        val trimmedCity = city.trim()
                        when {
                            trimmedName.length < 2 ->
                                errorMessage = "Please enter your name."
                            cleanMobile.length != 10 ->
                                errorMessage = "Please enter a valid 10-digit mobile number."
                            trimmedCity.length < 2 ->
                                errorMessage = "Please enter your city."
                            else -> {
                                saving = true
                                errorMessage = null
                                onSaveProfile(trimmedName, cleanMobile, trimmedCity) { success, error ->
                                    saving = false
                                    if (success) {
                                        saved = true
                                    } else {
                                        errorMessage = error
                                    }
                                }
                            }
                        }
                    },
                    enabled = !saving,
                    interactionSource = saveInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .pressScale(saveInteraction)
                        .testTag("profile_save_button")
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Text(
                        text = strings.profileSave,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            }

            // Plan status + free rides left
            AnimatedEntrance(index = 1) {
            AzviSectionCard(
                containerColor = if (account?.planActive == true) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                borderColor = if (account?.planActive == true) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                }
            ) {
                Text(
                    text = if (account?.planActive == true) {
                        "${planLabel(planTier)} · Active"
                    } else {
                        strings.noActivePlanTitle
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                val freeLeft = account?.freeRidesRemaining ?: 7
                val bonusLeft = account?.bonusRidesRemaining ?: 0
                Text(
                    text = buildString {
                        append("${strings.freeRidesLeftLabel}: $freeLeft/7")
                        if (bonusLeft > 0) append(" + $bonusLeft bonus")
                        if (account?.planActive == true) {
                            val limitLabel = planTier.dailyRideLimit?.let {
                                " · ${account.dailyAcceptedCount}/$it today"
                            } ?: " · Unlimited (${account.dailyAcceptedCount} today)"
                            append(limitLabel)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            }

            // User ID + referral code
            AnimatedEntrance(index = 2) {
            AzviSectionCard {
                ProfileIdRow(
                    label = strings.userIdLabel,
                    value = userId,
                    testTag = "profile_user_id_row",
                    onCopy = { copyToClipboard(strings.userIdLabel, userId) }
                )
                Spacer(Modifier.height(10.dp))
                ProfileIdRow(
                    label = strings.referralCodeLabel,
                    value = referralCode,
                    testTag = "profile_referral_code_row",
                    onCopy = { copyToClipboard(strings.referralCodeLabel, referralCode) }
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenRefer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("profile_refer_button")
                ) {
                    Icon(Icons.Filled.CardGiftcard, contentDescription = strings.navRefer)
                    Spacer(Modifier.height(0.dp))
                    Text(
                        text = "Refer & Earn · 3 free rides per friend",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            }

            // Sign out
            AnimatedEntrance(index = 3) {
            val signOutInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onSignOut,
                interactionSource = signOutInteraction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .pressScale(signOutInteraction)
                    .testTag("profile_sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = strings.signOutLabel)
                Text(
                    text = strings.signOutLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProfileIdRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value.ifBlank { "—" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
