# WALHALLA MMO — AI WORKPLAN FOR SKLAN
_Generated: 2026-04-21 | Based on: CANON_AUDIT_v1.md + DEEP_ANALYSIS_v3.md + full code review_
_Source repo: https://github.com/ajsarage/walhalla-mmo_

---

## HOW TO USE THIS DOCUMENT

This document is written for an AI agent. Each task is self-contained:
- **Problem** — what is broken or missing right now
- **Files** — exact files to read first, exact files to modify
- **Acceptance criteria** — how to verify the task is done
- **Do NOT touch** — hard constraints per task

Work in priority order: P0 → P1 → P2 → P3.
Always `git pull origin master` before starting any task.
Never create branches. Push directly to master in small commits.
Read `CLAUDE.md` at repo root before writing any code — it contains threading rules, Paper API conventions, and build commands.

---

## PRIORITY MAP

| ID | Priority | System | Blocker? |
|----|----------|--------|----------|
| T01 | P0 | Skill lambdas — 35 skills with no content | YES — blocks all combat testing |
| T02 | P0 | Boss phase mechanics — phases defined, attacks not wired | YES — blocks dungeon testing |
| T03 | P1 | Dungeon Type 1 schematics — always falls to procedural cave | Soft — gameplay quality |
| T04 | P1 | Custom mob scaling in dungeons — all mobs are plain vanilla | Soft — gameplay quality |
| T05 | P1 | Token Merchant GUI — tokens accumulate with no way to spend | YES — economy loop broken |
| T06 | P1 | CANON documentation gaps — 6 systems in code with no canon | Consistency |
| T07 | P2 | Type 2 static dungeon — legacy §-strings, missing Adventure API | Code quality |
| T08 | P2 | Party dungeon consent — 30s hardcoded, no UX feedback | QoL |
| T09 | P3 | Type 4 CORRUPTED placeholder — enum exists, no manager | Cleanup |

---

## T01 — SKILL LAMBDAS (P0 — CRITICAL BLOCKER)

### Problem
`WalhallaSkills` module has `SkillRegistry` with 35 skills registered by ID.
The SkillEngine framework is complete. But every skill's actual effect (the lambda) is a stub or empty.
Result: players can select skills, XP goes up, but skills do nothing when triggered.
This blocks all real combat testing.

### Files to read first
```
WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillRegistry.java
WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillEngine.java
WalhallaSkills/src/main/java/walhalla/mmo/skills/model/Skill.java
WalhallaCore/src/main/java/walhalla/mmo/core/api/player/Branch.java
```

### What to implement
Each skill needs a lambda that fires when the skill is triggered (on player action or passive tick).

**Skill list by branch with expected behavior:**

**GUERRERO — Path ESPADA:**
- `bleed_strike` — Apply `Bleed` DoT (3 ticks × 2.5 dmg, ignores armor) on next melee hit
- `precise_thrust` — Dash 3 blocks forward + single-target PIERCING damage × 1.8
- `deep_wound` — Extend any active Bleed on target by +4 seconds
- `execute` — If target HP < 30%: next hit deals × 3 damage (60s CD)

**GUERRERO — Path HACHA:**
- `cleave` — AoE 3-block radius SLASHING damage × 1.2 to all nearby entities
- `shield_break` — Apply MAGNETIC debuff (-75% max shield) on hit (8s duration)
- `whirlwind` — 360° spin: SLASHING to all in 4-block radius

**GUERRERO — Path MARTILLO:**
- `crushing_blow` — BLUDGEONING hit + Stagger (interrupt + 1s stun)
- `ground_slam` — AoE 5-block radius BLUDGEONING + Slowness I 3s
- `armor_crack` — Reduce target armor by 20% for 8s (Weakness II equivalent)

**MAGO — Path FUEGO:**
- `fireball` — Projectile: on hit apply Burning (DoT 4s + -15% armor)
- `flame_burst` — AoE 5-block radius fire damage
- `combustion` — If target already has Burning: trigger explosion effect (Blast combo)

**MAGO — Path HIELO:**
- `ice_lance` — Projectile: on hit apply Frozen (Slowness III 4s)
- `frost_nova` — AoE 4-block radius Frozen
- `shatter` — If target is Frozen: deal 2× damage and remove Frozen

**MAGO — Path RAYO:**
- `lightning_bolt` — Projectile: on hit apply Chain (jumps to 2 nearest enemies, 60% dmg)
- `static_field` — AoE 6-block radius, chain between all targets

**TANQUE — Path GUARDIAN:**
- `shield_wall` — Absorb next 40% of incoming damage for 4s (Resistance II)
- `taunt` — Force nearby mobs to target this player for 6s
- `fortress_stance` — Passive: when below 40% HP, gain +30% damage reduction

