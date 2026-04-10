package walhalla.mmo.skills;

import walhalla.mmo.skills.model.SkillSlot;

import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

/**
 * Routes the 4 skill keybinds to SkillEngine.
 *
 * SLOT_1 → Q  (PlayerDropItemEvent)    — weaponKey passed from dropped item
 * SLOT_2 → F  not sneaking             — only triggers if weapon in hand
 * SLOT_3 → Sneak + Right-click         — only triggers if weapon in hand
 * SLOT_4 → F  while sneaking           — only triggers if weapon in hand
 */
public class SkillListener implements Listener {

    private final SkillEngine engine;

    public SkillListener(SkillEngine engine) {
        this.engine = engine;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent event) {
        Player p = event.getPlayer();
        // The item is already removed from hand when this fires — read from the dropped entity.
        String weaponKey = walhalla.mmo.core.api.WalhallaAPI.get()
            .getWeaponPath().getWeaponKey(event.getItemDrop().getItemStack());
        if (weaponKey == null) return;   // not a Walhalla weapon — allow normal drop
        event.setCancelled(true);
        engine.trigger(p, SkillSlot.SLOT_1, weaponKey);  // pass key explicitly
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player p = event.getPlayer();
        // Only intercept when holding a weapon
        String weaponKey = walhalla.mmo.core.api.WalhallaAPI.get()
            .getWeaponPath().getWeaponKey(p.getInventory().getItemInMainHand());
        if (weaponKey == null) return;
        event.setCancelled(true);
        if (p.isSneaking()) {
            engine.trigger(p, SkillSlot.SLOT_4, weaponKey);
        } else {
            engine.trigger(p, SkillSlot.SLOT_2, weaponKey);
        }
    }

    // ── Cast interruption ─────────────────────────────────────────────────────

    /** Interrupt cast when the caster takes damage. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageDuringCast(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        engine.interruptCast(p, "¡Interrumpido por daño!");
    }

    /** Interrupt cast when the caster moves (horizontal displacement > 0.1 blocks). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMoveDuringCast(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        if (!engine.isCasting(p.getUniqueId())) return;
        var from = event.getFrom();
        var to   = event.getTo();
        if (Math.abs(to.getX() - from.getX()) > 0.1 || Math.abs(to.getZ() - from.getZ()) > 0.1) {
            engine.interruptCast(p, "¡Interrumpido por movimiento!");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        if (!p.isSneaking()) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        // Only intercept when holding a weapon
        String weaponKey = walhalla.mmo.core.api.WalhallaAPI.get()
            .getWeaponPath().getWeaponKey(p.getInventory().getItemInMainHand());
        if (weaponKey == null) return;
        event.setCancelled(true);
        engine.trigger(p, SkillSlot.SLOT_3, weaponKey);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSkillArrowDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;
        if (!arrow.hasMetadata("walhalla_skill_projectile")) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (target == shooter) {
            event.setCancelled(true);
            return;
        }

        double baseDamage = event.getDamage();
        if (arrow.hasMetadata("walhalla_skill_damage") && !arrow.getMetadata("walhalla_skill_damage").isEmpty()) {
            baseDamage = arrow.getMetadata("walhalla_skill_damage").getFirst().asDouble();
        }

        event.setCancelled(true);
        engine.dealDamage(shooter, target, baseDamage);
        if (arrow.getPierceLevel() <= 0) {
            arrow.remove();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        engine.interruptCast(player, null);
        engine.getCooldowns().clearAll(player.getUniqueId());
    }
}
