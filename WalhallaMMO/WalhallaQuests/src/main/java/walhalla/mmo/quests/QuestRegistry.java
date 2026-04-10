package walhalla.mmo.quests;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import walhalla.mmo.quests.model.ObjectiveType;
import walhalla.mmo.quests.model.QuestDefinition;
import walhalla.mmo.quests.model.QuestObjective;

import java.io.File;
import java.util.*;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Loads quest definitions from {@code quests.yml}.
 * Add or modify quests by editing the file — no recompilation needed.
 */
public class QuestRegistry {

    private Map<String, QuestDefinition> byId = new LinkedHashMap<>();
    private final Logger log;

    public QuestRegistry(File questsFile, Logger log) {
        this.log = log;
        load(questsFile);
        freeze();
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public Optional<QuestDefinition> get(String id) {
        return Optional.ofNullable(byId.get(id.toLowerCase()));
    }

    public List<QuestDefinition> getAll() {
        return List.copyOf(byId.values());
    }

    public List<QuestDefinition> getRepeatable() {
        return byId.values().stream().filter(q -> q.repeatable).collect(Collectors.toList());
    }

    // ── YAML loading ──────────────────────────────────────────────────────────

    private void load(File file) {
        if (!file.exists()) {
            log.severe("[WalhallaQuests] quests.yml not found at " + file.getPath() + " — 0 quests loaded.");
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("quests");
        if (root == null) {
            log.warning("[WalhallaQuests] quests.yml has no 'quests' section — 0 quests loaded.");
            return;
        }

        for (String id : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(id);
            if (sec == null) continue;
            try {
                byId.put(id.toLowerCase(), parseQuest(id.toLowerCase(), sec));
            } catch (Exception ex) {
                log.warning("[WalhallaQuests] Skipping malformed quest '" + id + "': " + ex.getMessage());
            }
        }
    }

    private QuestDefinition parseQuest(String id, ConfigurationSection sec) {
        String displayName  = sec.getString("display-name", id);
        String description  = sec.getString("description", "");
        boolean repeatable  = sec.getBoolean("repeatable", false);
        int minAffinityTier = sec.getInt("min-affinity-tier", 0);
        int timeoutSeconds  = sec.getInt("timeout-seconds", 0);
        List<String> prerequisites = new ArrayList<>();
        for (String prereq : sec.getStringList("requires")) {
            if (!prereq.isBlank()) prerequisites.add(prereq.toLowerCase());
        }

        ConfigurationSection reward = sec.getConfigurationSection("reward");
        long rewardWcoin    = reward != null ? reward.getLong("wcoin", 0) : 0;
        int  rewardGloria   = reward != null ? reward.getInt("gloria", 0) : 0;
        String rewardAffinityKey = reward != null ? reward.getString("affinity-key", null) : null;
        int    rewardAffinityXp  = reward != null ? reward.getInt("affinity-xp", 0) : 0;

        List<QuestObjective> objectives = new ArrayList<>();
        List<?> objList = sec.getList("objectives", Collections.emptyList());
        for (Object raw : objList) {
            if (!(raw instanceof Map<?, ?> rawMap)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) rawMap;
            String typeName = String.valueOf(map.getOrDefault("type", "KILL_MOB"));
            ObjectiveType type;
            try {
                type = ObjectiveType.valueOf(typeName.toUpperCase());
            } catch (IllegalArgumentException e) {
                log.warning("[WalhallaQuests] Unknown objective type '" + typeName + "' in quest '" + id + "' — skipped.");
                continue;
            }
            String target  = String.valueOf(map.getOrDefault("target", "any"));
            int required   = map.get("required") instanceof Number n ? n.intValue() : 1;
            String desc    = String.valueOf(map.getOrDefault("description", ""));
            objectives.add(new QuestObjective(type, target, required, desc));
        }

        return new QuestDefinition(id, displayName, description, objectives,
            repeatable, minAffinityTier, timeoutSeconds, prerequisites,
            rewardWcoin, rewardGloria, rewardAffinityKey, rewardAffinityXp);
    }

    private void freeze() {
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }
}
