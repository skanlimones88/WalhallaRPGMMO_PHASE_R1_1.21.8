package walhalla.mmo.quests;

import walhalla.mmo.quests.model.ObjectiveType;
import walhalla.mmo.quests.model.QuestDefinition;
import walhalla.mmo.quests.model.QuestObjective;

import java.util.*;
import java.util.stream.Collectors;

public class QuestRegistry {

    private final Map<String, QuestDefinition> byId = new LinkedHashMap<>();

    public QuestRegistry() {
        registerAll();
    }

    public Optional<QuestDefinition> get(String id) {
        return Optional.ofNullable(byId.get(id.toLowerCase()));
    }

    public List<QuestDefinition> getAll() {
        return List.copyOf(byId.values());
    }

    public List<QuestDefinition> getRepeatable() {
        return byId.values().stream().filter(q -> q.repeatable).collect(Collectors.toList());
    }

    private void reg(QuestDefinition def) {
        byId.put(def.id.toLowerCase(), def);
    }

    private static QuestObjective obj(ObjectiveType type, String target, int required, String desc) {
        return new QuestObjective(type, target, required, desc);
    }

    private void registerAll() {
        // ── Story quests (one-time) ───────────────────────────────────────────

        reg(new QuestDefinition("primer_sangre", "Primer Sangre",
            "Demuestra tu valor eliminando a las primeras amenazas.",
            List.of(
                obj(ObjectiveType.KILL_MOB, "ZOMBIE",   20, "Mata Zombies"),
                obj(ObjectiveType.KILL_MOB, "SKELETON", 10, "Mata Esqueletos")
            ),
            false, 0,
            200L, 10, "SWORD", 50
        ));

        reg(new QuestDefinition("camino_del_guerrero", "Camino del Guerrero",
            "Forja tu destino como guerrero de Walhalla.",
            List.of(
                obj(ObjectiveType.REACH_AFFINITY, "SWORD", 1, "Alcanza tier 1 con SWORD"),
                obj(ObjectiveType.KILL_MOB, "any", 100, "Mata 100 enemigos")
            ),
            false, 1,
            500L, 25, "SWORD", 200
        ));

        reg(new QuestDefinition("forjador_de_runas", "Forjador de Runas",
            "Aprende el arte de la modificación de armas.",
            List.of(
                obj(ObjectiveType.GATHER_ITEM, "IRON_ORE",   30, "Recoge hierro"),
                obj(ObjectiveType.GATHER_ITEM, "GOLD_ORE",   10, "Recoge oro"),
                obj(ObjectiveType.GATHER_ITEM, "DIAMOND_ORE", 5, "Recoge diamantes")
            ),
            false, 0,
            400L, 15, null, 0
        ));

        reg(new QuestDefinition("primer_dungeon", "Primer Dungeon",
            "Adéntrate en las profundidades y regresa victorioso.",
            List.of(
                obj(ObjectiveType.COMPLETE_DUNGEON, "any", 1, "Completa un dungeon")
            ),
            false, 0,
            600L, 30, null, 0
        ));

        reg(new QuestDefinition("cazador_de_bosses", "Cazador de Bosses",
            "Derrota a un boss de dungeon para probar tu valor.",
            List.of(
                obj(ObjectiveType.KILL_BOSS, "any", 1, "Derrota un boss")
            ),
            false, 1,
            1000L, 50, null, 0
        ));

        reg(new QuestDefinition("leyenda_de_walhalla", "Leyenda de Walhalla",
            "Solo los más fuertes alcanzan esta distinción.",
            List.of(
                obj(ObjectiveType.REACH_AFFINITY, "SWORD",  3, "Tier 3 SWORD"),
                obj(ObjectiveType.KILL_BOSS,      "any",    3, "Derrota 3 bosses"),
                obj(ObjectiveType.COMPLETE_DUNGEON,"any",   5, "Completa 5 dungeons")
            ),
            false, 3,
            5000L, 500, null, 0
        ));

        // ── Repeatable weekly quests ──────────────────────────────────────────

        reg(new QuestDefinition("caza_semanal_basica", "Caza Semanal",
            "Misión semanal: elimina amenazas del territorio.",
            List.of(
                obj(ObjectiveType.KILL_MOB, "any", 200, "Mata 200 enemigos")
            ),
            true, 0,
            300L, 20, null, 0
        ));

        reg(new QuestDefinition("recoleccion_semanal", "Recolección Semanal",
            "Abastece al gremio con recursos del mundo.",
            List.of(
                obj(ObjectiveType.GATHER_ITEM, "any", 100, "Recoge 100 recursos")
            ),
            true, 0,
            250L, 15, null, 0
        ));

        reg(new QuestDefinition("conquista_semanal", "Conquista Semanal",
            "Completa dungeons esta semana.",
            List.of(
                obj(ObjectiveType.COMPLETE_DUNGEON, "any", 3, "Completa 3 dungeons")
            ),
            true, 1,
            800L, 40, null, 0
        ));

        reg(new QuestDefinition("mazo_del_destino", "El Mazo del Destino",
            "Hazte maestro del martillo.",
            List.of(
                obj(ObjectiveType.REACH_AFFINITY, "HAMMER", 2, "Tier 2 HAMMER"),
                obj(ObjectiveType.KILL_MOB,       "any",    50, "Mata 50 con HAMMER")
            ),
            false, 1,
            700L, 35, "HAMMER", 300
        ));
    }
}
