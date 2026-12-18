package de.leahcimkrob.ethriaPlotAddon.config;

import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Loads block picker allow/block rules and PlotSquared pattern definitions. */
public final class PlotBorderBlockList {
    private final FileConfiguration config;

    public PlotBorderBlockList(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "addons/Plotborders/blocklist.yml");
        if (!file.exists()) plugin.saveResource("addons/Plotborders/blocklist.yml", false);
        config = YamlConfiguration.loadConfiguration(file);
        try (var resource = plugin.getResource("addons/Plotborders/blocklist.yml")) {
            if (resource != null) {
                FileConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(resource, StandardCharsets.UTF_8));
                boolean changed = false;
                for (String key : defaults.getKeys(true)) {
                    if (!defaults.isConfigurationSection(key) && !config.contains(key)) {
                        config.set(key, defaults.get(key));
                        changed = true;
                    }
                }
                if (changed) config.save(file);
            }
        } catch (Exception exception) {
            plugin.getLogger().warning("blocklist.yml-Standardwerte konnten nicht ergänzt werden: " + exception.getMessage());
        }
    }

    /** Pattern names mapped to their picker icon materials. */
    public List<String> patternMaterials() {
        var section = config.getConfigurationSection("patterns");
        return section == null ? List.of() : new ArrayList<>(section.getKeys(false));
    }

    /** Additional block-state variants offered by the plot border picker. */
    public List<String> blockStateVariants() {
        return config.getStringList("block-state-variants").stream()
                .map(String::trim).filter(value -> !value.isEmpty()).toList();
    }

    public Material patternIcon(String patternName) {
        String normalized = normalizePatternName(patternName);
        var patterns = config.getConfigurationSection("patterns");
        if (patterns == null) return null;
        for (String configuredPattern : patterns.getKeys(false)) {
            if (!normalizePatternName(configuredPattern).equals(normalized)) continue;
            String configuredIcon = patterns.getString(configuredPattern);
            Material icon = configuredIcon == null ? null : Material.matchMaterial(configuredIcon);
            return icon != null && icon.isItem() ? icon : null;
        }
        return null;
    }

    private String normalizePatternName(String name) {
        if (name == null) return "";
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("minecraft:")) normalized = normalized.substring("minecraft:".length());
        return normalized;
    }

    public boolean isBlocked(Material material) {
        return config.getStringList("blocked").stream().anyMatch(name -> matchesRule(unescapeYamlRule(name), material));
    }

    public boolean isExplicitlyAllowed(Material material) {
        return config.getStringList("allowed").stream().anyMatch(name -> matchesRule(unescapeYamlRule(name), material));
    }

    public boolean isPatternMaterial(Material material) {
        return patternMaterials().stream().anyMatch(name -> matches(name, material));
    }

    private boolean matches(String configured, Material material) {
        if (configured == null) return false;
        String normalized = configured.trim().toUpperCase(Locale.ROOT);
        String materialName = material.name().toUpperCase(Locale.ROOT);
        String key = material.getKey().toString().toUpperCase(Locale.ROOT);
        return wildcardMatches(normalized, materialName) || wildcardMatches(normalized, key);
    }

    private boolean matchesRule(String rule, Material material) {
        if (rule == null || rule.isBlank()) return false;
        String normalized = rule.trim();
        if (normalized.startsWith("#")) {
            String tagName = normalized.substring(1);
            NamespacedKey tagKey = tagName.contains(":")
                    ? NamespacedKey.fromString(tagName)
                    : NamespacedKey.minecraft(tagName.toLowerCase(Locale.ROOT));
            if (tagKey == null) return false;
            Tag<Material> tag = Bukkit.getTag(Tag.REGISTRY_ITEMS, tagKey, Material.class);
            return tag != null && tag.isTagged(material);
        }
        return matches(normalized, material);
    }

    private String unescapeYamlRule(String rule) {
        if (rule == null || rule.length() < 2 || rule.charAt(0) != '\\') return rule;
        char escaped = rule.charAt(1);
        if (escaped == '#' || escaped == '*') return rule.substring(1);
        return rule;
    }

    private boolean wildcardMatches(String pattern, String value) {
        StringBuilder regex = new StringBuilder("^");
        for (char character : pattern.toCharArray()) {
            if (character == '*') regex.append(".*");
            else if (character == '?') regex.append('.');
            else regex.append(java.util.regex.Pattern.quote(String.valueOf(character)));
        }
        return value.matches(regex.append('$').toString());
    }
}
