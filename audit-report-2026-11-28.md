# PaySentry — Full Audit Report

**Date:** 28 Nov 2026 (23:30–00:00 WIB)
**Scope:** functional audit (Part A) + smart-contract security audit (Part B)
**Repo:** `~/workspace/PaySentry`, branch `main`, HEAD at time of audit: `ed556a7`
**Auditor method:** full source read, Foundry test suite, Slither 0.11.6, live read-only
calls against QDay Aevum Testnet (chain 44005) via `cast`, bytecode comparison
against a local build, and 6 temporary proof tests (run, then deleted).

## Limits of this audit (read first)

- **No funded wallet was available.** No transaction was sent. All live checks are
  read-only calls (`eth_call`), log reads, and `eth_call` simulations. Anything
  requiring a live write (registering, attesting, paying, creating a session)
  was verified in the Foundry suite instead — **agent sessions have never been
  exercised on-chain at all** (live `sessionCount == 0`).
- Contracts are **not verified on Blockscout** (SourceCode length 0). I compensated
  by comparing deployed runtime bytecode against a local build (§A.3) — both
  contracts match the repo source exactly.
- The live site UI was **not** re-tested in a browser in this audit (prior
  sessions verified it separately). This audit covers contracts, SDK, MCP server
  logic, and the audit-scan decoders.

## Verdict up front

| Question | Answer |
|---|---|
| Does PaySentry run correctly end-to-end? | **Yes, for the flows that have live data** (register → check → guarded pay, Warn and Enforce). See caveats in §A.5. |
| Critical / High severity issues? | **None found.** |
| Medium | **3** (all in the trust/audit-transparency layer, none puts funds at direct risk) |
| Low | **7** |
| Info | **13** |
| Foundry tests | **28 passed, 0 failed** (27 unit + 1 fuzz, 256 runs) |
| Slither 0.11.6 | 10 results, all INFO-level detectors; 0 High/Medium |

---

# Part A — Functional audit

## A.1 Live state (all re-checked 28 Nov 2026 ~23:45 WIB, head block 4,358,414)

| Check | Method | Result |
|---|---|---|
| `checkPayee(0x9f25…ef94, "au")` | `cast call` | **3 = FullMatch**, matchedAs `"au"`, level 1 (SelfClaimed) ✓ |
| `checkPayee(0x9f25…ef94, "not-the-name")` | `cast call` | **1 = NoMatch**, matchedAs `""`, level 1 ✓ |
| `checkPayee(0x000…0001, "au")` | `cast call` | **0 = NotFound**, level 0 ✓ |
| `payeeOf(0x9f25…ef94)` | `cast call` | `"au"`, registeredAt 1795530137 (2026-11-24T14:22:17Z), level 1, 0 attestations ✓ |
| `attestedNamesOf(0x9f25…ef94)` / `attestationCount` | `cast call` | `[]` / `0` ✓ |
| Registry `owner()` | `cast call` | `0x5225c6c5e6CB3DD353b2355AeE2850592892D7F2` (the deployer) ✓ |
| Registry `verifiers()` | `cast call` | `[0x5225…D7F2]` — **exactly one verifier, the deployer** (see M-1) |
| Guard `registry()` | `cast call` | `0xfFB0…b22` ✓ |
| Guard `sessionCount()` | `cast call` | **0 — no agent session has ever been created on-chain** |
| Guard tUSD8 balance / Registry tUSD8 balance | `cast call` | **0 / 0 — no custody, as designed** ✓ |
| Deploy block | `cast code` at 3931233 vs 3931234 | no code at 3931233, code present at 3931234 ✓ |
| Payment 1 tUSD8, block 4022018 | `cast logs` (raw log) | tx `0x35d4ffaf…`, payer `0x5225…`, payee `0x9f25…`, amount `0xf4240` = 1,000,000 (1 tUSD8), result 3, matchedAs `"au"` ✓ |
| Audit trail totals | MCP stdio test (full scan 3931234 → 4356123, 0 failed chunks) | **38 events: 3 checks, 3 payments, 32 registry** ✓ |

## A.2 Function inventory (contracts read completely)

