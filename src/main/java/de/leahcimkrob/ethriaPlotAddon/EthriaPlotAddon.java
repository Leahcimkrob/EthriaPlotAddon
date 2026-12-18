package de.leahcimkrob.ethriaPlotAddon;

import de.leahcimkrob.ethriaPlotAddon.commands.SubcommandManager;
import de.leahcimkrob.ethriaPlotAddon.commands.plotborder.PlotBorderTabCompleter;
import de.leahcimkrob.ethriaPlotAddon.config.ConfigManager;
import de.leahcimkrob.ethriaPlotAddon.config.BookConfigManager;
import de.leahcimkrob.ethriaPlotAddon.config.YamlConfigUpdater;
import de.leahcimkrob.ethriaPlotAddon.database.DatabaseManager;
import de.leahcimkrob.ethriaPlotAddon.database.PlotCheckDatabase;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase;
import de.leahcimkrob.ethriaPlotAddon.lang.MessageManager;
import de.leahcimkrob.ethriaPlotAddon.util.DebugLogger;
import de.leahcimkrob.ethriaPlotAddon.util.PlotCountTabCompleter;
import de.leahcimkrob.ethriaPlotAddon.util.TitleUpdateManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;

public class EthriaPlotAddon extends JavaPlugin implements Listener {
    private ConfigManager configManager;
    private BookConfigManager bookConfigManager;
    private MessageManager messageManager;
    private DebugLogger debugLogger;
    private SubcommandManager subcommandManager;
    private TitleUpdateManager titleUpdateManager;
    private DatabaseManager databaseManager;
    private PlotCheckDatabase plotCheckDatabase;
    private PlotBorderDatabase plotBorderDatabase;

