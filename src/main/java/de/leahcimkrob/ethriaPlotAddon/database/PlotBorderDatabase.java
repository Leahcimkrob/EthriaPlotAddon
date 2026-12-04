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

    private void createTable() throws SQLException {
        String id = mysql ? "BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";
        String text = mysql ? "VARCHAR(255)" : "TEXT";
        String table = "CREATE TABLE IF NOT EXISTS plotborder_border ("
                + "id " + id + ","
                + "blockname " + text + " NOT NULL,"
                + "permission " + text + " NOT NULL"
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
                    + "permission " + text + " NOT NULL"
                    + ")" + (mysql ? " ENGINE=InnoDB" : ""));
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
        ensureOpen();
        String sql = "INSERT INTO plotborder_border(blockname, permission) VALUES(?,?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, blockName);
            statement.setString(2, permission);
            statement.executeUpdate();
        }
    }

    public synchronized void updateBorderPermission(long id, String permission) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE plotborder_border SET permission = ? WHERE id = ?")) {
            statement.setString(1, permission);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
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

    public synchronized void deleteWall(long id) throws SQLException {
        deleteEntry("plotborder_wall", id);
    }

    public synchronized List<BorderEntry> getWalls() throws SQLException {
        return getEntries("plotborder_wall");
    }

    private void addEntry(String table, String blockName, String permission) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO " + table + "(blockname, permission) VALUES(?,?)")) {
            statement.setString(1, blockName);
            statement.setString(2, permission);
            statement.executeUpdate();
        }
    }

    private void updateEntryPermission(String table, long id, String permission) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + table + " SET permission = ? WHERE id = ?")) {
            statement.setString(1, permission);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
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
        String query = "SELECT b.id, b.blockname, b.permission, p.once, p.description "
                + "FROM " + table + " b "
                + "LEFT JOIN plotborder_permissions p ON p.permission = b.permission "
                + "ORDER BY COALESCE(p.sort_order, 2147483647) ASC, b.blockname COLLATE NOCASE ASC, b.id ASC";
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(query)) {
            while (rows.next()) {
                result.add(new BorderEntry(rows.getLong("id"), rows.getString("blockname"),
                        rows.getString("permission"), rows.getBoolean("once"), rows.getString("description")));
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
        try (PreparedStatement statement = connection.prepareStatement("UPDATE plotborder_permissions SET permission = ?, description = ? WHERE id = ?")) {
            statement.setString(1, permission);
            statement.setString(2, description == null || description.isBlank() ? null : description.strip());
            statement.setLong(3, id);
            statement.executeUpdate();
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

    public synchronized void togglePermissionOnce(long id) throws SQLException {
        ensureOpen();
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE plotborder_permissions SET once = CASE WHEN once THEN FALSE ELSE TRUE END WHERE id = ?")) {
            statement.setLong(1, id);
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

    public record BorderEntry(long id, String blockName, String permission, boolean once, String description) { }
    public record PermissionEntry(long id, String permission, String displayItem, String description, boolean once, int sortOrder) { }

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
