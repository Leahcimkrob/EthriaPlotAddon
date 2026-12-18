package de.leahcimkrob.ethriaPlotAddon.database;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Connection and schema initialization for the plot border catalog. */
public final class PlotBorderDatabase implements AutoCloseable {
    private final JavaPlugin plugin;
    private Connection connection;
    private boolean mysql;

    public PlotBorderDatabase(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public synchronized void initialize() throws Exception {
        close();
        File settingsFile = new File(plugin.getDataFolder(), "database/plotborder_db.yml");
        if (!settingsFile.exists()) plugin.saveResource("database/plotborder_db.yml", false);
        FileConfiguration settings = YamlConfiguration.loadConfiguration(settingsFile);
        String type = settings.getString("type", "sqlite").trim().toLowerCase(Locale.ROOT);
        if (!type.equals("sqlite") && !type.equals("mysql")) {
            throw new IllegalArgumentException("database/plotborder_db.yml: type must be sqlite or mysql");
        }
        mysql = type.equals("mysql");
        connection = mysql ? openMysql(settings) : openSqlite(settings);
        createTable();
        plugin.getLogger().info("PlotBorder database ready (" + type + ", table: plotborder_border).");
    }

    private Connection openSqlite(FileConfiguration settings) throws SQLException {
        String configured = settings.getString("sqlite.file", "database/plotborder.db");
        File file = new File(configured);
        if (!file.isAbsolute()) file = new File(plugin.getDataFolder(), configured);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new SQLException("Could not create SQLite directory: " + parent);
        }
        return DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
    }

    private Connection openMysql(FileConfiguration settings) throws SQLException {
        return MySqlDatabase.open(settings.getString("mysql.host", "localhost"),
                settings.getInt("mysql.port", 3306), settings.getString("mysql.database", "global_ethriaaddon_plotborder"),
                settings.getString("mysql.username", "minecraft"), settings.getString("mysql.password", ""),
                settings.getBoolean("mysql.useSSL", false));
    }

    public synchronized void convertBetween(String from, String to) throws SQLException {
        ensureOpen();
        boolean sourceIsMysql = from.equalsIgnoreCase("mysql");
        boolean destinationIsMysql = to.equalsIgnoreCase("mysql");
        if (sourceIsMysql == destinationIsMysql) throw new SQLException("Source and destination database types must differ.");
        if (destinationIsMysql != mysql) throw new SQLException("Destination type must match the active PlotBorder database.");
        File settingsFile = new File(plugin.getDataFolder(), "database/plotborder_db.yml");
        FileConfiguration settings = YamlConfiguration.loadConfiguration(settingsFile);
        PlotBorderDatabase source = new PlotBorderDatabase(plugin);
        source.mysql = sourceIsMysql;
        source.connection = source.mysql ? source.openMysql(settings) : source.openSqlite(settings);
        try (source; Statement sourceStatement = source.connection.createStatement()) {
            source.createTable();
            createTable();
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                for (String table : List.of("plotborder_border", "plotborder_wall", "plotborder_permissions", "plotborder_translations", "plotborder_buy")) {
                    int copied = 0;
                    try (Statement delete = connection.createStatement()) {
                        delete.executeUpdate("DELETE FROM " + table);
                    }
                    try (ResultSet rows = sourceStatement.executeQuery("SELECT * FROM " + table)) {
                        var metadata = rows.getMetaData();
                        int columns = metadata.getColumnCount();
                        List<String> columnNames = new ArrayList<>();
                        for (int i = 1; i <= columns; i++) columnNames.add(metadata.getColumnName(i));
                        String placeholders = String.join(",", java.util.Collections.nCopies(columns, "?"));
                        String insertSql = "INSERT INTO " + table + "(" + String.join(",", columnNames)
                                + ") VALUES(" + placeholders + ")";
                        try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                            while (rows.next()) {
                                for (int i = 1; i <= columns; i++) insert.setObject(i, rows.getObject(i));
                                insert.addBatch();
                                copied++;
                            }
                            insert.executeBatch();
                        }
                    }
                    plugin.getLogger().info("PlotBorder-Konvertierung: " + copied + " Datensätze aus " + table + " übernommen.");
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        }
    }

