/**
 * paysentry-sdk — drop-in Confirmation-of-Payee for stablecoin payments on QDay Aevum.
 *
 * Any dapp (checkout, invoice, agent) calls `guardPay()` right before it moves funds.
 * The SDK runs the on-chain CoP check first and refuses to proceed when the intended
 * recipient name does not match the payee's verified identity.
 *
 * Pure viem — no wagmi/RainbowKit dependency — so it works anywhere viem works
 * (browser, Node, agent scripts, and later React Native / mobile).
 *
 * Defaults point at the PaySentry contracts already deployed to QDay Aevum Testnet
 * (chain 44005); every address is overridable so you can plug in your own deployment.
 */
import {
  Address,
  Chain,
  createPublicClient,
  createWalletClient,
  defineChain,
  http,
  parseUnits,
} from "viem";

// ---------------------------------------------------------------------------
// Chain + contract defaults (the live PaySentry deployment)
// ---------------------------------------------------------------------------

export const QDAY_CHAIN_ID = 44005;
export const QDAY_RPC = "https://rpc-test.qday.info";

export const DEFAULT_REGISTRY_ADDRESS =
  "0xfFB0288590944e42aFF84033a8FF5A6c35d34b22";
export const DEFAULT_GUARD_ADDRESS =
  "0x47e29aB215712b887F3A642d9ba60Df8d6F83828";
export const DEFAULT_TUSD8_ADDRESS =
  "0x456569838f1d43009A91ebA4263147Afd7233483";

const qdayChain = (rpc: string): Chain =>
  defineChain({
    id: QDAY_CHAIN_ID,
    name: "QDay Aevum Testnet",
    nativeCurrency: { name: "tQDAY", symbol: "tQDAY", decimals: 18 },
    rpcUrls: { default: { http: [rpc] } },
    testnet: true,
  });

/** Ready-to-use chain object for `createWalletClient`/`createPublicClient`. */
export const QDAY_CHAIN: Chain = qdayChain(QDAY_RPC);

// ---------------------------------------------------------------------------
// ABIs (minimal — just what the SDK needs)
// ---------------------------------------------------------------------------

const REGISTRY_ABI = [
  {
    type: "function",
    name: "checkPayee",
    stateMutability: "view",
    inputs: [
      { name: "payee", type: "address" },
      { name: "name", type: "string" },
    ],
    outputs: [
      { name: "result", type: "uint8" },
      { name: "matchedAs", type: "string" },
      { name: "level", type: "uint8" },
    ],
  },
] as const;

const GUARD_ABI = [
  {
    type: "function",
    name: "executeGuarded",
    stateMutability: "nonpayable",
    inputs: [
      { name: "token", type: "address" },
      { name: "payee", type: "address" },
      { name: "expectedName", type: "string" },
      { name: "amount", type: "uint256" },
      { name: "mode", type: "uint8" },
    ],
    outputs: [{ name: "result_", type: "uint8" }],
  },
  {
    type: "function",
    name: "createSession",
    stateMutability: "nonpayable",
    inputs: [
      { name: "agent", type: "address" },
      { name: "token", type: "address" },
      { name: "maxPerTx", type: "uint256" },
      { name: "capTotal", type: "uint256" },
      { name: "duration", type: "uint64" },
      { name: "mode", type: "uint8" },
    ],
    outputs: [{ name: "sessionId", type: "uint256" }],
  },
] as const;

const ERC20_ABI = [
  {
    type: "function",
    name: "allowance",
    stateMutability: "view",
    inputs: [
      { name: "owner", type: "address" },
      { name: "spender", type: "address" },
    ],
    outputs: [{ name: "", type: "uint256" }],
  },
  {
    type: "function",
    name: "approve",
    stateMutability: "nonpayable",
    inputs: [
      { name: "spender", type: "address" },
      { name: "amount", type: "uint256" },
    ],
    outputs: [{ name: "", type: "bool" }],
  },
] as const;

// ---------------------------------------------------------------------------
// Types
// ---------------------------------------------------------------------------

export enum MatchResult {
  NotFound = 0,
  NoMatch = 1,
  CloseMatch = 2,
  FullMatch = 3,
}

export enum GuardMode {
  Warn = 0,
  Enforce = 1,
}

export type CoPVerdict = {
  result: MatchResult;
  /** registry label matched, if any */
  matchedAs: string;
  /** 0 None · 1 SelfClaimed · 2 Attested */
  level: number;
};

export type PaySentryConfig = {
  rpc?: string;
  chain?: Chain;
  registryAddress?: Address;
  guardAddress?: Address;
  tusd8Address?: Address;
};

