package walhalla.mmo.weaponmods.model;

/** Category of a weapon mod — drives which weapons can accept it and display color. */
public enum ModType {
    DAMAGE  ("§c", "Damage",   "Offensive — increases damage output"),
    SPEED   ("§e", "Speed",    "Offensive — increases attack speed or cooldown reduction"),
    PROC    ("§a", "Proc",     "Chance effects triggered on hit"),
    SPECIAL ("§d", "Special",  "Unique mods — powerful but limited to specific weapons");

    public final String color;
    public final String displayName;
    public final String description;

    ModType(String color, String displayName, String description) {
        this.color       = color;
        this.displayName = displayName;
        this.description = description;
    }
}
