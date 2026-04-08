package walhalla.mmo.skills;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.skills.model.SkillDefinition;
import walhalla.mmo.skills.model.SkillSlot;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * /skills              — show active skills summary (with levels)
 * /skills gui          — open SkillLevelGui
 * /skills info         — detailed skill list for current weapon
 * /skills subrama <name> — choose subrama (irreversible)
 * /skills respec [weaponKey] — reset chosen subrama for WCOIN cost
 * /skills reset <player> <weaponKey> — [admin] reset subrama
 */
public class SkillCommand implements CommandExecutor, TabCompleter {

    private final SkillEngine engine;
    private final WalhallaSkillsPlugin plugin;

    public SkillCommand(SkillEngine engine, WalhallaSkillsPlugin plugin) {
        this.engine = engine;
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cPlayers only."); return true; }

        if (args.length == 0) { showSummary(p); return true; }

        switch (args[0].toLowerCase()) {
            case "gui"     -> SkillLevelGui.build(p, plugin).open(p);
            case "info"    -> showInfo(p);
            case "subrama" -> cmdSubrama(p, args);
            case "respec"  -> cmdRespec(p, args);
            case "reset"   -> cmdReset(p, args);
            default        -> showSummary(p);
        }
        return true;
    }

    private void showSummary(Player p) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
        if (profile == null) { p.sendMessage("§cProfile not loaded."); return; }
        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(p.getInventory().getItemInMainHand());
        if (weaponKey == null) { p.sendMessage("§7Hold a weapon to see your skills."); return; }

