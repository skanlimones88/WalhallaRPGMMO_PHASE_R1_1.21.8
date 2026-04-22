package walhalla.mmo.market.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;
import walhalla.mmo.market.model.MarketListing;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public class MarketDatabase {

    private static final int DEFAULT_POOL_SIZE = 8;

    public static final long MAX_PRICE_WCOIN = 1_000_000_000L; // 1B WCOIN hard cap.

    private HikariDataSource dataSource;
    private final File dbFile;
    private final Logger log;

    @FunctionalInterface
    private interface TransactionWork<T> {
        T execute(Connection connection) throws SQLException;
    }

    public MarketDatabase(File dataFolder, Logger log) {
        this.dbFile = new File(dataFolder, "market.db");
        this.log = log;
    }

    public synchronized void connect() throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            return;
        }

        SQLiteConfig sqlite = new SQLiteConfig();
        sqlite.setJournalMode(SQLiteConfig.JournalMode.WAL);
        sqlite.enforceForeignKeys(true);
        sqlite.setBusyTimeout(5_000);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("WalhallaMarketPool");
        hikari.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
        hikari.setDataSourceProperties(sqlite.toProperties());
        hikari.setMaximumPoolSize(DEFAULT_POOL_SIZE);
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        hikari.setValidationTimeout(5_000);
        hikari.setConnectionTestQuery("SELECT 1");

        dataSource = new HikariDataSource(hikari);

        try (Connection connection = getConnection()) {
            createTable(connection);
        }

        log.info("[WalhallaMarket] Database connected with pool.");
    }

    public synchronized void disconnect() {
        if (dataSource == null) {
            return;
        }
        try {
            dataSource.close();
        } catch (Exception e) {
            log.warning("[WalhallaMarket] Error closing DB pool: " + e.getMessage());
        } finally {
            dataSource = null;
        }
    }

    private Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            throw new SQLException("Market database pool is not initialized.");
        }
        return dataSource.getConnection();
    }

    private <T> T runInTransaction(TransactionWork<T> work) throws SQLException {
        try (Connection connection = getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        }
    }

    private void createTable(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("""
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
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS pending_payouts (
                    uuid        TEXT    NOT NULL,
                    amount      INTEGER NOT NULL,
                    reason      TEXT    NOT NULL,
                    timestamp   INTEGER NOT NULL
                )
            """);
            // Hot-path indices.
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_listings_expires ON market_listings(expires_at)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_listings_seller  ON market_listings(seller_uuid, expires_at)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_listings_created ON market_listings(created_at)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_payouts_uuid     ON pending_payouts(uuid)");
        }
    }

    public int insertListing(UUID seller, String sellerName, byte[] itemData,
                             String itemDesc, long priceWcoin,
                             long createdAt, long expiresAt) throws SQLException {
        if (priceWcoin <= 0 || priceWcoin > MAX_PRICE_WCOIN) {
            throw new SQLException("Invalid listing price: " + priceWcoin);
        }
        if (itemData == null || itemData.length == 0) {
            throw new SQLException("Empty itemData for listing");
        }
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "INSERT INTO market_listings (seller_uuid,seller_name,item_data,item_desc,price_wcoin,created_at,expires_at) VALUES(?,?,?,?,?,?,?)",
                 Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, seller.toString());
            ps.setString(2, sellerName == null ? "unknown" : sellerName);
            ps.setBytes(3, itemData);
            ps.setString(4, itemDesc);
            ps.setLong(5, priceWcoin);
            ps.setLong(6, createdAt);
            ps.setLong(7, expiresAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : -1;
            }
        }
    }

    public void deleteListing(int id) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "DELETE FROM market_listings WHERE id=?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    /**
     * Atomically claims a listing for purchase by deleting it only if it still
     * matches the expected snapshot and is still active.
     */
    public boolean claimListingForPurchase(int id, UUID sellerUuid, long createdAt, long expiresAt) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "DELETE FROM market_listings " +
                     "WHERE id=? AND seller_uuid=? AND created_at=? AND expires_at=? AND expires_at > ?")) {
            ps.setInt(1, id);
            ps.setString(2, sellerUuid.toString());
            ps.setLong(3, createdAt);
            ps.setLong(4, expiresAt);
            ps.setLong(5, System.currentTimeMillis());
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Atomically claims a listing and stores seller payout as pending.
     */
    public boolean claimListingForPurchaseAndQueuePayout(
        int id,
        UUID sellerUuid,
        long createdAt,
        long expiresAt,
        long payoutAmount,
        String payoutReason,
        long payoutTimestamp
    ) throws SQLException {
        return runInTransaction(connection -> {
            try (PreparedStatement deleteListing = connection.prepareStatement(
                "DELETE FROM market_listings " +
                    "WHERE id=? AND seller_uuid=? AND created_at=? AND expires_at=? AND expires_at > ?")) {
                deleteListing.setInt(1, id);
                deleteListing.setString(2, sellerUuid.toString());
                deleteListing.setLong(3, createdAt);
                deleteListing.setLong(4, expiresAt);
                deleteListing.setLong(5, System.currentTimeMillis());
                if (deleteListing.executeUpdate() != 1) {
                    return false;
                }
            }
            try (PreparedStatement insertPayout = connection.prepareStatement(
                "INSERT INTO pending_payouts (uuid, amount, reason, timestamp) VALUES (?, ?, ?, ?)")) {
                insertPayout.setString(1, sellerUuid.toString());
                insertPayout.setLong(2, payoutAmount);
                insertPayout.setString(3, payoutReason);
                insertPayout.setLong(4, payoutTimestamp);
                insertPayout.executeUpdate();
            }
            return true;
        });
    }

    /**
     * Atomically claims a listing for cancellation by deleting it only if it
     * still matches the expected snapshot.
     */
    public boolean claimListingForCancel(int id, UUID sellerUuid, long createdAt, long expiresAt) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "DELETE FROM market_listings WHERE id=? AND seller_uuid=? AND created_at=? AND expires_at=?")) {
            ps.setInt(1, id);
            ps.setString(2, sellerUuid.toString());
            ps.setLong(3, createdAt);
            ps.setLong(4, expiresAt);
            return ps.executeUpdate() == 1;
        }
    }

    public void deleteExpired() throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "DELETE FROM market_listings WHERE expires_at < ?")) {
            ps.setLong(1, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }

    public void insertPendingPayout(UUID uuid, long amount, String reason, long timestamp) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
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
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT * FROM market_listings WHERE expires_at > ? ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
            ps.setLong(1, now);
            ps.setInt(2, perPage);
            ps.setInt(3, (page - 1) * perPage);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(fromRow(rs));
                }
            }
        }
        return result;
    }

    public List<MarketListing> getAllActiveListings() throws SQLException {
        List<MarketListing> result = new ArrayList<>();
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT * FROM market_listings WHERE expires_at > ? ORDER BY created_at DESC")) {
            ps.setLong(1, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(fromRow(rs));
                }
            }
        }
        return result;
    }

    public MarketListing getById(int id) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT * FROM market_listings WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? fromRow(rs) : null;
            }
        }
    }

    public int countBySeller(UUID seller) throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT COUNT(*) FROM market_listings WHERE seller_uuid=? AND expires_at > ?")) {
            ps.setString(1, seller.toString());
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public List<MarketListing> getBySeller(UUID seller) throws SQLException {
        List<MarketListing> result = new ArrayList<>();
        try (Connection connection = getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT * FROM market_listings WHERE seller_uuid=? AND expires_at > ? ORDER BY created_at DESC")) {
            ps.setString(1, seller.toString());
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(fromRow(rs));
                }
            }
        }
        return result;
    }

    /**
     * Atomically consumes all pending payouts for a player and returns total.
     */
    public long claimPendingPayouts(UUID uuid) throws SQLException {
        return runInTransaction(connection -> {
            long total = 0L;
            try (PreparedStatement sum = connection.prepareStatement(
                "SELECT COALESCE(SUM(amount), 0) AS total FROM pending_payouts WHERE uuid=?")) {
                sum.setString(1, uuid.toString());
                try (ResultSet rs = sum.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong("total");
                    }
                }
            }
            if (total <= 0L) {
                return 0L;
            }
            try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM pending_payouts WHERE uuid=?")) {
                delete.setString(1, uuid.toString());
                delete.executeUpdate();
            }
            return total;
        });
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