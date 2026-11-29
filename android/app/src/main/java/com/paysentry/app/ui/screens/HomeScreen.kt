package com.paysentry.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paysentry.app.R
import com.paysentry.app.data.PayeeIdentity
import com.paysentry.app.ui.PaySentryViewModel
import com.paysentry.app.ui.WalletKind
import com.paysentry.app.ui.components.GlassCard
import com.paysentry.app.ui.components.StatLabel
import com.paysentry.app.ui.components.WalletTopBar
import com.paysentry.app.ui.theme.Amber
import com.paysentry.app.ui.theme.Caramel
import com.paysentry.app.ui.theme.CaramelDark
import com.paysentry.app.ui.theme.Entrance
import com.paysentry.app.ui.theme.Green
import com.paysentry.app.ui.theme.Red
import com.paysentry.app.ui.theme.ShimmerBox
import com.paysentry.app.ui.theme.TextMuted
import com.paysentry.app.ui.theme.TextPrimary
import com.paysentry.app.ui.theme.TextSecondary
import com.paysentry.app.ui.theme.TiltCard
import com.paysentry.app.ui.theme.WarmWhite
import com.paysentry.app.ui.theme.mascotBob
import com.paysentry.app.ui.theme.mascotDrift
import com.paysentry.app.ui.theme.rememberCountUp
import com.paysentry.app.ui.theme.rememberReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dashboard home — identity card (like the web dashboard), total balance,
 * tQDAY + tUSD8 cards, info. The PaySentry robot-cat mascot drifts in the
 * background; the identity card tilts subtly in 3D when pressed.
 */
