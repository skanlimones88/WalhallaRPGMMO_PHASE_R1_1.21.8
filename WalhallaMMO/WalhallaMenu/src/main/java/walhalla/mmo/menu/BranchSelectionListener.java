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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Handles branch selection interactions for BranchSelectionGui.
 */
public class BranchSelectionListener implements Listener {

    private static final Map<UUID, Set<Branch>> pendingSelections = new HashMap<>();

    public static boolean openBranchGui(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) {
            player.sendMessage("§cPerfil no cargado aún. Intenta en un momento.");
            return false;
        }
        if (!profile.hasBranchesSelected()
            && !profile.isOnboardingComplete()
            && !player.hasPermission("walhalla.admin")) {
            player.sendMessage("§6[Walhalla] §fPrimero completa la misión inicial con §eWalhallaGuide§f.");
            return false;
        }
        Set<Branch> selected = pendingSelections.computeIfAbsent(player.getUniqueId(), _k -> new HashSet<>());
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

        Set<Branch> selected = pendingSelections.computeIfAbsent(player.getUniqueId(), _k -> new HashSet<>());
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

        boolean firstTime = !profile.hasBranchesSelected();
        if (firstTime) {
            boolean ok = WalhallaAPI.get().getBranch().selectBranches(player, chosen);
            if (!ok) {
                player.sendMessage("§cNo fue posible guardar tus ramas ahora mismo.");
                return;
            }
            profile.setOnboardingComplete(true);
        } else {
            for (Branch branch : chosen) profile.addBranch(branch);
            profile.setOnboardingComplete(true);
            profile.markDirty();
        }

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