### PayeeRegistry (`contracts/src/PayeeRegistry.sol`, 351 lines)

| Function | Behavior |
|---|---|
| `constructor()` | Deployer becomes `owner` and first (only) verifier. |
| `registerPayee(string)` (L117) | Caller registers/updates their own display name. Normalizes; reverts on empty or normalized length > 64. First registration sets `registeredAt` and level SelfClaimed. Emits `PayeeRegistered`. |
| `attest(address,string)` (L137) | Verifier-only. Adds a verifier-endorsed alternate name (max 8 per payee), dedup by normalized-name hash, sets level Attested. Emits `PayeeAttested`. |
| `revokeAttestation(address,string)` (L155) | Verifier-only. Removes the name (swap-and-pop), decrements count, downgrades level when count hits 0. Emits `AttestationRevoked`. |
| `addVerifier / removeVerifier` (L182/189) | Owner-only. Maintains `_verifierList` (swap-and-pop removal). Emit events. |
| `verifiers()` | Returns the verifier list. |
| `transferOwnership(address)` (L207) | Owner-only, single-step, no zero-address check (see L-1). |
| `checkPayee(address,string)` (L223) | Core primitive. Returns `(result, matchedAs, level)`. Empty query → NotFound; over-64-char query reverts. Tests self-claimed name, then each attested name, with bounded Levenshtein; FullMatch on distance 0, CloseMatch within `_closeThreshold(max len)`. |
| `payeeOf(address)` / `attestedNamesOf(address)` | Read-only identity card / attested-name list. |
| `_normalize(string)` (L289) | Lowercases A–Z, keeps a–z/0–9, collapses whitespace to single spaces, trims ends, drops everything else (punctuation, control chars, all non-ASCII bytes). Pure assembly tail sets the final length. |
| `_levenshtein(bytes,bytes)` (L318) | Two-row DP Levenshtein, O(64×64) worst case. |
| `_closeThreshold(uint256)` (L344) | Tolerance: L≥24 → 3, L≥12 → 2, L≥5 → 1, else 0 (exact only). |

### PaymentGuard (`contracts/src/PaymentGuard.sol`, 273 lines)

| Function | Behavior |
|---|---|
| `constructor(address registry_)` | Stores the registry as `immutable`. |
| `executeGuarded(token,payee,expectedName,amount,mode)` (L137) | Runs `checkPayee` first; emits `GuardCheck`; in Enforce mode a NoMatch/NotFound emits `PaymentBlocked` **then reverts** (the log is wiped by the revert — see M-2); otherwise `transferFrom` payer → payee and emits `PaymentExecuted`. Returns the verdict. `nonReentrant`. Amount 0 reverts. |
| `createSession(agent,token,maxPerTx,capTotal,duration,mode)` (L171) | Owner (msg.sender) creates a bounded session: rejects zero agent/token, zero caps, `maxPerTx > capTotal`, zero duration. `expiresAt = block.timestamp + duration`, `active = true`. Stores the `mode` param but nothing ever reads it (see L-2). Emits `SessionCreated`. |
| `agentPay(sessionId,payee,expectedName,amount)` (L203) | Agent-only, active-only, unexpired, amount > 0, ≤ per-tx limit, `spentTotal + amount ≤ capTotal`. Runs `checkPayee`; **always enforces** regardless of the stored session mode; mismatch emits `AgentPaymentBlocked` then reverts. On success transfers from the owner's balance and increments `spentTotal` **after** the transfer (see L-4). `nonReentrant`. |
| `revokeSession(sessionId)` (L235) | Owner-only; sets `active = false` immediately. Emits `SessionRevoked`. |
| `increaseSessionCap(sessionId,addAmount)` (L244) | Owner-only; adds to `capTotal`. No active/expiry check (see L-7). Emits `SessionCapIncreased`. |
| `getSessionIds(address)` / `sessionUsage(uint256)` | Views; `sessionUsage` reports `active && block.timestamp <= expiresAt`. |
| `_transfer(...)` (L269) | `IERC20(token).transferFrom(from,to,amount)`, reverts unless it returns `true`. |

### Supporting files