export type GuardPayResult = {
  verdict: CoPVerdict;
  verdictLabel: "NOT FOUND" | "NO MATCH" | "CLOSE MATCH" | "FULL MATCH";
  /** true when the transfer was executed on-chain */
  paid: boolean;
  /** transaction hash when `paid` */
  txHash?: Address;
  /** human explanation (use for UI messaging / logs) */
  message: string;
};

type Resolved = Required<
  Pick<PaySentryConfig, "rpc" | "registryAddress" | "guardAddress" | "tusd8Address">
>;

/** Wallet-ish signer: anything viem can writeContract with. */
type Signer = {
  account: { address: Address };
  writeContract: (p: unknown) => Promise<Address>;
};

const LABELS = ["NOT FOUND", "NO MATCH", "CLOSE MATCH", "FULL MATCH"] as const;
export const verdictLabel = (r: MatchResult) => LABELS[r] ?? "UNKNOWN";

function resolve(config: PaySentryConfig = {}): Resolved {
  return {
    rpc: config.rpc ?? QDAY_RPC,
    registryAddress: config.registryAddress ?? DEFAULT_REGISTRY_ADDRESS,
    guardAddress: config.guardAddress ?? DEFAULT_GUARD_ADDRESS,
    tusd8Address: config.tusd8Address ?? DEFAULT_TUSD8_ADDRESS,
  };
}

// ---------------------------------------------------------------------------
// Read primitive
// ---------------------------------------------------------------------------

/** Read the on-chain CoP verdict for a payee/name pair. */
export async function checkPayee(
  payee: Address,
  expectedName: string,
  config: PaySentryConfig = {}
): Promise<CoPVerdict> {
  const c = resolve(config);
  const chain = config.chain ?? qdayChain(c.rpc);
  const client = createPublicClient({ chain, transport: http(c.rpc) });
  const [result, matchedAs, level] = (await client.readContract({
    abi: REGISTRY_ABI,
    address: c.registryAddress,
    functionName: "checkPayee",
    args: [payee, expectedName],
  })) as [number, string, number];
  return { result, matchedAs, level };
}

/**
 * Convenience: does this payee/name pair pass the CoP check?
 *
 * Only a FULL MATCH counts as confirmed. A CLOSE MATCH is a typo-level
 * near-miss (e.g. "Budi Santosa" vs registered "Budi Santoso") — it must
 * NOT be treated as a verified identity; see `isPayeeCloseMatch`.
 */
export async function isPayeeConfirmed(
  payee: Address,
  expectedName: string,
  config: PaySentryConfig = {}
): Promise<boolean> {
  const v = await checkPayee(payee, expectedName, config);
  return v.result === MatchResult.FullMatch;
}

/**
 * Convenience: is the verdict a CLOSE MATCH — the name is close to a
 * registered name but not exact? Use this to surface a "did you mean…?"
 * warning; it is not a confirmation.
 */
export async function isPayeeCloseMatch(
  payee: Address,
  expectedName: string,
  config: PaySentryConfig = {}
): Promise<boolean> {
  const v = await checkPayee(payee, expectedName, config);
  return v.result === MatchResult.CloseMatch;
}

// ---------------------------------------------------------------------------
// Allowance helper
// ---------------------------------------------------------------------------

export async function approveAllowance(
  signer: Signer,
  spender: Address,
  amountWei: bigint,
  token: Address,
  config: PaySentryConfig = {}
): Promise<Address> {
  const c = resolve(config);
  const chain = config.chain ?? qdayChain(c.rpc);
  const client = createPublicClient({ chain, transport: http(c.rpc) });
  const txHash = await signer.writeContract({
    abi: ERC20_ABI,
    address: token,
    functionName: "approve",
    args: [spender, amountWei],
  });
  await client.waitForTransactionReceipt({ hash: txHash });
  return txHash;
}

// ---------------------------------------------------------------------------
// Guarded payment
// ---------------------------------------------------------------------------

/**
 * Run the CoP check, then — if safe — pay `amount` tUSD8 to `payee`.
 *
 * In Enforce mode a NoMatch/NotFound is blocked (returned `paid:false`, no funds move).
 * In Warn mode it still pays but the verdict + mismatch are returned for UI messaging.
 */
