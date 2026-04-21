# DEEP_ANALYSIS_v3.md — WalhallaMMO
_Generated after reading all ~257 Java files, 3 CANON docs, and key YAML/config resources._
_Analysis date: 2026-04-10_

---

## 1. ESTADO REAL POR MÓDULO

### WalhallaCore
**Estado: COMPLETO — Base funcional sólida**

El módulo central está completamente implementado con todas las funciones críticas de Fase 1.

Componentes implementados:
- `PlayerProfile` — datos completos: branches, XP, WCOIN, WCRAFT, weapon affinity, skill XP, prestige, onboarding flag
- `DatabaseManager` — HikariCP pool (10 conexiones), SQLite con WAL, transacciones con rollback; tablas: `players`, `player_branches`, `weapon_affinity`, `player_skill_xp`
- `PlayerDataManager` — ConcurrentHashMap cache, async load en join, async save en quit, flush dirty cada 5 minutos
- `XPManager` — curva XP implementada: `n*100 + n²*10`, max level 50, anti-grind burst window 3s (BURST_PENALTY_FACTOR=0.0 = bloqueo total), LevelUpEvent, calculateGlobalXP
- `BranchManager` — selectBranches() solo 4 ramas, grantXP(), BranchXPGainEvent cancellable, level-up feedback (title+sound+milestone)
- `WeaponPathManager` — detección por PDC priority, fallback material, 5 tipos (SWORD/AXE/HAMMER/BOW/STAFF), TIER_THRESHOLDS=[200,750,2000,5000,10000], fireTierUpEffect con firework, grantAffinity
- `EconomyManager` — WCOIN + WCRAFT, awardWcoin() dispara quest progress via IntegrationBus
- `CombatStatsProvider` — STR/INT/END/DEX derivados de XP de ramas combat; 1000 XP = 1 stat point
- `CombatStats` record — physicalBonus(), magicBonus(), defenseMultiplier(), critChanceBonus()
- `WalhallaAPI` singleton — acceso global con lazy providers (manaProvider, pendingPayoutProvider, actionBarCoordinator)
- `IntegrationBus` — bus de eventos cross-module: fireMobKill, fireQuestProgress, fireDailyObjectiveIncrement, fireGloriaAward
- `ActionBarCoordinator` — prioridades COMBAT(100)/SPELL(80)/ZONE(50)/PROGRESS(30)/STATUS(10), tick loop 1/tick, expiry por TTL
- `WalhallaHud` (Core) — 3 BossBar permanentes (salud/mana/afinidad), actualización cada 2 ticks
- `Branch` enum — 9 ramas: 4 COMBAT (GUERRERO, MAGO, TANQUE, CAZADOR), 5 TRADE (LENYADOR, MINERO, HERRERO, PESCADOR, DON_HIERBAS)
- Integraciones opcionales: PlaceholderAPI, BetonQuest, Citizens (bootstrap auto NPC)
- `WelcomeBook` — libro de bienvenida en papel; se entrega al primer join
- `PrestigeCommand` — reset voluntario (prestige level)
- `IntegrationMetrics` — contador de eventos para debugging

Gaps identificados:
- `PlayerProfile` no tiene campo `mana` — el mana es totalmente efímero (solo en ManaManager de WalhallaSpells)
- No hay tabla SQL para `prestige_history` ni `event_log`
- `flushDirty()` en `PlayerDataManager` NO llama a `profile.markClean()` después de guardar — el dirty flag persiste aunque el save exitoso ocurrió; solo se limpia en `saveProfile()` vía `DatabaseManager`

---

### WalhallaSkills
**Estado: COMPLETO — Sistema de skills totalmente funcional**

- `SkillRegistry` — 28 skills implementadas en Java (hardcoded): 5 SWORD (2 base + 2 SLOT_4 por subrama), 5 AXE, 5 HAMMER, 5 BOW, 13+ STAFF (base + 3 subramas × 3 slots + 3 ultimates)
- `SkillEngine` — trigger con validación completa: profile check, branch check, affinity tier gate, subrama resolve, mana check, cooldown, cast time bar, execute
- `SkillDefinition` — immutable con id, slot, cooldownTicks, castTimeTicks, subrama, executor lambda
- `SkillSlot` enum — SLOT_1(Q), SLOT_2(F), SLOT_3(Sneak+Click), SLOT_4(Shift+F); minAffinityTier por slot
- `SubramaManager` — SQLite raw (single connection), permanente e irreversible por design; opciones: SWORD{DUELO,BERSERKER}, AXE{DEVASTADOR,IRACUNDO}, HAMMER{GUARDIAN,ROMPEMUROS}, BOW{FRANCOTIRADOR,TRAMPA}, STAFF{FUEGO,HIELO,RAYO}
- `SkillXPManager` — XP por cast (persistido en `player_skill_xp`), nivel skill 1-10, cada nivel reduce cooldown
- `CooldownManager` — in-memory per UUID+skillId, ticks
- Cast bar — BossBar animado durante casteo, interrumpible por movimiento/daño (via SkillEngine.interruptCast)
- Cooldown bar — BossBar solo para skills >=8s cooldown
- Mana costs hardcoded por slot: SLOT_1=10, SLOT_2=16, SLOT_3=22, SLOT_4=30

Gaps críticos:
- `staff_meteorito` usa `createExplosion(loc, 3.0f, true, false, p)` con `setOnFire=true` — puede destruir bloques del mundo (griefing risk en zonas no protegidas)
- `staff_muro_fuego` hace `l.getBlock().setType(Material.FIRE)` directamente — puede quemar estructuras permanentemente si cleanup falla
- `staff_tormenta_electrica` usa `strikeLightning()` (real, daña) vs `strikeLightningEffect()` (solo visual) — el rayo real puede matar animales/jugadores aliados
- `bow_trampa` aplica FROZEN y SLOWNESS sobre un área sin verificar si hay jugadores aliados (friendly fire en PvE)
- Subrama choices no son validadas contra branches actuales del jugador — un LENYADOR podría elegir subrama de STAFF si admin le da acceso

---

### WalhallaSpells
**Estado: COMPLETO — Sistema de hechizos y maná funcional**

- `SpellRegistry` — 17 hechizos registrados: FUEGO(4), HIELO(4), RAYO(4), ARCANO(5); todos hardcoded
- `SpellDefinition` — id, school, manaCost, cooldownTicks, minAffinityTier, scrollable flag
- `ManaManager` — implements ManaProvider; BASE_MANA=100 + (tier*25) + (INT*5); regen 5MP cada 5s; ConcurrentHashMap in-memory (no persistido)
- `SpellSchool` enum — FUEGO, HIELO, RAYO, ARCANO
- `GrimoireItem` — ítem custom con lista de hechizos del jugador (PDC-tagged)
- `GrimoireListener` — apertura del grimorio; scroll de hechizos
- `PassiveAuraManager` — auras pasivas por subrama (en desarrollo)
- `SpellScrollItem` — ítems scrolls que permiten lanzar hechizos sin tener STAFF activo (scrollable=true)
- Mana no persiste entre sesiones — CANON requiere persistencia; actualmente mana = full al login

