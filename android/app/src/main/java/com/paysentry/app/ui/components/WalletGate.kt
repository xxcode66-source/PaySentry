package com.paysentry.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paysentry.app.R
import com.paysentry.app.ui.PaySentryViewModel
import com.paysentry.app.ui.theme.CaramelDark
import com.paysentry.app.ui.theme.CardBorder
import com.paysentry.app.ui.theme.Cream
import com.paysentry.app.ui.theme.Red
import com.paysentry.app.ui.theme.TextMuted
import com.paysentry.app.ui.theme.TextPrimary
import com.paysentry.app.ui.theme.TextSecondary
import com.paysentry.app.ui.theme.WarmWhite
import com.paysentry.app.ui.theme.mascotBob
import com.paysentry.app.ui.theme.rememberReducedMotion

/**
 * Full-screen gate shown before the app unlocks. Two ways in, side by side —
 * NO private key is ever typed, pasted, or stored by this app:
 *
 * 1. **Connect Wallet** (WalletConnect v2 / Reown AppKit) — the user's own
 *    wallet app holds the key; pairing via QR code or deep link.
 * 2. **Create New Wallet** — a BIP-39 wallet generated inside the app; the
 *    12-word seed is shown once for backup and stored encrypted via the
 *    Android Keystore (never plaintext).
 *
 * State lives in the ViewModel ([PaySentryViewModel.gateStep]); this file is
 * presentational only.
 */
@Composable
fun WalletGate(vm: PaySentryViewModel) {
    val step by vm.gateStep.collectAsState()
    val wcPairingUri by vm.wcPairingUri.collectAsState()
    val wcConnecting by vm.wcConnecting.collectAsState()
    val wcError by vm.wcError.collectAsState()
    val reduced = rememberReducedMotion()

    Box(
        Modifier
            .fillMaxSize()
            .background(WarmWhite)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Mascot — gentle bob, same as the web hero.
            Image(
                painter = painterResource(R.drawable.mascot),
                contentDescription = "PaySentry mascot",
                modifier = Modifier
                    .size(96.dp)
                    .mascotBob(enabled = !reduced),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "PaySentry",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            Text(
                "Check first. Pay second.",
                color = CaramelDark,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(28.dp))

            when (step) {
                PaySentryViewModel.GateStep.Choose -> ChooseStep(
                    wcError = wcError,
                    onConnect = { vm.startConnect() },
                    onCreate = { vm.startCreateWallet() },
                    onDismissError = { vm.clearWcError() },
                )
                PaySentryViewModel.GateStep.Connecting -> ConnectingStep(
                    pairingUri = wcPairingUri,
                    connecting = wcConnecting,
                    onCancel = { vm.cancelConnect() },
                )
                is PaySentryViewModel.GateStep.Backup -> BackupStep(
                    words = (step as PaySentryViewModel.GateStep.Backup).words,
                    onConfirm = { vm.confirmSeedBackup() },
                    onCancel = { vm.cancelCreateWallet() },
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Testnet only — PaySentry never asks for a private key.",
                color = TextMuted.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ChooseStep(
    wcError: String?,
    onConnect: () -> Unit,
    onCreate: () -> Unit,
    onDismissError: () -> Unit,
) {
    Text(
        "Connect a wallet to continue.",
        color = TextSecondary,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(24.dp))

    // Stacked full-width on narrow phones — side-by-side the two cards
    // wrapped to several lines and felt cramped.
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GateOptionCard(
            title = "Connect Wallet",
            desc = "Use MetaMask, Rainbow, Trust… via WalletConnect. Your key stays in your wallet app.",
            cta = "Connect",
            onClick = onConnect,
            modifier = Modifier.fillMaxWidth(),
        )
        GateOptionCard(
            title = "Create New Wallet",
            desc = "Generate a wallet inside this app. 12-word backup, stored encrypted on this phone.",
            cta = "Create",
            onClick = onCreate,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (wcError != null) {
        Spacer(Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Red.copy(alpha = 0.10f),
        ) {
            Row(
                Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    wcError,
                    color = Red,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismissError) { Text("Dismiss", color = Red) }
            }
        }
    }
}

@Composable
private fun GateOptionCard(
    title: String,
    desc: String,
    cta: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            Text(desc, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(14.dp))
            Text(
                cta,
                color = CaramelDark,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

@Composable
private fun ConnectingStep(
    pairingUri: String?,
    connecting: Boolean,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Text(
        "Scan with your wallet app",
        color = TextPrimary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        "Open MetaMask, Rainbow, Trust or any WalletConnect wallet and scan the code. Approve the connection there — PaySentry never sees your key.",
        color = TextSecondary,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))

    if (pairingUri != null) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
            shadowElevation = 2.dp,
        ) {
            QrCodeImage(
                uri = pairingUri,
                modifier = Modifier
                    .padding(16.dp)
                    .size(220.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pairingUri))
                    context.startActivity(intent)
                },
            ) { Text("Open wallet app", color = CaramelDark) }
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(pairingUri)) },
            ) { Text("Copy link", color = CaramelDark) }
        }
    } else if (connecting) {
        CircularProgressIndicator(color = CaramelDark)
        Spacer(Modifier.height(12.dp))
        Text("Starting secure pairing…", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
    }

    Spacer(Modifier.height(16.dp))
    TextButton(onClick = onCancel) { Text("Cancel", color = TextSecondary) }
}

@Composable
private fun BackupStep(
    words: List<String>,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    Text(
        "Back up your recovery phrase",
        color = TextPrimary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        "These 12 words ARE your wallet. Write them down in order and keep them somewhere safe — anyone with these words can take your funds.",
        color = TextSecondary,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(16.dp))

    // Warning card
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFBBF24).copy(alpha = 0.14f),
    ) {
        Text(
            "Without this backup your funds are lost forever if the phone is lost or the app is deleted. PaySentry cannot recover them for you.",
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp),
        )
    }
    Spacer(Modifier.height(16.dp))

    // 12 words grid — tap to reveal
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            if (!revealed) {
                Text(
                    "•••• •••• •••• •••• •••• ••••\n•••• •••• •••• •••• •••• ••••",
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    words.chunked(3).forEachIndexed { rowIdx, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEachIndexed { colIdx, word ->
                                val idx = rowIdx * 3 + colIdx + 1
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Cream,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        "$idx. $word",
                                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { revealed = !revealed },
                    modifier = Modifier.weight(1f),
                ) { Text(if (revealed) "Hide words" else "Tap to reveal", color = CaramelDark) }
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString(words.joinToString(" "))) },
                    modifier = Modifier.weight(1f),
                    enabled = revealed,
                ) { Text("Copy words", color = CaramelDark) }
            }
        }
    }
    Spacer(Modifier.height(16.dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = confirmed,
            onCheckedChange = { confirmed = it },
            colors = CheckboxDefaults.colors(checkedColor = CaramelDark),
        )
        Text(
            "I have saved all 12 words somewhere safe.",
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Spacer(Modifier.height(8.dp))
    GradientButton(
        text = "Create wallet",
        onClick = onConfirm,
        enabled = confirmed,
    )
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onCancel) { Text("Cancel", color = TextSecondary) }
}
