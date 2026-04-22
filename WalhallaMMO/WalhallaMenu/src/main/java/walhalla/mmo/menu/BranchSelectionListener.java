package walhalla.mmo.menu;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles branch selection interactions for BranchSelectionGui.
 *
 * <p>CANON: branch selection is a one-time, irreversible mutation
 * (BASE_CONCEPT_v1 §1, CONTRACT_ONBOARDING_FINAL_v1). The 5th branch only
 * unlocks at endgame via a separate path. This listener must never allow a
 * returning player to add new branches through /branch, or duping of the
 * 4-branch limit is possible.
 */
public class BranchSelectionListener implements Listener {

    // Transient per-player scratch area — touched from click/close/quit handlers.
    // Kept concurrent even if all events currently fire on the main thread.
    private static final Map<UUID, Set<Branch>> pendingSelections = new ConcurrentHashMap<>();

    public static boolean openBranchGui(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            player.sendMessage("§cPerfil no cargado aún. Intenta en un momento.");
            return false;
        }

        // CANON: onboarding is a one-time mutation. If the player already
        // confirmed their 4 branches, reject the GUI open — only admin reset
        // or the endgame 5th-branch unlock (handled elsewhere) may modify them.
        if (profile.hasBranchesSelected() && !player.hasPermission("walhalla.admin")) {
            player.sendMessage("§6[Walhalla] §7Tus ramas ya están selladas:");
            profile.getBranches().stream()
                .map(Branch::getDisplayName)
                .sorted()
                .forEach(name -> player.sendMessage("  §a✔ §f" + name));
            player.sendMessage("§8Elección permanente. Contacta a un admin si necesitas reset.");
            return false;
        }

        Set<Branch> selected = pendingSelections.computeIfAbsent(
            player.getUniqueId(), _k -> ConcurrentHashMap.newKeySet());
        player.openInventory(BranchSelectionGui.build(player, selected));
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory inv = event.getInventory();
        if (!BranchSelectionGui.TITLE.equals(event.getView().getTitle())) return;

        event.setCancelled(true);
        int slot = event.getRawSlot();

        if (slot == BranchSelectionGui.SLOT_CANCEL) {
            pendingSelections.remove(player.getUniqueId());
            player.closeInventory();
            player.sendMessage("§7Selección de ramas cancelada.");
            return;
        }

        if (slot == BranchSelectionGui.SLOT_CONFIRM) {
            Set<Branch> chosen = pendingSelections.getOrDefault(player.getUniqueId(), Set.of());
            if (chosen.size() != 4) {
                player.sendMessage("§cDebes elegir exactamente 4 ramas.");
                return;
            }
            confirmSelection(player, chosen);
            return;
        }

        Branch clicked = BranchSelectionGui.getBranchAtSlot(slot);
        if (clicked == null) return;

        Set<Branch> selected = pendingSelections.computeIfAbsent(
            player.getUniqueId(), _k -> ConcurrentHashMap.newKeySet());
        if (selected.contains(clicked)) {
            selected.remove(clicked);
        } else {
            if (selected.size() >= 4) {
                player.sendMessage("§cMáximo 4 ramas. Quita una antes de añadir otra.");
                return;
            }
            selected.add(clicked);
        }

        inv.setItem(slot, BranchSelectionGui.branchItem(clicked, selected));
        BranchSelectionGui.updateCounter(inv, selected);
        BranchSelectionGui.updateConfirm(inv, selected);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (BranchSelectionGui.TITLE.equals(event.getView().getTitle())) {
            pendingSelections.remove(player.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingSelections.remove(event.getPlayer().getUniqueId());
    }

    private void confirmSelection(Player player, Set<Branch> chosen) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            player.sendMessage("§cPerfil no cargado aún. Intenta de nuevo en un momento.");
            return;
        }

        // Re-check under the current server state — guard against a GUI opened
        // before the admin-only gate existed, or a race between open and confirm.
        if (profile.hasBranchesSelected() && !player.hasPermission("walhalla.admin")) {
            player.sendMessage("§cTus ramas ya son permanentes.");
            pendingSelections.remove(player.getUniqueId());
            player.closeInventory();
            return;
        }

        boolean ok = WalhallaAPI.get().getBranch().selectBranches(player, chosen);
        if (!ok) {
            player.sendMessage("§cNo fue posible guardar tus ramas ahora mismo.");
            return;
        }
        profile.setOnboardingComplete(true);
        // selectBranches marks dirty on branch mutation, but the onboarding flag
        // is a separate field — make sure it reaches the async flusher.
        profile.markDirty();

        pendingSelections.remove(player.getUniqueId());
        player.closeInventory();

        player.sendTitle("§6§l⚔ Ramas Elegidas!", "§a¡Tu aventura comienza ahora!", 10, 60, 10);
        player.sendMessage("§6§l[Walhalla] §r§7Tus ramas:");
        chosen.stream()
            .map(Branch::getDisplayName)
            .sorted()
            .forEach(name -> player.sendMessage("  §a✔ §f" + name));
        player.sendMessage("§7Equipa un arma y usa §e[Q] §7para activar tu primera skill.");
        player.getWorld().playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
    }
}
