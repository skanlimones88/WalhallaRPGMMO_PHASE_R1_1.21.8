package walhalla.mmo.menu;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.events.WalhallaEventsPlugin;
import walhalla.mmo.events.daily.DailyObjectiveType;
import walhalla.mmo.events.db.EventsDatabase.DailyRecord;
import walhalla.mmo.party.WalhallaPartyPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight player guidance layer that always answers:
 * "what should I do next?"
 */
public final class ProgressionAdvisor {

    private static final int[] AFFINITY_THRESHOLDS = {200, 750, 2_000, 5_000, 10_000};

    private ProgressionAdvisor() {}

    public static NextStep evaluate(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            return new NextStep(
                Material.CLOCK,
                "Perfil cargando",
                "Aún no terminamos de cargar tus datos.",
                "Espera 2 segundos y abre /menu.",
                "menu"
            );
        }

        if (!profile.isOnboardingComplete()) {
            return new NextStep(
                Material.WRITTEN_BOOK,
                "Inicia tu onboarding",
                "Aún no hablaste con WalhallaGuide.",
                "Usa /guide para ir directo y arrancar la misión inicial.",
                "guide"
            );
        }

        if (!profile.hasBranchesSelected()) {
            return new NextStep(
                Material.SMITHING_TABLE,
                "Elige tus 4 ramas",
                "Sin ramas no desbloqueas tu loop de combate/oficio.",
                "Abre /branch y confirma exactamente 4 ramas.",
                "branch"
            );
        }

        String weaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(player.getInventory().getItemInMainHand());
        if (weaponKey == null) {
            return new NextStep(
                Material.IRON_SWORD,
                "Equipa un arma válida",
                "El progreso principal depende de arma + afinidad + kills.",
                "Equipa espada, hacha, martillo, arco o bastón y vuelve a pelear.",
                ""
            );
        }

        int affinity = profile.getWeaponAffinity(weaponKey);
        int nextAffinity = nextAffinityThreshold(affinity);
        if (nextAffinity > 0) {
            return new NextStep(
                Material.NETHERITE_SWORD,
                "Sube afinidad de " + weaponKey,
                "Tu siguiente salto de poder está en afinidad.",
                "Haz kills con " + weaponKey + " hasta " + format(nextAffinity)
                    + " puntos (" + format(affinity) + " actual).",
                ""
            );
        }

        NextStep daily = evaluateDaily(player);
        if (daily != null) {
            return daily;
        }

