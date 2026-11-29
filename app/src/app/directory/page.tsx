"use client";

import { AlertTriangle, ArrowRight, ExternalLink, Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { AuditProvider, useAuditTrail } from "@/components/dashboard/AuditProvider";
import { Logo } from "@/components/landing/Nav";
import { Reveal } from "@/components/landing/Reveal";
import { CopyButton, LevelBadge } from "@/components/ui/kit";
import { buildDirectory } from "@/lib/audit/directory";
import { DEPLOY_BLOCK } from "@/lib/audit/trail";
import { shortAddr } from "@/lib/format";
import { addressLink } from "@/lib/web3/chain";

export default function DirectoryPage() {
  return (
    <AuditProvider>
      <DirectoryContent />
    </AuditProvider>
  );
}

function DirectoryContent() {
  const { rows, live, loading, error, scanned, totalToScan } = useAuditTrail();
  const [query, setQuery] = useState("");

  const entries = useMemo(() => buildDirectory(rows), [rows]);
  const attested = useMemo(() => entries.filter((e) => e.level === "Attested").length, [entries]);
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return entries;
    return entries.filter(
      (e) => e.name.toLowerCase().includes(q) || e.address.toLowerCase().includes(q),
    );
  }, [entries, query]);

  const pct =
    totalToScan > 0n ? Number((scanned * 100n) / totalToScan) : 0;

  return (
    <div className="min-h-screen">
      <header className="glass-strong sticky top-0 z-40 border-b border-stone-900/5">
        <div className="mx-auto flex h-16 max-w-4xl items-center justify-between px-4 sm:px-6">
          <Link href="/" className="transition hover:opacity-85">
            <Logo />
          </Link>
          <span className="rounded-full border border-neon-caramel/40 bg-neon-caramel/10 px-3 py-1 text-[11px] font-medium text-neon-caramel">
            Public directory · on-chain data
          </span>
        </div>
      </header>

      <main className="mx-auto max-w-4xl px-4 pb-24 pt-10 sm:px-6">
        <Reveal>
          <h1 className="font-display text-3xl font-bold text-ink">
            Payee directory — <span className="text-gradient">every registered name</span>
          </h1>
          <p className="mt-2 max-w-2xl text-sm leading-relaxed text-[#7d6a52]">
            Every payee that has claimed a display name on the PayeeRegistry, read straight
            from the chain — no backend, no database. Pick one to verify it before you pay.
          </p>
        </Reveal>

        {/* Honest privacy notice — this page publishes nothing new. */}
        <Reveal className="mt-6">
          <div className="flex items-start gap-3 rounded-2xl border border-neon-caramel/40 bg-neon-caramel/10 p-4">
            <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-neon-caramel" />
            <p className="text-sm leading-relaxed text-[#6b543a]">
              <span className="font-semibold text-ink">These names are already public.</span>{" "}
              Every name here was published on-chain by the payee themselves when they
              registered — visible to anyone, permanent, and impossible to delete or hide.
              This page only aggregates that public data into a readable list; it does not
              publish anything new, and there is no opt-in toggle because opting out is not
              possible on-chain. If you register, use a public handle — never your legal
              name, phone number, email, or ID number.
            </p>
          </div>
        </Reveal>

        <Reveal className="mt-8">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[#77644d]" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search by name or address…"
              spellCheck={false}
              className="w-full rounded-xl border border-stone-900/10 bg-ink-800/70 py-2.5 pl-10 pr-3.5 text-sm text-ink placeholder-[#77644d] outline-none focus:border-neon-caramel/60 focus:bg-ink-800"
            />
          </div>
          <p className="mt-3 text-xs text-[#77644d]">
            {loading
              ? "Scanning the chain…"
              : `${entries.length} payee${entries.length === 1 ? "" : "s"} · ${attested} attested`}
            {live && !loading && (
              <span className="ml-2 inline-flex items-center gap-1.5 text-neon-green">
                <span className="h-1.5 w-1.5 rounded-full bg-neon-green" /> live
              </span>
            )}
          </p>
        </Reveal>

        {loading && (
          <div className="mt-6">
            <div className="h-1.5 overflow-hidden rounded-full bg-stone-900/10">
              <div
                className="h-full rounded-full bg-neon-caramel transition-all duration-300"
                style={{ width: `${pct}%` }}
              />
            </div>
            <p className="mt-2 text-xs text-[#77644d]">
              Replaying registry events from block {DEPLOY_BLOCK.toString()}… {pct}%
            </p>
            <div className="mt-4 grid gap-3">
              {[0, 1, 2].map((i) => (
                <div key={i} className="glass animate-pulse rounded-2xl p-5">
                  <div className="h-4 w-40 rounded bg-stone-900/10" />
                  <div className="mt-3 h-3 w-64 rounded bg-stone-900/10" />
                </div>
              ))}
            </div>
          </div>
        )}

        {error && !loading && (
          <div className="mt-6 rounded-2xl border border-neon-red/40 bg-neon-red/10 p-5">
            <p className="font-display font-semibold text-neon-red">Could not read the chain</p>
            <p className="mt-1 text-sm text-[#6b543a]">{error}</p>
          </div>
        )}

        {!loading && !error && filtered.length === 0 && (
          <div className="glass mt-6 rounded-2xl p-8 text-center">
            <p className="font-display text-lg font-semibold text-ink">
              {entries.length === 0 ? "No payees registered yet" : "No payee matches your search"}
            </p>
            <p className="mx-auto mt-2 max-w-md text-sm text-[#7d6a52]">
              {entries.length === 0
                ? "Nobody has claimed a display name on the registry yet — be the first from the dashboard."
                : "Try a different name or address."}
            </p>
            {entries.length === 0 && (
              <Link
                href="/dashboard?tab=registry&prefill=register"
                className="mt-4 inline-flex items-center gap-1.5 rounded-xl border border-neon-caramel/40 bg-neon-caramel/10 px-4 py-2.5 text-sm font-medium text-neon-caramel transition hover:bg-neon-caramel/20"
              >
                Claim a name <ArrowRight className="h-4 w-4" />
              </Link>
            )}
          </div>
        )}

        {!loading && !error && filtered.length > 0 && (
          <div className="mt-6 grid gap-3">
            {filtered.map((e) => (
              <div key={e.address} className="glass rounded-2xl p-5">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="font-display truncate text-lg font-semibold text-ink">
                        {e.name}
                      </h2>
                      <LevelBadge level={e.level === "Attested" ? 2 : 1} />
                    </div>
                    <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[#77644d]">
                      <span className="font-mono text-[#7d6a52]">{shortAddr(e.address, 6)}</span>
                      <CopyButton text={e.address} label="Copy address" />
                      <a
                        href={addressLink(e.address)}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-flex items-center gap-1 text-neon-caramel hover:underline"
                      >
                        Explorer <ExternalLink className="h-3 w-3" />
                      </a>
                    </div>
                    <p className="mt-2 text-xs text-[#77644d]">
                      {e.attestations === 0
                        ? "No attestations yet — self-claimed only."
                        : `${e.attestations} attestation${e.attestations === 1 ? "" : "s"} by ${
                            e.attestations === 1 ? "a verifier" : "verifiers"
                          }.`}{" "}
                      First registered · block {e.firstBlock.toString()}
                    </p>
                  </div>
                  <Link
                    href={`/dashboard?tab=verify&address=${e.address}&name=${encodeURIComponent(e.name)}`}
                    className="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-neon-caramel px-4 py-2.5 text-sm font-semibold text-ink transition hover:brightness-110"
                  >
                    Verify <ArrowRight className="h-4 w-4" />
                  </Link>
                </div>
              </div>
            ))}
          </div>
        )}

        <p className="mt-8 text-center text-xs text-[#77644d]">
          Data replayed from on-chain registry events since block {DEPLOY_BLOCK.toString()} ·{" "}
          <Link href="/docs" className="text-neon-caramel hover:underline">
            How the directory works
          </Link>
        </p>
      </main>
    </div>
  );
}
