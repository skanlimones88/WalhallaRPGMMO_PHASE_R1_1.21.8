package walhalla.mmo.core.api;

import java.util.UUID;

/**
 * Cross-module guild integration API.
 * Registered by WalhallaGuilds on enable. Null if Guilds not loaded.
 * Always null-check the result of {@link WalhallaAPI#getGuilds()}.
 */
public interface GuildsAPI {

    /**
     * Returns the guild ID of the guild that owns the territory the given player is
     * currently standing in, or {@code -1} if the player is not in any owned territory.
     *
     * <p>Uses the zone-presence snapshot updated every 10 s by TerritoryManager.
     * Safe to call on the main thread.</p>
     */
    int getTerritoryOwnerGuildIdAt(UUID playerUuid);

    /**
     * Returns the guild ID the given player belongs to, or {@code -1} if the player
     * has no guild.
     */
    int getPlayerGuildId(UUID playerUuid);

    /**
     * Returns the guild name (used as the tag) for the given player, or {@code null}
     * if the player is not in a guild.
     *
     * <p>WalhallaGuilds does not yet separate name from tag — the guild's
     * display name acts as both.</p>
     */
    String getPlayerGuildTag(UUID playerUuid);
}
