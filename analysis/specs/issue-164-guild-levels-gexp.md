# Spec: Issue #164 — Guild levels 1-10 + GEXP

**Issue:** [GAP-12] Guild levels 1-10 + GEXP: progresión de gremio sin implementar
**Target model:** Sonnet 4.6
**Estimated effort:** 1 long session or 2 sessions, ~500 lines
**Modules:** `WalhallaGuilds`, `WalhallaCore` (bus event), `WalhallaDungeons` (publisher), `WalhallaEvents` (publisher), `WalhallaProfessions` (publisher)
**Branch:** master (direct commits, one logical unit per commit)

---

## Why this exists

`CONCEPT_UPGRADE_v2.md §10` defines a guild progression system: levels 1-10, each level unlocks member slots and features (bank, crafting station, territory). Guild EXP (GEXP) is earned by member actions. Nothing of this exists in code — `Guild.java` has no level field, no XP field. Members joining never hit a cap, the bank is always accessible, territory conquest has no level gate, and new-member cooldowns don't exist.

---

## CANON (authoritative — do not alter)

### Level table

| Level | GEXP to reach | Max members | Unlocks |
|-------|---------------|-------------|---------|
| 1     | 0             | 5           | Foundation |
| 2     | 200           | 10          | Guild bank (3 chest slots logically) |
| 3     | 500           | 15          | Crafting station in hideout |
| 4     | 1000          | 17          | (cosmetic tier — from SKLAN_AI_WORKPLAN — cost 800 GEXP to reach not 1000; **use 1000 and flag the contradiction**) |
| 5     | 1800          | 20          | First territory conquestable |
| 6     | 2800          | 22          | |
| 7     | 4000          | 25          | |
| 8     | 5500          | 30          | Second territory conquestable |
| 9     | 7500          | 40          | |
| 10    | 10000         | 50          | Weekly guild event unlocked |

**Sources of GEXP:**
| Action | GEXP |
|--------|------|
| Member completes Dungeon Dangerous | +50 |
| Member participates in World Boss (must hit at least once) | +100 |
| Guild conquers territory | +500 |
| Member crafts gear T6+ | +20 |

**New-member cooldowns (measured from join timestamp):**
- < 3 days: cannot participate in territory wars, cannot declare war
- < 7 days: cannot access guild bank (deposit OR withdraw)

---

## Files to touch

| File | Action |
|------|--------|
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/model/Guild.java` | **MODIFY** — add `level`, `guildXp`, `joinedAtMs` map |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/model/GuildLevels.java` | **CREATE** — level table, max members lookup, xp-to-next |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/managers/GuildXPManager.java` | **CREATE** — accrue GEXP, level up, fire events |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/db/GuildDatabase.java` | **MODIFY** — add columns, adjust save/load, new member col |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/GuildManager.java` | **MODIFY** — enforce max-members based on level, enforce cooldowns on bank + war declares |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/listeners/GuildXPListener.java` | **CREATE** — listens to bus events, routes to XPManager |
| `WalhallaGuilds/src/main/java/walhalla/mmo/guilds/WalhallaGuildsPlugin.java` | **MODIFY** — wire XPManager + listener |
| `WalhallaCore/src/main/java/walhalla/mmo/core/api/events/GuildContributionEvent.java` | **CREATE** — published by dungeon / worldboss / crafting modules |
| `WalhallaCore/src/main/java/walhalla/mmo/core/integration/IntegrationBus.java` | **MODIFY** — add `fireGuildContribution(...)` |
| `WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/TokenManager.java` OR the session-clear path | **MODIFY** — on Dangerous clear, fire `fireGuildContribution(uuid, "DUNGEON_DANGEROUS_CLEAR")` per participant |
| `WalhallaEvents/src/main/java/walhalla/mmo/events/worldboss/WorldBossSession.java` (or WorldBossManager) | **MODIFY** — on boss kill, fire contribution per contributor that dealt >0 damage |
| `WalhallaProfessions/src/main/java/walhalla/mmo/professions/crafting/CraftingService.java` | **MODIFY** — on successful craft of T6+ item, fire contribution |

