package de.leahcimkrob.ethriaPlotAddon.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;


public class ConfigManager {
    private final JavaPlugin plugin;
    private FileConfiguration config;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        config = plugin.getConfig();
        appendMissingDefaults();
    }

    private void appendMissingDefaults() {
        try (var resource = plugin.getResource("config.yml")) {
            if (resource == null) return;
            FileConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8));
            boolean changed = mergeDefaults(config, defaults, "");
            // Handle aliases explicitly as command_aliases is a user-managed map:
            // preserve custom targets but add any aliases introduced by the plugin.
            var defaultAliases = defaults.getConfigurationSection("command_aliases");
            if (defaultAliases != null) {
                for (String alias : defaultAliases.getKeys(false)) {
                    String aliasPath = "command_aliases." + alias;
                    if (!config.contains(aliasPath)) {
                        config.set(aliasPath, defaultAliases.get(alias));
                        changed = true;
                    }
                }
            }
            if (changed) {
                plugin.saveConfig();
                plugin.reloadConfig();
                config = plugin.getConfig();
            }
        } catch (Exception exception) {
            plugin.getLogger().warning("Fehlende config.yml-Standardwerte konnten nicht ergänzt werden: "
                    + exception.getMessage());
        }
    }

    private boolean mergeDefaults(ConfigurationSection target, ConfigurationSection defaults, String path) {
        boolean changed = false;
        for (String key : defaults.getKeys(false)) {
            String fullPath = path.isEmpty() ? key : path + "." + key;
            if (defaults.isConfigurationSection(key)) {
                if (!target.isConfigurationSection(fullPath)) {
                    target.createSection(fullPath);
                    changed = true;
                }
                changed |= mergeDefaults(target, defaults.getConfigurationSection(key), fullPath);
            } else if (!target.contains(fullPath)) {
                target.set(fullPath, defaults.get(key));
                changed = true;
            } else if (defaults.isList(key) && target.isList(fullPath)) {
                List<?> existing = target.getList(fullPath, new ArrayList<>());
                List<?> defaultValues = defaults.getList(key, List.of());
                List<Object> merged = new ArrayList<>(existing);
                for (Object value : defaultValues) {
                    if (!merged.contains(value)) {
                        merged.add(value);
                        changed = true;
                    }
                }
                if (changed) target.set(fullPath, merged);
            }
        }
        return changed;
    }

    public void reloadConfig() {
        loadConfig();
    }

    // Sprache
    public String getLanguage() {
        return config.getString("language", "de-de");
    }

    // Command-Aliases (neue Struktur)
    // Gibt den Ziel-Subcommand zurück, auf den ein Alias verweist
    public String getAliasTarget(String alias) {
        return config.getString("command_aliases." + alias);
    }

    // Prüft ob ein Alias existiert
    public boolean hasAlias(String alias) {
        return config.contains("command_aliases." + alias);
    }

    // Gibt alle konfigurierten Aliases zurück
    public Set<String> getAllAliases() {
        if (config.getConfigurationSection("command_aliases") != null) {
            return config.getConfigurationSection("command_aliases").getKeys(false);
        }
        return Set.of();
    }

    // Einstellungen
    public boolean shouldCountInvisible() {
        return config.getBoolean("settings.count_invisible", true);
    }

    public boolean shouldCountFixed() {
        return config.getBoolean("settings.count_fixed", true);
    }

    public boolean shouldIncludeMergedPlots() {
        return config.getBoolean("settings.include_merged_plots", true);
    }

    public int getMaxCountLimit() {
        return config.getInt("settings.max_count_limit", 1000);
    }

    public boolean shouldCountDroppedItems() {
        return config.getBoolean("settings.count_dropped_items", false);
    }

    public boolean isDebugBoundaries() {
        return config.getBoolean("settings.debug_boundaries", false);
    }

    public boolean isDebugEnabled() {
        return config.getBoolean("settings.debug_enabled", false);
    }

    // ActionBar Live-Update Einstellungen
    public int getActionBarUpdateInterval() {
        return config.getInt("settings.actionbar_update_interval", 5);
    }

    public boolean shouldActionBarAutoHide() {
        return config.getBoolean("settings.actionbar_auto_hide", true);
    }
}
