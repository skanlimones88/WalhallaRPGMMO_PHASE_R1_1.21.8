# WALHALLA MMO - CONTRACT DUNGEONS 4 TYPES (v1)
Date: 2026-04-05
Status: ACTIVE
Source: Owner directives in collaborative implementation thread

## Scope
This contract defines canonical gameplay for the 4 dungeon types in Walhalla MMO.
Implementation must preserve this behavior even if internal architecture changes.

## Type 1: World Rift (random open-world portal)
- Spawned randomly in the world by zone risk level.
- Zone and party sizing:
  - Safe or Contested: 1-2 players.
  - Epic variants: 1-4 players.
- Must use custom portal identity (not Nether portal / End portal visuals).
- Lifecycle:
  - If no one enters, portal expires after ~20 minutes.
  - When the last player leaves the instance, the instance closes.
- Tier/risk expectation:
  - Low tiers in safe zones.
  - Mid tiers in contested/intermediate zones.
  - High/epic tiers in dangerous/black zones.

## Type 2: Key Instance (instant dungeon by key)
- Started from keys dropped by enemies and by cartographer buy/sell flow.
- Can be opened from safe zones too.
- Zone and party sizing:
  - Safe or Contested keys: 1-2 players.
  - Epic keys: 1-4 players.
- Key is consumed on valid run start unless admin test bypass is explicitly enabled.
- Must support economy loop with key acquisition, key sellback, and key sink.

## Type 3: City Tower (fixed city portal)
- Fixed city portal entry for solo or party.
- Floor/round progression with increasing difficulty each floor.
- Between rounds, players choose:
  - Continue (higher risk, higher potential reward).
  - Exit (cash out current tower stash).
- Failure condition:
  - If group dies, run fails and stash is lost.
  - Equipment durability/penalty follows configured server rules.
- Reward model:
  - WCOIN-focused progression reward per floor.
  - No extra unrelated reward inflation in this mode.

## Type 4: Admin Static Cave (Albion-inspired gallery dungeon)
- Special handcrafted instance type with strong Albion-style feeling.
- Required map model:
  - Separate instanced map space.
  - Predefined, closed gallery layout.
  - Indestructible environment for players.
- Encounter flow:
  - Enemy packs are section-based (progression by area clear), not timer-spawned.
  - Final arena with a clearly delimited boss space.
- Content requirement:
  - 8 different maps, each with a different biome identity.
  - Maps are placeable in world by admin according to region/origin.
- Boss quality requirement:
  - Visually obvious as boss (larger/more imposing silhouette).
  - Multi-phase MMO-like behavior.
  - Distinct mechanics per phase.

## Cross-Type Requirements
- Preserve menu-first player UX where possible.
- Admin must retain placement/config control for dungeon distribution.
- Visual identity must remain distinct from vanilla Nether/End portal fantasy.
- All changes must pass:
  - `mvn clean package -q`
  - startup plugin alignment validation
  - in-game smoke tests for enter/clear/fail/exit loops

## QA Acceptance Checklist
- Type 1 and Type 2 enforce party caps:
  - Safe/Contested 1-2
  - Epic 1-4
- Type 1 portal expiration and auto-close logic works.
- Type 2 key consume/buy/sell loop works.
- Type 3 continue/exit/death-loss loop works and floor scaling is visible.
- Type 4 has 8 biome-distinct maps and section-based progression.
- Type 4 final bosses are phase-based and clearly identifiable in gameplay.