**NO tocar:**
- `GuildRole.java`, `GuildTerritory.java`, `TerritoryManager.java` — territory system stays as-is (only add level gate at conquest attempt site)
- Guild chat / invite / kick flows — unchanged
- `Guild.promoteToOfficer`, `transferLeadership` — untouched
- Any module outside the 5 listed above

---

## `GuildLevels.java` — authoritative table

```java
package walhalla.mmo.guilds.model;

public final class GuildLevels {
    public static final int MAX_LEVEL = 10;

    // Index = level (1..10). Level 0 is unused placeholder.
    private static final long[] XP_THRESHOLD = {
        0,      // (unused)
        0,      // L1
        200,    // L2
        500,    // L3
        1000,   // L4
        1800,   // L5
        2800,   // L6
        4000,   // L7
        5500,   // L8
        7500,   // L9
        10000   // L10
    };

    private static final int[] MAX_MEMBERS = {
        0,      // (unused)
        5, 10, 15, 17, 20, 22, 25, 30, 40, 50
    };

    private GuildLevels() {}

    public static int maxMembersFor(int level) {
        int clamped = Math.max(1, Math.min(MAX_LEVEL, level));
        return MAX_MEMBERS[clamped];
    }

    public static long xpRequiredFor(int level) {
        int clamped = Math.max(1, Math.min(MAX_LEVEL, level));
        return XP_THRESHOLD[clamped];
    }

    /** Given current total GEXP, returns the highest level whose threshold it meets. */
    public static int levelForXp(long totalXp) {
        for (int lvl = MAX_LEVEL; lvl >= 1; lvl--) {
            if (totalXp >= XP_THRESHOLD[lvl]) return lvl;
        }
        return 1;
    }

    public static boolean hasBankAccess(int level)            { return level >= 2; }
    public static boolean hasCraftingStation(int level)        { return level >= 3; }
    public static boolean canConquerFirstTerritory(int level)  { return level >= 5; }
    public static boolean canConquerSecondTerritory(int level) { return level >= 8; }
    public static boolean hasWeeklyEvent(int level)            { return level >= 10; }
}
```

**No "plus" tier, no cosmetic level 4 special — just member slot bump.** Matches the CANON §10 table verbatim; the SKLAN_AI_WORKPLAN cost 800 is ignored as a contradiction (leave a `// TODO: reconcile with SKLAN_AI_WORKPLAN §4` comment above the XP array).

---

## `Guild.java` — add fields

```java
// New fields (below existing ones)
private volatile int level = 1;
private final java.util.concurrent.atomic.AtomicLong guildXp = new java.util.concurrent.atomic.AtomicLong(0);
// member UUID -> epoch-ms join timestamp; ConcurrentHashMap for async safety
private final Map<UUID, Long> joinedAtMs = new ConcurrentHashMap<>();
```

On `addMember(UUID, GuildRole)`:
```java
public void addMember(UUID uuid, GuildRole role) {
    members.put(uuid, role);
    joinedAtMs.putIfAbsent(uuid, System.currentTimeMillis());
}
```

On `removeMember(UUID)`: also `joinedAtMs.remove(uuid)`.

On constructor: `joinedAtMs.put(leaderUuid, System.currentTimeMillis())`.

New accessors:
```java
public int getLevel() { return level; }
public void setLevel(int lvl) { this.level = Math.max(1, Math.min(GuildLevels.MAX_LEVEL, lvl)); }
public long getGuildXp() { return guildXp.get(); }
public void setGuildXp(long xp) { guildXp.set(Math.max(0, xp)); }
public long addGuildXp(long delta) { return guildXp.addAndGet(Math.max(0, delta)); }
public long getJoinedAt(UUID uuid) { return joinedAtMs.getOrDefault(uuid, 0L); }
public long daysSinceJoin(UUID uuid) {
    long ts = joinedAtMs.getOrDefault(uuid, 0L);
    if (ts == 0L) return Long.MAX_VALUE;  // legacy members pre-feature: treat as old enough
    return (System.currentTimeMillis() - ts) / 86_400_000L;
}
```

**Breaking behaviour to note:** existing `addMember` call sites (including `GuildDatabase.loadAllGuilds`) now stamp `joinedAtMs` with "now". On first launch post-deploy, every member's cooldown effectively resets. Add a DB migration path that reads `joined_at_ms` from storage (see below), falling back to 0 for legacy rows. When load reads `0`, call a dedicated `hydrateMember(uuid, role, joinedAtMs)` that puts 0 into the map (so `daysSinceJoin` returns `Long.MAX_VALUE` = cooldown immediately satisfied).

