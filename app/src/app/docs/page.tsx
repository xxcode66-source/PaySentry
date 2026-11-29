import type { Metadata } from "next";
import Link from "next/link";
import { Nav } from "@/components/landing/Nav";
import { Footer } from "@/components/landing/Footer";
import { AuroraBackground } from "@/components/shared/AuroraBackground";

export const metadata: Metadata = {
  title: "PaySentry Docs — Confirmation of Payee, on-chain",
  description:
    "How PaySentry works: Confirmation of Payee verdicts, guarded payments, bounded agent sessions, attestations, the MCP server, the SDK, and the live contracts on QDay Aevum Testnet.",
};

const EXPLORER = "https://explorer-test.qday.info";
const REGISTRY = "0xfFB0288590944e42aFF84033a8FF5A6c35d34b22";
const GUARD = "0x47e29aB215712b887F3A642d9ba60Df8d6F83828";
const TUSD8 = "0x456569838f1d43009A91ebA4263147Afd7233483";
const DEPLOYER = "0x5225c6c5e6CB3DD353b2355AeE2850592892D7F2";

function Section({
  id,
  title,
  children,
}: {
  id: string;
  title: string;
  children: React.ReactNode;
}) {
  return (
    <section id={id} className="scroll-mt-24 border-t border-stone-900/10 pt-10 first:border-t-0 first:pt-0">
      <h2 className="font-display text-2xl font-bold text-ink">{title}</h2>
      <div className="mt-4 space-y-4 text-[15px] leading-relaxed text-[#6b543a]">{children}</div>
    </section>
  );
}

function Sub({ children }: { children: React.ReactNode }) {
  return <h3 className="font-display pt-2 text-lg font-semibold text-ink">{children}</h3>;
}

function Code({ children }: { children: React.ReactNode }) {
  return (
    <code className="rounded-md border border-stone-900/10 bg-stone-900/5 px-1.5 py-0.5 font-mono text-[13px] text-ink">
      {children}
    </code>
  );
}