**TANQUE — Path ROMPEMURALLAS:**
- `ram` — Charge 4 blocks forward, BLUDGEONING + knockback to first target
- `titan_grip` — Next BLUDGEONING attack ignores 35% armor
- `iron_skin` — Passive: permanently reduce incoming damage by 8%

**CAZADOR — Path FRANCOTIRADOR:**
- `power_shot` — Charge shot: hold Q 1.5s → PIERCING × 2.5 damage, 30-block range
- `marked_prey` — Apply Weakness I to target for 10s
- `lethal_aim` — Passive: 20% chance to deal critical hit with ranged attacks

**CAZADOR — Path TRAMPA:**
- `snare_trap` — Place trap at feet: first mob to walk over gets Snared (Slowness IV 6s)
- `explosive_trap` — Place trap: explodes for AoE SLASHING when triggered
- `ambush` — Next attack after being invisible or crouching deals × 2.5 damage

**LEÑADOR:**
- `lumberjack_strike` — Chop multiple logs in 3×3 area (vein-mine style)
- `wood_mastery` — Passive: +20% wood drop rate per level tier

**MINERO:**
- `deep_mine` — Vein-mine ore seams (connected same-type ore blocks, max 16)
- `ore_sense` — Passive: nearby ores within 5 blocks glow (Glowing effect via packet)

**HERRERO:**
- `master_repair` — Repair gear at 50% normal material cost
- `tempered_craft` — 20% chance to craft with +1 quality tier

**PESCADOR:**
- `lucky_catch` — Passive: 15% chance to get bonus fish item on catch
- `deep_waters` — Unlock fishing in Dangerous/Black zones for rare materials

**DON_HIERBAS:**
- `herb_mastery` — Passive: +25% herb drop quality per level
- `natural_eye` — Scanner Natural range +5 blocks per skill tier

### Implementation constraints
- Skills must use Paper API only. No NMS.
- Passive skills register as `@EventHandler` in a new `SkillEffectsListener.java`
- Active skills fire from `SkillEngine` when the player uses the bound keybind
- All damage goes through `WalhallaAPI.get().getCombat().applyDamage(...)` — do NOT call `entity.damage()` directly
- DoT effects (Bleed, Burning, Poison) must use the existing `StatusEffectManager` if it exists, otherwise create one with BukkitTask-based ticks
- Every skill that modifies player state must call `profile.markDirty()`
- Anti-grind: skills that grant XP must go through `WalhallaAPI.get().getXP().grant(...)`, not direct profile mutation

### Acceptance criteria
- Each skill fires its effect when triggered in-game
- `/walhalla skill test <player> <skillId>` (or equivalent admin command) demonstrates each skill
- No skill fires XP outside the XP manager
- No skill calls `entity.damage()` directly (grep check)
- Server starts without errors on `mvn package -DskipTests && deploy`

---

## T02 — BOSS PHASE MECHANICS CONTENT (P0 — CRITICAL BLOCKER)

### Problem
`BossManager` has full phase transition logic, ability scheduling, telegraphs, and 10 implemented abilities.
BUT: `BossRegistry` loads boss definitions from `bosses.yml` and the phase content (which abilities fire at which HP threshold) is defined by YML config — currently the default YML has placeholder definitions.
Also, `BossPhase.abilityKey()` points to hardcoded switch in `BossManager.fireAbility()` — new abilities must be added there.

### Files to read first
```
WalhallaBosses/src/main/java/walhalla/mmo/bosses/BossRegistry.java
WalhallaBosses/src/main/java/walhalla/mmo/bosses/model/BossDefinition.java
WalhallaBosses/src/main/java/walhalla/mmo/bosses/model/BossPhase.java
WalhallaBosses/src/main/java/walhalla/mmo/bosses/model/ActiveBoss.java
WalhallaBosses/src/main/java/walhalla/mmo/bosses/BossManager.java
WalhallaBosses/src/main/resources/bosses.yml
```

### What to implement

#### Part A — Complete bosses.yml with 4 dungeon bosses

Each boss maps to a `DungeonManager.defaultBossId()`:
- CONTESTED → `guardian_foso`
- DANGEROUS → `senor_tinieblas`
- BLACK → `alma_maldita`
- CORRUPTED → `campeon_corrupto`

