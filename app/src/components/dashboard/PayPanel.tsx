"use client";

import { AnimatePresence, motion } from "framer-motion";
import { ArrowRight, BadgeCheck, ReceiptText, ShieldCheck, TriangleAlert } from "lucide-react";
import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { isAddress } from "viem";
import {
  useAccount,
  useContractRead,
  useWaitForTransactionReceipt,
  useWriteContract,
} from "wagmi";
import { Button, PanelHeader, VerdictPill } from "@/components/ui/kit";
import { WalletButton } from "@/components/shared/WalletButton";
import { useAuditTrail } from "@/components/dashboard/AuditProvider";
import { buildDirectory } from "@/lib/audit/directory";
import { findNearName, predictCheck } from "@/lib/cop/simulate";
import { explainTxError, formatUsd, parseUsd, shortAddr } from "@/lib/format";
import { toast } from "@/lib/store/toast";
import { ERC20_ABI, GUARD_ABI, REGISTRY_ABI } from "@/lib/web3/abis";
import { GUARD_ADDRESS, REGISTRY_ADDRESS, TUSD8_ADDRESS, contractsConfigured } from "@/lib/web3/addresses";
import { txLink } from "@/lib/web3/chain";

type Mode = 0 | 1; // Warn | Enforce

export function PayPanel({ prefill }: { prefill?: { address?: string; name?: string } }) {
  const { address: me } = useAccount();
  const [payee, setPayee] = useState(prefill?.address ?? "");
  const [name, setName] = useState(prefill?.name ?? "");
  const [amount, setAmount] = useState("");
  const [mode, setMode] = useState<Mode>(1);
  const [blocked, setBlocked] = useState<{ title: string; desc: string } | null>(null);

  const validPayee = isAddress(payee);
  const parsed = parseUsd(amount);

  // Identity + predicted verdict for the payee as the user types
  const { data: identity } = useContractRead({
    abi: REGISTRY_ABI,
    address: REGISTRY_ADDRESS,
    functionName: "payeeOf",
    args: [payee as `0x${string}`],
    query: { enabled: contractsConfigured && validPayee },
  });
  const candidates = useMemo(() => (identity?.[0] ? [identity[0]] : []), [identity]);
  const predicted = useMemo(() => predictCheck(candidates, name), [candidates, name]);

  // Typosquat hint — the names of every registered payee, replayed from
  // the public audit trail (works without a connected wallet). If the typed
  // name is 1–2 edits away from a registered name, suggest it. This is a
  // warning only: it never blocks a payment, and it stays silent on an
  // exact match (findNearName returns null then).
  const { rows: auditRows } = useAuditTrail();
  const registeredNames = useMemo(
    () => buildDirectory(auditRows).map((d) => d.name),
    [auditRows],
  );
  const typoSuggestion = useMemo(
    () => (name.trim() ? findNearName(registeredNames, name) : null),
    [registeredNames, name],
  );

  // Balance & allowance
  const { data: balance, refetch: refetchBalance } = useContractRead({
    abi: ERC20_ABI,
    address: TUSD8_ADDRESS,
    functionName: "balanceOf",
    args: [me as `0x${string}`],
    query: { enabled: !!me },
  });
  const { data: allowance, refetch: refetchAllowance } = useContractRead({
    abi: ERC20_ABI,
    address: TUSD8_ADDRESS,
    functionName: "allowance",
    args: [me as `0x${string}`, GUARD_ADDRESS],
    query: { enabled: !!me && contractsConfigured },
  });

  const needsApproval = contractsConfigured && !!parsed && (allowance ?? 0n) < parsed;

  // Writes
  const { writeContract, data: hash, error, isPending } = useWriteContract();
  const [awaiting, setAwaiting] = useState<"approve" | "pay" | null>(null);
  const { isLoading: confirming, isSuccess } = useWaitForTransactionReceipt({ hash });

  useEffect(() => {
    if (!hash || !awaiting) return;
    if (confirming) return;
    if (isSuccess) {
      if (awaiting === "approve") {
        toast.success("Approval confirmed", "The guard can now move the approved amount.");
        refetchAllowance();
      } else {
        toast.success("Guarded payment executed", "Receipt recorded on-chain.", hash);
        refetchBalance();
      }
      setAwaiting(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isSuccess, confirming, hash, awaiting]);

  useEffect(() => {
    if (error && awaiting) {
      const ex = explainTxError(error);
      toast.error(ex.title, ex.desc);
      if (awaiting === "pay" && ex.title.startsWith("Payment blocked")) setBlocked(ex);
      setAwaiting(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [error]);

  const doApprove = () => {
    if (!parsed) return;
    setBlocked(null);
    setAwaiting("approve");
    writeContract({
      abi: ERC20_ABI,
      address: TUSD8_ADDRESS,
      functionName: "approve",
      args: [GUARD_ADDRESS, parsed],
    });
  };

  const doPay = () => {
    if (!parsed || !validPayee) return;
    setBlocked(null);
    setAwaiting("pay");
    writeContract({
      abi: GUARD_ABI,
      address: GUARD_ADDRESS,
      functionName: "executeGuarded",
      args: [TUSD8_ADDRESS, payee as `0x${string}`, name, parsed, mode],
    });
  };

  const ready = contractsConfigured && me && validPayee && name.trim() && parsed && parsed > 0n;

  return (
    <div>
      <PanelHeader
        title="Guarded payment"
        desc="Send tUSD8 through the guard. In enforce mode a name mismatch reverts the transaction on-chain — before any token moves."
      />

      <div className="mb-4 flex flex-wrap items-center gap-3 text-xs text-[#7d6a52]">
        <span className="rounded-md border border-stone-900/10 bg-stone-900/5 px-2 py-1 font-mono text-[11px] text-neon-caramel">
          tUSD8 {shortAddr(TUSD8_ADDRESS, 6)}
        </span>
        <span>balance: <b className="text-ink">{formatUsd(balance)}</b></span>
        <span>allowance to guard: <b className="text-ink">{formatUsd(allowance)}</b></span>
      </div>

      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_300px]">
      <div className="grid min-w-0 gap-4">
        <div className="grid gap-4 md:grid-cols-2">
          <div>
            <label className="mb-1.5 block text-xs font-medium text-[#6b543a]">Payee address</label>
            <input
              value={payee}
              onChange={(e) => setPayee(e.target.value)}
              placeholder="0x…"
              spellCheck={false}
              className="w-full rounded-xl border border-stone-900/10 bg-ink-800/70 px-3.5 py-2.5 font-mono text-xs text-ink placeholder-[#77644d] outline-none focus:border-neon-caramel/60 focus:bg-ink-800"
            />
          </div>
          <div>
            <label className="mb-1.5 block text-xs font-medium text-[#6b543a]">Amount (tUSD8)</label>
            <input
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              placeholder="10.00"
              inputMode="decimal"
              className="w-full rounded-xl border border-stone-900/10 bg-ink-800/70 px-3.5 py-2.5 text-sm text-ink placeholder-[#77644d] outline-none focus:border-neon-caramel/60 focus:bg-ink-800"
            />
            {amount && !parsed && (
              <p className="mt-1 text-[11px] text-neon-red">Invalid amount.</p>
            )}
          </div>
        </div>

        <div>
          <label className="mb-1.5 block text-xs font-medium text-[#6b543a]">
            Payee name as intended <span className="text-[#77644d]">(checked against the registry)</span>
          </label>
          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder='Your Name here'
            className="w-full rounded-xl border border-stone-900/10 bg-ink-800/70 px-3.5 py-2.5 text-sm text-ink placeholder-[#77644d] outline-none focus:border-neon-caramel/60 focus:bg-ink-800"
          />
          <div className="mt-1.5 flex items-center gap-2">
            <span className="text-[11px] text-[#77644d]">Predicted verdict:</span>
            {name.trim() && candidates.length > 0 ? (
              <VerdictPill result={predicted.result} size="sm" />
            ) : (
              <span className="text-[11px] text-[#6b543a]">—</span>
            )}
          </div>
          {typoSuggestion && (
            <motion.div
              initial={{ opacity: 0, y: 6 }}
              animate={{ opacity: 1, y: 0 }}
              className="mt-2 flex flex-wrap items-start gap-2 rounded-xl border border-neon-caramel/40 bg-neon-caramel/10 px-3 py-2.5"
            >
              <TriangleAlert className="mt-0.5 h-4 w-4 shrink-0 text-neon-caramel" />
              <p className="min-w-0 flex-1 text-xs leading-relaxed text-[#6b543a]">
                Did you mean{" "}
                <button
                  type="button"
                  onClick={() => setName(typoSuggestion)}
                  className="font-semibold text-ink underline decoration-neon-caramel/60 underline-offset-2 transition hover:text-neon-caramel"
                >
                  “{typoSuggestion}”
                </button>
                ? This name is close to a registered payee — double-check the address before
                paying. This is only a warning; it never blocks a payment.
              </p>
            </motion.div>
          )}
        </div>

        {/* Mode selector */}
        <div className="grid gap-3 sm:grid-cols-2">
          <ModeCard
            active={mode === 0}
            onClick={() => setMode(0)}
            title="Warn"
            desc="Proceed even on mismatch, but flag it on the audit trail. For interactive flows where a human reviews."
          />
          <ModeCard
            active={mode === 1}
            onClick={() => setMode(1)}
            title="Enforce"
            desc="Revert on NO MATCH / NOT FOUND. Recommended — this is what agents use by default."
            badge="recommended"
          />
        </div>

        {/* Order summary — review before you sign */}
        {parsed && parsed > 0n && validPayee && (
          <motion.div
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            className="rounded-2xl border border-stone-900/10 bg-stone-900/[0.03] p-5"
          >
            <p className="mb-3 text-[10px] font-semibold uppercase tracking-[0.16em] text-[#77644d]">
              Order summary
            </p>
            <dl className="grid gap-2.5 text-sm sm:grid-cols-2">
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">Paying</dt>
                <dd className="font-display text-lg font-semibold tabular-nums text-ink">
                  {formatUsd(parsed)} <span className="text-sm text-[#7d6a52]">tUSD8</span>
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">To</dt>
                <dd className="truncate font-mono text-xs text-ink" title={payee}>
                  {shortAddr(payee)} {name.trim() && <span className="text-[#7d6a52]">· “{name.trim()}”</span>}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">Mode</dt>
                <dd className="font-medium text-ink">
                  {mode === 1 ? "Enforce — reverts on mismatch" : "Warn — proceeds, flagged on audit"}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">Predicted verdict</dt>
                <dd>
                  {name.trim() && candidates.length > 0 ? (
                    <VerdictPill result={predicted.result} size="sm" />
                  ) : (
                    <span className="text-xs text-[#77644d]">—</span>
                  )}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">Your balance</dt>
                <dd
                  className={`font-mono text-xs ${
                    (balance ?? 0n) >= parsed ? "text-neon-green" : "text-neon-red"
                  }`}
                >
                  {formatUsd(balance)} tUSD8
                  {(balance ?? 0n) < parsed && " · insufficient"}
                </dd>
              </div>
              <div className="flex items-center justify-between gap-3">
                <dt className="text-[#77644d]">Guard allowance</dt>
                <dd className="font-mono text-xs text-ink">
                  {formatUsd(allowance)}
                  {needsApproval && <span className="text-neon-amber"> · approval needed</span>}
                </dd>
              </div>
            </dl>
          </motion.div>
        )}

        {/* Actions */}
        <div className="flex flex-wrap items-center gap-3">
          {needsApproval && (
            <Button onClick={doApprove} loading={awaiting === "approve"}>
              Approve guard for {formatUsd(parsed)} tUSD8
            </Button>
          )}
          <Button
            onClick={doPay}
            disabled={!ready || needsApproval}
            loading={awaiting === "pay"}
            variant={mode === 1 ? "primary" : "subtle"}
          >
            Send {parsed ? formatUsd(parsed) : ""} tUSD8 {mode === 1 ? "· enforced" : "· warn only"}
            <ArrowRight className="h-4 w-4" />
          </Button>
          {!me && <WalletButton compact />}
        </div>

        {/* Blocked card */}
        <AnimatePresence>
          {blocked && (
            <motion.div
              initial={{ opacity: 0, y: 10, scale: 0.98 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, scale: 0.98 }}
              className="rounded-2xl border border-neon-red/50 bg-neon-red/10 p-5 shadow-glow-red"
            >
              <div className="flex items-center gap-2.5 text-neon-red">
                <TriangleAlert className="h-5 w-5" />
                <p className="font-display font-semibold">{blocked.title}</p>
              </div>
              <p className="mt-2 text-sm leading-relaxed text-[#6b543a]">{blocked.desc}</p>
              <p className="mt-2 text-xs text-[#77644d]">
                The revert is permanent, public evidence that this payment attempt was stopped — see the{" "}
                <Link href="/dashboard?tab=audit" className="text-neon-caramel hover:underline">
                  Audit tab
                </Link>
                .
              </p>
            </motion.div>
          )}
        </AnimatePresence>

        {/* Receipt — shown once the guarded payment is confirmed */}
        <AnimatePresence>
          {awaiting === null && hash && isSuccess && !confirming && !blocked && (
            <motion.div
              initial={{ opacity: 0, y: 10 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0 }}
              className="rounded-2xl border border-neon-green/40 bg-neon-green/5 p-5 shadow-glow-green"
            >
              <div className="flex items-center gap-2.5 text-neon-green">
                <ReceiptText className="h-5 w-5" />
                <p className="font-display font-semibold">Payment receipt — on-chain verdict recorded</p>
              </div>
              <p className="mt-2 text-sm text-[#6b543a]">
                {formatUsd(parsed)} tUSD8 → “{name}”
              </p>
              <div className="mt-3 flex flex-wrap items-center gap-4">
                <Link href={txLink(hash)} target="_blank" className="inline-block font-mono text-xs text-neon-caramel hover:underline">
                  {hash.slice(0, 26)}… ↗
                </Link>
                <Link
                  href="/dashboard?tab=audit"
                  className="inline-flex items-center gap-1.5 rounded-xl border border-neon-green/40 bg-neon-green/10 px-3 py-1.5 text-xs font-semibold text-neon-green transition hover:bg-neon-green/20"
                >
                  View in Audit <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>
            </motion.div>
          )}
        </AnimatePresence>
      </div>

      {/* Side panel — how the guard works */}
      <aside className="space-y-4">
        <div className="rounded-2xl border border-stone-900/10 bg-stone-900/[0.02] p-5">
          <p className="text-[10px] font-semibold uppercase tracking-[0.16em] text-[#77644d]">
            How the guard works
          </p>
          <ol className="mt-3 space-y-3">
            {[
              ["1", "Approve", "You approve the Guard to move exactly the amount you enter — nothing more."],
              ["2", "Check", "The Guard checks the payee name against the on-chain registry before moving anything."],
              ["3", "Execute or revert", "Match → tokens move. Mismatch in Enforce mode → the whole transaction reverts."],
            ].map(([n, t, d]) => (
              <li key={n} className="flex items-start gap-3">
                <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-neon-caramel/15 font-display text-xs font-bold text-neon-caramel">
                  {n}
                </span>
                <span>
                  <span className="block text-sm font-semibold text-ink">{t}</span>
                  <span className="mt-0.5 block text-xs leading-relaxed text-[#6b543a]">{d}</span>
                </span>
              </li>
            ))}
          </ol>
        </div>
        <div className="rounded-2xl border border-stone-900/10 bg-stone-900/[0.02] p-5">
          <p className="text-[10px] font-semibold uppercase tracking-[0.16em] text-[#77644d]">
            Blocked attempts are evidence
          </p>
          <p className="mt-2 text-xs leading-relaxed text-[#6b543a]">
            A blocked payment reverts on-chain, so the attempt itself is permanent, public proof
            that the Guard stopped a bad payment.
          </p>
          <Link
            href="/dashboard?tab=audit"
            className="mt-3 inline-flex items-center gap-1.5 rounded-xl border border-stone-900/10 bg-stone-900/5 px-3 py-2 text-xs font-semibold text-ink transition hover:text-neon-caramel"
          >
            See the audit trail <ArrowRight className="h-3.5 w-3.5" />
          </Link>
        </div>
      </aside>
      </div>
    </div>
  );
}

function ModeCard({
  active,
  onClick,
  title,
  desc,
  badge,
}: {
  active: boolean;
  onClick: () => void;
  title: string;
  desc: string;
  badge?: string;
}) {
  return (
    <button
      onClick={onClick}
      className={`rounded-2xl border p-4 text-left transition-all duration-200 ${
        active
          ? "border-neon-caramel/60 bg-neon-caramel/5 shadow-glow-caramel"
          : "border-stone-900/10 bg-stone-900/[0.02] hover:border-stone-900/25"
      }`}
    >
      <div className="flex items-center gap-2">
        <ShieldCheck className={`h-4 w-4 ${active ? "text-neon-caramel" : "text-[#77644d]"}`} />
        <span className={`text-sm font-semibold ${active ? "text-ink" : "text-[#6b543a]"}`}>{title}</span>
        {badge && (
          <span className="rounded-full border border-neon-green/40 bg-neon-green/10 px-2 py-0.5 text-[10px] text-neon-green">
            {badge}
          </span>
        )}
        {active && <BadgeCheck className="ml-auto h-4 w-4 text-neon-caramel" />}
      </div>
      <p className="mt-2 text-xs leading-relaxed text-[#7d6a52]">{desc}</p>
    </button>
  );
}
