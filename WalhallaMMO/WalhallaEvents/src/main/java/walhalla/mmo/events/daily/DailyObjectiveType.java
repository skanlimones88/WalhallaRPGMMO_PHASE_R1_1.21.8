package walhalla.mmo.events.daily;

import java.util.Random;

/**
 * Types of daily objectives. Each has a default target count.
 * Reward: WCOIN x2 multiplier + gear fragment (handled by DailyObjectiveManager).
 */
public enum DailyObjectiveType {
    KILL_MOBS   ("Kill §e%d §7mobs in any combat zone",       80, true),
    GATHER      ("Gather §e%d §7resource blocks (ore/log/herb/fish)", 20, true),
    DUNGEON     ("Complete §e%d §7dungeon run(s)",             1, false),
    REPAIR      ("Repair §e%d §7gear piece(s)",                5, false),
    SELL_MARKET ("Sell §e%d §7item(s) on the player market",   1, false),
    WORLD_EVENT ("Participate in §e%d §7world event(s)",       1, false);

    public final String descTemplate;
    public final int defaultTarget;
    public final boolean wired;

    DailyObjectiveType(String descTemplate, int defaultTarget, boolean wired) {
        this.descTemplate  = descTemplate;
        this.defaultTarget = defaultTarget;
        this.wired = wired;
    }

    public String describe(int target) {
        return String.format(descTemplate, target);
    }

    private static final DailyObjectiveType[] VALUES = values();
    private static final DailyObjectiveType[] WIRED_VALUES = java.util.Arrays.stream(values())
        .filter(type -> type.wired)
        .toArray(DailyObjectiveType[]::new);

    public static DailyObjectiveType random(Random rng) {
        return VALUES[rng.nextInt(VALUES.length)];
    }

    public static DailyObjectiveType randomWired(Random rng) {
        if (WIRED_VALUES.length == 0) return KILL_MOBS;
        return WIRED_VALUES[rng.nextInt(WIRED_VALUES.length)];
    }
}
