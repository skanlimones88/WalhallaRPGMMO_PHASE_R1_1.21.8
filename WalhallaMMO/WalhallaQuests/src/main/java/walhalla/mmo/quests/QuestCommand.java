package walhalla.mmo.quests;

import walhalla.mmo.quests.db.QuestDatabase;
import walhalla.mmo.quests.model.QuestDefinition;
import walhalla.mmo.quests.model.QuestObjective;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * /quest list              — show all quests + status
 * /quest available         — show startable quests
 * /quest start <id>        — start a quest
 * /quest info <id>         — detailed quest info + progress
 * /quest claim <id>        — claim reward for completed quest
 * /quest active            — show active quests with progress
 */
public class QuestCommand implements CommandExecutor, TabCompleter {

    private final QuestRegistry registry;
    private final QuestManager  questManager;

    public QuestCommand(QuestRegistry registry, QuestManager questManager) {
        this.registry     = registry;
        this.questManager = questManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cSolo jugadores."); return true; }
        if (args.length == 0) { cmdActive(p); return true; }
        switch (args[0].toLowerCase()) {
            case "list"      -> cmdList(p);
            case "available" -> cmdAvailable(p);
            case "start"     -> cmdStart(p, args);
            case "info"      -> cmdInfo(p, args);
            case "claim"     -> cmdClaim(p, args);
            case "active"    -> cmdActive(p);
            default          -> cmdActive(p);
        }
        return true;
    }

    private void cmdList(Player p) {
        p.sendMessage("§6=== Todas las Misiones ===");
        questManager.getAllQuestsAsync(p.getUniqueId(), rows -> {
            Map<String, QuestDatabase.QuestRow> byQuestId = new HashMap<>();
            rows.forEach(r -> byQuestId.put(r.questId(), r));

            for (QuestDefinition def : registry.getAll()) {
                QuestDatabase.QuestRow row = byQuestId.get(def.id);
                String status = row != null ? switch (row.status()) {
                    case "ACTIVE"    -> "§e[ACTIVA]";
                    case "COMPLETE"  -> "§a[COMPLETA]";
                    case "CLAIMED"   -> def.repeatable ? "§7[RECLAMADA — repetible]" : "§7[RECLAMADA]";
                    case "EXPIRED"   -> "§c[EXPIRADA]";
                    default -> "§7[?]";
                } : "§8[disponible]";
                p.sendMessage(status + " §f" + def.displayName + " §8— §7" + def.id
                    + (def.repeatable ? " §8(rep)" : ""));
            }
        });
    }

    private void cmdAvailable(Player p) {
        p.sendMessage("§6=== Misiones Disponibles ===");
        questManager.getAllQuestsAsync(p.getUniqueId(), rows -> {
            Map<String, QuestDatabase.QuestRow> byQuestId = new HashMap<>();
            rows.forEach(r -> byQuestId.put(r.questId(), r));

            for (QuestDefinition def : registry.getAll()) {
                QuestDatabase.QuestRow row = byQuestId.get(def.id);
                boolean canStart = row == null
                    || ("CLAIMED".equals(row.status()) && def.repeatable);
                if (!canStart) continue;
                p.sendMessage("§e" + def.displayName + " §8— §7" + def.description);
                p.sendMessage("  §8Recompensa: §6" + def.rewardWcoin + " WCOIN §8| §7Gloria: " + def.rewardGloria
                    + " §8| §7/quest start " + def.id);
            }
        });
    }

    private void cmdStart(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUso: /quest start <id>"); return; }
        questManager.startQuestAsync(p, args[1], result -> {
            switch (result) {
                case OK              -> p.sendMessage("§a[Quest] Misión iniciada: §e"
                    + registry.get(args[1]).map(d -> d.displayName).orElse(args[1]));
                case ALREADY_ACTIVE       -> p.sendMessage("§cYa tienes esta misión activa.");
                case ALREADY_CLAIMED      -> p.sendMessage("§cYa completaste esta misión.");
                case TIER_TOO_LOW         -> p.sendMessage("§cNecesitas mayor afinidad para esta misión.");
                case PREREQUISITE_NOT_MET -> p.sendMessage("§cDebes completar las misiones previas antes de iniciar esta.");
                case NOT_FOUND            -> p.sendMessage("§cMisión no encontrada: §e" + args[1]);
            }
        });
    }

