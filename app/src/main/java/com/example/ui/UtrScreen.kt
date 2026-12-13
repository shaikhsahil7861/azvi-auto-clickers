package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.PaymentDoc
import com.example.domain.AppStrings
import com.example.domain.PlanTier
import com.example.domain.cleanUtr
import com.example.domain.isValidUtr
import com.example.domain.planLabel
import com.example.domain.utrSubmitLabel

/**
 * UTR Daalo (v1.5.7 UI port): after paying by UPI, the driver picks the
 * plan, enters the 12-digit UTR, confirms plan + amount + UTR in a
 * dialog, and the record goes to public.payments with status "pending".
 * The plan turns on after backend verification.
 *
 * Scanner flow (UI v2): [initialPlan] is preselected and [utrMandatory]
 * is true — UTR submission is compulsory to complete the flow (no
 * Skip/Later). Trying to go back before submitting shows a warning that
 * the plan will not activate without the UTR; back is still allowed
 * after the warning so the driver is never trapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UtrScreen(
    strings: AppStrings,
    payments: List<PaymentDoc>,
    onSubmitUtr: (String, PlanTier, (Boolean, String?) -> Unit) -> Unit,
    onBack: () -> Unit,
    initialPlan: PlanTier = PlanTier.NORMAL_MONTH,
    utrMandatory: Boolean = false
) {
    var selectedPlan by remember(initialPlan) { mutableStateOf(initialPlan) }
    var utr by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showMandatoryWarning by remember { mutableStateOf(false) }
    val submitInteraction = remember { MutableInteractionSource() }

    val utrValid = isValidUtr(utr)

    // Mandatory UTR (scanner flow): warn before leaving without submitting.
    fun requestBack() {
        if (utrMandatory && !submitted) {
            showMandatoryWarning = true
        } else {
            onBack()
        }
    }
    BackHandler(enabled = utrMandatory && !submitted) {
        showMandatoryWarning = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.utrTitle) },
                navigationIcon = {
                    IconButton(onClick = { requestBack() }) {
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
            AnimatedEntrance(index = 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.ReceiptLong,
                        contentDescription = strings.utrTitle,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = strings.utrSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            AnimatedVisibility(
                visible = submitted,
                enter = fadeIn(tween(350)) + expandVertically(tween(350)),
                exit = fadeOut(tween(250)) + shrinkVertically(tween(250))
            ) {
                AzviSectionCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    borderColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.testTag("utr_submitted_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = strings.utrSubmittedTitle,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.pulseWhile(active = true, maxScale = 1.15f)
                        )
                        Text(
                            text = strings.utrSubmittedTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.utrSubmittedBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Plan picker — all 6 plans
            AnimatedEntrance(index = 1) {
                AzviSectionCard {
                    Text(
                        text = strings.utrSelectPlan,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    PlanTier.purchasablePlans.forEach { plan ->
                        val selected = plan == selectedPlan
                        val rowBg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            animationSpec = tween(300),
                            label = "utrPlanRowBg"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .background(rowBg, RoundedCornerShape(12.dp))
                                .clickable { selectedPlan = plan }
                                .testTag("utr_plan_${plan.id}")
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { selectedPlan = plan }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = planLabel(plan),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    text = plan.dailyRideLimit?.let { "$it rides/day" } ?: "Unlimited rides",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "₹${plan.priceRupees}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 12-digit UTR field
            AnimatedEntrance(index = 2) {
                AzviSectionCard {
                    OutlinedTextField(
                        value = utr,
                        onValueChange = {
                            utr = cleanUtr(it)
                            errorMessage = null
                            submitted = false
                        },
                        label = { Text(strings.utrFieldLabel) },
                        singleLine = true,
                        isError = utr.isNotEmpty() && !utrValid,
                        supportingText = {
                            if (utr.isNotEmpty() && !utrValid) {
                                Text(strings.utrInvalid)
                            } else {
                                Text("${utr.length}/12")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("utr_input")
                    )
                    if (errorMessage != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { showConfirm = true },
                        enabled = utrValid && !submitting,
                        interactionSource = submitInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .pressScale(submitInteraction)
                            .testTag("utr_submit_button")
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.height(0.dp))
                        }
                        Text(
                            text = utrSubmitLabel(selectedPlan),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Recent submissions with verification status
            if (payments.isNotEmpty()) {
                AnimatedEntrance(index = 3) {
                    AzviSectionCard {
                        Text(
                            text = strings.utrRecentTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        payments.forEach { payment ->
                            val plan = PlanTier.fromId(payment.planId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${planLabel(plan)} · ₹${payment.amountRupees}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "UTR ${payment.utr}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                UtrStatusChip(strings = strings, status = payment.status)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(strings.utrConfirmTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = planLabel(selectedPlan),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Amount: ₹${selectedPlan.priceRupees}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "UTR: $utr",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = strings.utrSubmittedBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirm = false
                        submitting = true
                        errorMessage = null
                        onSubmitUtr(utr, selectedPlan) { success, error ->
                            submitting = false
                            if (success) {
                                submitted = true
                                utr = ""
                            } else {
                                errorMessage = error
                            }
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("utr_confirm_button")
                ) {
                    Text(utrSubmitLabel(selectedPlan), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(strings.backLabel)
                }
            }
        )
    }

    // Mandatory UTR warning (scanner flow): no skip — but back stays
    // possible after the warning so the driver is never trapped.
    if (showMandatoryWarning) {
        AlertDialog(
            onDismissRequest = { showMandatoryWarning = false },
            icon = {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = strings.utrMandatoryTitle,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(strings.utrMandatoryTitle) },
            text = { Text(strings.utrMandatoryBody) },
            confirmButton = {
                Button(
                    onClick = { showMandatoryWarning = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("utr_mandatory_stay_button")
                ) {
                    Text(strings.utrMandatoryStay, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showMandatoryWarning = false
                        onBack()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("utr_mandatory_leave_button")
                ) {
                    Text(strings.utrMandatoryLeave)
                }
            }
        )
    }
}

@Composable
private fun UtrStatusChip(strings: AppStrings, status: String) {
    val (label, container, content) = when (status.lowercase()) {
        "approved" -> Triple(
            strings.utrStatusApproved,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        "rejected" -> Triple(
            strings.utrStatusRejected,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> Triple(
            strings.utrStatusPending,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
    Surface(color = container, shape = MaterialTheme.shapes.small) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
