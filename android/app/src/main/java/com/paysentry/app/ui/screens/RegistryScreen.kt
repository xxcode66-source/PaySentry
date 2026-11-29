package com.paysentry.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paysentry.app.ui.PaySentryViewModel
import com.paysentry.app.ui.components.GlassCard
import com.paysentry.app.ui.components.GradientButton
import com.paysentry.app.ui.components.PayInput
import com.paysentry.app.ui.components.ScreenHeader
import com.paysentry.app.ui.theme.Caramel
import com.paysentry.app.ui.theme.CaramelDark
import com.paysentry.app.ui.theme.Entrance
import com.paysentry.app.ui.theme.Green
import com.paysentry.app.ui.theme.Red
import com.paysentry.app.ui.theme.TextPrimary
import com.paysentry.app.ui.theme.TextSecondary
import com.paysentry.app.ui.theme.WarmWhite

@Composable
fun RegistryScreen(vm: PaySentryViewModel) {
    var myName by remember { mutableStateOf("") }
    var attestAddr by remember { mutableStateOf("") }
    var attestName by remember { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<String?>(null) } // "register" | "attest"
    val wallet by vm.wallet.collectAsState()
    val toast by vm.toast.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(WarmWhite)
            .padding(20.dp)
    ) {
        ScreenHeader(
            "Registry",
            "Claim an identity, or verify someone else's. Every write is an on-chain event."
        )

        if (wallet == null) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    "Connect your wallet first — pick Connect Wallet or Create New Wallet on the start screen.",
                    modifier = Modifier.padding(18.dp),
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Column
        }

        // --- identity card
        Entrance(delayMs = 0) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(CaramelDark, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("YOUR IDENTITY", fontSize = 11.sp, letterSpacing = 2.sp, color = CaramelDark, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Claim a display name for your own address. Other payers will see this name when they verify you.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(14.dp))
                    PayInput(myName, { myName = it }, "Display name", "Your Name here")
                    Spacer(Modifier.height(14.dp))
                    GradientButton(
                        "Register identity",
                        onClick = { pendingAction = "register" },
                        enabled = myName.isNotBlank(),
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // --- verifier card
        Entrance(delayMs = 60) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(Caramel, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("VERIFIER", fontSize = 11.sp, letterSpacing = 2.sp, color = CaramelDark, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Endorse an address → name pair. Attested identities carry higher trust than self-claimed ones.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(14.dp))
                    PayInput(attestAddr, { attestAddr = it }, "Payee address", "0x…", monospace = true)
                    Spacer(Modifier.height(12.dp))
                    PayInput(attestName, { attestName = it }, "Verified name", "e.g. BS Mart")
                    Spacer(Modifier.height(14.dp))
                    GradientButton(
                        "Attest identity",
                        onClick = { pendingAction = "attest" },
                        enabled = attestAddr.isNotBlank() && attestName.isNotBlank(),
                    )
                }
            }
        }

        if (toast != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        if (toast?.startsWith("✓") == true || toast?.contains("registered") == true || toast?.contains("Attestation") == true)
                            Green.copy(alpha = 0.12f) else Red.copy(alpha = 0.12f),
                        RoundedCornerShape(16.dp),
                    )
            ) {
                Text(
                    toast ?: "",
                    Modifier.padding(14.dp),
                    color = if (toast?.startsWith("✓") == true) Color(0xFF0E7A4D) else Red,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    // ---- confirmation dialogs ----
    // Both show the privacy warning: a registered name is public and
    // permanent on-chain — never a real name, phone, email, or ID number.
    when (pendingAction) {
        "register" -> AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text("Register identity?") },
            text = {
                Column {
                    Text("This will claim \"$myName\" on-chain for your address. This is a permanent, public record — paid for with your tQDAY gas.")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "This name is public and permanent on the blockchain. Don't use your real name, phone number, email, or ID number.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.registerPayee(myName); pendingAction = null }) { Text("Confirm", color = CaramelDark) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            },
        )
        "attest" -> AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text("Attest identity?") },
            text = { Text("Endorse $attestAddr as \"$attestName\"? This raises their identity level to ATTESTED and is a public, permanent record.") },
            confirmButton = {
                TextButton(onClick = { vm.attest(attestAddr, attestName); pendingAction = null }) { Text("Confirm", color = CaramelDark) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            },
        )
        else -> {}
    }
}
