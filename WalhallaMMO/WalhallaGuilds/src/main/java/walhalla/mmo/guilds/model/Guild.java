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
        this.members.put(leaderUuid, GuildRole.LEADER);
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public void addMember(UUID uuid, GuildRole role) { members.put(uuid, role); }
    public void removeMember(UUID uuid) { members.remove(uuid); }
    public boolean hasMember(UUID uuid) { return members.containsKey(uuid); }
    public GuildRole getRole(UUID uuid) { return members.getOrDefault(uuid, null); }
    public Map<UUID, GuildRole> getMembers() { return Collections.unmodifiableMap(members); }
    public int size() { return members.size(); }

    public void promoteToOfficer(UUID uuid) {
        if (members.containsKey(uuid) && members.get(uuid) == GuildRole.MEMBER)
            members.put(uuid, GuildRole.OFFICER);
    }

    public void transferLeadership(UUID newLeader) {
        if (!members.containsKey(newLeader)) return;
        members.put(leaderUuid, GuildRole.OFFICER);
        members.put(newLeader, GuildRole.LEADER);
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
