package walhalla.mmo.guilds.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class Guild {

    private final int id;
    private String name;
    private volatile UUID leaderUuid;
    // Concurrent map — async chat listener iterates keySet() while async commands mutate members.
    private final Map<UUID, GuildRole> members = new ConcurrentHashMap<>();
    // Mutated from multiple async threads (deposit/withdraw commands).
    // Non-atomic long reads would be torn; guard all accesses via bank synchronized block.
    private long bankWcoin;
    private final Object bankLock = new Object();
    /** Territory ID this guild controls, or null. */
    private volatile String territoryId;

    // ── Guild progression (issue #164) ────────────────────────────────────────
    private volatile int level = 1;
    private final AtomicLong guildXp = new AtomicLong(0);
    // member UUID -> epoch-ms join timestamp; ConcurrentHashMap for async safety
    private final Map<UUID, Long> joinedAtMs = new ConcurrentHashMap<>();

    public Guild(int id, String name, UUID leaderUuid) {
        this.id = id;
        this.name = name;
        this.leaderUuid = leaderUuid;
        this.members.put(leaderUuid, GuildRole.FUNDADOR);
        this.joinedAtMs.put(leaderUuid, System.currentTimeMillis());
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public void addMember(UUID uuid, GuildRole role) {
        members.put(uuid, role);
        joinedAtMs.putIfAbsent(uuid, System.currentTimeMillis());
    }

    /**
     * Used by GuildDatabase.loadAllGuilds to rehydrate members with their stored join timestamp.
     * Passing 0 signals a legacy row — daysSinceJoin will return Long.MAX_VALUE (cooldown satisfied).
     */
    public void hydrateMember(UUID uuid, GuildRole role, long joinedAt) {
        members.put(uuid, role);
        joinedAtMs.put(uuid, joinedAt);
    }

    public void removeMember(UUID uuid) {
        members.remove(uuid);
        joinedAtMs.remove(uuid);
    }
    public boolean hasMember(UUID uuid) { return members.containsKey(uuid); }
    public GuildRole getRole(UUID uuid) { return members.getOrDefault(uuid, null); }
    public Map<UUID, GuildRole> getMembers() { return Collections.unmodifiableMap(members); }
    public int size() { return members.size(); }

    public void promoteToOfficer(UUID uuid) {
        members.computeIfPresent(uuid, (k, current) -> {
            GuildRole canonical = current == null ? GuildRole.RECLUTA : current.canonical();
            if (canonical == GuildRole.RECLUTA || canonical == GuildRole.MIEMBRO) {
                return GuildRole.CAPITAN;
            }
            return current;
        });
    }

    public synchronized void transferLeadership(UUID newLeader) {
        if (!members.containsKey(newLeader) || leaderUuid.equals(newLeader)) return;

        GuildRole oldLeaderRole = members.getOrDefault(leaderUuid, GuildRole.LIDER).canonical();
        if (oldLeaderRole == GuildRole.FUNDADOR) {
            members.put(leaderUuid, GuildRole.FUNDADOR);
        } else {
            members.put(leaderUuid, GuildRole.ESTRATEGA);
        }

        GuildRole targetRole = members.getOrDefault(newLeader, GuildRole.RECLUTA).canonical();
        members.put(newLeader, targetRole == GuildRole.FUNDADOR ? GuildRole.FUNDADOR : GuildRole.LIDER);
        leaderUuid = newLeader;
    }

    // ── Bank ─────────────────────────────────────────────────────────────────

    public long getBankWcoin() {
        synchronized (bankLock) { return bankWcoin; }
    }

    public void setBankWcoin(long amount) {
        synchronized (bankLock) { bankWcoin = Math.max(0, amount); }
    }

    public void depositWcoin(long amount) {
        if (amount <= 0) return;
        synchronized (bankLock) { bankWcoin += amount; }
    }

    /** Atomic check-then-act: two concurrent withdraws cannot both succeed when balance is insufficient. */
    public boolean withdrawWcoin(long amount) {
        if (amount <= 0) return false;
        synchronized (bankLock) {
            if (bankWcoin < amount) return false;
            bankWcoin -= amount;
            return true;
        }
    }

    // ── Territory ─────────────────────────────────────────────────────────────

    public String getTerritoryId() { return territoryId; }
    public void setTerritoryId(String id) { this.territoryId = id; }
    public boolean holdsTerritory() { return territoryId != null; }

    // ── Guild progression accessors (issue #164) ──────────────────────────────

    public int getLevel() { return level; }
    public void setLevel(int lvl) { this.level = Math.max(1, Math.min(GuildLevels.MAX_LEVEL, lvl)); }

    public long getGuildXp() { return guildXp.get(); }
    public void setGuildXp(long xp) { guildXp.set(Math.max(0, xp)); }
    /** Thread-safe GEXP addition. Returns new total. */
    public long addGuildXp(long delta) { return guildXp.addAndGet(Math.max(0, delta)); }

    /** Epoch-ms when this member joined, or 0 for legacy rows. */
    public long getJoinedAt(UUID uuid) { return joinedAtMs.getOrDefault(uuid, 0L); }

    /**
     * Days this member has been in the guild.
     * Returns Long.MAX_VALUE for legacy rows (joined_at_ms == 0) so all cooldowns are satisfied.
     */
    public long daysSinceJoin(UUID uuid) {
        long ts = joinedAtMs.getOrDefault(uuid, 0L);
        if (ts == 0L) return Long.MAX_VALUE;
        return (System.currentTimeMillis() - ts) / 86_400_000L;
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public int getId() { return id; }
    public String getName() { return name; }
    public UUID getLeaderUuid() { return leaderUuid; }
}