Gaps:
- Mana no persiste (efímero) — sería una feature crítica a agregar
- `arcano_teletransporte` está marcado `scrollable=false` pero no tiene implementación real de teleport en el SpellListener (solo en registro)
- PassiveAuraManager — "en desarrollo" según código, no completamente funcional

---

### WalhallaCombat
**Estado: COMPLETO — Sistema de combate MMO implementado**

- `DamageCalculator` — pipeline completo:
  1. Affinity tier bonus (0%/5%/12%/22%/35%/50% por tier 0-5)
  2. Stat bonus (STR para físico, INT para mágico/elemental)
  3. Role multiplier (GUERRERO=1.0, TANQUE=0.95, CAZADOR=0.95, MAGO=0.85)
  4. Mago magic bonus (+15% adicional para ataques mágicos)
  5. Element bonus (+15% por elemento en arma)
  6. Combined element bonus (+30%)
  7. Status multipliers (outgoing attacker, incoming victim)
  8. Defense reduction victim: `1 - END/(END+100)`
  9. TANQUE incoming multiplier (0.80)
  10. PvP gap protection (delta>15 levels → reducción proporcional hasta 50%)
  11. Newbie protection (<10h playtime → 50% incoming damage)

- `StatusEffect` enum — 13 efectos: STAGGER, WEAKNESS, BLEED (IPS físicos), BURNING, FROZEN, CHAIN, POISON (elementales), BLAST, RADIATION, GAS, MAGNETIC, VIRAL, CORROSIVE (combinados)
- `Element` enum — FUEGO, HIELO, RAYO, VENENO con combine() matrix de 6 combinaciones
- `StatusEffectManager` — aplica, gestiona duración, stacks; outgoing/incoming multipliers
- `DamageListener` — intercepta EntityDamageByEntityEvent, detecta arma, calcula daño final, dispara WalhallaDamageEvent, XP reward, WCOIN reward, IntegrationBus events
- `CombatService` — applySkillDamage() y applyMobDamage() centralizados
- `ComboTracker` — rastrea combos sucesivos de golpes, multiplicador progresivo
- `MobContributionTracker` — per-mob damage por jugador (para distribución de rewards al boss)
- `WeaponDamageProfile` — IPS damage type por weapon key (SWORD=PIERCING, AXE=SLASHING, HAMMER=BLUDGEONING, STAFF=MAGIC)
- `FloatingDamageNumber` — armorstand entity para mostrar daño flotante
- `HitstopManager` — pausa breve de movimiento al golpear (feel de impacto)
- `UntrackedWeaponPolicy` — configurable: IGNORE o VANILLA para items no registrados

Gaps:
- `DamageType` enum existe (BLUDGEONING, PIERCING, SLASHING, MAGIC) pero el pipeline de DamageCalculator no diferencia bonus por tipo IPS — solo diferencia "isMagicHit" o no; los tipos IPS son puramente para StatusEffect triggers
- VENENO element no tiene subrama en STAFF — solo FUEGO/HIELO/RAYO tienen subramas en SkillRegistry
- Combo bonus no está integrado en DamageCalculator — es tracking separado sin efecto real en daño

---

### WalhallaWeapons
**Estado: COMPLETO — 25 armas con sistema de tiers**

- 5 tiers × 5 weapon types = 25 armas hardcodeadas en WeaponRegistry
- Tiers: COMMON(×1.0), UNCOMMON(×1.1), RARE(×1.2), EPIC(×1.4), LEGENDARY(×1.6)
- WeaponItem — PDC factory: `walhalla:weapon_key`, `plugin:weapon_id`, `plugin:weapon_damage_mod`, `plugin:weapon_speed_mod`; Attribute.ATTACK_DAMAGE modifier
- HAMMER usa Material.MACE (Paper 1.21 specific)
- STAFF usa Material.BLAZE_ROD
- WeaponDropTable — 4% base chance, peso por EntityType; LEGENDARY no está en tabla de drops (solo de bosses)

Gaps:
- No hay sistema de crafting para weapons — solo drops o admin give
- Weapon durability no integrada con el sistema de reparación (DailyObjectiveType.REPAIR existe pero no hay forge/repair NPC real)

---

### WalhallaWeaponMods
**Estado: COMPLETO — 17 mods implementados**

- `ModRegistry` — 17 mods en 4 tipos: DAMAGE(5), SPEED(3), PROC(7), SPECIAL(5); hardcoded
- `ModManager` — PDC instance UUID per weapon, MAX_MODS limit, apply() con slot check
- `ModEffectListener` — on-hit: lifesteal, ignite, freeze, stun, weaken, mana_drain, storm_call; on-kill: storm_call AoE
- SPELL_AMP mod escribe `walhalla:spell_amp` en PDC — shared key con WalhallaSpells
- `ModDatabase` — SQLite raw JDBC, no HikariCP

Gaps:
- ATK_SPEED mods aplican Attribute modifier directamente — pueden acumularse con vanilla attributes causando over-stacking
- `execute` SPECIAL mod: "+50% dmg below 20% HP" — no integrado con DamageCalculator; es un check ad-hoc en el listener

---

### WalhallaMarket
**Estado: COMPLETO — Mercado player-to-player funcional**

- `MarketManager` — sell/buy/cancel como CompletableFuture async; `dbLock` synchronized Object
- `MarketDatabase` — HikariCP pool, tablas: `market_listings`, `pending_payouts`
- Listing fee configurable, sale tax configurable (reducible por guild territory bonus)
- Guild integration: resolveSellerSaleTaxPercent() consulta `TerritoryManager.getMarketTaxReductionBps()`
- Pending payouts: si seller está offline, pago queda en `pending_payouts` y se cobra al próximo login
- Expiración de listings: TTL configurable (default 7 días)
- Max listings por jugador: 20 (configurable)
- `PlayerDataManager.loadAsync()` llama `PendingPayoutProvider.claimPendingPayouts()` al login

Gaps:
- `sell()` retira el item del inventario DESPUÉS de la DB write — si falla la limpieza del inventario (async race), jugador pierde item sin listing
- `buy()` hace withdrawWcoin() en main thread antes de confirmar DB delete — si el DB delete falla, jugador pierde WCOIN sin recibir item
- No hay lock per-listing para prevenir double-buy concurrent (aunque `synchronized(dbLock)` protege el DB object en la misma JVM)
- MarketGuiListener usa inventario custom (sin Triumph GUI) — puede conflictuar con otros listeners

---

### WalhallaGuilds
**Estado: FUNCIONAL — Implementación básica operativa, roles incompletos vs CANON**

- `Guild` model — nombre, tag, nivel, WCOIN, members con roles
- `GuildRole` — solo 3 roles: LEADER, OFFICER, MEMBER; **CANON especifica 6**: Fundador, Líder, Estratega, Capitán, Miembro, Recluta
- `GuildTerritory` — Prime Time (ventana 1h configurable), bonuses: xpBonus(10%), wcoinBonus(5%), marketTaxReductionBps(100)
- `GuildDatabase` — raw JDBC single connection, WAL, no HikariCP; tablas: `guilds`, `guild_members`, `guild_territories`; saveGuild() = DELETE+INSERT batch total (no diff)
- `GuildListener` — PvP protection entre guildmates; guild chat con `/gc`; usa `AsyncPlayerChatEvent` deprecated en Paper
- `GuildCommand` — suite completa: create/invite/accept/deny/kick/leave/disband/deposit/withdraw/promote/transfer/info/list/territory
- Pending invites en `HashMap` (no thread-safe); sin timer de expiración
- `TerritoryManager` — gestión de territorios, Prime Time schedule

