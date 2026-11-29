package com.paysentry.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.paysentry.app.data.ChainConfig
import com.paysentry.app.ui.PaySentryApp
import com.paysentry.app.ui.PaySentryViewModel
import com.paysentry.app.ui.theme.PaySentryTheme

class MainActivity : ComponentActivity() {
    private val vm: PaySentryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Reown (WalletConnect) init — idempotent. The ViewModel restores the
        // wallet afterwards (wipes any legacy plaintext key first).
        vm.initWalletConnect()
        vm.restoreWallet(applicationContext)
        handleDeepLink(intent)
        setContent {
            PaySentryTheme {
                PaySentryApp(vm = vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    /** The wallet returns here via `paysentry://request` after pairing / signing. */
    private fun handleDeepLink(intent: Intent?) {
        intent?.data?.takeIf { it.scheme == ChainConfig.APP_REDIRECT_SCHEME }?.let { uri ->
            vm.handleDeepLink(uri)
        }
    }
}
