package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class HerbalistShopService {

    public record PurchaseResult(boolean success, String message) {
    }

    public record SaleResult(boolean success, String message, long totalWcoin, int totalItems) {
    }

    private final HerbalistShopConfig config;
    private final Map<UUID, String> activeProfiles = new ConcurrentHashMap<>();

    public HerbalistShopService(HerbalistShopConfig config) {
        this.config = config;
    }

    public boolean canUseShop(Player player) {
        if (!config.requireHerbalistBranch()) {
            return true;
        }
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        return profile != null && profile.hasBranch(Branch.DON_HIERBAS);
    }

    public String getBranchRestrictionMessage() {
        return "§cEste boticario solo comercia con aventureros del §aDon de Hierbas§c.";
    }

    public String activateProfile(Player player, String profileId) {
        String resolved = config.resolveProfileId(profileId);
        activeProfiles.put(player.getUniqueId(), resolved);
        return resolved;
    }

    public void clearSession(Player player) {
        if (player != null) {
            activeProfiles.remove(player.getUniqueId());
        }
    }

    public TierProfile getActiveProfile(Player player) {
        String id = player == null ? config.getDefaultProfileId() : activeProfiles.get(player.getUniqueId());
        return config.getProfile(id);
    }

    public String getActiveProfileLabel(Player player) {
        TierProfile profile = getActiveProfile(player);
        return profile.displayName() + " (" + profile.rangeLabel() + ")";
    }

    public List<Material> getBuyableMaterials() {
        return getBuyableMaterials(null);
    }

    public List<Material> getBuyableMaterials(Player player) {
        TierProfile profile = getActiveProfile(player);
        return config.getBuyableMaterials().stream()
            .filter(material -> profile.allows(config.getMaterialTier(material)))
            .sorted(Comparator.comparing(Enum::name))
            .toList();
    }

    public long getBuyPrice(Material material) {
        return config.getBuyPrice(material);
    }

    public List<HerbalistShopConfig.PotionProduct> getPotionProducts() {
        return getPotionProducts(null);
    }

    public List<HerbalistShopConfig.PotionProduct> getPotionProducts(Player player) {
        TierProfile profile = getActiveProfile(player);
        return config.getPotionProducts().stream()
            .filter(product -> profile.allows(product.tier()))
            .toList();
    }

    public PurchaseResult purchaseMaterial(Player player, Material material) {
        if (material == null) {
            return new PurchaseResult(false, "§cMaterial invalido.");
        }
        if (!canUseShop(player)) {
            return new PurchaseResult(false, getBranchRestrictionMessage());
        }
        long price = config.getBuyPrice(material);
        if (price < 0L) {
            return new PurchaseResult(false, "§cEse material no esta a la venta en este puesto.");
        }
        if (!getActiveProfile(player).allows(config.getMaterialTier(material))) {
            return new PurchaseResult(false, "§cEste vendedor no ofrece ese tier de material.");
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo tienes WCOIN suficientes. Coste: §6" + price + " WCOIN§c.");
        }
        if (firstFreeSlot(player.getInventory()) == -1) {
            return new PurchaseResult(false, "§cTu inventario esta lleno.");
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo se pudo descontar el WCOIN. Intentalo de nuevo.");
        }

        ItemStack item = new ItemStack(material);
        if (!player.getInventory().addItem(item).isEmpty()) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, price);
            return new PurchaseResult(false, "§cNo habia espacio suficiente en tu inventario.");
        }
        return new PurchaseResult(true, "§aCompraste §f" + prettyMaterial(material) + " §apor §6" + price + " WCOIN§a.");
    }

    public PurchaseResult purchasePotion(Player player, HerbalistShopConfig.PotionProduct product) {
        if (product == null) {
            return new PurchaseResult(false, "§cPocion invalida.");
        }
        if (!canUseShop(player)) {
            return new PurchaseResult(false, getBranchRestrictionMessage());
        }
        if (!getActiveProfile(player).allows(product.tier())) {
            return new PurchaseResult(false, "§cEste vendedor no ofrece ese tier de pocion.");
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, product.price())) {
            return new PurchaseResult(false, "§cNo tienes WCOIN suficientes. Coste: §6" + product.price() + " WCOIN§c.");
        }
        if (firstFreeSlot(player.getInventory()) == -1) {
            return new PurchaseResult(false, "§cTu inventario esta lleno.");
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, product.price())) {
            return new PurchaseResult(false, "§cNo se pudo descontar el WCOIN. Intentalo de nuevo.");
        }

        ItemStack potion = createPotionItem(product);
        if (!player.getInventory().addItem(potion).isEmpty()) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, product.price());
            return new PurchaseResult(false, "§cNo habia espacio suficiente en tu inventario.");
        }
        return new PurchaseResult(true, "§aCompraste §f" + stripColor(product.displayName()) + " §apor §6" + product.price() + " WCOIN§a.");
    }

    public HerbalistSaleQuote quoteHeldItem(Player player) {
        return quoteItem(player.getInventory().getItemInMainHand());
    }

    public HerbalistSaleQuote quoteSelected(Player player, Set<Integer> selectedSlots) {
        if (selectedSlots == null || selectedSlots.isEmpty()) {
            return HerbalistSaleQuote.notSellable("§7No has marcado ningun ingrediente para vender.");
        }
        PlayerInventory inv = player.getInventory();
        long total = 0L;
        int items = 0;
        int stacks = 0;
        int ignored = 0;
        ItemStack example = null;
        for (Integer slot : selectedSlots) {
            if (slot == null || slot < 0 || slot >= inv.getStorageContents().length) {
                ignored++;
                continue;
            }
            HerbalistSaleQuote quote = quoteItem(inv.getStorageContents()[slot]);
            if (!quote.sellable()) {
                ignored++;
                continue;
            }
            total += quote.totalWcoin();
            items += quote.totalItems();
            stacks += 1;
            if (example == null) {
                example = inv.getStorageContents()[slot].clone();
            }
        }
        if (stacks == 0) {
            return HerbalistSaleQuote.notSellable("§7La seleccion no contiene ingredientes que compre Don Hierbas.");
        }
        String description = "§7Cesta botanica: §f" + stacks + " stacks §8/ §f" + items + " objetos";
        if (ignored > 0) {
            description += " §8(§7" + ignored + " ignorados§8)";
        }
        return new HerbalistSaleQuote(true, "", total, items, stacks, example, description);
    }

    public SaleResult sellHeldItem(Player player) {
        PlayerInventory inv = player.getInventory();
        HerbalistSaleQuote quote = quoteItem(inv.getItemInMainHand());
        if (!quote.sellable()) {
            return new SaleResult(false, quote.reason(), 0L, 0);
        }
        inv.setItemInMainHand(null);
        WalhallaAPI.get().getEconomy().depositWcoin(player, quote.totalWcoin());
        return new SaleResult(
            true,
            "§aVendiste §f" + quote.totalItems() + "§a ingrediente(s) por §6" + quote.totalWcoin() + " WCOIN§a.",
            quote.totalWcoin(),
            quote.totalItems()
        );
    }

    public SaleResult sellSelected(Player player, Set<Integer> selectedSlots) {
        if (selectedSlots == null || selectedSlots.isEmpty()) {
            return new SaleResult(false, "§7No has marcado ningun ingrediente en la cesta.", 0L, 0);
        }
        PlayerInventory inv = player.getInventory();
        long total = 0L;
        int items = 0;
        int soldStacks = 0;
        for (Integer slot : selectedSlots) {
            if (slot == null || slot < 0 || slot >= inv.getStorageContents().length) {
                continue;
            }
            HerbalistSaleQuote quote = quoteItem(inv.getStorageContents()[slot]);
            if (!quote.sellable()) {
                continue;
            }
            inv.setItem(slot, null);
            total += quote.totalWcoin();
            items += quote.totalItems();
            soldStacks += 1;
        }
        if (soldStacks == 0) {
            return new SaleResult(false, "§7La cesta ya no contiene ingredientes vendibles.", 0L, 0);
        }
        WalhallaAPI.get().getEconomy().depositWcoin(player, total);
        return new SaleResult(
            true,
            "§aVendiste tu cesta botanica: §f" + soldStacks + " stacks§a por §6" + total + " WCOIN§a.",
            total,
            items
        );
    }

    public HerbalistSaleQuote quoteItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return HerbalistSaleQuote.notSellable("§7No llevas ningun ingrediente vendible en la mano.");
        }
        long unitValue = config.getSellValue(item.getType());
        if (unitValue < 0L) {
            return HerbalistSaleQuote.notSellable("§7Don Hierbas no compra ese objeto.");
        }
        long total = unitValue * item.getAmount();
        return new HerbalistSaleQuote(
            true,
            "",
            total,
            item.getAmount(),
            1,
            item.clone(),
            prettyMaterial(item.getType()) + " §8x" + item.getAmount()
        );
    }

    public ItemStack createPotionItem(HerbalistShopConfig.PotionProduct product) {
        ItemStack item = new ItemStack(product.material());
        ItemMeta baseMeta = item.getItemMeta();
        if (!(baseMeta instanceof PotionMeta meta)) {
            return item;
        }
        if (product.basePotionType() != null) {
            meta.setBasePotionType(product.basePotionType());
        }
        if (product.customEffectType() != null) {
            meta.addCustomEffect(
                new PotionEffect(product.customEffectType(), product.customEffectDurationSeconds() * 20, product.customEffectAmplifier()),
                true
            );
        }
        meta.setDisplayName(product.displayName());
        List<String> lore = new ArrayList<>(product.description());
        lore.add("§8--------------------");
        lore.add("§6Precio: §f" + product.price() + " WCOIN");
        lore.add("§7Tier: §fT" + product.tier());
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public static String prettyMaterial(Material material) {
        String lower = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = lower.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return out.toString().trim();
    }

    private static int firstFreeSlot(PlayerInventory inventory) {
        ItemStack[] storage = inventory.getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            if (storage[i] == null || storage[i].getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    private static String stripColor(String input) {
        return input == null ? "" : input.replaceAll("§.", "");
    }
}
