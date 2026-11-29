package com.paysentry.app.data

import android.content.Context

/**
 * The old plaintext private-key storage is GONE. The only thing left here is
 * the one-time wipe: on first launch after the WalletConnect migration, any
 * key saved by the old version is deleted so a plaintext private key never
 * stays on disk.
 *
 * The two wallet paths now store nothing sensitive in plaintext:
 * - WalletConnect: no key material at all (the wallet app holds the key).
 * - In-app wallet: BIP-39 mnemonic in EncryptedSharedPreferences, master key
 *   in the Android Keystore (see [LocalWalletManager]).
 */
object WalletStorage {
    private const val LEGACY_PREFS = "paysentry_wallet"
    private const val LEGACY_KEY = "private_key"

    /** Deletes the legacy plaintext key, if an old install left one behind. */
    fun wipeLegacyKey(ctx: Context) {
        ctx.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(LEGACY_KEY)
            .apply()
    }
}