Gaps:
- Solo 3 roles vs 6 del CANON
- Pending invites nunca expiran — memory leak potencial con muchos invites abandonados
- GuildDatabase single connection — bottleneck bajo concurrencia
- `AsyncPlayerChatEvent` deprecated — Paper recomienda `AsyncChatEvent` de Adventure

---

### WalhallaEvents
**Estado: COMPLETO — Gloria, Daily Objectives, World Bosses funcionales**

**Gloria:**
- `GloriaManager` — ConcurrentMap cache + async DB; award()/getGloria()/refreshWalhallaStatus()/seasonalReset()
- Gloria sources: KILL_CONTESTED=15, KILL_DANGEROUS=30, KILL_BLACK=50, WORLD_BOSS=25, WORLD_BOSS_TOP=50, TERRITORY_DEFEND=35, OUTNUMBERED_MULT=2
- `GloriaRank` — SIN_TITULO(0), MERCENARIO(500), VETERANO(2000), CAMPEON(7500), LEYENDA(20000), WALHALLA(top-10)

**Daily Objectives:**
- `DailyObjectiveManager` — 3 slots concurrent (configurable `objectives-per-day`), streak (+20%/día cap 5x), 1 reroll/día, weekly meta reward
- Reward escala con combat level (1-50): `rewardWcoinMin + (max-min) * ratio`
- `DailyObjectiveType` — 6 tipos: KILL_MOBS(80), GATHER(20), DUNGEON(1), REPAIR(5), SELL_MARKET(1), WORLD_EVENT(1)
- **BUG**: REPAIR.wired=false — nunca se asigna automáticamente, solo via reroll manual
- `EventsDatabase` — raw JDBC single connection + `synchronized(dbLock)` object mutex; AMBAS tablas legacy `daily_objectives` y nueva `daily_objective_slots` coexisten

**World Bosses:**
- `WorldBossManager` — PDC tag `walhalla:world_boss`, custom HP via Attribute.MAX_HEALTH, damage tracking per player/guild
- Rewards: contribución mínima 5%, split proporcional de baseWcoinReward por guild
- DANGEROUS=Ravager(500HP), BLACK=Wither(800HP)
- Weekly scheduler: anuncia 10min antes del spawn via runTaskLater recursivo; admin ejecuta spawn manual
- **BUG**: `WorldBossType.DANGEROUS.enrageDmgMult=3.0` está definido pero nunca se aplica en WorldBossListener

- `MobKillRewardBalancerListener` — kill streak 7s window +3%/kill cap 1.75x; anti-farm per chunk+type 5kills/10s → 0.55x; global max 3.0x

---

### WalhallaBosses
**Estado: COMPLETO — 4 jefes con fases y 9 abilities**

- `BossRegistry` — 4 bosses hardcoded: guardian_foso(ZOMBIE/300HP), senor_tinieblas(WARDEN/600HP), alma_maldita(WITHER_SKELETON/800HP), campeon_corrupto(ELDER_GUARDIAN/1000HP)
- Cada boss tiene fases por % HP, affinity XP rewards, WCOIN, Gloria
- `BossManager` — phase transitions, ability scheduling (runTaskTimer), top-3 damage split (50/30/20%)
- 9 abilities: GROUND_SLAM, RAGE_STOMP, SONIC_BURST, DARKNESS_WAVE, WITHER_CALL, SOUL_DRAIN, DEATH_NOVA, MINING_FATIGUE, GUARDIAN_BEAM, CORRUPTION_FIELD
- `BossListener` — on death: limpia vanilla drops, integra WeaponDropTable (arma matching affinityKey)
- **BUG**: DEATH_NOVA llama `createExplosion(loc, 0, false, false, entity)` — fuerza=0 pero crea objeto de explosión; real grieving risk
- **BUG**: SOUL_DRAIN — cura al boss 15% del HP del jugador tomado

---

### WalhallaDungeons
**Estado: MUY COMPLETO — Sistema más sofisticado del proyecto**

- `DungeonType` — CONTESTED(1-4p/100W/15t), DANGEROUS(2-10p/300W/35t), BLACK(3-20p/700W/75t), CORRUPTED(4-25p/1500W/150t/weeklyBonus×2)
- `DungeonMode` — WORLD_RIFT, KEY_INSTANCE, CITY_TOWER, ADMIN_CAVE
- `DungeonSession` — tracking completo: waves, sections, boss phases, encounterMobs, returnLocations, pendingWcoin/Tokens/Items
- `DungeonManager` — lifecycle completo: startSession(), teleport, encounter spawning, handleEncounterMobDeath(), completeSession(), failSession()
- `DungeonPortalManager` — portales físicos en el mundo (materiales por tier), animación de partículas, ambient sound, proximity detection, World Rifts (aleatorios por zona), bootstrap de portales permanentes
- `DungeonBlueprintManager` — blueprints.yml, schematic files, validación de existencia
- `DungeonInstanceManager` — manejo de instancias de dungeons
- `TokenManager` — first-weekly-clear bonus (×1.5 o ×2 si weeklyBonus), rewardClear async, payoutPending
- `KeyDropManager` — elite mob detection (metadata, scoreboard tags, nombre custom), tier heuristic por EliteMobLevel metadata, drop chances: CONTESTED=5%, DANGEROUS=8%, BLACK=12%, CORRUPTED=15%
- `DungeonDatabase` — raw JDBC, tablas: `dungeon_tokens`, `weekly_clears`
- `DungeonListener` — quit/death/interact/move/blockbreak/blockplace/explode/inventoryClick(Tower Decision)/entityDeath
- CITY_TOWER mode: GUI de decisión "continuar/salir" en inventario custom
- Build lock: bloques indestructibles dentro del session radius

Gaps:
- **BUG CRÍTICO**: Constructor legacy `DungeonManager(TokenManager, PartyManager)` existe pero el constructor full ahora requiere más params — el legacy podría NPE en código viejo que aún lo use
- `DungeonDefinition` tiene 6+ constructores chained por "backward compatibility" — deuda técnica significativa
- Blueprints/schematics referenciados pero no existe sistema real de paste de schematics (requeriría WorldEdit/FAWE)
- CITY_TOWER mode — `decideTower()` implementation parcial; la GUI es básica (inventory con slots 3 y 5)

---

### WalhallaParty
**Estado: COMPLETO — Sistema de parties ephemeral**

- `Party` — MAX_SIZE=25, ephemeral (no DB), party chat per-member toggle
- `PartyManager` — in-memory, invite flow, leader, leave/disband
- `PartyMobKillListener` — 35% XP share (configurable), radio 48 bloques, solo para members con la misma branch que el killer
- XP sharing pasa por `BranchManager.grantXP()` → anti-grind se aplica también a los members
- Parties se disuelven en server restart — by design