Add that helper:
```java
public void hydrateMember(UUID uuid, GuildRole role, long joinedAt) {
    members.put(uuid, role);
    joinedAtMs.put(uuid, joinedAt);
}
```

Use `hydrateMember` inside `GuildDatabase.loadAllGuilds` instead of `addMember` for rehydration.

---

## `GuildDatabase` — schema bump

Add two new columns on `guilds`:

```sql
guild_xp   INTEGER NOT NULL DEFAULT 0
level      INTEGER NOT NULL DEFAULT 1
```

Add one new column on `guild_members`:

```sql
joined_at_ms INTEGER NOT NULL DEFAULT 0
```

Use the existing `ensureColumn(...)` helper (already present in file) to add these idempotently inside `initSchema`:

```java
ensureColumn(connection, "guilds", "guild_xp", "INTEGER NOT NULL DEFAULT 0");
ensureColumn(connection, "guilds", "level", "INTEGER NOT NULL DEFAULT 1");
ensureColumn(connection, "guild_members", "joined_at_ms", "INTEGER NOT NULL DEFAULT 0");
```

Update `saveGuild`:
- INSERT/UPDATE of `guilds` now sets `guild_xp = ?, level = ?`.
- Member insert now includes `joined_at_ms = ?` per member; value = `guild.getJoinedAt(uuid)` (0 if unknown).

Update `loadAllGuilds`:
- Read `guild_xp` and `level` from guilds row → call `g.setGuildXp(...)`, `g.setLevel(...)`.
- When rehydrating members, read `joined_at_ms` and call `g.hydrateMember(uuid, role, joinedAtMs)` instead of `addMember`.

---

## `GuildXPManager.java` — full class

```java
package walhalla.mmo.guilds.managers;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.guilds.GuildManager;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildLevels;

import java.util.UUID;

public class GuildXPManager {

    public enum Source {
        DUNGEON_DANGEROUS_CLEAR(50),
        WORLDBOSS_PARTICIPATE(100),
        TERRITORY_CONQUEST(500),
        CRAFT_T6_PLUS(20);

        public final long gexp;
        Source(long g) { this.gexp = g; }
    }

    private final Plugin plugin;
    private final GuildManager guildManager;

    public GuildXPManager(Plugin plugin, GuildManager guildManager) {
        this.plugin = plugin;
        this.guildManager = guildManager;
    }

    /**
     * Award GEXP to the guild of this player (if any).
     * Main-thread safe: schedules async DB save + main-thread announce.
     */
    public void awardForMember(UUID memberUuid, Source source) {
        Guild guild = guildManager.getGuildOf(memberUuid);
        if (guild == null) return;
        long newTotal = guild.addGuildXp(source.gexp);
        int newLevel = GuildLevels.levelForXp(newTotal);
        int oldLevel = guild.getLevel();
        if (newLevel > oldLevel) {
            guild.setLevel(newLevel);
            announceLevelUp(guild, newLevel);
        }
        guildManager.persistAsync(guild);   // see GuildManager section
    }

    private void announceLevelUp(Guild guild, int newLevel) {
        String msg = "§6[Guild] §e" + guild.getName() + " §areached level §6" + newLevel
            + " §a(" + GuildLevels.maxMembersFor(newLevel) + " members cap).";
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID m : guild.getMembers().keySet()) {
                var online = Bukkit.getPlayer(m);
                if (online != null) online.sendMessage(msg);
            }
        });
    }
}
```

