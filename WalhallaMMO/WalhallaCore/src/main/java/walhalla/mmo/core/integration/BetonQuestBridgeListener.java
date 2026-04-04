package walhalla.mmo.core.integration;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.api.events.QuestProgressEvent;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Generic command bridge for BetonQuest (or any command-driven quest engine).
 *
 * <p>Instead of hard-coding one quest plugin API, this emits configurable command
 * templates on key integration events. Operators can map these commands to
 * BetonQuest tags/objectives/events without code changes.</p>
 */
public class BetonQuestBridgeListener implements Listener {

    private final JavaPlugin plugin;
    private final List<String> mobKillCommands;
    private final List<String> questProgressCommands;

    public BetonQuestBridgeListener(JavaPlugin plugin, FileConfiguration config) {
        this.plugin = plugin;
        this.mobKillCommands = config.getStringList("integrations.betonquest.mob-kill-commands");
        this.questProgressCommands = config.getStringList("integrations.betonquest.quest-progress-commands");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        if (mobKillCommands.isEmpty()) return;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("player", event.getKiller().getName());
        ctx.put("player_uuid", event.getKiller().getUniqueId().toString());
        ctx.put("mob_type", event.getVictimType().name());
        ctx.put("weapon_key", safe(event.getWeaponKey()));
        ctx.put("branch", event.getBranch() == null ? "" : event.getBranch().name());
        ctx.put("zone_id", safe(event.getZoneId()));
        ctx.put("zone_name", safe(event.getZoneName()));
        ctx.put("zone_type", safe(event.getZoneType()));
        ctx.put("branch_xp", String.valueOf(event.getBranchXpReward()));
        ctx.put("wcoin", String.valueOf(event.getWcoinReward()));
        ctx.put("world", event.getDeathLocation().getWorld() == null
            ? ""
            : event.getDeathLocation().getWorld().getName());

        int dispatched = TemplateCommands.dispatchAll(mobKillCommands, ctx);
        if (dispatched > 0 && plugin.getConfig().getBoolean("integrations.betonquest.debug-log", false)) {
            plugin.getLogger().info("[BetonBridge] Dispatched " + dispatched
                + " mob-kill command(s) for " + event.getKiller().getName());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuestProgress(QuestProgressEvent event) {
        if (questProgressCommands.isEmpty()) return;
        UUID playerUuid = event.getPlayerUuid();

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("player_uuid", playerUuid.toString());
        ctx.put("type", event.getTypeName());
        ctx.put("target", event.getTargetId());
        ctx.put("amount", String.valueOf(event.getAmount()));

        var player = plugin.getServer().getPlayer(playerUuid);
        ctx.put("player", player == null ? "" : player.getName());

        int dispatched = TemplateCommands.dispatchAll(questProgressCommands, ctx);
        if (dispatched > 0 && plugin.getConfig().getBoolean("integrations.betonquest.debug-log", false)) {
            plugin.getLogger().info("[BetonBridge] Dispatched " + dispatched
                + " quest-progress command(s) for " + playerUuid.toString().toLowerCase(Locale.ROOT));
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
