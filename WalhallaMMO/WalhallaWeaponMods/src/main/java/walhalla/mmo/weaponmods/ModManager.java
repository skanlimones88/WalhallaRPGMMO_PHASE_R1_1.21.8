package walhalla.mmo.weaponmods;

import walhalla.mmo.weaponmods.db.ModDatabase;
import walhalla.mmo.weaponmods.model.WeaponMod;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Business logic: apply mod to weapon, build lore, stamp weapon instance IDs.
 */
public class ModManager {

    /** PDC key stamped on each weapon on first mod application. */
    private final NamespacedKey KEY_INSTANCE_ID;

    private final ModDatabase   db;
    private final ModRegistry   registry;
    private final Plugin        plugin;

    /** In-memory cache: instance_id -> resolved mod list. Avoids SQLite hit on every attack event. */
    private final java.util.concurrent.ConcurrentMap<String, List<WeaponMod>> modCache =
        new java.util.concurrent.ConcurrentHashMap<>();

    public ModManager(ModDatabase db, ModRegistry registry, Plugin plugin) {
        this.db            = db;
        this.registry      = registry;
        this.plugin        = plugin;
        this.KEY_INSTANCE_ID = new NamespacedKey(plugin, "weapon_instance_id");
    }

    // ── Weapon instance ID ───────────────────────────────────────────────────

    public String getOrCreateInstanceId(ItemStack weapon) {
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return null;
        var pdc = meta.getPersistentDataContainer();
        if (pdc.has(KEY_INSTANCE_ID, PersistentDataType.STRING)) {
            return pdc.get(KEY_INSTANCE_ID, PersistentDataType.STRING);
        }
        String id = UUID.randomUUID().toString();
        pdc.set(KEY_INSTANCE_ID, PersistentDataType.STRING, id);
        weapon.setItemMeta(meta);
        return id;
    }

    public Optional<String> getInstanceId(ItemStack weapon) {
        if (weapon == null) return Optional.empty();
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return Optional.empty();
        return Optional.ofNullable(
            meta.getPersistentDataContainer().get(KEY_INSTANCE_ID, PersistentDataType.STRING));
    }

    // ── Application ──────────────────────────────────────────────────────────

    public enum ApplyResult { SUCCESS, WEAPON_NOT_CUSTOM, MOD_INCOMPATIBLE, ALREADY_APPLIED, SLOTS_FULL }

    /**
     * Apply a mod to a weapon item.
     * @param weapon   ItemStack in player's main hand (will be mutated to update lore)
     * @param mod      the mod to apply
     * @param weaponKey the weapon category key (SWORD/AXE etc.)
     */
    public ApplyResult apply(ItemStack weapon, WeaponMod mod, String weaponKey) {
        // Weapon filter check
        if (mod.weaponFilter != null && !mod.weaponFilter.equalsIgnoreCase(weaponKey)) {
            return ApplyResult.MOD_INCOMPATIBLE;
        }

        String instanceId = getOrCreateInstanceId(weapon);
        if (instanceId == null) return ApplyResult.WEAPON_NOT_CUSTOM;

        int count = db.getModCount(instanceId);
        if (count >= ModDatabase.MAX_MODS) return ApplyResult.SLOTS_FULL;
        if (db.hasMod(instanceId, mod.id)) return ApplyResult.ALREADY_APPLIED;

        boolean stored = db.addMod(instanceId, mod.id);
        if (!stored) return ApplyResult.SLOTS_FULL;

        // Invalidate cache for this instance — next read will refresh from DB.
        modCache.remove(instanceId);

        // Update item lore
        appendModLore(weapon, mod, count);
        // Apply attribute modifier for speed mods
        applySpeedMod(weapon, mod);
        // Store SPELL_AMP bonus in PDC for WalhallaSpells to read
        applySpellAmpPdc(weapon, mod);
        return ApplyResult.SUCCESS;
    }

    /** Returns resolved mods for a weapon instance. Reads from cache; DB touched only on miss. */
    public List<WeaponMod> getAppliedMods(ItemStack weapon) {
        return getInstanceId(weapon)
            .map(id -> modCache.computeIfAbsent(id, key -> db.getAppliedMods(key).stream()
                .map(modId -> registry.get(modId).orElse(null))
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toUnmodifiableList())))
            .orElseGet(List::of);
    }

    public int getModCount(ItemStack weapon) {
        return getInstanceId(weapon).map(db::getModCount).orElse(0);
    }

    // ── Speed attribute mods ─────────────────────────────────────────────────

    /** Applies ATTACK_SPEED attribute modifier to the weapon ItemStack for speed mods. */
    private void applySpeedMod(ItemStack weapon, WeaponMod mod) {
        if (!mod.effectKey.equals("ATK_SPEED") && !mod.effectKey.equals("BOW_SPEED")) return;
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return;
        NamespacedKey key = new NamespacedKey(plugin, "speed_mod_" + mod.id);
        meta.addAttributeModifier(Attribute.ATTACK_SPEED,
            new AttributeModifier(key, mod.effectValue,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        weapon.setItemMeta(meta);
    }

    private static final NamespacedKey KEY_SPELL_AMP = new NamespacedKey("walhalla", "spell_amp");

    /**
     * Stores SPELL_AMP bonus in weapon PDC so WalhallaSpells can read it
     * without a compile-time dependency on WalhallaWeaponMods.
     */
    private void applySpellAmpPdc(ItemStack weapon, WeaponMod mod) {
        if (!"SPELL_AMP".equals(mod.effectKey)) return;
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return;
        var pdc = meta.getPersistentDataContainer();
        double current = pdc.getOrDefault(KEY_SPELL_AMP, PersistentDataType.DOUBLE, 0.0);
        pdc.set(KEY_SPELL_AMP, PersistentDataType.DOUBLE, current + mod.effectValue);
        weapon.setItemMeta(meta);
    }

    // ── Lore mutator ──────────────────────────────────────────────────────────

    private void appendModLore(ItemStack weapon, WeaponMod mod, int slot) {
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return;
        List<String> lore = meta.hasLore()
            ? new java.util.ArrayList<>(meta.getLore())
            : new java.util.ArrayList<>();

        // Add separator before first mod
        if (slot == 0) lore.add("§8─── Modifications ───");
        lore.add(mod.formatLoreLine());
        // Show remaining slots
        lore.removeIf(l -> l.startsWith("§8Slots libres:"));
        int remaining = ModDatabase.MAX_MODS - slot - 1;
        if (remaining > 0) lore.add("§8Slots libres: §7" + remaining + "/" + ModDatabase.MAX_MODS);
        else               lore.add("§8[FULLY MODDED]");

        meta.setLore(lore);
        weapon.setItemMeta(meta);
    }
}