---

### WalhallaQuests
**Estado: FUNCIONAL — Sistema YAML-driven**

- `QuestRegistry` — carga desde quests.yml (YAML); no hardcodeado en Java
- `QuestDefinition` — rewards: WCOIN, Gloria, affinityKey, affinityXp; repeatable flag, minAffinityTier
- `QuestManager` — gestión de progreso, claim, repeatable check
- `QuestDatabase` — persistencia de quest progress
- `QuestListener` — escucha QuestProgressEvent del IntegrationBus
- Types: KILL_MOBS, COMPLETE_DUNGEON, EARN_WCOIN, REACH_AFFINITY, KILL_BOSS, WORLD_EVENT, SELL_MARKET_ITEM

Gaps:
- A diferencia de Bosses/Weapons (hardcoded Java), quests son YAML — inconsistencia de arquitectura. Ventaja: configurable sin recompile
- Sin UI de quest log en WalhallaMenu (la GUI está parcialmente conectada)
- QuestObjective no tiene timer/deadline

---

### WalhallaMenu
**Estado: COMPLETO — HUD y menús funcionales**

- `WalhallaMenuPlugin` — TriumphGui.init() primero; 3 NPC shops (Blacksmith, Mage, Herbalist); comandos: /menu, /rpg, /branch, /testkit, /shop, /guide
- `MainMenuGui` — 54-slot hub Triumph, 12 botones funcionales con soft-dep resolución de otros módulos
- `CharacterSheetGui` — branch XP, economy, affinity display
- `WalhallaHud` (Menu version) — Scoreboard con stats del jugador
- `BranchSelectionGui` + `BranchSelectionListener` — selección inicial de 4 ramas
- `DailyGui`, `GloriaGui`, `GuildGui`, `PartyGui`, `SpellBookGui`, `EconomyGui` — GUIs secundarios
- `OnboardingAssistListener` — detecta primer join, inicia flujo de onboarding
- `FirstJoinBranchOnboardingListener` — branch selection flow para nuevos
- `ResourcePackStatusListener` — detecta si jugador acepta resource pack
- `ProgressionAdvisor` / `ProgressionPulseListener` — mensajes de guía contextual
- Shop system — `BlacksmithShopConfig/Service/Gui`, `MageShopConfig/Service/Gui`, `HerbalistShopConfig/Service/Gui`; stocks y precios configurables en YAML

Gaps:
- Usa Triumph GUI (dev.triumphteam.gui) como dependencia externa — no es Paper API puro
- `AsyncPlayerChatEvent` en GuildListener (llamado desde Menu) — deprecated

---

### WalhallaVisuals
**Estado: COMPLETO — Sistema de feedback visual**

- `VisualPulseService` — cola de ActionBar por jugador (ArrayDeque, max 6), dedup de mensajes consecutivos, flush 1/interval (8 ticks default)
- Routa por `ActionBarCoordinator.Priority.PROGRESS` cuando disponible
- `DailyProgressVisualListener`, `MobKillVisualListener`, `QuestProgressVisualListener` — feedback visual de progreso de objetivos

---

### WalhallaZones (no visto en Java, referenciado via reflection)
- Referenciado desde `DungeonPortalManager.resolveZoneManager()` via `getZoneManager()` reflection
- `ZoneResolver` en WalhallaEvents usa localización para determinar tipo de zona
- Parece ser un módulo separado que no fue incluido en el repo analizado o está dentro de otro módulo

---

## 2. ARQUITECTURA REAL

### Módulos y Dependencias

```
WalhallaCore (fundamento)
  └─ HikariCP + SQLite (walhalla.db)
  └─ WalhallaAPI singleton
  └─ IntegrationBus (Bukkit events cross-module)
  └─ ActionBarCoordinator

WalhallaSkills ──────── depende de: WalhallaCore, WalhallaCombat (soft-dep)
WalhallaSpells ──────── depende de: WalhallaCore
WalhallaCombat ──────── depende de: WalhallaCore
WalhallaWeapons ─────── depende de: WalhallaCore
WalhallaWeaponMods ──── depende de: WalhallaCore, WalhallaWeapons (soft-dep)
WalhallaMarket ──────── depende de: WalhallaCore, WalhallaGuilds (soft-dep)
WalhallaGuilds ──────── depende de: WalhallaCore
WalhallaEvents ──────── depende de: WalhallaCore
WalhallaBosses ──────── depende de: WalhallaCore, WalhallaWeapons (soft-dep)
WalhallaDungeons ─────── depende de: WalhallaCore, WalhallaParty (soft-dep), WalhallaZones (soft-dep via reflection)
WalhallaParty ───────── depende de: WalhallaCore
WalhallaQuests ──────── depende de: WalhallaCore
WalhallaVisuals ─────── depende de: WalhallaCore
WalhallaMenu ────────── depende de: WalhallaCore + todos los módulos (soft-dep via PluginManager lookup)
```

### Patrones Arquitectónicos Identificados

**Persistencia (3 estrategias en uso):**
1. **HikariCP + Transacciones** (WalhallaCore, WalhallaMarket): La única implementación correcta para concurrencia
2. **Raw JDBC single connection + WAL** (WalhallaGuilds, WalhallaEvents, WalhallaDungeons, WalhallaSkills SubramaManager): Funcional para carga baja; no escala
3. **In-memory efímero** (WalhallaParty, ManaManager, CooldownManager): Apropiado para estado temporal

**Cross-Module Communication:**
- IntegrationBus: eventos Bukkit (fireMobKill, fireQuestProgress, fireDailyObjectiveIncrement, fireGloriaAward)
- WalhallaAPI singleton: acceso a managers Core (branchManager, economyManager, etc.)
- PluginManager.getPlugin() lookups: detecta módulos opcionales en runtime
- Reflection: DungeonPortalManager detecta WalhallaZones vía reflection (getZoneManager())

**UI Patterns:**
- WalhallaCore, WalhallaCombat, WalhallaSkills: BossBars + ActionBar (API Paper pura)
- WalhallaMenu: Triumph GUI library (54-slot inventories)
- DungeonListener Tower Decision: raw Inventory API (sin librería)

**Threading Model:**
- Regla general: cache read/write en main thread; DB en async via runTaskAsynchronously
- Excepciones: EventsDatabase/GuildDatabase usan synchronized(lock) desde cualquier thread
- ActionBarCoordinator: ConcurrentHashMap; tick loop en main thread
- PlayerDataManager.flushDirty(): llamado async (en timer), pero lee cache (ConcurrentHashMap safe)

---

## 3. GAPS CRÍTICOS VS CANON

### BASE_CONCEPT_v1.md Gaps

