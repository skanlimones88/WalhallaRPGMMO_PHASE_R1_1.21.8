package walhalla.mmo.guilds;

import walhalla.mmo.guilds.db.GuildDatabase;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildTerritory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages conquerable territories in Black zones.
 * Territories are defined in DB / loaded at startup.
 * Conquest is only possible during Prime Time.
 */
public class TerritoryManager {

    private final GuildDatabase db;
    private final GuildManager guildManager;
    /** territoryId → GuildTerritory */
    private final Map<String, GuildTerritory> territories = new ConcurrentHashMap<>();

    public TerritoryManager(GuildDatabase db, GuildManager guildManager) {
        this.db = db;
        this.guildManager = guildManager;
        for (GuildTerritory t : db.loadAllTerritories()) {
            territories.put(t.getId(), t);
        }
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public GuildTerritory getTerritory(String id) { return territories.get(id); }

    public Collection<GuildTerritory> getAllTerritories() {
        return Collections.unmodifiableCollection(territories.values());
    }

    public GuildTerritory getTerritoryOwnedBy(int guildId) {
        for (GuildTerritory t : territories.values())
            if (t.getOwnerGuildId() == guildId) return t;
        return null;
    }

    // ── Admin: register territory ─────────────────────────────────────────────

    public void registerTerritory(String id, String displayName) {
        GuildTerritory t = new GuildTerritory(id, displayName);
        territories.put(id, t);
        db.saveTerritory(t);
    }

    // ── Conquest ─────────────────────────────────────────────────────────────

    public enum ConquestResult {
        OK,
        TERRITORY_NOT_FOUND,
        NOT_PRIME_TIME,
        ALREADY_OWNED_BY_SELF,
        GUILD_NOT_FOUND
    }

    /**
     * Attempt to conquer a territory.
     * Succeeds only during Prime Time.
     * Previous owner loses the territory reference.
     */
    public ConquestResult conquer(String territoryId, int attackerGuildId) {
        GuildTerritory t = territories.get(territoryId);
        if (t == null) return ConquestResult.TERRITORY_NOT_FOUND;
        if (!t.isInPrimeTime()) return ConquestResult.NOT_PRIME_TIME;
        if (t.getOwnerGuildId() == attackerGuildId) return ConquestResult.ALREADY_OWNED_BY_SELF;
        if (guildManager.getGuildById(attackerGuildId) == null) return ConquestResult.GUILD_NOT_FOUND;

        // Strip previous owner
        int previousOwner = t.getOwnerGuildId();
        if (previousOwner >= 0) {
            Guild prev = guildManager.getGuildById(previousOwner);
            if (prev != null) guildManager.setGuildTerritory(prev.getId(), null);
        }

        // Assign new owner
        t.setOwnerGuildId(attackerGuildId);
        db.saveTerritory(t);
        guildManager.setGuildTerritory(attackerGuildId, territoryId);
        return ConquestResult.OK;
    }

    // ── Prime Time setting (leader only) ─────────────────────────────────────

    /** Set the prime time hour for a territory this guild owns. */
    public boolean setPrimeTime(String territoryId, int ownerGuildId, int hour) {
        GuildTerritory t = territories.get(territoryId);
        if (t == null || t.getOwnerGuildId() != ownerGuildId) return false;
        t.setPrimeTimeHour(hour);
        db.saveTerritory(t);
        return true;
    }
}
