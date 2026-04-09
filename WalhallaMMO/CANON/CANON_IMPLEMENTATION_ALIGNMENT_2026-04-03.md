# WALHALLA MMO - CANON / IMPLEMENTATION ALIGNMENT
Date: 2026-04-03
Scope: Canon and contracts audit vs current collaborative GitHub repository state.

## 1) Canon pillars (what the game must become)

Based on `BASE_CONCEPT_v1.md`, `CONCEPT_UPGRADE_v2.md`, and active contracts:

- Identity-first MMO: player chooses 4 branches (irreversible), horizontal progression by weapon path and sub-branch.
- Combat must separate execution vs resolution, with deterministic base damage phase and post-modifier layers.
- Magic is independent from physical combat: mana gate, magic validation pipeline, spell-defined targeting.
- PvP zone ladder is core loop: Safe -> Contested -> Dangerous -> Black, with increasing risk/reward.
- Economy is forced interdependence (combat <-> professions), with repair and market sinks.
- RPG menu is a system authority hub (character, branches, weapons, professions, builds, magic, XP visibility).
- Cross-module event architecture is mandatory (kill bus, XP payload contract, side-effect listeners).

## 2) Current repo reality (GitHub + local)

Repository: `ajsarage/walhalla-mmo`
Branches detected remotely:
- `master`
- `feature/ci-drift-guard`

Critical technical findings on `master`:

- Multi-module Maven structure exists.
- Canon and contracts are rich and precise.
- Java/Kotlin source files for gameplay modules are absent (`src/main/java` empty across Walhalla modules).
- Plugin descriptors exist (`plugin.yml`, `config.yml`), but runtime entrypoints are not present in built jars.
- Build can pass (`mvn clean package -q`) because resources and shaded dependencies are packaged, but plugin runtime fails.

Observed server symptom (from real startup log):
- `InvalidPluginException: Cannot find main class ...` for multiple Walhalla modules.

## 3) Why this matters

The project currently has:
- Strong design authority (canon/contracts),
- Weak executable implementation state (missing runtime plugin code).

Result:
- We can discuss systems accurately,
- But we cannot ship gameplay without first restoring a real executable codebase.

## 4) Non-blind implementation map (contract-driven)

This sequence is designed to avoid random coding and enforce canon compliance.

### Phase A - Core executable backbone

Deliverables:
- Real plugin main classes for Core and dependent modules.
- Shared API/events package in Core.
- Player profile + branch selection pipeline (`NEW` -> `ACTIVE`) per onboarding contracts.

Acceptance checks:
- Server loads Core without `main class` errors.
- Initial branch selection enforces exactly 4 branches.
- Player state transition and persistence occur correctly.

### Phase B - Integration bus and XP contract

Deliverables:
- Canonical kill event (`WalhallaMobKillEvent`) emission from combat.
- Listener chain for zones/quests/daily/party/visuals.
- XP event payload model with strict `success` semantics.

Acceptance checks:
- Kill event emitted and consumed by listeners.
- No DB blocking on main thread.
- XP never granted on invalid/fail actions.

### Phase C - Combat + Magic separation

Deliverables:
- Physical combat pipeline (deterministic base damage + post modifiers).
- Independent magic pipeline (mana -> magic validation -> execution -> effects -> feedback).
- Minimum combat feedback contract (impact/miss/blocked + state feedback + critical differentiation).

Acceptance checks:
- Warrior attacks and spells produce distinct event types.
- Magic does not pass through physical validation path.
- Feedback behavior matches contract minimums.

### Phase D - RPG menu contract surface

Deliverables:
- RPG menu sections with correct authority boundaries.
- Read-only vs interactive behavior by state/contract.
- Onboarding UI always interactive for `PlayerState == NEW` during closed beta.

Acceptance checks:
- No architecture violations (mixed authority menus).
- Branch onboarding never blocked by technical phase flags.

### Phase E - Zone/economy loop and beta checklist

Deliverables:
- Zone resolution and reward multipliers.
- Market/repair sinks minimal loop enabled.
- Closed beta checklist pass against canonical verifier.

Acceptance checks:
- Menu/Market/Zones/Rewards smoke loop passes.
- PvP/PvE context rules and anti-grind boundaries respected.

## 5) Guardrails already useful

The CI drift guard PR (`feature/ci-drift-guard`) is valuable and low-risk:
- It prevents merges when plugin descriptors and built jars diverge at runtime entrypoint level.
- It does not implement gameplay; it protects integration quality.

## 6) Immediate next action recommended

Do not add gameplay features yet.
First restore executable plugin backbone (Phase A) in small PRs, module by module, starting with:

1. `WalhallaCore`
2. `WalhallaCombat`
3. `WalhallaMenu`
4. `WalhallaZones`

Each PR must include:
- compile check,
- startup check on test server,
- explicit player-visible impact note,
- contract references for behaviors implemented.

