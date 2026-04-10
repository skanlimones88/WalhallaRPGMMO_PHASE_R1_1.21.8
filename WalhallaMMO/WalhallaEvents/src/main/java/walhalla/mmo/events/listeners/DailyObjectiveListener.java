package walhalla.mmo.events.listeners;

import walhalla.mmo.events.daily.DailyObjectiveManager;
import walhalla.mmo.events.daily.DailyObjectiveType;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;

import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.EnumSet;
import java.util.Set;

public class DailyObjectiveListener implements Listener {

    private static final NamespacedKey WORLD_BOSS_KEY = new NamespacedKey("walhalla", "world_boss");

    private static final Set<Material> RESOURCE_BLOCKS = EnumSet.of(
        // Ores
        Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
        Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
        Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
        Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
        // Logs (any wood)
        Material.OAK_LOG, Material.SPRUCE_LOG, Material.BIRCH_LOG,
        Material.JUNGLE_LOG, Material.ACACIA_LOG, Material.DARK_OAK_LOG,
        Material.CHERRY_LOG, Material.MANGROVE_LOG
    );

    private final DailyObjectiveManager dailyManager;

    public DailyObjectiveListener(DailyObjectiveManager dailyManager) {
        this.dailyManager = dailyManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent event) {
        if (event.getVictim().getPersistentDataContainer().has(WORLD_BOSS_KEY, PersistentDataType.BYTE)) {
            return;
        }
        dailyManager.progress(event.getKiller().getUniqueId(), DailyObjectiveType.KILL_MOBS, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!RESOURCE_BLOCKS.contains(event.getBlock().getType())) return;
        dailyManager.progress(event.getPlayer().getUniqueId(), DailyObjectiveType.GATHER, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        dailyManager.progress(event.getPlayer().getUniqueId(), DailyObjectiveType.GATHER, 1);
    }
}
