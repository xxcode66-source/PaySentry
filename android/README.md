# PaySentry — Android (native)

Native Kotlin + Jetpack Compose port of PaySentry. Talks to the **same live contracts**
on QDay Aevum Testnet — no backend, no database, the chain is the source of truth.

> **No private key, ever.** The app never asks for, inputs, or stores a raw
> private key. There are two ways in, both shown on the start screen:
> **Connect Wallet** (WalletConnect v2 — your own wallet app holds the key)
> and **Create New Wallet** (BIP-39 wallet generated in-app, seed stored
> encrypted via the Android Keystore). Every write is confirmed twice: once in
> an in-app dialog showing the real details, once in the wallet itself (or by
> local signing for the in-app wallet).

## Requirements to build

- **Android Studio** (2025.x or newer — needs to offer SDK platform 37) — it bundles the Gradle wrapper & JDK.
- JDK 17, **Android SDK 37 (compileSdk 37)**, minSdk 26, targetSdk 34. If SDK 37 is missing: Android Studio → SDK Manager → SDK Platforms → check **Android 37** → Apply. (Reown BOM 1.6.14 + transitive androidx libs require compileSdk 37 and AGP 9.1.0 — the old SDK 34 / AGP 8.5.2 combo fails `:app:checkDebugAarMetadata` with 53 issues.)
- Android Studio will auto-generate the Gradle wrapper on first open (`Sync`).

> **Note:** this code was written on a VM without a JDK/Android SDK, so it has
> **not been compiled yet**. The first build in Android Studio is the
> verification step — see "First-build checklist" below.

## Reown project ID (required for Connect Wallet)

WalletConnect's relay needs a project ID — free, takes 2 minutes:

1. Go to **https://cloud.reown.com** → sign in → **Create a new project**.
2. Copy the **Project ID**.
3. Paste it in `app/src/main/java/com/paysentry/app/data/ChainConfig.kt`:
   `REOWN_PROJECT_ID = "PASTE_YOUR_REOWN_PROJECT_ID_HERE"` → your real ID.

Without it, "Connect Wallet" cannot start a pairing (the in-app wallet still
works). Never commit a project ID that belongs to someone else's production
project — this one is a public identifier, not a secret, but keep it yours.

Reown SDK versions used: **android-bom 1.6.14** (published 2026-06-17),
`com.reown:android-core` + `com.reown:appkit`. If a newer BOM exists, bump the
version in `app/build.gradle.kts` and re-check the API notes in
`data/WalletConnectManager.kt` (the file lists the three API shapes that were
verified against docs/source excerpts rather than a live build).

## Project layout

```
android/
├── build.gradle.kts / settings.gradle.kts / gradle.properties
└── app/src/main/
    ├── AndroidManifest.xml          # paysentry://request deep link for WalletConnect
    ├── res/drawable/
    │   ├── mascot.png               # robot-cat avatar, 512×512 (from web public/mascot.png)
    │   └── mascot_bg.png            # transparent bg mascot, 512×491 (from web public/mascot-bg.png)
    ├── java/com/paysentry/app/
    │   ├── MainActivity.kt          # Reown init, wallet restore, deep-link handling
    │   ├── data/
    │   │   ├── ChainConfig.kt       # RPC + live contract addresses + REOWN_PROJECT_ID
    │   │   ├── Models.kt            # MatchResult, verdicts, sessions
    │   │   ├── PaySentryClient.kt   # web3j reads + writes via TxSigner (no key held)
    │   │   ├── WalletConnectManager.kt # Reown AppKit: pairing, chain switch, eth_sendTransaction
    │   │   ├── LocalWalletManager.kt   # BIP-39 + Keystore-encrypted seed + local signer
    │   │   └── WalletStorage.kt     # legacy plaintext-key wipe only
    │   └── ui/
    │       ├── theme/               # light warm theme (mirrors the web) + Motion.kt animations
    │       ├── components/          # WalletGate (two options + seed backup), QR code, shared UI
    │       └── screens/             # Home (identity card), Verify, Pay, Registry, Sessions
```

## How a transaction flows

**Pay (WalletConnect):**
1. Fill payee / name / amount → tap **Send** → the app runs `checkPayee` first.
2. In-app confirm dialog: payee address, expected name, **live CoP verdict**,
   amount, Warn/Enforce. **Cancel sends nothing.**
3. Confirm → if the wallet is on another chain, it is asked to switch to QDay
   Aevum Testnet (44005) — added automatically if unknown. If the tUSD8
   allowance is insufficient, a one-time max approval is sent first (after
   that, no more approve prompts).
