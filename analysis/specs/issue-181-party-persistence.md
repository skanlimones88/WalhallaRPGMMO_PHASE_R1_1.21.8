# Spec: Issue #181 — Party persistence

**Issue:** [IMPLEMENTACIÓN] Party persistence — no sobrevive reinicio
**Target model:** Sonnet 4.6
**Estimated effort:** 1 session, ~250 lines
**Module:** `WalhallaParty`
**Branch:** master (no branches — direct push)

---

## Why this exists

`PartyManager` keeps parties in-memory only. On server restart, all parties dissolve and players must re-form them. The CANON treats parties as a persistent social unit (guild activity requires 3+ party members online, dungeon queues assume persistence across sessions). Fix: add SQLite-backed persistence that rehydrates parties on startup and saves on every mutation.

---

## Files to touch

| File | Action |
|------|--------|
| `WalhallaParty/src/main/java/walhalla/mmo/party/db/PartyDatabase.java` | **CREATE** |
| `WalhallaParty/src/main/java/walhalla/mmo/party/PartyManager.java` | **MODIFY** — inject DB, call save/delete on every mutation |
| `WalhallaParty/src/main/java/walhalla/mmo/party/WalhallaPartyPlugin.java` | **MODIFY** — init DB, wire into manager, close on disable |
| `WalhallaParty/pom.xml` | **MODIFY** — add HikariCP + sqlite-jdbc deps (copy from `WalhallaGuilds/pom.xml`) |
| `WalhallaParty/src/main/java/walhalla/mmo/party/model/Party.java` | **MODIFY** — add `setLeader(UUID)` and `setPartyChatEnabled(Set<UUID>)` for hydration |

**NO tocar:**
- `PartyCommand.java`, `PartyListener.java`, `PartyMobKillListener.java` — read-only for this issue
- `Party.MAX_SIZE` — keep at 25
- TP/invite flows in `PartyManager` — those stay in-memory (ephemeral by design)
- `Party.id` — keep `UUID.randomUUID()` at construction; DB stores it

---

## Schema

Single file: `plugins/WalhallaParty/party.db` (SQLite WAL mode, same pattern as `GuildDatabase`).

```sql
CREATE TABLE IF NOT EXISTS parties (
    party_id     TEXT PRIMARY KEY,     -- UUID of Party.id
    leader_uuid  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS party_members (
    party_id     TEXT NOT NULL,
    member_uuid  TEXT NOT NULL,
    party_chat   INTEGER NOT NULL DEFAULT 0,   -- 0=off, 1=on
    PRIMARY KEY (party_id, member_uuid),
    FOREIGN KEY (party_id) REFERENCES parties(party_id) ON DELETE CASCADE
);
```

Enforce foreign keys via `SQLiteConfig.enforceForeignKeys(true)` (copy exactly from `GuildDatabase.createDataSource`).

---

## `PartyDatabase` — full API

Copy the Hikari + `dbLock` pattern from `GuildDatabase.java` verbatim. Public methods required:

```java
public PartyDatabase(String dbPath, Logger log) throws SQLException
public void saveParty(Party party)           // INSERT OR REPLACE + rewrite members (transaction, autocommit save/restore like GuildDatabase.saveGuild)
public void deleteParty(UUID partyId)        // DELETE FROM parties WHERE party_id=? (CASCADE kills members)
public List<PartySnapshot> loadAllParties()  // returns list of snapshots; caller rehydrates Party objects
public void close()

public record PartySnapshot(UUID partyId, UUID leader, Map<UUID, Boolean> members) {}
```

**Transaction requirements for `saveParty`:**
1. Begin txn (save previous autocommit, set false).
2. `INSERT ... ON CONFLICT(party_id) DO UPDATE SET leader_uuid=excluded.leader_uuid` on `parties`.
3. `DELETE FROM party_members WHERE party_id=?`.
4. Batch-insert all current members.
5. Commit. On SQLException: rollback, log, restore autocommit in finally.

