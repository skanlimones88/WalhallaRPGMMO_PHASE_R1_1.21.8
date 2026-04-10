package walhalla.mmo.weapons;

import walhalla.mmo.weapons.model.WeaponDefinition;
import walhalla.mmo.weapons.model.WeaponQuality;

import org.bukkit.Material;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Central catalogue of all custom weapons.
 * WalhallaWeaponMods queries this for base stats.
 */
public class WeaponRegistry {

    private Map<String, WeaponDefinition> byId      = new LinkedHashMap<>();
    private Map<String, List<String>>     byWeapon  = new LinkedHashMap<>(); // weaponKey → list of ids

    public WeaponRegistry() {
        registerAll();
        freeze();
    }

    // ── Query ─────────────────────────────────────────────────────────────────

    public Optional<WeaponDefinition> get(String id) {
        return Optional.ofNullable(byId.get(id.toLowerCase()));
    }

    public List<WeaponDefinition> getAll() {
        return List.copyOf(byId.values());
    }

    public List<WeaponDefinition> getByWeaponKey(String weaponKey) {
        List<String> ids = byWeapon.getOrDefault(weaponKey.toUpperCase(), List.of());
        return ids.stream().map(byId::get).filter(Objects::nonNull).collect(Collectors.toList());
    }

    public List<WeaponDefinition> getByQuality(WeaponQuality quality) {
        return byId.values().stream().filter(w -> w.quality == quality).collect(Collectors.toList());
    }

    // ── Registration ─────────────────────────────────────────────────────────

    private void reg(WeaponDefinition def) {
        byId.put(def.id.toLowerCase(), def);
        byWeapon.computeIfAbsent(def.weaponKey, k -> new ArrayList<>()).add(def.id.toLowerCase());
    }

    /** Shorthand: id, name, weaponKey, material, quality, itemLevel, baseDmg, baseSpd, affinityXp, extraLore */
    private WeaponDefinition w(String id, String name, String key, Material mat,
                                WeaponQuality quality, int itemLevel,
                                double dmg, double spd, int xp, String... lore) {
        return new WeaponDefinition(id, name, key, mat, quality, itemLevel, dmg, spd, xp, List.of(lore));
    }

