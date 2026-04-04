package walhalla.mmo.combat.status;

import walhalla.mmo.combat.api.StatusEffect;

/**
 * An active status effect instance on a specific entity.
 */
public class ActiveEffect {

    private final StatusEffect type;
    private long expiresAt;   // System.currentTimeMillis() + duration. 0 = permanent.
    private int stacks;       // Used by stackable effects like POISON, CORROSIVE

    public ActiveEffect(StatusEffect type, int stacks) {
        this.type = type;
        this.stacks = stacks;
        this.expiresAt = type.getDurationMs() > 0
            ? System.currentTimeMillis() + type.getDurationMs()
            : 0;
    }

    public StatusEffect getType() { return type; }
    public int getStacks() { return stacks; }

    public boolean isExpired() {
        return expiresAt > 0 && System.currentTimeMillis() > expiresAt;
    }

    /** Refresh duration and optionally add stacks. */
    public void refresh(int additionalStacks) {
        stacks = Math.min(stacks + additionalStacks, 10); // cap at 10 stacks
        if (type.getDurationMs() > 0) {
            expiresAt = System.currentTimeMillis() + type.getDurationMs();
        }
    }
}
