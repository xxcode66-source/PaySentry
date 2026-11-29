// Public payee directory — derived from the on-chain audit trail.
//
// No new network calls: it replays the same AuditRow[] the AuditProvider
// already scanned (PayeeRegistered / PayeeAttested / AttestationRevoked
// events from the registry contract, from the deployment block).
//
// Honesty note: this is an aggregation of data that is ALREADY public
// on-chain. A registered name is visible to everyone, permanent, and
// cannot be hidden or deleted — so there is no opt-in toggle here (that
// would need a contract change, and opting out is not possible on-chain).
// The privacy notice on /directory says exactly that.

import type { AuditRow } from "./trail";

export type DirectoryLevel = "Attested" | "SelfClaimed";

export interface DirectoryEntry {
  /** Lowercase address (as it appears in the event topics). */
  address: string;
  /** Latest self-claimed name (last PayeeRegistered wins). */
  name: string;
  /** Attested if at least one verifier currently attests THIS name. */
  level: DirectoryLevel;
  /** Distinct verifiers currently attesting this name. */
  attestations: number;
  /** Block of the first PayeeRegistered event for this address. */
  firstBlock: bigint;
}

function extractQuoted(text: string, pattern: RegExp): string | null {
  const m = pattern.exec(text);
  return m ? m[1] : null;
}

export function buildDirectory(rows: AuditRow[]): DirectoryEntry[] {
  interface Mutable {
    address: string;
    name: string;
    firstBlock: bigint;
    /** verifier (lowercase) -> name they currently attest */
    attestations: Map<string, string>;
  }
  const byAddress = new Map<string, Mutable>();

  const getOrCreate = (address: string, block: bigint): Mutable => {
    let entry = byAddress.get(address);
    if (!entry) {
      entry = { address, name: "", firstBlock: block, attestations: new Map() };
      byAddress.set(address, entry);
    }
    return entry;
  };

  // Replay oldest-first so the latest registration wins and revocations
  // are applied in order.
  const sorted = [...rows].sort((a, b) =>
    a.blockNumber === b.blockNumber ? 0 : a.blockNumber < b.blockNumber ? -1 : 1,
  );

  for (const row of sorted) {
    if (row.kind !== "registry") continue;
    const payee = row.actors?.[0];
    if (!payee) continue;

    if (row.title.startsWith("Payee registered")) {
      // trail.ts formats the detail with curly quotes: claimed name “X”
      const name = extractQuoted(row.detail, /claimed name ["“]([^"”]*)["”]/);
      if (!name) continue;
      const entry = getOrCreate(payee, row.blockNumber);
      entry.name = name;
      if (row.blockNumber < entry.firstBlock) entry.firstBlock = row.blockNumber;
    } else if (row.title.startsWith("Payee attested")) {
      // trail.ts formats the title with curly quotes: … as “X”
      const name = extractQuoted(row.title, / as ["“]([^"”]*)["”]/);
      const verifier = row.actors?.[1];
      if (!name || !verifier) continue;
      // A verifier can attest before the payee's registration lands in
      // our replay order; keep the attested name as a fallback display
      // name until a registration event sets the real one.
      const entry = getOrCreate(payee, row.blockNumber);
      if (!entry.name) entry.name = name;
      entry.attestations.set(verifier, name);
    } else if (row.title.startsWith("Attestation revoked")) {
      const verifier = row.actors?.[1];
      if (!verifier) continue;
      byAddress.get(payee)?.attestations.delete(verifier);
    }
  }

  const out: DirectoryEntry[] = [];
  for (const entry of byAddress.values()) {
    if (!entry.name) continue; // no (known) name — nothing to list
    let count = 0;
    for (const attestedName of entry.attestations.values()) {
      if (attestedName === entry.name) count += 1;
    }
    out.push({
      address: entry.address,
      name: entry.name,
      level: count > 0 ? "Attested" : "SelfClaimed",
      attestations: count,
      firstBlock: entry.firstBlock,
    });
  }

  out.sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: "base" }));
  return out;
}
