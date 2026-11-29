package com.paysentry.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.web3j.abi.FunctionEncoder
import org.web3j.abi.FunctionReturnDecoder
import org.web3j.abi.TypeReference
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Bool
import org.web3j.abi.datatypes.Function
import org.web3j.abi.datatypes.Type
import org.web3j.abi.datatypes.Utf8String
import org.web3j.abi.datatypes.generated.Uint256
import org.web3j.protocol.Web3j
import org.web3j.protocol.core.DefaultBlockParameterName
import org.web3j.protocol.core.methods.request.Transaction
import org.web3j.protocol.http.HttpService
import java.math.BigInteger

/**
 * How a transaction gets signed and sent. Two implementations exist and the
 * client does not care which one is active:
 * - [WalletConnectSigner] — `eth_sendTransaction` to the user's wallet app,
 *   which shows its own confirmation prompt.
 * - [LocalWalletSigner] — local signing with the in-app wallet's key (held
 *   only in memory; the seed lives encrypted in the Keystore).
 *
 * Every write is gated behind an in-app confirmation dialog in the UI before
 * [sendTransaction] is ever called — cancelling the dialog sends nothing.
 */
interface TxSigner {
    val address: String

    /** Sends a transaction (from = [address]) and returns the tx hash. Suspends until the wallet confirms or rejects. */
    suspend fun sendTransaction(to: String, data: String, value: BigInteger = BigInteger.ZERO): String
}

/**
 * Thin web3j wrapper around PaySentry's contracts.
 *
 * Uses raw contract calls (Function + eth_call) rather than generated Java wrappers.
 * Output parameters use anonymous `TypeReference<T>()` objects — the idiomatic web3j
 * pattern that avoids Kotlin generic-inference issues with `TypeReference.create(Class)`.
 *
 * Reads stay on web3j `eth_call`. Writes go through the active [TxSigner] —
 * this class holds NO private key anymore.
 */
class PaySentryClient {
    internal val web3j: Web3j = Web3j.build(HttpService(ChainConfig.RPC_URL))

    private var signer: TxSigner? = null

    fun setSigner(s: TxSigner?) {
        signer = s
    }

    fun address(): String? = signer?.address

    // ------------------------------------------------------------------ registry

    /** checkPayee(payee, name) → (result uint8, matchedAs string, level uint8) */
    suspend fun checkPayee(payee: String, name: String): CoPVerdict = withContext(Dispatchers.IO) {
        val fn = Function(
            "checkPayee",
            listOf<Type<*>>(Address(payee), Utf8String(name)),
            listOf<TypeReference<*>>(
                object : TypeReference<Uint256>() {},
                object : TypeReference<Utf8String>() {},
                object : TypeReference<Uint256>() {},
            ),
        )
        val decoded = read(fn, ChainConfig.REGISTRY_ADDRESS)
        val result = (decoded.getOrNull(0) as? Uint256)?.value?.toInt() ?: 0
        val matchedAs = (decoded.getOrNull(1) as? Utf8String)?.value ?: ""
        val level = (decoded.getOrNull(2) as? Uint256)?.value?.toInt() ?: 0
        CoPVerdict(MatchResult.fromCode(result), matchedAs, level)
    }

    /** payeeOf(payee) → (displayName, registeredAt, level, attestations) */
    suspend fun payeeOf(payee: String): PayeeIdentity = withContext(Dispatchers.IO) {
        val fn = Function(
            "payeeOf",
            listOf<Type<*>>(Address(payee)),
            listOf<TypeReference<*>>(
                object : TypeReference<Utf8String>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Uint256>() {},
            ),
        )
        val decoded = read(fn, ChainConfig.REGISTRY_ADDRESS)
        PayeeIdentity(
            displayName = (decoded.getOrNull(0) as? Utf8String)?.value ?: "",
            registeredAt = (decoded.getOrNull(1) as? Uint256)?.value?.toLong() ?: 0,
            level = (decoded.getOrNull(2) as? Uint256)?.value?.toInt() ?: 0,
            attestationCount = (decoded.getOrNull(3) as? Uint256)?.value?.toLong() ?: 0,
            isRegistered = (decoded.getOrNull(1) as? Uint256)?.value?.toLong()?.let { it > 0 } ?: false,
        )
    }

    suspend fun isVerifier(addr: String): Boolean = withContext(Dispatchers.IO) {
        val fn = Function(
            "isVerifier",
            listOf<Type<*>>(Address(addr)),
            listOf<TypeReference<*>>(object : TypeReference<Bool>() {}),
        )
        val decoded = read(fn, ChainConfig.REGISTRY_ADDRESS)
        (decoded.getOrNull(0) as? Bool)?.value ?: false
    }

