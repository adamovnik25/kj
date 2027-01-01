package me.axoauction;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;

/**
 * All SQL runs in submission order on one worker thread. Results are queued and executed on the
 * main thread by {@link #drain()}, which also runs during shutdown so no callback is lost.
 */
public final class Database {
    @FunctionalInterface public interface Work<T> { T run(Connection c) throws SQLException; }

    private final AxoAuction plugin;
    private final HikariDataSource source;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "AxoAuction-DB"));
    private final Queue<Runnable> mainQueue = new ConcurrentLinkedQueue<>();

    public Database(AxoAuction plugin) throws SQLException {
        this.plugin = plugin;
        FileConfiguration cfg = plugin.getConfig();
        boolean mysql = cfg.getString("database.type", "sqlite").equalsIgnoreCase("mysql");
        HikariConfig h = new HikariConfig();
        h.setPoolName("AxoAuction");
        if (mysql) {
            h.setDriverClassName("com.mysql.cj.jdbc.Driver");
            h.setJdbcUrl("jdbc:mysql://" + cfg.getString("database.mysql.host") + ":" + cfg.getInt("database.mysql.port")
                    + "/" + cfg.getString("database.mysql.database") + "?useSSL=" + cfg.getBoolean("database.mysql.ssl"));
            h.setUsername(cfg.getString("database.mysql.username"));
            h.setPassword(cfg.getString("database.mysql.password"));
            h.setMaximumPoolSize(Math.max(1, cfg.getInt("database.mysql.pool-size", 5)));
        } else {
            plugin.getDataFolder().mkdirs();
            h.setDriverClassName("org.sqlite.JDBC");
            h.setJdbcUrl("jdbc:sqlite:" + new File(plugin.getDataFolder(), "auctions.db").getAbsolutePath());
            h.setMaximumPoolSize(1);
        }
        source = new HikariDataSource(h);
        String blob = mysql ? "LONGBLOB" : "BLOB";
        try (Connection c = source.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS listings (id VARCHAR(36) PRIMARY KEY, seller VARCHAR(36) NOT NULL, seller_name VARCHAR(16),"
                    + " item " + blob + " NOT NULL, price DOUBLE NOT NULL, created BIGINT, expires BIGINT, state VARCHAR(10) NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS claims (id VARCHAR(36) PRIMARY KEY, owner VARCHAR(36) NOT NULL, item " + blob + ","
                    + " money DOUBLE NOT NULL, reason VARCHAR(32), created BIGINT)");
            s.execute("CREATE TABLE IF NOT EXISTS history (id VARCHAR(36) PRIMARY KEY, seller VARCHAR(36), seller_name VARCHAR(16), buyer VARCHAR(36),"
                    + " buyer_name VARCHAR(16), item " + blob + ", item_key VARCHAR(191), amount INT, price DOUBLE, tax DOUBLE, time BIGINT, seen INT)");
            s.execute("CREATE TABLE IF NOT EXISTS prefs (uuid VARCHAR(36) PRIMARY KEY, sort VARCHAR(20), category VARCHAR(20), search VARCHAR(64))");
            s.execute("CREATE TABLE IF NOT EXISTS favorites (uuid VARCHAR(36), listing VARCHAR(36), PRIMARY KEY (uuid, listing))");
            s.execute("CREATE TABLE IF NOT EXISTS recent (uuid VARCHAR(36), listing VARCHAR(36), time BIGINT, PRIMARY KEY (uuid, listing))");
            for (String index : new String[]{"claims(owner)", "history(seller)", "history(buyer)", "history(item_key)"}) {
                String name = "idx_" + index.replace('(', '_').replace(")", "");
                try { s.execute("CREATE INDEX " + name + " ON " + index); } catch (SQLException alreadyExists) { /* MySQL has no IF NOT EXISTS */ }
            }
            // A crash mid-purchase leaves a reservation behind; no money is recorded, so release it.
            s.execute("UPDATE listings SET state='ACTIVE' WHERE state='RESERVED'");
        }
    }

    public <T> void async(Work<T> work, Consumer<T> onMain, Runnable onError) {
        Runnable job = () -> {
            try (Connection c = source.getConnection()) {
                T result = work.run(c);
                if (onMain != null) mainQueue.add(() -> onMain.accept(result));
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Database operation failed", e);
                if (onError != null) mainQueue.add(onError);
            }
        };
        if (worker.isShutdown()) job.run(); else worker.execute(job);
    }

    public void update(String sql, Object... args) {
        async(c -> exec(c, sql, args), null, null);
    }

    public void drain() {
        Runnable r;
        while ((r = mainQueue.poll()) != null) {
            try { r.run(); } catch (Exception e) { plugin.getLogger().log(Level.SEVERE, "Callback failed", e); }
        }
    }

    public void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) plugin.getLogger().severe("Database queue did not finish in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        drain();
        source.close();
    }

    public static int exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
            return p.executeUpdate();
        }
    }

    public static <T> T transaction(Connection c, Work<T> work) throws SQLException {
        c.setAutoCommit(false);
        try {
            T result = work.run(c);
            c.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(true);
        }
    }

    public static void insertClaim(Connection c, Claim claim) throws SQLException {
        exec(c, "INSERT INTO claims VALUES (?,?,?,?,?,?)", claim.id(), claim.owner().toString(), claim.item(), claim.money(), claim.reason(), claim.created());
    }

    public static List<Listing> loadListings(Connection c) throws SQLException {
        List<Listing> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT * FROM listings")) {
            while (r.next()) {
                try {
                    out.add(new Listing(r.getString("id"), UUID.fromString(r.getString("seller")), r.getString("seller_name"),
                            ItemStack.deserializeBytes(r.getBytes("item")), r.getDouble("price"), r.getLong("created"),
                            r.getLong("expires"), r.getString("state").equals("EXPIRED")));
                } catch (RuntimeException e) {
                    java.util.logging.Logger.getLogger("AxoAuction").log(Level.SEVERE, "Unreadable listing " + r.getString("id") + " (kept in database)", e);
                }
            }
        }
        return out;
    }

    public static List<Claim> loadClaims(Connection c, UUID owner) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT * FROM claims WHERE owner=? ORDER BY created")) {
            p.setString(1, owner.toString());
            try (ResultSet r = p.executeQuery()) {
                List<Claim> out = new ArrayList<>();
                while (r.next()) out.add(new Claim(r.getString("id"), owner, r.getBytes("item"), r.getDouble("money"), r.getString("reason"), r.getLong("created")));
                return out;
            }
        }
    }

    public static List<Sale> loadHistory(Connection c, UUID player) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT * FROM history WHERE seller=? OR buyer=? ORDER BY time DESC LIMIT 450")) {
            p.setString(1, player.toString());
            p.setString(2, player.toString());
            try (ResultSet r = p.executeQuery()) {
                List<Sale> out = new ArrayList<>();
                while (r.next()) {
                    out.add(new Sale(UUID.fromString(r.getString("seller")), r.getString("seller_name"), UUID.fromString(r.getString("buyer")),
                            r.getString("buyer_name"), r.getBytes("item"), r.getString("item_key"), r.getInt("amount"),
                            r.getDouble("price"), r.getDouble("tax"), r.getLong("time")));
                }
                return out;
            }
        }
    }

    /** Returns {average unit price, sample size}. */
    public static double[] averageUnit(Connection c, String itemKey) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT AVG(price/amount), COUNT(*) FROM history WHERE item_key=?")) {
            p.setString(1, itemKey);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? new double[]{r.getDouble(1), r.getInt(2)} : new double[]{0, 0};
            }
        }
    }

    public static PlayerData loadPlayer(Connection c, UUID uuid) throws SQLException {
        PlayerData d = new PlayerData();
        String id = uuid.toString();
        try (PreparedStatement p = c.prepareStatement("SELECT * FROM prefs WHERE uuid=?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    try {
                        d.sort = SortType.valueOf(r.getString("sort"));
                        d.category = Category.valueOf(r.getString("category"));
                    } catch (IllegalArgumentException ignored) { /* renamed constant: keep default */ }
                    d.search = r.getString("search");
                }
            }
        }
        try (PreparedStatement p = c.prepareStatement("SELECT listing FROM favorites WHERE uuid=?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { while (r.next()) d.favorites.add(r.getString(1)); }
        }
        try (PreparedStatement p = c.prepareStatement("SELECT listing FROM recent WHERE uuid=? ORDER BY time DESC LIMIT 45")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { while (r.next()) d.recent.add(r.getString(1)); }
        }
        try (PreparedStatement p = c.prepareStatement("SELECT COALESCE(SUM(price-tax),0), COUNT(*) FROM history WHERE seller=?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { if (r.next()) { d.earned = r.getDouble(1); d.sold = r.getInt(2); } }
        }
        try (PreparedStatement p = c.prepareStatement("SELECT COALESCE(SUM(price),0) FROM history WHERE buyer=?")) {
            p.setString(1, id);
            try (ResultSet r = p.executeQuery()) { if (r.next()) d.spent = r.getDouble(1); }
        }
        d.loaded = true;
        return d;
    }
}
