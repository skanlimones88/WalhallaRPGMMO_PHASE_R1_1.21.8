package walhalla.mmo.visuals.progression;

import org.bukkit.Color;
import walhalla.mmo.core.api.player.Branch;

/**
 * Self-contained branch → color/name mapping used by progression celebrations.
 *
 * <p>Kept local to {@code walhalla.mmo.visuals.progression} to avoid collision
 * with the parallel {@code walhalla.mmo.visuals.identity} work (nameplates /
 * chat formatting) — do NOT import from the identity package.</p>
 */
public final class BranchColorUtil {

    private BranchColorUtil() {}

    /** Adventure/legacy §-code color char for the given branch. */
    public static String legacyColor(Branch branch) {
        if (branch == null) return "§f";
        return switch (branch) {
            case GUERRERO    -> "§c"; // red
            case MAGO        -> "§b"; // aqua
            case TANQUE      -> "§7"; // gray
            case CAZADOR     -> "§2"; // dark green
            case LENYADOR    -> "§a"; // green
            case MINERO      -> "§8"; // dark gray
            case HERRERO     -> "§6"; // gold
            case PESCADOR    -> "§9"; // blue
            case DON_HIERBAS -> "§d"; // light purple
        };
    }

    /** Bukkit firework/particle RGB for the given branch. */
    public static Color fireworkColor(Branch branch) {
        if (branch == null) return Color.WHITE;
        return switch (branch) {
            case GUERRERO    -> Color.fromRGB(0xFF5555);
            case MAGO        -> Color.fromRGB(0x55FFFF);
            case TANQUE      -> Color.fromRGB(0xAAAAAA);
            case CAZADOR     -> Color.fromRGB(0x00AA00);
            case LENYADOR    -> Color.fromRGB(0x55FF55);
            case MINERO      -> Color.fromRGB(0x555555);
            case HERRERO     -> Color.fromRGB(0xFFAA00);
            case PESCADOR    -> Color.fromRGB(0x5555FF);
            case DON_HIERBAS -> Color.fromRGB(0xFF55FF);
        };
    }

    /** Display name for the branch, with legacy color prefix applied. */
    public static String coloredDisplayName(Branch branch) {
        if (branch == null) return "§f—";
        return legacyColor(branch) + branch.getDisplayName();
    }
}
