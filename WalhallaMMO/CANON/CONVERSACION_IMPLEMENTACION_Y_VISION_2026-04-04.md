# WALHALLA MMO - CONVERSACION IMPLEMENTACION Y VISION (2026-04-04)

Date: 2026-04-04
Repository: ajsarage/walhalla-mmo
Working branch: feature/dungeons-portal-4types-phase1
Audience: Team (owner + partner dev)

## 1) Goal of this document

This file explains, in one place:

- What was requested by the project owner during this full conversation.
- What was already implemented in code and build/deploy flow.
- What gameplay direction must guide future implementation.
- What remains pending for next phases.

## 2) Collaboration rules agreed in this conversation

The owner requested and confirmed this operating model:

1. Never work directly on `master`.
2. Work in `feature/*` or `fix/*` branches only.
3. Build before PR from `WalhallaMMO/` with:
   - `mvn clean package -q`
4. Validate in local test server with:
   - `WalhallaMMO/scripts/deploy-testserver.ps1`
5. Keep PRs small, per module, and describe player-visible impact.
6. Keep using PR template and CI workflow already added previously.

## 3) Product vision requested by owner (must stay aligned)

The owner vision is explicit:

- Target quality: "AAA", with strong product identity.
- Crafting/professions experience must be heavily inspired by Albion Online.
- Player navigation should be menu-driven (not command-driven for players).
- Chat commands are admin tools only; players access systems via menus/hotkeys/UI.
- NPC ecosystem must stay modular by tier and branch, so admins can distribute NPCs by city/zone.
- Existing useful external plugins should be leveraged when they accelerate delivery.
- `GlobalMarketChest` must be kept for now (cannot be removed yet).

For dungeons specifically, owner asked to preserve and evolve current systems into 4 clear content types:

1. Random world dungeons by zone risk (safe -> contested -> dangerous -> black).
2. Key-based instant dungeons (keys from enemies + cartographer economy).
3. City tower dungeon (round progression, continue/exit decision, fail penalty).
4. Admin-placed static cave/group dungeons for controlled placements.

## 4) Main work completed across the conversation

## 4.1 Repo setup, sync, build, and packaging flow

- Local repo setup and sync workflow validated.
- Maven toolchain/build path validated on this machine.
- Rebuild flow established to deliver fresh Walhalla jars quickly.
- Delivery folder strategy established for manual server upload:
  - `C:\\Users\\Windows 11\\Desktop\\WalhallaMMO_JAR_Entrega`
  - with full replacement package:
  - `C:\\Users\\Windows 11\\Desktop\\WalhallaMMO_JAR_Entrega\\PLUGINS_COMPLETO_SUBIR`

This was designed because replacing full `plugins/` is faster and safer for human ops.

## 4.2 Drift and startup reliability focus

- Team aligned to merge low-risk CI guardrails first.
- Drift checks between descriptors/config/entrypoints were used as safety gate.
- Previous "missing main class" failures were treated as packaging/state mismatch incidents.

## 4.3 Canon/context alignment

- Canon and contracts were reviewed and indexed.
- Work was aligned to avoid blind coding and preserve long-term design intent.

## 4.4 Crafting and market direction

Multiple iterations were made toward Albion-like profession structure:

- Branch-oriented crafting menus and progression structure.
- NPC market controls with tier profile support.
- Admin-level control over what each vendor offers by tier/branch.
- Goal preserved: table crafting still works when no NPC is nearby.

## 4.5 Dungeons system expansion (major current implementation)

WalhallaDungeons was expanded to support the 4-mode model:

- `WORLD_RIFT`
- `KEY_INSTANCE`
- `CITY_TOWER`
- `ADMIN_CAVE`

Key technical implementation now present:

- Portal manager for custom dungeon portals.
- Random rift spawn logic (zone-aware when WalhallaZones exists).
- Portal lifecycle and timeout handling.
- Session boundary checks and session ticks.
- Wave encounters + final boss flow.
- Tower continue/exit decision flow + GUI interaction.
- Player return location handling.
- Key usage flow (command + right-click key item).
- Runtime reload support after config updates.

