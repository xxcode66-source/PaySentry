package com.paysentry.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.web3j.crypto.Bip32ECKeyPair
import org.web3j.crypto.Credentials
import org.web3j.crypto.Hash
import org.web3j.crypto.MnemonicUtils
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.TransactionEncoder
import org.web3j.protocol.Web3j
import org.web3j.protocol.core.DefaultBlockParameterName
import org.web3j.protocol.core.methods.request.Transaction
import org.web3j.tx.gas.DefaultGasProvider
import org.web3j.utils.Numeric
import java.math.BigInteger
import java.security.SecureRandom

/**
 * The in-app wallet ("Create New Wallet").
 *
 * - Seed: BIP-39 mnemonic, 12 words from 128 bits of entropy
 *   ([MnemonicUtils.generateMnemonic]).
 * - Key derivation: standard Ethereum path `m/44'/60'/0'/0/0` from the
 *   PBKDF2 seed — derived explicitly, never via a library default path.
 * - Storage: the mnemonic lives ONLY in [EncryptedSharedPreferences]
 *   (AES-256-SIV for keys, AES-256-GCM for values, master key held by the
 *   Android Keystore). Never plaintext SharedPreferences like the old
 *   implementation. The address (public) is kept in the same encrypted
 *   prefs for display/restore.
 * - The words are shown ONCE on the backup screen and the user must confirm
 *   they saved them before the wallet is created. Without the backup the
 *   funds are unrecoverable if the phone is lost — logout warns about this.
 */
class LocalWalletManager(private val appContext: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /** Fresh 12-word BIP-39 mnemonic. Returned once — the caller shows it for backup. */
    fun generateMnemonic(): List<String> {
        val entropy = ByteArray(16).also { SecureRandom().nextBytes(it) } // 128 bits → 12 words
        return MnemonicUtils.generateMnemonic(entropy).split(" ")
    }

    fun addressFor(mnemonic: String): String = credentialsFor(mnemonic).address

    fun credentialsFor(mnemonic: String): Credentials {
        val seed = MnemonicUtils.generateSeed(mnemonic, "")
        val master = Bip32ECKeyPair.generateKeyPair(seed)
        val derived = Bip32ECKeyPair.deriveKeyPair(master, DERIVATION_PATH)
        return Credentials.create(derived)
    }

    /** Persists the wallet (encrypted) after the user confirms the seed backup. */
    fun saveWallet(mnemonic: List<String>) {
        val phrase = mnemonic.joinToString(" ")
        prefs.edit()
            .putString(KEY_MNEMONIC, phrase)
            .putString(KEY_ADDRESS, addressFor(phrase))
            .putBoolean(KEY_BACKED_UP, true)
            .apply()
    }

    fun hasWallet(): Boolean = prefs.getString(KEY_MNEMONIC, null) != null

    fun loadMnemonic(): String? = prefs.getString(KEY_MNEMONIC, null)

    fun loadAddress(): String? = prefs.getString(KEY_ADDRESS, null)

    fun isBackedUp(): Boolean = prefs.getBoolean(KEY_BACKED_UP, false)

    /** Deletes the encrypted seed. After this the wallet is gone unless the user kept the 12 words. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_FILE = "paysentry_local_wallet"
        private const val KEY_MNEMONIC = "mnemonic"
        private const val KEY_ADDRESS = "address"
        private const val KEY_BACKED_UP = "seed_backed_up"

        /** Standard Ethereum BIP-44 path m/44'/60'/0'/0/0. */
        private val DERIVATION_PATH = intArrayOf(
            44 or Bip32ECKeyPair.HARDENED_BIT,
            60 or Bip32ECKeyPair.HARDENED_BIT,
            0 or Bip32ECKeyPair.HARDENED_BIT,
            0,
            0,
        )
    }
}

/**
 * [TxSigner] that signs locally with the in-app wallet's key (held only in
 * memory, loaded from encrypted storage at unlock). Every write still goes
 * through the same in-app confirmation dialogs as the WalletConnect path.
 */
class LocalWalletSigner(
    private val web3j: Web3j,
    private val credentials: Credentials,
) : TxSigner {
    override val address: String = credentials.address

    override suspend fun sendTransaction(to: String, data: String, value: BigInteger): String =
        withContext(Dispatchers.IO) {
            val nonce = web3j
                .ethGetTransactionCount(address, DefaultBlockParameterName.PENDING)
                .send()
                .transactionCount
            val gasPrice = runCatching { web3j.ethGasPrice().send().gasPrice }
                .getOrNull() ?: DefaultGasProvider.GAS_PRICE
            // Estimate gas with a 20% buffer; fall back to a safe default.
            val gasLimit = runCatching {
                val call = Transaction.createEthCallTransaction(address, to, data)
                web3j.ethEstimateGas(call).send().amountUsed
            }.getOrNull()
                ?.multiply(BigInteger.valueOf(12))
                ?.divide(BigInteger.TEN)
                ?: BigInteger.valueOf(500_000)
            val rawTx = RawTransaction.createTransaction(
                nonce,
                gasPrice,
                gasLimit,
                to,
                value,
                data,
            )
            // EIP-155 replay protection with the QDay chain id.
            val signed = TransactionEncoder.signMessage(rawTx, ChainConfig.CHAIN_ID, credentials)
            val txHash = Numeric.toHexString(Hash.sha3(signed))
            web3j.ethSendRawTransaction(Numeric.toHexString(signed)).send()
            txHash
        }
}
