package walhalla.mmo.visuals.identity;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import walhalla.mmo.core.api.player.Branch;

/**
 * Visual identity of each {@link Branch}: icon + color for nameplates and chat.
 *
 * <p>Colors + icons are derived from the canonical archetype of each branch.
 * Kept in one place so nameplate + chat + any future HUD element stay consistent.</p>
 */
public final class BranchStyle {

    private BranchStyle() {}

    /** Single-glyph icon representing the branch. */
    public static String icon(Branch branch) {
        if (branch == null) return "✦";
        return switch (branch) {
            case GUERRERO   -> "⚔";
            case MAGO       -> "✦";
            case TANQUE     -> "⛊";
            case CAZADOR    -> "➳";
            case LENYADOR   -> "⚘";
            case MINERO     -> "⛏";
            case HERRERO    -> "⚒";
            case PESCADOR   -> "≈";
            case DON_HIERBAS-> "❀";
        };
    }

    /** Adventure TextColor of the branch. */
    public static TextColor color(Branch branch) {
        if (branch == null) return NamedTextColor.WHITE;
        return switch (branch) {
            case GUERRERO   -> NamedTextColor.RED;
            case MAGO       -> NamedTextColor.LIGHT_PURPLE;
            case TANQUE     -> NamedTextColor.GRAY;
            case CAZADOR    -> NamedTextColor.GREEN;
            case LENYADOR   -> NamedTextColor.DARK_GREEN;
            case MINERO     -> NamedTextColor.DARK_GRAY;
            case HERRERO    -> NamedTextColor.GOLD;
            case PESCADOR   -> NamedTextColor.AQUA;
            case DON_HIERBAS-> NamedTextColor.GREEN;
        };
    }

    /** Legacy §-code equivalent of {@link #color(Branch)} for builders that still use strings. */
    public static String legacyColor(Branch branch) {
        if (branch == null) return "§f";
        return switch (branch) {
            case GUERRERO   -> "§c";
            case MAGO       -> "§d";
            case TANQUE     -> "§7";
            case CAZADOR    -> "§a";
            case LENYADOR   -> "§2";
            case MINERO     -> "§8";
            case HERRERO    -> "§6";
            case PESCADOR   -> "§b";
            case DON_HIERBAS-> "§a";
        };
    }

    /** Human-readable name of the branch (falls back to "Sin Rama" if null). */
    public static String displayName(Branch branch) {
        return branch == null ? "Sin Rama" : branch.getDisplayName();
    }
}
