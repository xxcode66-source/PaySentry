package com.paysentry.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.paysentry.app.data.AgentSession
import com.paysentry.app.data.CoPVerdict
import com.paysentry.app.data.LocalWalletManager
import com.paysentry.app.data.LocalWalletSigner
import com.paysentry.app.data.PaySentryClient
import com.paysentry.app.data.PayeeIdentity
import com.paysentry.app.data.WalletConnectManager
import com.paysentry.app.data.WalletConnectSigner
import com.paysentry.app.data.WalletStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.math.BigInteger

/** Which wallet path is active. */
enum class WalletKind {
    WALLET_CONNECT,
    LOCAL,
}

/**
 * Holds app-wide blockchain state. Reads run on web3j (IO); writes go through
 * the active [com.paysentry.app.data.TxSigner] — WalletConnect (wallet app
 * prompt) or the in-app wallet (local signing, seed encrypted in Keystore).
 *
 * NO private key is held here or anywhere else in the app. The old
 * `setPrivateKey` / plaintext-storage path was deleted with the WalletConnect
 * migration.
 */
class PaySentryViewModel(application: Application) : AndroidViewModel(application) {

    private val client = PaySentryClient()
    private val wcManager = WalletConnectManager(application.applicationContext)
    private val localManager = LocalWalletManager(application.applicationContext)

    // --- wallet
    private val _wallet = MutableStateFlow<String?>(null)
    val wallet: StateFlow<String?> = _wallet.asStateFlow()
    private val _walletKind = MutableStateFlow<WalletKind?>(null)
    val walletKind: StateFlow<WalletKind?> = _walletKind.asStateFlow()

    // --- gate (connect / create wallet flow)
    sealed interface GateStep {
        data object Choose : GateStep
        data object Connecting : GateStep
        data class Backup(val words: List<String>) : GateStep
    }
    private val _gateStep = MutableStateFlow<GateStep>(GateStep.Choose)
    val gateStep: StateFlow<GateStep> = _gateStep.asStateFlow()

    val wcPairingUri: StateFlow<String?> = wcManager.pairingUri
    val wcConnecting: StateFlow<Boolean> = wcManager.connecting
    val wcError: StateFlow<String?> = wcManager.error

    // --- identity (Home card)
    private val _identity = MutableStateFlow<PayeeIdentity?>(null)
    val identity: StateFlow<PayeeIdentity?> = _identity.asStateFlow()
    private val _identityLoading = MutableStateFlow(false)
    val identityLoading: StateFlow<Boolean> = _identityLoading.asStateFlow()
    private val _seedBackedUp = MutableStateFlow(false)
    val seedBackedUp: StateFlow<Boolean> = _seedBackedUp.asStateFlow()

    // --- balance
    private val _tusd8 = MutableStateFlow<BigInteger>(BigInteger.ZERO)
    val tusd8: StateFlow<BigInteger> = _tusd8.asStateFlow()
    private val _tqday = MutableStateFlow<BigInteger>(BigInteger.ZERO)
    val tqday: StateFlow<BigInteger> = _tqday.asStateFlow()

    // --- verify
    private val _verdict = MutableStateFlow<CoPVerdict?>(null)
    val verdict: StateFlow<CoPVerdict?> = _verdict.asStateFlow()
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    // --- sessions
    private val _sessions = MutableStateFlow<List<AgentSession>>(emptyList())
    val sessions: StateFlow<List<AgentSession>> = _sessions.asStateFlow()

    // --- message / error surface
    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    init {
        // WalletConnect approvals / deletions arrive via the manager's flows.
        // Any non-null address means a WC session is live (fresh approval or
        // account change); null means the session was deleted.
        viewModelScope.launch {
            wcManager.address.collect { addr ->
                if (addr != null) {
                    activateWallet(addr, WalletKind.WALLET_CONNECT)
                } else if (_walletKind.value == WalletKind.WALLET_CONNECT) {
                    clearWalletState()
                }
            }
        }
    }

    // ------------------------------------------------------------ setup

