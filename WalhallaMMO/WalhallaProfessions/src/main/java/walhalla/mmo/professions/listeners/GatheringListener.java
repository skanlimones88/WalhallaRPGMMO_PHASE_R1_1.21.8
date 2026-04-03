package walhalla.mmo.professions.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerFishEvent;
import walhalla.mmo.professions.managers.ProfessionXPManager;

public class GatheringListener implements Listener {

    private final ProfessionXPManager xpManager;

    public GatheringListener(ProfessionXPManager xpManager) {
        this.xpManager = xpManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        xpManager.onBlockBreak(player, event.getBlock().getType());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        xpManager.onFishCatch(event.getPlayer());
    }
}