    // ------------------------------------------------------------------ guard (read)

    suspend fun sessionIdsOf(owner: String): List<Long> = withContext(Dispatchers.IO) {
        val fn = Function(
            "getSessionIds",
            listOf<Type<*>>(Address(owner)),
            listOf<TypeReference<*>>(object : TypeReference<org.web3j.abi.datatypes.DynamicArray<Uint256>>() {}),
        )
        val decoded = read(fn, ChainConfig.GUARD_ADDRESS)
        val arr = decoded.getOrNull(0) as? org.web3j.abi.datatypes.DynamicArray<*>
        arr?.value?.mapNotNull { (it as? Uint256)?.value?.toLong() } ?: emptyList()
    }

    suspend fun session(id: Long): AgentSession = withContext(Dispatchers.IO) {
        val fn = Function(
            "sessions",
            listOf<Type<*>>(Uint256(BigInteger.valueOf(id))),
            listOf<TypeReference<*>>(
                object : TypeReference<Address>() {},
                object : TypeReference<Address>() {},
                object : TypeReference<Address>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Uint256>() {},
                object : TypeReference<Bool>() {},
                object : TypeReference<Uint256>() {},
            ),
        )
        val decoded = read(fn, ChainConfig.GUARD_ADDRESS)
        AgentSession(
            id = id,
            owner = (decoded.getOrNull(0) as? Address)?.value ?: "",
            agent = (decoded.getOrNull(1) as? Address)?.value ?: "",
            token = (decoded.getOrNull(2) as? Address)?.value ?: "",
            maxPerTx = (decoded.getOrNull(3) as? Uint256)?.value?.toLong() ?: 0,
            capTotal = (decoded.getOrNull(4) as? Uint256)?.value?.toLong() ?: 0,
            spentTotal = (decoded.getOrNull(5) as? Uint256)?.value?.toLong() ?: 0,
            expiresAt = (decoded.getOrNull(6) as? Uint256)?.value?.toLong() ?: 0,
            active = (decoded.getOrNull(7) as? Bool)?.value ?: false,
        )
    }

    // ------------------------------------------------------------------ writes

    /** registerPayee(displayName) */
    suspend fun registerPayee(displayName: String): String = withContext(Dispatchers.IO) {
        requireNotNull(signer) { "Wallet not connected" }
        val fn = Function(
            "registerPayee",
            listOf<Type<*>>(Utf8String(displayName)),
            emptyList(),
        )
        send(fn, ChainConfig.REGISTRY_ADDRESS)
    }

    /** attest(payee, name) — verifier only */
    suspend fun attest(payee: String, name: String): String = withContext(Dispatchers.IO) {
        requireNotNull(signer) { "Wallet not connected" }
        val fn = Function(
            "attest",
            listOf<Type<*>>(Address(payee), Utf8String(name)),
            emptyList(),
        )
        send(fn, ChainConfig.REGISTRY_ADDRESS)
    }

    /** executeGuarded(token, payee, name, amount, mode) → tx hash or blocked */
    suspend fun executeGuarded(
        payee: String,
        name: String,
        amountWei: BigInteger,
        enforce: Boolean = true,
    ): GuardedPaymentResult = withContext(Dispatchers.IO) {
        requireNotNull(signer) { "Wallet not connected" }

        val verdict = checkPayee(payee, name)
        val bad = verdict.result.isBad
        if (bad && enforce) {
            return@withContext GuardedPaymentResult(verdict, paid = false, txHash = null)
        }

        // Only approve when the current allowance is insufficient — with a
        // wallet app every approve is an extra confirmation prompt, so avoid
        // the unconditional approve the old code sent on every payment.
        ensureAllowance(ChainConfig.TUSD8_ADDRESS, ChainConfig.GUARD_ADDRESS, amountWei)

        val fn = Function(
            "executeGuarded",
            listOf<Type<*>>(
                Address(ChainConfig.TUSD8_ADDRESS),
                Address(payee),
                Utf8String(name),
                Uint256(amountWei),
                Uint256(BigInteger.valueOf(if (enforce) 1L else 0L)),
            ),
            listOf<TypeReference<*>>(object : TypeReference<Uint256>() {}),
        )
        val tx = send(fn, ChainConfig.GUARD_ADDRESS)
        GuardedPaymentResult(verdict, paid = true, txHash = tx)
    }

