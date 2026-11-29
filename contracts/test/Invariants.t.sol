// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "forge-std/Test.sol";
import {PayeeRegistry} from "../src/PayeeRegistry.sol";
import {PaymentGuard} from "../src/PaymentGuard.sol";
import {IERC20} from "../src/token/IERC20.sol";

/// @dev Minimal 6-decimal mock mimicking the tUSD8 stablecoin (same behavior as the
/// mock in PaySentry.t.sol, kept local so this file is self-contained).
contract MockUSD is IERC20 {
    string public constant name = "Mock USD8";
    string public constant symbol = "mUSD8";
    uint8 public constant decimals = 6;

    uint256 public totalSupply;
    mapping(address => uint256) public balanceOf;
    mapping(address => mapping(address => uint256)) public allowance;

    function mint(address to, uint256 amount) external {
        totalSupply += amount;
        balanceOf[to] += amount;
        emit Transfer(address(0), to, amount);
    }

    function transfer(address to, uint256 amount) external returns (bool) {
        balanceOf[msg.sender] -= amount;
        balanceOf[to] += amount;
        emit Transfer(msg.sender, to, amount);
        return true;
    }

    function approve(address spender, uint256 amount) external returns (bool) {
        allowance[msg.sender][spender] = amount;
        emit Approval(msg.sender, spender, amount);
        return true;
    }

    function transferFrom(address from, address to, uint256 amount) external returns (bool) {
        uint256 a = allowance[from][msg.sender];
        require(a >= amount, "insufficient allowance");
        if (a != type(uint256).max) allowance[from][msg.sender] = a - amount;
        balanceOf[from] -= amount;
        balanceOf[to] += amount;
        emit Transfer(from, to, amount);
        return true;
    }
}

/// @dev Off-chain mirror of the registry's normalization + the shared name dictionary.
/// Kept in a library so the handler and the invariant assertions share one source of
/// truth for "what the contract should consider equal".
library InvariantHelpers {
    /// @dev Exact mirror of PayeeRegistry._normalize: lowercase, strip everything
    /// except [a-z0-9] and single spaces, trim leading/trailing space.
    function normalize(string memory s) internal pure returns (bytes memory outB) {
        bytes memory b = bytes(s);
        outB = new bytes(b.length);
        uint256 outLen;
        bool lastWasSpace = true; // also trims leading whitespace
        for (uint256 i = 0; i < b.length; i++) {
            uint8 c = uint8(b[i]);
            if (c >= 65 && c <= 90) c += 32; // A-Z -> a-z
            bool keep = (c >= 97 && c <= 122) || (c >= 48 && c <= 57); // a-z 0-9
            if (keep) {
                outB[outLen++] = bytes1(c);
                lastWasSpace = false;
            } else if (c == 32 && !lastWasSpace) {
                outB[outLen++] = 0x20; // collapse runs of whitespace to single space
                lastWasSpace = true;
            }
            // everything else (punctuation, control, non-ASCII) is dropped
        }
        if (outLen > 0 && outB[outLen - 1] == 0x20) outLen--; // trim trailing space
        assembly {
            mstore(outB, outLen)
        }
    }

    function normalizedEq(string memory a, string memory b) internal pure returns (bool) {
        return keccak256(normalize(a)) == keccak256(normalize(b));
    }

    function dictLen() internal pure returns (uint256) {
        return 11;
    }

    /// @dev Probe names used by the soundness invariant. Excludes index 10 (the
    /// >64-char name) because checkPayee reverts on over-long queries.
    function probeLen() internal pure returns (uint256) {
        return 10;
    }

    function dict(uint256 i) internal pure returns (string memory) {
        if (i == 0) return "Budi Santoso";
        if (i == 1) return "Warung Maju Jaya";
        if (i == 2) return "Kopi Senja";
        if (i == 3) return "Toko Berkah";
        if (i == 4) return "Ali";
        if (i == 5) return "BS Mart";
        if (i == 6) return "Budi Santosa"; // 1 typo away from #0 -> CloseMatch territory
        if (i == 7) return "Exactname Twelve";
        if (i == 8) return "A";
        if (i == 9) return "ZZZ Unknown Merchant";
        // 10: longer than the 64-char normalized cap -> register/attest must revert
        return "A Very Long Merchant Name That Exceeds The Sixty Four Character Limit 12";
    }
}

