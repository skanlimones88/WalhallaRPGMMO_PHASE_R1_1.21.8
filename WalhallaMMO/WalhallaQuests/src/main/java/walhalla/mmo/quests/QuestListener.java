package walhalla.mmo.quests;

import walhalla.mmo.quests.model.ObjectiveType;
import walhalla.mmo.core.api.events.QuestProgressEvent;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.EnumSet;
import java.util.Set;

public class QuestListener implements Listener {

    private static final Set<Material> GATHERABLE = EnumSet.of(
        Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
        Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
        Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
        Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
        Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
        Material.OAK_LOG, Material.SPRUCE_LOG, Material.BIRCH_LOG,
        Material.JUNGLE_LOG, Material.ACACIA_LOG, Material.DARK_OAK_LOG,
        Material.STONE, Material.COBBLESTONE, Material.GRAVEL, Material.SAND
    );

    private final QuestManager questManager;

    public QuestListener(QuestManager questManager) {
        this.questManager = questManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        Player player = e.getPlayer();
        Material mat = e.getBlock().getType();
        if (!GATHERABLE.contains(mat)) return;
        questManager.progressAsync(player.getUniqueId(), ObjectiveType.GATHER_ITEM, mat.name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onQuestProgress(QuestProgressEvent event) {
        ObjectiveType type;
        try {
            type = ObjectiveType.valueOf(event.getTypeName());
        } catch (IllegalArgumentException ex) {
            return;
        }
        // KILL_MOB is owned by QuestMobKillListener (via WalhallaMobKillEvent). Processing
        // it here as well would double-count kills any time a bridge emits both events.
        if (type == ObjectiveType.KILL_MOB) return;
        questManager.progressAsync(
            event.getPlayerUuid(),
            type,
            event.getTargetId(),
            event.getAmount()
        );
    }
}