**guardian_foso** (Contested boss — 2 phases):
```yaml
guardian_foso:
  display-name: "§6Guardian del Foso"
  entity-type: ELDER_GUARDIAN
  max-health: 120
  wcoin-reward: 150
  gloria-reward: 20
  affinity-key: "sword"
  phases:
    - hp-threshold: 0.6         # activates at 60% HP
      speed-mult: 0.15
      ability-key: "GROUND_SLAM"
      ability-cooldown-ticks: 60
      phase-message: "§c§lGuardian del Foso — FASE 2: ¡FURIA!"
    - hp-threshold: 0.25        # activates at 25% HP
      speed-mult: 0.3
      ability-key: "GUARDIAN_BEAM"
      ability-cooldown-ticks: 40
      phase-message: "§4§l¡EL GUARDIAN ESTÁ DESESPERADO!"
```

**senor_tinieblas** (Dangerous boss — 3 phases):
```yaml
senor_tinieblas:
  display-name: "§5Señor de las Tinieblas"
  entity-type: WITHER_SKELETON
  max-health: 350
  wcoin-reward: 380
  gloria-reward: 35
  affinity-key: "axe"
  phases:
    - hp-threshold: 0.7
      speed-mult: 0.1
      ability-key: "DARKNESS_WAVE"
      ability-cooldown-ticks: 80
      phase-message: "§5§lLas sombras se despiertan..."
    - hp-threshold: 0.4
      speed-mult: 0.2
      ability-key: "WITHER_CALL"
      ability-cooldown-ticks: 60
      phase-message: "§5§l¡El Señor convoca a los muertos!"
    - hp-threshold: 0.15
      speed-mult: 0.4
      ability-key: "SOUL_DRAIN"
      ability-cooldown-ticks: 45
      phase-message: "§4§l¡FASE FINAL — SOUL DRAIN ACTIVO!"
```

**alma_maldita** (Black boss — 4 phases):
```yaml
alma_maldita:
  display-name: "§4Alma Maldita"
  entity-type: WITHER
  max-health: 900
  wcoin-reward: 850
  gloria-reward: 75
  affinity-key: "hammer"
  phases:
    - hp-threshold: 0.75
      speed-mult: 0.05
      ability-key: "CORRUPTION_FIELD"
      ability-cooldown-ticks: 100
      phase-message: "§4El campo de corrupción se expande..."
    - hp-threshold: 0.5
      speed-mult: 0.15
      ability-key: "SONIC_BURST"
      ability-cooldown-ticks: 70
      phase-message: "§4§l¡EL ALMA GRITA!"
    - hp-threshold: 0.25
      speed-mult: 0.25
      ability-key: "MINING_FATIGUE"
      ability-cooldown-ticks: 50
      phase-message: "§c§lLa realidad se desgarra..."
    - hp-threshold: 0.08
      speed-mult: 0.5
      ability-key: "DEATH_NOVA"
      ability-cooldown-ticks: 30
      phase-message: "§4§l¡NOVA DE MUERTE — ÚLTIMA FASE!"
```

**campeon_corrupto** (Corrupted boss — placeholder, 2 phases):
```yaml
campeon_corrupto:
  display-name: "§dCampeón Corrupto"
  entity-type: EVOKER
  max-health: 1500
  wcoin-reward: 1500
  gloria-reward: 150
  affinity-key: "staff"
  phases:
    - hp-threshold: 0.5
      speed-mult: 0.2
      ability-key: "CORRUPTION_FIELD"
      ability-cooldown-ticks: 55
      phase-message: "§d§lEl Campeón se corrompe más..."
    - hp-threshold: 0.2
      speed-mult: 0.4
      ability-key: "DEATH_NOVA"
      ability-cooldown-ticks: 35
      phase-message: "§5§l¡FASE FINAL — TODO SE CORROMPE!"
```

#### Part B — Add 2 missing abilities to BossManager.fireAbility()

Add these cases to the existing switch in `BossManager.java`:

```java
case "RAGE_BURST" -> loc.getWorld().getNearbyPlayers(loc, 7).forEach(p -> {
    applyBossAbilityDamage(boss.entity, p, 8.0);
    p.setVelocity(p.getLocation().toVector()
        .subtract(loc.toVector()).normalize().multiply(1.5).setY(0.6));
});
case "ENRAGE" -> {
    var hpAttr = boss.entity.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
    if (hpAttr != null) hpAttr.setBaseValue(hpAttr.getBaseValue() * 1.5);
    boss.entity.getWorld().getNearbyPlayers(loc, 20).forEach(p ->
        p.sendActionBar(Component.text("§c§l⚠ ENRAGE ACTIVO")));
}
```

#### Part C — Wire enrage timer to actual damage multiplier
In `BossManager.tick()`, after checking phases, add:
- If boss has been alive > `enrageAfterSeconds` (from bosses.yml, default 900s for dungeon bosses) → fire `ENRAGE` ability once and mark enraged flag on `ActiveBoss`

Add `enraged` boolean field to `ActiveBoss`. Once enraged, ability cooldowns halve.

