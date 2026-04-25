package walhalla.mmo.weapons;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public class WeaponRefreshListener implements Listener {

    private final WeaponItem weaponItem;

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
        justification = "Listeners share plugin-owned services for the plugin lifetime.")
    public WeaponRefreshListener(WeaponItem weaponItem) {
        this.weaponItem = weaponItem;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        WalhallaWeaponsPlugin plugin = WalhallaWeaponsPlugin.getInstance();
        if (plugin == null || !plugin.isEnabled()) return;

        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> refreshInventory(player), 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        try {
            ItemStack stack = event.getPlayer().getInventory().getItem(event.getNewSlot());
            refresh(stack);
        } catch (RuntimeException ignored) {
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != player.getInventory()) return;

        refresh(event.getCursor());
        refresh(event.getCurrentItem());
    }

    private void refreshInventory(Player player) {
        try {
            if (!player.isOnline()) return;
            PlayerInventory inventory = player.getInventory();
            ItemStack[] contents = inventory.getContents();
            if (contents != null) {
                for (ItemStack stack : contents) {
                    refresh(stack);
                }
            }
            refresh(inventory.getItemInOffHand());
            refresh(inventory.getItemInMainHand());
        } catch (RuntimeException ignored) {
        }
    }

    private void refresh(ItemStack stack) {
        if (stack == null) return;
        try {
            weaponItem.refreshIfStale(stack);
        } catch (RuntimeException ignored) {
        }
    }
}
