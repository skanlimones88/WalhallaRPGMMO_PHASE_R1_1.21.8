package walhalla.mmo.party.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An in-memory party session. Parties are ephemeral — no DB persistence.
 * Max size is enforced by PartyManager.
 *
 * <p>Thread-safe: async chat listener iterates {@link #getMembers()} while
 * main-thread commands ({@code /party leave}, {@code /party kick}, quit handler)
 * mutate membership. All member state uses concurrent collections, and
 * {@link #getMembers()} returns a snapshot.
 */
public class Party {

    public static final int MAX_SIZE = 25;  // matches DungeonType.CORRUPTED.maxPlayers

    private final UUID id = UUID.randomUUID();
    private volatile UUID leader;
    private final Set<UUID> members = ConcurrentHashMap.newKeySet();
    /** Whether party chat is the default channel for each member. */
    private final Set<UUID> partyChatEnabled = ConcurrentHashMap.newKeySet();

    public Party(UUID leader) {
        this.leader = leader;
        members.add(leader);
        partyChatEnabled.add(leader);
    }

    // ── Members ───────────────────────────────────────────────────────────────

    public synchronized boolean addMember(UUID uuid) {
        if (members.size() >= MAX_SIZE) return false;
        return members.add(uuid);
    }

    public synchronized void removeMember(UUID uuid) {
        members.remove(uuid);
        partyChatEnabled.remove(uuid);
    }

    public boolean hasMember(UUID uuid)       { return members.contains(uuid); }
    /** Returns an immutable snapshot — safe to iterate without holding any lock. */
    public Set<UUID> getMembers()             { return Set.copyOf(members); }
    public int size()                         { return members.size(); }
    public boolean isFull()                   { return members.size() >= MAX_SIZE; }

    // ── Leadership ────────────────────────────────────────────────────────────

    public UUID getLeader()                   { return leader; }
    public boolean isLeader(UUID uuid)        { return leader.equals(uuid); }

    /** Promotes next member if leader is removed. */
    public synchronized void promoteNextLeader() {
        UUID current = leader;
        for (UUID u : members) {
            if (!u.equals(current)) {
                leader = u;
                return;
            }
        }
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
