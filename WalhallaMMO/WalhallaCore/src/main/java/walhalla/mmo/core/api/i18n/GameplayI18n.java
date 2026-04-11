package walhalla.mmo.core.api.i18n;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight runtime i18n for gameplay messages.
 *
 * <p>Uses player locale when available (Player#getLocale()) and falls back to English.</p>
 */
public final class GameplayI18n {

    private static final String LANG_EN = "en";
    private static final Set<String> EUROPEAN_LANG_CODES = Set.of(
        "en", "es", "fr", "de", "it", "pt", "nl", "pl", "cs", "ro", "hu",
        "sv", "da", "fi", "no", "el", "uk", "ru"
    );

    private static final Map<String, Map<String, String>> MESSAGES = new HashMap<>();

    static {
        register("common.player_only",
            "\u00A7cPlayer only.",
            "\u00A7cSolo jugadores.",
            "\u00A7cJoueurs uniquement.",
            "\u00A7cNur Spieler.",
            "\u00A7cSolo giocatori.",
            "\u00A7cApenas jogadores."
        );

        register("zones.private_property",
            "\u00A7cPrivate property.",
            "\u00A7cPropiedad privada.",
            "\u00A7cPropriete privee.",
            "\u00A7cPrivates Eigentum.",
            "\u00A7cProprieta privata.",
            "\u00A7cPropriedade privada."
        );
        register("zones.interact_denied",
            "\u00A7cYou cannot interact here.",
            "\u00A7cNo puedes interactuar aqui.",
            "\u00A7cVous ne pouvez pas interagir ici.",
            "\u00A7cDu kannst hier nicht interagieren.",
            "\u00A7cNon puoi interagire qui.",
            "\u00A7cVoce nao pode interagir aqui."
        );

        register("crafting.station.vanilla_hint",
            "Sneak + Right Click to use vanilla crafting table",
            "Agachate + clic derecho para usar la mesa de crafteo vanilla",
            "Accroupis-toi + clic droit pour utiliser la table de craft vanilla",
            "Schleichen + Rechtsklick fuer die Vanilla-Werkbank",
            "Accovacciati + click destro per usare il banco vanilla",
            "Agache + clique direito para usar a bancada vanilla"
        );

        register("crafting.error.invalid_request",
            "Invalid craft request.",
            "Solicitud de crafteo invalida.",
            "Demande de craft invalide.",
            "Ungueltige Craft-Anfrage.",
            "Richiesta di crafting non valida.",
            "Pedido de craft invalido."
        );
        register("crafting.error.profile_not_loaded",
            "Your profile is not loaded yet.",
            "Tu perfil aun no esta cargado.",
            "Ton profil n'est pas encore charge.",
            "Dein Profil ist noch nicht geladen.",
            "Il tuo profilo non e ancora caricato.",
            "Seu perfil ainda nao foi carregado."
        );
        register("crafting.error.branch_required",
            "You need branch %s to craft this recipe.",
            "Necesitas la rama %s para crear esta receta.",
            "Tu as besoin de la branche %s pour fabriquer cette recette.",
            "Du brauchst den Zweig %s fuer dieses Rezept.",
            "Ti serve il ramo %s per creare questa ricetta.",
            "Voce precisa da ramificacao %s para criar esta receita."
        );
        register("crafting.error.tier_locked",
            "Tier locked. %s is T%d and recipe requires T%d.",
            "Tier bloqueado. %s esta en T%d y la receta requiere T%d.",
            "Tier verrouille. %s est T%d et la recette demande T%d.",
            "Tier gesperrt. %s ist T%d und das Rezept braucht T%d.",
            "Tier bloccato. %s e T%d e la ricetta richiede T%d.",
            "Tier bloqueado. %s esta em T%d e a receita requer T%d."
        );
        register("crafting.error.not_enough_materials",
            "Not enough materials.",
            "No tienes materiales suficientes.",
            "Materiaux insuffisants.",
            "Nicht genug Materialien.",
            "Materiali insufficienti.",
            "Materiais insuficientes."
        );
        register("crafting.error.no_output_space",
            "Not enough inventory space for crafted output.",
            "No tienes espacio suficiente para el resultado del crafteo.",
            "Pas assez de place pour le resultat du craft.",
            "Nicht genug Inventarplatz fuer das Ergebnis.",
            "Spazio inventario insufficiente per il risultato.",
            "Espaco insuficiente no inventario para o resultado."
        );
        register("crafting.error.not_enough_wcraft",
            "Not enough WCRAFT.",
            "No tienes suficiente WCRAFT.",
            "Pas assez de WCRAFT.",
            "Nicht genug WCRAFT.",
            "WCRAFT insufficiente.",
            "WCRAFT insuficiente."
        );
        register("crafting.error.cancelled_no_space",
            "Craft cancelled: no inventory space for output.",
            "Crafteo cancelado: no hay espacio para el resultado.",
            "Craft annule: pas de place pour le resultat.",
            "Craft abgebrochen: kein Platz fuer das Ergebnis.",
            "Craft annullato: spazio insufficiente per il risultato.",
            "Craft cancelado: sem espaco para o resultado."
        );
        register("crafting.success.reward_segment",
            " | WCRAFT +%d",
            " | WCRAFT +%d",
            " | WCRAFT +%d",
            " | WCRAFT +%d",
            " | WCRAFT +%d",
            " | WCRAFT +%d"
        );
        register("crafting.success.mastery_note",
            " (Mastery %d!)",
            " (Maestria %d!)",
            " (Maitrise %d!)",
            " (Meisterschaft %d!)",
            " (Maestria %d!)",
            " (Maestria %d!)"
        );
        register("crafting.success.summary",
            "Crafted %dx %s at %s. XP +%d%s%s",
            "Creado %dx %s en %s. XP +%d%s%s",
            "Fabrique %dx %s a %s. XP +%d%s%s",
            "Hergestellt %dx %s bei %s. XP +%d%s%s",
            "Creato %dx %s in %s. XP +%d%s%s",
            "Craftado %dx %s em %s. XP +%d%s%s"
        );
    }

    private GameplayI18n() {}

    public static String text(CommandSender sender, String key, Object... args) {
        String lang = languageFor(sender);
        return format(lang, key, args);
    }

    public static String text(Player player, String key, Object... args) {
        String lang = player == null ? LANG_EN : languageFromLocale(player.getLocale());
        return format(lang, key, args);
    }

    public static String languageFor(CommandSender sender) {
        if (sender instanceof Player player) {
            return languageFromLocale(player.getLocale());
        }
        return LANG_EN;
    }

    public static String languageFromLocale(String localeValue) {
        if (localeValue == null || localeValue.isBlank()) {
            return LANG_EN;
        }
        String normalized = localeValue.toLowerCase(Locale.ROOT).replace('-', '_');
        String lang = normalized.split("_", 2)[0];
        if ("nb".equals(lang) || "nn".equals(lang)) {
            lang = "no";
        }
        return EUROPEAN_LANG_CODES.contains(lang) ? lang : LANG_EN;
    }

    private static String format(String lang, String key, Object... args) {
        Map<String, String> row = MESSAGES.get(key);
        String template = row == null ? key : row.getOrDefault(lang, row.getOrDefault(LANG_EN, key));
        if (args == null || args.length == 0) {
            return template;
        }
        try {
            return String.format(Locale.ROOT, template, args);
        } catch (Exception ignored) {
            return template;
        }
    }

    private static void register(String key, String en, String es, String fr, String de, String it, String pt) {
        Map<String, String> row = new HashMap<>();
        row.put("en", en);
        row.put("es", es);
        row.put("fr", fr);
        row.put("de", de);
        row.put("it", it);
        row.put("pt", pt);
        MESSAGES.put(key, row);
    }
}
