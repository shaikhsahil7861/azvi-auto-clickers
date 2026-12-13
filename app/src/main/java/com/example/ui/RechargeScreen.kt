package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
    onSelectPlan: (PlanTier) -> Unit,
    onOpenUtr: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val effectiveShortId = account?.shortId?.takeIf { it.isNotBlank() } ?: cachedShortUserId
    val freeUsed = (account?.freeRidesUsed ?: 0L).coerceIn(0L, 7L)
    val bonusRemaining = account?.bonusRidesRemaining ?: 0
    val freeProgress by animateFloatAsState(
        targetValue = (freeUsed / 7f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 800),
        label = "freeRidesProgress"
    )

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
            AnimatedEntrance(index = 0) {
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
            }

            // Free Rides Counter
            AnimatedEntrance(index = 1) {
                AzviSectionCard {
                    Text("Free Rides & Bonus Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedCounter(
                            value = freeUsed.toInt(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = " / 7 free rides used" +
                                if (bonusRemaining > 0) " · $bonusRemaining referral bonus rides available" else "",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { freeProgress },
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
            }

            // Normal Plans (30 accepted rides/day) — Select opens the
            // scanner (QR) payment screen; UTR submission after payment
            // is mandatory.
            AnimatedEntrance(index = 2) {
                Text("Normal Plans · 30 accepted rides/day", style = MaterialTheme.typography.titleMedium)
            }
            PlanTier.purchasablePlans.filter { !it.isPremium }.forEachIndexed { i, plan ->
                AnimatedEntrance(index = 3 + i) {
                    PlanOptionCard(
                        plan = plan,
                        isCurrent = account?.planActive == true && account.planTier == plan.id,
                        onSelect = { onSelectPlan(plan) }
                    )
                }
            }

            // Premium Plans (Unlimited rides/day)
            AnimatedEntrance(index = 6) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Star, contentDescription = "Premium", tint = MaterialTheme.colorScheme.tertiary)
                    Text("Premium Plans · Unlimited rides/day", style = MaterialTheme.typography.titleMedium)
                }
            }
            PlanTier.purchasablePlans.filter { it.isPremium }.forEachIndexed { i, plan ->
                AnimatedEntrance(index = 7 + i) {
                    PlanOptionCard(
                        plan = plan,
                        isCurrent = account?.planActive == true && account.planTier == plan.id,
                        onSelect = { onSelectPlan(plan) }
                    )
                }
            }

            // UTR Daalo — paid by UPI directly? Submit the 12-digit UTR.
            AnimatedEntrance(index = 10) {
                AzviSectionCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    borderColor = MaterialTheme.colorScheme.secondary
                ) {
                    Text(
                        text = strings.utrTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.utrSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    val utrInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = onOpenUtr,
                        interactionSource = utrInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .pressScale(utrInteraction)
                            .testTag("recharge_utr_button")
                    ) {
                        Icon(Icons.Filled.ReceiptLong, contentDescription = strings.utrTitle, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.utrAlreadyPaid,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Website Razorpay Checkout — secondary option, below the plans.
            AnimatedEntrance(index = 11) {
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
                        text = "Scanner se payment nahi karna? Plan select karke scanner screen se website checkout bhi khol sakte ho — Razorpay par secure payment hoga aur plan backend se automatically activate hoga.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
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
            val selectInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onSelect,
                interactionSource = selectInteraction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .pressScale(selectInteraction)
                    .testTag("plan_buy_${plan.checkoutSlug}")
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scanner payment", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isCurrent) "Active" else "Select")
            }
        }
    }
}

/** Opens the website Razorpay checkout for [plan] in a Chrome Custom Tab. */
fun launchPlanCheckoutCustomTab(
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
