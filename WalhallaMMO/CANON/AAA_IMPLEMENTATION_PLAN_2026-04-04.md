# WALHALLA MMO - AAA IMPLEMENTATION PLAN
Date: 2026-04-04
Branch: `feature/albion-crafting-aaa-phase1`

## Objective
Deliver a full Albion-inspired MMO loop in Minecraft while preserving Walhalla identity, modular architecture, and server stability.

## Global Quality Gates (all phases)
- Build gate: `mvn clean package -q` from `WalhallaMMO/` must pass.
- Drift gate: `scripts/validate-plugin-drift.ps1` must pass for critical modules.
- Test-server gate: deploy and execute smoke loop (`menu -> market -> zones -> rewards`).
- PR gate: no direct merges to `master`, branch + PR only.

## Phase Map

### Phase 1 - Albion Crafting Foundation (COMPLETED)
Deliverables:
- New crafting subsystem in `WalhallaProfessions`:
  - Stations, recipe model, config loader, vanilla recipe import.
  - `/craft` command suite and GUI flow (tree, stations, recipes, confirm).
  - Station interaction listener with vanilla-table fallback while sneaking.
- Resource drop manager for gather loops (block/fish/mob) tied to profession loop.

Acceptance:
- Players can open branch crafting tree and craft by tier.
- Crafting table/station blocks open profession menus.
- Build and drift checks pass.

### Phase 2 - Multi-Branch Shop Runtime Activation (COMPLETED)
Deliverables:
- `WalhallaMenu` runtime wiring for all declared market commands:
  - `shop`, `herrero`, `mago`, `donhierbas`, `hierbas`, `boticario`.
- Unified shop reload for blacksmith/herbalist/mage configs.

Acceptance:
- Each command opens the correct market GUI in-game.
- No command declared in `plugin.yml` remains unbound at runtime.

### Phase 3 - NPC Tier Profiles (PENDING)
Deliverables:
- Per-vendor profile system (config-driven) for shop stock by tier and category.
- Command support to open market with a profile id (for Citizens/FancyNpcs actions).
- Admin controls to create/reload/validate profiles.

Acceptance:
- Admin can place multiple NPCs of same profession with different tier windows.
- Players only see stock allowed by target NPC profile.

### Phase 4 - Full Resource Tierization (PENDING)
Deliverables:
- Deterministic tier mapping for mining, logging, herbalism, fishing, hunting.
- Zone-aware drop tables (safe/contested/dangerous/black).
- Anti-exploit controls (cooldowns, block-origin checks, burst caps).

Acceptance:
- Every profession receives valid T1..T8 progression resources.
- Drop economy remains stable under stress testing.

### Phase 5 - Complete Albion Recipe Coverage (PENDING)
Deliverables:
- Profession trees for all branches with refine + craft progression.
- Tiered recipe packs for combat gear, tools, consumables, support items.
- Validation scripts for missing/duplicated tier recipes.

Acceptance:
- Player can progress end-to-end from gather to high-tier crafting.
- No tier dead-ends in crafting progression.

### Phase 6 - Economy and Market Integration (PENDING)
Deliverables:
- Align NPC market pricing with WCOIN/WCRAFT economy sinks.
- GlobalMarketChest compatibility rules (what is sellable, taxes, caps).
- Repair, reroll, enchant sinks balanced by tier.

Acceptance:
- Player-visible economy loop remains profitable but not inflationary.
- External market plugin and Walhalla markets coexist without duplication abuse.

### Phase 7 - Combat/Progression Balance Pass (PENDING)
Deliverables:
- Balance tables for gear tiers, spell outputs, and progression curves.
- Cross-module tuning for Combat, Skills, Spells, Professions.
- PvE/PvP reward normalization by zone risk.

Acceptance:
- No branch dominates all others in practical gameplay.
- Time-to-progression and risk/reward match target design.

### Phase 8 - Content Loop Integration (PENDING)
Deliverables:
- Quests, Dungeons, Events hooks into profession outputs and rewards.
- Zone gates requiring progression milestones.
- Event rewards aligned with craft economy.

Acceptance:
- Players can loop naturally: gather -> craft -> combat -> reward -> upgrade.
- Quest/event rewards reinforce, not bypass, progression systems.

### Phase 9 - UX/Telemetry/Operations (PENDING)
Deliverables:
- Startup observability for module load status and command wiring.
- Admin diagnostics for crafting/shop/profile drift.
- Better in-game feedback for lock reasons (branch, tier, currency, inventory).

Acceptance:
- Faster incident diagnosis after deploy.
- Reduced support friction for admins and testers.

### Phase 10 - AAA Release Candidate (PENDING)
Deliverables:
- Final polish pass (menus, copy, visual consistency, onboarding).
- Regression suite and smoke checklist signed off.
- RC branch and go/no-go checklist.

Acceptance:
- Stable server restart/load cycle.
- Core gameplay loop works for new and returning players without blockers.

## Current Execution Status
- Phase 1: done
- Phase 2: done
- Next active phase: Phase 3 (NPC tier profiles)
