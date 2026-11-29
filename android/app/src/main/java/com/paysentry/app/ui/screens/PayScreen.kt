package com.paysentry.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.paysentry.app.data.MatchResult
import com.paysentry.app.ui.PaySentryViewModel
import com.paysentry.app.ui.components.GlassCard
import com.paysentry.app.ui.components.GradientButton
import com.paysentry.app.ui.components.InfoRow
import com.paysentry.app.ui.components.PayInput
import com.paysentry.app.ui.components.ScreenHeader
import com.paysentry.app.ui.theme.Entrance
import com.paysentry.app.ui.theme.Caramel
import com.paysentry.app.ui.theme.CaramelDark
import com.paysentry.app.ui.theme.CardBorder
import com.paysentry.app.ui.theme.Green
import com.paysentry.app.ui.theme.Red
import com.paysentry.app.ui.theme.TextMuted
import com.paysentry.app.ui.theme.TextPrimary
import com.paysentry.app.ui.theme.TextSecondary
import com.paysentry.app.ui.theme.WarmWhite
import java.math.BigInteger

@Composable
fun PayScreen(vm: PaySentryViewModel) {
    var payee by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var enforce by remember { mutableStateOf(true) }
    var confirmSend by remember { mutableStateOf(false) }
    val wallet by vm.wallet.collectAsState()
    val balance by vm.tusd8.collectAsState()
    val toast by vm.toast.collectAsState()
    val verdict by vm.verdict.collectAsState()
    val checking by vm.checking.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(WarmWhite)
            .padding(20.dp)
    ) {
        ScreenHeader(
            "Guarded payment",
            "Enforce mode reverts a mismatched payment on-chain — before any token moves."
        )

        // balance strip
        Entrance(delayMs = 0) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                shadowElevation = 2.dp,
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("AVAILABLE", fontSize = 9.sp, letterSpacing = 2.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                        Text(
                            formatUsd(balance) + " tUSD8",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = CaramelDark,
                        )
                    }
                    Text(
                        "tUSD8 · ERC-20",
                        fontSize = 11.sp,
                        color = TextSecondary,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Entrance(delayMs = 60) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    PayInput(payee, { payee = it }, "Payee address", "0x…", monospace = true)
                    Spacer(Modifier.height(12.dp))
                    PayInput(name, { name = it }, "Payee name as intended", "Your Name here")
                    Spacer(Modifier.height(12.dp))
                    PayInput(amount, { amount = it }, "Amount (tUSD8)", "10.00")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // mode selector
        Text("Guard mode", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeCard(
                "WARN",
                "Pays but flags mismatches",
                !enforce,
                onClick = { enforce = false },
                Modifier.weight(1f),
            )
            ModeCard(
                "ENFORCE",
                "Reverts on mismatch",
                enforce,
                onClick = { enforce = true },
                Modifier.weight(1f),
                recommended = true,
            )
        }

        Spacer(Modifier.height(20.dp))

        val amountWei = remember(amount) {
            runCatching {
                val parts = amount.trim().split(".")
                val whole = parts.getOrElse(0) { "0" }.ifEmpty { "0" }
                val frac = parts.getOrElse(1) { "" }.padEnd(6, '0').take(6)
                BigInteger(whole + frac)
            }.getOrNull()
        }

        GradientButton(
            text = if (enforce) "Send ${amount.ifBlank { "0" }} tUSD8 · ENFORCED" else "Send ${amount.ifBlank { "0" }} tUSD8 · WARN",
            onClick = {
                val w = amountWei ?: return@GradientButton
                if (wallet != null && payee.isNotBlank() && name.isNotBlank() && w > BigInteger.ZERO) {
                    // Run the CoP check first so the dialog can show the verdict.
                    vm.checkPayee(payee, name)
                    confirmSend = true
                }
            },
            enabled = wallet != null && payee.isNotBlank() && name.isNotBlank() && amountWei != null && amountWei > BigInteger.ZERO,
        )

        if (wallet == null) {
            Spacer(Modifier.height(8.dp))
            Text("Connect a wallet to pay.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }

        if (toast != null) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        if (toast?.startsWith("✓") == true) Green.copy(alpha = 0.12f) else Red.copy(alpha = 0.12f),
                        RoundedCornerShape(16.dp),
                    )
            ) {
                Text(
                    toast ?: "",
                    Modifier.padding(14.dp),
                    color = if (toast?.startsWith("✓") == true) Color(0xFF0E7A4D) else Red,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    // ---- payment confirmation dialog ----
    // Shows the real details BEFORE anything is sent: payee, expected name,
    // live CoP verdict, amount, and Warn/Enforce. Cancel sends nothing.
    // Confirming then shows the wallet's own prompt (WalletConnect) or signs
    // locally (in-app wallet) — one in-app dialog covers the whole action,
    // including a one-time token approval if the allowance is insufficient.
    if (confirmSend) {
        AlertDialog(
            onDismissRequest = { confirmSend = false },
            title = { Text(if (enforce) "Send payment? (Enforced)" else "Send payment? (Warn)") },
            text = {
                Column {
                    InfoRow("Payee", payee.take(10) + "…" + payee.takeLast(4))
                    InfoRow("Expected name", name)
                    if (checking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CaramelDark)
                            Spacer(Modifier.width(8.dp))
                            Text("Checking identity…", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (verdict != null) {
                        val v = verdict!!
                        InfoRow(
                            "CoP verdict",
                            v.label + if (v.matchedAs.isNotBlank()) " (${v.matchedAs})" else "",
                            valueColor = when (v.result) {
                                MatchResult.FULL_MATCH -> Color(0xFF0E7A4D)
                                MatchResult.CLOSE_MATCH -> Color(0xFF8A5A00)
                                else -> Red
                            },
                        )
                    }
                    InfoRow("Amount", "$amount tUSD8")
                    InfoRow("Mode", if (enforce) "Enforce" else "Warn")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (enforce) "The CoP check runs on-chain — a name mismatch reverts before any token moves."
                        else "Warn mode pays even on mismatch, but flags it on the audit trail.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !checking,
                    onClick = {
                        // Belt-and-braces: the button is disabled while the
                        // CoP check runs, so a fast tap can't send before
                        // the verdict appears.
                        if (!checking) {
                            val w = runCatching {
                                val parts = amount.trim().split(".")
                                BigInteger(parts.getOrElse(0) { "0" }.ifEmpty { "0" } + parts.getOrElse(1) { "" }.padEnd(6, '0').take(6))
                            }.getOrNull()
                            if (w != null) vm.guardPay(payee, name, w, enforce)
                            confirmSend = false
                        }
                    },
                ) { Text("Confirm", color = CaramelDark) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSend = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ModeCard(
    title: String,
    desc: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    recommended: Boolean = false,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (active) Caramel.copy(alpha = 0.18f) else Color.White,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (active) CaramelDark else CardBorder,
        ),
        shadowElevation = if (active) 2.dp else 0.dp,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = if (active) CaramelDark else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 1.sp,
                )
                if (recommended) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "★",
                        color = if (active) CaramelDark else TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(desc, fontSize = 11.sp, color = TextSecondary)
        }
    }
}

private fun formatUsd(wei: BigInteger): String = "%.2f".format(wei.toDouble() / 1e6)
