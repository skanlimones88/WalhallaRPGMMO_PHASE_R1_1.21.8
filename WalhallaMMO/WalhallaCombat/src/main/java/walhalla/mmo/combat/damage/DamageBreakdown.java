package walhalla.mmo.combat.damage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Immutable snapshot of every intermediate step in DamageCalculator.calculateWithBreakdown().
 *
 * <p>Does NOT include the critical hit multiplier — that is applied in DamageListener
 * after this breakdown is returned.</p>
 */
public record DamageBreakdown(
    double base,
    double afterAffinity,
    double afterStat,
    double afterSubrole,
    double afterElement,
    double afterStatus,
    double afterDefense,
    double afterCombo,
    double finalDamage,
    // IP fields (populated even when scaling is off; ipScalingActive flags whether mult was applied)
    int     attackerItemPower,
    int     defenderItemPower,
    double  ipGapMultiplier,
    boolean ipScalingActive
) {

    /**
     * Formats the breakdown as chat-ready lines for admin debug output.
     *
     * @param attackerName display name of attacker
     * @param victimName   display name of victim
     * @param isCrit       whether a crit was applied after the breakdown (shown as note at bottom)
     */
    public List<String> toDebugLines(String attackerName, String victimName, boolean isCrit) {
        List<String> lines = new ArrayList<>();
        lines.add("§8[WalhallaCombat DEBUG] §e" + attackerName + " §7→ §e" + victimName);
        addLine(lines, "Base",           base,           0.0);
        addLine(lines, "Affinity",       afterAffinity,  base);
        addLine(lines, "Stat (STR/INT)", afterStat,      afterAffinity);
        addLine(lines, "Role/Subrole",   afterSubrole,   afterStat);
        addLine(lines, "Element",        afterElement,   afterSubrole);
        addLine(lines, "Status",         afterStatus,    afterElement);
        if (ipScalingActive) {
            lines.add(String.format(Locale.US, "§7Attacker IP:    §f%d", attackerItemPower));
            lines.add(String.format(Locale.US, "§7Defender  IP:   §f%d", defenderItemPower));
            lines.add(String.format(Locale.US, "§7IP gap mult:    §f%.2fx", ipGapMultiplier));
        }
        addLine(lines, "Defense",        afterDefense,   afterStatus);
        addLine(lines, "Combo",          afterCombo,     afterDefense);
        if (isCrit) {
            double withCrit = finalDamage * 1.75;
            lines.add(String.format(Locale.US, "§6§lFINAL (crit): §f§l%.2f §8(×1.75 crit)", withCrit));
        } else {
            lines.add(String.format(Locale.US, "§6§lFINAL: §f§l%.2f", finalDamage));
        }
        return lines;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static void addLine(List<String> lines, String label, double value, double prev) {
        // Skip lines where the value didn't change (no-op step)
        if (prev > 0.0 && Math.abs(value - prev) < 0.001) return;
        String delta = prev <= 0.0 ? "" : formatDelta(prev, value);
        lines.add(String.format(Locale.US, "§7%-16s §f%.2f%s", label + ":", value, delta));
    }

    private static String formatDelta(double before, double after) {
        double pct = (after - before) / before * 100.0;
        String sign  = pct >= 0 ? "+" : "";
        String color = pct >= 0.5 ? "§a" : (pct <= -0.5 ? "§c" : "§7");
        return " " + color + "(" + sign + String.format(Locale.US, "%.0f%%", pct) + ")";
    }
}
