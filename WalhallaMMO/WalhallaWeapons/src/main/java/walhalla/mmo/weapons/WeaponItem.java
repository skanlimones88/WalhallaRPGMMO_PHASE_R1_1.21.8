package walhalla.mmo.weapons;

import walhalla.mmo.weapons.model.WeaponDefinition;
import walhalla.mmo.weapons.model.WeaponQuality;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Factory and validator for custom weapon ItemStacks.
 *
 * <p>PDC keys stored per item:
 * <ul>
 *   <li>{@code walhalla:weapon_id} — definition ID</li>
 *   <li>{@code walhalla:weapon_key} — weapon type (SWORD/AXE/…)</li>
 *   <li>{@code walhalla:item_level} — T1-T8 integer</li>
 *   <li>{@code walhalla:item_quality} — WeaponQuality name (rolled at creation)</li>
 *   <li>{@code walhalla:item_grade} — refinement grade 0-4</li>
 * </ul>
 */
public class WeaponItem {

    // ── Shared keys — readable by WeaponPathManager in WalhallaCore ─────────
    private static final NamespacedKey KEY_WEAPON_KEY =
        new NamespacedKey("walhalla", "weapon_key");
    private static final NamespacedKey KEY_ITEM_LEVEL =
        new NamespacedKey("walhalla", "item_level");
    private static final NamespacedKey KEY_ITEM_QUALITY =
        new NamespacedKey("walhalla", "item_quality");
    private static final NamespacedKey KEY_ITEM_GRADE =
        new NamespacedKey("walhalla", "item_grade");

    private static final NamespacedKey KEY_COMBAT_ELEMENTS =
        new NamespacedKey("walhallacombat", "walhalla_elements");
    private static final NamespacedKey KEY_GLOBAL_ELEMENTS =
        new NamespacedKey("walhalla", "walhalla_elements");

    private final NamespacedKey KEY_WEAPON_ID;
    private final NamespacedKey KEY_DAMAGE_MOD;
    private final NamespacedKey KEY_SPEED_MOD;

    private final RandomGenerator rng = RandomGenerator.getDefault();

    public WeaponItem(Plugin plugin) {
        this.KEY_WEAPON_ID  = new NamespacedKey(plugin, "weapon_id");
        this.KEY_DAMAGE_MOD = new NamespacedKey(plugin, "weapon_damage_mod");
        this.KEY_SPEED_MOD  = new NamespacedKey(plugin, "weapon_speed_mod");
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    /**
     * Create a weapon ItemStack with a randomly rolled quality.
     * Quality is weighted: Normal ≈ 69%, Good ≈ 25%, Outstanding ≈ 5%, etc.
     */
    public ItemStack create(WeaponDefinition def) {
        return create(def, WeaponQuality.roll(rng));
    }

    /**
     * Create a weapon ItemStack with a specific quality (e.g. for admin /give).
     */
    public ItemStack create(WeaponDefinition def, WeaponQuality quality) {
        ItemStack item = new ItemStack(def.material);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(quality.color + def.displayName);
        meta.setLore(buildLore(def, quality, 0));

        // PDC — core identity
        var pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_WEAPON_ID,    PersistentDataType.STRING,  def.id);
        pdc.set(KEY_WEAPON_KEY,   PersistentDataType.STRING,  def.weaponKey);
        pdc.set(KEY_ITEM_LEVEL,   PersistentDataType.INTEGER, def.itemLevel);
        pdc.set(KEY_ITEM_QUALITY, PersistentDataType.STRING,  quality.name());
        pdc.set(KEY_ITEM_GRADE,   PersistentDataType.INTEGER, 0);

        applyDefaultElements(def, meta);

        // Attribute modifiers — use rolled quality for damage
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE,
            new AttributeModifier(KEY_DAMAGE_MOD,
                def.effectiveDamage(quality), AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.MAINHAND));

        if (def.baseSpeed != 0) {
            meta.addAttributeModifier(Attribute.ATTACK_SPEED,
                new AttributeModifier(KEY_SPEED_MOD,
                    def.baseSpeed, AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.MAINHAND));
        }

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    // ── Validator ─────────────────────────────────────────────────────────────

    public boolean isCustomWeapon(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(KEY_WEAPON_ID, PersistentDataType.STRING);
    }

    public Optional<String> getWeaponId(ItemStack item) {
        if (!isCustomWeapon(item)) return Optional.empty();
        return Optional.ofNullable(
            item.getItemMeta().getPersistentDataContainer()
                .get(KEY_WEAPON_ID, PersistentDataType.STRING));
    }

