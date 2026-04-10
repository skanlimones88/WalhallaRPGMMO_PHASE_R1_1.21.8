package walhalla.mmo.guilds.model;

import java.util.*;

public class Guild {

    private final int id;
    private String name;
    private UUID leaderUuid;
    private final Map<UUID, GuildRole> members = new LinkedHashMap<>();
    private long bankWcoin;
    /** Territory ID this guild controls, or null. */
    private String territoryId;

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
        if (!members.containsKey(uuid)) return;
        GuildRole current = members.get(uuid);
        GuildRole canonical = current == null ? GuildRole.RECLUTA : current.canonical();
        if (canonical == GuildRole.RECLUTA || canonical == GuildRole.MIEMBRO) {
            members.put(uuid, GuildRole.CAPITAN);
        }
    }

    public void transferLeadership(UUID newLeader) {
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

    public long getBankWcoin() { return bankWcoin; }
    public void setBankWcoin(long amount) { bankWcoin = Math.max(0, amount); }
    public void depositWcoin(long amount) { bankWcoin += Math.max(0, amount); }
    public boolean withdrawWcoin(long amount) {
        if (bankWcoin < amount) return false;
        bankWcoin -= amount; return true;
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