**Do NOT** call `Bukkit.*` from inside `PartyDatabase` — it is DB-only and must be safe to call from async threads.

---

## `PartyManager` changes

### Constructor

```java
public PartyManager(PartyDatabase db, Plugin plugin) {
    this.db = db;
    this.plugin = plugin;
}
```

Keep a no-arg constructor for tests if one exists; if so, the old one just passes `null` for both (but every mutation must null-check `db` before persisting).

### New helper

```java
private void persistAsync(Party party) {
    if (db == null || plugin == null) return;
    UUID id = party.getId();
    // Snapshot on the calling thread (main) — DB write moves async.
    UUID leader = party.getLeader();
    Set<UUID> members = party.getMembers();                       // already immutable snapshot
    Map<UUID, Boolean> chat = new HashMap<>();
    for (UUID u : members) chat.put(u, party.isPartyChatOn(u));
    plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
        db.saveParty(new PartyDatabase.PartySnapshot(id, leader, chat));
    });
}

private void deleteAsync(UUID partyId) {
    if (db == null || plugin == null) return;
    plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> db.deleteParty(partyId));
}
```

**Critical threading rule:** the snapshot must be taken on the caller's thread (usually main), never inside the async lambda. Capturing mutable state and iterating inside async = race.

You'll need to adjust `PartyDatabase.saveParty` signature to accept `PartySnapshot` (or keep `Party` and do the snapshot inside — either works, but the snapshot-first version is safer).

### Mutation sites that must call `persistAsync` or `deleteAsync`

Grep `PartyManager.java` for every method that mutates `playerParty`, `Party.members`, or `Party.leader` / `Party.partyChatEnabled`. Expected list (verify against actual file):

| Method | Action |
|--------|--------|
| `acceptInvite` → creates/joins party | `persistAsync(party)` after the join |
| `leave` / kick variants → removes member | if party still exists: `persistAsync(party)`; if empty: `deleteAsync(id)` |
| promote-leader path (on leader leaving) | `persistAsync(party)` |
| `toggleChat` / `setPartyChat` | `persistAsync(party)` |
| disband flow (if any) | `deleteAsync(id)` |

If any mutation path goes through async already (e.g., scheduler callback), wrap the snapshot on the main thread inside `runTask` first, then hand off. When in doubt, call `Bukkit.isPrimaryThread()` — if false, schedule back to main for the snapshot.

---

## `Party` model — two setters

Add (keep synchronized block style consistent with existing synchronized methods):

```java
public synchronized void setLeader(UUID uuid) {
    if (uuid == null || !members.contains(uuid)) return;
    this.leader = uuid;
}

public void hydratePartyChat(Set<UUID> enabled) {
    partyChatEnabled.clear();
    if (enabled != null) partyChatEnabled.addAll(enabled);
}
```

Also add a package-private constructor for hydration that takes an explicit `id`:

```java
Party(UUID id, UUID leader) {
    this.id = id;                // will shadow the final initializer — change `id` from `final UUID id = UUID.randomUUID();` to a regular field set in both constructors
    this.leader = leader;
    members.add(leader);
    partyChatEnabled.add(leader);
}
```

**Breaking change to watch:** `id` field becomes non-final. Verify no external code depends on its finality (a grep for `party.getId()` should return read-only usages).

---

## `WalhallaPartyPlugin` — startup wiring

```java
@Override
public void onEnable() {
    saveDefaultConfig();
    getDataFolder().mkdirs();
    File dbFile = new File(getDataFolder(), "party.db");

    try {
        this.partyDb = new PartyDatabase(dbFile.getAbsolutePath(), getLogger());
    } catch (SQLException e) {
        getLogger().severe("Failed to init party DB — parties will not persist: " + e.getMessage());
        this.partyDb = null;
    }

    partyManager = new PartyManager(partyDb, this);

    // Rehydrate parties on startup (sync — data dir is tiny)
    if (partyDb != null) {
        int count = partyManager.loadFromDb();
        getLogger().info("Loaded " + count + " persisted parties.");
    }

    // ...rest of existing onEnable unchanged...
}

@Override
public void onDisable() {
    if (partyDb != null) partyDb.close();
    getLogger().info("WalhallaParty disabled.");
}
```

