package walhalla.mmo.menu.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.spells.WalhallaSpellsPlugin;
import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;
import walhalla.mmo.weapons.WalhallaWeaponsPlugin;
import walhalla.mmo.weapons.model.WeaponDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class MageShopService {

    public record PurchaseResult(boolean success, String message) {}
    public record EnchantResult(boolean success, String message, long cost) {}
    public enum EnchantSource { MAIN_HAND, OFF_HAND, HELMET, CHESTPLATE, LEGGINGS, BOOTS }
    public record EnchantTarget(EnchantSource source, ItemStack preview) {}

    private final MageShopConfig config;
    private final Map<UUID, String> activeProfiles = new ConcurrentHashMap<>();

    public MageShopService(MageShopConfig config) {
        this.config = config;
    }

    public boolean canUseMageShop(Player player) {
        if (!config.requireMageBranch()) return true;
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        return profile != null && profile.hasBranch(Branch.MAGO);
    }

    public String getBranchRestrictionMessage() {
        return "§cEste arcanista solo comercia con aventureros de la rama §dMago§c.";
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

    public List<WeaponDefinition> getAllowedStaffs() {
        return getAllowedStaffs(null);
    }

    public List<WeaponDefinition> getAllowedStaffs(Player player) {
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons == null || !config.isAllowedWeaponKey("STAFF")) {
            return List.of();
        }
        TierProfile profile = getActiveProfile(player);
        return weapons.getRegistry().getByWeaponKey("STAFF").stream()
            .filter(w -> config.getBuyPrice(w.id) >= 0L)
            .filter(w -> profile.allows(tierOfWeapon(w)))
            .sorted(Comparator.comparingInt(w -> w.quality.ordinal()))
            .toList();
    }

    public long getStaffPrice(WeaponDefinition definition) {
        return definition == null ? -1L : config.getBuyPrice(definition.id);
    }

    public PurchaseResult purchaseStaff(Player player, WeaponDefinition definition) {
        if (definition == null) {
            return new PurchaseResult(false, "§cBastón inválido.");
        }
        if (!"STAFF".equalsIgnoreCase(definition.weaponKey) || !config.isAllowedWeaponKey(definition.weaponKey)) {
            return new PurchaseResult(false, "§cEse objeto no pertenece a la tienda de magia.");
        }
        if (!getActiveProfile(player).allows(tierOfWeapon(definition))) {
            return new PurchaseResult(false, "Â§cEste vendedor no ofrece ese tier de baston.");
        }
        if (!canUseMageShop(player)) {
            return new PurchaseResult(false, getBranchRestrictionMessage());
        }
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons == null) {
            return new PurchaseResult(false, "§cWalhallaWeapons no está disponible.");
        }
        long price = config.getBuyPrice(definition.id);
        if (price < 0L) {
            return new PurchaseResult(false, "§cEse bastón no está a la venta.");
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo tienes WCOIN suficientes. Coste: §6" + price + " WCOIN§c.");
        }
        if (firstFreeSlot(player.getInventory()) == -1) {
            return new PurchaseResult(false, "§cTu inventario está lleno.");
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo se pudo descontar el WCOIN.");
        }
        ItemStack created = weapons.getWeaponItem().create(definition);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(created);
        if (!leftovers.isEmpty()) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, price);
            return new PurchaseResult(false, "§cNo había espacio suficiente en tu inventario.");
        }
        return new PurchaseResult(true, "§aCompraste §f" + definition.displayName + " §apor §6" + price + " WCOIN§a.");
    }

    public List<SpellDefinition> getSpellsForSchool(SpellSchool school) {
        return getSpellsForSchool(null, school);
    }

    public List<SpellDefinition> getSpellsForSchool(Player player, SpellSchool school) {
        WalhallaSpellsPlugin spells = spellsPlugin();
        if (spells == null || school == null) {
            return List.of();
        }
        TierProfile profile = getActiveProfile(player);
        return spells.getSpellRegistry().getBySchool(school).stream()
            .filter(spell -> config.getSpellPrice(spell.id) >= 0L)
            .filter(spell -> profile.allows(tierOfSpell(spell)))
            .sorted(Comparator.comparingInt((SpellDefinition s) -> s.minAffinityTier)
                .thenComparing(s -> s.displayName.toLowerCase(Locale.ROOT)))
            .toList();
    }

    public long getSpellPrice(SpellDefinition definition) {
        return definition == null ? -1L : config.getSpellPrice(definition.id);
    }

    public PurchaseResult purchaseSpell(Player player, SpellDefinition spell) {
        if (spell == null) {
            return new PurchaseResult(false, "§cHechizo inválido.");
        }
        if (!getActiveProfile(player).allows(tierOfSpell(spell))) {
            return new PurchaseResult(false, "Â§cEste vendedor no ofrece ese tier de hechizo.");
        }
        if (!canUseMageShop(player)) {
            return new PurchaseResult(false, getBranchRestrictionMessage());
        }
        WalhallaSpellsPlugin spells = spellsPlugin();
        if (spells == null) {
            return new PurchaseResult(false, "§cWalhallaSpells no está disponible.");
        }
        long price = config.getSpellPrice(spell.id);
        if (price < 0L) {
            return new PurchaseResult(false, "§cEse hechizo no está a la venta.");
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo tienes WCOIN suficientes. Coste: §6" + price + " WCOIN§c.");
        }
        if (firstFreeSlot(player.getInventory()) == -1) {
            return new PurchaseResult(false, "§cTu inventario está lleno.");
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, price)) {
            return new PurchaseResult(false, "§cNo se pudo descontar el WCOIN.");
        }

        ItemStack item = spell.scrollable
            ? spells.getScrollItem().create(spell)
            : spells.getGrimoireItem().create(spell);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        if (!leftovers.isEmpty()) {
            WalhallaAPI.get().getEconomy().depositWcoin(player, price);
            return new PurchaseResult(false, "§cNo había espacio suficiente en tu inventario.");
        }
        String kind = spell.scrollable ? "pergamino" : "grimorio";
        return new PurchaseResult(true,
            "§aCompraste el " + kind + " de §f" + spell.displayName + " §apor §6" + price + " WCOIN§a.");
    }

    public List<MageShopConfig.EnchantOffer> getApplicableOffers(ItemStack item) {
        return getApplicableOffers(null, item);
    }

    public List<MageShopConfig.EnchantOffer> getApplicableOffers(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return List.of();
        }
        Set<String> categories = resolveCategories(item);
        if (categories.isEmpty()) {
            return List.of();
        }
        TierProfile profile = getActiveProfile(player);
        List<MageShopConfig.EnchantOffer> result = new ArrayList<>();
        for (MageShopConfig.EnchantOffer offer : config.getEnchantOffers()) {
            boolean allowed = categories.stream().anyMatch(offer::allows);
            if (allowed && profile.allows(offer.tier()) && wouldChange(item, offer)) {
                result.add(offer);
            }
        }
        return result;
    }

    public List<EnchantTarget> getEnchantableTargets(Player player) {
        PlayerInventory inv = player.getInventory();
        List<EnchantTarget> targets = new ArrayList<>();
        addTarget(player, targets, EnchantSource.MAIN_HAND, inv.getItemInMainHand());
        addTarget(player, targets, EnchantSource.OFF_HAND, inv.getItemInOffHand());
        addTarget(player, targets, EnchantSource.HELMET, inv.getHelmet());
        addTarget(player, targets, EnchantSource.CHESTPLATE, inv.getChestplate());
        addTarget(player, targets, EnchantSource.LEGGINGS, inv.getLeggings());
        addTarget(player, targets, EnchantSource.BOOTS, inv.getBoots());
        return targets;
    }

    public EnchantResult applyOfferToHeld(Player player, String offerId) {
        return applyOffer(player, EnchantSource.MAIN_HAND, offerId);
    }

    public EnchantResult applyOffer(Player player, EnchantSource source, String offerId) {
        if (!canUseMageShop(player)) {
            return new EnchantResult(false, getBranchRestrictionMessage(), 0L);
        }
        MageShopConfig.EnchantOffer offer = findOffer(offerId);
        if (offer == null) {
            return new EnchantResult(false, "§cEncantamiento inválido.", 0L);
        }
        ItemStack item = getItem(player.getInventory(), source);
        if (item == null || item.getType().isAir()) {
            return new EnchantResult(false, "§cNo hay objeto en ese espacio.", 0L);
        }
        List<MageShopConfig.EnchantOffer> applicable = getApplicableOffers(player, item);
        if (applicable.stream().noneMatch(o -> o.id().equalsIgnoreCase(offer.id()))) {
            return new EnchantResult(false, "§cEse objeto no puede recibir esta imbuición arcana.", 0L);
        }
        if (!WalhallaAPI.get().getEconomy().hasWcoin(player, offer.price())) {
            return new EnchantResult(false, "§cNo tienes WCOIN suficientes. Coste: §6" + offer.price() + " WCOIN§c.", 0L);
        }
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(player, offer.price())) {
            return new EnchantResult(false, "§cNo se pudo descontar el WCOIN.", 0L);
        }
        applyEnchantments(item, offer.enchantments());
        setItem(player.getInventory(), source, item);
        return new EnchantResult(true,
            "§aEl arcanista imbuyó §f" + resolveDisplayName(item) + " §acon §d" + stripColor(offer.displayName())
                + " §apor §6" + offer.price() + " WCOIN§a.",
            offer.price());
    }

    public ItemStack buildSpellPreview(SpellDefinition spell) {
        WalhallaSpellsPlugin spells = spellsPlugin();
        if (spells == null || spell == null) return null;
        return spell.scrollable ? spells.getScrollItem().create(spell) : spells.getGrimoireItem().create(spell);
    }

    public static String resolveDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) return "Objeto vacío";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return meta.getDisplayName();
        }
        return prettyMaterial(item.getType());
    }

    public static String prettyMaterial(Material material) {
        String lower = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder out = new StringBuilder();
        for (String part : lower.split(" ")) {
            if (part.isEmpty()) continue;
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
        }
        return out.toString().trim();
    }

    public String describeSource(EnchantSource source) {
        return switch (source) {
            case MAIN_HAND -> "Mano principal";
            case OFF_HAND -> "Offhand";
            case HELMET -> "Casco equipado";
            case CHESTPLATE -> "Peto equipado";
            case LEGGINGS -> "Grebas equipadas";
            case BOOTS -> "Botas equipadas";
        };
    }

    private MageShopConfig.EnchantOffer findOffer(String id) {
        if (id == null) return null;
        return config.getEnchantOffers().stream()
            .filter(offer -> offer.id().equalsIgnoreCase(id))
            .findFirst()
            .orElse(null);
    }

    private void addTarget(Player player, List<EnchantTarget> targets, EnchantSource source, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        if (!getApplicableOffers(player, item).isEmpty()) {
            targets.add(new EnchantTarget(source, item.clone()));
        }
    }

    private Set<String> resolveCategories(ItemStack item) {
        Set<String> categories = new LinkedHashSet<>();
        WalhallaWeaponsPlugin weapons = WalhallaWeaponsPlugin.getInstance();
        if (weapons != null) {
            Optional<String> weaponId = weapons.getWeaponItem().getWeaponId(item);
            if (weaponId.isPresent()) {
                Optional<WeaponDefinition> def = weapons.getRegistry().get(weaponId.get());
                if (def.isPresent()) {
                    String weaponKey = def.get().weaponKey.toUpperCase(Locale.ROOT);
                    switch (weaponKey) {
                        case "STAFF" -> categories.add("STAFF");
                        case "BOW" -> categories.add("RANGED");
                        case "SWORD", "AXE", "HAMMER" -> categories.add("WEAPON");
                        default -> categories.add("WEAPON");
                    }
                }
            }
        }

        Material material = item.getType();
        String name = material.name();
        if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) {
            categories.add("ARMOR");
        }
        if (name.endsWith("_SWORD") || name.endsWith("_AXE") || material == Material.MACE || material == Material.TRIDENT) {
            categories.add("WEAPON");
        }
        if (material == Material.BOW || material == Material.CROSSBOW) {
            categories.add("RANGED");
        }
        if (material == Material.BLAZE_ROD) {
            categories.add("STAFF");
        }
        if (material == Material.SHIELD) {
            categories.add("SHIELD");
        }
        return categories;
    }

    private boolean wouldChange(ItemStack item, MageShopConfig.EnchantOffer offer) {
        for (Map.Entry<Enchantment, Integer> entry : offer.enchantments().entrySet()) {
            if (item.getEnchantmentLevel(entry.getKey()) < entry.getValue()) {
                return true;
            }
        }
        return false;
    }

    private void applyEnchantments(ItemStack item, Map<Enchantment, Integer> enchantments) {
        for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
            int current = item.getEnchantmentLevel(entry.getKey());
            if (current < entry.getValue()) {
                item.addUnsafeEnchantment(entry.getKey(), entry.getValue());
            }
        }
    }

    private ItemStack getItem(PlayerInventory inventory, EnchantSource source) {
        return switch (source) {
            case MAIN_HAND -> inventory.getItemInMainHand();
            case OFF_HAND -> inventory.getItemInOffHand();
            case HELMET -> inventory.getHelmet();
            case CHESTPLATE -> inventory.getChestplate();
            case LEGGINGS -> inventory.getLeggings();
            case BOOTS -> inventory.getBoots();
        };
    }

    private void setItem(PlayerInventory inventory, EnchantSource source, ItemStack item) {
        switch (source) {
            case MAIN_HAND -> inventory.setItemInMainHand(item);
            case OFF_HAND -> inventory.setItemInOffHand(item);
            case HELMET -> inventory.setHelmet(item);
            case CHESTPLATE -> inventory.setChestplate(item);
            case LEGGINGS -> inventory.setLeggings(item);
            case BOOTS -> inventory.setBoots(item);
        }
    }

    private WalhallaSpellsPlugin spellsPlugin() {
        return Bukkit.getPluginManager().getPlugin("WalhallaSpells") instanceof WalhallaSpellsPlugin sp ? sp : null;
    }

    private int firstFreeSlot(PlayerInventory inventory) {
        for (int i = 0; i < inventory.getStorageContents().length; i++) {
            ItemStack item = inventory.getStorageContents()[i];
            if (item == null || item.getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    private int tierOfWeapon(WeaponDefinition definition) {
        return definition.quality.ordinal() + 1;
    }

    private int tierOfSpell(SpellDefinition definition) {
        return Math.max(1, definition.minAffinityTier);
    }

    private static String stripColor(String input) {
        return input == null ? "" : input.replaceAll("§.", "");
    }
}
