package walhalla.mmo.guilds.managers;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.guilds.GuildManager;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildLevels;

import java.util.UUID;

/**
 * Awards GEXP to guilds when their members perform qualifying actions.
 * Level-up announcements are scheduled on the main thread.
 */
public class GuildXPManager {

    public enum Source {
        DUNGEON_DANGEROUS_CLEAR(50),
        WORLDBOSS_PARTICIPATE(100),
        TERRITORY_CONQUEST(500),
        CRAFT_T6_PLUS(20);

        public final long gexp;
        Source(long g) { this.gexp = g; }
    }

    private final Plugin plugin;
    private final GuildManager guildManager;

    public GuildXPManager(Plugin plugin, GuildManager guildManager) {
        this.plugin = plugin;
        this.guildManager = guildManager;
    }

    /**
     * Award GEXP to the guild of this player (if any).
     * Safe to call from main thread — DB save is scheduled async, announce is scheduled main-thread.
     */
    public void awardForMember(UUID memberUuid, Source source) {
        Guild guild = guildManager.getGuildOf(memberUuid);
        if (guild == null) return;
        long newTotal = guild.addGuildXp(source.gexp);
        int oldLevel = guild.getLevel();
        int newLevel = GuildLevels.levelForXp(newTotal);
        if (newLevel > oldLevel) {
            guild.setLevel(newLevel);
            announceLevelUp(guild, newLevel);
        }
        guildManager.persistAsync(guild);
    }

    private void announceLevelUp(Guild guild, int newLevel) {
        String msg = "§6[Guild] §e" + guild.getName() + " §areached level §6" + newLevel
            + " §a(" + GuildLevels.maxMembersFor(newLevel) + " members cap).";
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID m : guild.getMembers().keySet()) {
                var online = Bukkit.getPlayer(m);
                if (online != null) online.sendMessage(msg);
            }
        });
    }
}
