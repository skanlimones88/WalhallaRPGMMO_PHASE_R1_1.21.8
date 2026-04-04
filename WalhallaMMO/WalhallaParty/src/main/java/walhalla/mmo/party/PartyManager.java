package walhalla.mmo.party;

import walhalla.mmo.party.model.Party;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central in-memory store for all active parties.
 * Also manages pending invites with auto-expiry.
 */
public class PartyManager {

    /** playerUUID → Party */
    private final Map<UUID, Party> playerParty = new ConcurrentHashMap<>();
    /** inviteeUUID → inviterUUID */
    private final Map<UUID, UUID> pendingInvites = new ConcurrentHashMap<>();

    // ── Lookup ────────────────────────────────────────────────────────────────

    public Party getParty(UUID uuid)          { return playerParty.get(uuid); }
    public boolean isInParty(UUID uuid)       { return playerParty.containsKey(uuid); }
    public boolean hasInvite(UUID uuid)       { return pendingInvites.containsKey(uuid); }

    /** Returns all members of the given player's party, or just the player if solo. */
    public List<UUID> getPartyMembers(UUID uuid) {
        Party p = playerParty.get(uuid);
        return p == null ? List.of(uuid) : new ArrayList<>(p.getMembers());
    }

    // ── Invite flow ───────────────────────────────────────────────────────────

    public enum InviteResult { OK, ALREADY_IN_PARTY, TARGET_IN_PARTY, PARTY_FULL, SELF }

    public InviteResult invite(Player inviter, Player target) {
        if (inviter.equals(target))                       return InviteResult.SELF;
        if (isInParty(target.getUniqueId()))              return InviteResult.TARGET_IN_PARTY;
        Party p = playerParty.get(inviter.getUniqueId());
        if (p != null && !p.isLeader(inviter.getUniqueId()))
            return InviteResult.ALREADY_IN_PARTY;          // only leader invites
        if (p != null && p.isFull())                      return InviteResult.PARTY_FULL;

        pendingInvites.put(target.getUniqueId(), inviter.getUniqueId());
        return InviteResult.OK;
    }

    public enum AcceptResult { OK, NO_INVITE, PARTY_FULL, ALREADY_IN_PARTY, INVITER_UNAVAILABLE }

    public AcceptResult accept(Player acceptor) {
        if (isInParty(acceptor.getUniqueId())) {
            pendingInvites.remove(acceptor.getUniqueId());
            return AcceptResult.ALREADY_IN_PARTY;
        }

        UUID inviterUuid = pendingInvites.remove(acceptor.getUniqueId());
        if (inviterUuid == null) return AcceptResult.NO_INVITE;

        Party party = playerParty.get(inviterUuid);
        if (party == null) {
            Player inviter = Bukkit.getPlayer(inviterUuid);
            if (inviter == null || !inviter.isOnline()) return AcceptResult.INVITER_UNAVAILABLE;
            // Inviter has no party yet — create one
            party = new Party(inviterUuid);
            playerParty.put(inviterUuid, party);
        }
        if (isInParty(acceptor.getUniqueId())) return AcceptResult.ALREADY_IN_PARTY;
        if (party.isFull()) return AcceptResult.PARTY_FULL;

        party.addMember(acceptor.getUniqueId());
        playerParty.put(acceptor.getUniqueId(), party);
        return AcceptResult.OK;
    }

    public void denyInvite(UUID uuid) { pendingInvites.remove(uuid); }

    // ── Leave / disband ───────────────────────────────────────────────────────

    /**
     * Remove a player from their party. If they were the leader, promote next member.
     * If party drops to 1, disband it.
     * @return the party that was modified (for broadcast), or null if not in party
     */
    public Party leave(UUID uuid) {
        Party party = playerParty.remove(uuid);
        if (party == null) return null;

        boolean wasLeader = party.isLeader(uuid);
        party.removeMember(uuid);

        if (party.size() <= 1) {
            // Disband — remove last member too
            party.getMembers().forEach(playerParty::remove);
            party.getMembers().forEach(u -> {}); // empty after removals
            playerParty.remove(uuid); // already removed above
            // Remove remaining
            new HashSet<>(party.getMembers()).forEach(playerParty::remove);
            return party;
        }

        if (wasLeader) party.promoteNextLeader();
        return party;
    }

    /** Disband entire party (leader only action). */
    public Party disband(UUID leaderUuid) {
        Party party = playerParty.get(leaderUuid);
        if (party == null || !party.isLeader(leaderUuid)) return null;
        new HashSet<>(party.getMembers()).forEach(playerParty::remove);
        return party;
    }

    public boolean kick(UUID leaderUuid, UUID targetUuid) {
        Party party = playerParty.get(leaderUuid);
        if (party == null || !party.isLeader(leaderUuid)) return false;
        if (!party.hasMember(targetUuid)) return false;
        party.removeMember(targetUuid);
        playerParty.remove(targetUuid);
        return true;
    }

    // ── Cleanup on disconnect ─────────────────────────────────────────────────

    public Party onPlayerQuit(UUID uuid) {
        pendingInvites.remove(uuid);
        return leave(uuid);
    }

    // ── Broadcast helpers ─────────────────────────────────────────────────────

    public void broadcast(Party party, String message) {
        for (UUID uuid : party.getMembers()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) online.sendMessage(message);
        }
    }

    public void broadcastExcept(Party party, UUID exclude, String message) {
        for (UUID uuid : party.getMembers()) {
            if (uuid.equals(exclude)) continue;
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) online.sendMessage(message);
        }
    }
}