    /** Idempotent Reown init — called once from MainActivity. */
    fun initWalletConnect() {
        runCatching { wcManager.initialize() }
            .onFailure { _toast.value = it.message }
    }

    /** Called from MainActivity when the wallet returns via `paysentry://request`. */
    fun handleDeepLink(uri: Uri) {
        wcManager.handleDeepLink(uri)
    }

    /**
     * Startup restore. FIRST wipes any plaintext key an old install left
     * behind, then restores the in-app wallet (encrypted seed) or the
     * WalletConnect session (stored public address) if one exists.
     */
    fun restoreWallet(ctx: Context) {
        WalletStorage.wipeLegacyKey(ctx)
        val localAddress = localManager.loadAddress()
        if (localManager.hasWallet() && localAddress != null) {
            val mnemonic = localManager.loadMnemonic() ?: return
            runCatching {
                val credentials = localManager.credentialsFor(mnemonic)
                client.setSigner(LocalWalletSigner(client.web3j, credentials))
                _seedBackedUp.value = localManager.isBackedUp()
                activateWallet(credentials.address, WalletKind.LOCAL)
            }.onFailure { _toast.value = "Could not unlock the in-app wallet: ${it.message}" }
            return
        }
        wcManager.storedAddress()?.let { addr ->
            // The signer resolves its address from the ViewModel's wallet
            // state, so a restored session works even before any new approval.
            activateWallet(addr, WalletKind.WALLET_CONNECT)
        }
    }

    // ------------------------------------------------------------ gate actions

    /** "Connect Wallet" — starts WalletConnect pairing (QR + deep link). */
    fun startConnect() {
        _gateStep.value = GateStep.Connecting
        wcManager.connect()
    }

    fun cancelConnect() {
        wcManager.cancelConnect()
        _gateStep.value = GateStep.Choose
    }

    fun clearWcError() {
        wcManager.clearError()
    }

    /** "Create New Wallet" — generates a fresh 12-word seed and shows the backup screen. */
    fun startCreateWallet() {
        val words = localManager.generateMnemonic()
        _gateStep.value = GateStep.Backup(words)
    }

    fun cancelCreateWallet() {
        _gateStep.value = GateStep.Choose
    }

    /**
     * User confirmed the seed backup — persist the wallet encrypted and unlock it.
     * Called only after the backup-screen checkbox is ticked.
     */
    fun confirmSeedBackup() {
        val step = _gateStep.value as? GateStep.Backup ?: return
        runCatching {
            localManager.saveWallet(step.words)
            val credentials = localManager.credentialsFor(step.words.joinToString(" "))
            client.setSigner(LocalWalletSigner(client.web3j, credentials))
            _seedBackedUp.value = true
            activateWallet(credentials.address, WalletKind.LOCAL)
            _gateStep.value = GateStep.Choose
        }.onFailure { _toast.value = it.message }
    }

    /** Recovery phrase for the in-app wallet — only ever shown behind a warning dialog. Returns null for WalletConnect. */
    fun revealSeed(): List<String>? {
        if (_walletKind.value != WalletKind.LOCAL) return null
        return localManager.loadMnemonic()?.split(" ")
    }

    /** Explicit logout / disconnect. For the in-app wallet the UI warns first: without the seed backup, access is lost permanently. */
    fun logout() {
        if (_walletKind.value == WalletKind.LOCAL) {
            localManager.clear()
        }
        if (_walletKind.value == WalletKind.WALLET_CONNECT) {
            wcManager.disconnect()
        }
        client.setSigner(null)
        clearWalletState()
        _gateStep.value = GateStep.Choose
    }

    // ------------------------------------------------------------ wallet state

    private fun activateWallet(address: String, kind: WalletKind) {
        if (kind == WalletKind.WALLET_CONNECT) {
            client.setSigner(WalletConnectSigner(wcManager) { _wallet.value })
        }
        _wallet.value = address
        _walletKind.value = kind
        _gateStep.value = GateStep.Choose
        refreshBalance()
        loadIdentity()
    }

