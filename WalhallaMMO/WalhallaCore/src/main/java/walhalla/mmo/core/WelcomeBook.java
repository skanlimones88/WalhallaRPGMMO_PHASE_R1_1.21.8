package walhalla.mmo.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.List;

/**
 * Interactive welcome book opened on first join and given via /testkit.
 * Uses Adventure API click/hover events for navigation and command shortcuts.
 *
 * Pages:
 *  1 – Cover
 *  2 – El Menú Hub
 *  3 – Ramas (class paths)
 *  4 – Armas Walhalla
 *  5 – Habilidades (skills)
 *  6 – Hechizos y Mods
 *  7 – Inicio Rápido (quick-start with clickable commands)
 */
public class WelcomeBook {

    public static ItemStack create() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();

        meta.setTitle("§6Guía Walhalla");
        meta.setAuthor("Walhalla MMO");

        meta.pages(List.of(
            cover(),
            pageMenu(),
            pageRamas(),
            pageArmas(),
            pageSkills(),
            pageHechizos(),
            pageQuickStart()
        ));

        book.setItemMeta(meta);
        return book;
    }

    /** Open the book for a player without adding it to inventory. */
    public static void openFor(Player player) {
        player.openBook(create());
    }

    // ── Navigation helpers ────────────────────────────────────────────────────

    private static Component nl() { return Component.newline(); }

    private static Component divider() {
        return Component.text("─────────────", NamedTextColor.DARK_GRAY);
    }

    private static Component nav(int current, int total) {
        Component prev = current > 1
            ? Component.text("◀ ", NamedTextColor.GOLD)
                .clickEvent(ClickEvent.changePage(current - 1))
                .hoverEvent(HoverEvent.showText(Component.text("Página anterior")))
            : Component.text("  ", NamedTextColor.DARK_GRAY);

        Component pageNum = Component.text(current + "/" + total, NamedTextColor.DARK_GRAY);

        Component next = current < total
            ? Component.text(" ▶", NamedTextColor.GOLD)
                .clickEvent(ClickEvent.changePage(current + 1))
                .hoverEvent(HoverEvent.showText(Component.text("Página siguiente")))
            : Component.text("  ", NamedTextColor.DARK_GRAY);

        return prev.append(pageNum).append(next);
    }

    private static Component cmdButton(String label, String command, String tooltip) {
        return Component.text("[" + label + "]")
            .color(NamedTextColor.GREEN)
            .decorate(TextDecoration.BOLD)
            .clickEvent(ClickEvent.runCommand(command))
            .hoverEvent(HoverEvent.showText(
                Component.text("Click para ejecutar\n", NamedTextColor.GRAY)
                    .append(Component.text(command, NamedTextColor.YELLOW))
                    .append(nl())
                    .append(Component.text(tooltip, NamedTextColor.WHITE))
            ));
    }

    private static Component suggestButton(String label, String command, String tooltip) {
        return Component.text("[" + label + "]")
            .color(NamedTextColor.AQUA)
            .decorate(TextDecoration.BOLD)
            .clickEvent(ClickEvent.suggestCommand(command))
            .hoverEvent(HoverEvent.showText(
                Component.text("Click para autocompletar\n", NamedTextColor.GRAY)
                    .append(Component.text(command, NamedTextColor.YELLOW))
                    .append(nl())
                    .append(Component.text(tooltip, NamedTextColor.WHITE))
            ));
    }

    // ── Page 1 — Cover ────────────────────────────────────────────────────────

    private static Component cover() {
        return Component.text()
            .append(nl())
            .append(Component.text("  ⚔ WALHALLA ⚔")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(Component.text("       MMO")
                .color(NamedTextColor.YELLOW)
                .decorate(TextDecoration.BOLD))
            .append(nl()).append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text(" Guía del Aventurero", NamedTextColor.DARK_GRAY))
            .append(nl())
            .append(divider())
            .append(nl()).append(nl())
            .append(Component.text("  Haz click abajo\n  para empezar:", NamedTextColor.GRAY))
            .append(nl()).append(nl())
            .append(Component.text("  ")
                .append(Component.text("Comenzar ▶")
                    .color(NamedTextColor.GREEN)
                    .decorate(TextDecoration.BOLD)
                    .clickEvent(ClickEvent.changePage(2))
                    .hoverEvent(HoverEvent.showText(Component.text("¡Vamos!")))))
            .build();
    }

    // ── Page 2 — El Menú ─────────────────────────────────────────────────────

    private static Component pageMenu() {
        return Component.text()
            .append(Component.text("★ El Menú Hub")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("Tienes una ", NamedTextColor.DARK_GRAY))
            .append(Component.text("★ Estrella\ndel Nether", NamedTextColor.GOLD))
            .append(Component.text(" en tu\nhotbar (slot 8).", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(Component.text("Click derecho\n→ ", NamedTextColor.DARK_GRAY))
            .append(Component.text("Abre el Hub", NamedTextColor.YELLOW))
            .append(nl()).append(nl())
            .append(cmdButton("★ Abrir Menú", "/menu", "Abre el menú principal"))
            .append(nl()).append(nl())
            .append(nav(2, 7))
            .build();
    }

    // ── Page 3 — Ramas ───────────────────────────────────────────────────────

    private static Component pageRamas() {
        return Component.text()
            .append(Component.text("⚔ Tus Ramas")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("Combate:", NamedTextColor.RED).decorate(TextDecoration.UNDERLINED))
            .append(nl())
            .append(Component.text("⚔ Guerrero  🛡 Tanque\n🏹 Cazador  ✦ Mago", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(Component.text("Oficio:", NamedTextColor.YELLOW).decorate(TextDecoration.UNDERLINED))
            .append(nl())
            .append(Component.text("⛏ Minero  🪓 Leñador\n🎣 Pescador  🌿 Hierbas\n🔨 Herrero", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(cmdButton("⚔ Elegir Ramas", "/branch", "Abre el selector de ramas (elige 4)"))
            .append(nl()).append(nl())
            .append(nav(3, 7))
            .build();
    }

    // ── Page 4 — Armas ───────────────────────────────────────────────────────

    private static Component pageArmas() {
        return Component.text()
            .append(Component.text("⚔ Armas Walhalla")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("Sostén un arma\nWalhalla para\nusar habilidades:", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(Component.text("⚔ ", NamedTextColor.RED))
            .append(Component.text("SWORD/AXE/HAMMER\n", NamedTextColor.GRAY))
            .append(Component.text("🏹 ", NamedTextColor.GREEN))
            .append(Component.text("BOW\n", NamedTextColor.GRAY))
            .append(Component.text("🪄 ", NamedTextColor.LIGHT_PURPLE))
            .append(Component.text("STAFF", NamedTextColor.GRAY))
            .append(nl()).append(nl())
            .append(cmdButton("Ver Armas", "/weapon list", "Lista todas las armas disponibles"))
            .append(Component.text("  "))
            .append(suggestButton("Dar Arma", "/weapon give ", "Obtén un arma específica"))
            .append(nl()).append(nl())
            .append(nav(4, 7))
            .build();
    }

    // ── Page 5 — Skills ──────────────────────────────────────────────────────

    private static Component pageSkills() {
        return Component.text()
            .append(Component.text("⚡ Habilidades")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("Con arma Walhalla:", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(Component.text("[Q]", NamedTextColor.YELLOW).decorate(TextDecoration.BOLD))
            .append(Component.text(" Skill 1\n", NamedTextColor.GRAY))
            .append(Component.text("[F]", NamedTextColor.YELLOW).decorate(TextDecoration.BOLD))
            .append(Component.text(" Skill 2\n", NamedTextColor.GRAY))
            .append(Component.text("[Shift+Click]", NamedTextColor.YELLOW).decorate(TextDecoration.BOLD))
            .append(Component.text(" Skill 3\n", NamedTextColor.GRAY))
            .append(Component.text("[Shift+F]", NamedTextColor.GOLD).decorate(TextDecoration.BOLD))
            .append(Component.text(" ", NamedTextColor.GRAY))
            .append(Component.text("Ultimate!", NamedTextColor.GOLD).decorate(TextDecoration.ITALIC))
            .append(nl()).append(nl())
            .append(cmdButton("Ver mis Skills", "/skills info", "Muestra tus habilidades activas"))
            .append(nl()).append(nl())
            .append(nav(5, 7))
            .build();
    }

    // ── Page 6 — Hechizos y Mods ─────────────────────────────────────────────

    private static Component pageHechizos() {
        return Component.text()
            .append(Component.text("✦ Hechizos & Mods")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("Pergaminos:", NamedTextColor.LIGHT_PURPLE).decorate(TextDecoration.BOLD))
            .append(nl())
            .append(Component.text("Click derecho con un\npergamino → lanza el\nhechizo.", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(Component.text("Mod Chips:", NamedTextColor.AQUA).decorate(TextDecoration.BOLD))
            .append(nl())
            .append(Component.text("Sostén tu arma y\nhaz click derecho\ncon un chip.", NamedTextColor.DARK_GRAY))
            .append(nl()).append(nl())
            .append(cmdButton("Inspeccionar", "/weaponmod inspect", "Ver mods en tu arma actual"))
            .append(nl()).append(nl())
            .append(nav(6, 7))
            .build();
    }

    // ── Page 7 — Inicio Rápido ───────────────────────────────────────────────

    private static Component pageQuickStart() {
        return Component.text()
            .append(Component.text("⚡ Inicio Rápido")
                .color(NamedTextColor.GOLD)
                .decorate(TextDecoration.BOLD))
            .append(nl())
            .append(divider())
            .append(nl())
            .append(Component.text("① ", NamedTextColor.YELLOW))
            .append(cmdButton("Kit de Prueba", "/testkit", "Kit completo para empezar"))
            .append(nl())
            .append(Component.text("② Equipa el arma\n", NamedTextColor.DARK_GRAY))
            .append(Component.text("③ Usa ", NamedTextColor.DARK_GRAY))
            .append(Component.text("Q/F/Shift", NamedTextColor.YELLOW))
            .append(Component.text(" para skills\n", NamedTextColor.DARK_GRAY))
            .append(Component.text("④ ", NamedTextColor.YELLOW))
            .append(cmdButton("Abrir Menú", "/menu", "Hub principal"))
            .append(nl()).append(nl())
            .append(Component.text("¡Buena suerte,\naventurero!")
                .color(NamedTextColor.GREEN)
                .decorate(TextDecoration.ITALIC))
            .append(nl()).append(nl())
            .append(nav(7, 7))
            .build();
    }
}
