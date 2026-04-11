package walhalla.mmo.professions.listeners;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import walhalla.mmo.core.api.i18n.GameplayI18n;
import walhalla.mmo.professions.crafting.CraftingService;
import walhalla.mmo.professions.gui.CraftingGui;

public final class CraftingStationListener implements Listener {

    private final CraftingService craftingService;
    private final CraftingGui craftingGui;

    public CraftingStationListener(CraftingService craftingService, CraftingGui craftingGui) {
        this.craftingService = craftingService;
        this.craftingGui = craftingGui;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }

        Player player = event.getPlayer();
        Material clicked = block.getType();

        // Keep vanilla behavior available for advanced workflows.
        if (player.isSneaking()) {
            return;
        }

        if (clicked == Material.CRAFTING_TABLE) {
            event.setCancelled(true);
            craftingGui.openStations(player, null, 0);
            player.sendActionBar(Component.text(GameplayI18n.text(player, "crafting.station.vanilla_hint")));
            return;
        }

        String stationId = craftingService.getStationForBlock(clicked);
        if (stationId == null) {
            return;
        }

        event.setCancelled(true);
        craftingGui.openRecipes(player, stationId, 0);
    }
}