    @Override
    public void onEnable() {
        // Plugin startup logic
        getLogger().info("EthriaPlotAddon wird gestartet...");

        try {
            new YamlConfigUpdater(this).updateAll();
        } catch (Exception exception) {
            getLogger().severe("Plugin-YAML-Dateien konnten nicht aktualisiert werden: " + exception.getMessage());
            exception.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Initialisiere Config Manager
        configManager = new ConfigManager(this);
        bookConfigManager = new BookConfigManager(this, configManager.getLanguage());

        databaseManager = new DatabaseManager(this);
        try {
            databaseManager.initialize();
        } catch (Exception exception) {
            getLogger().severe("Datenbank konnte nicht initialisiert werden: " + exception.getMessage());
            exception.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        plotCheckDatabase = new PlotCheckDatabase(this);
        try {
            plotCheckDatabase.initialize();
        } catch (Exception exception) {
            getLogger().severe("PlotCheck-Datenbank konnte nicht initialisiert werden: " + exception.getMessage());
            exception.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        plotBorderDatabase = new PlotBorderDatabase(this);
        try {
            plotBorderDatabase.initialize();
        } catch (Exception exception) {
            getLogger().severe("PlotBorder-Datenbank konnte nicht initialisiert werden: " + exception.getMessage());
            exception.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        refreshPlotBorderTranslations(result -> {
            reloadPlotBorderTranslationsCache();
            if (result.success()) getLogger().info("Minecraft German translation cache updated: "
                    + result.count() + " names for " + result.version() + ".");
            else getLogger().warning("Could not refresh Minecraft German translations: " + result.message());
        });
        getServer().getPluginManager().registerEvents(this, this);

        // Initialisiere Message Manager mit der konfigurierten Sprache
        messageManager = new MessageManager(this, configManager.getLanguage());

        // Initialisiere Debug Logger
        debugLogger = new DebugLogger(this);

        // Initialisiere Subcommand Manager
        subcommandManager = new SubcommandManager(this);

        // Initialisiere Title Update Manager
        titleUpdateManager = new TitleUpdateManager(this);

        // Setze Help-Command nach Initialisierung
        subcommandManager.setHelpCommand();

        // Aktiviere Debug-Modus basierend auf Config
        debugLogger.setEnabled(configManager.isDebugEnabled());

        // Lösche alte debug.log bei Plugin-Start
        if (configManager.isDebugEnabled()) {
            debugLogger.clearLog();
            debugLogger.debug("=== EthriaPlotAddon Debug-Session gestartet ===");
            debugLogger.debug("Debug-Modus aktiviert, alle Debug-Meldungen werden in debug.log geschrieben");
        }

        // Check if PlotSquared is available
        if (getServer().getPluginManager().getPlugin("PlotSquared") == null) {
            getLogger().severe(messageManager.getMessage("plotsquared_not_found"));
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Registriere Command-Aliases aus der Config
        registerCommandAliases();

        // Registriere Tab-Completer für Hauptbefehl
        Objects.requireNonNull(this.getCommand("plotaddon")).setTabCompleter(new PlotCountTabCompleter(messageManager, configManager));
        Objects.requireNonNull(this.getCommand("plotborder")).setTabCompleter(new PlotBorderTabCompleter());

        getLogger().info(messageManager.getMessage("plotsquared_found"));
        getLogger().info(messageManager.getMessage("plugin_enabled"));
    }

    public void reloadPlotBorderTranslationsCache() {
        if (subcommandManager != null) subcommandManager.reloadPlotBorderTranslationsCache();
    }

    @Override
    public void onDisable() {
        if (databaseManager != null) {
            databaseManager.close();
        }
        if (plotCheckDatabase != null) plotCheckDatabase.close();
        if (plotBorderDatabase != null) plotBorderDatabase.close();
        // Cleanup Title Update Manager
        if (titleUpdateManager != null) {
            titleUpdateManager.shutdown();
        }

        // onDisable can run after an early startup failure, before language setup.
        if (messageManager != null) {
            getLogger().info(messageManager.getMessage("plugin_disabled"));
        } else {
            getLogger().info("EthriaPlotAddon wurde deaktiviert.");
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (plotCheckDatabase != null) plotCheckDatabase.markJoin(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (plotCheckDatabase != null) plotCheckDatabase.markQuit(event.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Accept main command, plugin.yml alias, and dynamic aliases
        String commandName = command.getName().toLowerCase();

        if (!commandName.equals("plotaddon") && !commandName.equals("plotcount") && !commandName.equals("plotborder") && !commandName.equals("rand") &&
            !configManager.hasAlias(commandName)) {
            return false;
        }

        // Check if sender is player
        if (!(sender instanceof Player)) {
            sender.sendMessage(messageManager.getMessage("player_only"));
            return true;
        }

        Player player = (Player) sender;

        if (commandName.equals("plotborder") || commandName.equals("rand")) {
            if (args.length == 0) {
                return subcommandManager.executeSubcommand("plotborder", player, new String[]{"help"});
            }
            if (args[0].equalsIgnoreCase("translations")) {
                return subcommandManager.executeSubcommand("bordertranslations", sender, Arrays.copyOfRange(args, 1, args.length));
            }
            return subcommandManager.executeSubcommand("plotborder", player, args);
        }

        // Handle built-in alias usage: /plotcount <entity> becomes /plotaddon count <entity>
        if (commandName.equals("plotcount")) {
            return subcommandManager.executeSubcommand("count", player, args);
        }

        // Handle dynamic aliases from config
        if (configManager.hasAlias(commandName)) {
            String targetSubcommand = configManager.getAliasTarget(commandName);
            if (targetSubcommand != null) {
                return subcommandManager.executeSubcommand(targetSubcommand, player, args);
            }
        }

        // Handle main command: /plotaddon <subcommand>
        if (args.length == 0) {
            // Zeige Hilfe wenn keine Argumente
            return subcommandManager.executeSubcommand("help", player, new String[0]);
        }

        String subCommand = args[0].toLowerCase();
        String[] subArgs = Arrays.copyOfRange(args, 1, args.length);

        // Delegiere an SubcommandManager
        if (subcommandManager.hasSubcommand(subCommand)) {
            return subcommandManager.executeSubcommand(subCommand, player, subArgs);
        } else {
            // Unbekannter Subcommand - zeige Hilfe
            return subcommandManager.executeSubcommand("help", player, new String[0]);
        }
    }

    public void refreshPlotBorderTranslations(Consumer<TranslationRefreshResult> callback) {
        refreshPlotBorderTranslations(false, callback);
    }

    public void refreshPlotBorderTranslations(boolean force, Consumer<TranslationRefreshResult> callback) {
        String version = getServer().getMinecraftVersion();
        try {
            if (!force) {
            if (version.equals(plotBorderDatabase.getTranslationVersion())) {
                callback.accept(new TranslationRefreshResult(true, plotBorderDatabase.getTranslations().size(), version, "Cache ist aktuell"));
                return;
            }
            }
        } catch (Exception exception) {
            getLogger().log(Level.FINE, "Could not inspect cached translation version", exception);
        }
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
                String manifest = httpGet(client, "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
                com.google.gson.JsonObject manifestJson = com.google.gson.JsonParser.parseString(manifest).getAsJsonObject();
                String versionUrl = null;
                for (com.google.gson.JsonElement element : manifestJson.getAsJsonArray("versions")) {
                    com.google.gson.JsonObject entry = element.getAsJsonObject();
                    if (version.equals(entry.get("id").getAsString())) {
                        versionUrl = entry.get("url").getAsString();
                        break;
                    }
                }
                if (versionUrl == null) throw new IllegalStateException("Minecraft-Version " + version + " fehlt im Mojang-Manifest");
                com.google.gson.JsonObject versionJson = com.google.gson.JsonParser.parseString(httpGet(client, versionUrl)).getAsJsonObject();
                String assetIndexUrl = versionJson.getAsJsonObject("assetIndex").get("url").getAsString();
                com.google.gson.JsonObject assetIndex = com.google.gson.JsonParser.parseString(httpGet(client, assetIndexUrl)).getAsJsonObject();
                com.google.gson.JsonObject languageAsset = assetIndex.getAsJsonObject("objects").getAsJsonObject("minecraft/lang/de_de.json");
                if (languageAsset == null) throw new IllegalStateException("de_de.json fehlt im Minecraft-Asset-Index");
                String hash = languageAsset.get("hash").getAsString();
                String languageUrl = "https://resources.download.minecraft.net/" + hash.substring(0, 2) + "/" + hash;
                String languageJson = httpGet(client, languageUrl);
                Map<String, String> translations = new HashMap<>();
                com.google.gson.JsonObject language = com.google.gson.JsonParser.parseString(languageJson).getAsJsonObject();
                language.entrySet().forEach(translation -> {
                    if ((translation.getKey().startsWith("block.minecraft.") || translation.getKey().startsWith("item.minecraft."))
                            && translation.getValue().isJsonPrimitive()) {
                        translations.put(translation.getKey(), translation.getValue().getAsString());
                    }
                });
                if (translations.isEmpty()) throw new IllegalStateException("de_de.json enthält keine Block- oder Itemnamen");
                plotBorderDatabase.replaceTranslations(translations, version);
                TranslationRefreshResult result = new TranslationRefreshResult(true, translations.size(), version, "");
                getServer().getScheduler().runTask(this, () -> callback.accept(result));
            } catch (Exception exception) {
                getLogger().log(Level.WARNING, "Minecraft German translations could not be refreshed", exception);
                TranslationRefreshResult result = new TranslationRefreshResult(false, 0, version, exception.getMessage());
                getServer().getScheduler().runTask(this, () -> callback.accept(result));
            }
        });
    }

    private String httpGet(HttpClient client, String url) throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new java.io.IOException("HTTP " + response.statusCode() + " for " + url);
        }
        return response.body();
    }

    public record TranslationRefreshResult(boolean success, int count, String version, String message) { }

    /**
     * Lädt die Konfiguration neu (für ReloadCommand)
     */
    public void reloadConfigs() {
        configManager.reloadConfig();
        messageManager.setLanguage(configManager.getLanguage());
        bookConfigManager.setLanguage(configManager.getLanguage());
        if (subcommandManager != null) subcommandManager.reloadAddonConfigs();

        // Re-register aliases after config reload
        registerCommandAliases();
    }

    public void registerCommandAliases() {
        try {
            Set<String> aliases = configManager.getAllAliases();
            if (!aliases.isEmpty()) {
                for (String alias : aliases) {
                    String targetSubcommand = configManager.getAliasTarget(alias);
                    if (targetSubcommand != null && !targetSubcommand.trim().isEmpty()) {
                        registerDynamicCommand(alias.trim(), targetSubcommand.trim());
                    }
                }
                getLogger().info("Registrierte " + aliases.size() + " Command-Aliases: " + String.join(", ", aliases));
            }
        } catch (Exception e) {
            getLogger().warning("Fehler beim Registrieren der Command-Aliases: " + e.getMessage());
        }
    }

    private void registerDynamicCommand(String alias, String targetSubcommand) {
        try {
            // Create a command that delegates to plotaddon with the specific subcommand
            org.bukkit.command.Command aliasCommand = new org.bukkit.command.Command(alias) {
                @Override
                public boolean execute(org.bukkit.command.CommandSender sender, String commandLabel, String[] args) {
                    String[] targetArgs = targetSubcommand.trim().split("\\s+");
                    String[] newArgs = new String[targetArgs.length + args.length];
                    System.arraycopy(targetArgs, 0, newArgs, 0, targetArgs.length);
                    System.arraycopy(args, 0, newArgs, targetArgs.length, args.length);

                    // Multi-word targets such as "plotborder border" name a
                    // registered subcommand followed by its arguments.
                    if (targetArgs.length > 1 && subcommandManager.hasSubcommand(targetArgs[0])) {
                        if (!(sender instanceof Player player)) {
                            sender.sendMessage(messageManager.getMessage("player_only"));
                            return true;
                        }
                        return subcommandManager.executeSubcommand(targetArgs[0], player,
                                Arrays.copyOfRange(newArgs, 1, newArgs.length));
                    }

                    return onCommand(sender, getCommand("plotaddon"), "plotaddon", newArgs);
                }

                @Override
                public java.util.List<String> tabComplete(org.bukkit.command.CommandSender sender, String commandLabel, String[] args) {
                    String[] targetArgs = targetSubcommand.trim().split("\\s+");
                    if (targetArgs[0].equalsIgnoreCase("plotborder")) {
                        if (targetArgs.length > 1) return java.util.List.of();
                        return new PlotBorderTabCompleter().onTabComplete(sender, getCommand("plotborder"), commandLabel, args);
                    }
                    // Delegate to our TabCompleter with modified args
                    String[] newArgs = new String[targetArgs.length + args.length];
                    System.arraycopy(targetArgs, 0, newArgs, 0, targetArgs.length);
                    System.arraycopy(args, 0, newArgs, targetArgs.length, args.length);

                    PlotCountTabCompleter tabCompleter = new PlotCountTabCompleter(messageManager, configManager);
                    return tabCompleter.onTabComplete(sender, getCommand("plotaddon"), "plotaddon", newArgs);
                }
            };

            // Set properties
            aliasCommand.setDescription("Alias für /plotaddon " + targetSubcommand);
            aliasCommand.setUsage("/" + alias + " [args...]");
            // Keine Standard-Permission - wird durch Subcommand geprüft

            // Register the command
            getServer().getCommandMap().register("ethriaplotaddon", aliasCommand);

        } catch (Exception e) {
            getLogger().warning("Fehler beim Registrieren des Alias '" + alias + "': " + e.getMessage());
        }
    }

    // Getter für andere Klassen
    public ConfigManager getConfigManager() {
        return configManager;
    }

    public BookConfigManager getBookConfigManager() {
        return bookConfigManager;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public PlotCheckDatabase getPlotCheckDatabase() { return plotCheckDatabase; }

    public PlotBorderDatabase getPlotBorderDatabase() { return plotBorderDatabase; }

    public MessageManager getMessageManager() {
        return messageManager;
    }

    /**
     * Getter für DebugLogger
     */
    public DebugLogger getDebugLogger() {
        return debugLogger;
    }

    /**
     * Getter für TitleUpdateManager
     */
    public TitleUpdateManager getTitleUpdateManager() {
        return titleUpdateManager;
    }
}