| Feature CANON | Estado Real | Severidad |
|---|---|---|
| 9 ramas (4 combat + 5 trade) | Implementado ✅ | — |
| Selección permanente de 4 ramas | Implementado ✅ | — |
| Weapon affinity 5 tiers | Implementado ✅ | — |
| Subrama por arma (permanente) | Implementado ✅ | — |
| 4 skills por arma (Q/F/Snk+Click/Shft+F) | Implementado ✅ | — |
| WCOIN + WCRAFT currencies | Implementado ✅ | — |
| Crafting/forge system | **NO implementado** | P0 |
| Trade skills (Leñador/Minero/Herrero/Pescador/Don Hierbas) activas | **Solo ramas vacías — sin skill trees** | P0 |
| 6 roles de guild (Fundador/Líder/Estratega/Capitán/Miembro/Recluta) | Solo 3 (LEADER/OFFICER/MEMBER) | P1 |
| Guild wars / territory conquest activo | Parcial — TerritoryManager existe, sin combat trigger | P1 |
| Zonas (INTRAMUROS/SAFE/CONTESTED/DANGEROUS/BLACK) | ZoneResolver presente, WalhallaZones no analizado | P1 |
| Prestige system | PrestigeCommand implementado, lógica básica | P2 |
| Mana persistido | Mana efímero, full al login | P2 |

### CONCEPT_UPGRADE_v2.md Gaps

| Feature CANON v2 | Estado Real | Severidad |
|---|---|---|
| Daily Loop (3 objetivos/día, streak, reroll) | Completamente implementado ✅ | — |
| Gloria fame system (5 ranks + Walhalla top-10) | Completamente implementado ✅ | — |
| Dungeon system (4 tipos, keys, sessions) | Completamente implementado ✅ | — |
| World Boss (semanal, guild contribution) | Implementado ✅ — enrage bug | — |
| Party XP sharing | Implementado ✅ | — |
| NPC Shops (Blacksmith/Mage/Herbalist) | Implementado ✅ | — |
| World Rifts (portales aleatorios) | Implementado ✅ | — |
| Seasonal gloria reset | Implementado ✅ | — |
| CITY_TOWER dungeon mode | Parcial — `decideTower()` básico, GUI básica | P1 |
| Dungeon blueprint paste (Albion-like caves) | Estructura presente, paste de schematics **NO implementado** | P0 |
| Veneno element subrama para STAFF | **NO existe** — solo FUEGO/HIELO/RAYO | P1 |
| VENENO element en combat | StatusEffect.POISON existe, Element.VENENO existe, pero no hay arma con VENENO en WeaponMods | P1 |

### EXECUTION_PLAN.md Gaps

| Fase | Feature | Estado |
|---|---|---|
| Fase 1 | WalhallaCore completo | ✅ Completo |
| Fase 1 | WalhallaCombat | ✅ Completo |
| Fase 1 | WalhallaSkills | ✅ Completo |
| Fase 2 | WalhallaWeapons | ✅ Completo |
| Fase 2 | WalhallaWeaponMods | ✅ Completo |
| Fase 2 | Crafting/Forge | **NO iniciado** |
| Fase 3 | WalhallaGuilds | Parcial (roles incompletos) |
| Fase 3 | WalhallaMarket | ✅ Completo |
| Fase 3 | WalhallaEvents | ✅ Completo |
| Fase 4 | WalhallaDungeons | ✅ Completo (blueprint paste pendiente) |
| Fase 4 | Trade skill trees | **NO iniciado** |

---

## 4. DEUDA TÉCNICA REAL

### Alta Prioridad (P0 — puede causar fallos en producción)

1. **Raw JDBC single connection en WalhallaGuilds, WalhallaEvents, WalhallaDungeons, WalhallaSkills** — bajo carga media o uso concurrent de async workers, las conexiones SQLite se serializan forzosamente y pueden causar `database is locked` errors. Afecta `GuildDatabase`, `EventsDatabase`, `DungeonDatabase`, `SubramaManager`.

2. **`staff_meteorito` destruye bloques** — `createExplosion(loc, 3.0f, true, false, p)` con `setOnFire=true`. Jugadores con STAFF subrama FUEGO pueden destruir permanentemente bloques del mundo si no hay protección de worldguard/zones activa.

3. **`staff_muro_fuego` y `staff_tormenta_electrica` (strikeLightning real)** — el muro de fuego puede quemar estructuras; la tormenta usa `strikeLightning()` (no `strikeLightningEffect()`) que causa daño real y puede matar NPCs o animales.

4. **`MarketManager.buy()` TOCTOU** — retira WCOIN del comprador en main thread antes de confirmar el DB delete. En teoría, dos compras concurrentes del mismo listing pueden resultar en double-buy (aunque `synchronized(dbLock)` en la JVM ayuda, no es a prueba de balas en restart/crash).

5. **`DailyObjectiveType.REPAIR` wired=false** — El objetivo de reparación jamás se asigna automáticamente. Si un servidor activa el tipo REPAIR en configuración, los jugadores nunca lo recibirán. El código asume `wired=true` para asignación.

6. **PlayerDataManager.flushDirty() no resetea dirty flag** — `flushDirty()` llama `db.saveProfile(profile)` que sí llama `profile.markClean()` internamente. Verificado que DatabaseManager.saveProfile() llama `profile.markClean()` al final. No es bug, pero es confuso porque `flushDirty()` no lo hace explícitamente.

### Media Prioridad (P1 — degradación de experiencia)

7. **GuildCommand.pendingInvites HashMap no thread-safe** — Accedido desde main thread en comandos, pero llamadas async podrían teóricamente modificarlo (ej. desde timer). Usar ConcurrentHashMap.

8. **GuildCommand.pendingInvites sin expiración** — Un jugador puede recibir 100 invites y todos permanecen en memoria indefinidamente.

9. **EventsDatabase tablas legacy + nueva coexisten** — `daily_objectives` (legacy) y `daily_objective_slots` (nueva multi-slot) están ambas en la misma DB. Puede confundir migraciones futuras.

10. **`WorldBossType.DANGEROUS.enrageDmgMult=3.0` nunca aplicado** — El campo existe en el enum pero WorldBossListener nunca lo consulta. El boss "enrabiado" no tiene efecto mecánico.

11. **DungeonDefinition tiene 6+ constructores chained** — Backward compatibility acumulada. Código muy difícil de mantener y testear. Debería refactorizarse a builder pattern.

12. **`AsyncPlayerChatEvent` deprecated (GuildListener)** — Paper 1.21 recomienda `AsyncChatEvent`. Puede causar warnings en consola o comportamiento inesperado.

13. **Mana no persiste entre sesiones** — Al logout/login el maná se regenera a full. En un MMO, esto puede ser explotable (logout para recuperar maná instantáneamente).

14. **Subramas no validadas contra branches del jugador** — Un jugador sin MAGO podría elegir subrama STAFF si tiene acceso al comando (admin error, edge case).

### Baja Prioridad (P2 — cosmética o futuro)

15. **ComboTracker sin efecto en daño** — Tracking funciona pero el multiplicador de combo no se integra en DamageCalculator.

16. **WalhallaZones solo referenciado via reflection** — Fragilidad arquitectónica; cambios al método `getZoneManager()` romperían DungeonPortalManager silenciosamente.

17. **PassiveAuraManager "en desarrollo"** — Clase presente en WalhallaSpells pero sin funcionalidad real.

