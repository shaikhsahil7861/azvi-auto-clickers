package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppStrings
import com.example.domain.PlanTier
import com.example.domain.planLabel
import com.example.domain.scannerAmountText

/** Sk's PhonePe merchant UPI ID (matches the QR terminal Q657192428). */
const val AZVI_UPI_ID = "Q657192428@ybl"

/**
 * Scanner payment (v1.5.7 UI v2, 13 Dec 2026 — Sk: "payment mein scanner
 * se payment kare, uske baad UTR daal de"). Selecting a plan on Recharge
 * opens this screen: Sk's PhonePe QR BIG and unmodified, the exact amount
 * in huge text (static QR — amount is NOT prefilled, the driver types it),
 * simple steps, then the primary button opens UTR Daalo with this plan
 * preselected. UTR submission is mandatory to complete the flow (no skip;
 * leaving the UTR screen asks for confirmation first).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerPaymentScreen(
    strings: AppStrings,
    plan: PlanTier,
    shortUserId: String,
    onPaymentDone: (PlanTier) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val doneInteraction = remember { MutableInteractionSource() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.scannerTitle) },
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
            // Plan + EXACT amount — unmissable, because the static QR does
            // not prefill the amount in the driver's UPI app.
            AnimatedEntrance(index = 0) {
                AzviSectionCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    borderColor = MaterialTheme.colorScheme.primary
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.QrCodeScanner,
                                contentDescription = strings.scannerTitle,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = planLabel(plan),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.scannerPayExactLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = scannerAmountText(plan),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 64.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .pulseWhile(active = true, maxScale = 1.04f)
                                .testTag("scanner_amount_text")
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.scannerAmountWarning,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Sk's PhonePe QR — bundled image, displayed unmodified on white
            // so any UPI app scans it cleanly.
            AnimatedEntrance(index = 1) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanner_qr_card"),
                    shape = MaterialTheme.shapes.medium,
                    color = Color.White,
                    tonalElevation = 2.dp
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.azvi_phonepe_qr),
                        contentDescription = "Azvireon technologies PhonePe QR scanner",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1200f / 1600f)
                            .padding(12.dp)
                    )
                }
            }

            // Simple steps
            AnimatedEntrance(index = 2) {
                AzviSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.scannerStep1,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = strings.scannerStep2,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = strings.scannerStep3,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Same-phone option: pay to the UPI ID directly.
            AnimatedEntrance(index = 3) {
                AzviSectionCard {
                    Text(
                        text = strings.scannerUpiIdLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AZVI_UPI_ID,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("scanner_upi_id_text")
                        )
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Azvi UPI ID", AZVI_UPI_ID))
                                Toast.makeText(context, "UPI ID copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("scanner_copy_upi_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy UPI ID", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                    }
                }
            }

            // Primary: payment done -> UTR Daalo (mandatory, plan preselected)
            AnimatedEntrance(index = 4) {
                Button(
                    onClick = { onPaymentDone(plan) },
                    interactionSource = doneInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .pulseWhile(active = true, maxScale = 1.02f)
                        .pressScale(doneInteraction)
                        .testTag("scanner_payment_done_button")
                ) {
                    Icon(Icons.Filled.ReceiptLong, contentDescription = strings.scannerDoneButton, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.scannerDoneButton,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Secondary: website Razorpay checkout
            AnimatedEntrance(index = 5) {
                TextButton(
                    onClick = { launchPlanCheckoutCustomTab(context, plan, shortUserId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("scanner_website_option_button")
                ) {
                    Text(strings.scannerWebsiteOption)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
