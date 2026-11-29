# Security Policy

## Reporting a vulnerability

If you find a security issue in PaySentry, please report it privately so it can
be fixed before public disclosure:

- **GitHub:** use **Security → Report a vulnerability** (private vulnerability
  report) on this repository, or
- **Email:** open an issue titled `[SECURITY]` and keep exploit details out of
  the public thread until the fix lands.

Please include: the affected contract or component, steps to reproduce, and the
impact you expect. We aim to acknowledge reports within 3 business days.

**Do not** test against mainnet assets or other people's wallets. All live
testing happens on the QDay Aevum Testnet (chain 44005) with test tokens.

## What has been audited

- **28 Nov 2026 — independent internal audit** of the contracts, the app, the
  SDK, and the MCP server. Full report: [`audit-report-2026-11-28.md`](audit-report-2026-11-28.md).
  - Foundry: 28/28 tests passing (27 unit + 1 fuzz).
  - Slither 0.11.6: 10 informational findings, 0 High/Medium.
  - Deployed bytecode verified identical to the repo source; both contracts
    are also [verified on Blockscout](https://explorer-test.qday.info/) since
    29 Nov 2026.
  - Findings: 0 Critical, 0 High, **3 Medium, 7 Low, 13 Info**.
  - The three Medium findings are disclosed honestly in the docs and README
    rather than hidden:
    - **M-1 — single verifier:** the only verifier (and the owner) today is
      the deployer. The trust layer is one key until independent verifiers
      join. See `/docs` § Attestations & trust.
    - **M-2 — blocked payments leave no audit-trail record:** in Enforce mode
      a blocked payment reverts, and a revert wipes that call's logs. The
      failed transaction itself remains on-chain by hash. See README
      § Known limitations.
    - **M-3 — any verifier can revoke any other verifier's attestation**,
      and a second verifier cannot co-endorse the same name.

## Known limitations (summary)

The full list lives in the README (§ Known limitations) and `/docs`
(§ Known limitations). The ones with security relevance:

- Blocked payments leave no audit-trail event (M-2 above).
- `transferOwnership(address(0))` would permanently brick verifier
  management — never call it with the zero address.
- Warn-mode `createSession(mode)` is stored but `agentPay` always enforces —
  the mode parameter on session creation is currently dead (SDK-side
  `isPayeeConfirmed` and the session-id parser were fixed; the contract-side
  parameter needs a redeploy to change).
- Warn-mode `executeGuarded` to `address(0)` succeeds (burns funds).
- `increaseSessionCap` succeeds on a revoked session.
- Matching is ASCII-only; `checkPayee` with a query longer than 64 characters
  reverts instead of returning a verdict.

## Scope

In scope for reports: `contracts/src/`, `app/`, `sdk/`, `mcp-server/`,
`android/` in this repository, and the deployed contracts on QDay Aevum
Testnet (PayeeRegistry `0xfFB0288590944e42aFF84033a8FF5A6c35d34b22`,
PaymentGuard `0x47e29aB215712b887F3A642d9ba60Df8d6F83828`).

Out of scope: the QDay chain itself, RainbowKit/wallet apps, the testnet
faucet, and social-engineering reports without a technical finding.
