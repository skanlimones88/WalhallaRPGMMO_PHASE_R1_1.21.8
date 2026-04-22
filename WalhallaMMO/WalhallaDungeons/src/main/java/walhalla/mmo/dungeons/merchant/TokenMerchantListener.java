package walhalla.mmo.dungeons.merchant;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.dungeons.TokenManager;

public class TokenMerchantListener implements Listener {

    private final Plugin plugin;
    private final TokenManager tokenManager;
    private final TokenMerchantGui gui;

    public TokenMerchantListener(Plugin plugin, TokenManager tokenManager, TokenMerchantGui gui) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
        this.gui = gui;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!TokenMerchantGui.TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);   // lock the whole GUI
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack current = event.getCurrentItem();
        if (current == null) return;
        ItemMeta meta = current.getItemMeta();
        if (meta == null) return;
        String tag = meta.getPersistentDataContainer()
            .get(TokenMerchantGui.TIER_KEY, PersistentDataType.STRING);
        if (tag == null) return;

        if (TokenMerchantGui.TAG_CLOSE.equals(tag)) {
            player.closeInventory();
            return;
        }

        int cost = switch (tag) {
            case TokenMerchantGui.TAG_T3T4 -> TokenMerchantGui.COST_T3T4;
            case TokenMerchantGui.TAG_T5T6 -> TokenMerchantGui.COST_T5T6;
            case TokenMerchantGui.TAG_T7T8 -> TokenMerchantGui.COST_T7T8;
            default -> -1;
        };
        if (cost < 0) return;

        int tierLow  = switch (tag) {
            case TokenMerchantGui.TAG_T3T4 -> 3;
            case TokenMerchantGui.TAG_T5T6 -> 5;
            default /* T7T8 */              -> 7;
        };
        int tierHigh = tierLow + 1;

        purchaseAsync(player, tag, cost, tierLow, tierHigh);
    }

    /**
     * Prevent shift-dragging items into the GUI.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!TokenMerchantGui.TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);
    }

    private void purchaseAsync(Player player, String tag, int cost, int tierLow, int tierHigh) {
        // Close immediately to prevent double-click race
        player.closeInventory();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean spent = tokenManager.spendTokens(player.getUniqueId(), cost);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!spent) {
                    player.sendMessage("§cNot enough tokens — you need " + cost + ".");
                    return;
                }
                String recipeId = grantRandomRecipe(player, tierLow, tierHigh);
                if (recipeId == null) {
                    // Refund on grant failure
                    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                        tokenManager.rewardDirect(player, 0, cost, "merchant_refund:" + tag);
                    });
                    player.sendMessage("§cCould not grant recipe — tokens refunded.");
                    return;
                }
                player.sendMessage("§aUnlocked recipe §e" + recipeId + " §a(-§b" + cost + " tokens§a).");
            });
        });
    }

    /**
     * Grants a random recipe in [tierLow..tierHigh]. Returns the recipe ID or null on failure.
     *
     * Integration point: WalhallaAPI.get().getProfessions() must expose:
     *   - pickRandomRecipeInTierRange(int lo, int hi, UUID playerUuid) -> String  (null if none left)
     *   - unlockRecipe(Player player, String recipeId) -> boolean
     *
     * If either method is missing, ADD stubs to WalhallaProfessions API that log
     * "TODO: wire merchant grant" and return null. Don't ship a broken flow.
     */
    private String grantRandomRecipe(Player player, int tierLow, int tierHigh) {
        try {
            var prof = walhalla.mmo.core.api.WalhallaAPI.get().getProfessions();
            if (prof == null) {
                plugin.getLogger().warning("Token merchant: Professions API not available");
                return null;
            }
            String recipeId = prof.pickRandomRecipeInTierRange(tierLow, tierHigh, player.getUniqueId());
            if (recipeId == null) return null;
            boolean ok = prof.unlockRecipe(player, recipeId);
            return ok ? recipeId : null;
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("Token merchant: recipe grant failed — " + e.getMessage());
            return null;
        }
    }
}
