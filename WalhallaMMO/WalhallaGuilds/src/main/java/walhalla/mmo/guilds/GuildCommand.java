package walhalla.mmo.guilds;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.guilds.model.Guild;
import walhalla.mmo.guilds.model.GuildLevels;
import walhalla.mmo.guilds.model.GuildRole;
import walhalla.mmo.guilds.model.GuildTerritory;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;

/**
 * /guild create|invite|kick|leave|disband|deposit|withdraw|list|info|territory|promote
 */
public class GuildCommand implements CommandExecutor, TabCompleter {

    private final GuildManager guildManager;
    private final TerritoryManager territoryManager;
    private final Plugin plugin;

    /** Pending invites: inviteeUuid → guildId */
    private final Map<UUID, Integer> pendingInvites = new HashMap<>();

    public GuildCommand(GuildManager guildManager, TerritoryManager territoryManager, Plugin plugin) {
        this.guildManager = guildManager;
        this.territoryManager = territoryManager;
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("§cOnly players.");
            return true;
        }
        if (args.length == 0) { sendHelp(p); return true; }

        switch (args[0].toLowerCase()) {
            case "create"    -> cmdCreate(p, args);
            case "invite"    -> cmdInvite(p, args);
            case "accept"    -> cmdAccept(p);
            case "deny"      -> cmdDeny(p);
            case "kick"      -> cmdKick(p, args);
            case "leave"     -> cmdLeave(p);
            case "disband"   -> cmdDisband(p);
            case "deposit"   -> cmdDeposit(p, args);
            case "withdraw"  -> cmdWithdraw(p, args);
            case "promote"   -> cmdPromote(p, args);
            case "transfer"  -> cmdTransfer(p, args);
            case "info"      -> cmdInfo(p, args);
            case "list"      -> cmdList(p);
            case "territory"    -> cmdTerritory(p, args);
            case "gloria-reset" -> cmdGloriaReset(p, args);
            default             -> sendHelp(p);
        }
        return true;
    }

    // ── Subcommands ───────────────────────────────────────────────────────────

    private void cmdCreate(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild create <name>"); return; }
        String name = args[1];
        runAsync(() -> {
            GuildManager.CreateResult result = guildManager.createGuild(p.getUniqueId(), name);
            runSync(() -> {
                switch (result) {
                    case OK               -> p.sendMessage("§aGuild §e" + name + " §acreated!");
                    case ALREADY_IN_GUILD -> p.sendMessage("§cYou are already in a guild.");
                    case NAME_TAKEN       -> p.sendMessage("§cThat name is already taken.");
                    case NAME_INVALID     -> p.sendMessage("§cInvalid name (3-20 chars, A-Z 0-9 _).");
                    case DB_ERROR         -> p.sendMessage("§cGuild creation failed due to a database error.");
                }
            });
        });
    }

    private void cmdInvite(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild invite <player>"); return; }
        Guild g = guildManager.getGuildOf(p.getUniqueId());
        if (g == null) { p.sendMessage("§cYou are not in a guild."); return; }
        GuildRole role = g.getRole(p.getUniqueId());
        if (role == null || !role.canInvite()) { p.sendMessage("§cYou need Capitan+ to invite."); return; }

        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { p.sendMessage("§cPlayer not online."); return; }
        if (guildManager.isInGuild(target.getUniqueId())) {
            p.sendMessage("§c" + target.getName() + " is already in a guild."); return;
        }

        pendingInvites.put(target.getUniqueId(), g.getId());
        target.sendMessage("§eYou have been invited to guild §a" + g.getName() + "§e. Type §f/guild accept §eor §f/guild deny§e.");
        p.sendMessage("§aInvite sent to " + target.getName() + ".");
    }

    private void cmdAccept(Player p) {
        Integer guildId = pendingInvites.remove(p.getUniqueId());
        if (guildId == null) { p.sendMessage("§cNo pending invite."); return; }
        runAsync(() -> {
            GuildManager.InviteResult result = guildManager.addMember(guildId, p.getUniqueId());
            runSync(() -> {
                switch (result) {
                    case OK -> {
                        Guild g = guildManager.getGuildById(guildId);
                        p.sendMessage("§aYou joined guild §e" + (g != null ? g.getName() : "?") + "§a!");
                        broadcastToGuild(guildId, "§e" + p.getName() + " §ajoined the guild!");
                    }
                    case ALREADY_IN_GUILD -> p.sendMessage("§cYou are already in a guild.");
                    default -> p.sendMessage("§cCould not join — guild may have disbanded.");
                }
            });
        });
    }

    private void cmdDeny(Player p) {
        if (pendingInvites.remove(p.getUniqueId()) != null)
            p.sendMessage("§7Invite declined.");
        else
            p.sendMessage("§cNo pending invite.");
    }

    private void cmdKick(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild kick <player>"); return; }
        Guild g = requireGuildWithRole(p, GuildRole.CAPITAN);
        if (g == null) return;

        Player target = Bukkit.getPlayerExact(args[1]);
        UUID targetUuid = target != null ? target.getUniqueId() : null;
        if (targetUuid == null) {
            // Try offline lookup by iterating members
            for (UUID uuid : g.getMembers().keySet()) {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.getName().equalsIgnoreCase(args[1])) { targetUuid = uuid; break; }
            }
        }
        if (targetUuid == null) { p.sendMessage("§cPlayer not found in guild."); return; }
        GuildRole actorRole = g.getRole(p.getUniqueId());
        GuildRole targetRole = g.getRole(targetUuid);
        if (targetRole == null) { p.sendMessage("§cPlayer not found in guild."); return; }
        if (targetRole.isLeadershipRole()) { p.sendMessage("§cCannot kick guild leadership."); return; }
        if (actorRole == null || actorRole.authorityLevel() <= targetRole.authorityLevel()) {
            p.sendMessage("§cYou cannot kick a member with equal or higher rank."); return;
        }

        final UUID finalTargetUuid = targetUuid;
        runAsync(() -> {
            boolean removed = guildManager.removeMember(g.getId(), finalTargetUuid);
            runSync(() -> {
                if (!removed) {
                    p.sendMessage("§cCould not kick player from guild.");
                    return;
                }
                p.sendMessage("§aKicked " + args[1] + " from the guild.");
                if (target != null) target.sendMessage("§cYou have been kicked from guild §e" + g.getName() + "§c.");
            });
        });
    }

    private void cmdLeave(Player p) {
        Guild g = guildManager.getGuildOf(p.getUniqueId());
        if (g == null) { p.sendMessage("§cYou are not in a guild."); return; }
        GuildRole role = g.getRole(p.getUniqueId());
        if (role != null && role.isLeadershipRole()) {
            p.sendMessage("§cLeaders cannot leave. Use §f/guild transfer <player> §cfirst, or §f/guild disband§c.");
            return;
        }
        runAsync(() -> {
            boolean removed = guildManager.removeMember(g.getId(), p.getUniqueId());
            runSync(() -> {
                if (!removed) {
                    p.sendMessage("§cCould not leave guild.");
                    return;
                }
                p.sendMessage("§7You left guild §e" + g.getName() + "§7.");
                broadcastToGuild(g.getId(), "§e" + p.getName() + " §7left the guild.");
            });
        });
    }

    private void cmdDisband(Player p) {
        Guild g = requireGuildWithRole(p, GuildRole.LIDER);
        if (g == null) return;
        String name = g.getName();
        broadcastToGuild(g.getId(), "§cGuild §e" + name + " §chas been disbanded.");
        runAsync(() -> {
            territoryManager.releaseTerritoryOwnedBy(g.getId());
            boolean disbanded = guildManager.disbandGuild(g.getId());
            runSync(() -> {
                if (!disbanded) {
                    p.sendMessage("§cCould not disband guild.");
                }
            });
        });
    }

    private void cmdDeposit(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild deposit <amount>"); return; }
        Guild g = guildManager.getGuildOf(p.getUniqueId());
        if (g == null) { p.sendMessage("§cYou are not in a guild."); return; }

        if (!walhalla.mmo.guilds.model.GuildLevels.hasBankAccess(g.getLevel())) {
            p.sendMessage("§cGuild bank unlocks at level 2."); return;
        }
        if (g.daysSinceJoin(p.getUniqueId()) < 7) {
            p.sendMessage("§cYou must be in this guild for 7 days before accessing the bank."); return;
        }

        long amount = parseLong(args[1]);
        if (amount <= 0) { p.sendMessage("§cInvalid amount."); return; }

        // Deduct from player wallet via EconomyManager
        if (!WalhallaAPI.get().getEconomy().withdrawWcoin(p, amount)) {
            p.sendMessage("§cNot enough WCOIN."); return;
        }
        runAsync(() -> {
            boolean ok = guildManager.deposit(g.getId(), amount);
            runSync(() -> {
                if (!ok) {
                    WalhallaAPI.get().getEconomy().depositWcoin(p, amount);
                    p.sendMessage("§cGuild deposit failed. Your WCOIN was refunded.");
                    return;
                }
                p.sendMessage("§aDeposited §e" + amount + " WCOIN §ato guild bank. Bank: §f" + g.getBankWcoin());
            });
        });
    }

    private void cmdWithdraw(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild withdraw <amount>"); return; }
        Guild g = requireGuildWithRole(p, GuildRole.CAPITAN);
        if (g == null) return;

        if (!walhalla.mmo.guilds.model.GuildLevels.hasBankAccess(g.getLevel())) {
            p.sendMessage("§cGuild bank unlocks at level 2."); return;
        }
        if (g.daysSinceJoin(p.getUniqueId()) < 7) {
            p.sendMessage("§cYou must be in this guild for 7 days before accessing the bank."); return;
        }

        long amount = parseLong(args[1]);
        if (amount <= 0) { p.sendMessage("§cInvalid amount."); return; }

        runAsync(() -> {
            boolean ok = guildManager.withdraw(g.getId(), amount);
            runSync(() -> {
                if (!ok) {
                    p.sendMessage("§cGuild bank has insufficient WCOIN.");
                    return;
                }
                WalhallaAPI.get().getEconomy().depositWcoin(p, amount);
                p.sendMessage("§aWithdrew §e" + amount + " WCOIN §afrom guild bank.");
            });
        });
    }

    private void cmdPromote(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild promote <player>"); return; }
        Guild g = requireGuildWithRole(p, GuildRole.LIDER);
        if (g == null) return;

        UUID target = findMemberUuid(g, args[1]);
        if (target == null) { p.sendMessage("§cPlayer not in guild."); return; }
        runAsync(() -> {
            boolean ok = guildManager.promoteToOfficer(g.getId(), target);
            runSync(() -> {
                if (!ok) {
                    p.sendMessage("§cCould not promote player.");
                    return;
                }
                p.sendMessage("§a" + args[1] + " promoted to Capitan.");
                broadcastToGuild(g.getId(), "§e" + args[1] + " §ahas been promoted to §6Capitan§a!");
            });
        });
    }

    private void cmdTransfer(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage("§eUsage: /guild transfer <player>"); return; }
        Guild g = requireGuildWithRole(p, GuildRole.LIDER);
        if (g == null) return;

        UUID target = findMemberUuid(g, args[1]);
        if (target == null) { p.sendMessage("§cPlayer not in guild."); return; }
        runAsync(() -> {
            boolean ok = guildManager.transferLeadership(g.getId(), target);
            runSync(() -> {
                if (!ok) {
                    p.sendMessage("§cCould not transfer leadership.");
                    return;
                }
                p.sendMessage("§aLeadership transferred to " + args[1] + ".");
                broadcastToGuild(g.getId(), "§6" + args[1] + " §eis now the Guild Leader!");
            });
        });
    }

    private void cmdInfo(Player p, String[] args) {
        Guild g;
        if (args.length >= 2) {
            g = guildManager.getGuildByName(args[1]);
            if (g == null) { p.sendMessage("§cGuild not found."); return; }
        } else {
            g = guildManager.getGuildOf(p.getUniqueId());
            if (g == null) { p.sendMessage("§cYou are not in a guild."); return; }
        }

        p.sendMessage("§6=== Guild: §e" + g.getName() + " §6===");
        p.sendMessage("§7Members: §f" + g.size());
        p.sendMessage("§7Bank: §e" + g.getBankWcoin() + " WCOIN");

        GuildTerritory t = territoryManager.getTerritoryOwnedBy(g.getId());
        if (t != null) {
            String pt = t.getPrimeTimeHour() >= 0
                ? t.getPrimeTimeHour() + ":00–" + ((t.getPrimeTimeHour() + 1) % 24) + ":00"
                : "not set";
            p.sendMessage("§7Territory: §a" + t.getDisplayName() + " §7(Prime Time: " + pt + ")");
            p.sendMessage("§7Territory bonus: §a+" + pct(t.getXpBonus()) + "% XP §8| §6+"
                + pct(t.getWcoinBonus()) + "% WCOIN §8| §b-" + (t.getMarketTaxReductionBps() / 100.0) + "% market tax");
        } else {
            p.sendMessage("§7Territory: §cnone");
        }
    }

    private void cmdList(Player p) {
        Collection<Guild> all = guildManager.getAllGuilds();
        if (all.isEmpty()) { p.sendMessage("§7No guilds yet."); return; }
        p.sendMessage("§6=== Guilds (" + all.size() + ") ===");
        for (Guild g : all) {
            p.sendMessage("§e" + g.getName() + " §7— " + g.size() + " members");
        }
    }

    private void cmdTerritory(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§eUsage: /guild territory <list|primetime <hour>|conquer <id>>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "list" -> {
                Collection<GuildTerritory> all = territoryManager.getAllTerritories();
                if (all.isEmpty()) { p.sendMessage("§7No territories registered."); return; }
                for (GuildTerritory t : all) {
                    String owner = t.isClaimed()
                        ? (guildManager.getGuildById(t.getOwnerGuildId()) != null
                            ? guildManager.getGuildById(t.getOwnerGuildId()).getName()
                            : "?")
                        : "§7unclaimed";
                    String pt = t.isInPrimeTime() ? " §c[PRIME TIME]" : "";
                    p.sendMessage("§e" + t.getId() + " §7(" + t.getDisplayName() + ") — §f" + owner + pt);
                }
            }
            case "primetime" -> {
                if (args.length < 3) { p.sendMessage("§eUsage: /guild territory primetime <0-23>"); return; }
                Guild g = requireGuildWithRole(p, GuildRole.LIDER);
                if (g == null) return;
                if (!g.holdsTerritory()) { p.sendMessage("§cYour guild does not own a territory."); return; }
                int hour = parseInt(args[2], -1);
                if (hour < 0 || hour > 23) { p.sendMessage("§cHour must be 0-23."); return; }
                runAsync(() -> {
                    boolean ok = territoryManager.setPrimeTime(g.getTerritoryId(), g.getId(), hour);
                    runSync(() -> {
                        if (!ok) {
                            p.sendMessage("§cCould not set Prime Time.");
                            return;
                        }
                        p.sendMessage("§aPrime Time set to §e" + hour + ":00–" + ((hour + 1) % 24) + ":00§a.");
                    });
                });
            }
            case "conquer" -> {
                if (args.length < 3) { p.sendMessage("§eUsage: /guild territory conquer <id>"); return; }
                Guild g = requireGuildWithRole(p, GuildRole.LIDER);
                if (g == null) return;
                // Level gate: first territory requires level 5, subsequent territories require level 8.
                // NOTE: the current Guild model only tracks a single territoryId; second-territory
                // support is gated here defensively but will need model changes to fully materialize.
                boolean holdsTerritory = g.getTerritoryId() != null;
                if (!holdsTerritory && !walhalla.mmo.guilds.model.GuildLevels.canConquerFirstTerritory(g.getLevel())) {
                    p.sendMessage("§cYour guild must be level 5 to conquer a territory."); return;
                }
                if (holdsTerritory && !walhalla.mmo.guilds.model.GuildLevels.canConquerSecondTerritory(g.getLevel())) {
                    p.sendMessage("§cYour guild must be level 8 to conquer a second territory."); return;
                }
                if (g.daysSinceJoin(p.getUniqueId()) < 3) {
                    p.sendMessage("§cYou must be in this guild for 3 days before participating in territory wars."); return;
                }
                runAsync(() -> {
                    TerritoryManager.ConquestResult result = territoryManager.conquer(args[2], g.getId());
                    runSync(() -> {
                        switch (result) {
                            case OK -> {
                                p.sendMessage("§aTerritory §e" + args[2] + " §aconquered!");
                                broadcastToGuild(g.getId(), "§aYour guild has conquered territory §e" + args[2] + "§a!");
                            }
                            case TERRITORY_NOT_FOUND -> p.sendMessage("§cTerritory not found.");
                            case NOT_PRIME_TIME      -> p.sendMessage("§cThis territory is not in Prime Time right now.");
                            case ALREADY_OWNED_BY_SELF -> p.sendMessage("§7Your guild already owns this territory.");
                            case NOT_ENOUGH_PRESENT_MEMBERS -> p.sendMessage("§cNot enough guild members with required presence inside that territory.");
                            case ON_COOLDOWN -> p.sendMessage("§cThis territory is in conquest cooldown.");
                            case INSUFFICIENT_GUILD_BANK -> p.sendMessage("§cGuild bank has insufficient WCOIN for conquest attack cost.");
                            default -> p.sendMessage("§cConquest failed.");
                        }
                    });
                });
            }
            default -> p.sendMessage("§eUsage: /guild territory <list|primetime <hour>|conquer <id>>");
        }
    }

    // ── #172 Admin gloria reset ───────────────────────────────────────────────

    /**
     * /guild gloria-reset confirm — permission walhalla.guild.admin
     * Immediately resets all player gloria and starts a new season.
     * Requires "confirm" as a safety argument to avoid accidental triggers.
     * Uses reflection to call GloriaManager#resetAllGloria() to avoid a
     * circular compile-time dependency (WalhallaGuilds ↔ WalhallaEvents).
     */
    private void cmdGloriaReset(Player p, String[] args) {
        if (!p.hasPermission("walhalla.guild.admin")) {
            p.sendMessage("§cYou do not have permission to use this command.");
            return;
        }
        if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
            p.sendMessage("§c§lWARNING: §cThis resets ALL player gloria. Type §f/guild gloria-reset confirm §cto proceed.");
            return;
        }

        if (!invokeGloriaReset()) {
            p.sendMessage("§cWalhallaEvents is not loaded — cannot reset gloria.");
            return;
        }
        p.sendMessage("§6[Season Reset] §eGloria reset initiated by admin.");
    }

    /**
     * Resolves WalhallaEventsPlugin → getGloriaManager() → resetAllGloria() via
     * reflection to avoid a compile-time circular dep.
     *
     * @return true if the call succeeded, false if WalhallaEvents is unavailable.
     */
    private boolean invokeGloriaReset() {
        var eventsPlugin = Bukkit.getPluginManager().getPlugin("WalhallaEvents");
        if (eventsPlugin == null) return false;
        try {
            var getGloriaMgr = eventsPlugin.getClass().getMethod("getGloriaManager");
            Object gloriaManager = getGloriaMgr.invoke(eventsPlugin);
            if (gloriaManager == null) return false;
            var resetMethod = gloriaManager.getClass().getMethod("resetAllGloria");
            resetMethod.invoke(gloriaManager);
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("guild gloria-reset reflection failed: " + e.getMessage());
            return false;
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Returns guild if player is in one and has the required minimum role, else sends error. */
    private Guild requireGuildWithRole(Player p, GuildRole minRole) {
        Guild g = guildManager.getGuildOf(p.getUniqueId());
        if (g == null) { p.sendMessage("§cYou are not in a guild."); return null; }
        GuildRole role = g.getRole(p.getUniqueId());
        if (role == null) { p.sendMessage("§cYou don't have permission for that."); return null; }
        GuildRole required = minRole.canonical();
        boolean sufficient;
        if (required == GuildRole.FUNDADOR || required == GuildRole.LIDER) {
            sufficient = role.isLeadershipRole();
        } else {
            sufficient = role.authorityLevel() >= required.authorityLevel();
        }
        if (!sufficient) { p.sendMessage("§cYou don't have permission for that."); return null; }
        return g;
    }

    private void broadcastToGuild(int guildId, String msg) {
        Guild g = guildManager.getGuildById(guildId);
        if (g == null) return;
        for (UUID uuid : g.getMembers().keySet()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) online.sendMessage(msg);
        }
    }

    private UUID findMemberUuid(Guild g, String name) {
        for (UUID uuid : g.getMembers().keySet()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.getName().equalsIgnoreCase(name)) return uuid;
        }
        return null;
    }

    private long parseLong(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return -1; }
    }

    private int parseInt(String s, int fallback) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }

    private String pct(double fraction) {
        return String.format(Locale.US, "%.1f", fraction * 100.0);
    }

    private void runAsync(Runnable task) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, task);
    }

    private void runSync(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    private void sendHelp(Player p) {
        p.sendMessage("§6=== /guild commands ===");
        p.sendMessage("§e/guild create <name>            §7— create a guild");
        p.sendMessage("§e/guild invite <player>          §7— invite a player");
        p.sendMessage("§e/guild accept / deny            §7— respond to invite");
        p.sendMessage("§e/guild kick <player>            §7— kick a member");
        p.sendMessage("§e/guild leave                    §7— leave your guild");
        p.sendMessage("§e/guild disband                  §7— disband (leader only)");
        p.sendMessage("§e/guild deposit <amount>         §7— deposit WCOIN");
        p.sendMessage("§e/guild withdraw <amount>        §7— withdraw WCOIN (captain+)");
        p.sendMessage("§e/guild promote <player>         §7— promote to captain");
        p.sendMessage("§e/guild transfer <player>        §7— transfer leadership");
        p.sendMessage("§e/guild info [name]              §7— guild info");
        p.sendMessage("§e/guild list                     §7— all guilds");
        p.sendMessage("§e/guild territory <...>          §7— territory management");
        if (p.hasPermission("walhalla.guild.admin")) {
            p.sendMessage("§e/guild gloria-reset confirm   §7— admin: reset all gloria (new season)");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            List<String> base = new ArrayList<>(List.of(
                "create","invite","accept","deny","kick","leave","disband",
                "deposit","withdraw","promote","transfer","info","list","territory"));
            if (sender.hasPermission("walhalla.guild.admin")) base.add("gloria-reset");
            return base;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("territory"))
            return List.of("list","primetime","conquer");
        if (args.length == 2 && args[0].equalsIgnoreCase("gloria-reset")
                && sender.hasPermission("walhalla.guild.admin"))
            return List.of("confirm");
        return Collections.emptyList();
    }
}