    private fun clearWalletState() {
        _wallet.value = null
        _walletKind.value = null
        _tusd8.value = BigInteger.ZERO
        _tqday.value = BigInteger.ZERO
        _sessions.value = emptyList()
        _verdict.value = null
        _identity.value = null
        _identityLoading.value = false
    }

    fun clearToast() { _toast.value = null }

    fun refreshBalance() {
        val w = _wallet.value ?: return
        viewModelScope.launch {
            _tusd8.value = runCatching { client.tusd8Balance(w) }.getOrDefault(BigInteger.ZERO)
            _tqday.value = runCatching { client.nativeBalance(w) }.getOrDefault(BigInteger.ZERO)
        }
    }

    /** Loads the registered display name for the connected address (Home identity card). */
    fun loadIdentity() {
        val w = _wallet.value ?: return
        viewModelScope.launch {
            _identityLoading.value = true
            runCatching { client.payeeOf(w) }
                .onSuccess { _identity.value = it }
                .onFailure { _identity.value = null }
            _identityLoading.value = false
        }
    }

    // ------------------------------------------------------------ reads

    fun checkPayee(payee: String, name: String) {
        if (payee.isEmpty() || name.isEmpty()) return
        viewModelScope.launch {
            _checking.value = true
            _verdict.value = null
            runCatching { client.checkPayee(payee, name) }
                .onSuccess { _verdict.value = it }
                .onFailure { _toast.value = it.message }
            _checking.value = false
        }
    }

    // ------------------------------------------------------------ writes
    // Each of these runs only after the screen's in-app confirmation dialog.
    // Cancelling the dialog calls none of them, so nothing is sent.

    fun guardPay(payee: String, name: String, amountWei: BigInteger, enforce: Boolean = true) {
        if (_wallet.value == null) { _toast.value = "Connect wallet first"; return }
        viewModelScope.launch {
            runCatching { client.executeGuarded(payee, name, amountWei, enforce) }
                .onSuccess { r ->
                    if (r.paid) {
                        _toast.value = "✓ Paid — ${r.verdict.label}"
                        refreshBalance()
                    } else {
                        _toast.value = "✕ Blocked — ${r.verdict.label}"
                    }
                }
                .onFailure { _toast.value = it.message }
        }
    }

    fun registerPayee(name: String) {
        if (_wallet.value == null) { _toast.value = "Connect wallet first"; return }
        viewModelScope.launch {
            runCatching { client.registerPayee(name) }
                .onSuccess {
                    _toast.value = "Identity registered on-chain"
                    loadIdentity()
                }
                .onFailure { _toast.value = it.message }
        }
    }

    fun attest(payee: String, name: String) {
        if (_wallet.value == null) { _toast.value = "Connect wallet first"; return }
        viewModelScope.launch {
            runCatching { client.attest(payee, name) }
                .onSuccess { _toast.value = "Attestation recorded" }
                .onFailure { _toast.value = it.message }
        }
    }

    fun loadSessions(owner: String) {
        viewModelScope.launch {
            runCatching { client.sessionIdsOf(owner) }
                .onSuccess { ids ->
                    _sessions.value = ids.mapNotNull { runCatching { client.session(it) }.getOrNull() }
                }
                .onFailure { _toast.value = it.message }
        }
    }

    fun createSession(agent: String, maxWei: BigInteger, capWei: BigInteger, days: Long) {
        if (_wallet.value == null) { _toast.value = "Connect wallet first"; return }
        viewModelScope.launch {
            runCatching { client.createSession(agent, maxWei, capWei, days * 86400) }
                .onSuccess { _toast.value = "Session created"; loadSessions(_wallet.value!!) }
                .onFailure { _toast.value = it.message }
        }
    }

    fun revokeSession(id: Long) {
        if (_wallet.value == null) { _toast.value = "Connect wallet first"; return }
        viewModelScope.launch {
            runCatching { client.revokeSession(id) }
                .onSuccess { _toast.value = "Session revoked"; loadSessions(_wallet.value!!) }
                .onFailure { _toast.value = it.message }
        }
    }
}
