package walhalla.mmo.menu;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/**
 * Player-facing guidance command.
 *
 * <p>/nextstep      -> explain next action
 * <p>/nextstep go   -> execute suggested command (if any)
 */
public class NextStepCommand implements CommandExecutor, TabCompleter {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cSolo jugadores.");
            return true;
        }

        ProgressionAdvisor.NextStep step = ProgressionAdvisor.evaluate(player);
        if (args.length > 0 && "go".equalsIgnoreCase(args[0])) {
            if (step.command() == null || step.command().isBlank()) {
                player.sendMessage("§e[Walhalla] §fEste paso no tiene comando automático.");
                player.sendMessage("§7Acción: §e" + step.action());
                return true;
            }
            player.sendMessage("§6[Walhalla] §fEjecutando recomendado: §e/" + step.command());
            player.performCommand(step.command());
            return true;
        }
        if (args.length > 0 && "plan".equalsIgnoreCase(args[0])) {
            player.sendMessage("§6[Walhalla] §eEstado de progreso");
            for (ProgressionAdvisor.ProgressCheckpoint cp : ProgressionAdvisor.checklist(player)) {
                String marker = cp.done() ? "§a✔ " : "§c✖ ";
                player.sendMessage(marker + "§f" + cp.label() + " §8- §7" + cp.detail());
            }
            player.sendMessage("§8Tip: usa §e/nextstep §8o §e/nextstep go");
            return true;
        }

        player.sendMessage("§6[Walhalla] §eSiguiente paso: §f" + step.title());
        player.sendMessage("§7Por qué: §f" + step.why());
        player.sendMessage("§7Acción: §e" + step.action());
        if (step.command() != null && !step.command().isBlank()) {
            player.sendMessage("§7Atajo: §f/" + step.command() + " §8(usa §e/nextstep go§8)");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String token = args[0].toLowerCase(Locale.ROOT);
            if ("go".startsWith(token)) return List.of("go");
            if ("plan".startsWith(token)) return List.of("plan");
        }
        return List.of();
    }
}
