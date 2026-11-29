package com.paysentry.app.data

/**
 * QDay Aevum Testnet configuration + the live PaySentry deployment.
 */
object ChainConfig {
    const val CHAIN_ID = 44005L
    const val RPC_URL = "https://rpc-test.qday.info"
    const val EXPLORER_URL = "https://explorer-test.qday.info"

    // PaySentry contracts (live on testnet)
    const val REGISTRY_ADDRESS = "0xfFB0288590944e42aFF84033a8FF5A6c35d34b22"
    const val GUARD_ADDRESS = "0x47e29aB215712b887F3A642d9ba60Df8d6F83828"
    const val TUSD8_ADDRESS = "0x456569838f1d43009A91ebA4263147Afd7233483"

    const val TUSD8_DECIMALS = 6

    // ------------------------------------------------------------------
    // Reown AppKit (WalletConnect v2) — relay project ID.
    //
    // The relay needs a project ID, created FREE at https://cloud.reown.com
    // (sign in → "Create a new project" → copy the Project ID) and pasted
    // here. No real project ID is ever hardcoded in this repo.
    // ------------------------------------------------------------------
    const val REOWN_PROJECT_ID = "PASTE_YOUR_REOWN_PROJECT_ID_HERE"

    /** CAIP-2 chain id used by WalletConnect (`eip155:<chainId>`). */
    const val WC_CHAIN_CAIP = "eip155:44005"
    /** Chain id as a hex string for `wallet_switchEthereumChain` (44005 = 0xabe5). */
    const val WC_CHAIN_HEX = "0xabe5"
    const val WC_CHAIN_NAME = "QDay Aevum Testnet"

    // App metadata shown to the wallet during connect (also the deep-link
    // target the wallet uses to return to this app: `paysentry://request`).
    const val APP_NAME = "PaySentry"
    const val APP_DESCRIPTION = "Confirmation of Payee for the agentic economy — check first, pay second."
    const val APP_URL = "https://paysentry-gold.vercel.app"
    const val APP_ICON_URL = "https://paysentry-gold.vercel.app/mascot.png"
    const val APP_REDIRECT_SCHEME = "paysentry"
    const val APP_REDIRECT_URI = "paysentry://request"
}