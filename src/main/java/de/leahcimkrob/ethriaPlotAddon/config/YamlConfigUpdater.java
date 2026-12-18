package de.leahcimkrob.ethriaPlotAddon.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Adds missing values from bundled YAML resources to the plugin data folder. */
public final class YamlConfigUpdater {
    private final JavaPlugin plugin;

    public YamlConfigUpdater(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void updateAll() throws Exception {
        java.net.URL codeLocation = plugin.getClass().getProtectionDomain().getCodeSource().getLocation();
        File codeFile = new File(codeLocation.toURI());
        if (codeFile.isDirectory()) {
            try (var paths = Files.walk(codeFile.toPath())) {
                paths.filter(path -> path.toString().endsWith(".yml"))
                        .map(codeFile.toPath()::relativize)
                        .map(Path::toString)
                        .map(path -> path.replace(File.separatorChar, '/'))
                        .forEach(path -> {
                            try { update(path); }
                            catch (Exception exception) { throw new YamlUpdateException(exception); }
                        });
            }
        } else try (JarFile jar = new JarFile(codeFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (!entry.isDirectory() && entry.getName().endsWith(".yml")) update(entry.getName());
            }
        }
    }

    private static final class YamlUpdateException extends RuntimeException {
        private YamlUpdateException(Exception cause) { super(cause); }
    }

    private void update(String resourcePath) throws Exception {
        File target = new File(plugin.getDataFolder(), resourcePath);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Could not create config directory " + parent);
        }
        FileConfiguration configured = YamlConfiguration.loadConfiguration(target);
        boolean created = !target.exists();
        try (InputStream stream = plugin.getResource(resourcePath)) {
            if (stream == null) return;
            FileConfiguration bundled = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            boolean changed = mergeMissing(configured, bundled, "");
            if (created) changed = true;
            if (changed) configured.save(target);
        }
    }

    private boolean mergeMissing(FileConfiguration configured, FileConfiguration bundled, String parentPath) {
        boolean changed = false;
        for (String key : bundled.getKeys(false)) {
            String path = parentPath.isEmpty() ? key : parentPath + "." + key;
            if (!configured.contains(path)) {
                configured.set(path, bundled.get(path));
                changed = true;
            } else if (bundled.isConfigurationSection(path)) {
                ConfigurationSection section = configured.getConfigurationSection(path);
                if (section == null) continue;
                changed |= mergeSection(configured, bundled, path);
            } else if (bundled.isList(path)) {
                List<?> current = configured.getList(path);
                List<?> defaults = bundled.getList(path);
                if (current == null || defaults == null) continue;
                List<Object> merged = new ArrayList<>(current);
                boolean listChanged = false;
                for (Object value : defaults) {
                    if (!merged.contains(value)) {
                        merged.add(value);
                        listChanged = true;
                    }
                }
                if (listChanged) {
                    configured.set(path, merged);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private boolean mergeSection(FileConfiguration configured, FileConfiguration bundled, String path) {
        boolean changed = false;
        ConfigurationSection defaults = bundled.getConfigurationSection(path);
        if (defaults == null) return false;
        for (String child : defaults.getKeys(false)) {
            String childPath = path + "." + child;
            if (!configured.contains(childPath)) {
                configured.set(childPath, bundled.get(childPath));
                changed = true;
            } else if (bundled.isConfigurationSection(childPath)) {
                changed |= mergeSection(configured, bundled, childPath);
            } else if (bundled.isList(childPath)) {
                List<?> current = configured.getList(childPath);
                List<?> defaultValues = bundled.getList(childPath);
                if (current == null || defaultValues == null) continue;
                List<Object> merged = new ArrayList<>(current);
                boolean listChanged = false;
                for (Object value : defaultValues) {
                    if (!merged.contains(value)) {
                        merged.add(value);
                        listChanged = true;
                    }
                }
                if (listChanged) {
                    configured.set(childPath, merged);
                    changed = true;
                }
            }
        }
        return changed;
    }
}
