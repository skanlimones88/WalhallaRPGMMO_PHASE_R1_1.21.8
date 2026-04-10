package walhalla.mmo.core.integration;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Expands simple %token% placeholders and dispatches resulting commands as console.
 */
public final class TemplateCommands {

    private static final Pattern COMMAND_BREAKERS = Pattern.compile("[\\r\\n;]");
    private static final Pattern CONTROL_CHARS = Pattern.compile("\\p{Cntrl}");

    private TemplateCommands() {}

    public static int dispatchAll(List<String> templates, Map<String, String> context) {
        if (templates == null || templates.isEmpty()) return 0;
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        int dispatched = 0;
        for (String template : templates) {
            String command = apply(template, context);
            String sanitized = sanitizeCommand(command);
            if (sanitized.isBlank()) continue;
            if (sanitized.startsWith("/")) {
                sanitized = sanitized.substring(1);
            }
            if (sanitized.isBlank()) continue;
            Bukkit.dispatchCommand(console, sanitized);
            dispatched++;
        }
        return dispatched;
    }

    public static String apply(String template, Map<String, String> context) {
        if (template == null) return "";
        String out = template.trim();
        if (out.isEmpty()) return "";
        if (context == null || context.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, String> entry : context.entrySet()) {
            String key = "%" + entry.getKey() + "%";
            out = out.replace(key, sanitizeTokenValue(entry.getValue()));
        }
        return out.trim();
    }

    private static String sanitizeTokenValue(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = COMMAND_BREAKERS.matcher(value).replaceAll(" ");
        normalized = CONTROL_CHARS.matcher(normalized).replaceAll("");
        return normalized.trim();
    }

    private static String sanitizeCommand(String command) {
        if (command == null) {
            return "";
        }
        String normalized = COMMAND_BREAKERS.matcher(command).replaceAll(" ");
        normalized = CONTROL_CHARS.matcher(normalized).replaceAll("");
        return normalized.trim();
    }
}