- `src/utils/ReentrancyGuard.sol` — minimal OZ-style guard (`_NOT_ENTERED=1`, `_ENTERED=2`), correct.
- `src/token/IERC20.sol` — minimal interface; requires `transferFrom` to return `bool` (see I-11).
- `script/Deploy.s.sol` — deploys registry then guard, writes `deployments/<chainId>.json`. Matches the live addresses in `deployments/44005.json`.
- `sdk/src/index.ts` (380 lines) — `checkPayee`, `isPayeeConfirmed`, `approveAllowance`, `guardPay` (pre-check → approve if needed → `executeGuarded`), `createAgentSession`. See L-3 and L-6.
- `app/src/lib/audit/trail.ts` — raw `eth_getLogs` scan from `DEPLOY_BLOCK = 3931234`, 900-block chunks, 8-way concurrency; hand-written decoders for all 14 events. Decoders verified against the raw log bytes of the block-4022018 payment (slots confirmed: token/amount/result/matchedAs). Correct.
- `app/src/lib/cop/simulate.ts` — client-side mirror of `_normalize` + Levenshtein + thresholds. Compared line-by-line with the contract: identical semantics.
- `mcp-server/` — 7 MCP tools (stdio). Read-only tools verified live earlier (check_payee "au" → FULL MATCH; full audit scan 38 events, 0 failed chunks). Write tools are structurally ready but **untested on-chain** (agent wallet `0xbd6A…121E` holds 0 tQDAY / 0 tUSD8; faucet refused funding).

## A.3 Bytecode verification (contracts NOT verified on Blockscout)

Blockscout shows SourceCode length 0 for both contracts, so I verified the
deployed code independently:

- **PayeeRegistry:** `keccak256` of deployed runtime code == `keccak256` of the
  local build output, **byte-for-byte identical**:
  `0xb1567899f088f0a72885788eada3a4f6ca757f9e9ce4dade31f0bf6a5202ff02`.
- **PaymentGuard:** deployed `0xe2d5edda…`, local `0x1a057c7c…` — same length
  (5125 bytes). The **only** differences are 60 bytes in three 20-byte runs
  (offsets 358–377, 693–712, 1765–1784), each exactly the immutable registry
  address `0xfFB0288590944e42aFF84033a8FF5A6c35d34b22` in the deployed code and
  zeros in the local build. After patching those three slots, the hashes match
  exactly. **Both deployed contracts are the repo source, proven.**

## A.4 Flow traces (code + tests + live data)

| Flow | Code | Forge test | Live evidence | Verdict |
|---|---|---|---|---|
| Register → check FullMatch | ✓ | `test_RegisterPayee_selfClaimed`, `test_CheckPayee_exactMatch` ✓ | "au" registered 2026-11-24, FullMatch live ✓ | Works |
| Normalization (case/punct/space) | ✓ | `test_CheckPayee_normalizationMakesExactMatch` ✓ | — | Works |
| Typo → CloseMatch | ✓ | `test_CheckPayee_typoIsCloseMatch` ✓ | Not observable live ("au" is 2 chars, threshold 0) | Works (unit) |
| Wrong name → NoMatch | ✓ | `test_CheckPayee_wrongNameIsNoMatch` ✓ | Live NoMatch for "not-the-name" ✓ | Works |
| Unknown address → NotFound | ✓ | `test_CheckPayee_unknownAddressIsNotFound` ✓ | Live NotFound for 0x000…0001 ✓ | Works |
| Attest → alternate name FullMatch | ✓ | `test_Attestation_enablesAlternateName` ✓ | **Never happened live: 0 attestations** | Works (unit), unused live |
| Revoke attestation → level downgrade | ✓ | `test_RevokeAttestation_restoresSelfClaimed` ✓ | Never happened live | Works (unit) |
| Warn mode pays + flags | ✓ | `test_ExecuteGuarded_warnModeAllowsMismatchButFlags` ✓ | No live Warn payment observed | Works (unit) |
| Enforce mode blocks mismatch | ✓ | `test_ExecuteGuarded_enforceModeBlocksMismatch` ✓ | **Unobservable live by design** (revert wipes logs) — see M-2 | Works (unit) |
| Enforce mode allows match | ✓ | `test_ExecuteGuarded_enforceModeAllowsMatch` ✓ | 1 tUSD8 payment, block 4022018, FullMatch ✓ | Works |
| Session create → agentPay within limits | ✓ | `test_AgentPay_withinLimits_succeeds` ✓ | **Never happened live: sessionCount == 0** | Works (unit), unproven live |
| Session per-tx cap / lifetime cap / expiry / revoke | ✓ | 4 dedicated tests ✓ | Never happened live | Works (unit), unproven live |
| Audit trail scan | ✓ | — (app-side) | 38 events, 0 failed chunks; decoders match raw logs ✓ | Works |
| MCP read-only tools | ✓ | stdio test (exit 0) | Live: FULL MATCH, 38 events ✓ | Works |
| MCP write tools | code only | — | **Untested on-chain** (wallet unfunded) | Unproven |