### New method on `PartyManager`: `loadFromDb()`

```java
public int loadFromDb() {
    if (db == null) return 0;
    int count = 0;
    for (PartyDatabase.PartySnapshot snap : db.loadAllParties()) {
        if (snap.members().isEmpty()) {
            db.deleteParty(snap.partyId());                      // orphan row, clean up
            continue;
        }
        if (!snap.members().containsKey(snap.leader())) continue; // corrupt row, skip

        Party party = new Party(snap.partyId(), snap.leader());
        for (Map.Entry<UUID, Boolean> entry : snap.members().entrySet()) {
            if (!entry.getKey().equals(snap.leader())) party.addMember(entry.getKey());
            party.setPartyChat(entry.getKey(), Boolean.TRUE.equals(entry.getValue()));
        }
        for (UUID m : party.getMembers()) playerParty.put(m, party);
        count++;
    }
    return count;
}
```

Called synchronously from `onEnable` — acceptable because data is tiny and there are no players online yet.

---

## `pom.xml` additions

Copy these two deps from `WalhallaGuilds/pom.xml` verbatim (same versions):

```xml
<dependency>
    <groupId>com.zaxxer</groupId>
    <artifactId>HikariCP</artifactId>
    <!-- same version as WalhallaGuilds -->
</dependency>
<dependency>
    <groupId>org.xerial</groupId>
    <artifactId>sqlite-jdbc</artifactId>
    <!-- same version as WalhallaGuilds -->
</dependency>
```

Also confirm the shade plugin includes them (again, copy from `WalhallaGuilds/pom.xml`).

---

## Threading rules (non-negotiable)

- **Never** call `Bukkit.*` from inside `PartyDatabase`.
- **Never** call `saveParty` / `deleteParty` on the main thread. Always go through `runTaskAsynchronously`.
- Snapshots (`getMembers()`, reading `leader`, iterating `partyChatEnabled`) must happen on the calling thread before dispatching async.
- `Party.getMembers()` already returns an immutable snapshot — safe to hand off to async.

---

## Build & acceptance

```bash
cd WalhallaMMO
mvn package -DskipTests -pl WalhallaParty -am --no-transfer-progress
```

Must BUILD SUCCESS. Then deploy:

```bash
cp WalhallaParty/target/walhalla-party-*-SNAPSHOT.jar C:/WalhallaFreshTest/server/plugins/
```

### In-game acceptance
1. Two players join, leader runs `/party invite X`, X accepts.
2. `/stop` the server.
3. Restart. Both players log in.
4. `/party list` (or existing equivalent) must show the party intact — same leader, same members, same chat toggles.
5. Leader kicks X → immediate persist → restart → X is not in party.
6. Last member leaves → party deleted from DB (verify: `sqlite3 party.db "SELECT * FROM parties"` returns empty).

---

## Commit message

```
feat(WalhallaParty): SQLite persistence for parties (closes #181)

- New PartyDatabase (Hikari + SQLite WAL, same pattern as GuildDatabase)
- PartyManager persists on every membership/chat mutation (async)
- Plugin rehydrates parties on startup
- party.db schema: parties + party_members with ON DELETE CASCADE
- Party.id becomes non-final to allow hydration; added setLeader + hydratePartyChat
```

---

## Ring fence — DO NOT

- Do NOT persist TP requests or pending invites. They're ephemeral by design (30s / 60s TTL).
- Do NOT add a periodic flush. Parties mutate rarely; synchronous-trigger + async-write is enough.
- Do NOT change `Party.MAX_SIZE`.
- Do NOT add migration code for existing servers — this is a new feature, there is no prior table.
- Do NOT create a new branch. Commit directly to master. Break the commit into 2 commits if it helps (1: DB class, 2: manager wiring) but both go to master.
