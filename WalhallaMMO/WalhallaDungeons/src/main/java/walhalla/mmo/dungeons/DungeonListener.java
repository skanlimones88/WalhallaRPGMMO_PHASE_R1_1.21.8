package walhalla.mmo.dungeons;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

public class DungeonListener implements Listener {

    private final DungeonManager dungeonManager;
    private final KeyDropManager keyDropManager;

    public DungeonListener(DungeonManager dungeonManager, KeyDropManager keyDropManager) {
        this.dungeonManager = dungeonManager;
        this.keyDropManager = keyDropManager;
    }

    /** Remove player from their active session when they disconnect. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        dungeonManager.removePlayerFromSession(event.getPlayer().getUniqueId());
    }

    /** Chance to drop a dungeon key from elite mobs. */
    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.LivingEntity le)) return;
        dungeonManager.handleEncounterMobDeath(le);
        ItemStack key = keyDropManager.tryDropKey(le);
        if (key != null) event.getDrops().add(key);
    }
}