    private void registerAll() {
        // ── SWORD ─────────────────────────────────────────────────────────────
        reg(w("iron_longsword",    "Iron Longsword",    "SWORD", Material.IRON_SWORD,
            WeaponQuality.COMMON,    3,  6,  0,   3, "§7A reliable iron blade."));
        reg(w("steel_blade",       "Steel Blade",       "SWORD", Material.IRON_SWORD,
            WeaponQuality.UNCOMMON,  4,  7,  0,   5, "§7Tempered steel — holds an edge longer."));
        reg(w("crimson_edge",      "Crimson Edge",      "SWORD", Material.DIAMOND_SWORD,
            WeaponQuality.RARE,      5,  9,  0.1, 8, "§7Forged from ore touched by dragon fire.",
            "§c+Ignition on critical hit"));
        reg(w("soul_reaper",       "Soul Reaper",       "SWORD", Material.DIAMOND_SWORD,
            WeaponQuality.EPIC,      6, 12, -0.1, 12, "§5Life steal 3% on each hit."));
        reg(w("valkyrie_fang",     "Valkyrie's Fang",   "SWORD", Material.NETHERITE_SWORD,
            WeaponQuality.LEGENDARY, 7, 15,  0.2, 20, "§6Blade of the Valkyries.",
            "§6Kills grant +2 bonus Gloria"));

        // ── AXE ───────────────────────────────────────────────────────────────
        reg(w("iron_hatchet",      "Iron Hatchet",      "AXE",   Material.IRON_AXE,
            WeaponQuality.COMMON,    3,  7, -0.2,  3, "§7A basic war axe."));
        reg(w("war_cleaver",       "War Cleaver",       "AXE",   Material.IRON_AXE,
            WeaponQuality.UNCOMMON,  4,  9, -0.2,  5, "§7Heavy blade, slow but devastating."));
        reg(w("executioner_axe",   "Executioner's Axe", "AXE",   Material.DIAMOND_AXE,
            WeaponQuality.RARE,      5, 11, -0.3,  8, "§7+20% damage to targets below 30% HP."));
        reg(w("berserker_cleaver", "Berserker Cleaver", "AXE",   Material.DIAMOND_AXE,
            WeaponQuality.EPIC,      6, 14, -0.2, 12, "§5Each kill grants a stack of Fury."));
        reg(w("ragnarok_axe",      "Ragnarok Axe",      "AXE",   Material.NETHERITE_AXE,
            WeaponQuality.LEGENDARY, 7, 18, -0.1, 20, "§6The axe that will cleave the world tree."));

        // ── HAMMER ────────────────────────────────────────────────────────────
        reg(w("stone_maul",        "Stone Maul",        "HAMMER", Material.MACE,
            WeaponQuality.COMMON,    2,  8, -0.5,  3, "§7A crude but heavy bludgeon."));
        reg(w("iron_warhammer",    "Iron Warhammer",    "HAMMER", Material.MACE,
            WeaponQuality.UNCOMMON,  3, 10, -0.5,  5, "§7Sends enemies flying on impact."));
        reg(w("stonecrusher",      "Stonecrusher",      "HAMMER", Material.MACE,
            WeaponQuality.RARE,      5, 13, -0.6,  8, "§7Stagger chance 40% on each hit."));
        reg(w("guardian_bulwark",  "Guardian Bulwark",  "HAMMER", Material.MACE,
            WeaponQuality.EPIC,      6, 15, -0.5, 12, "§5+Resistance I while wielding."));
        reg(w("mjolnir",           "Mjolnir",           "HAMMER", Material.MACE,
            WeaponQuality.LEGENDARY, 8, 20, -0.3, 20, "§6The thunder god's hammer.",
            "§6Strikes call lightning on critical hit"));

        // ── BOW ───────────────────────────────────────────────────────────────
        reg(w("hunters_bow",       "Hunter's Bow",      "BOW",   Material.BOW,
            WeaponQuality.COMMON,    3,  5,  0,   3, "§7A standard hunting bow."));
        reg(w("recurve_bow",       "Recurve Bow",       "BOW",   Material.BOW,
            WeaponQuality.UNCOMMON,  4,  7,  0,   5, "§7Improved draw, faster shots."));
        reg(w("shadowshot",        "Shadowshot",        "BOW",   Material.BOW,
            WeaponQuality.RARE,      5,  9,  0,   8, "§7Arrows pierce light armor.",
            "§7+Pierce chance 25%"));
        reg(w("phantom_crossbow",  "Phantom Crossbow",  "BOW",   Material.CROSSBOW,
            WeaponQuality.EPIC,      6, 12,  0.1, 12, "§5Loaded bolts remain ready indefinitely."));
        reg(w("yggdrasil_bow",     "Yggdrasil Bow",     "BOW",   Material.BOW,
            WeaponQuality.LEGENDARY, 7, 16,  0.2, 20, "§6Arrows become lightning at range.",
            "§6Full-draw shots always crit"));

        // ── STAFF ─────────────────────────────────────────────────────────────
        reg(w("apprentice_staff",  "Apprentice Staff",  "STAFF", Material.BLAZE_ROD,
            WeaponQuality.COMMON,    2,  4,  0,   3, "§7A basic conduit for magic."));
        reg(w("channeling_rod",    "Channeling Rod",    "STAFF", Material.BLAZE_ROD,
            WeaponQuality.UNCOMMON,  3,  5,  0,   5, "§7+5% spell damage."));
        reg(w("arcane_focus",      "Arcane Focus",      "STAFF", Material.BLAZE_ROD,
            WeaponQuality.RARE,      5,  7,  0,   8, "§7-10% mana cost on all spells."));
        reg(w("void_scepter",      "Void Scepter",      "STAFF", Material.BLAZE_ROD,
            WeaponQuality.EPIC,      6,  9,  0,  12, "§5Spells have 15% chance to not consume mana."));
        reg(w("staff_of_ymir",     "Staff of Ymir",     "STAFF", Material.BLAZE_ROD,
            WeaponQuality.LEGENDARY, 7, 12,  0.1, 20, "§6All spell damage +25%.",
            "§6Legendary frost giant's conduit"));
    }

    private void freeze() {
        Map<String, WeaponDefinition> frozenById = new LinkedHashMap<>(byId);
        Map<String, List<String>> frozenByWeapon = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : byWeapon.entrySet()) {
            frozenByWeapon.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        byId = Collections.unmodifiableMap(frozenById);
        byWeapon = Collections.unmodifiableMap(frozenByWeapon);
    }
}
