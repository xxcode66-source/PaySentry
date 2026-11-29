package com.paysentry.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.paysentry.app.ui.components.WalletGate
import com.paysentry.app.ui.screens.HomeScreen
import com.paysentry.app.ui.screens.PayScreen
import com.paysentry.app.ui.screens.RegistryScreen
import com.paysentry.app.ui.screens.SessionsScreen
import com.paysentry.app.ui.screens.VerifyScreen
import com.paysentry.app.ui.theme.Caramel
import com.paysentry.app.ui.theme.CaramelDark
import com.paysentry.app.ui.theme.CardWhite
import com.paysentry.app.ui.theme.TextSecondary
import com.paysentry.app.ui.theme.WarmWhite
import com.paysentry.app.ui.theme.rememberReducedMotion

enum class AppTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Verify("Verify", Icons.Filled.CheckCircle),
    Pay("Pay", Icons.Filled.Send),
    Sessions("Agents", Icons.Filled.Lock),
    Registry("Registry", Icons.Filled.Person),
}

/** Root scaffold with bottom navigation + shared ViewModel. */
@Composable
fun PaySentryApp(vm: PaySentryViewModel) {
    var tab by remember { mutableStateOf(AppTab.Home) }
    val wallet by vm.wallet.collectAsState()
    val reduced = rememberReducedMotion()

    Scaffold(
        containerColor = WarmWhite,
        bottomBar = {
            // hide bottom nav until wallet is set
            if (wallet != null) {
                NavigationBar(containerColor = CardWhite) {
                    AppTab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label, fontSize = MaterialTheme.typography.labelSmall.fontSize) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CaramelDark,
                                selectedTextColor = CaramelDark,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                                indicatorColor = Caramel.copy(alpha = 0.25f),
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        if (wallet == null) {
            // Full-screen gate — Connect Wallet (WalletConnect) or Create New Wallet.
            WalletGate(vm = vm)
        } else {
            Column(
                Modifier.padding(innerPadding).fillMaxSize()
            ) {
                // Tab transition: gentle fade + slide (fade only when reduced motion is on).
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        if (reduced) {
                            fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                        } else {
                            (fadeIn(tween(250)) + slideInHorizontally(tween(250)) { it / 4 }) togetherWith
                                (fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { -it / 4 })
                        }
                    },
                    label = "tabSwitch",
                    modifier = Modifier.fillMaxSize(),
                ) { current ->
                    when (current) {
                        AppTab.Home -> HomeScreen(vm, onGoToRegistry = { tab = AppTab.Registry })
                        AppTab.Verify -> VerifyScreen(vm)
                        AppTab.Pay -> PayScreen(vm)
                        AppTab.Sessions -> SessionsScreen(vm)
                        AppTab.Registry -> RegistryScreen(vm)
                    }
                }
            }
        }
    }
}
