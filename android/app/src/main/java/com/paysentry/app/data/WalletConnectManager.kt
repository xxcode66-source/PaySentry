package com.paysentry.app.data

import android.app.Application
import android.content.Context
import android.net.Uri
import com.reown.android.ConnectionType
import com.reown.android.Core
import com.reown.android.CoreClient
import com.reown.appkit.client.AppKit
import com.reown.appkit.client.Modal
import com.reown.appkit.client.ModalDelegate
import com.reown.appkit.client.models.request.Request
import com.reown.appkit.client.models.request.SentRequestResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger

/**
 * WalletConnect v2 (Reown AppKit) session manager.
 *
 * The user's wallet app (MetaMask / Rainbow / Trust / …) holds the key and
 * shows its own native confirmation prompt for every transaction. This app
 * never sees, inputs, or stores a private key on this path.
 *
 * API-SURFACE NOTES (verify at first compile — no Android toolchain exists on
 * this dev VM, see android/README.md):
 *  1. `com.reown.appkit.client.models.request.Request(method, params, chainId)`
 *     — constructor fields taken from `SentRequestResult.WalletConnect`
 *     (requestId, sessionTopic, method, params, chainId); if the build
 *     complains, the fix is one line in [request] below.
 *  2. `ModalDelegate` overrides — the compiler will list any missing ones;
 *     the three load-bearing callbacks ([onSessionApproved],
 *     [onSessionRequestResponse], [onSessionDelete]) use model types verified
 *     against the reown-kotlin source (`ApprovedSession.WalletConnectSession`,
 *     `SessionRequestResponse`, `JsonRpcResult` / `JsonRpcError`).
 *  3. `Modal.Model.Token(name, symbol, decimals)` in [qdayChain].
 *
 * All Reown calls are funnelled through this one file so any API drift is a
 * single-file fix — the ViewModel and client never import Reown types.
 */
class WalletConnectManager(private val appContext: Context) {

    // ------------------------------------------------------------ public state

    private val _address = MutableStateFlow<String?>(null)
    val address: StateFlow<String?> = _address.asStateFlow()

    private val _connecting = MutableStateFlow(false)
    val connecting: StateFlow<Boolean> = _connecting.asStateFlow()

    /** Pairing URI (`wc:…`) shown as a QR code while waiting for approval. */
    private val _pairingUri = MutableStateFlow<String?>(null)
    val pairingUri: StateFlow<String?> = _pairingUri.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // ------------------------------------------------------------ internals

    private var initialized = false

    /**
     * The app only ever has ONE outstanding wallet request at a time (every
     * write is gated behind a modal in-app confirm dialog), so a single-slot
     * pending request is correct. The delegate completes it when the wallet
     * answers; [withTimeout] in [request] bounds the wait.
     */
    private data class PendingRequest(val method: String, val deferred: CompletableDeferred<String>)
    private var pendingRequest: PendingRequest? = null

    private val sessionPrefs
        get() = appContext.getSharedPreferences("paysentry_wc_session", Context.MODE_PRIVATE)

    /** Last connected address (public info, safe in plain prefs) — used to restore the session after an app restart. */
    fun storedAddress(): String? = sessionPrefs.getString("address", null)

    // ------------------------------------------------------------ lifecycle

    fun initialize() {
        if (initialized) return
        val application = appContext.applicationContext as Application
        val metadata = Core.Model.AppMetaData(
            name = ChainConfig.APP_NAME,
            description = ChainConfig.APP_DESCRIPTION,
            url = ChainConfig.APP_URL,
            icons = listOf(ChainConfig.APP_ICON_URL),
            redirect = ChainConfig.APP_REDIRECT_URI,
        )
        CoreClient.initialize(
            projectId = ChainConfig.REOWN_PROJECT_ID,
            connectionType = ConnectionType.AUTOMATIC,
            application = application,
            metaData = metadata,
        )
        AppKit.initialize(
            init = Modal.Params.Init(CoreClient),
            onSuccess = {},
            onError = { _error.value = it.throwable.message },
        )
        AppKit.setChains(listOf(qdayChain))
        AppKit.setDelegate(delegate)
        initialized = true
    }