18. **Firework en tier-up de afinidad** — `WeaponPathManager.fireTierUpEffect()` spawna firework en la location del jugador. En pvp esto puede revelar posición del jugador indeseablemente.

19. **`calculateGlobalXP()` iterates all 9 branches** — Eficiente actualmente; si se agregan más ramas, seguirá siendo O(n) sobre todas las ramas aunque el jugador solo tenga 4.

---

## 5. SISTEMA DE COMBATE — ANÁLISIS DETALLADO

### Pipeline de Daño (DamageCalculator.calculate)

```
baseDamage (vanilla event)
  × (1 + AFFINITY_BONUS[tier])          // tier 0-5: 0/5/12/22/35/50%
  × (1 + statBonus)                     // STR si físico, INT si mágico/elemental
  × roleMultiplier                       // GUERRERO=1.0, TANQUE=0.95, CAZADOR=0.95, MAGO=0.85
  × (1 + MAGO_magic_bonus si aplicable) // +15% extra para MAGO en magic hits
  × (1 + ELEMENT_DMG_BONUS × nElements) // +15% por cada elemento
  × (1 + COMBINED_DMG_BONUS si hay)     // +30% si hay elemento combinado activo
  × outgoingStatusMultiplier            // WEAKNESS victim → attacker deals less, etc.
  × incomingStatusMultiplier            // VIRAL → +100% dmg taken
  × defenseMultiplier                   // 1 - END/(END+100) víctima player
  × tankIncomingMultiplier si TANQUE    // × 0.80
  × pvpGapProtection                    // delta>15 levels → hasta -50% daño
  × newbieProtection (<10h playtime)    // × 0.50
= FINAL DAMAGE
```

### IPS System (Weapon Type → Status Effect)
- BLUDGEONING (HAMMER) → STAGGER (1.5s CC, interrupts actions)
- PIERCING (SWORD) → WEAKNESS (-30% enemy damage, 6s)
- SLASHING (AXE) → BLEED (DoT ignora armadura, 4s)
- MAGIC (STAFF) → varía por subrama (BURNING, FROZEN, CHAIN, POISON)

### Elementos y Combinaciones
```
FUEGO × HIELO = BLAST (mass stagger AoE, 2s)
FUEGO × RAYO = RADIATION (enemies attack each other, 5s)
FUEGO × VENENO = GAS (AoE poison cloud, 6s)
HIELO × RAYO = MAGNETIC (-75% max shield, 4s)
HIELO × VENENO = VIRAL (+100% dmg taken, 12s)
RAYO × VENENO = CORROSIVE (permanent armor stack destroy)
```

### Status Effects Implementados (13 total)
| Efecto | CC | DoT | Duración | Notas |
|---|---|---|---|---|
| STAGGER | Sí | No | 1.5s | Interrumpe skill casting |
| WEAKNESS | No | No | 6s | -30% outgoing damage |
| BLEED | No | Sí | 4s | Ignora armor |
| BURNING | No | Sí | 6s | -10% armor bonus |
| FROZEN | Sí | No | 3s | Slow + brief CC |
| CHAIN | Sí | No | instant | Jumps to nearby enemies |
| POISON | No | Sí | 8s | Stackable |
| BLAST | Sí | No | 2s | AoE STAGGER (FUEGO+HIELO) |
| RADIATION | No | No | 5s | Friendly fire confusion |
| GAS | No | Sí | 6s | AoE poison cloud |
| MAGNETIC | No | No | 4s | -75% max shield |
| VIRAL | No | No | 12s | +100% dmg taken |
| CORROSIVE | No | No | permanent | Armor stack destroy |

### Problemas de Balance

1. **VIRAL (12s, +100% dmg)** combinado con BLEED/BURNING DoT puede one-shot en PvP — sin cooldown de aplicación
2. **CORROSIVE (permanent)** — el texto dice "permanent armor stack destroy"; sin mecanismo de cleanse definido
3. **Execute skill** (+50% dmg below 20% HP) + VIRAL + BLEED = burst instantáneo potencialmente roto
4. **Newbie protection** basada en `Statistic.PLAY_ONE_MINUTE` — un jugador AFK sus primeras 10h tiene protection pero sin haber aprendido nada; exploitable con AFK
5. **Anti-grind burst window 3s** bloquea al 100% (BURST_PENALTY_FACTOR=0.0) — en party XP sharing, el member podría bloquearse si el killer mata muy rápido

---

## 6. SISTEMA DE PROGRESIÓN — ANÁLISIS DETALLADO

### Curva XP de Ramas
```
xpToNextLevel(n) = (n+1)*100 + (n+1)²*10

Level 0→1:   110 XP   (total: 110)
Level 1→2:   240 XP   (total: 350)
Level 4→5:   750 XP   (total: 2,750)
Level 9→10:  2,000 XP (total: 11,000)
Level 24→25: 16,250 XP(total: ~109,000)
Level 49→50: 30,000 XP(total: ~444,000)
```
Total XP para maxear 1 rama: ~444,000 XP

### Weapon Affinity Tiers
| Tier | Puntos mínimos | Bonus daño | Skill desbloqueada |
|---|---|---|---|
| 0 | 0 | 0% | SLOT_1 (Q) |
| 1 | 200 | +5% | SLOT_2 (F) |
| 2 | 750 | +12% | SLOT_3 (Snk+Click) |
| 3 | 2,000 | +22% | SLOT_4 Ultimate |
| 4 | 5,000 | +35% | Tier max pasiva |
| 5 | 10,000 | +50% | — |

Hits para maxear: 10,000 hits con la misma arma (1 affinity/hit en WeaponListener)

### Skill XP (SkillXPManager)
- XP por cast; niveles 1-10 (SkillXPManager.getLevel)
- Nivel skill escala daño: `baseDmg + step * (level - 1)` donde `step ≈ base * 0.1`
- Ej. sword_estocada: `7.0 + 0.7*(level-1)` → nivel 1: 7dmg, nivel 10: 13.3dmg

### CombatStats derivadas de XP
| Stat | Fuente | Efecto | Máximo (100K XP) |
|---|---|---|---|
| STR | GUERRERO XP | +1%/pt phys damage | +100% phys |
| INT | MAGO XP | +1%/pt magic damage | +100% magic |
| END | TANQUE XP | defense: 1-END/(END+100) | ~50% reduction |
| DEX | CAZADOR XP | +0.5%/pt crit, cap 40% | 40% crit cap |

### Prestige
- `PrestigeCommand` — requiere max level (configurable), resetea XP de ramas, incrementa `prestigeLevel`
- Beneficios post-prestige: no implementados (solo contador)

### Progresión de Trade Skills
- 5 ramas trade existen en `Branch` enum: LENYADOR, MINERO, HERRERO, PESCADOR, DON_HIERBAS
- **NO HAY SKILL TREES para ramas trade** — son ramas huecas sin mechanics implementadas
- Los NPC shops (Blacksmith, Mage, Herbalist) requieren WCOIN, no progression gates
- El HERRERO no tiene sistema de crafting — es un shop, no un forge real

---

## 7. ECONOMÍA — ANÁLISIS DETALLADO

### Flujos de WCOIN (Entrada)

