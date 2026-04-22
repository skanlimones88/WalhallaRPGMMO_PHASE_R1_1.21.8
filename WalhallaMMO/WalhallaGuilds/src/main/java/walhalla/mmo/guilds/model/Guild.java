package walhalla.mmo.guilds.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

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

    public Guild(int id, String name, UUID leaderUuid) {
        this.id = id;
        this.name = name;
        this.leaderUuid = leaderUuid;
        this.members.put(leaderUuid, GuildRole.FUNDADOR);
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public void addMember(UUID uuid, GuildRole role) { members.put(uuid, role); }
    public void removeMember(UUID uuid) { members.remove(uuid); }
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

    // ── Accessors ─────────────────────────────────────────────────────────────

    public int getId() { return id; }
    public String getName() { return name; }
    public UUID getLeaderUuid() { return leaderUuid; }
}
