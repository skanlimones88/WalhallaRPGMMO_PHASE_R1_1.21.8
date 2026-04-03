package walhalla.mmo.spells.model;

/** Magic school — determines element interactions and passive bonuses. */
public enum SpellSchool {
    FUEGO ("§c", "Fire magic — DoT, area denial, pure damage"),
    HIELO ("§b", "Ice magic — CC, slow, freeze"),
    RAYO  ("§e", "Lightning magic — chain, burst, stun"),
    ARCANO("§d", "Arcane magic — utility, buffs, mixed");

    public final String color;
    public final String description;

    SpellSchool(String color, String description) {
        this.color       = color;
        this.description = description;
    }
}