    private void createTable() throws SQLException {
        String id = mysql ? "BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";
        String text = mysql ? "VARCHAR(255)" : "TEXT";
        String price = "DECIMAL(19,4)";
        String table = "CREATE TABLE IF NOT EXISTS plotborder_border ("
                + "id " + id + ","
                + "blockname " + text + " NOT NULL,"
                + "permission " + text + " NOT NULL,"
                + "price " + price
                + ")" + (mysql ? " ENGINE=InnoDB" : "");
        try (Statement statement = connection.createStatement()) {
            statement.execute(table);
            statement.execute("CREATE TABLE IF NOT EXISTS plotborder_permissions ("
                    + "id " + id + ","
                    + "permission " + text + " NOT NULL UNIQUE,"
                    + "display_item " + (mysql ? "LONGTEXT" : "TEXT") + ","
                    + "description " + (mysql ? "TEXT" : "TEXT") + ","
                    + "once BOOLEAN NOT NULL DEFAULT FALSE,"
                    + "sort_order INTEGER NOT NULL DEFAULT 0"
                    + ")" + (mysql ? " ENGINE=InnoDB" : ""));
            statement.execute("CREATE TABLE IF NOT EXISTS plotborder_wall ("
                    + "id " + id + ","
                    + "blockname " + text + " NOT NULL,"
                    + "permission " + text + " NOT NULL,"
                    + "price " + price
                    + ")" + (mysql ? " ENGINE=InnoDB" : ""));
            statement.execute("CREATE TABLE IF NOT EXISTS plotborder_buy ("
                    + "id " + id + ","
                    + "block_type " + (mysql ? "VARCHAR(16)" : "TEXT") + " NOT NULL,"
                    + "block_id BIGINT NOT NULL,"
                    + "player_uuid " + (mysql ? "VARCHAR(36)" : "TEXT") + " NOT NULL,"
                    + "player_name " + (mysql ? "VARCHAR(16)" : "TEXT") + " NOT NULL,"
                    + "datetimebuy " + (mysql ? "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP" : "TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP") + ","
                    + "used BOOLEAN NOT NULL DEFAULT FALSE,"
                    + "datetimeused " + (mysql ? "TIMESTAMP NULL" : "TEXT NULL")
                    + ")" + (mysql ? " ENGINE=InnoDB" : ""));
            ensureBuyColumn(statement, "datetimebuy", mysql ? "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP" : "TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP");
            ensureBuyColumn(statement, "used", "BOOLEAN NOT NULL DEFAULT FALSE");
            ensureBuyColumn(statement, "datetimeused", mysql ? "TIMESTAMP NULL" : "TEXT NULL");
            ensureBlockPriceColumn(statement, "plotborder_border");
            ensureBlockPriceColumn(statement, "plotborder_wall");
            ensurePermissionOnceColumn(statement);
            ensurePermissionDescriptionColumn(statement);
            statement.execute("CREATE TABLE IF NOT EXISTS plotborder_translations ("
                    + "translation_key " + (mysql ? "VARCHAR(255)" : "TEXT") + " PRIMARY KEY,"
                    + "german_name " + (mysql ? "VARCHAR(512)" : "TEXT") + " NOT NULL"
                    + ")" + (mysql ? " ENGINE=InnoDB" : ""));
        }
    }

    private void ensurePermissionDescriptionColumn(Statement statement) throws SQLException {
        try {
            statement.execute("ALTER TABLE plotborder_permissions ADD COLUMN description TEXT");
        } catch (SQLException exception) {
            String message = exception.getMessage();
            if (message == null || !(message.toLowerCase(Locale.ROOT).contains("duplicate")
                    || message.toLowerCase(Locale.ROOT).contains("already exists"))) throw exception;
        }
    }

