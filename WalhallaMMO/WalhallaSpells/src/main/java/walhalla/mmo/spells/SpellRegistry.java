package walhalla.mmo.spells;

import walhalla.mmo.spells.model.SpellDefinition;
import walhalla.mmo.spells.model.SpellSchool;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Central catalogue of every spell in the game.
 * WalhallaMenu queries this to display spell info.
 * Casting is handled by WalhallaSkills (keybind) or SpellScrolls (items).
 */
public class SpellRegistry {

    private Map<String, SpellDefinition> byId = new LinkedHashMap<>();

    public SpellRegistry() {
        registerAll();
        freeze();
    }

    // ── Query ─────────────────────────────────────────────────────────────────

    public Optional<SpellDefinition> get(String id) {
        if (id == null || id.isEmpty()) return Optional.empty();
        return Optional.ofNullable(byId.get(id.toLowerCase(java.util.Locale.ROOT)));
    }

    public List<SpellDefinition> getAll() {
        return List.copyOf(byId.values());
    }

    public List<SpellDefinition> getBySchool(SpellSchool school) {
        return byId.values().stream()
            .filter(s -> s.school == school)
            .collect(Collectors.toList());
    }

    /** Returns spells unlocked at or below the given affinity tier. */
    public List<SpellDefinition> getUnlocked(SpellSchool school, int affinityTier) {
        return getBySchool(school).stream()
            .filter(s -> s.minAffinityTier <= affinityTier)
            .collect(Collectors.toList());
    }

    public List<SpellDefinition> getScrollable() {
        return byId.values().stream().filter(s -> s.scrollable).collect(Collectors.toList());
    }

    // ── Registration ─────────────────────────────────────────────────────────

    private void reg(SpellDefinition def) {
        byId.put(def.id.toLowerCase(), def);
    }

    private void registerAll() {
        // ── FUEGO ─────────────────────────────────────────────────────────────
        reg(new SpellDefinition("fuego_bola",      "Bola de Fuego",    "Proyectil explosivo — AoE 3b, Ignition 2s",
            SpellSchool.FUEGO, 15, 80, 0, true));
        reg(new SpellDefinition("fuego_muro",      "Muro de Fuego",    "Barrera de llamas 4b — quema a quien cruce",
            SpellSchool.FUEGO, 25, 200, 1, true));
        reg(new SpellDefinition("fuego_meteoro",   "Meteorito",        "Proyectil de alta energía — daño masivo en impacto",
            SpellSchool.FUEGO, 40, 400, 2, true));
        reg(new SpellDefinition("fuego_inferno",   "Infierno",         "Lluvia de fuego AoE 8b, 3s — destrucción total",
            SpellSchool.FUEGO, 60, 600, 3, false));

        // ── HIELO ─────────────────────────────────────────────────────────────
        reg(new SpellDefinition("hielo_lanza",     "Lanza de Hielo",   "Proyectil que aplica FROZEN al impacto",
            SpellSchool.HIELO, 15, 80, 0, true));
        reg(new SpellDefinition("hielo_ventisca",  "Ventisca",         "Cono frontal — SLOW 40% por 3s a todos los enemigos",
            SpellSchool.HIELO, 25, 200, 1, true));
        reg(new SpellDefinition("hielo_tormenta",  "Tormenta de Hielo","Zona de hielo 5b — FROZEN a quien permanezca",
            SpellSchool.HIELO, 40, 400, 2, true));
        reg(new SpellDefinition("hielo_glaciar",   "Glaciar",          "Congela todo en 6b — FROZEN masivo 4s",
            SpellSchool.HIELO, 60, 600, 3, false));

        // ── RAYO ──────────────────────────────────────────────────────────────
        reg(new SpellDefinition("rayo_descarga",   "Descarga",         "Rayo directo — STUN 1s al objetivo",
            SpellSchool.RAYO, 15, 80, 0, true));
        reg(new SpellDefinition("rayo_sobrecarga", "Sobrecarga",       "Cadena 3 objetivos cercanos — STUN a todos",
            SpellSchool.RAYO, 25, 200, 1, true));
        reg(new SpellDefinition("rayo_tormenta",   "Tormenta Eléctrica","Lluvia de rayos AoE 6b — STUN + CHAIN",
            SpellSchool.RAYO, 40, 400, 2, true));
        reg(new SpellDefinition("rayo_supernova",  "Supernova Eléctrica","Explosión eléctrica masiva — máximo daño + STUN",
            SpellSchool.RAYO, 60, 600, 3, false));

        // ── ARCANO ────────────────────────────────────────────────────────────
        reg(new SpellDefinition("arcano_escudo",   "Escudo Arcano",    "Absorción 10 HP por 8s",
            SpellSchool.ARCANO, 20, 200, 0, true));
        reg(new SpellDefinition("arcano_proyectil","Proyectil Arcano", "Daño arcano puro — ignora armadura parcialmente",
            SpellSchool.ARCANO, 15, 80, 0, true));
        reg(new SpellDefinition("arcano_vision",   "Visión Arcana",    "Revela entidades en 20b por 10s (Night Vision)",
            SpellSchool.ARCANO, 10, 300, 1, true));
        reg(new SpellDefinition("arcano_teletransporte","Teletransporte","Teletransporta al punto de mira en 15b",
            SpellSchool.ARCANO, 30, 400, 2, false));
        reg(new SpellDefinition("arcano_tiempo",   "Distorsión Temporal","Ralentiza el tiempo local — Slow II + Haste II al caster 5s",
            SpellSchool.ARCANO, 50, 600, 3, false));
    }

    private void freeze() {
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }
}