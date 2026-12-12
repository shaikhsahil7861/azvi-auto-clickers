package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ReferralRecordDoc
import com.example.data.UserAccountDoc
import com.example.domain.AppStrings
import com.example.viewmodel.UiState

@Composable
fun ReferScreen(
    strings: AppStrings,
    account: UserAccountDoc?,
    cachedShortUserId: String,
    referralsState: UiState<List<ReferralRecordDoc>>,
    onApplyFriendCode: (String) -> Unit
) {
    val context = LocalContext.current
    val myCode = account?.referralCode?.takeIf { it.isNotBlank() }
        ?: account?.shortId?.takeIf { it.isNotBlank() }
        ?: cachedShortUserId.ifBlank { "Connecting..." }
    var friendCodeInput by remember { mutableStateOf("") }

    val shareText = "Join Azvi Auto Clicker using my referral code $myCode and get 3 FREE bonus rides after your first 7 free rides!"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(strings.referEarnTitle, style = MaterialTheme.typography.headlineMedium)

        // Hero Banner: 3 free rides per friend
        AzviSectionCard(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            borderColor = MaterialTheme.colorScheme.secondary
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CardGiftcard,
                    contentDescription = "Referral reward",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(32.dp)
                )
                Column {
                    Text(
                        text = "3 free rides for you + 3 free rides for your friend",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Credited automatically when your friend joins with your code. Bonus rides are usable after your first 7 free rides.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Your Referral Code
        AzviSectionCard {
            Text("Your referral code", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = myCode,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("refer_my_code_text")
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Azvi Referral Code", myCode))
                        Toast.makeText(context, "Referral code copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy code", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val wa = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/?text=${Uri.encode(shareText)}")
                        )
                        runCatching { context.startActivity(wa) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("refer_share_whatsapp")
                ) {
                    Text("WhatsApp")
                }
                OutlinedButton(
                    onClick = {
                        val tg = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://t.me/share/url?url=${Uri.encode("https://azvi-auto-clicker.pages.dev")}&text=${Uri.encode(shareText)}")
                        )
                        runCatching { context.startActivity(tg) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("refer_share_telegram")
                ) {
                    Text("Telegram")
                }
                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share referral code"))
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("refer_share_other")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "More share options", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Have a referral code?
        AzviSectionCard {
            Text(
                text = "HAVE A REFERRAL CODE?",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            val alreadyApplied = account?.referredByCode
            if (!alreadyApplied.isNullOrBlank()) {
                Text(
                    text = "Applied friend's code: $alreadyApplied",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = friendCodeInput,
                        onValueChange = { friendCodeInput = it.uppercase() },
                        label = { Text("Friend's code") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("refer_friend_code_input")
                    )
                    Button(
                        onClick = {
                            if (friendCodeInput.isNotBlank()) {
                                onApplyFriendCode(friendCodeInput)
                                friendCodeInput = ""
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("refer_apply_code_button")
                    ) {
                        Text("Apply")
                    }
                }
            }
        }

        // Drivers you've referred
        AzviSectionCard {
            val list = (referralsState as? UiState.Success)?.data.orEmpty()
            Text(
                text = "DRIVERS YOU'VE REFERRED (${list.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) {
                Text(
                    text = "No referrals recorded yet. Share your code above to earn 3 bonus rides per friend.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                list.forEach { ref ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(ref.friendCode, style = MaterialTheme.typography.titleSmall)
                            Text(ref.friendLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(
                            text = "+${ref.bonusRides} rides (${ref.status})",
                            isActive = ref.status == "CREDITED"
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
