package walhalla.mmo.core.integration;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;

import java.util.List;
import java.util.Map;

/**
 * Expands simple %token% placeholders and dispatches resulting commands as console.
 */
public final class TemplateCommands {

    private TemplateCommands() {}

    public static int dispatchAll(List<String> templates, Map<String, String> context) {
        if (templates == null || templates.isEmpty()) return 0;
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        int dispatched = 0;
        for (String template : templates) {
            String command = apply(template, context);
            if (command.isBlank()) continue;
            Bukkit.dispatchCommand(console, command);
            dispatched++;
        }
        return dispatched;
    }

    public static String apply(String template, Map<String, String> context) {
        if (template == null) return "";
        String out = template.trim();
        if (out.isEmpty()) return "";
        for (Map.Entry<String, String> entry : context.entrySet()) {
            String key = "%" + entry.getKey() + "%";
            out = out.replace(key, entry.getValue() == null ? "" : entry.getValue());
        }
        return out.trim();
    }
}
