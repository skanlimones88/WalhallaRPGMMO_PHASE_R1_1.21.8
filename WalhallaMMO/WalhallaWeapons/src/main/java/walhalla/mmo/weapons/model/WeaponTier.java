package walhalla.mmo.weapons.model;

/** Quality tier of a custom weapon. Drives lore color and damage multiplier. */
public enum WeaponTier {
    COMMON    ("§f", "Common",    1.00),
    UNCOMMON  ("§a", "Uncommon",  1.10),
    RARE      ("§9", "Rare",      1.22),
    EPIC      ("§5", "Epic",      1.38),
    LEGENDARY ("§6", "Legendary", 1.60);

    public final String color;
    public final String displayName;
    /** Multiplier applied on top of base damage. */
    public final double damageMultiplier;

    WeaponTier(String color, String displayName, double damageMultiplier) {
        this.color             = color;
        this.displayName       = displayName;
        this.damageMultiplier  = damageMultiplier;
    }
}