**Note the `guildManager.getGuildOf(memberUuid)` call** — this method already exists in GuildManager (grep to confirm name; adjust if it's `getGuildFor` or similar). If it does not exist under any name, add it as a simple scan over `guilds.values()` looking for one where `hasMember(uuid)` is true.

**`guildManager.persistAsync(guild)`** — if this doesn't exist, add a small wrapper: `plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> db.saveGuild(guild));`.

---

## `GuildXPListener.java` — full class

```java
package walhalla.mmo.guilds.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.GuildContributionEvent;
import walhalla.mmo.guilds.managers.GuildXPManager;

public class GuildXPListener implements Listener {

    private final GuildXPManager xpManager;

    public GuildXPListener(GuildXPManager xpManager) {
        this.xpManager = xpManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onContribution(GuildContributionEvent event) {
        GuildXPManager.Source src = switch (event.getContributionKind()) {
            case "DUNGEON_DANGEROUS_CLEAR" -> GuildXPManager.Source.DUNGEON_DANGEROUS_CLEAR;
            case "WORLDBOSS_PARTICIPATE"   -> GuildXPManager.Source.WORLDBOSS_PARTICIPATE;
            case "TERRITORY_CONQUEST"      -> GuildXPManager.Source.TERRITORY_CONQUEST;
            case "CRAFT_T6_PLUS"           -> GuildXPManager.Source.CRAFT_T6_PLUS;
            default -> null;
        };
        if (src == null) return;
        xpManager.awardForMember(event.getContributorUuid(), src);
    }
}
```

---

## `GuildContributionEvent.java` — new core event

```java
package walhalla.mmo.core.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

public class GuildContributionEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID contributorUuid;
    private final String contributionKind;

    public GuildContributionEvent(UUID contributorUuid, String contributionKind) {
        this.contributorUuid = contributorUuid;
        this.contributionKind = contributionKind;
    }

    public UUID getContributorUuid()   { return contributorUuid; }
    public String getContributionKind() { return contributionKind; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
```

Then in `IntegrationBus.java`:

```java
public static GuildContributionEvent fireGuildContribution(UUID contributorUuid, String kind) {
    GuildContributionEvent event = new GuildContributionEvent(contributorUuid, kind);
    Bukkit.getPluginManager().callEvent(event);
    return event;
}
```

---

## Publisher modifications

### Dungeons — in `TokenManager.rewardClear(...)` async block, after `db.recordWeeklyClear(...)`:

```java
if (def.getType().name().equals("DANGEROUS")) {
    // fire on main thread (events must be main-thread)
    final UUID memberUuid = uuid;
    plugin.getServer().getScheduler().runTask(plugin, () ->
        IntegrationBus.fireGuildContribution(memberUuid, "DUNGEON_DANGEROUS_CLEAR"));
}
```

(Verify the enum name for Dangerous matches actual code — grep `DungeonType`.)

### WorldBoss — in `WorldBossSession.concludeBoss(...)` or wherever participants are finalised, for each UUID with `>0` damage:

```java
for (UUID contributor : damageByPlayer.keySet()) {
    Bukkit.getScheduler().runTask(plugin, () ->
        IntegrationBus.fireGuildContribution(contributor, "WORLDBOSS_PARTICIPATE"));
}
```

### Professions — in `CraftingService.craft(...)` success branch, after successful output delivery, if recipe tier >= 6:

```java
int tier = recipe.getTier();   // or the equivalent accessor — grep to confirm
if (tier >= 6) {
    IntegrationBus.fireGuildContribution(player.getUniqueId(), "CRAFT_T6_PLUS");
}
```

Already on main thread (crafting is main-thread), no scheduling needed.

### TerritoryManager — at the point a guild successfully conquers (after DB commit):

```java
IntegrationBus.fireGuildContribution(triggeringPlayerUuid, "TERRITORY_CONQUEST");
```

Only fire once per conquest, not per member.

---

## `GuildManager` — enforce gates

### Max members

In whichever method adds a member (e.g., `acceptInvite`, `addToGuild`):

```java
Guild g = /* existing lookup */;
if (g.size() >= GuildLevels.maxMembersFor(g.getLevel())) {
    return /* ADD_FAILED_FULL or equivalent */;
}
```

### Bank access (7-day cooldown)

In the two bank entry points (find them — likely named `guildDeposit`, `guildWithdraw` or inside `GuildCommand`). Add, before the bank call:

```java
if (!GuildLevels.hasBankAccess(guild.getLevel())) {
    player.sendMessage("§cThis guild is not yet level 2 — bank unlocked at level 2.");
    return;
}
if (guild.daysSinceJoin(player.getUniqueId()) < 7) {
    player.sendMessage("§cYou must be in this guild for 7 days before accessing the bank.");
    return;
}
```

### War cooldown (3-day)

At the war declare site in `TerritoryManager` (or `GuildCommand.declareWar`):

```java
if (guild.daysSinceJoin(player.getUniqueId()) < 3) {
    player.sendMessage("§cYou must be in this guild for 3 days before participating in wars.");
    return;
}
```

### Territory conquest level gate

```java
if (guild.getTerritoryId() == null) {
    // trying to conquer first territory
    if (!GuildLevels.canConquerFirstTerritory(guild.getLevel())) {
        player.sendMessage("§cGuild must be level 5 to conquer the first territory.");
        return;
    }
} else {
    // has one, trying second — not supported by existing model (one territoryId field)
    if (!GuildLevels.canConquerSecondTerritory(guild.getLevel())) {
        player.sendMessage("§cGuild must be level 8 to conquer a second territory.");
        return;
    }
    // If existing code only tracks one territory, flag this as out-of-scope for issue #164.
}
```

If supporting two territories requires schema changes, **do not do it in this spec** — just leave the level check and a TODO. Extending `Guild.territoryId` from single to list is its own issue.

---

## Plugin wiring

In `WalhallaGuildsPlugin.onEnable`, after `guildManager` is created:

```java
this.xpManager = new GuildXPManager(this, guildManager);
getServer().getPluginManager().registerEvents(new GuildXPListener(xpManager), this);
```

Expose via accessor if other modules need it.

---

## Commands — one read-only command

Add `/guild level` (or extend `/guild info`) to show:
```
§6Guild: §e<name>
§6Level: §e<lvl> §7(<xp> / <next threshold> GEXP)
§6Members: §e<size> / <max>
```

Do this inside `GuildCommand.java` as a new subcommand branch. Keep it read-only — no mutations from this command.

---

## Threading rules

- GEXP awards fire from main thread (events are main-thread). Only DB save is async.
- Level-up announce: MUST schedule back to main thread (`Bukkit.getScheduler().runTask`) before calling `sendMessage` on online players.
- `addGuildXp` uses `AtomicLong.addAndGet` — thread-safe with no lock.
- `setLevel` uses volatile write — compare-set not required because we always drive level from `GuildLevels.levelForXp(totalXp)` which is monotonic in `totalXp`.

---

## Build & acceptance

```bash
cd WalhallaMMO
mvn package -DskipTests -T 4 --no-transfer-progress
```

All 17 modules must SUCCEED.

### In-game acceptance
1. New guild → `/guild level` shows "Level 1 (0 / 200 GEXP), 1 / 5 members".
2. Invite to guild 5 times → 6th invite rejected with "guild full".
3. Each member completes a Dangerous dungeon → `/guild level` shows 50 GEXP per member clear.
4. Accumulate 200 GEXP → level-up broadcast fires to all online members. `/guild level` now shows 2, 10 max members.
5. New member joins → tries `/guild bank deposit 100` within 7 days → rejected.
6. Fake-aged member (edit DB `joined_at_ms` manually to 8 days ago) → bank deposit succeeds.
7. At level < 5 → territory conquest command rejected.
8. Restart server → level + xp + joined_at persist.

---

## Commit plan (break into these commits, in order)

1. `feat(WalhallaCore): GuildContributionEvent + IntegrationBus.fireGuildContribution`
2. `feat(WalhallaGuilds): GuildLevels table + Guild model fields + DB schema bump`
3. `feat(WalhallaGuilds): GuildXPManager + GuildXPListener wiring`
4. `feat(WalhallaGuilds): enforce max-members, bank cooldown, war cooldown, conquest gate`
5. `feat(WalhallaDungeons/WalhallaEvents/WalhallaProfessions): publish guild contributions`

Each commit must build cleanly on its own (`mvn package -DskipTests -pl <module> -am`).

---

## Ring fence — DO NOT

- Do NOT add a second `territory_id` column or list. Scope is level progression + cooldowns, not multi-territory.
- Do NOT change `GuildRole` enum.
- Do NOT touch the guild chat channel.
- Do NOT try to retroactively backfill `joined_at_ms` for existing members. Legacy 0 value → treated as "old enough" via `Long.MAX_VALUE`.
- Do NOT add an admin command to grant GEXP. If you want one, file a new issue.
- Do NOT create a new branch.