### Acceptance criteria
- Spawning `guardian_foso` boss shows 2 phase transitions at 60% and 25% HP
- Phase message broadcasts + lightning effect visible to nearby players
- `senor_tinieblas` transitions through 3 phases
- `alma_maldita` transitions through 4 phases including DEATH_NOVA at 8%
- All abilities have particle telegraph before firing (already implemented)
- ENRAGE fires after configured time and doubles damage output
- `mvn package -DskipTests` passes clean

---

## T03 — DUNGEON TYPE 1 SCHEMATICS (P1)

### Problem
`Type1LayoutManager` tries to load schematics from `blueprints/type1/` inside the plugin data folder.
If the files don't exist, it falls back to `generateProceduralLabyrinth()` — a flat deepslate cave with random corridors.
Currently ALL Type 1 dungeons use the procedural fallback because no schematics are bundled.

The procedural labyrinth IS functional but lacks visual identity.
This task improves it AND provides a path for real schematics.

### Files to read first
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/Type1LayoutManager.java
WalhallaDungeons/src/main/resources/config.yml
```

### What to implement

#### Part A — Improve procedural generation (immediate, no external files needed)
The current procedural cave is fully functional but visually flat.
Enhance `generateProceduralLabyrinth()`:

1. **Add 3 distinct room types** based on ThreadLocalRandom:
   - Small room (radius 2-3): deepslate brick walls, soul lantern lighting
   - Medium room (radius 4-5): add 2-4 random chests (CHEST block, admin fills via config)
   - Boss arena (radius 6-8, only 1 per dungeon): CHISELED_DEEPSLATE floor, SCULK_CATALYST center, SHROOMLIGHT accent lighting

2. **Add torch/lantern placement** along corridors every 8 blocks:
   ```java
   if (step % 8 == 0) {
       world.getBlockAt(x, floorY + 2, z).setType(Material.SOUL_LANTERN, false);
   }
   ```

3. **Add entry arch** (replace the existing `ensureEntryChamber` with a 5-block tall framed entrance using DEEPSLATE_BRICK_WALL + DEEPSLATE_BRICK_SLAB)

4. **Mark boss arena location** — after generating the farthest cell, place a `CHISELED_DEEPSLATE` beacon pattern (3×3) so the boss spawn point is visually obvious

#### Part B — Document schematic interface in config.yml

Add to `WalhallaDungeons/src/main/resources/config.yml` under `type1`:
```yaml
type1:
  layouts:
    # Schematics go in plugins/WalhallaDungeons/blueprints/type1/
    # Supported formats: .schem (WorldEdit)
    # Each layout needs: id, mode (schematic|modular), weight, schematic or folder path
    # If no schematics are found, procedural generation is used as fallback.
    # Example (uncomment when files are available):
    # - id: "cave_ruins"
    #   display-name: "Cave Ruins"
    #   mode: schematic
    #   weight: 1
    #   schematic: "blueprints/type1/cave_ruins.schem"
```

#### Part C — Auto-export README for map builders
Create `WalhallaDungeons/src/main/resources/blueprints/type1/README.txt`:
```
WALHALLA DUNGEONS — TYPE 1 SCHEMATIC BUILDER GUIDE
====================================================
Place .schem files (WorldEdit format) in this folder.
Minimum map dimensions: 20×20 blocks (surface area 400+ blocks).
Maximum map dimensions: 200×200 blocks (fits in instance grid slot).
The map will be pasted centered in a void world instance slot.
Entry point is auto-detected (best interior spawn with open area ≥18 cells).
Boss spawns at the center of the farthest open room from entry.

Biome requirements for the 8 Type 4 static maps (future):
1. Dungeon Ruins (stone + deepslate)
2. Ice Cavern (packed ice + blue ice)
3. Nether Fortress (nether brick + lava pools)
4. Jungle Temple (jungle wood + mossy stone)
5. Desert Tomb (sandstone + terracotta)
6. Crystal Cave (amethyst + calcite)
7. Dark Forest (dark oak + mycelium)
8. Lava Forge (blackstone + magma)
```

### Acceptance criteria
- Procedural cave has 3 distinct room sizes with proper lighting
- Boss arena room is visually distinct (CHISELED_DEEPSLATE + SHROOMLIGHT)
- Entry chamber has an arch (not just a bare doorway)
- config.yml documents the schematic interface clearly
- `mvn package -DskipTests` passes

---

## T04 — CUSTOM MOB SCALING IN DUNGEONS (P1)

### Problem
All dungeon mobs are plain vanilla entities (Husk, Cave Spider, Wither Skeleton, etc.).
They spawn at vanilla stats. In DANGEROUS dungeons with a Type2 `DifficultyProfile.HARD`, the multiplier is applied but the mobs look identical to world mobs and have no names.

The player cannot tell a dungeon Husk from a world Husk.

### Files to read first
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonManager.java  (look for spawnEncounterMobs)
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/Type2StaticDungeonManager.java  (ensureCyclicMobs, applyDifficultyAttributes)
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/model/DungeonType.java
WalhallaCore/src/main/java/walhalla/mmo/core/api/WalhallaAPI.java
```