@Composable
fun HomeScreen(vm: PaySentryViewModel, onGoToRegistry: () -> Unit) {
    val tusd8 by vm.tusd8.collectAsState()
    val tqday by vm.tqday.collectAsState()
    val wallet by vm.wallet.collectAsState()
    val walletKind by vm.walletKind.collectAsState()
    val identity by vm.identity.collectAsState()
    val identityLoading by vm.identityLoading.collectAsState()
    val seedBackedUp by vm.seedBackedUp.collectAsState()
    val reduced = rememberReducedMotion()
    var showLogoutWarning by remember { mutableStateOf(false) }
    var showSeed by remember { mutableStateOf(false) }
    var seedWords by remember { mutableStateOf<List<String>?>(null) }
    val clipboard = LocalClipboardManager.current

    Box(
        Modifier
            .fillMaxSize()
            .background(WarmWhite)
    ) {
        // Decorative background mascot — slow drift, kept faint and out of
        // the way of the text (bottom-right, behind the content).
        Image(
            painter = painterResource(R.drawable.mascot_bg),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(160.dp)
                .alpha(0.45f)
                .mascotDrift(enabled = !reduced),
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // wallet chip — tap address to copy, Lock to logout
            wallet?.let { addr ->
                WalletTopBar(
                    address = addr,
                    onRefresh = { vm.refreshBalance(); vm.loadIdentity() },
                    onLogout = {
                        // In-app wallet without a confirmed backup: warn first.
                        if (walletKind == WalletKind.LOCAL && !seedBackedUp) {
                            showLogoutWarning = true
                        } else {
                            vm.logout()
                        }
                    },
                )
            }
            Spacer(Modifier.height(18.dp))

            // --- identity card (web dashboard parity)
            Entrance(delayMs = 0) {
                IdentityCard(
                    wallet = wallet,
                    identity = identity,
                    loading = identityLoading,
                    walletKind = walletKind,
                    reducedMotion = reduced,
                    onCopyAddress = { wallet?.let { clipboard.setText(AnnotatedString(it)) } },
                    onGoToRegistry = onGoToRegistry,
                    onShowSeed = {
                        seedWords = vm.revealSeed()
                        showSeed = true
                    },
                )
            }
            Spacer(Modifier.height(22.dp))

            Entrance(delayMs = 60) {
                Text("tUSD8 balance", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "$" + rememberCountUp(tusd8),
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "stablecoin value · QDay Aevum Testnet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(24.dp))

            // --- tQDAY card (top)
            Entrance(delayMs = 120) {
                TokenCard(
                    label = "tQDAY",
                    sub = "GAS · native",
                    value = rememberCountUp(tqday, decimals = 18),
                    accent = CaramelDark,
                )
            }

            Spacer(Modifier.height(14.dp))

            // --- tUSD8 card (below)
            Entrance(delayMs = 180) {
                TokenCard(
                    label = "tUSD8",
                    sub = "STABLECOIN · ERC-20",
                    value = rememberCountUp(tusd8),
                    accent = CaramelDark,
                )
            }

            Spacer(Modifier.height(24.dp))

            Entrance(delayMs = 240) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("How PaySentry protects you", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Every payment runs a Confirmation-of-Payee check first. If the recipient name doesn't match the on-chain identity, the transaction reverts — before any token moves.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- logout warning (in-app wallet, seed backup not confirmed) ----
    if (showLogoutWarning) {
        AlertDialog(
            onDismissRequest = { showLogoutWarning = false },
            title = { Text("Log out without a seed backup?") },
            text = {
                Text(
                    "This is an in-app wallet and its 12-word recovery phrase has not been confirmed as backed up. " +
                        "If you log out now, access to this wallet — and any funds in it — is lost permanently. " +
                        "PaySentry cannot recover it for you.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showLogoutWarning = false; vm.logout() }) { Text("Log out anyway", color = Red) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutWarning = false }) { Text("Cancel") }
            },
        )
    }

    // ---- view recovery phrase (in-app wallet only, behind a warning) ----
    if (showSeed) {
        AlertDialog(
            onDismissRequest = { showSeed = false; seedWords = null },
            title = { Text("Recovery phrase") },
            text = {
                Column {
                    Text(
                        "Anyone with these 12 words can take your funds. Never share them, never screenshot them into a chat.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        seedWords?.joinToString("  ") ?: "Unavailable.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = TextPrimary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSeed = false; seedWords = null }) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = {
                    seedWords?.let { clipboard.setText(AnnotatedString(it.joinToString(" "))) }
                }) { Text("Copy") }
            },
        )
    }
}

@Composable
private fun IdentityCard(
    wallet: String?,
    identity: PayeeIdentity?,
    loading: Boolean,
    walletKind: WalletKind?,
    reducedMotion: Boolean,
    onCopyAddress: () -> Unit,
    onGoToRegistry: () -> Unit,
    onShowSeed: () -> Unit,
) {
    // Tap the card = copy the full address. The card tilts in 3D on press.
    TiltCard(onClick = onCopyAddress) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Mascot avatar — same robot-cat as the web identity card, gentle bob.
                Image(
                    painter = painterResource(R.drawable.mascot),
                    contentDescription = "PaySentry mascot",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .mascotBob(enabled = !reducedMotion),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (loading) {
                        ShimmerBox(Modifier.fillMaxWidth(0.6f).height(18.dp))
                        Spacer(Modifier.height(6.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.85f).height(13.dp))
                    } else if (identity?.isRegistered == true) {
                        Text(
                            identity.displayName,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${identity.levelLabel} · since ${
                                SimpleDateFormat("d MMM yyyy", Locale.US)
                                    .format(Date(identity.registeredAt * 1000))
                            }",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                    } else {
                        Text(
                            "Not registered yet",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "No on-chain name for this address yet.",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                    }
                }
                StatusPill(registered = identity?.isRegistered == true)
            }

            Spacer(Modifier.height(14.dp))
            // Full address (short form) — tap anywhere on the card to copy the full one.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    wallet?.let { it.take(6) + "…" + it.takeLast(4) } ?: "",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "TAP TO COPY",
                    fontSize = 9.sp,
                    letterSpacing = 1.5.sp,
                    color = TextMuted,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (identity?.isRegistered != true && !loading) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = onGoToRegistry,
                    shape = RoundedCornerShape(12.dp),
                    color = Caramel.copy(alpha = 0.18f),
                ) {
                    Text(
                        "Register a name →",
                        Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        color = CaramelDark,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
            }

            if (walletKind == WalletKind.LOCAL) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onShowSeed, modifier = Modifier.padding(0.dp)) {
                    Text("View recovery phrase", color = CaramelDark, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(registered: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (registered) Green.copy(alpha = 0.14f) else Amber.copy(alpha = 0.16f),
    ) {
        Text(
            if (registered) "REGISTERED" else "UNREGISTERED",
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = if (registered) Color(0xFF0E7A4D) else Color(0xFF8A5A00),
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun TokenCard(
    label: String,
    sub: String,
    value: String,
    accent: Color,
) {
    val reduced = rememberReducedMotion()
    val transition = rememberInfiniteTransition(label = "sheen")
    val sheenAnim by transition.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.26f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "sheen",
    )
    // Static mid sheen when "Remove animations" is on.
    val sheen = if (reduced) 0.18f else sheenAnim

    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(accent.copy(alpha = 0.10f), Color.White)),
                RoundedCornerShape(20.dp),
            )
            .border(1.dp, com.paysentry.app.ui.theme.CardBorder, RoundedCornerShape(20.dp))
    ) {
        // animated sheen
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to Color.White.copy(alpha = sheen * 0.4f),
                        1f to Color.Transparent,
                    )
                )
        )
        Row(
            Modifier
                .matchParentSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                StatLabel(label, accent)
                Spacer(Modifier.height(6.dp))
                Text(
                    value,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
            }
            Text(sub, fontSize = 11.sp, color = TextSecondary, letterSpacing = 1.sp)
        }
    }
}
