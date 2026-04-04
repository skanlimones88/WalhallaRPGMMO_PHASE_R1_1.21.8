package walhalla.mmo.zones.listeners;

import org.bukkit.entity.Player;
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
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        if (!pvpManager.canAttack(attacker, victim)) {
            event.setCancelled(true);
            attacker.sendMessage("§c[Walhalla] PvP is not active here. " +
                (pvpManager.isPvpFlagged(attacker) ? "" : "Use /pvp to flag yourself."));
            return;
        }

        // Apply anti-zerg multiplier
        double mult = antiZerg.getDamageMultiplier(attacker);
        if (mult < 1.0) {
            event.setDamage(event.getDamage() * mult);
        }
    }
}
