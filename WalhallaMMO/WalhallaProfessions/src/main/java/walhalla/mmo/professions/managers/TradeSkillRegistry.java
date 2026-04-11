package walhalla.mmo.professions.managers;

import walhalla.mmo.core.api.player.Branch;

import java.util.List;
import java.util.Map;

/**
 * Named passive skill milestones for each trade branch.
 *
 * <p>Each branch has 5 passive nodes unlocking at levels 5, 15, 25, 40, 60.
 * Effects are applied in {@link ProfessionXPManager} and
 * {@link ProfessionResourceDropManager}.</p>
 *
 * <h3>Effect summary by branch</h3>
 * <ul>
 *   <li><b>LENYADOR</b> — bonus drop chance (+5%), +1 drop, Night Vision 3s, exotic log, +2 drops</li>
 *   <li><b>MINERO</b>   — bonus drop chance (+6%), +1 drop, Night Vision 3s, rare ore, +2 drops</li>
 *   <li><b>HERRERO</b>  — repair discount 5/15/25/35/50 % at each milestone</li>
 *   <li><b>PESCADOR</b> — 2 fish guaranteed, expanded pool, prismarine/ink, nautilus, guaranteed nautilus</li>
 *   <li><b>DON_HIERBAS</b> — +1 herb, Regen I 3s, double drop chance, rare ingredients, Regen while gathering</li>
 * </ul>
 */
public final class TradeSkillRegistry {

    public record TradePassive(
        Branch branch,
        int levelRequired,
        String id,
        String displayName,
        String description
    ) {}

    private static final Map<Branch, List<TradePassive>> PASSIVES = Map.of(
        Branch.LENYADOR, List.of(
            new TradePassive(Branch.LENYADOR,  5, "len_hacha_afilada",   "Hacha Afilada",      "+5% bonus log drop chance"),
            new TradePassive(Branch.LENYADOR, 15, "len_tala_experta",    "Tala Experta",        "+1 extra log when a bonus drop triggers"),
            new TradePassive(Branch.LENYADOR, 25, "len_vision_bosque",   "Visión del Bosque",   "Night Vision 3 s after each log chop"),
            new TradePassive(Branch.LENYADOR, 40, "len_madera_exotica",  "Madera Exótica",      "1 % chance to obtain a rare exotic log"),
            new TradePassive(Branch.LENYADOR, 60, "len_maestria_madera", "Maestría de la Madera","+2 logs on bonus drop; bonus-drop chance cap raised")
        ),
        Branch.MINERO, List.of(
            new TradePassive(Branch.MINERO,  5, "min_minero_eficiente",   "Minero Eficiente",    "+6% bonus ore drop chance"),
            new TradePassive(Branch.MINERO, 15, "min_ojo_minero",         "Ojo de Minero",       "+1 extra ore when a bonus drop triggers"),
            new TradePassive(Branch.MINERO, 25, "min_vision_subterranea", "Visión Subterránea",  "Night Vision 3 s after each ore mined"),
            new TradePassive(Branch.MINERO, 40, "min_extraccion_rara",    "Extracción Rara",     "Rare secondary mineral drop from high-tier ores"),
            new TradePassive(Branch.MINERO, 60, "min_maestro_minero",     "Maestro Minero",      "+2 ores on bonus drop; bonus-drop chance cap raised")
        ),
        Branch.HERRERO, List.of(
            new TradePassive(Branch.HERRERO,  5, "her_forja_basica",      "Forja Básica",        "5 % WCRAFT repair cost discount"),
            new TradePassive(Branch.HERRERO, 15, "her_forja_experta",     "Forja Experta",       "15 % WCRAFT repair cost discount"),
            new TradePassive(Branch.HERRERO, 25, "her_temp_perfecta",     "Temperatura Perfecta","25 % discount + 10 % chance to fully restore durability"),
            new TradePassive(Branch.HERRERO, 40, "her_maestro_forjador",  "Maestro Forjador",    "35 % WCRAFT repair cost discount"),
            new TradePassive(Branch.HERRERO, 60, "her_leyenda_yunque",    "Leyenda del Yunque",  "50 % WCRAFT repair cost discount")
        ),
        Branch.PESCADOR, List.of(
            new TradePassive(Branch.PESCADOR,  5, "pes_anzuelo_afilado",  "Anzuelo Afilado",     "Always obtain 2 fish per catch"),
            new TradePassive(Branch.PESCADOR, 15, "pes_pesca_profunda",   "Pesca Profunda",      "Expanded catch pool: tropical fish, pufferfish"),
            new TradePassive(Branch.PESCADOR, 25, "pes_corriente_oculta", "Corriente Oculta",    "Catch pool gains prismarine shard and ink sac"),
            new TradePassive(Branch.PESCADOR, 40, "pes_pez_raro",         "Pez Raro",            "Rare chance (10 %) to catch a nautilus shell"),
            new TradePassive(Branch.PESCADOR, 60, "pes_maestro_pescador", "Maestro Pescador",    "Guaranteed nautilus shell on every catch")
        ),
        Branch.DON_HIERBAS, List.of(
            new TradePassive(Branch.DON_HIERBAS,  5, "dh_cosecha_verde",  "Cosecha Verde",       "Always drop 2 herbs per harvest"),
            new TradePassive(Branch.DON_HIERBAS, 15, "dh_conocimiento",   "Conocimiento Herbal", "Regeneration I for 3 s after each harvest"),
            new TradePassive(Branch.DON_HIERBAS, 25, "dh_jardinero_elite","Jardinero Élite",     "Double bonus drop chance for herbs"),
            new TradePassive(Branch.DON_HIERBAS, 40, "dh_alquimia",       "Alquimia Natural",    "Rare alchemical ingredient drops (nether wart, spider eye)"),
            new TradePassive(Branch.DON_HIERBAS, 60, "dh_maestro_herbol", "Maestro Herbólogo",   "Passive Regen I while within 3 blocks of a harvestable herb")
        )
    );

    /** True when the player's branch level meets the milestone for {@code passiveId}. */
    public static boolean isUnlocked(Branch branch, int branchLevel, String passiveId) {
        List<TradePassive> list = PASSIVES.get(branch);
        if (list == null) return false;
        for (TradePassive p : list) {
            if (p.id().equals(passiveId)) return branchLevel >= p.levelRequired();
        }
        return false;
    }

    /** All passive definitions for the given branch. */
    public static List<TradePassive> getPassives(Branch branch) {
        return PASSIVES.getOrDefault(branch, List.of());
    }

    /** All passives the player has unlocked so far. */
    public static List<TradePassive> getUnlocked(Branch branch, int branchLevel) {
        return getPassives(branch).stream()
            .filter(p -> branchLevel >= p.levelRequired())
            .toList();
    }

    private TradeSkillRegistry() {}
}
