package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonSession;

import java.util.List;

public class DungeonListener implements Listener {

    private final DungeonManager dungeonManager;
    private final KeyDropManager keyDropManager;
    private final DungeonPortalManager portalManager;

    public DungeonListener(DungeonManager dungeonManager, KeyDropManager keyDropManager, DungeonPortalManager portalManager) {
        this.dungeonManager = dungeonManager;
        this.keyDropManager = keyDropManager;
        this.portalManager = portalManager;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        dungeonManager.removePlayerFromSession(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        DungeonSession session = dungeonManager.getSessionOf(event.getPlayer().getUniqueId());
        if (session == null) return;
        if (session.getDef().getMode() == DungeonMode.CITY_TOWER) {
            dungeonManager.failTowerSession(session.getSessionId(), event.getPlayer().getName() + " died");
        } else {
            dungeonManager.removePlayerFromSession(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        // Block click directly on portal blocks.
        if ((event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.LEFT_CLICK_BLOCK)
            && event.getClickedBlock() != null) {
            if (portalManager.handleInteract(event.getPlayer(), event.getClickedBlock())) {
                event.setCancelled(true);
                return;
            }
        }

        // Air click near portal mouth still triggers entry.
        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_AIR) {
            if (portalManager.handleProximity(event.getPlayer(), event.getPlayer().getLocation())) {
                event.setCancelled(true);
                return;
            }
        }

        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = event.getItem();
        if (!DungeonKey.isKey(hand)) return;
        String dungeonId = DungeonKey.getDungeonId(hand);
        if (dungeonId == null || dungeonId.isBlank()) return;

        List<org.bukkit.entity.Player> party = dungeonManager.resolvePartyMembers(event.getPlayer());
        boolean adminBypass = event.getPlayer().hasPermission("walhalla.admin") || event.getPlayer().isOp();
        DungeonManager.StartResult result = dungeonManager.startSession(event.getPlayer(), dungeonId, party, adminBypass);
        if (result == DungeonManager.StartResult.OK) {
            event.setCancelled(true);
            for (org.bukkit.entity.Player member : party) {
                member.sendMessage("\u00A7aKey activated: \u00A7e" + dungeonId);
            }
        } else {
            event.getPlayer().sendMessage("\u00A7cUnable to use key: " + result.name());
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
            && event.getFrom().getBlockY() == event.getTo().getBlockY()
            && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        portalManager.handleProximity(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!dungeonManager.isBuildLocked(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage("\u00A7cThis dungeon map is indestructible.");
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!dungeonManager.isBuildLocked(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage("\u00A7cBuilding is disabled in this dungeon.");
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        if (event.blockList().isEmpty()) return;
        event.blockList().removeIf(block -> dungeonManager.isIndestructibleDungeonLocation(block.getLocation()));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!"Tower Decision".equals(event.getView().getTitle())) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof org.bukkit.entity.Player player)) return;
        if (!dungeonManager.isTowerDecisionPendingForLeader(player.getUniqueId())) return;

        if (event.getRawSlot() == 3) {
            dungeonManager.decideTower(player.getUniqueId(), true);
            player.closeInventory();
        } else if (event.getRawSlot() == 5) {
            dungeonManager.decideTower(player.getUniqueId(), false);
            player.closeInventory();
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!"Tower Decision".equals(event.getView().getTitle())) return;
        if (!(event.getPlayer() instanceof org.bukkit.entity.Player player)) return;
        if (!dungeonManager.isTowerDecisionPendingForLeader(player.getUniqueId())) return;
        Bukkit.getScheduler().runTaskLater(
            JavaPlugin.getProvidingPlugin(DungeonListener.class),
            () -> dungeonManager.decideTower(player.getUniqueId(), false),
            1L
        );
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.LivingEntity le)) return;
        if (dungeonManager.isTrackedDungeonMob(le.getUniqueId())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            dungeonManager.handleEncounterMobDeath(le);
            return;
        }

        ItemStack key = keyDropManager.tryDropKey(le);
        if (key != null) event.getDrops().add(key);
    }
}