## A.5 Functional verdict

**Yes — PaySentry runs correctly end-to-end for everything that has live data.**
Register → check → guarded pay (Warn and Enforce) behaves exactly as documented,
and the deployed bytecode is proven to be the audited source. The audit-trail
decoders are correct against raw log bytes.

Caveats that bound the verdict:

1. **Agent sessions are the flagship feature and have zero live usage**
   (`sessionCount == 0`). All session guarantees rest on unit tests only.
2. **The attestation layer is unused live** (0 attestations, 1 verifier). The
   "federated trust" story is currently a single EOA (see M-1, M-3).
3. **Blocked payments are invisible** in the product's own audit trail (see M-2).
4. **MCP write tools are untested on-chain** (agent wallet unfunded).
5. Docs overclaim: README still says "3D particle hero" (line 51) and shows an
   8-criteria/110-point judging table (line 56); both are false (see I-5).

---

# Part B — Smart-contract security audit

## B.1 Test results

- `forge test` (after `forge install foundry-rs/forge-std` v1.17.0 — dependency
  was missing from the repo): **28 passed, 0 failed, 0 skipped.**
  27 unit tests + `testFuzz_NoFalseFullMatch` (256 runs, mean gas 187,288).
  One compiler warning only (a test function could be `view`).
- Temporary proof tests (`AuditProof.t.sol`, 6 tests, **all passed, file deleted
  after the run**): each Medium/Low finding below that says "proven" was
  demonstrated by one of these tests.

## B.2 Slither 0.11.6

`slither . --exclude-dependencies` → **10 results, all INFO-level detectors,
0 High / 0 Medium.** Disposition of each:

| Detector | Location | Disposition |
|---|---|---|
| `incorrect-equality` | `registerPayee`, `p.level == None` | False positive (enum comparison, not a balance). |
| `reentrancy-no-eth` | `agentPay`, state write after `_transfer` | Real pattern, mitigated by `nonReentrant`; see L-4. |
| `unused-return` | both guard fns ignore `level` from `checkPayee` | Intentional; level is not used in guard logic. |
| `missing-zero-check` | `transferOwnership` | Real; see L-1 (proven). |
| `timestamp` | expiry checks | By design; `block.timestamp` is the correct clock here. |
| `assembly` | `_normalize` inline asm | Correct use (sets the built byte-array length). |
| `costly-loop` | `removeVerifier` loop + `pop` | O(n) removal, owner-paid gas only. |

## B.3 Manual review checklist (every item checked, even when clean)

- **Reentrancy** — `nonReentrant` on both payment entry points. Cross-function
  re-entry analysis: a malicious token's `transferFrom` callback runs with
  `msg.sender == token`; `createSession` would only create a session owned by
  the token itself, `revokeSession`/`increaseSessionCap` revert
  (`NotSessionOwner`), registry `registerPayee` would self-register the token,
  `attest` requires a verifier. **No exploitable path found.** Residual pattern
  is L-4.
- **Access control** — registration is `msg.sender`-only; attest/revoke are
  `onlyVerifier`; verifier management and ownership are `onlyOwner`; session
  actions check `ownerAddr`/`agent`. **No way to grief another address's
  identity, except via verifier powers (M-3).**
