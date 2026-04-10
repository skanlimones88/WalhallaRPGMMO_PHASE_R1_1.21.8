package walhalla.mmo.weapons;

import walhalla.mmo.weapons.model.WeaponDefinition;
import walhalla.mmo.weapons.model.WeaponTier;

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

    public List<WeaponDefinition> getByTier(WeaponTier tier) {
        return byId.values().stream().filter(w -> w.tier == tier).collect(Collectors.toList());
    }

    // ── Registration ─────────────────────────────────────────────────────────

    private void reg(WeaponDefinition def) {
        byId.put(def.id.toLowerCase(), def);
        byWeapon.computeIfAbsent(def.weaponKey, k -> new ArrayList<>()).add(def.id.toLowerCase());
    }

    private WeaponDefinition w(String id, String name, String key, Material mat,
                                WeaponTier tier, double dmg, double spd, int xp, String... lore) {
        return new WeaponDefinition(id, name, key, mat, tier, dmg, spd, xp, List.of(lore));
    }

    private void registerAll() {
        // ── SWORD ─────────────────────────────────────────────────────────────
        reg(w("iron_longsword",    "Iron Longsword",    "SWORD", Material.IRON_SWORD,
            WeaponTier.COMMON,    6,  0,   3, "§7A reliable iron blade."));
        reg(w("steel_blade",       "Steel Blade",       "SWORD", Material.IRON_SWORD,
            WeaponTier.UNCOMMON,  7,  0,   5, "§7Tempered steel — holds an edge longer."));
        reg(w("crimson_edge",      "Crimson Edge",      "SWORD", Material.DIAMOND_SWORD,
            WeaponTier.RARE,      9,  0.1, 8, "§7Forged from ore touched by dragon fire.",
            "§c+Ignition on critical hit"));
        reg(w("soul_reaper",       "Soul Reaper",       "SWORD", Material.DIAMOND_SWORD,
            WeaponTier.EPIC,     12, -0.1, 12, "§5Life steal 3% on each hit."));
        reg(w("valkyrie_fang",     "Valkyrie's Fang",   "SWORD", Material.NETHERITE_SWORD,
            WeaponTier.LEGENDARY,15,  0.2, 20, "§6Blade of the Valkyries.",
            "§6Kills grant +2 bonus Gloria"));

        // ── AXE ───────────────────────────────────────────────────────────────
        reg(w("iron_hatchet",      "Iron Hatchet",      "AXE",   Material.IRON_AXE,
            WeaponTier.COMMON,    7, -0.2,  3, "§7A basic war axe."));
        reg(w("war_cleaver",       "War Cleaver",       "AXE",   Material.IRON_AXE,
            WeaponTier.UNCOMMON,  9, -0.2,  5, "§7Heavy blade, slow but devastating."));
        reg(w("executioner_axe",   "Executioner's Axe", "AXE",   Material.DIAMOND_AXE,
            WeaponTier.RARE,     11, -0.3,  8, "§7+20% damage to targets below 30% HP."));
        reg(w("berserker_cleaver", "Berserker Cleaver", "AXE",   Material.DIAMOND_AXE,
            WeaponTier.EPIC,     14, -0.2, 12, "§5Each kill grants a stack of Fury."));
        reg(w("ragnarok_axe",      "Ragnarok Axe",      "AXE",   Material.NETHERITE_AXE,
            WeaponTier.LEGENDARY,18, -0.1, 20, "§6The axe that will cleave the world tree."));

        // ── HAMMER ────────────────────────────────────────────────────────────
        reg(w("stone_maul",        "Stone Maul",        "HAMMER", Material.MACE,
            WeaponTier.COMMON,    8, -0.5,  3, "§7A crude but heavy bludgeon."));
        reg(w("iron_warhammer",    "Iron Warhammer",    "HAMMER", Material.MACE,
            WeaponTier.UNCOMMON,  10, -0.5,  5, "§7Sends enemies flying on impact."));
        reg(w("stonecrusher",      "Stonecrusher",      "HAMMER", Material.MACE,
            WeaponTier.RARE,     13, -0.6,  8, "§7Stagger chance 40% on each hit."));
        reg(w("guardian_bulwark",  "Guardian Bulwark",  "HAMMER", Material.MACE,
            WeaponTier.EPIC,     15, -0.5, 12, "§5+Resistance I while wielding."));
        reg(w("mjolnir",           "Mjolnir",           "HAMMER", Material.MACE,
            WeaponTier.LEGENDARY,20, -0.3, 20, "§6The thunder god's hammer.",
            "§6Strikes call lightning on critical hit"));

        // ── BOW ───────────────────────────────────────────────────────────────
        reg(w("hunters_bow",       "Hunter's Bow",      "BOW",   Material.BOW,
            WeaponTier.COMMON,    5,  0,   3, "§7A standard hunting bow."));
        reg(w("recurve_bow",       "Recurve Bow",       "BOW",   Material.BOW,
            WeaponTier.UNCOMMON,  7,  0,   5, "§7Improved draw, faster shots."));
        reg(w("shadowshot",        "Shadowshot",        "BOW",   Material.BOW,
            WeaponTier.RARE,      9,  0,   8, "§7Arrows pierce light armor.",
            "§7+Pierce chance 25%"));
        reg(w("phantom_crossbow",  "Phantom Crossbow",  "BOW",   Material.CROSSBOW,
            WeaponTier.EPIC,     12,  0.1, 12, "§5Loaded bolts remain ready indefinitely."));
        reg(w("yggdrasil_bow",     "Yggdrasil Bow",     "BOW",   Material.BOW,
            WeaponTier.LEGENDARY,16,  0.2, 20, "§6Arrows become lightning at range.",
            "§6Full-draw shots always crit"));

        // ── STAFF ─────────────────────────────────────────────────────────────
        reg(w("apprentice_staff",  "Apprentice Staff",  "STAFF", Material.BLAZE_ROD,
            WeaponTier.COMMON,    4,  0,   3, "§7A basic conduit for magic."));
        reg(w("channeling_rod",    "Channeling Rod",    "STAFF", Material.BLAZE_ROD,
            WeaponTier.UNCOMMON,  5,  0,   5, "§7+5% spell damage."));
        reg(w("arcane_focus",      "Arcane Focus",      "STAFF", Material.BLAZE_ROD,
            WeaponTier.RARE,      7,  0,   8, "§7-10% mana cost on all spells."));
        reg(w("void_scepter",      "Void Scepter",      "STAFF", Material.BLAZE_ROD,
            WeaponTier.EPIC,      9,  0,  12, "§5Spells have 15% chance to not consume mana."));
        reg(w("staff_of_ymir",     "Staff of Ymir",     "STAFF", Material.BLAZE_ROD,
            WeaponTier.LEGENDARY,12,  0.1, 20, "§6All spell damage +25%.",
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