    /** Starts a pairing: the wallet app scans the QR / opens the deep link and the user approves there. */
    fun connect() {
        if (_address.value != null) return
        _connecting.value = true
        _error.value = null
        val namespaces = mapOf(
            "eip155" to Modal.Model.Namespace.Proposal(
                chains = listOf(ChainConfig.WC_CHAIN_CAIP),
                methods = listOf(
                    "eth_sendTransaction",
                    "wallet_switchEthereumChain",
                    "wallet_addEthereumChain",
                ),
                events = listOf("chainChanged", "accountsChanged"),
            ),
        )
        AppKit.connect(
            connectParams = Modal.Params.ConnectParams(
                sessionNamespaces = namespaces,
                pairing = CoreClient.Pairing.create(),
            ),
            onSuccess = { uri -> _pairingUri.value = uri },
            onError = { err ->
                _connecting.value = false
                _error.value = err.throwable.message ?: "Could not start WalletConnect pairing."
            },
        )
    }

    fun cancelConnect() {
        _connecting.value = false
        _pairingUri.value = null
    }

    fun disconnect() {
        AppKit.disconnect(
            onSuccess = { clearSession() },
            onError = { _error.value = it.throwable.message },
        )
    }

    fun clearError() {
        _error.value = null
    }

    /** Called from MainActivity when the wallet returns via `paysentry://request`. */
    fun handleDeepLink(uri: Uri) {
        AppKit.handleDeepLink(uri.toString()) { _error.value = it.throwable.message }
    }

    // ------------------------------------------------------------ transactions

    /**
     * Sends an `eth_sendTransaction` to the connected wallet. The wallet shows
     * its native confirmation prompt; this suspends until the user confirms
     * (returns the tx hash) or rejects (throws).
     */
    suspend fun sendTransaction(from: String, to: String, data: String, value: BigInteger = BigInteger.ZERO): String {
        ensureCorrectChain()
        val tx = JSONObject().apply {
            put("from", from)
            put("to", to)
            put("data", data)
            put("value", "0x" + value.toString(16))
        }
        val params = JSONArray().put(tx).toString()
        return request("eth_sendTransaction", params)
    }

    /**
     * Makes sure the wallet is on QDay Aevum Testnet (chain 44005) before any
     * transaction. Requests `wallet_switchEthereumChain`; if the chain is
     * unknown to the wallet (error 4902) it is added first with
     * `wallet_addEthereumChain`. A user rejection surfaces as a clear error.
     */
    suspend fun ensureCorrectChain() {
        if (_address.value == null) throw IllegalStateException("Wallet not connected")
        val switchParams = JSONArray()
            .put(JSONObject().put("chainId", ChainConfig.WC_CHAIN_HEX))
            .toString()
        try {
            request("wallet_switchEthereumChain", switchParams)
        } catch (e: WalletRequestException) {
            if (e.code == 4902) {
                addChain()
                request("wallet_switchEthereumChain", switchParams)
            } else {
                throw e
            }
        }
    }

    private suspend fun addChain() {
        val params = JSONArray().put(
            JSONObject().apply {
                put("chainId", ChainConfig.WC_CHAIN_HEX)
                put("chainName", ChainConfig.WC_CHAIN_NAME)
                put("nativeCurrency", JSONObject().apply {
                    put("name", "tQDAY")
                    put("symbol", "tQDAY")
                    put("decimals", 18)
                })
                put("rpcUrls", JSONArray().put(ChainConfig.RPC_URL))
                put("blockExplorerUrls", JSONArray().put(ChainConfig.EXPLORER_URL))
            },
        ).toString()
        request("wallet_addEthereumChain", params)
    }

    /**
     * One generic JSON-RPC request over the WalletConnect session.
     * `AppKit.request`'s onSuccess only means "sent to the relay" — the real
     * result arrives later via the delegate's `onSessionRequestResponse`.
     */
    private suspend fun request(method: String, params: String): String {
        val deferred = CompletableDeferred<String>()
        pendingRequest = PendingRequest(method, deferred)
        try {
            AppKit.request(
                request = Request(
                    method = method,
                    params = params,
                    chainId = ChainConfig.WC_CHAIN_CAIP,
                ),
                onSuccess = { _: SentRequestResult -> },
                onError = { t -> deferred.completeExceptionally(t) },
            )
            return withTimeout(5 * 60 * 1000L) { deferred.await() }
        } finally {
            if (pendingRequest?.deferred === deferred) pendingRequest = null
        }
    }

    // ------------------------------------------------------------ delegate