### What to implement

#### Part A — Named dungeon mobs with tier prefix

Create a utility method `DungeonMobFactory.prepare(LivingEntity entity, DungeonType tier, String dungeonName)` in a new file:
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonMobFactory.java
```

This method must:
1. Set custom name with tier color + dungeon name prefix:
   ```
   CONTESTED:  §e[Foso]§7 Husk
   DANGEROUS:  §c[Tinieblas]§7 Cave Spider
   BLACK:      §4[Abismo]§7 Wither Skeleton
   CORRUPTED:  §d[Corrupto]§7 Evoker
   ```
2. Set `customNameVisible = true`
3. Apply HP scaling by tier:
   ```
   CONTESTED:  × 1.5  base HP
   DANGEROUS:  × 2.5
   BLACK:      × 4.0
   CORRUPTED:  × 6.0
   ```
4. Apply damage scaling by tier:
   ```
   CONTESTED:  × 1.2
   DANGEROUS:  × 1.8
   BLACK:      × 2.8
   CORRUPTED:  × 4.0
   ```
5. Add scoreboard tag `"walhalla_dungeon_mob"` (already checked by DungeonListener.onCreatureSpawn)
6. Give knockback resistance by tier (CONTESTED 0.2, DANGEROUS 0.4, BLACK 0.6, CORRUPTED 0.8)

Then call `DungeonMobFactory.prepare()` in:
- `DungeonManager` wherever encounter mobs are spawned
- `Type2StaticDungeonManager.ensureCyclicMobs()` after `world.spawnEntity()`

#### Part B — Boss mob visual enhancement

In `Type2StaticDungeonManager.ensureBoss()`, after spawning the boss entity:
1. Set custom name: `"§5§l[BOSS] " + label`
2. Apply additional HP × 3.0 on top of difficulty multiplier
3. Add scoreboard tag `"walhalla_dungeon_boss"` (already used in DungeonListener)
4. Give the boss `AI = true` and `PERSISTENT = true` (Bukkit already does this but be explicit)

In `BossManager.spawnBoss()` (for instanced bosses), the Spawner already handles naming — just verify it uses the Adventure API `Component` instead of legacy strings.

### Acceptance criteria
- Dungeon mobs have colored tier prefix in custom name
- DANGEROUS mobs have noticeably more HP than world mobs of the same type
- Boss entities have `§5§l[BOSS]` prefix
- No vanilla mob without a dungeon tag survives in the instance world (existing DungeonListener.onCreatureSpawn already handles this)
- `mvn package -DskipTests` passes

---

## T05 — TOKEN MERCHANT GUI (P1 — ECONOMY LOOP BLOCKER)

### Problem
`TokenManager` correctly awards tokens on dungeon clear and stores them in SQLite (`dungeon_tokens` table).
But there is NO way for the player to spend tokens. The economy loop is broken.

According to CANON (CONCEPT_UPGRADE_v2.md Section 3):
```
20 tokens  → Recipe for gear T3-T4
40 tokens  → Recipe for gear T5-T6
80 tokens  → Recipe for gear T7-T8
```

### Files to read first
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/TokenManager.java
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/db/DungeonDatabase.java
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonCommand.java  (tokens subcommand already exists)
WalhallaMenu/src/main/java/walhalla/mmo/menu/  (reference for GUI patterns)
```

### What to implement

#### Part A — TokenMerchantMenu.java

Create `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/TokenMerchantMenu.java`.

This is a Bukkit Inventory GUI (54 slots) opened when player right-clicks an NPC or uses `/dungeon merchant`.

**Layout (54-slot chest inventory):**
```
[ T3 Recipe ] [ T4 Recipe ] [  EMPTY  ] [ T5 Recipe ] [ T6 Recipe ] [  EMPTY  ] [ T7 Recipe ] [ T8 Recipe ] [  EMPTY  ]
[   20 tkn  ] [   20 tkn  ] [         ] [   40 tkn  ] [   40 tkn  ] [         ] [   80 tkn  ] [   80 tkn  ] [         ]
[           ]   ...balance display in middle row...                                                            [  CLOSE ]
```

Each recipe item:
- Material: `PAPER` with custom display name `"§eReceta: Gear T{tier}"`
- Lore: `["§7Coste: §b{cost} tokens", "§7Tus tokens: §b{balance}", "§aHaz clic para comprar"]`

