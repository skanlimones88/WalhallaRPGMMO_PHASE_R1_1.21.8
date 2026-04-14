package walhalla.mmo.zones.listeners;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import walhalla.mmo.core.api.i18n.GameplayI18n;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.ZoneManager;

import java.util.Set;

public class ZoneBlockListener implements Listener {

    private static final String ADMIN_PERM = "walhalla.admin.build";

    private static final Set<Material> PRIVATE_INTERACTABLES = Set.of(
        Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL,
        Material.FURNACE, Material.BLAST_FURNACE, Material.SMOKER,
        Material.DISPENSER, Material.DROPPER, Material.HOPPER,
        Material.ANVIL, Material.CHIPPED_ANVIL, Material.DAMAGED_ANVIL,
        Material.ENCHANTING_TABLE, Material.BREWING_STAND,
        Material.SHULKER_BOX,
        Material.OAK_DOOR, Material.SPRUCE_DOOR, Material.BIRCH_DOOR,
        Material.JUNGLE_DOOR, Material.ACACIA_DOOR, Material.DARK_OAK_DOOR,
        Material.MANGROVE_DOOR, Material.CHERRY_DOOR, Material.BAMBOO_DOOR,
        Material.CRIMSON_DOOR, Material.WARPED_DOOR, Material.IRON_DOOR,
        Material.OAK_TRAPDOOR, Material.IRON_TRAPDOOR,
        Material.LEVER, Material.STONE_BUTTON, Material.OAK_BUTTON
    );

    private final ZoneManager zoneManager;

    public ZoneBlockListener(ZoneManager zoneManager) {
        this.zoneManager = zoneManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (canBypass(event.getPlayer())) return;
        if (!zoneManager.canBuild(event.getPlayer(), event.getBlock().getLocation(), false)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (canBypass(event.getPlayer())) return;
        if (!zoneManager.canBuild(event.getPlayer(), event.getBlock().getLocation(), true)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (!isProtectedZone(event.getBlock().getLocation())) {
            return;
        }
        Player player = event.getPlayer();
        if (player != null && canBypass(player)) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (isProtectedZone(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        Material newType = event.getNewState().getType();
        if (newType != Material.FIRE && newType != Material.SOUL_FIRE) {
            return;
        }
        if (isProtectedZone(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        Material source = event.getBlock().getType();
        if (source != Material.LAVA && source != Material.WATER) {
            return;
        }
        if (isProtectedZone(event.getToBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> isProtectedZone(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> isProtectedZone(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        Player player = event.getPlayer();
        if (clicked == null || canBypass(player)) return;

        Zone zone = zoneManager.getZone(clicked.getLocation());
        if (zone == null) return;

        if (zone.isPropertyZone() && PRIVATE_INTERACTABLES.contains(clicked.getType())) {
            if (!zoneManager.canInteractPrivateProperty(player, zone)) {
                event.setCancelled(true);
                player.sendActionBar(GameplayI18n.text(player, "zones.private_property"));
                return;
            }
        }

        if (!zoneManager.canInteractPublic(player, clicked.getLocation())) {
            event.setCancelled(true);
            player.sendActionBar(GameplayI18n.text(player, "zones.interact_denied"));
        }
    }

    private boolean canBypass(Player player) {
        return player != null
            && player.hasPermission(ADMIN_PERM)
            && player.getGameMode() == GameMode.CREATIVE;
    }

    private boolean isProtectedZone(org.bukkit.Location location) {
        Zone zone = zoneManager.getZone(location);
        if (zone == null) {
            return false;
        }
        ZoneType type = zone.getType();
        // City hard-protection applies only to intramuros.
        return type == ZoneType.INTRAMUROS;
    }
}
