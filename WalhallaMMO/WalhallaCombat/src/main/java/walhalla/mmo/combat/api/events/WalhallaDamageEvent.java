package walhalla.mmo.combat.api.events;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Fired by WalhallaCombat after calculating custom damage.
 * Other modules can listen to this to apply additional multipliers.
 */
public class WalhallaDamageEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player attacker;
    private final Entity victim;
    private final DamageType damageType;
    private final Set<Element> elements;
    /** Combined element (may be null). */
    private final StatusEffect combinedElement;

    private double finalDamage;
    private boolean cancelled = false;

    public WalhallaDamageEvent(Player attacker, Entity victim, DamageType damageType,
                               Set<Element> elements, StatusEffect combinedElement,
                               double finalDamage) {
        this.attacker = attacker;
        this.victim = victim;
        this.damageType = damageType;
        this.elements = elements.isEmpty() ? Collections.emptySet() : EnumSet.copyOf(elements);
        this.combinedElement = combinedElement;
        this.finalDamage = finalDamage;
    }

    public Player getAttacker() { return attacker; }
    public Entity getVictim() { return victim; }
    public DamageType getDamageType() { return damageType; }
    public Set<Element> getElements() { return elements; }
    /** The combined element status effect, or null if no combination. */
    public StatusEffect getCombinedElement() { return combinedElement; }

    public double getFinalDamage() { return finalDamage; }
    public void setFinalDamage(double damage) { this.finalDamage = Math.max(0, damage); }

    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