## 5) Latest owner request and final adjustments done now

Owner asked:

- Admin command to place city tower location.
- Tower rounds must increase difficulty and WCOIN.
- Tower should not grant extra rewards (no tokens, no armor loot).
- Static admin dungeons should allow tier delimitation.
- Random map dungeons should use Albion-like player sizing (not generic 1-5 on all).

Implemented now:

1. Admin placement and tuning commands are active:
   - `/dungeon setportal <dungeon_id>`
   - `/dungeon settier <dungeon_id> <CONTESTED|DANGEROUS|BLACK|CORRUPTED>`
   - `/dungeon setplayers <dungeon_id> <min> <max>`

2. City tower reward model adjusted:
   - Tower stash now pays WCOIN only.
   - No tower token payout.
   - No tower boss armor payout.
   - WCOIN scales by floor and increases further on boss checkpoint.

3. Tower difficulty progression improved:
   - Per-round scaling on health, attack damage, and movement speed.
   - Boss scaling by current floor.

4. Random rift group sizing updated to Albion-like progression:
   - `rift_safe_rookie`: 1-1
   - `rift_contested_mid`: 1-2
   - `rift_danger_high`: 2-3
   - `rift_black_epic`: 3-5

5. Build and packaging completed successfully after these changes.

## 6) Files with key changes in this phase

Primary module:
- `WalhallaMMO/WalhallaDungeons`

Important touched files include:
- `src/main/java/walhalla/mmo/dungeons/DungeonManager.java`
- `src/main/java/walhalla/mmo/dungeons/DungeonCommand.java`
- `src/main/java/walhalla/mmo/dungeons/DungeonListener.java`
- `src/main/java/walhalla/mmo/dungeons/DungeonPortalManager.java`
- `src/main/java/walhalla/mmo/dungeons/TokenManager.java`
- `src/main/java/walhalla/mmo/dungeons/WalhallaDungeonsPlugin.java`
- `src/main/java/walhalla/mmo/dungeons/model/DungeonDefinition.java`
- `src/main/java/walhalla/mmo/dungeons/model/DungeonMode.java`
- `src/main/java/walhalla/mmo/dungeons/model/DungeonSession.java`
- `src/main/resources/config.yml`
- `src/main/resources/plugin.yml`
- `pom.xml`

## 7) Current operational commands for admin testing

Core dungeon admin commands:

- `/dungeon list`
- `/dungeon info <id>`
- `/dungeon setportal <id>`
- `/dungeon settier <id> <tier>`
- `/dungeon setplayers <id> <min> <max>`
- `/dungeon start <id>`
- `/dungeon continue`
- `/dungeon exit`
- `/dungeon complete`
- `/dungeon buykey <tier>`
- `/dungeon sellkeys`

Recommended immediate checks in test server:

1. Place tower:
   - `/dungeon setportal city_tower_1`
2. Run tower and verify:
   - floor-to-floor scaling feels stronger,
   - stash message shows only WCOIN,
   - continue/exit behavior is correct,
   - death inside tower triggers fail + loss of stash.
3. Verify rift sizing by joining with different party sizes.
4. Verify admin static cave tier switch:
   - `/dungeon settier cave_admin_1 BLACK`
   - `/dungeon info cave_admin_1`

## 8) Shared intent for partner dev (important)

Do not optimize only for code cleanliness; optimize for playable MMO loop quality:

- Preserve Albion-inspired profession/crafting clarity.
- Preserve admin configurability by tier/zone/NPC role.
- Keep external plugin interoperability where it saves development time.
- Keep player UX menu-first and avoid chat-command dependency for non-admin players.
- Ship in small PR slices with visible gameplay outcomes.

## 9) Next phase proposal (after this push)

High-value next slice:

1. Add startup observability logs per Walhalla module (lightweight, no gameplay changes).
2. Add stricter in-game validation checklist for dungeons (tower/rift/key/admin cave).
3. Continue profession and menu parity toward Albion-inspired full production loop.

