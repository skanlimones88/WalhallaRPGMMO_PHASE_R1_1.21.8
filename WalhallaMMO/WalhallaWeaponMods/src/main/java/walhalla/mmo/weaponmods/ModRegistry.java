package walhalla.mmo.weaponmods;

import walhalla.mmo.weaponmods.model.ModType;
import walhalla.mmo.weaponmods.model.WeaponMod;

import java.util.*;
import java.util.stream.Collectors;

public class ModRegistry {

    private Map<String, WeaponMod> byId = new LinkedHashMap<>();

    public ModRegistry() {
        registerAll();
        freeze();
    }

    // ── Query ─────────────────────────────────────────────────────────────────

    public Optional<WeaponMod> get(String id) {
        return Optional.ofNullable(byId.get(id.toLowerCase()));
    }

    public List<WeaponMod> getAll() {
        return List.copyOf(byId.values());
    }

    public List<WeaponMod> getByType(ModType type) {
        return byId.values().stream().filter(m -> m.modType == type).collect(Collectors.toList());
    }

    /** Returns mods compatible with the given weapon key. */
    public List<WeaponMod> getForWeapon(String weaponKey) {
        return byId.values().stream()
            .filter(m -> m.weaponFilter == null || m.weaponFilter.equalsIgnoreCase(weaponKey))
            .collect(Collectors.toList());
    }

    // ── Registration ─────────────────────────────────────────────────────────

    private void reg(WeaponMod mod) {
        byId.put(mod.id.toLowerCase(), mod);
    }

    private WeaponMod m(String id, String name, String desc, ModType type,
                        String fx, double val, double proc, String filter) {
        return new WeaponMod(id, name, desc, type, fx, val, proc, filter);
    }

    private void registerAll() {
        // ── DAMAGE mods (passive flat bonus) ──────────────────────────────────
        reg(m("sharp_i",    "Sharpness I",   "+2 attack damage",    ModType.DAMAGE, "FLAT_DAMAGE",  2,  0,  null));
        reg(m("sharp_ii",   "Sharpness II",  "+4 attack damage",    ModType.DAMAGE, "FLAT_DAMAGE",  4,  0,  null));
        reg(m("brutal_i",   "Brutality I",   "+10% damage to mobs", ModType.DAMAGE, "PCT_DAMAGE",   0.10, 0, null));
        reg(m("brutal_ii",  "Brutality II",  "+20% damage to mobs", ModType.DAMAGE, "PCT_DAMAGE",   0.20, 0, null));
        reg(m("pvp_edge",   "PvP Edge",      "+15% damage vs players",ModType.DAMAGE,"PVP_DAMAGE",  0.15, 0, null));

        // ── SPEED mods ────────────────────────────────────────────────────────
        reg(m("haste_i",    "Haste I",       "+0.5 attack speed",   ModType.SPEED, "ATK_SPEED",    0.5, 0,  null));
        reg(m("haste_ii",   "Haste II",      "+1.0 attack speed",   ModType.SPEED, "ATK_SPEED",    1.0, 0,  null));
        reg(m("swift_draw", "Swift Draw",    "Bow charge 15% faster",ModType.SPEED,"BOW_SPEED",    0.15,0,  "BOW"));

        // ── PROC mods ─────────────────────────────────────────────────────────
        reg(m("lifesteal_i","Lifesteal I",   "15% chance: heal 3 HP",    ModType.PROC, "LIFESTEAL", 3,   0.15, null));
        reg(m("lifesteal_ii","Lifesteal II", "20% chance: heal 6 HP",    ModType.PROC, "LIFESTEAL", 6,   0.20, null));
        reg(m("ignite",     "Ignition",      "20% chance: 3s burn",      ModType.PROC, "IGNITE",    3,   0.20, null));
        reg(m("freeze",     "Frost Touch",   "15% chance: FROZEN 1s",    ModType.PROC, "FREEZE",    20,  0.15, null));
        reg(m("stun_proc",  "Stunner",       "10% chance: Stun 0.5s",    ModType.PROC, "STUN",      10,  0.10, null));
        reg(m("weaken_proc","Weakening",     "25% chance: Weakness 3s",  ModType.PROC, "WEAKEN",    60,  0.25, null));
        reg(m("mana_drain", "Mana Drain",    "15% chance: +5 mana on hit",ModType.PROC,"MANA_DRAIN",5,   0.15, "STAFF"));

        // ── SPECIAL mods ─────────────────────────────────────────────────────
        reg(m("execute",    "Execute",       "Deals +50% dmg below 20% HP",  ModType.SPECIAL,"EXECUTE",    0.50, 0,   "SWORD"));
        reg(m("true_strike","True Strike",   "Ignores 30% of armor",          ModType.SPECIAL,"ARMOR_PIERCE",0.30, 0, null));
        reg(m("vampiric",   "Vampiric",      "Heal 5% of ALL damage dealt",   ModType.SPECIAL,"LIFESTEAL_PCT",0.05,0, null));
        reg(m("arcane_amp", "Arcane Amp",    "+20% spell damage while held",  ModType.SPECIAL,"SPELL_AMP",  0.20, 0,  "STAFF"));
        reg(m("storm_call", "Storm Call",    "On kill: strike lightning AoE", ModType.SPECIAL,"KILL_LIGHTNING",0,0.0, null));
    }

    private void freeze() {
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }
}