- **Integer overflow/underflow** — Solidity 0.8 checked arithmetic throughout.
  `attestationCount -= 1` is guarded by the `_hasAttestation` check;
  `spentTotal + amount` is checked; `uint64(block.timestamp) + duration`
  reverts on overflow rather than wrapping. **Clean.**
- **Gas griefing / DoS** — 64-char name cap, max 8 attested names, bounded
  Levenshtein (64×64) keep `checkPayee` bounded; worst case is 9 Levenshtein
  runs per guarded payment (test-measured `executeGuarded` ≈ 408–536k gas,
  `agentPay` ≈ 685–825k gas incl. mock token). A payee needs a cooperating
  verifier to reach 8 attested names. **Bounded; see I-4 for the cost note.**
- **Front-running** — registration is self-only, so no identity can be
  front-run. The check-then-pay race is closed by the on-chain re-check inside
  `executeGuarded`/`agentPay`. **Clean.**
- **Session management** — per-tx cap, lifetime cap, expiry, revocation all
  enforced and unit-tested; no bypass found. Residual issues are L-2 and L-7
  (API inconsistencies, fail-safe direction). **Clean on enforcement.**
- **Name normalization bypasses** — non-ASCII bytes are dropped, so a homoglyph
  lookalike can never FullMatch (fail-safe); its raw display can still look
  identical in a UI (see I-3). Case/punctuation/whitespace are handled.
  Empty-after-normalization reverts on register, returns NotFound on check.
  **No bypass found.**
- **Attestation trust model** — single live verifier (M-1); attestations are not
  scoped per verifier (M-3). **Weaknesses found, see findings.**
- **Missing events** — every state-changing function emits an event; expiry is
  implicit (time-based). Registration vs display-name update share one event
  (I-9). **No material gap, except M-2.**
- **Centralization / deployer powers** — owner can add/remove verifiers and
  transfer ownership (single-step, see L-1). No timelock or multisig. **See
  M-1.**
- **Deviation from documented behavior** — M-2 (blocked-payment events),
  L-2 (session mode ignored), README claims (I-5). **See findings.**

## B.4 Findings

### Medium

#### M-1 — Live deployment is a single-verifier, single-owner trust layer
- **Location:** `PayeeRegistry.sol:182,189,207` (owner powers); live state.
- **Evidence (confirmed live):** `verifiers()` returns exactly
  `[0x5225c6c5e6CB3DD353b2355AeE2850592892D7F2]`; `owner()` is the same address.
  The "federated" model (KYC providers, DAOs, marketplaces) has one member:
  the deployer EOA.
- **Impact:** whoever holds that key can attest any address as any name, making
  `checkPayee` return FullMatch/Attested for attacker-controlled payees — and
  guarded payments would then flow. If the key is lost, no verifier can ever
  be added except by that key. This is the most material trust issue in the
  system, though it is a deployment fact, not a code bug.
- **Fix:** add independent verifiers, move registry ownership to a multisig,
  and publish a verifier policy. For a testnet hackathon this is acceptable if
  disclosed; for production it is a blocker.