| Fuente | Cantidad | Módulo |
|---|---|---|
| Primer join (welcome gift) | 100 WCOIN | WalhallaCore |
| Mob kills | Variable (config) | WalhallaCombat DamageListener |
| Daily objective claim | ~200-800 WCOIN (level-scaled) | WalhallaEvents |
| Dungeon clear | 100/300/700/1500 WCOIN | WalhallaDungeons |
| World Boss (top contributor) | Variable por contribución | WalhallaEvents |
| Boss (top-3 damage) | 50/30/20% del baseWcoin del boss | WalhallaBosses |
| Market sale (con tax) | precioVenta × (1 - saleTax) | WalhallaMarket |
| Guild territory Prime Time XP bonus | Indirecta (no WCOIN directo) | WalhallaGuilds |

### Flujos de WCOIN (Salida)

| Gasto | Cantidad | Módulo |
|---|---|---|
| Market listing fee | Configurable (default 0) | WalhallaMarket |
| Market purchase | Precio del listing | WalhallaMarket |
| Daily reroll | Costo configurable | WalhallaEvents |
| NPC shops (Blacksmith/Mage/Herbalist) | Configurable por item | WalhallaMenu |
| Guild deposit | Voluntario | WalhallaGuilds |

### Problemas Económicos Identificados

1. **Mob kill XP no tiene cap diario** — la anti-grind burst window (3s) solo previene spam inmediato. Un autoclicker puede ganar WCOIN de forma eficiente matando mobs distintos o esperando 3s entre kills
2. **Market tax por defecto 0** — sin configuración explícita, toda la WCOIN del mercado circula sin sink. Inflación garantizada a largo plazo
3. **Daily rewards escalan con combat level** pero los jugadores trade-only (HERRERO/LENYADOR/etc.) no tienen combat level — el ratio sería siempre mínimo para ellos
4. **World Boss reward**: min 5% contribution threshold. En un servidor con 50 players activos, guilds pequeñas con 1-2 players pueden hacer exactamente 5% y llevarse la misma gloria que guilds de 20
5. **Dungeon tokens** como segunda moneda (no WCOIN) — pero no hay sistema visible de gasto de tokens (TokenManager tiene `spendTokens()` pero no hay shop/consumidor implementado en el código analizado)

### WCRAFT
- Segunda moneda para crafting/forge
- `EconomyManager` tiene `getWcraft/withdrawWcraft/depositWcraft/hasWcraft`
- **Sin fuentes de obtención ni consumidores implementados** — la moneda existe en código pero no tiene loop económico

---

## 8. LISTA DE ISSUES PRIORITARIOS (Top 20)

### P0 — Críticos (afectan funcionalidad en producción)

**Issue 1 — Griefing via staff_meteorito**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillRegistry.java`
- Línea: 541 — `p.getWorld().createExplosion(loc, 3.0f, true, false, p)` con `setOnFire=true`
- Impacto: Destrucción de bloques del mundo por jugadores STAFF/FUEGO

**Issue 2 — strikeLightning real en staff_tormenta_electrica**
- Archivo: `SkillRegistry.java` línea 529 — `p.getWorld().strikeLightning(t.getLocation())`
- Impacto: Daño a jugadores aliados, NPCs, animales; incendios

**Issue 3 — TOCTOU en MarketManager.buy()**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaMarket/src/main/java/walhalla/mmo/market/managers/MarketManager.java`
- Líneas: 128-194 — withdrawWcoin en main thread antes de DB delete async
- Impacto: Pérdida de WCOIN del comprador sin recibir item en caso de fallo del DB

**Issue 4 — Raw JDBC single connection GuildDatabase**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaGuilds/src/main/java/walhalla/mmo/guilds/db/GuildDatabase.java`
- Línea: 18 — `DriverManager.getConnection()`
- Impacto: `database is locked` bajo carga concurrente; posible corrupción de datos

**Issue 5 — Raw JDBC single connection EventsDatabase**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/db/EventsDatabase.java`
- Línea: toda la clase — synchronized(dbLock) pero single connection
- Impacto: Serialización forzada de todos los writes de gloria/daily; lag bajo load

**Issue 6 — Trade skills sin implementación**
- Archivos: No existen skill trees para LENYADOR/MINERO/HERRERO/PESCADOR/DON_HIERBAS
- Impacto: 5 de 9 ramas son huecas; 55% del sistema de progresión prometido en CANON no existe

**Issue 7 — DailyObjectiveType.REPAIR nunca asignado**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/daily/DailyObjectiveType.java`
- Línea: REPAIR — `wired=false`
- Impacto: Objetivo de reparación configurado en data pero jamás aparece en juego

**Issue 8 — staff_muro_fuego puede quemar estructuras permanentemente**
- Archivo: `SkillRegistry.java` línea 413 — `l.getBlock().setType(Material.FIRE)`
- Impacto: Cleanup en runTaskLater puede no ejecutarse si server reinicia; estructuras quemadas

**Issue 9 — WCRAFT sin flujo económico real**
- No hay sources de obtención ni consumidores de WCRAFT implementados
- Impacto: Segunda moneda inerte; crafting/forge system ausente

**Issue 10 — Dungeon blueprint paste no implementado**
- `DungeonBlueprintManager` carga metadata y schematic paths pero no hay sistema de paste
- Impacto: El modo Albion-like ADMIN_CAVE/instanced dungeons no puede funcionar sin WorldEdit

### P1 — Altos (degradan la experiencia)

**Issue 11 — WorldBossType.DANGEROUS enrage no aplicado**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/boss/WorldBossType.java`
- Campo `enrageDmgMult=3.0` en enum; nunca consultado en WorldBossListener
- Impacto: Boss DANGEROUS no se hace más peligroso al 15min — mechanic prometida ausente

**Issue 12 — GuildCommand.pendingInvites sin expiración + no thread-safe**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaGuilds/src/main/java/walhalla/mmo/guilds/GuildCommand.java`
- `HashMap<UUID, Integer> pendingInvites` — memory leak y thread-safety
- Impacto: Memory leak acumulativo; potencial ConcurrentModificationException

**Issue 13 — Guild roles incompletos (3 vs 6 del CANON)**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaGuilds/src/main/java/walhalla/mmo/guilds/model/GuildRole.java`
- Solo LEADER/OFFICER/MEMBER implementados
- Impacto: Estructura organizacional de guilds simplificada vs CANON

