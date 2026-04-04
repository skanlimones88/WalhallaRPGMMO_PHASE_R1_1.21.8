package walhalla.mmo.events.listeners;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.integration.IntegrationBus;

import java.util.List;
import java.util.Locale;

/**
 * Bridges EliteMobs kills into Walhalla objective channels.
 */
public class EliteMobObjectiveListener implements Listener {

    private static final List<String> ELITE_METADATA_KEYS = List.of(
        "EliteMobs", "elite_mob", "elite", "EliteMobLevel", "elitemobs_level"
    );

    public EliteMobObjectiveListener() {}

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        if (!Bukkit.getPluginManager().isPluginEnabled("EliteMobs")) return;
        if (!isLikelyEliteMob(event.getVictim())) return;

        IntegrationBus.fireDailyObjectiveIncrement(event.getKiller().getUniqueId(), "WORLD_EVENT", 1);
        IntegrationBus.fireQuestProgress(event.getKiller().getUniqueId(), "KILL_BOSS", "elite_mob", 1);
    }

    private boolean isLikelyEliteMob(LivingEntity entity) {
        for (String key : ELITE_METADATA_KEYS) {
            if (entity.hasMetadata(key)) return true;
        }
        for (String tag : entity.getScoreboardTags()) {
            if (tag == null) continue;
            String t = tag.toLowerCase(Locale.ROOT);
            if (t.contains("elite") || t.contains("elitemob")) return true;
        }
        String name = entity.getCustomName();
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("elite")) return true;
        }
        return false;
    }
}
