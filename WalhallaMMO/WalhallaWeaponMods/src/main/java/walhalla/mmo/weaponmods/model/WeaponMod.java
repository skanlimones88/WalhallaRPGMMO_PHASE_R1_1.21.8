package walhalla.mmo.weaponmods.model;

/**
 * Immutable mod descriptor.
 *
 * effectKey   : short string identifying the runtime effect  (e.g. "LIFESTEAL", "IGNITION")
 * effectValue : numeric magnitude (interpretation depends on effectKey)
 * procChance  : 0.0-1.0, used for PROC mods (ignored for passive mods)
 * weaponFilter: if not null/empty, only weapons matching this weaponKey can accept the mod
 */
public final class WeaponMod {

    public final String  id;
    public final String  displayName;
    public final String  description;
    public final ModType modType;
    public final String  effectKey;
    public final double  effectValue;
    public final double  procChance;
    /** null means any weapon accepts this mod; otherwise e.g. "SWORD" or "STAFF". */
    public final String  weaponFilter;

    public WeaponMod(String id, String displayName, String description,
                     ModType modType, String effectKey, double effectValue,
                     double procChance, String weaponFilter) {
        this.id           = id;
        this.displayName  = displayName;
        this.description  = description;
        this.modType      = modType;
        this.effectKey    = effectKey;
        this.effectValue  = effectValue;
        this.procChance   = procChance;
        this.weaponFilter = weaponFilter;
    }

    /** true if this mod's proc should trigger given a roll [0,1). */
    public boolean shouldProc(double roll) {
        return roll < procChance;
    }

    public String formatLoreLine() {
        return modType.color + "§l[" + modType.displayName + "] §r"
            + modType.color + displayName + " §7— " + description;
    }
}
