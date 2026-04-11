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
        register("market.usage.sell",
            "\u00A7cUsage: /market sell <price>",
            "\u00A7cUso: /market sell <precio>",
            "\u00A7cUsage: /market sell <prix>",
            "\u00A7cNutzung: /market sell <preis>",
            "\u00A7cUso: /market sell <prezzo>",
            "\u00A7cUso: /market sell <preco>"
        );
        register("market.usage.buy",
            "\u00A7cUsage: /market buy <id>",
            "\u00A7cUso: /market buy <id>",
            "\u00A7cUsage: /market buy <id>",
            "\u00A7cNutzung: /market buy <id>",
            "\u00A7cUso: /market buy <id>",
            "\u00A7cUso: /market buy <id>"
        );
        register("market.usage.cancel",
            "\u00A7cUsage: /market cancel <id>",
            "\u00A7cUso: /market cancel <id>",
            "\u00A7cUsage: /market cancel <id>",
            "\u00A7cNutzung: /market cancel <id>",
            "\u00A7cUso: /market cancel <id>",
            "\u00A7cUso: /market cancel <id>"
        );
        register("market.error.price_number",
            "\u00A7cPrice must be a number.",
            "\u00A7cEl precio debe ser numerico.",
            "\u00A7cLe prix doit etre numerique.",
            "\u00A7cDer Preis muss numerisch sein.",
            "\u00A7cIl prezzo deve essere numerico.",
            "\u00A7cO preco deve ser numerico."
        );
        register("market.error.price_positive",
            "\u00A7cPrice must be positive.",
            "\u00A7cEl precio debe ser positivo.",
            "\u00A7cLe prix doit etre positif.",
            "\u00A7cDer Preis muss positiv sein.",
            "\u00A7cIl prezzo deve essere positivo.",
            "\u00A7cO preco deve ser positivo."
        );
        register("market.error.id_number",
            "\u00A7cID must be a number.",
            "\u00A7cEl ID debe ser numerico.",
            "\u00A7cL'ID doit etre numerique.",
            "\u00A7cDie ID muss numerisch sein.",
            "\u00A7cL'ID deve essere numerico.",
            "\u00A7cO ID deve ser numerico."
        );
        register("market.error.internal_retry",
            "\u00A7c[Market] Internal error. Try again.",
            "\u00A7c[Market] Error interno. Intentalo de nuevo.",
            "\u00A7c[Market] Erreur interne. Reessaie.",
            "\u00A7c[Market] Interner Fehler. Versuche es erneut.",
            "\u00A7c[Market] Errore interno. Riprova.",
            "\u00A7c[Market] Erro interno. Tente novamente."
        );
        register("market.error.internal",
            "\u00A7c[Market] Internal error.",
            "\u00A7c[Market] Error interno.",
            "\u00A7c[Market] Erreur interne.",
            "\u00A7c[Market] Interner Fehler.",
            "\u00A7c[Market] Errore interno.",
            "\u00A7c[Market] Erro interno."
        );
        register("market.sell.success",
            "\u00A7a[Market] \u00A7fItem listed for \u00A7e%d WCOIN\u00A7f.",
            "\u00A7a[Market] \u00A7fObjeto publicado por \u00A7e%d WCOIN\u00A7f.",
            "\u00A7a[Market] \u00A7fObjet mis en vente pour \u00A7e%d WCOIN\u00A7f.",
            "\u00A7a[Market] \u00A7fItem fuer \u00A7e%d WCOIN\u00A7f gelistet.",
            "\u00A7a[Market] \u00A7fOggetto pubblicato a \u00A7e%d WCOIN\u00A7f.",
            "\u00A7a[Market] \u00A7fItem anunciado por \u00A7e%d WCOIN\u00A7f."
        );
        register("market.sell.hand_empty",
            "\u00A7c[Market] Hold the item you want to sell.",
            "\u00A7c[Market] Sostiene el objeto que quieres vender.",
            "\u00A7c[Market] Tiens l'objet que tu veux vendre.",
            "\u00A7c[Market] Halte das Item, das du verkaufen willst.",
            "\u00A7c[Market] Tieni l'oggetto che vuoi vendere.",
            "\u00A7c[Market] Segure o item que voce quer vender."
        );
        register("market.sell.limit_reached",
            "\u00A7c[Market] You reached your listing limit. Cancel some first.",
            "\u00A7c[Market] Alcanzaste tu limite de anuncios. Cancela algunos primero.",
            "\u00A7c[Market] Tu as atteint ta limite d'annonces. Annule-en d'abord.",
            "\u00A7c[Market] Du hast dein Listenlimit erreicht. Kuendige zuerst einige.",
            "\u00A7c[Market] Hai raggiunto il limite annunci. Cancellane alcuni prima.",
            "\u00A7c[Market] Voce atingiu o limite de anuncios. Cancele alguns primeiro."
        );
        register("market.sell.insufficient_funds",
            "\u00A7c[Market] You do not have enough WCOIN to pay the listing fee.",
            "\u00A7c[Market] No tienes WCOIN suficiente para la tarifa de publicacion.",
            "\u00A7c[Market] Tu n'as pas assez de WCOIN pour les frais d'annonce.",
            "\u00A7c[Market] Du hast nicht genug WCOIN fuer die Gebuehr.",
            "\u00A7c[Market] Non hai abbastanza WCOIN per la commissione.",
            "\u00A7c[Market] Voce nao tem WCOIN suficiente para a taxa."
        );
        register("market.list.empty",
            "\u00A77[Market] No listings on page %d.",
            "\u00A77[Market] No hay anuncios en la pagina %d.",
            "\u00A77[Market] Aucune annonce a la page %d.",
            "\u00A77[Market] Keine Angebote auf Seite %d.",
            "\u00A77[Market] Nessun annuncio alla pagina %d.",
            "\u00A77[Market] Nenhum anuncio na pagina %d."
        );
        register("market.list.header",
            "\u00A76=== Market - Page %d ===",
            "\u00A76=== Mercado - Pagina %d ===",
            "\u00A76=== Marche - Page %d ===",
            "\u00A76=== Markt - Seite %d ===",
            "\u00A76=== Mercato - Pagina %d ===",
            "\u00A76=== Mercado - Pagina %d ==="
        );
        register("market.list.line",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN \u00A77| \u00A78%s"
        );
        register("market.list.hint_next",
            "\u00A77Use \u00A7f/market buy <id> \u00A77to purchase. \u00A7f/market list %d \u00A77for next page.",
            "\u00A77Usa \u00A7f/market buy <id> \u00A77para comprar. \u00A7f/market list %d \u00A77para la siguiente pagina.",
            "\u00A77Utilise \u00A7f/market buy <id> \u00A77pour acheter. \u00A7f/market list %d \u00A77pour la page suivante.",
            "\u00A77Nutze \u00A7f/market buy <id> \u00A77zum Kaufen. \u00A7f/market list %d \u00A77fuer die naechste Seite.",
            "\u00A77Usa \u00A7f/market buy <id> \u00A77per comprare. \u00A7f/market list %d \u00A77per la pagina successiva.",
            "\u00A77Use \u00A7f/market buy <id> \u00A77para comprar. \u00A7f/market list %d \u00A77para a proxima pagina."
        );
        register("market.buy.success",
            "\u00A7a[Market] \u00A7fPurchase successful!",
            "\u00A7a[Market] \u00A7fCompra completada!",
            "\u00A7a[Market] \u00A7fAchat reussi !",
            "\u00A7a[Market] \u00A7fKauf erfolgreich!",
            "\u00A7a[Market] \u00A7fAcquisto riuscito!",
            "\u00A7a[Market] \u00A7fCompra concluida!"
        );
        register("market.buy.not_found",
            "\u00A7c[Market] Listing not found or expired.",
            "\u00A7c[Market] Anuncio no encontrado o expirado.",
            "\u00A7c[Market] Annonce introuvable ou expiree.",
            "\u00A7c[Market] Angebot nicht gefunden oder abgelaufen.",
            "\u00A7c[Market] Annuncio non trovato o scaduto.",
            "\u00A7c[Market] Anuncio nao encontrado ou expirado."
        );
        register("market.buy.own_listing",
            "\u00A7c[Market] You cannot buy your own listing.",
            "\u00A7c[Market] No puedes comprar tu propio anuncio.",
            "\u00A7c[Market] Tu ne peux pas acheter ta propre annonce.",
            "\u00A7c[Market] Du kannst dein eigenes Angebot nicht kaufen.",
            "\u00A7c[Market] Non puoi comprare il tuo stesso annuncio.",
            "\u00A7c[Market] Voce nao pode comprar seu proprio anuncio."
        );
        register("market.buy.insufficient_funds",
            "\u00A7c[Market] Not enough WCOIN.",
            "\u00A7c[Market] No tienes WCOIN suficiente.",
            "\u00A7c[Market] Pas assez de WCOIN.",
            "\u00A7c[Market] Nicht genug WCOIN.",
            "\u00A7c[Market] WCOIN insufficiente.",
            "\u00A7c[Market] WCOIN insuficiente."
        );
        register("market.buy.inventory_full",
            "\u00A7c[Market] Your inventory is full.",
            "\u00A7c[Market] Tu inventario esta lleno.",
            "\u00A7c[Market] Ton inventaire est plein.",
            "\u00A7c[Market] Dein Inventar ist voll.",
            "\u00A7c[Market] Il tuo inventario e pieno.",
            "\u00A7c[Market] Seu inventario esta cheio."
        );
        register("market.cancel.success",
            "\u00A7a[Market] \u00A7fListing cancelled. Item returned to your inventory.",
            "\u00A7a[Market] \u00A7fAnuncio cancelado. Objeto devuelto a tu inventario.",
            "\u00A7a[Market] \u00A7fAnnonce annulee. Objet renvoye a ton inventaire.",
            "\u00A7a[Market] \u00A7fAngebot storniert. Item wurde zurueckgegeben.",
            "\u00A7a[Market] \u00A7fAnnuncio annullato. Oggetto restituito all'inventario.",
            "\u00A7a[Market] \u00A7fAnuncio cancelado. Item devolvido ao inventario."
        );
        register("market.cancel.not_found",
            "\u00A7c[Market] Listing not found.",
            "\u00A7c[Market] Anuncio no encontrado.",
            "\u00A7c[Market] Annonce introuvable.",
            "\u00A7c[Market] Angebot nicht gefunden.",
            "\u00A7c[Market] Annuncio non trovato.",
            "\u00A7c[Market] Anuncio nao encontrado."
        );
        register("market.cancel.not_owner",
            "\u00A7c[Market] That is not your listing.",
            "\u00A7c[Market] Ese anuncio no es tuyo.",
            "\u00A7c[Market] Cette annonce n'est pas la tienne.",
            "\u00A7c[Market] Dieses Angebot gehoert nicht dir.",
            "\u00A7c[Market] Questo annuncio non e tuo.",
            "\u00A7c[Market] Esse anuncio nao e seu."
        );
        register("market.mine.empty",
            "\u00A77[Market] You have no active listings.",
            "\u00A77[Market] No tienes anuncios activos.",
            "\u00A77[Market] Tu n'as aucune annonce active.",
            "\u00A77[Market] Du hast keine aktiven Angebote.",
            "\u00A77[Market] Non hai annunci attivi.",
            "\u00A77[Market] Voce nao tem anuncios ativos."
        );
        register("market.mine.header",
            "\u00A76=== Your Listings ===",
            "\u00A76=== Tus anuncios ===",
            "\u00A76=== Tes annonces ===",
            "\u00A76=== Deine Angebote ===",
            "\u00A76=== I tuoi annunci ===",
            "\u00A76=== Seus anuncios ==="
        );
        register("market.mine.line",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN",
            "\u00A77#%d \u00A7f%s \u00A77| \u00A7e%d WCOIN"
        );
        register("market.help.open",
            "\u00A76/market \u00A77- Open market UI",
            "\u00A76/market \u00A77- Abrir mercado con interfaz",
            "\u00A76/market \u00A77- Ouvrir l'interface du marche",
            "\u00A76/market \u00A77- Marktoberflaeche oeffnen",
            "\u00A76/market \u00A77- Apri l'interfaccia mercato",
            "\u00A76/market \u00A77- Abrir interface do mercado"
        );
        register("market.help.open_visual",
            "\u00A76/market open \u00A77- Open visual browser",
            "\u00A76/market open \u00A77- Abrir explorador visual",
            "\u00A76/market open \u00A77- Ouvrir l'explorateur visuel",
            "\u00A76/market open \u00A77- Visuellen Browser oeffnen",
            "\u00A76/market open \u00A77- Apri esploratore visuale",
            "\u00A76/market open \u00A77- Abrir explorador visual"
        );
        register("market.help.sellgui",
            "\u00A76/market sellgui \u00A77- Publish from GUI",
            "\u00A76/market sellgui \u00A77- Publicar desde GUI",
            "\u00A76/market sellgui \u00A77- Publier depuis l'interface",
            "\u00A76/market sellgui \u00A77- Ueber GUI verkaufen",
            "\u00A76/market sellgui \u00A77- Pubblica dalla GUI",
            "\u00A76/market sellgui \u00A77- Publicar pela GUI"
        );
        register("market.help.minegui",
            "\u00A76/market minegui \u00A77- Manage your listings",
            "\u00A76/market minegui \u00A77- Gestionar tus anuncios",
            "\u00A76/market minegui \u00A77- Gerer tes annonces",
            "\u00A76/market minegui \u00A77- Eigene Angebote verwalten",
            "\u00A76/market minegui \u00A77- Gestisci i tuoi annunci",
            "\u00A76/market minegui \u00A77- Gerenciar seus anuncios"
        );
        register("market.help.legacy",
            "\u00A78Legacy commands:",
            "\u00A78Comandos legacy:",
            "\u00A78Commandes legacy :",
            "\u00A78Legacy-Befehle:",
            "\u00A78Comandi legacy:",
            "\u00A78Comandos legacy:"
        );
        register("market.help.sell",
            "\u00A76/market sell <price> \u00A77- List held item",
            "\u00A76/market sell <precio> \u00A77- Listar objeto en mano",
            "\u00A76/market sell <prix> \u00A77- Mettre l'objet en main en vente",
            "\u00A76/market sell <preis> \u00A77- Item in Hand listen",
            "\u00A76/market sell <prezzo> \u00A77- Metti in vendita oggetto in mano",
            "\u00A76/market sell <preco> \u00A77- Anunciar item na mao"
        );
        register("market.help.list",
            "\u00A76/market list [page] \u00A77- Browse in chat",
            "\u00A76/market list [pagina] \u00A77- Navegar por chat",
            "\u00A76/market list [page] \u00A77- Parcourir dans le chat",
            "\u00A76/market list [seite] \u00A77- Im Chat durchsuchen",
            "\u00A76/market list [pagina] \u00A77- Sfogliare in chat",
            "\u00A76/market list [pagina] \u00A77- Navegar no chat"
        );
        register("market.help.buy",
            "\u00A76/market buy <id> \u00A77- Buy by ID",
            "\u00A76/market buy <id> \u00A77- Comprar por ID",
            "\u00A76/market buy <id> \u00A77- Acheter par ID",
            "\u00A76/market buy <id> \u00A77- Per ID kaufen",
            "\u00A76/market buy <id> \u00A77- Comprare per ID",
            "\u00A76/market buy <id> \u00A77- Comprar por ID"
        );
        register("market.help.cancel",
            "\u00A76/market cancel <id> \u00A77- Cancel listing",
            "\u00A76/market cancel <id> \u00A77- Cancelar anuncio",
            "\u00A76/market cancel <id> \u00A77- Annuler une annonce",
            "\u00A76/market cancel <id> \u00A77- Angebot stornieren",
            "\u00A76/market cancel <id> \u00A77- Annullare annuncio",
            "\u00A76/market cancel <id> \u00A77- Cancelar anuncio"
        );
        register("market.help.mine",
            "\u00A76/market mine \u00A77- View your listings in chat",
            "\u00A76/market mine \u00A77- Ver tus anuncios por chat",
            "\u00A76/market mine \u00A77- Voir tes annonces dans le chat",
            "\u00A76/market mine \u00A77- Eigene Angebote im Chat sehen",
            "\u00A76/market mine \u00A77- Vedere i tuoi annunci in chat",
            "\u00A76/market mine \u00A77- Ver seus anuncios no chat"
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