/// @notice Stateful handler for the invariant fuzzer: drives the registry + guard
/// through random sequences of realistic actions (register / attest / revoke /
/// createSession / agentPay / executeGuarded / revokeSession / increaseCap / warp)
/// while mirroring the expected state off-chain (ghost state) so the invariants
/// can check the contracts against an independent model.
/// All calls are wrapped in try/catch: a revert is a legal outcome (e.g. duplicate
/// attestation, over-cap payment) and must not abort the sequence.
contract PaySentryHandler is Test {
    PayeeRegistry public registry;
    PaymentGuard public guard;
    MockUSD public usd;

    address public owner;
    address public verifier2;
    address public payer;
    address public agent;
    address[] public payeeActors;

    uint256 public totalMinted;

    // ---- ghost state (off-chain mirror of what the contracts should hold) ----
    address[] internal _tracked;
    mapping(address => bool) internal _isTracked;
    mapping(address => string) public displayNameOf;
    mapping(address => bool) public isRegistered;
    mapping(address => string[]) internal _activeAttested;
    mapping(address => string[]) internal _revoked;
    uint256[] internal _sessionIds;
    mapping(uint256 => uint256) public maxSinglePayOf;

    // agentPay mismatch attempts (see invariant_agentAlwaysEnforced)
    uint256 public mismatchAttempts;
    uint256 public mismatchBlockedByGuard;

    constructor() {
        owner = makeAddr("inv-owner");
        verifier2 = makeAddr("inv-verifier2");
        payer = makeAddr("inv-payer");
        agent = makeAddr("inv-agent");
        payeeActors.push(makeAddr("inv-payee-1"));
        payeeActors.push(makeAddr("inv-payee-2"));
        payeeActors.push(makeAddr("inv-payee-3"));
        payeeActors.push(makeAddr("inv-payee-4"));
        payeeActors.push(makeAddr("inv-payee-5"));

        // Track ALL payee actors up front: payments (e.g. Warn-mode guarded pays)
        // can send tokens to a payee that never registered, so the tracked set
        // must cover every possible recipient for the conservation invariant.
        for (uint256 i = 0; i < payeeActors.length; i++) {
            _trackPayee(payeeActors[i]);
        }

        vm.label(owner, "owner/verifier");
        vm.label(verifier2, "verifier2");
        vm.label(payer, "payer");
        vm.label(agent, "agent");

        vm.prank(owner);
        registry = new PayeeRegistry();
        guard = new PaymentGuard(address(registry));
        usd = new MockUSD();

        totalMinted = 1_000_000e6;
        usd.mint(payer, totalMinted);

        vm.prank(owner);
        registry.addVerifier(verifier2);
        vm.prank(payer);
        usd.approve(address(guard), type(uint256).max);
    }

    // ---- views for the invariant contract ----

    function trackedPayees() external view returns (address[] memory) {
        return _tracked;
    }

    function activeAttestedOf(address payee) external view returns (string[] memory) {
        return _activeAttested[payee];
    }

    function revokedOf(address payee) external view returns (string[] memory) {
        return _revoked[payee];
    }

    function sessionIds() external view returns (uint256[] memory) {
        return _sessionIds;
    }

    // ---- internal helpers ----

    function _pickPayee(uint256 seed) internal view returns (address) {
        return payeeActors[seed % payeeActors.length];
    }

    function _lower(string memory s) internal pure returns (string memory) {
        bytes memory b = bytes(s);
        for (uint256 i = 0; i < b.length; i++) {
            if (b[i] >= 0x41 && b[i] <= 0x5A) b[i] = bytes1(uint8(b[i]) + 32);
        }
        return string(b);
    }

    function _upper(string memory s) internal pure returns (string memory) {
        bytes memory b = bytes(s);
        for (uint256 i = 0; i < b.length; i++) {
            if (b[i] >= 0x61 && b[i] <= 0x7A) b[i] = bytes1(uint8(b[i]) - 32);
        }
        return string(b);
    }

    /// @dev Name from the dictionary, optionally disguised (case / punctuation /
    /// whitespace) — all variants normalize to the same value, exercising the
    /// registry's normalization on every call.
    function _named(uint256 nameSeed, uint256 variantSeed) internal pure returns (string memory) {
        string memory base = InvariantHelpers.dict(nameSeed % InvariantHelpers.dictLen());
        uint256 v = variantSeed % 5;
        if (v == 0) return base;
        if (v == 1) return _lower(base);
        if (v == 2) return _upper(base);
        if (v == 3) return string.concat(base, " !!!");
        return string.concat("  ", base, "  ");
    }

    /// @dev 50% of the time pay the payee's own known name (success path), otherwise
    /// a dictionary name (usually a mismatch -> revert path).
    function _payName(address payee, uint256 seed) internal view returns (string memory) {
        uint256 pick = seed % 4;
        if (pick == 0 && isRegistered[payee]) return displayNameOf[payee];
        if (pick == 1 && _activeAttested[payee].length > 0) {
            return _activeAttested[payee][seed % _activeAttested[payee].length];
        }
        return _named(seed, seed / 7);
    }

    function _trackPayee(address payee) internal {
        if (!_isTracked[payee]) {
            _isTracked[payee] = true;
            _tracked.push(payee);
        }
    }

    function _removeAttested(address payee, string memory name) internal {
        string[] storage names = _activeAttested[payee];
        for (uint256 i = 0; i < names.length; i++) {
            if (InvariantHelpers.normalizedEq(names[i], name)) {
                names[i] = names[names.length - 1];
                names.pop();
                return;
            }
        }
    }

    function _pushRevoked(address payee, string memory name) internal {
        string[] storage names = _revoked[payee];
        for (uint256 i = 0; i < names.length; i++) {
            if (InvariantHelpers.normalizedEq(names[i], name)) return;
        }
        names.push(name);
    }

    // ---- actions (targeted by the invariant fuzzer) ----

    function register(uint256 actorSeed, uint256 nameSeed, uint256 variantSeed) external {
        address payee = _pickPayee(actorSeed);
        string memory name = _named(nameSeed, variantSeed);
        vm.prank(payee);
        try registry.registerPayee(name) {
            displayNameOf[payee] = name;
            isRegistered[payee] = true;
            _trackPayee(payee);
        } catch {}
    }

    function attest(uint256 actorSeed, uint256 payeeSeed, uint256 nameSeed, uint256 variantSeed) external {
        address attester = actorSeed % 2 == 0 ? owner : verifier2;
        address payee = _pickPayee(payeeSeed);
        string memory name = _named(nameSeed, variantSeed);
        vm.prank(attester);
        try registry.attest(payee, name) {
            _activeAttested[payee].push(name);
            _trackPayee(payee);
        } catch {}
    }

    function revoke(uint256 actorSeed, uint256 payeeSeed, uint256 nameSeed) external {
        address attester = actorSeed % 2 == 0 ? owner : verifier2;
        address payee = _pickPayee(payeeSeed);
        string memory name;
        if (_activeAttested[payee].length > 0) {
            name = _activeAttested[payee][nameSeed % _activeAttested[payee].length];
        } else {
            name = InvariantHelpers.dict(nameSeed % InvariantHelpers.dictLen());
        }
        vm.prank(attester);
        try registry.revokeAttestation(payee, name) {
            _removeAttested(payee, name);
            _pushRevoked(payee, name);
        } catch {}
    }

    function createSession(uint256 maxSeed, uint256 capSeed, uint256 durationSeed, uint256 modeSeed) external {
        if (_sessionIds.length >= 24) return; // bound iteration cost of the invariants
        uint256 maxPerTx = bound(maxSeed, 1e6, 10e6);
        uint256 capTotal = maxPerTx + bound(capSeed, 0, 40e6);
        uint64 duration = uint64(bound(durationSeed, 1 hours, 30 days));
        PaymentGuard.GuardMode mode =
            modeSeed % 2 == 0 ? PaymentGuard.GuardMode.Enforce : PaymentGuard.GuardMode.Warn;
        vm.prank(payer);
        try guard.createSession(agent, address(usd), maxPerTx, capTotal, duration, mode) returns (uint256 id) {
            _sessionIds.push(id);
            maxSinglePayOf[id] = 0;
        } catch {}
    }

    function agentPay(uint256 sessionSeed, uint256 payeeSeed, uint256 nameSeed, uint256 amountSeed) external {
        if (_sessionIds.length == 0) return;
        uint256 id = _sessionIds[sessionSeed % _sessionIds.length];
        address payee = _pickPayee(payeeSeed);
        string memory name = _payName(payee, nameSeed);
        uint256 amount = bound(amountSeed, 1, 20e6);
        vm.prank(agent);
        try guard.agentPay(id, payee, name, amount) {
            if (amount > maxSinglePayOf[id]) maxSinglePayOf[id] = amount;
        } catch {}
    }

    function executeGuarded(uint256 payeeSeed, uint256 nameSeed, uint256 amountSeed, uint256 modeSeed) external {
        address payee = _pickPayee(payeeSeed);
        string memory name = _payName(payee, nameSeed);
        uint256 amount = bound(amountSeed, 1, 10e6);
        PaymentGuard.GuardMode mode =
            modeSeed % 2 == 0 ? PaymentGuard.GuardMode.Warn : PaymentGuard.GuardMode.Enforce;
        vm.prank(payer);
        try guard.executeGuarded(address(usd), payee, name, amount, mode) {} catch {}
    }

    function revokeSession(uint256 sessionSeed) external {
        if (_sessionIds.length == 0) return;
        uint256 id = _sessionIds[sessionSeed % _sessionIds.length];
        vm.prank(payer);
        try guard.revokeSession(id) {} catch {}
    }

    function increaseCap(uint256 sessionSeed, uint256 amountSeed) external {
        if (_sessionIds.length == 0) return;
        uint256 id = _sessionIds[sessionSeed % _sessionIds.length];
        uint256 add = bound(amountSeed, 1e6, 20e6);
        vm.prank(payer);
        try guard.increaseSessionCap(id, add) {} catch {}
    }

    function warp(uint256 secondsSeed) external {
        vm.warp(block.timestamp + bound(secondsSeed, 1, 7 days));
    }

    /// @dev Attempts an agentPay that MUST be blocked by the CoP check: the name is
    /// constructed so it can never be a registered/attested name, and the amount is 1
    /// (below every maxPerTx). Only counted when the session is live and has room,
    /// so the only possible revert is BlockedByGuard — regardless of the session's
    /// stored mode (agents are always Enforce; audit finding L-2 regression cover).
    function attemptMismatch(uint256 sessionSeed, uint256 payeeSeed) external {
        if (_sessionIds.length == 0) return;
        uint256 id = _sessionIds[sessionSeed % _sessionIds.length];
        (uint256 spent, uint256 cap, bool active, uint64 expiresAt) = guard.sessionUsage(id);
        if (!active || block.timestamp > expiresAt) return;
        if (spent + 1 > cap) return;
        address payee = _pickPayee(payeeSeed);
        string memory name = string.concat("nope-", vm.toString(uint256(uint160(payee) % 10000)));
        vm.prank(agent);
        mismatchAttempts++;
        try guard.agentPay(id, payee, name, 1) {
            // must never succeed: a non-matching name must always block the agent
        } catch (bytes memory err) {
            if (err.length >= 4 && bytes4(err) == PaymentGuard.BlockedByGuard.selector) {
                mismatchBlockedByGuard++;
            }
        }
    }
}