4. The wallet app shows its native confirmation → approve → tx hash returned.

**Pay (in-app wallet):** steps 1–2 are identical; step 3–4 sign locally with
the Keystore-unlocked key. Same dialog, same details.

**Register name:** dialog shows the name + the privacy warning — the name is
**public and permanent on-chain**, never use a real name / phone / email / ID.
**Create session:** dialog shows agent, per-tx cap, total cap, expiry.
**Revoke session:** dialog confirms the lock is immediate and irreversible.

**Create New Wallet:** generate BIP-39 12 words → backup screen (tap to
reveal, checkbox "I have saved all 12 words", Continue only after the
checkbox) → seed stored in `EncryptedSharedPreferences` (AES-256-SIV keys,
AES-256-GCM values, master key in Android Keystore), derivation path
`m/44'/60'/0'/0/0`. View the phrase later from the Home identity card
(behind a warning). Logging out of an in-app wallet warns that without the
seed backup, access is lost permanently.

**Old installs:** on first launch after this migration, any plaintext
`private_key` saved by the old version is wiped from SharedPreferences
(`WalletStorage.wipeLegacyKey`).

## Theme & motion

The light theme mirrors the live web theme 1:1 — tokens from
`~/workspace/PaySentry/app/src/app/globals.css` and
`~/workspace/PaySentry/app/tailwind.config.ts`: warm-white base `#faf6ef`,
white cards, dark wood-brown ink `#2b1a0c`, body `#3a2a18`, secondary text
`#77644d`, caramel accent `#e8a85c`, dark caramel `#8a5a33` (text on caramel).
See `ui/theme/Color.kt` for the mapping.

Animations (Compose only, no 3D/OpenGL engine — `ui/theme/Motion.kt`):
- Card entrance: fade + slight rise, staggered per card.
- Count-up balances (tQDAY / tUSD8) on Home.
- Press scale on buttons (0.97) via the button's own interaction source.
- Tab transitions: fade + slide between bottom-nav tabs.
- Skeleton shimmer while the identity loads.
- Mascot bob (translateY 0 → −4px, rotate −1.5° → +1.5°, 3.2s — same as the
  web's `mascot-bob`) on the gate + identity avatar; slow drift on the
  background mascot (same idea as the web's `mascot-drift`).
- Identity card 3D tilt on press (`graphicsLayer` rotationX/rotationY ≤ 6°,
  scale 0.98, lifted shadow, spring back on release).
- All motion respects Android's **"Remove animations"** accessibility setting
  (animator duration scale == 0 → motion collapses to instant state changes),
  the equivalent of the web's `prefers-reduced-motion` handling.

## Open & run

1. Open this `android/` folder in Android Studio (open `settings.gradle.kts`).
2. Let Gradle sync (first run downloads dependencies — a few minutes).
3. Paste your Reown project ID (see above).
4. Run on an emulator (API 26+) or a physical device with a wallet app
   installed (for Connect Wallet) or just create an in-app wallet.
5. Fund the wallet with tQDAY (gas) + tUSD8 on QDay Aevum Testnet (chain 44005).

## Chain / contracts (live testnet)

| | Address |
|---|---|
| QDay Aevum Testnet RPC | `https://rpc-test.qday.info` (chain 44005) |
| PayeeRegistry | `0xfFB0288590944e42aFF84033a8FF5A6c35d34b22` |
| PaymentGuard | `0x47e29aB215712b887F3A642d9ba60Df8d6F83828` |
| tUSD8 | `0x456569838f1d43009A91ebA4263147Afd7233483` |

## First-build checklist (things a compile will confirm)

1. `com.reown.appkit.client.models.request.Request(method, params, chainId)` —
   constructor fields inferred from `SentRequestResult.WalletConnect`; if the
   build disagrees, the fix is one line in `WalletConnectManager.request()`.
2. `ModalDelegate` overrides — the compiler lists any missing ones.
3. `Modal.Model.Token(name, symbol, decimals)` in `WalletConnectManager.qdayChain`.
4. QR rendering, EncryptedSharedPreferences, and the deep-link return path
   need a real device/emulator run.

## Notes

- web3j `4.10.3` does `eth_call` for reads; writes go through `TxSigner`.
- Writing requires a funded testnet wallet (tQDAY for gas). Never commit a
  real key, seed phrase, or screenshot of one.
- The web app (`app/`) and `sdk/` are unaffected — this is a standalone project.