    private void ensurePermissionOnceColumn(Statement statement) throws SQLException {
        try {
            statement.execute("ALTER TABLE plotborder_permissions ADD COLUMN once BOOLEAN NOT NULL DEFAULT FALSE");
        } catch (SQLException exception) {
            String message = exception.getMessage();
            if (message == null || !(message.toLowerCase(Locale.ROOT).contains("duplicate")
                    || message.toLowerCase(Locale.ROOT).contains("already exists"))) throw exception;
        }
    }

    private void ensureBlockPriceColumn(Statement statement, String table) throws SQLException {
        try {
            statement.execute("ALTER TABLE " + table + " ADD COLUMN price DECIMAL(19,4)");
        } catch (SQLException exception) {
            String message = exception.getMessage();
            if (message == null || !(message.toLowerCase(Locale.ROOT).contains("duplicate")
                    || message.toLowerCase(Locale.ROOT).contains("already exists"))) throw exception;
        }
    }

    private void ensureBuyColumn(Statement statement, String column, String definition) throws SQLException {
        try {
            statement.execute("ALTER TABLE plotborder_buy ADD COLUMN " + column + " " + definition);
        } catch (SQLException exception) {
            String message = exception.getMessage();
            if (message == null || !(message.toLowerCase(Locale.ROOT).contains("duplicate")
                    || message.toLowerCase(Locale.ROOT).contains("already exists"))) throw exception;
        }
    }

    public synchronized void replaceTranslations(java.util.Map<String, String> translations) throws SQLException {
        ensureOpen();
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement delete = connection.createStatement()) {
            delete.executeUpdate("DELETE FROM plotborder_translations");
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO plotborder_translations(translation_key, german_name) VALUES(?,?)")) {
                for (var entry : translations.entrySet()) {
                    insert.setString(1, entry.getKey());
                    insert.setString(2, entry.getValue());
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }

    public synchronized java.util.Map<String, String> getTranslations() throws SQLException {
        ensureOpen();
        java.util.Map<String, String> translations = new java.util.HashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT translation_key, german_name FROM plotborder_translations")) {
            while (rows.next()) {
                String key = rows.getString("translation_key");
                if (!key.equals("__minecraft_version__")) translations.put(key, rows.getString("german_name"));
            }
        }
        return translations;
    }

    public synchronized String getTranslationVersion() throws SQLException {
        ensureOpen();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT german_name FROM plotborder_translations WHERE translation_key = '__minecraft_version__'")) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    public synchronized void replaceTranslations(java.util.Map<String, String> translations, String version) throws SQLException {
        java.util.Map<String, String> versioned = new java.util.HashMap<>(translations);
        versioned.put("__minecraft_version__", version);
        replaceTranslations(versioned);
    }

    public synchronized void addBorder(String blockName, String permission) throws SQLException {
        addEntry("plotborder_border", blockName, permission);
    }

    public synchronized void updateBorderPermission(long id, String permission) throws SQLException {
        updateEntryPermission("plotborder_border", id, permission);
    }

    public synchronized void updateBorderPrice(long id, java.math.BigDecimal price) throws SQLException {
        updateEntryPrice("plotborder_border", id, price);
    }

    public synchronized void deleteBorder(long id) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM plotborder_border WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    public synchronized List<BorderEntry> getBorders() throws SQLException {
        return getEntries("plotborder_border");
    }

    public synchronized void addWall(String blockName, String permission) throws SQLException {
        addEntry("plotborder_wall", blockName, permission);
    }

    public synchronized void updateWallPermission(long id, String permission) throws SQLException {
        updateEntryPermission("plotborder_wall", id, permission);
    }

    public synchronized void updateWallPrice(long id, java.math.BigDecimal price) throws SQLException {
        updateEntryPrice("plotborder_wall", id, price);
    }

    private void updateEntryPrice(String table, long id, java.math.BigDecimal price) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE " + table + " SET price = ? WHERE id = ?")) {
            if (price == null) statement.setNull(1, java.sql.Types.DECIMAL);
            else statement.setBigDecimal(1, price);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    public synchronized void deleteWall(long id) throws SQLException {
        deleteEntry("plotborder_wall", id);
    }