export async function guardPay(
  args: {
    payee: Address;
    expectedName: string;
    amount: string; // human tUSD8, e.g. "25"
    signer: Signer;
    mode?: GuardMode;
    onAllowanceNeeded?: () => void;
  },
  config: PaySentryConfig = {}
): Promise<GuardPayResult> {
  const c = resolve(config);
  const chain = config.chain ?? qdayChain(c.rpc);
  const client = createPublicClient({ chain, transport: http(c.rpc) });
  const { payee, expectedName, amount, mode = GuardMode.Enforce } = args;
  const amountWei = parseUnits(amount, 6);

  // 1. CoP pre-check (read-only)
  const verdict = await checkPayee(payee, expectedName, config);
  const bad = verdict.result === MatchResult.NoMatch || verdict.result === MatchResult.NotFound;

  if (bad && mode === GuardMode.Enforce) {
    return {
      verdict,
      verdictLabel: verdictLabel(verdict.result),
      paid: false,
      message: `Blocked: payee name "${expectedName}" does not match on-chain identity. No funds moved.`,
    };
  }

  // 2. allowance → approve if needed
  const allowance = (await client.readContract({
    abi: ERC20_ABI,
    address: c.tusd8Address,
    functionName: "allowance",
    args: [args.signer.account.address, c.guardAddress],
  })) as bigint;
  if (allowance < amountWei) {
    args.onAllowanceNeeded?.();
    await approveAllowance(args.signer, c.guardAddress, amountWei, c.tusd8Address, config);
  }

  // 3. execute the guarded transfer
  const txHash = await args.signer.writeContract({
    abi: GUARD_ABI,
    address: c.guardAddress,
    functionName: "executeGuarded",
    args: [c.tusd8Address, payee, expectedName, amountWei, mode],
  });

  return {
    verdict,
    verdictLabel: verdictLabel(verdict.result),
    paid: true,
    txHash,
    message: `Paid ${amount} tUSD8 to "${expectedName}" — ${verdictLabel(verdict.result)} confirmed on-chain.`,
  };
}

// ---------------------------------------------------------------------------
// Agent session (bounded autonomous spend)
// ---------------------------------------------------------------------------

/**
 * Topic0 of `SessionCreated(uint256,address,address,address,uint256,uint256,uint64)`.
 * Verified with `cast keccak` against the event in PaymentGuard.sol:
 * `0x49bdf389828e0b9e2c3d973c7e6523a0d25b6b13bd8a09031e5280e7ed61b951`.
 * (The previous value, 0xc1d4f4bb…, was wrong — see audit L-3.)
 */
export const SESSION_CREATED_TOPIC =
  "0x49bdf389828e0b9e2c3d973c7e6523a0d25b6b13bd8a09031e5280e7ed61b951";

/**
 * Parse the session id out of a `createSession` transaction receipt.
 *
 * Filters receipt logs by the `SessionCreated` topic0 and reads the session
 * id from its first indexed arg (`topics[1]`). A receipt can contain other
 * 4-topic logs (e.g. ERC-20 Transfer/Approval from the allowance step), so
 * taking the first 4-topic log would return a wrong id. Throws if no
 * `SessionCreated` log is present instead of silently returning a bad id.
 */
export function parseSessionIdFromReceipt(receipt: {
  logs: ReadonlyArray<{ topics?: ReadonlyArray<string> }>;
}): bigint {
  const created = receipt.logs.find(
    (l) => l.topics?.length === 4 && l.topics[0] === SESSION_CREATED_TOPIC
  );
  if (!created || created.topics?.[1] == null) {
    throw new Error(
      "createAgentSession: no SessionCreated event found in transaction receipt"
    );
  }
  return BigInt(created.topics[1]);
}

/**
 * Create a bounded session so an agent can spend the owner's tokens inside hard
 * limits (per-tx, lifetime cap, expiry). Returns the on-chain session id.
 */
export async function createAgentSession(
  args: {
    agent: Address;
    token?: Address;
    maxPerTx: string; // tUSD8
    capTotal: string; // tUSD8
    durationDays: number;
    signer: Signer;
  },
  config: PaySentryConfig = {}
): Promise<{ sessionId: bigint; txHash: Address }> {
  const c = resolve(config);
  const chain = config.chain ?? qdayChain(c.rpc);
  const client = createPublicClient({ chain, transport: http(c.rpc) });
  const token = args.token ?? c.tusd8Address;
  const capWei = parseUnits(args.capTotal, 6);

  const allowance = (await client.readContract({
    abi: ERC20_ABI,
    address: c.tusd8Address,
    functionName: "allowance",
    args: [args.signer.account.address, c.guardAddress],
  })) as bigint;
  if (allowance < capWei) {
    await approveAllowance(args.signer, c.guardAddress, capWei, c.tusd8Address, config);
  }

  const txHash = await args.signer.writeContract({
    abi: GUARD_ABI,
    address: c.guardAddress,
    functionName: "createSession",
    args: [
      args.agent,
      token,
      parseUnits(args.maxPerTx, 6),
      capWei,
      BigInt(args.durationDays) * 86400n,
      1, // Enforce — agents are always enforced
    ],
  });
  const receipt = await client.waitForTransactionReceipt({ hash: txHash });

  return { sessionId: parseSessionIdFromReceipt(receipt), txHash };
}

// Re-exported for convenience so consumers can build their own viem signer.
export { createPublicClient, createWalletClient, defineChain, http };