    private void cmdInfo(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUso: /quest info <id>"); return; }
        QuestDefinition def = registry.get(args[1]).orElse(null);
        if (def == null) { p.sendMessage("§cMisión no encontrada: §e" + args[1]); return; }

        p.sendMessage("§6══ " + def.displayName + " ══");
        p.sendMessage("§7" + def.description);
        p.sendMessage("§8──────────────────");
        p.sendMessage("§7Recompensas: §6" + def.rewardWcoin + " WCOIN"
            + (def.rewardGloria > 0 ? " §8| §7Gloria: " + def.rewardGloria : "")
            + (def.rewardAffinityKey != null ? " §8| §7+" + def.rewardAffinityXp + " " + def.rewardAffinityKey + " XP" : ""));
        if (!def.prerequisites.isEmpty())
            p.sendMessage("§7Requiere: §e" + String.join(", ", def.prerequisites));
        if (def.timeoutSeconds > 0)
            p.sendMessage("§7Tiempo límite: §e" + formatTimeout(def.timeoutSeconds));

        questManager.getQuestRowAsync(p.getUniqueId(), def.id, row -> {
            if (row.isPresent() && "ACTIVE".equals(row.get().status())) {
                p.sendMessage("§8──── Progreso ────");
                int[] prog = row.get().progress();
                for (int i = 0; i < def.objectives.size(); i++) {
                    QuestObjective obj = def.objectives.get(i);
                    int cur = i < prog.length ? prog[i] : 0;
                    p.sendMessage("  " + obj.formatProgress(cur));
                }
            } else {
                p.sendMessage("§8Objetivos:");
                def.objectives.forEach(obj -> p.sendMessage("  §7" + obj.description() + ": " + obj.required()));
            }
        });
    }

    private void cmdClaim(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUso: /quest claim <id>"); return; }
        QuestDefinition def = registry.get(args[1]).orElse(null);
        String name = def != null ? def.displayName : args[1];
        questManager.claimRewardAsync(p, args[1], result -> {
            switch (result) {
                case OK           -> {
                    p.sendMessage("§6[Quest] §aRecompensas recibidas por: §e" + name);
                    if (def != null) p.sendMessage("  §6+" + def.rewardWcoin + " WCOIN"
                        + (def.rewardGloria > 0 ? " §8| §7+" + def.rewardGloria + " Gloria" : ""));
                }
                case NOT_COMPLETE -> p.sendMessage("§cLa misión no está completada todavía.");
                case NOT_ACTIVE   -> p.sendMessage("§cNo tienes esta misión activa.");
                case NOT_FOUND    -> p.sendMessage("§cMisión no encontrada: §e" + args[1]);
            }
        });
    }

    private void cmdActive(Player p) {
        questManager.getActiveQuestsAsync(p.getUniqueId(), active -> {
            if (active.isEmpty()) {
                p.sendMessage("§7No tienes misiones activas. Usa §e/quest available §7para ver misiones.");
                return;
            }
            p.sendMessage("§6=== Misiones Activas (" + active.size() + ") ===");
            for (var row : active) {
                QuestDefinition def = registry.get(row.questId()).orElse(null);
                if (def == null) continue;
                p.sendMessage("§e" + def.displayName + " §8— §f/quest info " + def.id);
                int[] prog = row.progress();
                for (int i = 0; i < def.objectives.size(); i++) {
                    int cur = i < prog.length ? prog[i] : 0;
                    p.sendMessage("  " + def.objectives.get(i).formatProgress(cur));
                }
            }
        });
    }

    private static String formatTimeout(int seconds) {
        if (seconds < 60)   return seconds + "s";
        if (seconds < 3600) return (seconds / 60) + "m";
        return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("list","available","start","info","claim","active");
        if (args.length == 2 && List.of("start","info","claim").contains(args[0].toLowerCase())) {
            return registry.getAll().stream().map(q -> q.id).collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}
