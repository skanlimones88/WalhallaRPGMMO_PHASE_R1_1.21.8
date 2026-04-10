package walhalla.mmo.core.integration;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import walhalla.mmo.core.managers.EconomyManager;
import walhalla.mmo.core.managers.PlayerDataManager;

import java.util.Collections;
import java.util.List;

/**
 * Vault Economy provider backed by WalhallaMMO's WCOIN currency.
 *
 * Notes:
 * - WCOIN is an integer currency — fractionalDigits() returns 0.
 * - Bank accounts are not supported — hasBankSupport() returns false.
 * - Offline player balance reads return 0 (profile not loaded); writes fail with NOT_IMPLEMENTED.
 *   This matches the behaviour of most single-server MMO economies.
 */
public class WalhallaVaultEconomy implements Economy {

    private static final EconomyResponse NOT_IMPLEMENTED =
        new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Not implemented");
    private static final EconomyResponse OFFLINE_PLAYER =
        new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Player is not online");
    private static final EconomyResponse INVALID_AMOUNT =
        new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "Amount must be positive");

    private final EconomyManager economyManager;
    private final PlayerDataManager playerDataManager;

    public WalhallaVaultEconomy(EconomyManager economyManager, PlayerDataManager playerDataManager) {
        this.economyManager    = economyManager;
        this.playerDataManager = playerDataManager;
    }

    // ── Meta ─────────────────────────────────────────────────────────────────

    @Override public boolean isEnabled()              { return true; }
    @Override public String  getName()                { return "WallaCoin"; }
    @Override public boolean hasBankSupport()         { return false; }
    @Override public int     fractionalDigits()       { return 0; }
    @Override public String  currencyNameSingular()   { return "WCoin"; }
    @Override public String  currencyNamePlural()     { return "WCoin"; }

    @Override
    public String format(double amount) {
        long rounded = (long) amount;
        return rounded + " WCoin";
    }

    // ── Account checks ────────────────────────────────────────────────────────
    // An account exists if the player has a loaded profile (i.e. is online).

    @Override public boolean hasAccount(String playerName)                          { return isOnline(playerName); }
    @Override public boolean hasAccount(OfflinePlayer player)                       { return isOnline(player); }
    @Override public boolean hasAccount(String playerName, String worldName)        { return isOnline(playerName); }
    @Override public boolean hasAccount(OfflinePlayer player, String worldName)     { return isOnline(player); }

    // ── Balance ───────────────────────────────────────────────────────────────

    @Override
    public double getBalance(OfflinePlayer player) {
        Player online = player.getPlayer();
        if (online == null) return 0.0;
        return economyManager.getWcoin(online);
    }

    @Override public double getBalance(String playerName)                           { return getBalance(offlineByName(playerName)); }
    @Override public double getBalance(String playerName, String world)             { return getBalance(playerName); }
    @Override public double getBalance(OfflinePlayer player, String world)          { return getBalance(player); }

    // ── Has ───────────────────────────────────────────────────────────────────

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        Player online = player.getPlayer();
        if (online == null) return false;
        return economyManager.hasWcoin(online, (long) amount);
    }

    @Override public boolean has(String playerName, double amount)                  { return has(offlineByName(playerName), amount); }
    @Override public boolean has(String playerName, String worldName, double amount){ return has(playerName, amount); }
    @Override public boolean has(OfflinePlayer player, String worldName, double amount){ return has(player, amount); }

    // ── Withdraw ──────────────────────────────────────────────────────────────

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        if (amount <= 0) return INVALID_AMOUNT;
        Player online = player.getPlayer();
        if (online == null) return OFFLINE_PLAYER;
        long amt = (long) amount;
        boolean ok = economyManager.withdrawWcoin(online, amt);
        if (ok) {
            double newBal = economyManager.getWcoin(online);
            return new EconomyResponse(amount, newBal, EconomyResponse.ResponseType.SUCCESS, null);
        }
        double bal = economyManager.getWcoin(online);
        return new EconomyResponse(0, bal, EconomyResponse.ResponseType.FAILURE,
            "Insufficient funds (balance: " + bal + ")");
    }

    @Override public EconomyResponse withdrawPlayer(String playerName, double amount)                    { return withdrawPlayer(offlineByName(playerName), amount); }
    @Override public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount)  { return withdrawPlayer(playerName, amount); }
    @Override public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount){ return withdrawPlayer(player, amount); }

    // ── Deposit ───────────────────────────────────────────────────────────────

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        if (amount <= 0) return INVALID_AMOUNT;
        Player online = player.getPlayer();
        if (online == null) return OFFLINE_PLAYER;
        economyManager.depositWcoin(online, (long) amount);
        double newBal = economyManager.getWcoin(online);
        return new EconomyResponse(amount, newBal, EconomyResponse.ResponseType.SUCCESS, null);
    }

    @Override public EconomyResponse depositPlayer(String playerName, double amount)                    { return depositPlayer(offlineByName(playerName), amount); }
    @Override public EconomyResponse depositPlayer(String playerName, String worldName, double amount)  { return depositPlayer(playerName, amount); }
    @Override public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount){ return depositPlayer(player, amount); }

    // ── Account creation ──────────────────────────────────────────────────────
    // Accounts are auto-created on first join — nothing to do here.

    @Override public boolean createPlayerAccount(String playerName)                       { return true; }
    @Override public boolean createPlayerAccount(OfflinePlayer player)                    { return true; }
    @Override public boolean createPlayerAccount(String playerName, String worldName)     { return true; }
    @Override public boolean createPlayerAccount(OfflinePlayer player, String worldName)  { return true; }

    // ── Bank (unsupported) ────────────────────────────────────────────────────

    @Override public EconomyResponse createBank(String name, String player)     { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse createBank(String name, OfflinePlayer player){ return NOT_IMPLEMENTED; }
    @Override public EconomyResponse deleteBank(String name)                    { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse bankBalance(String name)                   { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse bankHas(String name, double amount)        { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse bankWithdraw(String name, double amount)   { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse bankDeposit(String name, double amount)    { return NOT_IMPLEMENTED; }
    @Override public EconomyResponse isBankOwner(String name, String playerName){ return NOT_IMPLEMENTED; }
    @Override public EconomyResponse isBankOwner(String name, OfflinePlayer player){ return NOT_IMPLEMENTED; }
    @Override public EconomyResponse isBankMember(String name, String playerName){ return NOT_IMPLEMENTED; }
    @Override public EconomyResponse isBankMember(String name, OfflinePlayer player){ return NOT_IMPLEMENTED; }
    @Override public List<String>    getBanks()                                 { return Collections.emptyList(); }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private boolean isOnline(String name) {
        return name != null && Bukkit.getPlayerExact(name) != null;
    }

    private boolean isOnline(OfflinePlayer player) {
        return player != null && player.isOnline();
    }

    private OfflinePlayer offlineByName(String name) {
        if (name == null) return null;
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayer(name);
    }
}
