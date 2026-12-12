package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.UserAccountDoc
import com.example.domain.AppStrings
import com.example.domain.PlanTier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RechargeScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    cachedShortUserId: String,
    isLoadingAccount: Boolean,
    onRetryConnect: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val effectiveShortId = account?.shortId?.takeIf { it.isNotBlank() } ?: cachedShortUserId
    val freeUsed = (account?.freeRidesUsed ?: 0L).coerceIn(0L, 7L)
    val bonusRemaining = account?.bonusRidesRemaining ?: 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.rechargeTitle) },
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // User ID Card
            AzviSectionCard {
                Text("Your Azvi User ID", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (effectiveShortId.isNotBlank()) effectiveShortId else "Connecting...",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("recharge_user_id_text")
                    )
                    if (effectiveShortId.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Azvi User ID", effectiveShortId))
                                Toast.makeText(context, "User ID copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("recharge_copy_uid_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy User ID", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRetryConnect,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("recharge_retry_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Retry", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isLoadingAccount) "Retry" else "Reconnect")
                        }
                    }
                }
            }

            // Free Rides Counter
            AzviSectionCard {
                Text("Free Rides & Bonus Status", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$freeUsed / 7 free rides used" +
                        if (bonusRemaining > 0) " · $bonusRemaining referral bonus rides available" else "",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (freeUsed / 7f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Only rides actually accepted in the ride app count automatically. After 7/7 free rides (and any referral bonus rides), a plan is required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Website Razorpay Checkout Notice
            AzviSectionCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            ) {
                Text(
                    text = "Website Razorpay Checkout",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tapping a plan opens secure Razorpay checkout on the Azvi website in Chrome Custom Tabs. Your plan turns on automatically once activated by the backend.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Normal Plans (30 accepted rides/day)
            Text("Normal Plans · 30 accepted rides/day", style = MaterialTheme.typography.titleMedium)
            PlanTier.purchasablePlans.filter { !it.isPremium }.forEach { plan ->
                PlanOptionCard(
                    plan = plan,
                    isCurrent = account?.planActive == true && account.planTier == plan.id,
                    onSelect = {
                        launchPlanCheckoutCustomTab(context, plan, effectiveShortId)
                    }
                )
            }

            // Premium Plans (Unlimited rides/day)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Star, contentDescription = "Premium", tint = MaterialTheme.colorScheme.tertiary)
                Text("Premium Plans · Unlimited rides/day", style = MaterialTheme.typography.titleMedium)
            }
            PlanTier.purchasablePlans.filter { it.isPremium }.forEach { plan ->
                PlanOptionCard(
                    plan = plan,
                    isCurrent = account?.planActive == true && account.planTier == plan.id,
                    onSelect = {
                        launchPlanCheckoutCustomTab(context, plan, effectiveShortId)
                    }
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PlanOptionCard(
    plan: PlanTier,
    isCurrent: Boolean,
    onSelect: () -> Unit
) {
    AzviSectionCard(
        borderColor = if (isCurrent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${plan.title} · ₹${plan.priceRupees}/${plan.durationLabel}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = plan.dailyRideLimit?.let { "Up to $it accepted rides/day" } ?: "Unlimited accepted rides/day",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onSelect,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("plan_buy_${plan.checkoutSlug}")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = "Checkout", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isCurrent) "Active" else "Select")
            }
        }
    }
}

private fun launchPlanCheckoutCustomTab(
    context: Context,
    plan: PlanTier,
    shortUid: String
) {
    val url = Uri.parse("https://azvi-auto-clicker.pages.dev/")
        .buildUpon()
        .appendQueryParameter("plan", plan.checkoutSlug)
        .appendQueryParameter("uid", shortUid)
        .build()
    val customTabsIntent = CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
    runCatching {
        customTabsIntent.launchUrl(context, url)
    }.onFailure {
        Toast.makeText(context, "Unable to open browser checkout", Toast.LENGTH_SHORT).show()
    }
}
