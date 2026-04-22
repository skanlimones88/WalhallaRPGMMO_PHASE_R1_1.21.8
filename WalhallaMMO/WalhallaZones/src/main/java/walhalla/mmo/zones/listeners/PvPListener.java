package walhalla.mmo.zones.listeners;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import walhalla.mmo.zones.managers.AntiZergManager;
import walhalla.mmo.zones.managers.PvPManager;

public class PvPListener implements Listener {

    private final PvPManager pvpManager;
    private final AntiZergManager antiZerg;

    public PvPListener(PvPManager pvpManager, AntiZergManager antiZerg) {
        this.pvpManager = pvpManager;
        this.antiZerg = antiZerg;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerAttackPlayer(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;
        if (attacker.getUniqueId().equals(victim.getUniqueId())) return;

        if (!pvpManager.canAttack(attacker, victim)) {
            event.setCancelled(true);
            attacker.sendMessage(ChatColor.RED + "[Walhalla] PvP is not active here. "
                + (pvpManager.isPvpFlagged(attacker) ? "" : "Use /pvp to flag yourself."));
            return;
        }

        // Apply anti-zerg multiplier
        double mult = antiZerg.getDamageMultiplier(attacker);
        if (mult < 1.0) {
            event.setDamage(event.getDamage() * mult);
        }
    }

    private Player resolveAttacker(org.bukkit.entity.Entity damager) {
        if (damager == null) return null;
        if (damager instanceof Player direct) return direct;
        if (damager instanceof Projectile projectile) {
            if (projectile.getShooter() instanceof Player shooter) return shooter;
            return null;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player igniter) {
            return igniter;
        }
        if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player source) {
            return source;
        }
        if (damager instanceof Tameable tameable && tameable.getOwner() instanceof Player owner) {
            return owner;
        }
        return null;
    }
}