On click:
1. Verify player has enough tokens: `tokenManager.getTokens(player.getUniqueId()) >= cost`
2. If yes: `tokenManager.spendTokens(player.getUniqueId(), cost)` → give `ItemStack(Material.PAPER)` with NBT `walhalla_recipe_tier={tier}`
3. If no: send `"§cNo tienes suficientes tokens. Necesitas §b{cost}§c, tienes §b{balance}§c."` and play BLOCK_NOTE_BLOCK_BASS
4. On success: play ENTITY_PLAYER_LEVELUP + send `"§aCompraste Receta T{tier}! §7(-{cost} tokens)"`

**Important:** All inventory interactions must be on the main thread. `TokenManager.getTokensAsync()` exists — use it to load balance async, then open the inventory on main thread callback.

#### Part B — Register a Token Merchant NPC location via config

Add to `WalhallaDungeons/src/main/resources/config.yml`:
```yaml
token-merchant:
  enabled: true
  world: "world"
  x: 0.5
  y: 64.0
  z: 0.5
  # Optional: if set, spawns an Armor Stand or Villager as visual NPC
  # visual-type: VILLAGER   # VILLAGER | ARMOR_STAND | none
  # name: "§6§lMercader de Mazmorras"
```

In `WalhallaDungeonsPlugin.onEnable()`, read this config and register right-click interaction on the NPC entity or on the block below the configured location (fallback).

#### Part C — Add `/dungeon merchant` command

In `DungeonCommand.java`, add case `"merchant"`:
```java
case "merchant" -> {
    tokenMerchantMenu.open(player);
}
```

#### Part D — Add `/dungeon tokens` balance display (already exists, verify it works)

The command `tokens` subcommand already exists in `DungeonCommand`. Verify it calls `tokenManager.getTokensAsync()` and displays: `"§bTus tokens de mazmorra: §f{balance}"`.

### Acceptance criteria
- `/dungeon merchant` opens a 54-slot GUI with 6 recipe items
- Balance is shown correctly based on DB data
- Clicking a recipe when balance is sufficient: spends tokens, gives recipe item, plays sound
- Clicking a recipe when balance is insufficient: error message, no tokens spent
- `/dungeon tokens` displays current balance
- Thread safety: all DB reads are async, all inventory operations are on main thread
- `mvn package -DskipTests` passes

---

## T06 — CANON DOCUMENTATION GAPS (P1)

### Problem
6 systems exist in code but are not documented in the CANON. This means future AI agents may implement them inconsistently or reverse them. These need to be documented, not changed.

### Files to create/edit
All files go in `WalhallaMMO/CANON/`. These are documentation-only changes — no Java code.

#### Gap 1 — INTRAMUROS as Zone 0
Create `CANON/CONTRACT_INTRAMUROS_ZONE_v1.txt`:
```
INTRAMUROS — Zona 0 (Ciudad Principal)
Estado: CANON CERRADO

INTRAMUROS es la zona de la ciudad principal.
- Sin PvP en ninguna circunstancia.
- Sin pérdida de inventario ni durabilidad al morir.
- Dungeons portales NO aparecen en INTRAMUROS.
- Los jugadores pueden reparar, comerciar y descansar aquí.
- ZoneType.INTRAMUROS tiene prioridad sobre cualquier otra zona.

Referencia en código: ZoneType.INTRAMUROS en WalhallaZones.
```

#### Gap 2 — Combo System
Create `CANON/CONTRACT_COMBO_SYSTEM_v1.txt`:
```
COMBO SYSTEM (ComboTracker)
Estado: CANON CERRADO

El sistema de combo funciona como sigue:
- Hits consecutivos exitosos en el mismo objetivo construyen un multiplicador.
- Multiplicador sube exponencialmente: ×1.0 → ×1.2 → ×1.5 → ×2.0 (cap).
- Un fallo (hit bloqueado por estamina/esquiva/miss) resetea el combo a 0.
- No aplica en PvP (solo PvE) para evitar snowballing.
- El combo se visualiza en el ActionBar del jugador.

Referencia en código: ComboTracker en WalhallaCombat.
```

#### Gap 3 — Level-gap PvP protection
Append to `BASE_CONCEPT_v1.md` Section 3 (Sistema de Combate):
```
### Protección de nivel en PvP (Level-gap protection)
- Si un jugador tiene 15+ niveles de ventaja sobre el objetivo: daño capeado al 50%.
- Jugadores con menos de 10 horas de juego están protegidos de burst damage (cap 30%).
- Implementado en WalhallaCombat como medida anti-bullying.
- No aplica en zonas Black — Black zone es full-risk sin protecciones.
```