    private val delegate = object : ModalDelegate {
        override fun onSessionApproved(approvedSession: Modal.Model.ApprovedSession) {
            val accounts = when (approvedSession) {
                is Modal.Model.ApprovedSession.WalletConnectSession -> approvedSession.accounts
                is Modal.Model.ApprovedSession.CoinbaseSession ->
                    listOf("eip155:${approvedSession.networkId}:${approvedSession.address}")
            }
            extractAddress(accounts)?.let { addr ->
                _address.value = addr
                sessionPrefs.edit().putString("address", addr).apply()
                _connecting.value = false
                _pairingUri.value = null
                _error.value = null
            }
        }

        override fun onSessionRejected(reason: String?) {
            _connecting.value = false
            _pairingUri.value = null
            _error.value = reason ?: "Connection rejected in the wallet."
        }

        override fun onSessionUpdate(updatedSession: Modal.Model.UpdatedSession) {
            val accounts = updatedSession.namespaces.values.flatMap { it.accounts }
            extractAddress(accounts)?.let { addr ->
                _address.value = addr
                sessionPrefs.edit().putString("address", addr).apply()
            }
        }

        override fun onSessionExtend(session: Modal.Model.Session) {
            // Session lifetime extended — nothing to update.
        }

        override fun onSessionEvent(sessionEvent: Modal.Model.SessionEvent) {
            // chainChanged / accountsChanged arrive here; the next request
            // re-checks the chain via ensureCorrectChain().
        }

        override fun onSessionDelete(deletedSession: Modal.Model.DeletedSession) {
            clearSession()
        }

        override fun onSessionRequestResponse(response: Modal.Model.SessionRequestResponse) {
            val pending = pendingRequest ?: return
            if (response.method != pending.method) return
            when (val result = response.result) {
                is Modal.Model.JsonRpcResponse.JsonRpcResult ->
                    pending.deferred.complete(result.result?.toString() ?: "")
                is Modal.Model.JsonRpcResponse.JsonRpcError ->
                    pending.deferred.completeExceptionally(
                        WalletRequestException(result.code, result.message),
                    )
            }
        }

        override fun onProposalExpired() {
            if (_connecting.value) {
                _connecting.value = false
                _pairingUri.value = null
                _error.value = "Pairing expired — please try connecting again."
            }
        }

        override fun onRequestExpired() {
            pendingRequest?.deferred?.completeExceptionally(
                WalletRequestException(-1, "Wallet request expired."),
            )
            pendingRequest = null
        }

        override fun onConnectionStateChange(state: Modal.Model.ConnectionState) {
            // Relay connectivity changes — surfaced via request errors if any.
        }

        override fun onError(error: Modal.Model.Error) {
            _error.value = error.throwable.message
        }
    }

    // ------------------------------------------------------------ helpers

    private fun clearSession() {
        _address.value = null
        _connecting.value = false
        _pairingUri.value = null
        sessionPrefs.edit().remove("address").apply()
    }

    /** Accounts arrive as CAIP-10 strings (`eip155:44005:0x…`) — take the address part. */
    private fun extractAddress(accounts: List<String>): String? =
        accounts
            .firstOrNull { it.startsWith("eip155:") }
            ?.substringAfterLast(":")
            ?.takeIf { it.startsWith("0x") }

    companion object {
        /** QDay Aevum Testnet as a Reown chain — shown in the wallet during connect. */
        val qdayChain = Modal.Model.Chain(
            chainName = ChainConfig.WC_CHAIN_NAME,
            chainNamespace = "eip155",
            chainReference = ChainConfig.CHAIN_ID.toString(),
            requiredMethods = listOf(
                "eth_sendTransaction",
                "wallet_switchEthereumChain",
                "wallet_addEthereumChain",
            ),
            optionalMethods = emptyList(),
            events = listOf("chainChanged", "accountsChanged"),
            token = Modal.Model.Token(name = "tQDAY", symbol = "tQDAY", decimals = 18),
            rpcUrl = ChainConfig.RPC_URL,
            blockExplorerUrl = ChainConfig.EXPLORER_URL,
        )
    }
}

/** A JSON-RPC error returned by the wallet (e.g. 4001 user rejected, 4902 chain not added). */
class WalletRequestException(val code: Int, message: String) : RuntimeException(
    when (code) {
        4001 -> "Rejected in the wallet."
        4902 -> "QDay Aevum Testnet is not in the wallet."
        else -> message,
    },
)

/** [TxSigner] that routes every transaction through the WalletConnect session. */
class WalletConnectSigner(
    private val manager: WalletConnectManager,
    private val addressProvider: () -> String?,
) : TxSigner {
    override val address: String
        get() = addressProvider() ?: throw IllegalStateException("Wallet not connected")

    override suspend fun sendTransaction(to: String, data: String, value: BigInteger): String =
        manager.sendTransaction(address, to, data, value)
}