    public synchronized List<BorderEntry> getWalls() throws SQLException {
        return getEntries("plotborder_wall");
    }

    private void addEntry(String table, String blockName, String permission) throws SQLException {
        ensureOpen();
        java.math.BigDecimal price = isAdminshopPermission(permission) ? defaultAdminshopPrice() : null;
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO " + table + "(blockname, permission, price) VALUES(?,?,?)")) {
            statement.setString(1, blockName);
            statement.setString(2, permission);
            if (price == null) statement.setNull(3, Types.DECIMAL);
            else statement.setBigDecimal(3, price);
            statement.executeUpdate();
        }
    }

    private void updateEntryPermission(String table, long id, String permission) throws SQLException {
        ensureOpen();
        boolean adminshop = isAdminshopPermission(permission);
        java.math.BigDecimal defaultPrice = adminshop ? defaultAdminshopPrice() : null;
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + table + " SET permission = ?, price = "
                        + (adminshop ? "COALESCE(price, ?)" : "NULL") + " WHERE id = ?")) {
            statement.setString(1, permission);
            if (adminshop) {
                if (defaultPrice == null) statement.setNull(2, Types.DECIMAL);
                else statement.setBigDecimal(2, defaultPrice);
                statement.setLong(3, id);
            } else statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    private boolean isAdminshopPermission(String permission) {
        return permission != null && permission.toLowerCase(Locale.ROOT).endsWith(".adminshop");
    }

    private java.math.BigDecimal defaultAdminshopPrice() {
        File defaultsFile = new File(plugin.getDataFolder(), "addons/Plotborders/defaultPermission.yml");
        if (!defaultsFile.exists()) plugin.saveResource("addons/Plotborders/defaultPermission.yml", false);
        FileConfiguration defaults = YamlConfiguration.loadConfiguration(defaultsFile);
        Object value = defaults.get("plotborder.defaultprice");
        if (!(value instanceof Number)) {
            try (var resource = plugin.getResource("addons/Plotborders/defaultPermission.yml")) {
                if (resource != null) {
                    FileConfiguration bundledDefaults = YamlConfiguration.loadConfiguration(
                            new java.io.InputStreamReader(resource, java.nio.charset.StandardCharsets.UTF_8));
                    value = bundledDefaults.get("plotborder.defaultprice");
                }
            } catch (java.io.IOException exception) {
                plugin.getLogger().warning("Adminshop-Standardpreis konnte nicht gelesen werden: " + exception.getMessage());
            }
        }
        if (!(value instanceof Number number)) return null;
        java.math.BigDecimal price = new java.math.BigDecimal(number.toString());
        return price.signum() >= 0 ? price : null;
    }

    private void deleteEntry(String table, long id) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + table + " WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    private List<BorderEntry> getEntries(String table) throws SQLException {
        ensureOpen();
        List<BorderEntry> result = new ArrayList<>();
        String query = "SELECT b.id, b.blockname, b.permission, b.price, p.once, p.description "
                + "FROM " + table + " b "
                + "LEFT JOIN plotborder_permissions p ON p.permission = b.permission "
                + "ORDER BY COALESCE(p.sort_order, 2147483647) ASC, LOWER(b.blockname) ASC, b.id ASC";
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(query)) {
            while (rows.next()) {
                result.add(new BorderEntry(rows.getLong("id"), rows.getString("blockname"),
                        rows.getString("permission"), rows.getBigDecimal("price"), rows.getBoolean("once"), rows.getString("description")));
            }
        }
        return result;
    }

    public synchronized List<PermissionEntry> getPermissions() throws SQLException {
        ensureOpen();
        List<PermissionEntry> result = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT id, permission, display_item, description, once, sort_order FROM plotborder_permissions ORDER BY sort_order ASC, id ASC")) {
            while (rows.next()) result.add(new PermissionEntry(rows.getLong("id"), rows.getString("permission"),
                    rows.getString("display_item"), rows.getString("description"), rows.getBoolean("once"), rows.getInt("sort_order")));
        }
        return result;
    }

    public synchronized long addPermission(String permission, int sortOrder) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO plotborder_permissions(permission, display_item, description, sort_order) VALUES(?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, permission);
            statement.setString(2, null);
            statement.setString(3, null);
            statement.setInt(4, sortOrder);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        }
    }

    public synchronized void updatePermission(long id, String permission, String description) throws SQLException {
        ensureOpen();
        String oldPermission;
        try (PreparedStatement select = connection.prepareStatement(
                "SELECT permission FROM plotborder_permissions WHERE id = ?")) {
            select.setLong(1, id);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) throw new SQLException("PlotBorder permission entry not found: " + id);
                oldPermission = row.getString("permission");
            }
        }

        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE plotborder_permissions SET permission = ?, description = ? WHERE id = ?")) {
                update.setString(1, permission);
                update.setString(2, description == null || description.isBlank() ? null : description.strip());
                update.setLong(3, id);
                update.executeUpdate();
            }
            for (String table : List.of("plotborder_border", "plotborder_wall")) {
                try (PreparedStatement updateBlocks = connection.prepareStatement(
                        "UPDATE " + table + " SET permission = ? WHERE permission = ?")) {
                    updateBlocks.setString(1, permission);
                    updateBlocks.setString(2, oldPermission);
                    updateBlocks.executeUpdate();
                }
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }

    public synchronized long addPermission(String permission, String description, int sortOrder) throws SQLException {
        long id = addPermission(permission, sortOrder);
        try (PreparedStatement statement = connection.prepareStatement("UPDATE plotborder_permissions SET description = ? WHERE id = ?")) {
            statement.setString(1, description == null || description.isBlank() ? null : description.strip());
            statement.setLong(2, id);
            statement.executeUpdate();
        }
        return id;
    }

    public synchronized long addPermission(String permission, String description, boolean once, int sortOrder) throws SQLException {
        long id = addPermission(permission, description, sortOrder);
        try (PreparedStatement statement = connection.prepareStatement("UPDATE plotborder_permissions SET once = ? WHERE id = ?")) {
            statement.setBoolean(1, once);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
        return id;
    }

    public synchronized boolean hasPurchase(String blockType, long blockId, java.util.UUID playerId) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM plotborder_buy WHERE block_type = ? AND block_id = ? AND player_uuid = ? AND used = FALSE LIMIT 1")) {
            statement.setString(1, blockType);
            statement.setLong(2, blockId);
            statement.setString(3, playerId.toString());
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    public synchronized boolean consumePurchase(String blockType, long blockId, java.util.UUID playerId) throws SQLException {
        ensureOpen();
        Long purchaseId = null;
        try (PreparedStatement select = connection.prepareStatement(
                "SELECT id FROM plotborder_buy WHERE block_type = ? AND block_id = ? AND player_uuid = ? AND used = FALSE ORDER BY id ASC LIMIT 1")) {
            select.setString(1, blockType);
            select.setLong(2, blockId);
            select.setString(3, playerId.toString());
            try (ResultSet row = select.executeQuery()) {
                if (row.next()) purchaseId = row.getLong(1);
            }
        }
        if (purchaseId == null) return false;
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE plotborder_buy SET used = TRUE, datetimeused = CURRENT_TIMESTAMP WHERE id = ? AND used = FALSE")) {
            update.setLong(1, purchaseId);
            return update.executeUpdate() > 0;
        }
    }

    public synchronized void recordPurchase(String blockType, long blockId, java.util.UUID playerId,
                                            String playerName) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO plotborder_buy(block_type, block_id, player_uuid, player_name, datetimebuy, used, datetimeused) VALUES(?,?,?,?,CURRENT_TIMESTAMP,FALSE,NULL)")) {
            statement.setString(1, blockType);
            statement.setLong(2, blockId);
            statement.setString(3, playerId.toString());
            statement.setString(4, playerName);
            statement.executeUpdate();
        }
    }

    public synchronized List<PurchaseLogEntry> getPurchaseLog(String playerName) throws SQLException {
        ensureOpen();
        List<PurchaseLogEntry> entries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT block_type, block_id, player_uuid, player_name, datetimebuy, used, datetimeused, "
                        + "CASE WHEN block_type = 'wall' THEN (SELECT blockname FROM plotborder_wall WHERE id = block_id) "
                        + "ELSE (SELECT blockname FROM plotborder_border WHERE id = block_id) END AS block_name "
                        + "FROM plotborder_buy WHERE LOWER(player_name) = LOWER(?) "
                        + "ORDER BY used DESC, datetimeused DESC, datetimebuy DESC, id DESC")) {
            statement.setString(1, playerName);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) entries.add(new PurchaseLogEntry(rows.getString("block_type"),
                        rows.getLong("block_id"), rows.getString("player_uuid"), rows.getString("player_name"),
                        rows.getString("datetimebuy"), rows.getBoolean("used"), rows.getString("datetimeused"),
                        rows.getString("block_name")));
            }
        }
        return entries;
    }

    /** Deletes used shop records whose usage timestamp is more than 30 days old. */
    public synchronized int deleteUsedPurchasesOlderThan30Days() throws SQLException {
        ensureOpen();
        String cutoff = mysql
                ? "datetimeused < CURRENT_TIMESTAMP - INTERVAL 30 DAY"
                : "datetime(datetimeused) < datetime('now', '-30 days')";
        try (Statement statement = connection.createStatement()) {
            return statement.executeUpdate("DELETE FROM plotborder_buy WHERE used = TRUE AND datetimeused IS NOT NULL AND " + cutoff);
        }
    }

    public synchronized boolean hasAnyPurchase(String blockType, long blockId, java.util.UUID playerId) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM plotborder_buy WHERE block_type = ? AND block_id = ? AND player_uuid = ? AND used = FALSE LIMIT 1")) {
            statement.setString(1, blockType);
            statement.setLong(2, blockId);
            statement.setString(3, playerId.toString());
            try (ResultSet rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    public synchronized void togglePermissionOnce(long id) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE plotborder_permissions SET once = CASE WHEN once THEN FALSE ELSE TRUE END WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    public synchronized void setPermissionOnce(long id, boolean once) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE plotborder_permissions SET once = ? WHERE id = ?")) {
            statement.setBoolean(1, once);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    public synchronized boolean isPermissionOnce(String permission) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT once FROM plotborder_permissions WHERE permission = ?")) {
            statement.setString(1, permission);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() && rows.getBoolean(1);
            }
        }
    }

    public synchronized void deletePermission(long id) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM plotborder_permissions WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    public synchronized void updatePermissionDisplayItem(long id, String displayItem) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE plotborder_permissions SET display_item = ? WHERE id = ?")) {
            statement.setString(1, displayItem);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    public synchronized void updatePermissionSortOrder(long id, int sortOrder) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE plotborder_permissions SET sort_order = ? WHERE id = ?")) {
            statement.setInt(1, sortOrder);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    private void ensureOpen() throws SQLException {
        if (connection == null || connection.isClosed()) throw new SQLException("PlotBorder database is not initialized.");
    }

    public record BorderEntry(long id, String blockName, String permission, java.math.BigDecimal price, boolean once, String description) { }
    public record PermissionEntry(long id, String permission, String displayItem, String description, boolean once, int sortOrder) { }
    public record PurchaseLogEntry(String blockType, long blockId, String playerUuid, String playerName,
                                   String datetimeBuy, boolean used, String datetimeUsed, String blockName) { }

    @Override
    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException exception) {
                plugin.getLogger().warning("Could not close PlotBorder database: " + exception.getMessage());
            } finally {
                connection = null;
            }
        }
    }
}