#### Gap 4 — Recipe Mastery
Append to `BASE_CONCEPT_v1.md` Section 7 (Oficios):
```
### Recipe Mastery (Maestría de receta)
- Craftear la misma receta repetidamente construye "maestría" en esa receta.
- A maestría 5+: 10% bonus de output (craftear 10 → recibir 11).
- A maestría 25+: 20% bonus de output.
- A maestría 50+: 30% bonus de output (cap).
- La maestría es por receta, por jugador, y no se transfiere.
- Incentiva especialización real en pocas recetas en lugar de craftear de todo.
```

#### Gap 5 — Spell Scrolls
Create `CANON/CONTRACT_SPELL_SCROLLS_v1.txt`:
```
SPELL SCROLL ITEMS
Estado: CANON CERRADO — feature secundaria

Un Spell Scroll es un ítem consumible que lanza un hechizo al usarlo.
- Cualquier clase puede usar un scroll (no requiere tener la rama Mago).
- El scroll se consume al usarse.
- El hechizo lanzado usa los stats del scroll, no los del personaje.
- Los scrolls son crafteados por Magos con alta afinidad elemental.
- Los scrolls son más débiles que el hechizo base del Mago.
- Uso principal: combatientes sin rama Mago que quieren utility puntual.
- No dan XP de rama Mago al usuario.

Referencia en código: SpellScrollItem en WalhallaSpells.
```

#### Gap 6 — Guild Level 4
Append to `CONCEPT_UPGRADE_v2.md` Section 10 (Gremios):
```
Nivel 4 (gap documentado explícitamente):
  - Nivel 4 → 5: +5 miembros, desbloquea segundo coffre del banco (+3 cofres total).
  - Coste de nivel 4: 800 GEXP.
  - Los niveles 1→2→3→4→5→8→10 son todos válidos sin saltos.
```

### Acceptance criteria
- 3 new .txt files created in `CANON/`
- 3 existing markdown files updated with the appended sections
- All files committed and pushed to master

---

## T07 — TYPE 2 ADVENTURE API MESSAGES (P2)

### Problem
`Type2StaticDungeonManager.java` uses legacy `§a`-prefixed strings for player messages.
This violates the project's Paper API conventions (see `CLAUDE.md`: "Use net.kyori.adventure for all text").

### Files to modify
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/Type2StaticDungeonManager.java
```

### What to change

Replace every `player.sendMessage("§...")` call with Adventure `Component`:

```java
// BEFORE:
player.sendMessage("§aEntered static dungeon: §e" + state.definition.getDisplayName());
player.sendMessage("§7Mode: §f" + state.zoneMode);
player.sendMessage("§aYou left the static dungeon.");
player.sendMessage("§cThis exit portal is not linked to your current static dungeon.");

// AFTER:
player.sendMessage(Component.text("Entraste a: ")
    .color(NamedTextColor.GREEN)
    .append(Component.text(state.definition.getDisplayName()).color(NamedTextColor.YELLOW)));
player.sendMessage(Component.text("Modo: " + state.zoneMode).color(NamedTextColor.GRAY));
player.sendMessage(Component.text("Saliste de la mazmorra.").color(NamedTextColor.GREEN));
player.sendMessage(Component.text("Este portal de salida no está vinculado a tu mazmorra actual.").color(NamedTextColor.RED));
```

Also fix in `handleEntityDeath()`:
```java
// BEFORE:
killer.sendMessage("§6Static boss defeated!");

