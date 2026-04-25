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
import java.util.concurrent.ThreadLocalRandom;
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

    /** Bump when any weapon definition stats or lore change. */
    public static final int REVISION = 1;

    // ── Shared keys — readable by WeaponPathManager in WalhallaCore ─────────
    private static final NamespacedKey KEY_REVISION =
        new NamespacedKey("walhalla", "weapon_revision");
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

    /** Authoritative effective damage — readable from projectile/spell listeners. */
    static final NamespacedKey KEY_BASE_DAMAGE =
        new NamespacedKey("walhalla", "weapon_base_damage");

    final NamespacedKey KEY_WEAPON_ID;
    private final NamespacedKey KEY_DAMAGE_MOD;
    private final NamespacedKey KEY_SPEED_MOD;

    private final RandomGenerator rng = ThreadLocalRandom.current();
    private final WeaponCmdMap cmdMap;

    public WeaponItem(Plugin plugin) {
        this(plugin, null);
    }

    public WeaponItem(Plugin plugin, WeaponCmdMap cmdMap) {
        this.KEY_WEAPON_ID  = new NamespacedKey(plugin, "weapon_id");
        this.KEY_DAMAGE_MOD = new NamespacedKey(plugin, "weapon_damage_mod");
        this.KEY_SPEED_MOD  = new NamespacedKey(plugin, "weapon_speed_mod");
        this.cmdMap         = cmdMap;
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
        if (meta == null) return item;

        meta.setDisplayName(quality.color + def.displayName);
        meta.setLore(buildLore(def, quality, 0));

        // PDC — core identity
        var pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_WEAPON_ID,    PersistentDataType.STRING,  def.id);
        pdc.set(KEY_WEAPON_KEY,   PersistentDataType.STRING,  def.weaponKey);
        pdc.set(KEY_ITEM_LEVEL,   PersistentDataType.INTEGER, def.itemLevel);
        pdc.set(KEY_ITEM_QUALITY, PersistentDataType.STRING,  quality.name());
        pdc.set(KEY_ITEM_GRADE,   PersistentDataType.INTEGER, 0);
        pdc.set(KEY_REVISION,     PersistentDataType.INTEGER, REVISION);
        // Authoritative damage for ranged listeners — ATTACK_DAMAGE is melee-only.
        pdc.set(KEY_BASE_DAMAGE,  PersistentDataType.DOUBLE,  def.effectiveDamage(quality));

        // CustomModelData — resource pack predicate key.
        if (cmdMap != null) {
            cmdMap.get(def.id).ifPresent(meta::setCustomModelData);
        }

        applyDefaultElements(def, meta);

        // Melee weapons: apply ATTACK_DAMAGE / ATTACK_SPEED attribute modifiers.
        // Ranged (BOW/CROSSBOW): skip — those attributes don't affect projectile damage.
        boolean isRanged = "BOW".equals(def.weaponKey) || "CROSSBOW".equals(def.weaponKey);
        if (!isRanged) {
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
        }

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (!item.setItemMeta(meta)) return item;
        return item;
    }

    /** Authoritative effective damage for a live weapon ItemStack (melee or ranged). */
    public static double getEffectiveDamage(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0.0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0.0;
        Double dmg = meta.getPersistentDataContainer().get(KEY_BASE_DAMAGE, PersistentDataType.DOUBLE);
        return dmg != null ? dmg : 0.0;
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

    /**
     * Rebuild lore + attribute modifiers + KEY_BASE_DAMAGE from the canonical
     * WeaponDefinition if the stamped revision on the item is older than
     * {@link #REVISION}. Preserves quality and grade from the PDC. Returns
     * true if the item was refreshed, false if it was already current or not
     * a custom weapon.
     *
     * Main thread only.
     */
    public boolean refreshIfStale(ItemStack item) {
        if (!isCustomWeapon(item)) return false;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;

        var pdc = meta.getPersistentDataContainer();
        Integer stampedRevision = pdc.get(KEY_REVISION, PersistentDataType.INTEGER);
        if (stampedRevision != null && stampedRevision >= REVISION) return false;

        String weaponId = pdc.get(KEY_WEAPON_ID, PersistentDataType.STRING);
        if (weaponId == null) return false;

        var plugin = WalhallaWeaponsPlugin.getInstance();
        if (plugin == null || plugin.getRegistry() == null) return false;

        var defOpt = plugin.getRegistry().get(weaponId);
        if (defOpt.isEmpty()) return false;

        WeaponDefinition def = defOpt.get();
        WeaponQuality quality = getQuality(item);
        int grade = getGrade(item);

        List<String> lore = buildLore(def, quality, grade);
        String elements = pdc.get(KEY_GLOBAL_ELEMENTS, PersistentDataType.STRING);
        if (elements != null && !elements.isEmpty()) {
            lore = new ArrayList<>(lore);
            lore.add("\u00A77Elemento base: \u00A72" + elements);
        }
        meta.setLore(lore);
        pdc.set(KEY_BASE_DAMAGE, PersistentDataType.DOUBLE, def.effectiveDamage(quality));

        boolean isRanged = "BOW".equals(def.weaponKey) || "CROSSBOW".equals(def.weaponKey);
        if (!isRanged) {
            replaceAttributeModifier(meta, Attribute.ATTACK_DAMAGE, KEY_DAMAGE_MOD,
                def.effectiveDamage(quality));
            removeAttributeModifier(meta, Attribute.ATTACK_SPEED, KEY_SPEED_MOD);
            if (def.baseSpeed != 0) {
                meta.addAttributeModifier(Attribute.ATTACK_SPEED,
                    new AttributeModifier(KEY_SPEED_MOD,
                        def.baseSpeed, AttributeModifier.Operation.ADD_NUMBER,
                        EquipmentSlotGroup.MAINHAND));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        }

        pdc.set(KEY_REVISION, PersistentDataType.INTEGER, REVISION);
        return item.setItemMeta(meta);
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

        // Rebuild full lore from the canonical definition so IP/damage/header reflect the
        // new grade (otherwise the lore lies about the weapon's real stats).
        var plugin = WalhallaWeaponsPlugin.getInstance();
        if (plugin == null || plugin.getWeaponItem() == null || plugin.getRegistry() == null) {
            if (!item.setItemMeta(meta)) return;
            return;
        }
        WeaponItem wi = plugin.getWeaponItem();
        String weaponId = meta.getPersistentDataContainer().get(wi.KEY_WEAPON_ID, PersistentDataType.STRING);
        if (weaponId == null) {
            if (!item.setItemMeta(meta)) return;
            return;
        }
        var defOpt = plugin.getRegistry().get(weaponId);
        if (defOpt.isEmpty()) {
            if (!item.setItemMeta(meta)) return;
            return;
        }
        WeaponDefinition def = defOpt.get();
        WeaponQuality quality = getQuality(item);
        meta.setLore(wi.buildLore(def, quality, grade));

        // Preserve the element footer if an element is on the PDC.
        String elements = meta.getPersistentDataContainer()
            .get(KEY_GLOBAL_ELEMENTS, PersistentDataType.STRING);
        if (elements != null && !elements.isEmpty()) {
            List<String> currentLore = meta.getLore();
            List<String> l = currentLore != null ? new ArrayList<>(currentLore) : new ArrayList<>();
            l.add("§7Elemento base: §2" + elements);
            meta.setLore(l);
        }
        if (!item.setItemMeta(meta)) return;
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

        List<String> currentLore = meta.getLore();
        List<String> lore = meta.hasLore() && currentLore != null
            ? new ArrayList<>(currentLore)
            : new ArrayList<>();
        lore.add("\u00A77Elemento base: \u00A72" + defaultElements);
        meta.setLore(lore);
    }

    private void replaceAttributeModifier(ItemMeta meta, Attribute attribute,
                                          NamespacedKey key, double amount) {
        removeAttributeModifier(meta, attribute, key);
        meta.addAttributeModifier(attribute,
            new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.MAINHAND));
    }

    private void removeAttributeModifier(ItemMeta meta, Attribute attribute, NamespacedKey key) {
        var modifiers = meta.getAttributeModifiers(attribute);
        if (modifiers == null) return;

        for (AttributeModifier modifier : List.copyOf(modifiers)) {
            if (key.equals(modifier.getKey())) {
                meta.removeAttributeModifier(attribute, modifier);
            }
        }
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
