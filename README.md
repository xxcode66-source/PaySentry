<div align="center">

# 🛡 PaySentry

**Trustless Confirmation of Payee for the agentic economy.**

Check first. Pay second. Always.

Built for the **[QDay Aevum Builder Challenge #1](https://dorahacks.io/hackathon/qday)** · Confirmation of Payee track · QDay Aevum Testnet (chain 44005) · tUSD8

[Live Demo](https://paysentry-gold.vercel.app) · [Guided Demo Flow](#-demo-day-script) · [Architecture](#-architecture) · [Deploy](#-deploy-your-own)

---

## 🔴 Live deployment

Contracts are **deployed and running on QDay Aevum Testnet** (chain 44005).

| Contract | Address |
|---|---|
| **PayeeRegistry** | [`0xfFB0288590944e42aFF84033a8FF5A6c35d34b22`](https://explorer-test.qday.info/address/0xfFB0288590944e42aFF84033a8FF5A6c35d34b22) |
| **PaymentGuard** | [`0x47e29aB215712b887F3A642d9ba60Df8d6F83828`](https://explorer-test.qday.info/address/0x47e29aB215712b887F3A642d9ba60Df8d6F83828) |
| **Deployer / first verifier** | `0x5225c6c5e6CB3DD353b2355AeE2850592892D7F2` |

Verified live via RPC: `registry.isVerifier(deployer) == true` and `guard.registry() == registry`. Add the chain to your wallet (chain ID **44005**, RPC `https://rpc-test.qday.info`) and claim test tokens from the [faucet](https://faucet.qday.info/en) to try the console against the live contracts.

</div>

---

## What is this?

Banks solved "am I paying the right account?" years ago with **Confirmation of Payee** (UK, 2020) and **Verification of Payee** (EU, mandatory since Oct 2025). Blockchain — where transfers are irreversible and AI agents are starting to pay autonomously — has nothing equivalent.

**PaySentry brings that safety rail on-chain:**

1. **PayeeRegistry** — payees claim an identity on-chain; trusted verifiers endorse `address → name` pairs (a federated trust model). 
2. **PaymentGuard** — every payment runs the CoP check first. `FULL MATCH` proceeds, `CLOSE MATCH` warns, `NO MATCH` / `NOT FOUND` **revert the transaction on-chain** before any token moves.
3. **Bounded agent sessions** — give an AI agent a scoped session (per-tx limit, lifetime cap, expiry, instant revocation). Limits are enforced by the contract at execution time, not by the agent's code. Agents are **always enforced** — the guard physically cannot execute a mismatched payment.

Every check and executed payment emits events → a permanent, verifiable audit trail with zero backend and zero databases. **The chain is the database.** (One exception, see [Known limitations](#️-known-limitations--honest-scope): in Enforce mode a blocked payment reverts, and a revert wipes that call's logs, so blocked attempts leave no event in the trail — the failed transaction itself is still on-chain by hash.)

---

## ✅ Judging criteria — how PaySentry addresses them

The live [DoraHacks page](https://dorahacks.io/hackathon/qday/detail) lists 7 criteria (no weights published):

| Criterion | How PaySentry addresses it |
|---|---|
| **Real-world usefulness** | Mirrors UK CoP / EU VoP semantics that banks already run; targets APP-fraud, invoice-redirect scams, and prompt-injected agent payments. Realistic merchant + agent workflow; the guard is a drop-in for any checkout or invoice flow. |
| **Technical Execution** | Zero-dependency Solidity (no OZ import risk), bounded-gas matching (64-char cap, two-row Levenshtein), reentrancy guards, custom errors, least-privilege sessions enforced at the execution layer, 28 Foundry unit tests incl. a fuzz test on the matcher, plus 12 invariant tests (256 runs × 25 stateful calls, all passing). |
| **User Experience** | Live predicted-verdict chips as you type (client-side mirror of the contract logic), animated verdict cards, plain-language error toasts, wrong-network prompts, mobile-responsive light UI (warm white + wood brown) with the robot-cat mascot drifting in the hero background. |
| **Completeness** | The full flow works end-to-end on Aevum testnet, proven live: register → attest → check → guarded pay → agent session + agentPay. Register "PaySentry Agent" ([tx](https://explorer-test.qday.info/tx/0x3b1017507757c9a9cb89a63ea89bba35de6148ab953025a10fdbb69b8c91d130)), guarded pay to "paysentry" ([tx](https://explorer-test.qday.info/tx/0x66ce25c7e7c2f31fb60c32703ae714e2621cb405bb38cdd21a04df54f51a3aaa)), session 0 + agentPay ([tx](https://explorer-test.qday.info/tx/0xafe265a54a1fc4873f06ca1a870941f853a89610e87e8328daa9f905d087b0ff)). |
| **Innovation & Creativity** | First trustless Confirmation-of-Payee for agent payments. Federated verifier attestations instead of a centralized name service, plus an MCP server (7 tools) so AI agents can check and pay through the guard themselves. |
| **Code Quality** | Clean, documented, reproducible: this README (architecture, per-contract spec, turnkey deploy, known limitations), an in-app docs page (`/docs`), a pure-viem SDK (`sdk/`), Foundry tests (28 unit + fuzz, 12 invariant), and a deploy script that reproduces the live deployment. Source is public in this repo; Blockscout verification of both contracts is linked from the submission. |
| **Demo Quality** | A 6-step in-app guided demo (`/demo`) plus a scripted agent CLI (`scripts/agent.mjs`) that first *self-aborts* on a mismatch — then shows the guard reverting a forced attempt. Every step ends with an explorer link. A recorded demo video (2:50, [YouTube](https://www.youtube.com/watch?v=EQj7LxwiwzM), unlisted) is embedded in the guided demo and linked in the submission. |

---

## 🏗 Architecture

```mermaid
flowchart LR
    subgraph Client["Browser (Next.js + wagmi)"]
        UI[Dashboard: Verify / Pay / Sessions / Audit]
        SIM["Client-side matcher mirror<br/>(live predicted verdict)"]
    end

    subgraph Agent["Autonomous agent (CLI)"]
        BOT["scripts/agent.mjs<br/>pre-flight check → agentPay"]
    end

    subgraph Chain["QDay Aevum Testnet (44005)"]
        REG["PayeeRegistry<br/>• registerPayee (self-claim)<br/>• attest / revoke (verifiers)<br/>• checkPayee → 4-level verdict"]
        GUARD["PaymentGuard<br/>• executeGuarded (Warn/Enforce)<br/>• createSession / agentPay<br/>• caps · expiry · revoke"]
        TUSD8["tUSD8 (6-dec ERC-20)"]
        EVENTS["Events = the audit trail<br/>GuardCheck · PaymentExecuted · PaymentBlocked<br/>AgentPaymentBlocked · PayeeAttested …"]
    end

    UI -- "eth_call / eth_sendRawTransaction" --> REG & GUARD
    BOT -- "agentPay(session, payee, name, amt)" --> GUARD
    GUARD -- "checkPayee(payee, name)" --> REG
    GUARD -- "transferFrom payer→payee" --> TUSD8
    REG & GUARD -- "emit" --> EVENTS
```

**Verdict semantics** (mirroring UK CoP):

| Verdict | Meaning | Guard behavior (Enforce) |
|---|---|---|
| `FULL MATCH` (3) | Names identical after normalization | ✅ proceeds |
| `CLOSE MATCH` (2) | Typo-level Levenshtein distance | ✅ proceeds, flagged |
| `NO MATCH` (1) | Address known, name wrong | ❌ **reverts on-chain** |
| `NOT FOUND` (0) | Address has no identity at all | ❌ **reverts on-chain** |

Normalization: ASCII-lowercase, punctuation stripped, whitespace collapsed — `"  Budi  Santoso!!!"` ≡ `"budi santoso"`. Close-match tolerance is length-tiered (≥24 chars → distance ≤3; ≥12 → ≤2; ≥5 → ≤1; shorter → exact only).

---

## 📂 Repository layout

```
paysentry/
├── contracts/                  # Foundry project (zero external deps besides forge-std)
│   ├── src/PayeeRegistry.sol   # Identity registry + the checkPayee primitive
│   ├── src/PaymentGuard.sol    # CoP-gated payments + bounded agent sessions
│   ├── src/token/IERC20.sol    # Vendored minimal interface
│   ├── src/utils/ReentrancyGuard.sol
│   ├── test/PaySentry.t.sol    # 28 tests (matching, guard, sessions, fuzz)
│   └── script/Deploy.s.sol     # Deploys both, saves deployments/<chainId>.json
└── app/                        # Next.js 14 + wagmi v2 + RainbowKit + R3F + framer-motion
    ├── src/lib/web3/           # chain config, ABIs, addresses, providers
    ├── src/lib/cop/simulate.ts # TS mirror of the on-chain matcher (live predictions)
    ├── src/components/         # landing (mascot hero + dimmed 3D globe), dashboard panels, demo wizard
    └── scripts/agent.mjs       # the autonomous-agent CLI
└── sdk/                        # paysentry-sdk — drop-in CoP guard (pure viem)
    ├── src/index.ts            # guardPay, checkPayee, createAgentSession, …
    └── README.md               # usage + API reference
└── mcp-server/                 # MCP server (stdio) — 7 tools, read-only + gated write
    ├── src/                    # server bootstrap, tool handlers, chain + audit logic
    ├── test/stdio-test.mjs     # minimal MCP stdio test client
    └── USAGE.md                # how to run + tool list
```

---

## 🚀 Deploy your own

### 1. Prerequisites

- Node.js ≥ 18, Git
- [Foundry](https://book.getfoundry.sh/) (`forge`, `cast`)
- MetaMask (or any injected wallet)

### 2. Test funds

Add the QDay Aevum Testnet to your wallet (chain ID **44005**, RPC `https://rpc-test.qday.info`) and claim **tQDAY** (gas) + **tUSD8** from the [faucet](https://faucet.qday.info/en). Claim for **3–4 addresses** (payer, payee, agent) — the faucet has a cooldown.

### 3. Deploy the contracts

```bash
cd contracts
export DEPLOYER_PRIVATE_KEY=0x...        # a wallet you own — never commit this
forge script script/Deploy.s.sol \
  --rpc-url https://rpc-test.qday.info \
  --broadcast
```

This deploys `PayeeRegistry` + `PaymentGuard` (deployer becomes the first verifier) and writes `deployments/44005.json`.

### 4. Configure & run the app

```bash
cd ../app
cp .env.example .env.local
# paste NEXT_PUBLIC_REGISTRY_ADDRESS / NEXT_PUBLIC_GUARD_ADDRESS from the deploy output
npm install
npm run dev        # http://localhost:3000
```

### 5. Run the agent

```bash
cd app
export AGENT_PRIVATE_KEY=0x<agent wallet key>
export GUARD_ADDRESS=0x<guard>
export REGISTRY_ADDRESS=0x<registry>
node scripts/agent.mjs inspect --session 0
node scripts/agent.mjs pay --session 0 --payee 0x<PAYEE> --name "Warung Maju Jaya" --amount 2
```

### 6. Ship the frontend

Deploy `app/` to Vercel (root directory: `app`). Set these env vars in **Vercel → Settings → Environment Variables** (all environments) — they are read at build time, so `.env.local` alone will not reach a Vercel deploy:

```
NEXT_PUBLIC_CHAIN_ID=44005
NEXT_PUBLIC_RPC_URL=https://rpc-test.qday.info
NEXT_PUBLIC_EXPLORER_URL=https://explorer-test.qday.info
NEXT_PUBLIC_REGISTRY_ADDRESS=0xfFB0288590944e42aFF84033a8FF5A6c35d34b22
NEXT_PUBLIC_GUARD_ADDRESS=0x47e29aB215712b887F3A642d9ba60Df8d6F83828
NEXT_PUBLIC_TUSD8_ADDRESS=0x456569838f1d43009A91ebA4263147Afd7233483
```

Then redeploy. Without the two address vars the UI shows "Contracts not configured yet". No server, no database — a static Next.js app reading public RPC.

---

## 🎬 Demo Day script

Open **`/demo`** in the app — a 6-step guided flow with copy-paste commands:

1. **Setup** — connect wallet, switch network, faucet tokens for payer/payee/agent.
2. **Register** — payee claims `"Warung Maju Jaya"` (self-claimed).
3. **Attest** — the verifier endorses it → identity level becomes **ATTESTED**.
4. **Verify** — a `FULL MATCH` verdict… then a one-character typo drops it to `CLOSE MATCH`.
5. **Agent session** — bounded session (e.g. max 5 tUSD8/tx, 50 total, 7 days). Run the agent: it pre-flight-checks the payee, sees `FULL MATCH`, pays — receipt lands on-chain.
6. **The scam attempt** — same command with an impostor name. The agent *self-aborts*; with `--force` the guard **reverts the transaction on-chain**. The failed transaction is visible by hash in the explorer — note it leaves no event in the Audit tab, because a revert wipes that call's logs (see [Known limitations](#️-known-limitations--honest-scope)).

> 📋 A condensed, judge-facing runbook with exact commands, one-liners and backup
> talking points is in **[`docs/demo-cheatsheet.md`](docs/demo-cheatsheet.md)**.

---

## 🔒 Security notes

- **No custody** — the guard never holds tokens; payments are `transferFrom(payer → payee)` immediately after the check. An approval covers exactly what the user intends to move.
- **Session limits are on-chain** — per-tx, lifetime cap, expiry and revocation are checked in `agentPay` *before* the token transfer, enforced by the contract regardless of agent behavior.
- **Agents cannot bypass the check** — there is no non-guarded path through `PaymentGuard`.
- **Bounded gas** — names are capped at 64 normalized chars; worst-case matcher cost is a few hundred kGas (measured in tests).
- **Every completed check is auditable** — `GuardCheck` fires for every check that completes (even in Warn mode), `PaymentExecuted` records successes permanently. In Enforce mode a blocked payment reverts, which wipes that call's logs — so blocked attempts are *not* recorded in the on-chain audit trail (see [Known limitations](#️-known-limitations--honest-scope)).

## ⚠️ Known limitations & honest scope

Independent audit (28 Nov 2026): [audit-report-2026-11-28.md](audit-report-2026-11-28.md) — 0 Critical/High, 3 Medium (disclosed here and in `/docs`), 7 Low, 13 Info. Both contracts are verified on Blockscout; the audit also verified the deployed bytecode byte-for-byte against the repo source.

- **Blocked payments leave no audit-trail record.** In Enforce mode the guard emits `PaymentBlocked` / `AgentPaymentBlocked` and then reverts — and a revert wipes all logs of that call. The live "Blocked: 0" count is structural, not proof that nothing was ever blocked. The failed transaction itself remains on-chain by hash.
- **Live usage is still thin, but growing.** As of 29 Nov 2026 the audit trail holds 57 events (9 checks, 9 payments — 8 direct guarded pays + 1 via agent session, 2 session creations, 37 registry). Seven payees are named on-chain: "paysentry" (Attested, 1 attestation), "au", "PaySentry Agent", "Warung Maju Jaya", "Kopi Senja", "Toko Berkah" and "yo" (all SelfClaimed; the three merchants are seeded demo identities). Agent session #0 has been created and used for a live `agentPay` ([tx](https://explorer-test.qday.info/tx/0xafe265a54a1fc4873f06ca1a870941f853a89610e87e8328daa9f905d087b0ff)). A second session (#1, 30 days, for judges) was created 29 Nov 2026 ([tx](https://explorer-test.qday.info/tx/0xb96c397c48dd6badd4e4b5cd317751998abfd29a03cf126ee747805983614982)).
- The verifier set is deployed-managed today — a real deployment would add verifier onboarding, staking/slash for attestations, and multi-party quorum.
- Matching is ASCII-only and English-style; i18n normalization (Unicode folding, transliteration) is roadmap.
- `checkPayee` compares against self-claimed + attested names; there is no KYC gate — trust derives from *who attests*, which is the point of the federated model.
- The QDay SDK / Agent APIs are planned for mainnet (Q1 2027); PaySentry deliberately builds on raw EVM primitives so it works today and ports unchanged.

## 🗺 Roadmap

1. Verifier reputation with stake-weighted attestations (ERC-8004 Reputation-style).
2. Cross-payee trust graph: "3 of 5 verifiers endorse" threshold rules.
3. SDK package (`paysentry-sdk`) — one-line `guardPay()` for any dapp checkout.
4. Paymaster integration: gasless guarded payments via ERC-4337 smart accounts.
5. On-chain dispute/flag flow with reputation halving.

## 🙏 Built on

- **QDay Aevum** — post-quantum, EVM-compatible testnet for the agentic economy
- **tUSD8** — the challenge stablecoin (ERC-20, 6 decimals)
- Foundry · Next.js · wagmi/viem · RainbowKit · react-three-fiber · framer-motion

## License

MIT — see [LICENSE](./LICENSE). Build on it, fork it, ship it.
