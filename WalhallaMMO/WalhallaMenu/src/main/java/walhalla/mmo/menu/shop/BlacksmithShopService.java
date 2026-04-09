package walhalla.mmo.menu.shop;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.weapons.WalhallaWeaponsPlugin;
import walhalla.mmo.weapons.model.WeaponDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class BlacksmithShopService {

    public record PurchaseResult(boolean success, String message) {}
    public record SaleResult(boolean success, String message, long totalWcoin, int totalItems) {}
    public record RepairResult(boolean success, String message, long totalWcoin, int repairedItems) {}
    public record RepairQuote(boolean repairable, String reason, long totalWcoin, int repairedItems,
                              ItemStack exampleItem, String description) {
        public static RepairQuote notRepairable(String reason) {
            return new RepairQuote(false, reason, 0L, 0, null, reason);
        }
    }
    public enum RepairSource {
        STORAGE, MAIN_HAND, OFF_HAND, HELMET, CHESTPLATE, LEGGINGS, BOOTS
    }
    public record RepairEntry(RepairSource source, int slot, ItemStack preview, long cost,
                              int missingDurability, int maxDurability, String description) {}

    private final Plugin plugin;
    private final BlacksmithShopConfig config;

    public BlacksmithShopService(Plugin plugin, BlacksmithShopConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public boolean canAccessMarket(Player player, String marketProfile) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return false;

        Set<Branch> required = config.getRequiredBranchesForMarket(marketProfile);
        if (required.isEmpty()) return true;
        for (Branch branch : required) {
            if (profile.hasBranch(branch)) {
                return true;
            }
        }
        return false;
    }

    public String getBranchRestrictionMessage(String marketProfile) {
        return "Â§cEste vendedor atiende solo a ramas: Â§6"
            + config.describeRequiredBranches(marketProfile)
            + "Â§c.";
    }

    public boolean canBuyWarriorGear(Player player) {
        return canAccessMarket(player, getDefaultMarketProfile());
    }

    public String getBranchRestrictionMessage() {
        return getBranchRestrictionMessage(getDefaultMarketProfile());
    }

    public String getDefaultMarketProfile() {
        return config.getDefaultMarketProfile();
    }

    public String resolveMarketProfile(String requestedProfile) {
        return config.resolveMarketProfile(requestedProfile);
    }

    public boolean hasMarketProfile(String profileId) {
        return config.hasMarketProfile(profileId);
    }

    public Set<String> getMarketProfiles() {
        return config.getMarketProfileIds();
    }

    public String getMarketDisplayName(String marketProfile) {
        return config.getMarketDisplayName(marketProfile);
    }

    public Set<String> getAllowedWeaponKeysForMarket(String marketProfile) {
        return config.getAllowedWeaponKeysForMarket(marketProfile);
    }

    public boolean marketHasAnyBuyCatalog(String marketProfile) {
        return config.hasAnyBuyCatalog(marketProfile);
    }

    public List<WeaponDefinition> getAllowedWeaponsFor(String weaponKey) {
        return getAllowedWeaponsFor(weaponKey, null, getDefaultMarketProfile());
    }

    public List<WeaponDefinition> getAllowedWeaponsFor(String weaponKey, String vendorProfile) {
        return getAllowedWeaponsFor(weaponKey, vendorProfile, getDefaultMarketProfile());
    }

    public List<WeaponDefinition> getAllowedWeaponsFor(String weaponKey, String vendorProfile, String marketProfile) {
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons == null
            || weaponKey == null
            || !config.isWeaponKeyAllowedForMarket(marketProfile, weaponKey)) {
            return List.of();
        }
        String resolvedProfile = config.resolveVendorProfile(vendorProfile);
        return weapons.getRegistry().getByWeaponKey(weaponKey).stream()
            .filter(w -> config.getBuyPrice(w.id) >= 0L)
            .filter(w -> config.isTierAllowedForVendor(resolvedProfile, w.tier))
            .sorted(Comparator.comparingInt(w -> w.tier.ordinal()))
            .toList();
    }

    public long getBuyPrice(WeaponDefinition definition) {
        return definition == null ? -1L : config.getBuyPrice(definition.id);
    }

    public PurchaseResult purchase(Player player, WeaponDefinition definition) {
        return purchaseForVendor(player, definition, null, getDefaultMarketProfile());
    }

    public PurchaseResult purchaseForVendor(Player player, WeaponDefinition definition, String vendorProfile) {
        return purchaseForVendor(player, definition, vendorProfile, getDefaultMarketProfile());
    }

    public PurchaseResult purchaseForVendor(Player player, WeaponDefinition definition,
                                            String vendorProfile, String marketProfile) {
        String resolvedProfile = config.resolveVendorProfile(vendorProfile);
        String resolvedMarket = config.resolveMarketProfile(marketProfile);
        if (definition != null && !config.isTierAllowedForVendor(resolvedProfile, definition.tier)) {
            return new PurchaseResult(false,
                "Ã‚Â§cEste vendedor no ofrece equipo " + definition.tier.displayName + "Ã‚Â§c.");
        }
        if (definition == null) {
            return new PurchaseResult(false, "Â§cArma invÃ¡lida.");
        }
        if (!config.isWeaponKeyAllowedForMarket(resolvedMarket, definition.weaponKey)) {
            return new PurchaseResult(false,
                "Â§cEsa arma no pertenece al catálogo de " + config.getMarketDisplayName(resolvedMarket) + "Â§c.");
        }
        if (!canAccessMarket(player, resolvedMarket)) {
            return new PurchaseResult(false, getBranchRestrictionMessage(resolvedMarket));
        }
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons == null) {
            return new PurchaseResult(false, "Â§cWalhallaWeapons no estÃ¡ disponible.");
        }
        long price = config.getBuyPrice(definition.id);
        if (price < 0L) {
            return new PurchaseResult(false, "Â§cEsta arma no estÃ¡ a la venta en este mercado.");
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, price)) {
            return new PurchaseResult(false,
                "Â§cNo tienes WCOIN suficientes. Coste: Â§6" + price + " WCOINÂ§c.");
        }
        if (firstFreeSlot(player.getInventory()) == -1) {
            return new PurchaseResult(false, "Â§cTu inventario estÃ¡ lleno.");
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, price)) {
            return new PurchaseResult(false, "Â§cNo se pudo descontar el WCOIN. IntÃ©ntalo de nuevo.");
        }
        ItemStack created = weapons.getWeaponItem().create(definition);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(created);
        if (!leftovers.isEmpty()) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, price);
            return new PurchaseResult(false, "Â§cNo habÃ­a espacio suficiente en tu inventario.");
        }
        return new PurchaseResult(true,
            "Â§aCompraste Â§f" + definition.displayName + " Â§apor Â§6" + price + " WCOINÂ§a.");
    }

    public String resolveVendorProfile(String requestedProfile) {
        return config.resolveVendorProfile(requestedProfile);
    }

    public boolean hasVendorProfile(String profileId) {
        return config.hasVendorProfile(profileId);
    }

    public Set<String> getVendorProfiles() {
        return config.getVendorProfileIds();
    }

    public String getDefaultVendorProfile() {
        return config.getDefaultVendorProfile();
    }

    public String describeVendorTiers(String profileId) {
        return config.describeVendorTiers(profileId);
    }

    public BlacksmithSaleQuote quoteHeldItem(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        return quoteItem(held);
    }

    public BlacksmithSaleQuote quoteSelected(Player player, Set<Integer> selectedSlots) {
        if (selectedSlots == null || selectedSlots.isEmpty()) {
            return BlacksmithSaleQuote.notSellable("Â§7No has marcado ningÃºn objeto para vender.");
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
            ItemStack item = inv.getStorageContents()[slot];
            BlacksmithSaleQuote quote = quoteItem(item);
            if (!quote.sellable()) {
                ignored++;
                continue;
            }
            total += quote.totalWcoin();
            items += quote.totalItems();
            stacks += 1;
            if (example == null) example = item.clone();
        }
        if (stacks == 0) {
            return BlacksmithSaleQuote.notSellable("Â§7La selecciÃ³n no contiene objetos que el herrero quiera comprar.");
        }
        String description = "Â§7Cesta marcada: Â§f" + stacks + " stacks Â§8/ Â§f" + items + " objetos";
        if (ignored > 0) {
            description += " Â§8(Â§7" + ignored + " ignoradosÂ§8)";
        }
        return new BlacksmithSaleQuote(true, "", total, items, stacks, example, description);
    }

    public SaleResult sellHeldItem(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack held = inv.getItemInMainHand();
        BlacksmithSaleQuote quote = quoteItem(held);
        if (!quote.sellable()) {
            return new SaleResult(false, quote.reason(), 0L, 0);
        }
        inv.setItemInMainHand(null);
        WalhallaAPI.get().getEconomy().depositWcoin(player, quote.totalWcoin());
        return new SaleResult(true,
            "Â§aVendiste Â§f" + quote.totalItems() + "Â§a objeto(s) por Â§6" + quote.totalWcoin() + " WCOINÂ§a.",
            quote.totalWcoin(), quote.totalItems());
    }

    public SaleResult sellSelected(Player player, Set<Integer> selectedSlots) {
        if (selectedSlots == null || selectedSlots.isEmpty()) {
            return new SaleResult(false, "Â§7No has marcado ningÃºn objeto en la cesta.", 0L, 0);
        }
        PlayerInventory inv = player.getInventory();
        long total = 0L;
        int items = 0;
        int soldStacks = 0;
        for (Integer slot : selectedSlots) {
            if (slot == null || slot < 0 || slot >= inv.getStorageContents().length) {
                continue;
            }
            ItemStack item = inv.getStorageContents()[slot];
            BlacksmithSaleQuote quote = quoteItem(item);
            if (!quote.sellable()) continue;
            inv.setItem(slot, null);
            total += quote.totalWcoin();
            items += quote.totalItems();
            soldStacks += 1;
        }
        if (soldStacks == 0) {
            return new SaleResult(false, "Â§7La cesta ya no contiene objetos vendibles.", 0L, 0);
        }
        WalhallaAPI.get().getEconomy().depositWcoin(player, total);
        return new SaleResult(true,
            "Â§aVendiste tu cesta del herrero: Â§f" + soldStacks + " stacksÂ§a por Â§6" + total + " WCOINÂ§a.",
            total, items);
    }

    public BlacksmithSaleQuote quoteItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return BlacksmithSaleQuote.notSellable("Â§7No llevas ningÃºn objeto vendible en la mano.");
        }

        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons != null) {
            Optional<String> weaponId = weapons.getWeaponItem().getWeaponId(item);
            if (weaponId.isPresent()) {
                long buyPrice = config.getBuyPrice(weaponId.get());
                if (buyPrice < 0L) {
                    return BlacksmithSaleQuote.notSellable("Â§7El herrero no acepta esa arma personalizada.");
                }
                long unitValue = Math.max(1L, Math.round(buyPrice * config.getCustomWeaponSellMultiplier()));
                long total = unitValue * item.getAmount();
                String label = weapons.getRegistry().get(weaponId.get())
                    .map(w -> w.displayName)
                    .orElse(weaponId.get());
                return new BlacksmithSaleQuote(true,
                    "",
                    total,
                    item.getAmount(),
                    1,
                    item.clone(),
                    "Â§7" + label + " Â§8x" + item.getAmount());
            }
        }

        long unitValue = config.getMaterialSellValue(item.getType());
        if (unitValue < 0L) {
            return BlacksmithSaleQuote.notSellable("Â§7Ese objeto no tiene valor de recompra en esta forja.");
        }

        long total = unitValue * item.getAmount();
        return new BlacksmithSaleQuote(true,
            "",
            total,
            item.getAmount(),
            1,
            item.clone(),
            prettyMaterial(item.getType()) + " Â§8x" + item.getAmount());
    }

    public boolean repairsEnabled() {
        return config.repairsEnabled();
    }

    public RepairQuote quoteRepairEquipped(Player player) {
        if (!repairsEnabled()) {
            return RepairQuote.notRepairable("Â§7El servicio de reparaciÃ³n estÃ¡ desactivado.");
        }
        List<RepairEntry> entries = getRepairEntries(player, EnumSet.of(
            RepairSource.MAIN_HAND,
            RepairSource.OFF_HAND,
            RepairSource.HELMET,
            RepairSource.CHESTPLATE,
            RepairSource.LEGGINGS,
            RepairSource.BOOTS
        ));
        if (entries.isEmpty()) {
            return RepairQuote.notRepairable("Â§7No llevas equipo daÃ±ado para reparar.");
        }
        long total = entries.stream().mapToLong(RepairEntry::cost).sum();
        ItemStack example = entries.getFirst().preview().clone();
        return new RepairQuote(true, "", total, entries.size(), example,
            "Â§7Equipo equipado reparable: Â§f" + entries.size() + " pieza(s)");
    }

    public List<RepairEntry> getRepairableEntries(Player player) {
        if (!repairsEnabled()) {
            return List.of();
        }
        EnumSet<RepairSource> all = EnumSet.allOf(RepairSource.class);
        List<RepairEntry> entries = new ArrayList<>(getRepairEntries(player, all));
        entries.sort(Comparator
            .comparing((RepairEntry e) -> e.source().ordinal())
            .thenComparing(RepairEntry::cost).reversed());
        return entries;
    }

    public RepairResult repairEquipped(Player player) {
        RepairQuote quote = quoteRepairEquipped(player);
        if (!quote.repairable()) {
            return new RepairResult(false, quote.reason(), 0L, 0);
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, quote.totalWcoin())) {
            return new RepairResult(false,
                "Â§cNo tienes WCOIN suficientes para reparar tu equipo. Coste: Â§6" + quote.totalWcoin() + " WCOINÂ§c.",
                0L, 0);
        }

        List<RepairEntry> entries = getRepairEntries(player, EnumSet.of(
            RepairSource.MAIN_HAND,
            RepairSource.OFF_HAND,
            RepairSource.HELMET,
            RepairSource.CHESTPLATE,
            RepairSource.LEGGINGS,
            RepairSource.BOOTS
        ));
        if (entries.isEmpty()) {
            return new RepairResult(false, "Â§7Ya no llevas equipo daÃ±ado para reparar.", 0L, 0);
        }
        long currentTotal = entries.stream().mapToLong(RepairEntry::cost).sum();
        if (currentTotal <= 0L) {
            return new RepairResult(false, "Â§7No hay coste de reparaciÃ³n vÃ¡lido en este momento.", 0L, 0);
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, currentTotal)) {
            return new RepairResult(false, "Â§cNo se pudo descontar el WCOIN de la reparaciÃ³n.", 0L, 0);
        }
        int repaired = 0;
        for (RepairEntry entry : entries) {
            if (repairEntryNow(player, entry)) {
                repaired++;
            }
        }
        return new RepairResult(true,
            "Â§aReparaste tu equipo equipado por Â§6" + currentTotal + " WCOINÂ§a. Piezas reparadas: Â§f" + repaired + "Â§a.",
            currentTotal, repaired);
    }

    public RepairQuote quoteRepairEntry(Player player, RepairSource source, int slot) {
        if (!repairsEnabled()) {
            return RepairQuote.notRepairable("Â§7El servicio de reparaciÃ³n estÃ¡ desactivado.");
        }
        RepairEntry entry = buildRepairEntry(player, source, slot);
        if (entry == null) {
            return RepairQuote.notRepairable("Â§7Ese objeto ya no necesita reparaciÃ³n o no es vÃ¡lido.");
        }
        return new RepairQuote(true, "", entry.cost(), 1, entry.preview().clone(), entry.description());
    }

    public RepairResult repairEntry(Player player, RepairSource source, int slot) {
        RepairQuote quote = quoteRepairEntry(player, source, slot);
        if (!quote.repairable()) {
            return new RepairResult(false, quote.reason(), 0L, 0);
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, quote.totalWcoin())) {
            return new RepairResult(false,
                "Â§cNo tienes WCOIN suficientes. Coste: Â§6" + quote.totalWcoin() + " WCOINÂ§c.",
                0L, 0);
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, quote.totalWcoin())) {
            return new RepairResult(false, "Â§cNo se pudo descontar el WCOIN de la reparaciÃ³n.", 0L, 0);
        }
        RepairEntry entry = buildRepairEntry(player, source, slot);
        if (entry == null) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, quote.totalWcoin());
            return new RepairResult(false, "Â§7Ese objeto ya no estaba disponible para reparar.", 0L, 0);
        }
        if (!repairEntryNow(player, entry)) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, quote.totalWcoin());
            return new RepairResult(false, "Â§cNo se pudo aplicar la reparaciÃ³n.", 0L, 0);
        }
        return new RepairResult(true,
            "Â§aReparaste Â§f" + resolveDisplayName(entry.preview()) + " Â§apor Â§6" + quote.totalWcoin() + " WCOINÂ§a.",
            quote.totalWcoin(), 1);
    }

    private boolean repairEntryNow(Player player, RepairEntry entry) {
        ItemStack live = getItem(player, entry.source(), entry.slot());
        if (live == null || live.getType().isAir()) return false;
        ItemMeta meta = live.getItemMeta();
        if (!(meta instanceof Damageable damageable)) return false;
        if (damageable.getDamage() <= 0) return false;
        damageable.setDamage(0);
        live.setItemMeta(meta);
        setItem(player, entry.source(), entry.slot(), live);
        player.updateInventory();
        return true;
    }

    private List<RepairEntry> getRepairEntries(Player player, Set<RepairSource> sources) {
        List<RepairEntry> entries = new ArrayList<>();
        if (sources.contains(RepairSource.MAIN_HAND)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.MAIN_HAND, 0));
        }
        if (sources.contains(RepairSource.OFF_HAND)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.OFF_HAND, 0));
        }
        if (sources.contains(RepairSource.HELMET)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.HELMET, 0));
        }
        if (sources.contains(RepairSource.CHESTPLATE)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.CHESTPLATE, 0));
        }
        if (sources.contains(RepairSource.LEGGINGS)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.LEGGINGS, 0));
        }
        if (sources.contains(RepairSource.BOOTS)) {
            addIfPresent(entries, buildRepairEntry(player, RepairSource.BOOTS, 0));
        }
        if (sources.contains(RepairSource.STORAGE)) {
            ItemStack[] storage = player.getInventory().getStorageContents();
            int heldSlot = player.getInventory().getHeldItemSlot();
            for (int i = 0; i < storage.length; i++) {
                if (sources.contains(RepairSource.MAIN_HAND) && i == heldSlot) {
                    continue;
                }
                addIfPresent(entries, buildRepairEntry(player, RepairSource.STORAGE, i));
            }
        }
        return entries;
    }

    private void addIfPresent(List<RepairEntry> entries, RepairEntry entry) {
        if (entry != null) {
            entries.add(entry);
        }
    }

    private RepairEntry buildRepairEntry(Player player, RepairSource source, int slot) {
        ItemStack item = getItem(player, source, slot);
        if (item == null || item.getType().isAir()) return null;
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable)) return null;
        int maxDurability = item.getType().getMaxDurability();
        if (maxDurability <= 0) return null;
        int currentDamage = damageable.getDamage();
        if (currentDamage <= 0) return null;

        long cost = computeRepairCost(item, currentDamage, maxDurability, source);
        if (cost <= 0L) return null;

        String label = resolveDisplayName(item);
        int percent = (int) Math.round((currentDamage * 100.0d) / maxDurability);
        String description = "Â§7" + label + " Â§8â€¢ Â§7desgaste: Â§f" + percent + "% Â§8â€¢ Â§7coste: Â§6" + cost + " WCOIN";
        return new RepairEntry(source, slot, item.clone(), cost, currentDamage, maxDurability, description);
    }

    private long computeRepairCost(ItemStack item, int missingDurability, int maxDurability, RepairSource source) {
        if (missingDurability <= 0 || maxDurability <= 0) return 0L;
        double lostRatio = Math.min(1.0d, Math.max(0.0d, missingDurability / (double) maxDurability));
        long base = resolveRepairBase(item);
        if (base <= 0L) return 0L;
        double categoryMultiplier = config.getRepairCategoryMultiplier(resolveRepairCategory(item, source));
        long cost = Math.round(base * lostRatio * categoryMultiplier);
        if (lostRatio > 0d && cost < config.getRepairMinimumCost()) {
            cost = config.getRepairMinimumCost();
        }
        return Math.max(0L, cost);
    }

    private long resolveRepairBase(ItemStack item) {
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons != null) {
            Optional<String> weaponId = weapons.getWeaponItem().getWeaponId(item);
            if (weaponId.isPresent()) {
                Optional<WeaponDefinition> definition = weapons.getRegistry().get(weaponId.get());
                if (definition.isPresent()) {
                    long customBase = config.getRepairCustomTierBase(definition.get().tier.name());
                    if (customBase >= 0L) {
                        return customBase;
                    }
                }
            }
        }
        String quality = resolveVanillaQuality(item.getType());
        return config.getRepairVanillaQualityBase(quality);
    }

    private String resolveVanillaQuality(Material material) {
        String name = material.name();
        if (name.startsWith("WOODEN_")) return "WOODEN";
        if (name.startsWith("LEATHER_")) return "LEATHER";
        if (name.startsWith("STONE_")) return "STONE";
        if (name.startsWith("GOLDEN_")) return "GOLDEN";
        if (name.startsWith("CHAINMAIL_")) return "CHAINMAIL";
        if (name.startsWith("IRON_")) return "IRON";
        if (name.startsWith("DIAMOND_")) return "DIAMOND";
        if (name.startsWith("NETHERITE_")) return "NETHERITE";
        return switch (material) {
            case BOW -> "BOW";
            case CROSSBOW -> "CROSSBOW";
            case SHIELD -> "SHIELD";
            case MACE -> "MACE";
            case TRIDENT -> "TRIDENT";
            default -> "";
        };
    }

    private String resolveRepairCategory(ItemStack item, RepairSource source) {
        Material type = item.getType();
        String name = type.name();
        if (name.endsWith("_HELMET")) return "HELMET";
        if (name.endsWith("_CHESTPLATE")) return "CHESTPLATE";
        if (name.endsWith("_LEGGINGS")) return "LEGGINGS";
        if (name.endsWith("_BOOTS")) return "BOOTS";
        if (type == Material.BOW || type == Material.CROSSBOW || type == Material.TRIDENT) return "RANGED";
        if (source == RepairSource.OFF_HAND || type == Material.SHIELD) return "OFFHAND";
        if (name.endsWith("_SWORD") || name.endsWith("_AXE") || type == Material.MACE) return "WEAPON";
        return "TOOL";
    }

    private ItemStack getItem(Player player, RepairSource source, int slot) {
        PlayerInventory inv = player.getInventory();
        return switch (source) {
            case STORAGE -> {
                ItemStack[] storage = inv.getStorageContents();
                yield (slot >= 0 && slot < storage.length) ? storage[slot] : null;
            }
            case MAIN_HAND -> inv.getItemInMainHand();
            case OFF_HAND -> inv.getItemInOffHand();
            case HELMET -> inv.getHelmet();
            case CHESTPLATE -> inv.getChestplate();
            case LEGGINGS -> inv.getLeggings();
            case BOOTS -> inv.getBoots();
        };
    }

    private void setItem(Player player, RepairSource source, int slot, ItemStack item) {
        PlayerInventory inv = player.getInventory();
        switch (source) {
            case STORAGE -> inv.setItem(slot, item);
            case MAIN_HAND -> inv.setItemInMainHand(item);
            case OFF_HAND -> inv.setItemInOffHand(item);
            case HELMET -> inv.setHelmet(item);
            case CHESTPLATE -> inv.setChestplate(item);
            case LEGGINGS -> inv.setLeggings(item);
            case BOOTS -> inv.setBoots(item);
        }
    }

    private int firstFreeSlot(PlayerInventory inventory) {
        for (int i = 0; i < inventory.getStorageContents().length; i++) {
            if (inventory.getStorageContents()[i] == null || inventory.getStorageContents()[i].getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    private String prettyMaterial(Material material) {
        String[] parts = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return "Â§f" + out;
    }

    public static String resolveDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "Objeto";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return meta.getDisplayName();
        }
        String[] parts = item.getType().name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
