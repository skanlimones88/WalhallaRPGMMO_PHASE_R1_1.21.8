package walhalla.mmo.dungeons.merchant;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.dungeons.TokenManager;

import java.util.List;

public class TokenMerchantGui {

    public static final String TITLE = "§6Token Merchant";
    public static final int SIZE = 27;

    public static final NamespacedKey TIER_KEY = new NamespacedKey("walhalla", "merchant_tier");

    public static final String TAG_T3T4  = "T3T4";
    public static final String TAG_T5T6  = "T5T6";
    public static final String TAG_T7T8  = "T7T8";
    public static final String TAG_CLOSE = "CLOSE";

    public static final int COST_T3T4 = 20;
    public static final int COST_T5T6 = 40;
    public static final int COST_T7T8 = 80;

    private final Plugin plugin;
    private final TokenManager tokenManager;

    public TokenMerchantGui(Plugin plugin, TokenManager tokenManager) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
    }

    public void open(Player player) {
        // Read tokens async, then open on main
        tokenManager.getTokensAsync(player.getUniqueId(), tokens -> {
            if (!player.isOnline()) return;
            Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
            fillFiller(inv);
            inv.setItem(4,  infoItem(tokens));
            inv.setItem(11, offerItem(Material.DIAMOND,          "§eRecipe T3-T4 Pack", COST_T3T4, TAG_T3T4));
            inv.setItem(13, offerItem(Material.EMERALD,          "§aRecipe T5-T6 Pack", COST_T5T6, TAG_T5T6));
            inv.setItem(15, offerItem(Material.NETHERITE_INGOT,  "§5Recipe T7-T8 Pack", COST_T7T8, TAG_T7T8));
            inv.setItem(26, closeItem());
            player.openInventory(inv);
        });
    }

    private void fillFiller(Inventory inv) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) { meta.setDisplayName(" "); pane.setItemMeta(meta); }
        for (int i = 0; i < SIZE; i++) inv.setItem(i, pane);
    }

    private ItemStack infoItem(long tokens) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§fYour balance");
            meta.setLore(List.of("§7" + tokens + " dungeon tokens"));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack offerItem(Material mat, String name, int cost, String tag) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(List.of(
                "§7Cost: §b" + cost + " tokens",
                "§7Click to purchase a random recipe."
            ));
            meta.getPersistentDataContainer().set(TIER_KEY, PersistentDataType.STRING, tag);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack closeItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§cClose");
            meta.getPersistentDataContainer().set(TIER_KEY, PersistentDataType.STRING, TAG_CLOSE);
            item.setItemMeta(meta);
        }
        return item;
    }
}