**Issue 14 — Mana no persiste entre sesiones**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSpells/src/main/java/walhalla/mmo/spells/ManaManager.java`
- currentMana en ConcurrentHashMap in-memory; no persiste
- Impacto: Logout=mana full exploit; inconsistencia con inmersión MMO

**Issue 15 — VENENO element sin subrama en STAFF ni arma que la aplique**
- Element.VENENO existe, StatusEffect.POISON existe, pero ninguna arma custom ni subrama STAFF tiene VENENO
- Impacto: 4 combinaciones de elementos con VENENO (GAS/VIRAL/CORROSIVE) son inalcanzables in-game

**Issue 16 — DailyObjectiveType tabla legacy coexiste con nueva**
- Archivo: `EventsDatabase.java` — tablas `daily_objectives` y `daily_objective_slots` coexisten
- Impacto: Posible confusión en migraciones; queries pueden leer datos obsoletos

**Issue 17 — AsyncPlayerChatEvent deprecated**
- Archivo: `GuildListener.java`, `MenuPlugin` (varios)
- Impacto: Warnings en consola; comportamiento inesperado en Paper 1.21 futuro

**Issue 18 — CITY_TOWER mode decideTower() parcial**
- Archivo: `DungeonManager.java` y `DungeonListener.java` (slots 3 y 5 hardcodeados)
- GUI de decisión muy básica; sin feedback real de waves/timer

### P2 — Medios (mejoras de calidad)

**Issue 19 — ComboTracker no integrado en DamageCalculator**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCombat/src/main/java/walhalla/mmo/combat/ComboTracker.java`
- Tracking funcional pero sin efecto en el daño final
- Impacto: Feature visible en HUD que no tiene efecto mecánico real

**Issue 20 — DungeonDefinition constructor proliferación**
- Archivo: `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/model/DungeonDefinition.java`
- 6+ constructores chained para backward compatibility
- Impacto: Código difícil de mantener; debería ser Builder pattern

---

## 9. MAPA DE ARCHIVOS CLAVE (Top 30)

Los 30 archivos más críticos del proyecto, en orden de importancia arquitectónica:

1. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/api/WalhallaAPI.java`
   — Singleton central; punto de acceso a todos los managers. Si falla, todo el servidor falla.

2. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/persistence/DatabaseManager.java`
   — HikariCP pool, schema completo, transacciones. La única DB con pool real.

3. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/api/player/PlayerProfile.java`
   — Modelo central de datos del jugador: branches, XP, WCOIN, affinity, dirty flag.

4. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/managers/PlayerDataManager.java`
   — Cache + async load/save + flush dirty. Gestión de ciclo de vida de perfiles.

5. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/managers/XPManager.java`
   — Curva XP, anti-grind burst window, LevelUpEvent. Toda la lógica de progresión.

6. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCombat/src/main/java/walhalla/mmo/combat/damage/DamageCalculator.java`
   — Pipeline de daño completo: affinity + stats + roles + elementos + status + defense + PvP protection.

7. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/integration/IntegrationBus.java`
   — Bus cross-module. Todos los módulos dependen de esto para comunicarse sin acoplamiento directo.

8. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillRegistry.java`
   — 28+ skills implementadas hardcodeadas. Toda la jugabilidad activa de combate.

9. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillEngine.java`
   — Trigger, validación, mana check, cast bar, execute, cooldown bar. Core del gameplay de skills.

10. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/managers/WeaponPathManager.java`
    — Affinity tiers, weapon detection (PDC + material), grantAffinity, tier-up effects.

11. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonManager.java`
    — Sistema más complejo del proyecto: startSession, encounter spawning, wave/section/boss tracking, completion.

12. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonPortalManager.java`
    — Portales físicos en el mundo, World Rifts, animaciones, proximity detection. ~600 líneas.

13. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/daily/DailyObjectiveManager.java`
    — Sistema daily completo: 3 slots, streak, reroll, weekly meta. Core del daily loop.

14. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/gloria/GloriaManager.java`
    — Sistema de fama: cache, award, rank detection, top-10 Walhalla, seasonal reset.

15. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaMarket/src/main/java/walhalla/mmo/market/managers/MarketManager.java`
    — Mercado player-to-player: sell/buy/cancel async, pending payouts, guild tax reduction.

16. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/api/CombatStats.java`
    — Record de stats derivadas: physicalBonus, magicBonus, defenseMultiplier, critChanceBonus.

17. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCombat/src/main/java/walhalla/mmo/combat/api/StatusEffect.java`
    — 13 status effects con IPS/elemental/combined classification.

18. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCombat/src/main/java/walhalla/mmo/combat/api/Element.java`
    — 4 elementos + combine() matrix de 6 combinaciones.

19. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSkills/src/main/java/walhalla/mmo/skills/SubramaManager.java`
    — Subrama choices permanentes: SQLite raw, cache, 5 weapon types con 2-3 subramas cada uno.

20. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/boss/WorldBossManager.java`
    — World boss spawning, damage tracking per player/guild, contribution rewards.

21. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaBosses/src/main/java/walhalla/mmo/bosses/BossManager.java`
    — 4 instanced bosses, phase transitions, ability scheduling, top-3 damage rewards.

22. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/api/ActionBarCoordinator.java`
    — Priority-based ActionBar multiplexer: evita que módulos se pisen. 5 priority levels.

23. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaGuilds/src/main/java/walhalla/mmo/guilds/GuildCommand.java`
    — Suite completa de comandos de guild con todo el flujo de management.

24. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/managers/BranchManager.java`
    — selectBranches(), grantXP() con BranchXPGainEvent, level-up feedback.

25. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaSpells/src/main/java/walhalla/mmo/spells/ManaManager.java`
    — Mana tracking: base+tier+INT, regen, consume, ManaProvider interface.

26. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaWeapons/src/main/java/walhalla/mmo/weapons/WeaponRegistry.java`
    — 25 armas hardcodeadas en 5 tiers × 5 tipos; efectiveDamage() = base × tier multiplier.

27. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaCore/src/main/java/walhalla/mmo/core/ValhallaCorePlugin.java`
    — Plugin main: init order crítico (DB→managers→API→listeners→HUD→commands).

28. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/model/DungeonSession.java`
    — Estado de sesión de dungeon: waves, sections, boss phases, pending rewards, encounter mobs.

29. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaWeaponMods/src/main/java/walhalla/mmo/weaponmods/ModRegistry.java`
    — 17 weapon mods en 4 categorías; SPECIAL mods como execute/true_strike/vampiric.

30. `C:/Users/alejandro/walhalla-mmo/walhalla-mmo-github/WalhallaMMO/WalhallaEvents/src/main/java/walhalla/mmo/events/listeners/MobKillRewardBalancerListener.java`
    — Kill streak multiplier, anti-farm per-chunk, global max reward cap. Balance de economía PvE.

---

## RESUMEN EJECUTIVO

**El proyecto tiene una base técnica sólida con ~14 de 17 módulos funcionales.** Los sistemas centrales (WalhallaCore, WalhallaCombat, WalhallaSkills, WalhallaDungeons) están bien arquitecturados y funcionan. El sistema de combate con pipeline de daño de 11 pasos, los 13 status effects, y el sistema de dungeon portals físicos demuestran un nivel de implementación MMO genuino.

**Los gaps críticos que bloquean el lanzamiento son:**
1. Las 5 ramas trade (55% del árbol de progresión) no tienen skill trees
2. El sistema de crafting/forge está ausente
3. staff_meteorito puede destruir bloques (griefing)
4. 3 DBs usan raw JDBC sin pool (corrupción bajo carga)
5. WCRAFT existe como moneda pero sin loop económico

**Tiempo estimado para resolver los P0:** 4-6 semanas con un desarrollador dedicado.
**Tiempo estimado para lanzamiento MVP completo:** 3-4 meses adicionales (trade skills + crafting + WorldEdit integration + balance testing).
