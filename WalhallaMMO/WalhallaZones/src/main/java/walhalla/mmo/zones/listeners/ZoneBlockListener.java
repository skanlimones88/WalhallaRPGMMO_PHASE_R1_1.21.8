package walhalla.mmo.zones.listeners;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.ZoneManager;
import walhalla.mmo.zones.util.ProtectedHarvestRules;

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
    public void onInteract(PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        Player player = event.getPlayer();
        if (clicked == null || canBypass(player)) return;

        Zone zone = zoneManager.getZone(clicked.getLocation());
        if (zone == null) return;

        if (zone.isPropertyZone() && PRIVATE_INTERACTABLES.contains(clicked.getType())) {
            if (!zoneManager.canInteractPrivateProperty(player, zone)) {
                event.setCancelled(true);
                player.sendActionBar("§c✗ Propiedad privada.");
                return;
            }
        }

        if (!zoneManager.canInteractPublic(player, clicked.getLocation())) {
            event.setCancelled(true);
            player.sendActionBar("§cNo puedes interactuar aquí.");
        }
    }

    private boolean canBypass(Player player) {
        return player != null
                && player.hasPermission(ADMIN_PERM)
                && player.getGameMode() == GameMode.CREATIVE;
    }
}
