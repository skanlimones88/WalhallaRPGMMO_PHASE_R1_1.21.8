package walhalla.mmo.weapons;

import walhalla.mmo.weapons.model.WeaponDefinition;
import walhalla.mmo.weapons.model.WeaponTier;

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

/**
 * Factory and validator for custom weapon ItemStacks.
 * PDC key "weapon_id" stores the WeaponDefinition id.
 */
public class WeaponItem {

    /** Shared namespace key — readable by WeaponPathManager in WalhallaCore. */
    private static final NamespacedKey KEY_WEAPON_KEY =
        new NamespacedKey("walhalla", "weapon_key");
    private static final NamespacedKey KEY_COMBAT_ELEMENTS =
        new NamespacedKey("walhallacombat", "walhalla_elements");
    private static final NamespacedKey KEY_GLOBAL_ELEMENTS =
        new NamespacedKey("walhalla", "walhalla_elements");

    private final NamespacedKey KEY_WEAPON_ID;
    private final NamespacedKey KEY_DAMAGE_MOD;
    private final NamespacedKey KEY_SPEED_MOD;

    public WeaponItem(Plugin plugin) {
        this.KEY_WEAPON_ID  = new NamespacedKey(plugin, "weapon_id");
        this.KEY_DAMAGE_MOD = new NamespacedKey(plugin, "weapon_damage_mod");
        this.KEY_SPEED_MOD  = new NamespacedKey(plugin, "weapon_speed_mod");
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    public ItemStack create(WeaponDefinition def) {
        ItemStack item = new ItemStack(def.material);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(def.tier.color + def.displayName);
        meta.setLore(buildLore(def));

        // PDC
        meta.getPersistentDataContainer().set(KEY_WEAPON_ID,  PersistentDataType.STRING, def.id);
        meta.getPersistentDataContainer().set(KEY_WEAPON_KEY, PersistentDataType.STRING, def.weaponKey);
        applyDefaultElements(def, meta);

        // Attribute modifiers — attack damage
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE,
            new AttributeModifier(KEY_DAMAGE_MOD,
                def.effectiveDamage(), AttributeModifier.Operation.ADD_NUMBER,
                EquipmentSlotGroup.MAINHAND));

        // Attack speed offset (vanilla default is -2.4 from base 4)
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

    private List<String> buildLore(WeaponDefinition def) {
        List<String> lore = new ArrayList<>();
        lore.add(def.tier.color + "§l[" + def.tier.displayName + "]  §8" + def.weaponKey);
        lore.add("§8─────────────────────");
        lore.add("§7Daño: §f" + String.format("%.1f", def.effectiveDamage()));
        if (def.baseSpeed != 0) {
            String sign = def.baseSpeed > 0 ? "§a+" : "§c";
            lore.add("§7Velocidad: " + sign + String.format("%.1f", def.baseSpeed));
        }
        lore.add("§7Afinidad/kill: §e+" + def.affinityXpPerKill + " pts");
        lore.add("§8─────────────────────");
        lore.addAll(def.extraLore);
        lore.add("§8ID: " + def.id);
        return lore;
    }
}
