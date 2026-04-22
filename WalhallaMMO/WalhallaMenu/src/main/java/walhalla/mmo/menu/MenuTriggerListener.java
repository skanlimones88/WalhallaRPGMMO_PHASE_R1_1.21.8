package walhalla.mmo.menu;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Manages the permanent menu trigger item in hotbar slot 8.
 *
 * - Gives it on join and respawn if missing.
 * - Right-click with it → opens MainMenuGui.
 * - Cancels drops and inventory moves of the item.
 */
public class MenuTriggerListener implements Listener {

    private final MenuTriggerItem triggerItem;

    public MenuTriggerListener(MenuTriggerItem triggerItem) {
        this.triggerItem = triggerItem;
    }

    // ── Give on join / respawn ────────────────────────────────────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        ensureTriggerItem(player);

        // 2s delay so profile loads async, then open branch selector if needed
        player.getServer().getScheduler().runTaskLater(
            player.getServer().getPluginManager().getPlugin("WalhallaMenu"),
            () -> {
                if (!player.isOnline()) return;
                try {
                    var profile = walhalla.mmo.core.api.WalhallaAPI.get().getPlayerData().get(player);
                    if (profile != null
                        && !profile.hasBranchesSelected()
                        && profile.isOnboardingComplete()) {
                        BranchSelectionListener.openBranchGui(player);
                    }
                } catch (IllegalStateException ignored) {}
            }, 40L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        // Scheduled 1 tick later so inventory is ready after respawn
        e.getPlayer().getServer().getScheduler().runTaskLater(
            e.getPlayer().getServer().getPluginManager().getPlugin("WalhallaMenu"),
            () -> ensureTriggerItem(e.getPlayer()), 1L);
    }

    private void ensureTriggerItem(Player player) {
        var inv = player.getInventory();
        ItemStack slot = inv.getItem(MenuTriggerItem.HOTBAR_SLOT);
        if (triggerItem.isTrigger(slot)) return;

        // Never silently delete the player's item (legendary weapon, mod chip,
        // quest item, etc). Try to relocate it to any empty slot first.
        if (slot != null && !slot.getType().isAir()) {
            int empty = inv.firstEmpty();
            if (empty >= 0 && empty != MenuTriggerItem.HOTBAR_SLOT) {
                inv.setItem(empty, slot);
            } else {
                // Inventory is full — drop as a last resort. The trigger item
                // cannot coexist with a full inventory, but at least the item
                // is recoverable on the ground instead of being deleted outright.
                player.getWorld().dropItemNaturally(player.getLocation(), slot);
            }
        }
        inv.setItem(MenuTriggerItem.HOTBAR_SLOT, triggerItem.create());
    }

    // ── Right-click → open menu ───────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!triggerItem.isTrigger(e.getItem())) return;

        e.setCancelled(true);
        MainMenuGui.build(e.getPlayer()).open(e.getPlayer());
    }

    // ── Prevent drop ─────────────────────────────────────────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (triggerItem.isTrigger(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
        }
    }

    // ── Prevent moving out of slot ────────────────────────────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;

        // Cancel if clicking ON the trigger item
        if (triggerItem.isTrigger(e.getCurrentItem())) {
            e.setCancelled(true);
            return;
        }
        // Cancel if moving something INTO slot 8 in the player inventory
        int rawSlot = e.getRawSlot();
        // Player inventory hotbar slots 36-44 map to hotbar 0-8; slot 44 = hotbar 8
        if (rawSlot == 44 && e.getWhoClicked().getOpenInventory().getType()
                == org.bukkit.event.inventory.InventoryType.CRAFTING) {
            e.setCancelled(true);
        }
    }
}
