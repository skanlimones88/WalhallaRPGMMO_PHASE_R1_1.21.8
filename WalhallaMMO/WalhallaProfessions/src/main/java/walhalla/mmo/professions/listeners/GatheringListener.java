package walhalla.mmo.professions.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import walhalla.mmo.professions.managers.ProfessionXPManager;
import walhalla.mmo.professions.managers.ProfessionResourceDropManager;

public class GatheringListener implements Listener {

    private final ProfessionXPManager xpManager;
    private final ProfessionResourceDropManager dropManager;

    public GatheringListener(ProfessionXPManager xpManager, ProfessionResourceDropManager dropManager) {
        this.xpManager = xpManager;
        this.dropManager = dropManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        xpManager.onBlockBreak(player, event.getBlock().getType());
        dropManager.onBlockBreak(player, event.getBlock().getType(), event.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player player = event.getPlayer();
        xpManager.onFishCatch(player);
        dropManager.onFishCatch(player, player.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        dropManager.onMobKill(killer, event.getEntityType(), event.getEntity().getLocation());
    }
}
