package walhalla.mmo.visuals.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code /walhallavisuals reload} — re-reads {@code visuals.yml} from disk
 * and updates the in-memory {@link VisualsConfig}. Permission:
 * {@code walhalla.admin.visuals}.
 */
public final class VisualsReloadCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "walhalla.admin.visuals";

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    public VisualsReloadCommand(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(Component.text(
                    "You lack permission (" + PERMISSION + ").", NamedTextColor.RED));
            return true;
        }

        if (args.length == 0 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage(Component.text(
                    "Usage: /" + label + " reload", NamedTextColor.YELLOW));
            return true;
        }

        try {
            config.reload();
        } catch (Throwable t) {
            plugin.getLogger().warning("visuals.yml reload failed: " + t.getMessage());
            sender.sendMessage(Component.text(
                    "Reload failed — check console.", NamedTextColor.RED));
            return true;
        }

        plugin.getLogger().info("visuals.yml reloaded by " + sender.getName());
        sender.sendMessage(Component.text(
                "visuals.yml reloaded.", NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String start = args[0].toLowerCase(Locale.ROOT);
            if ("reload".startsWith(start)) {
                return Collections.singletonList("reload");
            }
        }
        return Collections.emptyList();
    }
}