function Table({
  head,
  rows,
}: {
  head: string[];
  rows: React.ReactNode[][];
}) {
  return (
    <div className="overflow-x-auto rounded-xl border border-stone-900/10">
      <table className="w-full min-w-[560px] text-left text-sm">
        <thead>
          <tr className="border-b border-stone-900/10 bg-stone-900/[0.04]">
            {head.map((h) => (
              <th key={h} className="px-4 py-3 text-xs font-semibold uppercase tracking-wider text-[#77644d]">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i} className="border-b border-stone-900/5 last:border-b-0">
              {r.map((c, j) => (
                <td key={j} className="px-4 py-3 align-top leading-relaxed text-[#6b543a]">
                  {c}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

const TOC = [
  { href: "#what-is-cop", label: "What is Confirmation of Payee?" },
  { href: "#how-it-works", label: "How PaySentry works" },
  { href: "#verdicts", label: "Verdicts" },
  { href: "#attestations", label: "Attestations & trust" },
  { href: "#privacy", label: "Privacy: names are public" },
  { href: "#developers", label: "For developers: SDK & MCP server" },
  { href: "#contracts", label: "Contracts & network" },
  { href: "#limitations", label: "Known limitations" },
  { href: "#links", label: "Links" },
];

export default function DocsPage() {
  return (
    <div className="relative">
      <AuroraBackground />
      <div className="relative">
        <Nav />
        <main className="mx-auto max-w-3xl px-4 pb-24 pt-28 sm:px-6">
          <p className="text-xs font-semibold uppercase tracking-[0.2em] text-neon-caramel">
            Documentation
          </p>
          <h1 className="font-display mt-3 text-4xl font-bold leading-tight text-ink sm:text-5xl">
            Confirmation of Payee, <span className="text-gradient">on-chain</span>.
          </h1>
          <p className="mt-4 text-base leading-relaxed text-[#6b543a] sm:text-lg">
            PaySentry checks <em>who</em> you are paying before the money moves — the same
            safety rail banks run, rebuilt as trustless smart contracts for stablecoins and AI
            agents. No backend, no database: the chain is the database.
          </p>

          {/* Table of contents */}
          <nav className="glass mt-8 rounded-2xl p-5" aria-label="On this page">
            <p className="text-[10px] font-semibold uppercase tracking-[0.2em] text-[#77644d]">
              On this page
            </p>
            <ul className="mt-3 grid gap-2 sm:grid-cols-2">
              {TOC.map((t) => (
                <li key={t.href}>
                  <a href={t.href} className="text-sm text-[#6b543a] transition hover:text-neon-caramel">
                    {t.label}
                  </a>
                </li>
              ))}
            </ul>
          </nav>

          <div className="mt-12 space-y-12">
            <Section id="what-is-cop" title="What is Confirmation of Payee?">
              <p>
                Banks solved &ldquo;am I paying the right account?&rdquo; years ago with{" "}
                <strong className="text-ink">Confirmation of Payee</strong> (UK, 2020) and{" "}
                <strong className="text-ink">Verification of Payee</strong> (EU, mandatory for
                payment providers since October 2025). Before a transfer goes through, the
                sending bank checks that the name you typed matches the name on the destination
                account — and warns you when it does not. It exists to stop misdirected payments
                and authorised-push-payment scams, where victims are tricked into paying the
                wrong person themselves.
              </p>
              <p>
                Blockchain transfers are irreversible, and AI agents are starting to pay
                autonomously — but the chain has no equivalent check. PaySentry brings that
                safety rail on-chain: a payee claims a name, verifiers can endorse it, and every
                payment runs the check first. A mismatch is blocked or flagged{" "}
                <strong className="text-ink">before any token moves</strong>.
              </p>
            </Section>

            <Section id="how-it-works" title="How PaySentry works">
              <p>Four steps, all enforced by smart contracts on QDay Aevum Testnet:</p>
              <ol className="list-decimal space-y-3 pl-5">
                <li>
                  <strong className="text-ink">Register.</strong> A payee claims a display name
                  for their address with <Code>registerPayee(name)</Code>. The name is
                  normalised (lowercased, punctuation stripped, whitespace collapsed) and capped
                  at 64 characters. This is a self-claim — it proves control of the address, not
                  real-world identity.
                </li>
                <li>
                  <strong className="text-ink">Attest.</strong> A trusted verifier endorses an{" "}
                  <Code>address → name</Code> pair with <Code>attest()</Code>, adding an alternate
                  name (up to 8 per payee). Attested names raise the identity to level{" "}
                  <Code>Attested</Code>. Verifiers can also revoke their attestations.
                </li>
                <li>
                  <strong className="text-ink">Check.</strong> Before paying, anyone can call{" "}
                  <Code>checkPayee(address, name)</Code> and get a verdict — no wallet needed,
                  no transaction, just a read. The dashboard&apos;s Verify tab and the SDK do
                  exactly this, including a client-side prediction as you type.
                </li>
                <li>
                  <strong className="text-ink">Guarded pay.</strong>{" "}
                  <Code>executeGuarded(token, payee, name, amount, mode)</Code> runs the check
                  on-chain first and only then moves tokens with{" "}
                  <Code>transferFrom</Code> straight from payer to payee. The guard never holds
                  funds.
                </li>
              </ol>
              <Sub>Warn vs Enforce</Sub>
              <p>
                Every guarded payment picks a mode. In{" "}
                <strong className="text-ink">Warn</strong> mode a mismatch still pays, but the
                attempt is flagged. In <strong className="text-ink">Enforce</strong> mode a
                mismatch reverts the whole transaction — no tokens move. AI agents are{" "}
                <strong className="text-ink">always enforced</strong>: there is no way for an
                agent to pay a mismatched payee through the guard.
              </p>
              <Sub>Agent sessions</Sub>
              <p>
                An owner can give an AI agent a bounded session with{" "}
                <Code>createSession(agent, token, maxPerTx, capTotal, duration, mode)</Code>:
                a per-transaction limit, a lifetime cap, an expiry time, and instant revocation
                with <Code>revokeSession()</Code>. The agent spends with{" "}
                <Code>agentPay(sessionId, payee, name, amount)</Code>, and every limit is
                checked by the contract at execution time — not by the agent&apos;s code. Honest
                note: as of 28 Nov 2026 no agent session has ever been created on the live
                contracts, so session behaviour rests on the Foundry test suite, not live usage.
              </p>
            </Section>

            <Section id="verdicts" title="Verdicts">
              <p>
                <Code>checkPayee</Code> returns one of four verdicts, mirroring UK CoP
                semantics. Names are compared after normalisation; close matches use a bounded
                Levenshtein distance with a length-tiered tolerance (≥24 chars → distance ≤3;
                ≥12 → ≤2; ≥5 → ≤1; shorter names must match exactly).
              </p>
              <Table
                head={["Verdict", "Meaning", "Guard behaviour (Enforce)"]}
                rows={[
                  [<><Code>FULL MATCH</Code> (3)</>, "Names identical after normalisation", "✅ Proceeds"],
                  [<><Code>CLOSE MATCH</Code> (2)</>, "Typo-level distance from a registered name", "✅ Proceeds, flagged (matchedAs shows the registered name)"],
                  [<><Code>NO MATCH</Code> (1)</>, "Address is known, but the name is wrong", "❌ Reverts on-chain"],
                  [<><Code>NOT FOUND</Code> (0)</>, "Address has no identity at all", "❌ Reverts on-chain"],
                ]}
              />
              <p>
                A query longer than 64 characters reverts instead of returning a verdict, and an
                empty query returns <Code>NOT FOUND</Code>. Matching is ASCII-only: non-ASCII
                bytes are dropped during normalisation, so a lookalike name written with
                non-Latin characters can never match — the fail-safe direction.
              </p>
            </Section>

            <Section id="attestations" title="Attestations & trust">
              <p>
                PaySentry uses a federated trust model: trust comes from <em>who</em> attests,
                not from a central name service. There is no KYC gate — a self-claimed name
                (level <Code>SelfClaimed</Code>) only proves control of an address. An
                attestation by a verifier (a KYC provider, DAO, or marketplace) raises the
                identity to level <Code>Attested</Code> and adds a verified alternate name.
              </p>
              <p>
                Live state, honestly stated: as of 28 Nov 2026 there is{" "}
                <strong className="text-ink">exactly one verifier — the deployer</strong> (
                <Code>0x5225…D7F2</Code>), and <strong className="text-ink">zero attestations</strong>{" "}
                have ever been made on-chain. The federated model is designed and unit-tested,
                but today the trust layer is a single key. Adding independent verifiers and
                moving registry ownership to a multisig is the top trust improvement on the
                roadmap.
              </p>
            </Section>

            <Section id="privacy" title="Privacy: names are public">
              <div className="flex items-start gap-2 rounded-xl border border-neon-caramel/30 bg-neon-caramel/10 px-4 py-3 text-sm leading-relaxed text-[#6b543a]">
                <span aria-hidden>⚠️</span>
                <span>
                  <strong className="text-ink">Your display name is public and permanent</strong>{" "}
                  — it lives on-chain, visible to everyone, and can&apos;t be deleted. Don&apos;t
                  use your full legal name, phone number, email, or ID number; use a public
                  handle instead.
                </span>
              </div>
              <p>
                What is stored on-chain is only a wallet address plus a name you chose yourself
                (max 64 characters). An address on a public blockchain is already visible to
                everyone, and adding a self-chosen handle to it is like an ENS name — public by
                design, so others can find and verify you. What would be a leak is putting real
                personal data in the name field: legal names, phone numbers, emails, and ID
                numbers are permanent once written on-chain. Use a handle, not your identity
                documents.
              </p>
              <p>
                There is a deliberate trade-off here: names must stay readable on-chain for
                close-match detection and discovery to work. Hashing the names would hide them,
                but it would also make typo detection and any payee listing impossible.
              </p>
            </Section>

            <Section id="developers" title="For developers: SDK & MCP server">
              <Sub>SDK — paysentry-sdk</Sub>
              <p>
                A drop-in CoP guard in pure TypeScript (viem) for any checkout, invoice, or
                agent flow. It lives in this repo under <Code>sdk/</Code> and is{" "}
                <strong className="text-ink">not published to npm yet</strong>. The core calls
                are <Code>checkPayee()</Code>, <Code>isPayeeConfirmed()</Code>,{" "}
                <Code>guardPay()</Code> (pre-check → approve if needed →{" "}
                <Code>executeGuarded</Code>), and <Code>createAgentSession()</Code>. See{" "}
                <Code>sdk/README.md</Code> in the repo for the API reference.
              </p>
              <Sub>MCP server — pay agents, not browsers</Sub>
              <p>
                <Code>mcp-server/</Code> is a Model Context Protocol server (stdio) that lets an
                AI agent use PaySentry without touching a browser. It exposes 7 tools:
              </p>
              <Table
                head={["Tool", "What it does"]}
                rows={[
                  [<Code>check_payee</Code>, "On-chain CoP check → verdict, matchedAs, level, and a plain safeToPay answer."],
                  [<Code>get_payee</Code>, "Registered identity for an address: display name, registration time, level, attestation count, attested names."],
                  [<Code>get_audit_trail</Code>, "Full on-chain audit scan from the deploy block (limit / kind / address / fromBlock filters)."],
                  [<Code>get_guard_config</Code>, "Static deployment config: chain, RPC, contract addresses, token, deploy block."],
                  [<Code>register_payee</Code>, "Registers the agent wallet's own display name. Write — needs a key."],
                  [<Code>execute_guarded_payment</Code>, "Pays tUSD8 through the guard after a CoP pre-check. Enforce by default. Write — needs a key."],
                  [<Code>simulate_guarded_payment</Code>, "Dry-run of a guarded payment via eth_call — no transaction sent."],
                ]}
              />
              <p>
                Read-only tools work with no key. Write tools are only registered when{" "}
                <Code>AGENT_PRIVATE_KEY</Code> is set in <Code>mcp-server/.env</Code>, and the
                key must belong to a dedicated low-balance testnet wallet — never a mainnet key.
                Full setup is in <Code>mcp-server/USAGE.md</Code>. The read-only tools are
                verified live against the testnet; the write tools are structurally ready but
                untested on-chain while the agent wallet is unfunded.
              </p>
              <Sub>Agent CLI</Sub>
              <p>
                <Code>app/scripts/agent.mjs</Code> is the scripted agent used in the guided
                demo: it pre-flight-checks the payee, pays through a bounded session, and
                self-aborts on a mismatch (or shows the guard reverting a forced attempt). The
                in-app guided demo at <Link href="/demo" className="text-neon-caramel hover:underline">/demo</Link>{" "}
                walks through the same flow step by step.
              </p>
            </Section>

            <Section id="contracts" title="Contracts & network">
              <p>
                Deployed on <strong className="text-ink">QDay Aevum Testnet</strong> (chain
                44005, RPC <Code>https://rpc-test.qday.info</Code>), at block{" "}
                <strong className="text-ink">3,931,234</strong>. The stablecoin is{" "}
                <strong className="text-ink">tUSD8</strong> (ERC-20, 6 decimals).
              </p>
              <Table
                head={["Contract", "Address"]}
                rows={[
                  ["PayeeRegistry", <a key="r" href={`${EXPLORER}/address/${REGISTRY}`} target="_blank" rel="noreferrer" className="font-mono text-[13px] text-neon-caramel hover:underline break-all">{REGISTRY}</a>],
                  ["PaymentGuard", <a key="g" href={`${EXPLORER}/address/${GUARD}`} target="_blank" rel="noreferrer" className="font-mono text-[13px] text-neon-caramel hover:underline break-all">{GUARD}</a>],
                  ["tUSD8", <a key="t" href={`${EXPLORER}/address/${TUSD8}`} target="_blank" rel="noreferrer" className="font-mono text-[13px] text-neon-caramel hover:underline break-all">{TUSD8}</a>],
                  ["Deployer / first verifier", <a key="d" href={`${EXPLORER}/address/${DEPLOYER}`} target="_blank" rel="noreferrer" className="font-mono text-[13px] text-neon-caramel hover:underline break-all">{DEPLOYER}</a>],
                ]}
              />
              <p>
                The contracts are <strong className="text-ink">verified on Blockscout</strong>{" "}
                (source code published there since 29 Nov 2026 —{" "}
                <a href={`${EXPLORER}/address/${REGISTRY}`} target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">PayeeRegistry</a>{" "}
                and{" "}
                <a href={`${EXPLORER}/address/${GUARD}`} target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">PaymentGuard</a>).
                An independent audit on 28 Nov 2026 had already verified the deployed runtime
                bytecode against a local build of the repo source and found them byte-for-byte
                identical — the code you read in the repo is the code that is live. Full report:{" "}
                <a href="https://github.com/xxcode66-source/PaySentry/blob/main/audit-report-2026-11-28.md" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">audit-report-2026-11-28.md</a>.
              </p>
              <p>
                Live activity is still thin: as of 29 Nov 2026 the audit trail holds{" "}
                <strong className="text-ink">57 events — 9 checks, 9 payments, 37 registry
                events, 2 sessions</strong> — including the first real payment of 1 tUSD8 on 24 Nov 2026.
                You can browse every event in the dashboard&apos;s{" "}
                <Link href="/dashboard?tab=audit" className="text-neon-caramel hover:underline">Audit tab</Link>.
              </p>
            </Section>

            <Section id="limitations" title="Known limitations">
              <ul className="list-disc space-y-3 pl-5">
                <li>
                  <strong className="text-ink">Blocked payments leave no audit-trail record.</strong>{" "}
                  In Enforce mode the guard emits <Code>PaymentBlocked</Code> and then reverts —
                  and a revert wipes all logs of that call. The live &ldquo;Blocked: 0&rdquo;
                  count is structural, not proof that nothing was ever blocked. The failed
                  transaction itself remains on-chain by hash.
                </li>
                <li>
                  <strong className="text-ink">One verifier, zero attestations, zero sessions
                  live.</strong> The federated trust model and the session guarantees rest on
                  tests, not live usage — see{" "}
                  <a href="#attestations" className="text-neon-caramel hover:underline">Attestations &amp; trust</a>.
                </li>
                <li>
                  <strong className="text-ink">No public payee directory yet.</strong> You need
                  the payee&apos;s address to check them; there is no searchable public listing
                  of registered payees. A directory is on the roadmap as an opt-in feature.
                </li>
                <li>
                  <strong className="text-ink">ASCII-only matching.</strong> Names are
                  normalised to ASCII; Unicode folding and transliteration are roadmap items.
                </li>
                <li>
                  <strong className="text-ink">Only bool-returning ERC-20s work.</strong> The
                  guard reverts unless <Code>transferFrom</Code> returns <Code>true</Code>, so
                  USDT-style tokens without a return value are not supported. tUSD8 works.
                </li>
                <li>
                  <strong className="text-ink">Demo video.</strong> The 2:50 walkthrough is
                  embedded at the top of the{" "}
                  <Link href="/demo" className="text-neon-caramel hover:underline">guided demo</Link>{" "}
                  and on{" "}
                  <a href="https://www.youtube.com/watch?v=EQj7LxwiwzM" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">YouTube</a>.
                </li>
              </ul>
            </Section>

            <Section id="links" title="Links">
              <ul className="list-disc space-y-2 pl-5">
                <li><Link href="/" className="text-neon-caramel hover:underline">Live site</Link> — landing page and dashboard entry point.</li>
                <li><Link href="/dashboard" className="text-neon-caramel hover:underline">Dashboard</Link> — Verify, Pay, Sessions, Registry, Audit.</li>
                <li><Link href="/demo" className="text-neon-caramel hover:underline">Guided demo</Link> — the 6-step demo flow, from scam to safe, with the 2:50 demo video.</li>
                <li><a href="https://www.youtube.com/watch?v=EQj7LxwiwzM" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">Demo video (YouTube)</a> — the 2:50 walkthrough: connect wallet, verify, guarded pay, AI agent, audit trail.</li>
                <li><a href="https://github.com/xxcode66-source/PaySentry" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">GitHub — xxcode66-source/PaySentry</a> — contracts, app, SDK, MCP server.</li>
                <li><a href={EXPLORER} target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">Block explorer (testnet)</a> — contracts, transactions, events.</li>
                <li><a href="https://faucet.qday.info/en" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">Testnet faucet</a> — tQDAY gas + tUSD8 for trying the demo.</li>
                <li><a href="https://wiki.qday.info" target="_blank" rel="noreferrer" className="text-neon-caramel hover:underline">QDay docs</a></li>
              </ul>
            </Section>
          </div>
        </main>
        <Footer />
      </div>
    </div>
  );
}
