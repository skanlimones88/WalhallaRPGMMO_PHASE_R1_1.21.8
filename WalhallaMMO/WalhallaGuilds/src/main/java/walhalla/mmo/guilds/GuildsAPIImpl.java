package walhalla.mmo.guilds;

import walhalla.mmo.core.api.GuildsAPI;
import walhalla.mmo.guilds.model.Guild;

import java.util.UUID;

/**
 * Bridges WalhallaGuilds internals to the cross-module GuildsAPI contract.
 * Registered into WalhallaAPI on WalhallaGuilds enable.
 */
public class GuildsAPIImpl implements GuildsAPI {

    private final GuildManager guildManager;
    private final TerritoryManager territoryManager;

    public GuildsAPIImpl(GuildManager guildManager, TerritoryManager territoryManager) {
        this.guildManager = guildManager;
        this.territoryManager = territoryManager;
    }

    @Override
    public int getTerritoryOwnerGuildIdAt(UUID playerUuid) {
        return territoryManager.getTerritoryOwnerGuildIdAt(playerUuid);
    }

    @Override
    public int getPlayerGuildId(UUID playerUuid) {
        Guild guild = guildManager.getGuildOf(playerUuid);
        return guild != null ? guild.getId() : -1;
    }

    @Override
    public String getPlayerGuildTag(UUID playerUuid) {
        Guild guild = guildManager.getGuildOf(playerUuid);
        return guild != null ? guild.getName() : null;
    }
}
