package walhalla.mmo.bosses;

import walhalla.mmo.bosses.model.BossDefinition;
import walhalla.mmo.bosses.model.BossPhase;

import org.bukkit.entity.EntityType;

import java.util.*;

public class BossRegistry {

    private Map<String, BossDefinition> byId = new LinkedHashMap<>();

    public BossRegistry() {
        registerAll();
        freeze();
    }

    public Optional<BossDefinition> get(String id) {
        return Optional.ofNullable(byId.get(id.toLowerCase()));
    }

    public List<BossDefinition> getAll() {
        return List.copyOf(byId.values());
    }

    private void reg(BossDefinition def) {
        byId.put(def.id.toLowerCase(), def);
    }

    private void registerAll() {
        // ── CONTESTED dungeon boss ────────────────────────────────────────────
        // Guardián del Foso — Zombie with 3 phases
        reg(new BossDefinition(
            "guardian_foso", "§cGuardián del Foso",
            EntityType.ZOMBIE,
            300.0,
            List.of(
                new BossPhase(0.75, 0.1,  "GROUND_SLAM",  100, "§c[BOSS] §eGuardián del Foso §a— §7Fase II activada!"),
                new BossPhase(0.40, 0.25, "RAGE_STOMP",    60, "§c[BOSS] §eGuardián del Foso §c— §l¡ENRAIZADO! Fase III!")
            ),
            "guardian_foso",
            500L, 30, "SWORD", 900
        ));

        // ── DANGEROUS dungeon boss ────────────────────────────────────────────
        // Señor de las Tinieblas — Warden, 2 phases
        reg(new BossDefinition(
            "senor_tinieblas", "§4Señor de las Tinieblas",
            EntityType.WARDEN,
            600.0,
            List.of(
                new BossPhase(0.50, 0.15, "SONIC_BURST",   80, "§c[BOSS] §eSeñor de las Tinieblas §c— ¡Mitad de vida! Oscuridad total!"),
                new BossPhase(0.20, 0.30, "DARKNESS_WAVE", 40, "§c[BOSS] §eSeñor de las Tinieblas §4— §l¡FURIA FINAL!")
            ),
            "senor_tinieblas",
            1200L, 60, "HAMMER", 900
        ));

        // ── BLACK dungeon boss ────────────────────────────────────────────────
        // Alma Maldita — Wither Skeleton converted, 3 phases
        reg(new BossDefinition(
            "alma_maldita", "§5Alma Maldita",
            EntityType.WITHER_SKELETON,
            800.0,
            List.of(
                new BossPhase(0.70, 0.1,  "WITHER_CALL",   120, "§5[BOSS] §eAlma Maldita §7— Fase II: §5¡Las sombras responden!"),
                new BossPhase(0.40, 0.2,  "SOUL_DRAIN",     80, "§5[BOSS] §eAlma Maldita §5— §lFase III: ¡Drenaje de almas!"),
                new BossPhase(0.15, 0.4,  "DEATH_NOVA",     50, "§5[BOSS] §eAlma Maldita §4— §l¡NOVA MORTAL! Fase final!")
            ),
            "alma_maldita",
            2000L, 100, "AXE", 900
        ));

        // ── CORRUPTED dungeon boss ────────────────────────────────────────────
        // Campeón Corrupto — Elder Guardian, 3 phases
        reg(new BossDefinition(
            "campeon_corrupto", "§6Campeón Corrupto",
            EntityType.ELDER_GUARDIAN,
            1000.0,
            List.of(
                new BossPhase(0.75, 0.05, "MINING_FATIGUE",  100, "§6[BOSS] §eCampeón Corrupto §7— ¡Sello de Fatiga activado!"),
                new BossPhase(0.45, 0.15, "GUARDIAN_BEAM",    60, "§6[BOSS] §eCampeón Corrupto §6— §lLaser de guardián!"),
                new BossPhase(0.20, 0.30, "CORRUPTION_FIELD", 40, "§6[BOSS] §eCampeón Corrupto §4— §l¡CAMPO DE CORRUPCIÓN TOTAL!")
            ),
            "campeon_corrupto",
            4000L, 200, "STAFF", 900
        ));
    }

    private void freeze() {
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }
}
