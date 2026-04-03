package walhalla.mmo.party.model;

import java.util.*;

/**
 * An in-memory party session. Parties are ephemeral — no DB persistence.
 * Max size is enforced by PartyManager.
 */
public class Party {

    public static final int MAX_SIZE = 25;  // matches DungeonType.CORRUPTED.maxPlayers

    private final UUID id = UUID.randomUUID();
    private UUID leader;
    private final Set<UUID> members = new LinkedHashSet<>();
    /** Whether party chat is the default channel for each member. */
    private final Set<UUID> partyChatEnabled = new HashSet<>();

    public Party(UUID leader) {
        this.leader = leader;
        members.add(leader);
        partyChatEnabled.add(leader);
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public boolean addMember(UUID uuid) {
        if (members.size() >= MAX_SIZE) return false;
        members.add(uuid);
        return true;
    }

    public void removeMember(UUID uuid) {
        members.remove(uuid);
        partyChatEnabled.remove(uuid);
    }

    public boolean hasMember(UUID uuid)       { return members.contains(uuid); }
    public Set<UUID> getMembers()             { return Collections.unmodifiableSet(members); }
    public int size()                         { return members.size(); }
    public boolean isFull()                   { return members.size() >= MAX_SIZE; }

    // ── Leadership ────────────────────────────────────────────────────────────

    public UUID getLeader()                   { return leader; }
    public boolean isLeader(UUID uuid)        { return leader.equals(uuid); }

    /** Promotes next member alphabetically if leader is removed. */
    public void promoteNextLeader() {
        members.stream()
            .filter(u -> !u.equals(leader))
            .findFirst()
            .ifPresent(u -> leader = u);
    }

    // ── Party chat ────────────────────────────────────────────────────────────

    public boolean isPartyChatOn(UUID uuid)   { return partyChatEnabled.contains(uuid); }
    public void togglePartyChat(UUID uuid)    {
        if (!partyChatEnabled.remove(uuid)) partyChatEnabled.add(uuid);
    }
    public void setPartyChat(UUID uuid, boolean on) {
        if (on) partyChatEnabled.add(uuid); else partyChatEnabled.remove(uuid);
    }

    // ── Identity ──────────────────────────────────────────────────────────────

    public UUID getId() { return id; }
}
