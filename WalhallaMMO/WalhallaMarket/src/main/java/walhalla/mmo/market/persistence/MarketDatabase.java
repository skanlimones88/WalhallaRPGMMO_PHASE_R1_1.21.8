package walhalla.mmo.market.persistence;

import walhalla.mmo.market.model.MarketListing;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public class MarketDatabase {

    private Connection connection;
    private final File dbFile;
    private final Logger log;

    public MarketDatabase(File dataFolder, Logger log) {
        this.dbFile = new File(dataFolder, "market.db");
        this.log = log;
    }

    public void connect() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
        try (var _s = connection.createStatement()) { _s.execute("PRAGMA journal_mode=WAL"); }
        createTable();
        log.info("[WalhallaMarket] Database connected.");
    }

    public void disconnect() {
        try { if (connection != null && !connection.isClosed()) connection.close(); }
        catch (SQLException e) { log.warning("[WalhallaMarket] Error closing DB: " + e.getMessage()); }
    }

    private void createTable() throws SQLException {
        connection.createStatement().execute("""
            CREATE TABLE IF NOT EXISTS market_listings (
                id           INTEGER PRIMARY KEY AUTOINCREMENT,
                seller_uuid  TEXT NOT NULL,
                seller_name  TEXT NOT NULL,
                item_data    BLOB NOT NULL,
                item_desc    TEXT NOT NULL,
                price_wcoin  INTEGER NOT NULL,
                created_at   INTEGER NOT NULL,
                expires_at   INTEGER NOT NULL
            )
        """);
        connection.createStatement().execute("""
            CREATE TABLE IF NOT EXISTS pending_payouts (
                uuid        TEXT    NOT NULL,
                amount      INTEGER NOT NULL,
                reason      TEXT    NOT NULL,
                timestamp   INTEGER NOT NULL
            )
        """);
    }

    public int insertListing(UUID seller, String sellerName, byte[] itemData,
                              String itemDesc, long priceWcoin,
                              long createdAt, long expiresAt) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO market_listings (seller_uuid,seller_name,item_data,item_desc,price_wcoin,created_at,expires_at) VALUES(?,?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, seller.toString());
            ps.setString(2, sellerName);
            ps.setBytes(3, itemData);
            ps.setString(4, itemDesc);
            ps.setLong(5, priceWcoin);
            ps.setLong(6, createdAt);
            ps.setLong(7, expiresAt);
            ps.executeUpdate();
            ResultSet keys = ps.getGeneratedKeys();
            return keys.next() ? keys.getInt(1) : -1;
        }
    }

    public void deleteListing(int id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM market_listings WHERE id=?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    public void deleteExpired() throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM market_listings WHERE expires_at < ?")) {
            ps.setLong(1, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public void insertPendingPayout(UUID uuid, long amount, String reason, long timestamp) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO pending_payouts (uuid, amount, reason, timestamp) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, amount);
            ps.setString(3, reason);
            ps.setLong(4, timestamp);
            ps.executeUpdate();
        }
    }

    public List<MarketListing> getListings(int page, int perPage) throws SQLException {
        List<MarketListing> result = new ArrayList<>();
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM market_listings WHERE expires_at > ? ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            ps.setLong(1, now);
            ps.setInt(2, perPage);
            ps.setInt(3, (page - 1) * perPage);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) result.add(fromRow(rs));
        }
        return result;
    }

    public List<MarketListing> getAllActiveListings() throws SQLException {
        List<MarketListing> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM market_listings WHERE expires_at > ? ORDER BY created_at DESC")) {
            ps.setLong(1, System.currentTimeMillis());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) result.add(fromRow(rs));
        }
        return result;
    }

    public MarketListing getById(int id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM market_listings WHERE id=?")) {
            ps.setInt(1, id);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? fromRow(rs) : null;
        }
    }

    public int countBySeller(UUID seller) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM market_listings WHERE seller_uuid=? AND expires_at > ?")) {
            ps.setString(1, seller.toString());
            ps.setLong(2, System.currentTimeMillis());
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public List<MarketListing> getBySeller(UUID seller) throws SQLException {
        List<MarketListing> result = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM market_listings WHERE seller_uuid=? AND expires_at > ? ORDER BY created_at DESC")) {
            ps.setString(1, seller.toString());
            ps.setLong(2, System.currentTimeMillis());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) result.add(fromRow(rs));
        }
        return result;
    }

    public long sumPendingPayouts(UUID uuid) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COALESCE(SUM(amount), 0) AS total FROM pending_payouts WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getLong("total") : 0L;
        }
    }

    public void deletePendingPayouts(UUID uuid) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM pending_payouts WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
    }

    private MarketListing fromRow(ResultSet rs) throws SQLException {
        return new MarketListing(
            rs.getInt("id"),
            UUID.fromString(rs.getString("seller_uuid")),
            rs.getString("seller_name"),
            rs.getBytes("item_data"),
            rs.getString("item_desc"),
            rs.getLong("price_wcoin"),
            rs.getLong("created_at"),
            rs.getLong("expires_at")
        );
    }
}
