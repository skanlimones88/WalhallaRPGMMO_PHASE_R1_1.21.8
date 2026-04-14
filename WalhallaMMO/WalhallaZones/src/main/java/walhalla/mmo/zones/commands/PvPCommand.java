package walhalla.mmo.zones.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.PvPManager;
import walhalla.mmo.zones.managers.ZoneManager;

public class PvPCommand implements CommandExecutor {

    private final PvPManager pvpManager;
    private final ZoneManager zoneManager;

    public PvPCommand(PvPManager pvpManager, ZoneManager zoneManager) {
        this.pvpManager = pvpManager;
        this.zoneManager = zoneManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("§cPlayer only."); return true; }

        ZoneType zone = zoneManager.getZoneType(player);
        if (!zone.isPvpOptIn()) {
            if (zone == ZoneType.INTRAMUROS) {
                sender.sendMessage("§c[Walhalla] PvP no está disponible en intramuros.");
            } else if (!zone.isPvpPossible()) {
                sender.sendMessage("§c[Walhalla] PvP no está disponible en zona " + zone + ".");
            } else {
                sender.sendMessage("§c[Walhalla] PvP is already forced active in " + zone + " zone.");
            }
            return true;
        }

        boolean flagged = pvpManager.togglePvP(player);
        if (flagged) {
            player.sendMessage("§c[Walhalla] §lPvP ENABLED §r§7— You are now a valid PvP target in Contested zones.");
        } else {
            player.sendMessage("§a[Walhalla] §lPvP DISABLED §r§7— You are no longer a PvP target.");
        }
        return true;
    }
}
