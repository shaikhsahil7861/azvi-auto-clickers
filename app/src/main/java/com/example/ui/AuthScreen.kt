package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.AppStrings

/**
 * Login pages (v1.5.6): Name + Mobile Number + City only.
 * No Google sign-in, no email, no password.
 * v5: the mobile number IS the permanent identity — Continue runs
 * claim_mobile_identity, so the same number always restores the same
 * profile/plan/history (reinstall included). An optional referral code
 * entered here is applied after the claim. Entered values stay on
 * screen when login fails, ready to retry.
 */
private fun cleanMobileDigits(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    return when {
        digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
        digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
        else -> digits
    }
}

@Composable
fun AuthScreen(
    strings: AppStrings,
    initialName: String = "",
    initialMobile: String = "",
    initialCity: String = "",
    onContinue: (
        name: String,
        mobile: String,
        city: String,
        referralCode: String?,
        onError: (String) -> Unit,
        onDone: () -> Unit
    ) -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val context = LocalContext.current

    var name by rememberSaveable { mutableStateOf(initialName) }
    var mobile by rememberSaveable { mutableStateOf(initialMobile) }
    var city by rememberSaveable { mutableStateOf(initialCity) }
    var referralCode by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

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
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))
            Image(
                painter = painterResource(R.drawable.azvi_logo),
                contentDescription = "Azvi Auto Clicker",
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(14.dp))

            Text(
                text = strings.authWelcomeBack,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = strings.authContinueWithAzvi,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(20.dp))

            AzviSectionCard {
                Text(
                    text = "Enter your name, mobile number and city to continue.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMessage = null },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_name_input")
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { ch -> ch.isDigit() || ch == '+' }; errorMessage = null },
                    label = { Text("Mobile number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_mobile_input")
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it; errorMessage = null },
                    label = { Text("City") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_city_input")
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = referralCode,
                    onValueChange = { referralCode = it.uppercase(); errorMessage = null },
                    label = { Text("Referral code (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_referral_input")
                )

                if (errorMessage != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val cleanMobile = cleanMobileDigits(mobile)
                        val trimmedCity = city.trim()
                        if (trimmedName.length < 2) {
                            errorMessage = "Please enter your name."
                            return@Button
                        }
                        if (cleanMobile.length != 10) {
                            errorMessage = "Please enter a valid 10-digit mobile number."
                            return@Button
                        }
                        if (trimmedCity.length < 2) {
                            errorMessage = "Please enter your city."
                            return@Button
                        }
                        isLoading = true
                        onContinue(
                            trimmedName,
                            cleanMobile,
                            trimmedCity,
                            referralCode.trim().takeIf { it.isNotBlank() },
                            { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            { isLoading = false }
                        )
                    },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("auth_continue_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = strings.continueLabel,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Continuing is free. Your mobile number is your Azvi identity — the same number always restores your plan and history, even after reinstall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(14.dp))

            TextButton(
                onClick = {
                    val wa = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://wa.me/?text=Need%20help%20with%20Azvi%20Auto%20Clicker%20sign-in")
                    )
                    runCatching { context.startActivity(wa) }
                },
                modifier = Modifier.testTag("auth_support_button")
            ) {
                Text("Need help? Contact support")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onOpenTerms) { Text("Terms") }
                TextButton(onClick = onOpenPrivacy) { Text("Privacy Policy") }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "BY AZVIRON TECHNOLOGIES · v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