/// @notice Invariant suite for PaySentry (PayeeRegistry + PaymentGuard).
///
/// Properties covered (checked after EVERY handler call in every fuzz run):
///  (1) checkPayee returns FullMatch ONLY for a name registered (self-claimed or
///      attested) for that address — and every known name MUST FullMatch.
///  (2) A session's spentTotal never exceeds its capTotal.
///  (3) No single agentPay ever exceeds the session's maxPerTx.
///  (4) At most 8 attested names per address; on-chain attestationCount always
///      matches the mirrored list.
///  (5) Normalized names never exceed the 64-char cap.
///  (6) A revoked attestation no longer yields Attested level or a FullMatch for
///      that name (unless the name is still known via another source).
///  (7) Agents are ALWAYS Enforce: a mismatched agentPay reverts with
///      BlockedByGuard even when the session was created in Warn mode.
///  (8) The guard never custodies funds; token balances are conserved.
///  (9) Every session is created with valid parameters; expired sessions report
///      inactive.
///
/// Deliberately NOT asserted (known audit findings, need a contract change):
///  - L-7: increaseSessionCap succeeds on a REVOKED session. The handler does
///    call increaseCap on revoked sessions, but no invariant asserts the cap is
///    frozen after revocation — asserting it would fail against current code.
///  - M-3: any verifier can revoke another verifier's attestation. The handler
///    exercises cross-verifier revoke (owner vs verifier2) and the invariants
///    only assert the resulting state is consistent, not per-verifier ownership.
contract PaySentryInvariants is Test {
    PaySentryHandler internal handler;

    function setUp() public {
        handler = new PaySentryHandler();
        targetContract(address(handler));

        bytes4[] memory selectors = new bytes4[](10);
        selectors[0] = PaySentryHandler.register.selector;
        selectors[1] = PaySentryHandler.attest.selector;
        selectors[2] = PaySentryHandler.revoke.selector;
        selectors[3] = PaySentryHandler.createSession.selector;
        selectors[4] = PaySentryHandler.agentPay.selector;
        selectors[5] = PaySentryHandler.executeGuarded.selector;
        selectors[6] = PaySentryHandler.revokeSession.selector;
        selectors[7] = PaySentryHandler.increaseCap.selector;
        selectors[8] = PaySentryHandler.warp.selector;
        selectors[9] = PaySentryHandler.attemptMismatch.selector;
        targetSelector(FuzzSelector({addr: address(handler), selectors: selectors}));
    }

    // ---- helpers ----

    function _isKnownName(address payee, string memory probe) internal view returns (bool) {
        if (handler.isRegistered(payee) && InvariantHelpers.normalizedEq(probe, handler.displayNameOf(payee))) {
            return true;
        }
        string[] memory alts = handler.activeAttestedOf(payee);
        for (uint256 i = 0; i < alts.length; i++) {
            if (InvariantHelpers.normalizedEq(probe, alts[i])) return true;
        }
        return false;
    }

    // ---- (1) FullMatch soundness ----

    /// @notice checkPayee returns FullMatch ONLY for a name registered (self-claimed
    /// or attested) for that address; unknown addresses return NotFound.
    function invariant_fullMatchSoundness() public {
        address[] memory payees = handler.trackedPayees();
        for (uint256 p = 0; p < payees.length; p++) {
            address payee = payees[p];
            for (uint256 i = 0; i < InvariantHelpers.probeLen(); i++) {
                string memory probe = InvariantHelpers.dict(i);
                (PayeeRegistry.MatchResult r,,) = handler.registry().checkPayee(payee, probe);
                assertEq(
                    r == PayeeRegistry.MatchResult.FullMatch,
                    _isKnownName(payee, probe),
                    "FullMatch iff the name is registered/attested for this payee"
                );
                if (!handler.isRegistered(payee) && handler.registry().attestationCount(payee) == 0) {
                    assertEq(
                        uint8(r),
                        uint8(PayeeRegistry.MatchResult.NotFound),
                        "payee with no identity must be NotFound"
                    );
                }
            }
        }
    }

    /// @notice Converse of (1): every registered / attested name MUST FullMatch.
    function invariant_knownNamesAlwaysFullMatch() public {
        address[] memory payees = handler.trackedPayees();
        for (uint256 p = 0; p < payees.length; p++) {
            address payee = payees[p];
            if (handler.isRegistered(payee)) {
                (PayeeRegistry.MatchResult r,,) =
                    handler.registry().checkPayee(payee, handler.displayNameOf(payee));
                assertEq(uint8(r), uint8(PayeeRegistry.MatchResult.FullMatch), "display name must FullMatch");
            }
            string[] memory alts = handler.activeAttestedOf(payee);
            for (uint256 i = 0; i < alts.length; i++) {
                (PayeeRegistry.MatchResult r,,) = handler.registry().checkPayee(payee, alts[i]);
                assertEq(uint8(r), uint8(PayeeRegistry.MatchResult.FullMatch), "attested name must FullMatch");
            }
        }
    }

    // ---- (2) Session lifetime cap ----

    /// @notice A session's lifetime spend never exceeds its lifetime cap.
    function invariant_sessionSpentNeverExceedsCap() public {
        uint256[] memory ids = handler.sessionIds();
        for (uint256 i = 0; i < ids.length; i++) {
            (uint256 spent, uint256 cap,,) = handler.guard().sessionUsage(ids[i]);
            assertLe(spent, cap, "spentTotal must stay within capTotal");
        }
    }

    // ---- (3) Per-tx limit ----

    /// @notice No single agentPay ever exceeds the session's per-tx limit.
    function invariant_singlePayNeverExceedsMaxPerTx() public {
        uint256[] memory ids = handler.sessionIds();
        for (uint256 i = 0; i < ids.length; i++) {
            (,,, uint256 maxPerTx,,,,,) = handler.guard().sessions(ids[i]);
            assertLe(handler.maxSinglePayOf(ids[i]), maxPerTx, "single agentPay must stay within maxPerTx");
        }
    }

    // ---- (4) Attested-name bound + count consistency ----

    /// @notice At most 8 attested names per address, and the on-chain
    /// attestationCount always matches the mirrored list.
    function invariant_attestedNamesBounded() public {
        address[] memory payees = handler.trackedPayees();
        for (uint256 p = 0; p < payees.length; p++) {
            address payee = payees[p];
            assertLe(handler.registry().attestedNamesOf(payee).length, 8, "max 8 attested names per address");
            assertEq(
                handler.registry().attestationCount(payee),
                handler.activeAttestedOf(payee).length,
                "attestationCount must match the attested list"
            );
        }
    }

    // ---- (5) Normalized-name length cap ----

    /// @notice Normalized names never exceed the 64-char cap.
    function invariant_normalizedNamesBounded() public {
        address[] memory payees = handler.trackedPayees();
        for (uint256 p = 0; p < payees.length; p++) {
            address payee = payees[p];
            if (handler.isRegistered(payee)) {
                assertLe(
                    InvariantHelpers.normalize(handler.displayNameOf(payee)).length,
                    64,
                    "normalized display name must fit 64 chars"
                );
            }
            string[] memory alts = handler.activeAttestedOf(payee);
            for (uint256 i = 0; i < alts.length; i++) {
                assertLe(
                    InvariantHelpers.normalize(alts[i]).length,
                    64,
                    "normalized attested name must fit 64 chars"
                );
            }
        }
    }

    // ---- (6) Revoked attestations ----

    /// @notice A revoked attestation no longer yields Attested level or a FullMatch
    /// for that name (unless the name is still known via another source).
    function invariant_revokedAttestationNotAttested() public {
        address[] memory payees = handler.trackedPayees();
        for (uint256 p = 0; p < payees.length; p++) {
            address payee = payees[p];
            (,, uint8 level, uint256 count) = handler.registry().payeeOf(payee);
            if (count > 0) {
                assertEq(level, uint8(PayeeRegistry.VerificationLevel.Attested), "count>0 implies Attested");
            } else if (handler.isRegistered(payee)) {
                assertEq(
                    level,
                    uint8(PayeeRegistry.VerificationLevel.SelfClaimed),
                    "no attestations + registered implies SelfClaimed"
                );
            } else {
                assertEq(
                    level,
                    uint8(PayeeRegistry.VerificationLevel.None),
                    "no attestations + unregistered implies None"
                );
            }
            string[] memory revoked = handler.revokedOf(payee);
            for (uint256 i = 0; i < revoked.length; i++) {
                if (_isKnownName(payee, revoked[i])) continue;
                (PayeeRegistry.MatchResult r,,) = handler.registry().checkPayee(payee, revoked[i]);
                assertTrue(r != PayeeRegistry.MatchResult.FullMatch, "revoked name must not FullMatch");
            }
        }
    }

    // ---- (7) Agents are always Enforce ----

    /// @notice Every mismatched agentPay is blocked by the guard, even when the
    /// session was created in Warn mode (audit finding L-2: the stored mode
    /// parameter is dead for agents — agentPay hardcodes Enforce).
    function invariant_agentAlwaysEnforced() public {
        assertEq(
            handler.mismatchBlockedByGuard(),
            handler.mismatchAttempts(),
            "every mismatched agentPay must be blocked by the guard"
        );
    }

    // ---- (8) No custody + conservation ----

    /// @notice The guard never custodies funds: payments move payer -> payee.
    function invariant_guardHoldsNoFunds() public {
        assertEq(handler.usd().balanceOf(address(handler.guard())), 0, "guard must never hold tokens");
    }

    /// @notice Token conservation: no mint/burn path exists in the payment flow.
    function invariant_balancesConserved() public {
        uint256 total = handler.usd().balanceOf(handler.payer()) + handler.usd().balanceOf(handler.agent())
            + handler.usd().balanceOf(address(handler.guard()));
        address[] memory payees = handler.trackedPayees();
        for (uint256 i = 0; i < payees.length; i++) {
            total += handler.usd().balanceOf(payees[i]);
        }
        assertEq(total, handler.usd().totalSupply(), "balances must sum to totalSupply");
    }

    // ---- (9) Session parameters + expiry ----

    /// @notice Every session is created with valid parameters.
    function invariant_sessionParamsValid() public {
        uint256[] memory ids = handler.sessionIds();
        assertEq(handler.guard().sessionCount(), ids.length, "sessionCount must match created sessions");
        for (uint256 i = 0; i < ids.length; i++) {
            (, address sAgent, address sToken, uint256 maxPerTx, uint256 capTotal,, uint64 expiresAt,,) =
                handler.guard().sessions(ids[i]);
            assertTrue(sAgent != address(0), "agent must be set");
            assertEq(sToken, address(handler.usd()), "session token must be the mock USD");
            assertGt(maxPerTx, 0, "maxPerTx must be positive");
            assertGe(capTotal, maxPerTx, "capTotal must cover maxPerTx");
            assertGt(expiresAt, 0, "expiry must be set");
        }
    }

    /// @notice An expired session reports inactive.
    function invariant_expiredSessionsInactive() public {
        uint256[] memory ids = handler.sessionIds();
        for (uint256 i = 0; i < ids.length; i++) {
            (,, bool active, uint64 expiresAt) = handler.guard().sessionUsage(ids[i]);
            if (block.timestamp > expiresAt) {
                assertFalse(active, "expired session must report inactive");
            }
        }
    }
}