#### M-2 — Blocked payments leave no audit-trail record (documented guarantee is false)
- **Location:** `PaymentGuard.sol:146-157` (`executeGuarded`) and `:218-224`
  (`agentPay`); docstring at `PaymentGuard.sol:12-14` ("Every attempt —
  blocked or not — emits an event, giving a verifiable audit trail").
- **Evidence (confirmed by code + EVM semantics + live data):** both functions
  `emit PaymentBlocked` / `AgentPaymentBlocked` and then `revert`. A revert
  wipes all logs emitted in the call, so no blocked attempt can ever appear in
  the audit trail — the live "Blocked: 0" count is structural, not evidence
  that nothing was ever blocked. The app's `trail.ts` already acknowledges this
  in a comment; the contract docstring and the UI's "Blocked" filter do not.
- **Impact:** no funds at risk. Transparency/audit-integrity only: the product's
  headline feature (the audit trail) cannot show the very events it advertises.
  A user cannot distinguish "never blocked" from "blocked many times".
- **Fix:** correct the docstring and the UI wording; record blocks off-chain
  from failed-transaction receipts (the failed tx itself is on-chain by hash),
  or restructure Enforce mode to return a blocked status instead of reverting
  (trade-off: the caller pays gas for a no-op success).

#### M-3 — Any verifier can revoke any other verifier's attestation; no per-verifier endorsement
- **Location:** `PayeeRegistry.sol:137-152` (`attest`), `:155-178`
  (`revokeAttestation`). Attestations are keyed by `(payee, keccak(normalized
  name))` only — the attesting verifier is never recorded.
- **Evidence (proven by test):** `test_Proof_AnyVerifierCanRevokeOthersAttestation`
  — verifier A attests "Warung Maju", verifier B (who never attested it)
  revokes it; `attestationCount` drops 1 → 0 and the name stops matching.
  `test_Proof_SecondVerifierCannotAttestSameName` — verifier B attesting the
  same normalized name reverts with `DuplicateAttestation`, so two independent
  verifiers can never endorse the same name.
- **Impact:** currently latent (there is only one verifier live), but with N
  verifiers a single compromised verifier can unilaterally strip every
  attestation, and genuine multi-verifier endorsement of one name is impossible.
- **Fix:** key attestations by `(verifier, payee, nameHash)`; scope
  `revokeAttestation` to the attesting verifier (or to the owner for
  cross-verifier revokes); count distinct verifiers per name.

### Low

#### L-1 — `transferOwnership` has no zero-address check; transfer to 0x0 bricks verifier management
- **Location:** `PayeeRegistry.sol:207-211`. Also flagged by Slither
  (`missing-zero-check`).
- **Evidence (proven by test):** `test_Proof_TransferOwnershipToZeroBricksManagement`
  — after `transferOwnership(address(0))`, `owner()` is `0x0` and every
  `onlyOwner` call reverts forever. Existing verifiers keep working, but no
  verifier can ever be added or removed again.
- **Fix:** `require(newOwner != address(0))`, ideally two-step ownership
  (propose + accept).

#### L-2 — `createSession` accepts a `GuardMode` that `agentPay` silently ignores
- **Location:** `PaymentGuard.sol:171-196` (stores `s.mode`), `:203-232`
  (`agentPay` hardcodes `GuardMode.Enforce` in the `GuardCheck` event and
  always reverts on mismatch).
- **Evidence (proven by test):** `test_Proof_SessionModeWarnStillEnforces` —
  a session created with `mode = Warn` stores `Warn`, yet `agentPay` with a
  wrong name still reverts. Fail-safe direction, but the parameter is dead
  state and the API misleads callers (the SDK passes `1` explicitly, so it is
  unaffected).
- **Fix:** remove the `mode` parameter from `createSession` (sessions are
  always Enforce, as documented) or enforce `s.mode`.

#### L-3 — SDK parses `sessionId` from the wrong log; the topic constant is wrong
- **Location:** `sdk/src/index.ts:318-320` (`SESSION_CREATED_TOPIC`) and
  `:326-378` (`createAgentSession`, esp. `:371-376`).
- **Evidence (confirmed):** `cast keccak "SessionCreated(uint256,address,
  address,address,uint256,uint256,uint64)"` = `0x49bdf389…`, but the SDK's
  hardcoded constant is `0xc1d4f4bb…`. The constant is dead code
  (`void SESSION_CREATED_TOPIC`), and the parser instead takes the first
  receipt log with 4 topics and reads `topics[1]`. Today that works (a
  `createSession` receipt contains only `SessionCreated`), but any additional
  4-topic log in the receipt would yield a wrong session id.
- **Fix:** filter receipt logs by the correct `topic0` (`0x49bdf389…`).

#### L-4 — `agentPay` updates `spentTotal` after the external token transfer
- **Location:** `PaymentGuard.sol:228-229` (`_transfer(...)` then
  `s.spentTotal += amount`). Also flagged by Slither (`reentrancy-no-eth`).
- **Evidence (code analysis + Slither):** checks-effects-interactions violation.
  **Not exploitable as analyzed:** `nonReentrant` blocks re-entry into both
  payment functions, and a malicious token's callback runs as `msg.sender ==
  token`, so `createSession` could only create a session owned by the token
  itself, `revokeSession`/`increaseSessionCap` revert (`NotSessionOwner`), and
  registry `registerPayee` would self-register the token. No path to drain
  funds was found.
- **Fix:** move `s.spentTotal += amount` before `_transfer` (defense in depth).

#### L-5 — Warn-mode `executeGuarded` pays to `address(0)` (token burn)
- **Location:** `PaymentGuard.sol:137-161` — no zero-address check on `payee`.
- **Evidence (proven by test):** `test_Proof_WarnModePaysToZeroAddress` —
  `executeGuarded(token, address(0), "Nobody", 5e6, Warn)` returns NotFound
  (1) and transfers 5 tUSD8 to `0x0`. Enforce mode blocks this (NotFound
  reverts), so only Warn-mode callers are exposed, and only if they explicitly
  pass the zero address.
- **Fix:** `require(payee != address(0))` in `executeGuarded` (and `agentPay`).

#### L-6 — SDK `isPayeeConfirmed` returns `true` on CloseMatch
- **Location:** `sdk/src/index.ts:212-218` — returns `true` for FullMatch **or**
  CloseMatch.
- **Evidence (code):** a typo-level name ("Budi Santosa" vs registered "Budi
  Santoso") counts as "confirmed". Latent: the helper is exported but unused
  in `app/` and `mcp-server/`. An agent relying on it would treat a near-miss
  as a verified identity.
- **Fix:** only `FullMatch` counts as confirmed; expose CloseMatch separately.

#### L-7 — `increaseSessionCap` has no active/expiry check
- **Location:** `PaymentGuard.sol:244-250`.
- **Evidence (proven by test):** `test_Proof_CapIncreaseOnRevokedSessionSucceeds`
  — increasing the cap of a revoked session succeeds and emits
  `SessionCapIncreased`, even though the session is dead. Harmless in effect
  (the session stays unusable), but the emitted event is misleading.
- **Fix:** `require(s.active)` (and consider rejecting expired sessions).

### Info

- **I-1 — Raw `displayName` length is uncapped.** `registerPayee`
  (`PayeeRegistry.sol:117-130`) checks only the *normalized* length (≤ 64).
  A name of 10k punctuation/unicode characters normalizes to a short string
  and is stored in full (self-funded gas), and can break UI layouts that
  render the raw name. Cap the raw length too.
- **I-2 — Names are not globally unique.** Two addresses can register the same
  display name; `checkPayee` is per-address so verification is unaffected, but
  a directory/UI can confuse users. By design.
- **I-3 — Homoglyphs fail safe, but display raw.** Non-ASCII bytes are dropped
  by `_normalize`, so a Cyrillic-lookalike name can never FullMatch (safe
  direction) — yet its raw `displayName` renders identically to the real name
  in a UI. Consider warning when a raw name contains non-ASCII bytes.
- **I-4 — Gas is high per guarded payment.** Test-measured: `executeGuarded`
  ≈ 408–536k gas, `agentPay` ≈ 685–825k gas (includes mock token + harness).
  Cost scales with attested-name count (up to 9 Levenshtein runs per check)
  and `_normalize` is called twice per candidate in `checkPayee`.
- **I-5 — README overclaims.** `README.md:51` advertises a "3D particle hero"
  (does not exist); `:56` shows an 8-criteria/110-point judging table (the
  challenge has 7 criteria / 100 points). Docs, not contracts — but judges
  read it.
- **I-6 — Contracts are not verified on Blockscout.** Presentational gap only:
  §A.3 proves the deployed bytecode is the repo source.
- **I-7 — Over-long query reverts instead of returning a verdict.**
  `checkPayee` with a >64-char name reverts with `NameTooLong`; off-chain
  callers must handle reverts, not just verdicts.
- **I-8 — `SessionCapIncreased` carries no actor address.** The app's
  "my activity" filter can never attribute cap increases (on-chain limitation).
- **I-9 — No event distinguishes first registration from a name update.**
  Both emit `PayeeRegistered`; only `registeredAt` hints at which it was.
- **I-10 — `attest()` works on never-registered addresses.** Level becomes
  Attested with `registered == false`. Intended by the federated model.
- **I-11 — Only bool-returning ERC-20s work.** `_transfer` reverts unless
  `transferFrom` returns `true`; USDT-style tokens (no return value) would
  revert. tUSD8-only in practice.
- **I-12 — `_normalize` is called twice per candidate** inside `checkPayee`
  (once for the Levenshtein input, once for the length). Gas-only.
- **I-13 — `removeVerifier` loops the verifier array** (O(n), owner-paid gas).
  Only the owner can grow the list. Gas-only.

## B.5 Clean areas (checked, no finding)

- **Reentrancy:** no exploitable path (see §B.3).
- **Integer overflow/underflow:** Solidity 0.8 checked arithmetic; all
  decrements/accumulations guarded. Clean.
- **Registration griefing:** `registerPayee` is `msg.sender`-only; nobody can
  register or overwrite another address's identity. Clean.
- **Front-running:** no front-runnable identity theft; check-then-pay race
  closed by the on-chain re-check. Clean.
- **Session enforcement:** caps, expiry, revocation all enforced; no bypass
  found. Clean.
- **DoS bounds:** name cap + 8-name cap + bounded Levenshtein; no unbounded
  loops over user-controlled arrays. Clean.
- **Events:** every state-changing function emits an event. Clean (except M-2).

## B.6 Recommended fixes (priority order)

1. **M-1:** add independent verifiers; move registry ownership to a multisig.
2. **M-2:** fix the `PaymentGuard` docstring and the UI's "Blocked" wording;
   surface failed-block transactions from receipts if blocks must be auditable.
3. **M-3:** scope attestations per verifier; scope revoke to the attester.
4. **L-1:** zero-address check (or two-step) in `transferOwnership`.
5. **L-2:** drop the dead `mode` parameter from `createSession`.
6. **L-3:** filter `createAgentSession` receipt logs by the correct topic0.
7. **L-4:** move `spentTotal += amount` before `_transfer`.
8. **L-5:** reject `address(0)` payee in `executeGuarded`/`agentPay`.
9. **L-7:** require active sessions in `increaseSessionCap`.
10. **L-6:** `isPayeeConfirmed` should only accept FullMatch.
11. **Docs:** verify contracts on Blockscout; fix the README criteria table
    and remove the "3D particle hero" claim; add the registration privacy
    warning (names are public and permanent on-chain).

## Appendix — evidence commands

```bash
# Foundry tests (28 passed, 0 failed; 1 fuzz, 256 runs)
cd ~/workspace/PaySentry/contracts
forge install foundry-rs/forge-std --no-commit   # dependency was missing
forge test

# Slither 0.11.6 (10 INFO results, 0 High/Medium)
python3 -m venv ~/workspace/.slither-venv
~/workspace/.slither-venv/bin/pip install slither-analyzer
PATH="$HOME/.foundry/bin:$PATH" ~/workspace/.slither-venv/bin/slither . --exclude-dependencies

# Live checks (all read-only; head block 4,358,414 at time of audit)
RPC=https://rpc-test.qday.info
REG=0xfFB0288590944e42aFF84033a8FF5A6c35d34b22
GUARD=0x47e29aB215712b887F3A642d9ba60Df8d6F83828
PAYEE=0x9f25556d1a0acc49bb05dd9081e74bd4c0dcef94
cast call $REG "checkPayee(address,string)(uint8,string,uint8)" $PAYEE "au" --rpc-url $RPC
cast call $REG "checkPayee(address,string)(uint8,string,uint8)" $PAYEE "not-the-name" --rpc-url $RPC
cast call $REG "verifiers()(address[])" --rpc-url $RPC
cast call $GUARD "sessionCount()(uint256)" --rpc-url $RPC
cast code $REG --rpc-url $RPC | cast keccak   # == local build: 0xb1567899…
# PaymentGuard: deployed vs local differ only in the 3 immutable registry-address
# slots (offsets 358-377, 693-712, 1765-1784); patching them makes hashes match.
```

*Cleanup note: `forge-std` was installed into `contracts/lib/` only to run the
tests, and 6 temporary proof tests were added to `contracts/test/`; both were
removed after the run. The working tree is back to its prior state (only the
13 pre-existing paused UI files remain modified). No code was changed, nothing
was committed or pushed.*