    /** createSession(agent, token, maxPerTx, capTotal, durationSec, mode=Enforce) */
    suspend fun createSession(
        agent: String,
        maxPerTxWei: BigInteger,
        capTotalWei: BigInteger,
        durationSeconds: Long,
    ): String = withContext(Dispatchers.IO) {
        requireNotNull(signer) { "Wallet not connected" }

        ensureAllowance(ChainConfig.TUSD8_ADDRESS, ChainConfig.GUARD_ADDRESS, capTotalWei)

        val fn = Function(
            "createSession",
            listOf<Type<*>>(
                Address(agent),
                Address(ChainConfig.TUSD8_ADDRESS),
                Uint256(maxPerTxWei),
                Uint256(capTotalWei),
                Uint256(BigInteger.valueOf(durationSeconds)),
                Uint256(BigInteger.ONE),
            ),
            emptyList(),
        )
        send(fn, ChainConfig.GUARD_ADDRESS)
    }

    suspend fun revokeSession(id: Long): String = withContext(Dispatchers.IO) {
        requireNotNull(signer) { "Wallet not connected" }
        val fn = Function(
            "revokeSession",
            listOf<Type<*>>(Uint256(BigInteger.valueOf(id))),
            emptyList(),
        )
        send(fn, ChainConfig.GUARD_ADDRESS)
    }

    // ------------------------------------------------------------------ erc20

    suspend fun balanceOf(token: String, owner: String): BigInteger = withContext(Dispatchers.IO) {
        val fn = Function(
            "balanceOf",
            listOf<Type<*>>(Address(owner)),
            listOf<TypeReference<*>>(object : TypeReference<Uint256>() {}),
        )
        val decoded = read(fn, token)
        (decoded.getOrNull(0) as? Uint256)?.value ?: BigInteger.ZERO
    }

    suspend fun tusd8Balance(owner: String): BigInteger =
        balanceOf(ChainConfig.TUSD8_ADDRESS, owner)

    /** allowance(owner, spender) via eth_call. */
    suspend fun allowance(token: String, owner: String, spender: String): BigInteger =
        withContext(Dispatchers.IO) {
            val fn = Function(
                "allowance",
                listOf<Type<*>>(Address(owner), Address(spender)),
                listOf<TypeReference<*>>(object : TypeReference<Uint256>() {}),
            )
            val decoded = read(fn, token)
            (decoded.getOrNull(0) as? Uint256)?.value ?: BigInteger.ZERO
        }

    // ------------------------------------------------------------------ internals

    /**
     * Approves [spender] only when the current allowance is below [amount].
     * Approves MaxUint256 once, so later payments/sessions need no further
     * approve prompt. The approve itself is covered by the same in-app
     * confirmation dialog as the action that triggered it.
     */
    private suspend fun ensureAllowance(token: String, spender: String, amount: BigInteger) {
        val owner = requireNotNull(signer?.address) { "Wallet not connected" }
        if (allowance(token, owner, spender) >= amount) return
        val fn = Function(
            "approve",
            listOf<Type<*>>(Address(spender), Uint256(MAX_UINT256)),
            listOf<TypeReference<*>>(object : TypeReference<Bool>() {}),
        )
        send(fn, token)
    }

    private suspend fun read(fn: Function, to: String): List<Type<*>> {
        val tx = Transaction.createEthCallTransaction(
            signer?.address ?: "0x0000000000000000000000000000000000000000",
            to,
            FunctionEncoder.encode(fn),
        )
        val resp = web3j.ethCall(tx, DefaultBlockParameterName.LATEST).send()
        if (resp.hasError()) throw RuntimeException(resp.error.message)
        return FunctionReturnDecoder.decode(resp.value, fn.outputParameters)
    }

    /** Sends the encoded call through the active signer (wallet app prompt, or local in-app signing). */
    private suspend fun send(fn: Function, to: String): String {
        val s = requireNotNull(signer) { "Wallet not connected" }
        return s.sendTransaction(to, FunctionEncoder.encode(fn))
    }

    /** Read the native token (tQDAY) balance for an address. */
    suspend fun nativeBalance(owner: String): BigInteger = withContext(Dispatchers.IO) {
        web3j.ethGetBalance(owner, DefaultBlockParameterName.LATEST).send().balance
    }

    companion object {
        /** 2^256 - 1 — one-time max approval so later writes skip the approve prompt. */
        val MAX_UINT256: BigInteger = BigInteger.TWO.pow(256).subtract(BigInteger.ONE)
    }
}