        int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, weaponKey);
        String sub = engine.getSubramaManager().getSubrama(p.getUniqueId(), weaponKey);
        p.sendMessage("§6=== Skills: " + weaponKey + " | Tier " + tier
            + (sub != null ? " | §e" + sub : " §7(no subrama)") + " §6===");
        SkillXPManager xpMgr = engine.getSkillXPManager();
        for (SkillSlot slot : SkillSlot.values()) {
            SkillDefinition skill = engine.getRegistry().resolve(weaponKey, slot, sub);
            if (slot.minAffinityTier > tier) {
                p.sendMessage("§8" + slotLabel(slot) + " §8[Locked — tier " + slot.minAffinityTier + " required]");
            } else if (skill != null) {
                long cd = engine.getCooldowns().remainingTicks(p.getUniqueId(), skill.id);
                String cdStr = cd > 0 ? " §c(" + (cd/20) + "s)" : " §a(Ready)";
                int lvl = xpMgr.getLevel(profile, skill.id);
                int xpToNext = xpMgr.getXPToNextLevel(profile, skill.id);
                String xpStr = lvl >= SkillXPManager.MAX_LEVEL ? " §6[MAX]"
                    : " §8Nv.§6" + lvl + " §8(§f" + xpToNext + "§8 XP→next)";
                p.sendMessage("§e" + slotLabel(slot) + " §f" + skill.displayName + xpStr + cdStr);
            }
        }
    }

    private void showInfo(Player p) {
        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(p.getInventory().getItemInMainHand());
        if (weaponKey == null) { p.sendMessage("§7Hold a weapon first."); return; }

        p.sendMessage("§6=== Skills for " + weaponKey + " ===");
        for (SkillDefinition def : engine.getRegistry().getSkillsForWeapon(weaponKey)) {
            String sub = def.subrama != null ? " §8[" + def.subrama + "]" : "";
            p.sendMessage("§e" + slotLabel(def.slot) + " §f" + def.displayName + sub
                + " §7— " + def.description
                + " §8(CD:" + (def.cooldownTicks/20) + "s)");
        }

        String[] opts = SubramaManager.OPTIONS.get(weaponKey);
        if (opts != null) {
            p.sendMessage("§7Subramas available: §e" + String.join("§7, §e", opts));
            String chosen = engine.getSubramaManager().getSubrama(p.getUniqueId(), weaponKey);
            p.sendMessage("§7Chosen: " + (chosen != null ? "§a" + chosen : "§cnone"));
        }
    }

    private void cmdSubrama(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /skills subrama <name>"); return; }
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
        if (profile == null) { p.sendMessage("§cProfile not loaded."); return; }

        String weaponKey = WalhallaAPI.get().getWeaponPath()
            .getWeaponKey(p.getInventory().getItemInMainHand());
        if (weaponKey == null) { p.sendMessage("§cHold the weapon for the subrama you want to choose."); return; }

        int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, weaponKey);
        if (tier < 2) { p.sendMessage("§cNeed affinity tier 2+ to choose a subrama."); return; }

        String existing = engine.getSubramaManager().getSubrama(p.getUniqueId(), weaponKey);
        if (existing != null) { p.sendMessage("§cYou already chose §e" + existing + "§c. This is irreversible."); return; }

        boolean ok = engine.getSubramaManager().setSubrama(p.getUniqueId(), weaponKey, args[1]);
        if (!ok) {
            String[] opts = SubramaManager.OPTIONS.getOrDefault(weaponKey, new String[0]);
            p.sendMessage("§cInvalid subrama. Options: §e" + String.join("§c, §e", opts));
        } else {
            String chosen = args[1].toUpperCase(Locale.ROOT);
            p.sendMessage("§a[Subrama] §ePermanently chose §f" + chosen + "§e for " + weaponKey + "§a!");
            if ("STAFF".equals(weaponKey)) {
                notifySpellsSubrama(p.getUniqueId(), chosen);
            }
        }
    }

    private void cmdReset(Player p, String[] args) {
        if (!p.hasPermission("walhalla.admin")) { p.sendMessage("§cNo permission."); return; }
        if (args.length < 3) { p.sendMessage("§eUsage: /skills reset <player> <weaponKey>"); return; }
        var target = p.getServer().getPlayerExact(args[1]);
        if (target == null) { p.sendMessage("§cPlayer not online."); return; }
        String weaponKey = args[2].toUpperCase(Locale.ROOT);
        engine.getSubramaManager().resetSubrama(target.getUniqueId(), weaponKey);
        if ("STAFF".equals(weaponKey)) {
            clearSpellPassive(target.getUniqueId());
        }
        p.sendMessage("§aSubrama reset for " + target.getName() + " / " + weaponKey + ".");
    }

    private void cmdRespec(Player p, String[] args) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
        if (profile == null) { p.sendMessage("§cProfile not loaded."); return; }

        String weaponKey;
        if (args.length >= 2) {
            weaponKey = args[1].toUpperCase(Locale.ROOT);
        } else {
            weaponKey = WalhallaAPI.get().getWeaponPath()
                .getWeaponKey(p.getInventory().getItemInMainHand());
        }
        if (weaponKey == null || !SubramaManager.OPTIONS.containsKey(weaponKey)) {
            p.sendMessage("§cNo valid weapon path selected. Hold a valid weapon or use /skills respec <weaponKey>.");
            return;
        }

        String current = engine.getSubramaManager().getSubrama(p.getUniqueId(), weaponKey);
        if (current == null) {
            p.sendMessage("§7You have no chosen subrama for §e" + weaponKey + "§7.");
            return;
        }

        long cost = Math.max(0L, plugin.getConfig().getLong("progression.subrama-respec-wcoin", 500L));
        if (cost > 0 && !WalhallaAPI.get().getEconomy().withdrawWcoin(p, cost)) {
            p.sendMessage("§cNeed §e" + cost + " WCOIN §cto respec.");
            return;
        }

        engine.getSubramaManager().resetSubrama(p.getUniqueId(), weaponKey);
        if ("STAFF".equals(weaponKey)) {
            clearSpellPassive(p.getUniqueId());
        }

        p.sendMessage("§aSubrama for §e" + weaponKey + " §areset. Cost: §e" + cost + " WCOIN§a.");
        p.sendMessage("§7Use §f/skills subrama <name> §7to pick a new path.");
    }

    private String slotLabel(SkillSlot slot) {
        return switch (slot) {
            case SLOT_1 -> "[Q]";
            case SLOT_2 -> "[F]";
            case SLOT_3 -> "[Sneak+R]";
            case SLOT_4 -> "[Shift+F]";
        };
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) return List.of("gui","info","subrama","respec","reset");
        if (args.length == 2 && args[0].equalsIgnoreCase("subrama") && sender instanceof Player p) {
            String wk = WalhallaAPI.get().getWeaponPath()
                .getWeaponKey(p.getInventory().getItemInMainHand());
            if (wk != null) return Arrays.asList(SubramaManager.OPTIONS.getOrDefault(wk, new String[0]));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("respec")) {
            return new ArrayList<>(SubramaManager.OPTIONS.keySet());
        }
        return Collections.emptyList();
    }

    private void notifySpellsSubrama(UUID uuid, String subrama) {
        var spellsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (spellsPlugin == null || !spellsPlugin.isEnabled()) return;
        try {
            spellsPlugin.getClass()
                .getMethod("notifyStaffSubrama", UUID.class, String.class)
                .invoke(spellsPlugin, uuid, subrama);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private void clearSpellPassive(UUID uuid) {
        var spellsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaSpells");
        if (spellsPlugin == null || !spellsPlugin.isEnabled()) return;
        try {
            Object auraManager = spellsPlugin.getClass()
                .getMethod("getPassiveAuraManager")
                .invoke(spellsPlugin);
            if (auraManager == null) return;
            auraManager.getClass()
                .getMethod("remove", UUID.class)
                .invoke(auraManager, uuid);
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