    // ── Static PDC readers (usable from any module) ───────────────────────────

    /** Item Level (T1-T8) stored in this item. Returns 1 for items without the key. */
    public static int getItemLevel(ItemStack item) {
        if (item == null || item.getType().isAir()) return 1;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 1;
        Integer lvl = meta.getPersistentDataContainer().get(KEY_ITEM_LEVEL, PersistentDataType.INTEGER);
        return lvl != null ? lvl : 1;
    }

    /** Grade (0-4) stored in this item. Returns 0 for items without the key. */
    public static int getGrade(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        Integer grade = meta.getPersistentDataContainer().get(KEY_ITEM_GRADE, PersistentDataType.INTEGER);
        return grade != null ? Math.max(0, Math.min(4, grade)) : 0;
    }

    /** Quality stored in this item. Returns COMMON for items without the key. */
    public static WeaponQuality getQuality(ItemStack item) {
        if (item == null || item.getType().isAir()) return WeaponQuality.COMMON;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return WeaponQuality.COMMON;
        String s = meta.getPersistentDataContainer().get(KEY_ITEM_QUALITY, PersistentDataType.STRING);
        return WeaponQuality.fromString(s);
    }

    /**
     * Item Power of a live ItemStack.
     * Formula: (itemLevel × 100) + (grade × 100) + quality.ipBonus
     */
    public static int getItemPower(ItemStack item) {
        int level   = getItemLevel(item);
        int grade   = getGrade(item);
        WeaponQuality quality = getQuality(item);
        return (level * 100) + (grade * 100) + quality.ipBonus;
    }

    /**
     * Persist a new grade on an existing weapon item (refinement system).
     * Grade must be 0-4; does nothing if out of range.
     */
    public static void setGrade(ItemStack item, int grade) {
        if (item == null || item.getType().isAir()) return;
        if (grade < 0 || grade > 4) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(KEY_ITEM_GRADE, PersistentDataType.INTEGER, grade);
        // Rebuild lore to reflect new grade
        String existingName = meta.getDisplayName();
        int level   = getItemLevel(item);
        WeaponQuality quality = getQuality(item);
        String gradeSuffix = grade > 0 ? "." + grade : "";
        // Update lore header line only (line 0)
        List<String> lore = meta.hasLore() && meta.getLore() != null
            ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        if (!lore.isEmpty()) {
            lore.set(0, quality.color + "§l[T" + level + gradeSuffix + " · " + quality.displayName + "]  §8");
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void applyDefaultElements(WeaponDefinition def, ItemMeta meta) {
        String defaultElements = switch (def.id.toLowerCase()) {
            case "void_scepter" -> "VENENO";
            default -> null;
        };
        if (defaultElements == null) return;

        meta.getPersistentDataContainer().set(KEY_COMBAT_ELEMENTS, PersistentDataType.STRING, defaultElements);
        meta.getPersistentDataContainer().set(KEY_GLOBAL_ELEMENTS, PersistentDataType.STRING, defaultElements);

        List<String> lore = meta.hasLore() && meta.getLore() != null
            ? new ArrayList<>(meta.getLore())
            : new ArrayList<>();
        lore.add("\u00A77Elemento base: \u00A72" + defaultElements);
        meta.setLore(lore);
    }

    // ── Lore builder ─────────────────────────────────────────────────────────

    private List<String> buildLore(WeaponDefinition def, WeaponQuality quality, int grade) {
        List<String> lore = new ArrayList<>();
        String gradeSuffix = grade > 0 ? "." + grade : "";
        int ip = (def.itemLevel * 100) + (grade * 100) + quality.ipBonus;

        // Header: [T6 · Excellent]  SWORD
        lore.add(quality.color + "§l[T" + def.itemLevel + gradeSuffix + " · " + quality.displayName + "]  §8" + def.weaponKey);
        lore.add("§8─────────────────────");
        lore.add("§7Daño: §f" + String.format("%.1f", def.effectiveDamage(quality)));
        if (def.baseSpeed != 0) {
            String sign = def.baseSpeed > 0 ? "§a+" : "§c";
            lore.add("§7Velocidad: " + sign + String.format("%.1f", def.baseSpeed));
        }
        lore.add("§7Afinidad/kill: §e+" + def.affinityXpPerKill + " pts");
        lore.add("§7⚔ IP: §f" + ip);
        lore.add("§8─────────────────────");
        lore.addAll(def.extraLore);
        lore.add("§8ID: " + def.id);
        return lore;
    }
}