        Plugin partyPlugin = Bukkit.getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin instanceof WalhallaPartyPlugin party
            && !party.getPartyManager().isInParty(player.getUniqueId())) {
            return new NextStep(
                Material.EMERALD,
                "Arma un grupo",
                "La party acelera progreso y experiencia compartida.",
                "Invita amigos con /party invite <jugador> o crea party ahora.",
                "party"
            );
        }

        if (profile.getWcoin() < 2_500) {
            return new NextStep(
                Material.GOLD_INGOT,
                "Farm de economía",
                "Con más WCOIN abres mercado, repairs y ciclos largos.",
                "Prioriza dailies + dungeons para subir por encima de 2,500 WCOIN.",
                "daily"
            );
        }

        return new NextStep(
            Material.END_CRYSTAL,
            "Empuja contenido alto",
            "Tu base está estable, toca escalar dificultad.",
            "Haz dungeons en party, completa objetivos diarios y persigue bosses/eventos.",
            "dungeon list"
        );
    }

    public static List<ProgressCheckpoint> checklist(Player player) {
        List<ProgressCheckpoint> checkpoints = new ArrayList<>();

        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            checkpoints.add(new ProgressCheckpoint("Perfil cargado", false, "esperando datos"));
            return checkpoints;
        }

        checkpoints.add(new ProgressCheckpoint(
            "Onboarding",
            profile.isOnboardingComplete(),
            profile.isOnboardingComplete() ? "listo" : "habla con WalhallaGuide"
        ));
        checkpoints.add(new ProgressCheckpoint(
            "Ramas seleccionadas",
            profile.hasBranchesSelected(),
            profile.hasBranchesSelected() ? profile.getBranches().size() + "/4" : "pendiente"
        ));

        String weaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(player.getInventory().getItemInMainHand());
        boolean weaponReady = weaponKey != null;
        checkpoints.add(new ProgressCheckpoint(
            "Arma activa",
            weaponReady,
            weaponReady ? weaponKey : "equipa arma válida"
        ));

        int affinity = weaponReady ? profile.getWeaponAffinity(weaponKey) : 0;
        checkpoints.add(new ProgressCheckpoint(
            "Afinidad principal",
            !weaponReady || affinity >= 200,
            weaponReady ? format(affinity) + " pts" : "sin arma"
        ));

        checkpoints.add(resolveDailyCheckpoint(player));

        Plugin partyPlugin = Bukkit.getPluginManager().getPlugin("WalhallaParty");
        boolean inParty = partyPlugin instanceof WalhallaPartyPlugin party
            && party.getPartyManager().isInParty(player.getUniqueId());
        checkpoints.add(new ProgressCheckpoint(
            "Party",
            inParty,
            inParty ? "activa" : "recomendado para progreso"
        ));

        checkpoints.add(new ProgressCheckpoint(
            "Economía base",
            profile.getWcoin() >= 2500,
            format(profile.getWcoin()) + " WCOIN"
        ));

        return checkpoints;
    }

    public static List<String> lore(NextStep step) {
        List<String> lore = new ArrayList<>();
        lore.add("§7Por qué:");
        lore.add("§f" + step.why());
        lore.add(MenuUtil.divider());
        lore.add("§7Acción recomendada:");
        lore.add("§e" + step.action());
        if (step.command() != null && !step.command().isBlank()) {
            lore.add("");
            lore.add("§8Comando: §f/" + step.command());
        }
        return lore;
    }

    private static NextStep evaluateDaily(Player player) {
        Plugin eventsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaEvents");
        if (!(eventsPlugin instanceof WalhallaEventsPlugin events)) {
            return null;
        }

        DailyRecord record = events.getDailyManager().getOrCreate(player.getUniqueId());
        if (record == null || record.claimed()) {
            return null;
        }

        String objective = record.objectiveType();
        try {
            DailyObjectiveType type = DailyObjectiveType.valueOf(record.objectiveType().toUpperCase(Locale.ROOT));
            objective = type.describe(record.target());
        } catch (IllegalArgumentException ignored) {
            // Keep raw objective name if enum parsing fails.
        }

        if (record.progress() >= record.target()) {
            return new NextStep(
                Material.CHEST,
                "Reclama daily",
                "Ya completaste el objetivo diario.",
                "Reclama recompensa con /daily claim.",
                "daily claim"
            );
        }

        return new NextStep(
            Material.BOOK,
            "Empuja objetivo diario",
            "La daily es ingreso garantizado y progreso estable.",
            objective + " (" + record.progress() + "/" + record.target() + ").",
            "daily"
        );
    }

    private static ProgressCheckpoint resolveDailyCheckpoint(Player player) {
        Plugin eventsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaEvents");
        if (!(eventsPlugin instanceof WalhallaEventsPlugin events)) {
            return new ProgressCheckpoint("Daily", false, "plugin desactivado");
        }

        DailyRecord record = events.getDailyManager().getOrCreate(player.getUniqueId());
        if (record == null) {
            return new ProgressCheckpoint("Daily", false, "sin datos");
        }
        if (record.claimed()) {
            return new ProgressCheckpoint("Daily", true, "reclamada");
        }
        boolean complete = record.progress() >= record.target();
        return new ProgressCheckpoint(
            "Daily",
            complete,
            record.objectiveType() + " " + record.progress() + "/" + record.target()
        );
    }

    private static int nextAffinityThreshold(int affinity) {
        for (int threshold : AFFINITY_THRESHOLDS) {
            if (affinity < threshold) return threshold;
        }
        return -1;
    }

    private static String format(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    public record NextStep(Material icon, String title, String why, String action, String command) {}

    public record ProgressCheckpoint(String label, boolean done, String detail) {}
}
