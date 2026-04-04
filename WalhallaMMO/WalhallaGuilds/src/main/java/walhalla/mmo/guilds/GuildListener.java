package walhalla.mmo.guilds;

import walhalla.mmo.guilds.model.Guild;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GuildListener implements Listener {

    private final GuildManager guildManager;
    /** Players with guild chat mode active — all chat goes to guild only. */
    private final Set<UUID> guildChatMode = ConcurrentHashMap.newKeySet();

    public GuildListener(GuildManager guildManager) {
        this.guildManager = guildManager;
    }

    // ── Quit: clear per-session state ─────────────────────────────────────────

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        guildChatMode.remove(event.getPlayer().getUniqueId());
    }

    // ── PvP protection: cancel damage between guildmates ─────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        Guild guild = guildManager.getGuildOf(attacker.getUniqueId());
        if (guild == null) return;
        if (!guild.hasMember(victim.getUniqueId())) return;

        event.setCancelled(true);
        attacker.sendMessage("§c[Gremio] No puedes atacar a §f" + victim.getName()
            + " §c— es tu compañero de gremio.");
    }

    // ── /gc <msg>  or  /gc (toggle) ───────────────────────────────────────────

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (!raw.toLowerCase().startsWith("/gc")) return;

        // Only intercept "/gc" and "/gc <...>", not "/gcreate" etc.
        if (raw.length() > 3 && raw.charAt(3) != ' ') return;

        event.setCancelled(true);
        Player p = event.getPlayer();
        String rest = raw.length() > 4 ? raw.substring(4).trim() : "";

        if (rest.isEmpty()) {
            // Toggle guild chat mode
            Guild guild = guildManager.getGuildOf(p.getUniqueId());
            if (guild == null) { p.sendMessage("§cNo perteneces a ningún gremio."); return; }

            if (guildChatMode.remove(p.getUniqueId())) {
                p.sendMessage("§7[Gremio] Chat de gremio §cdesactivado§7. Volviste al chat global.");
            } else {
                guildChatMode.add(p.getUniqueId());
                p.sendMessage("§7[Gremio] Chat de gremio §aactivado§7. Tus mensajes van al gremio.");
            }
        } else {
            // One-time guild message
            sendToGuild(p, rest);
        }
    }

    // ── Guild chat mode: redirect all chat to guild members ───────────────────

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player p = event.getPlayer();
        if (!guildChatMode.contains(p.getUniqueId())) return;

        Guild guild = guildManager.getGuildOf(p.getUniqueId());
        if (guild == null) {
            guildChatMode.remove(p.getUniqueId());
            return; // let normal chat through
        }

        event.setCancelled(true);
        sendToGuild(p, event.getMessage());
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private void sendToGuild(Player sender, String message) {
        Guild guild = guildManager.getGuildOf(sender.getUniqueId());
        if (guild == null) { sender.sendMessage("§cNo perteneces a ningún gremio."); return; }

        String formatted = "§b[" + guild.getName() + "] §7" + sender.getName() + "§8: §f" + message;
        for (UUID memberUuid : guild.getMembers().keySet()) {
            Player member = Bukkit.getPlayer(memberUuid);
            if (member != null) member.sendMessage(formatted);
        }
        Bukkit.getConsoleSender().sendMessage(formatted);
    }
}