// AFTER:
killer.sendMessage(Component.text("¡Boss estático derrotado!").color(NamedTextColor.GOLD));
```

Add required imports:
```java
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
```

### Acceptance criteria
- Zero `player.sendMessage("§` occurrences in Type2StaticDungeonManager.java (grep check)
- Messages display correctly in-game with color
- `mvn package -DskipTests` passes

---

## T08 — PARTY DUNGEON CONSENT UX (P2)

### Problem
When a party leader starts a dungeon from a portal, `DungeonCommand` sends invitations to party members (30-second consent window). BUT:
1. The countdown is not visible to the invitee — they just get one message and nothing after
2. If one member ignores/misses the message, the group never enters
3. The 30s timeout is hardcoded in `DungeonCommand.PARTY_START_CONSENT_MS`

### Files to modify
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonCommand.java
```

### What to implement

#### Add a 5-second reminder + countdown

When a `PendingPartyStart` is created, schedule a repeating task (every 5 seconds for 30s):
```java
Bukkit.getScheduler().runTaskTimer(plugin, task -> {
    PendingPartyStart pending = pendingPartyStartsByLeader.get(leaderId);
    if (pending == null || pending.isExpired()) {
        task.cancel();
        return;
    }
    long remaining = (pending.expiresAtMs - System.currentTimeMillis()) / 1000;
    for (UUID memberId : pending.invitedMembers) {
        if (pending.acceptedMembers.contains(memberId)) continue;
        Player member = Bukkit.getPlayer(memberId);
        if (member == null || !member.isOnline()) continue;
        member.sendActionBar(Component.text(
            "⚠ Invitación de mazmorra pendiente — " + remaining + "s — /dungeon accept"
        ).color(NamedTextColor.GOLD));
    }
}, 0L, 100L); // every 5 seconds
```

#### Make timeout configurable
Add to `config.yml`:
```yaml
settings:
  party-consent-timeout-seconds: 30
```
Read in `WalhallaDungeonsPlugin.onEnable()` and pass to `DungeonCommand`.

#### Auto-accept for solo players
If the party has only 1 member (the leader), skip the consent flow entirely and start immediately.

### Acceptance criteria
- Solo player entering portal: dungeon starts immediately, no consent dialog
- Party leader starting: members see ActionBar countdown every 5 seconds
- After 30s with not all members accepting: leader gets message "Invitación expirada"
- `party-consent-timeout-seconds` config key works
- `mvn package -DskipTests` passes

---

## T09 — TYPE 4 CORRUPTED PLACEHOLDER CLEANUP (P3)

### Problem
`DungeonType.CORRUPTED` enum entry exists with `minPlayers=1, maxPlayers=1, weeklyBonus=false`.
The DungeonManager falls through to CORRUPTED dungeons in some code paths.
There is no `Type4CorruptedManager`. This can cause NPEs if a player somehow triggers a CORRUPTED dungeon.

### Files to modify
```
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/model/DungeonType.java
WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonManager.java
WalhallaDungeons/src/main/resources/config.yml
```

### What to implement

1. In `DungeonType.java`, add a `isActive()` method:
   ```java
   public boolean isActive() {
       return this != CORRUPTED;
   }
   ```

2. In `DungeonManager.startInstancedSession()`, add early guard:
   ```java
   if (!def.getType().isActive()) {
       player.sendMessage(Component.text("Este tipo de mazmorra aún no está disponible.").color(NamedTextColor.RED));
       return StartResult.DUNGEON_NOT_FOUND;
   }
   ```

3. In `DungeonPortalManager`, filter out CORRUPTED dungeon definitions when spawning random portals.

4. In `config.yml` under `dungeons`, comment out or remove any `dungeon_corrupted_1` default entry.

5. In `KeyDropManager.guessTier()`, change the CORRUPTED tier assignment to return BLACK instead (CORRUPTED drop keys would be useless):
   ```java
   if (eliteLevel >= 120) return DungeonType.BLACK; // was CORRUPTED
   ```

### Acceptance criteria
- Attempting to enter a CORRUPTED dungeon via command shows "aún no está disponible"
- No CORRUPTED dungeon portals spawn in the open world
- Elite mobs above level 120 drop BLACK keys, not CORRUPTED keys
- `DungeonType.CORRUPTED` enum entry stays (for future use), just inactive
- `mvn package -DskipTests` passes

---

## BUILD AND DEPLOY REFERENCE

```bash
# Build (from WalhallaMMO/)
mvn package -DskipTests -T 4

# Deploy to test server (from C:\WalhallaFreshTest\scripts\)
./rebuild.sh

# Single module rebuild
mvn package -DskipTests -pl WalhallaDungeons -am
mvn package -DskipTests -pl WalhallaSkills -am
mvn package -DskipTests -pl WalhallaBosses -am

# Check for concurrency issues after T01/T02
mvn spotbugs:check

# Logs
Get-Content -Wait C:\WalhallaFreshTest\server\logs\latest.log | Select-String "ERROR|WARN|Walhalla"
```

---

## THREADING RULES (CRITICAL — READ THIS)

From `CLAUDE.md`:
- **NEVER call Bukkit/Paper API from async thread**
- All DB reads: `runTaskAsynchronously` → callback on `runTask` (main thread)
- All entity spawning, teleporting, inventory operations: main thread only
- `HikariCP` queries always in `runTaskAsynchronously`

Violation pattern to NEVER write:
```java
// WRONG — inventory operation from async thread
plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
    long tokens = db.getTokens(uuid);
    player.openInventory(menu.build()); // CRASH
});

// CORRECT
plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
    long tokens = db.getTokens(uuid);
    plugin.getServer().getScheduler().runTask(plugin, () -> {
        player.openInventory(menu.build()); // safe
    });
});
```

---

_End of workplan. Total tasks: 9 (2 P0, 4 P1, 2 P2, 1 P3)_
_Any questions about this plan → open a GitHub issue tagged `ai-question`_
