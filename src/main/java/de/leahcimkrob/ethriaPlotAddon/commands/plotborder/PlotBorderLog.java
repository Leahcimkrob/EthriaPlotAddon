package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.PurchaseLogEntry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;
import org.bukkit.Material;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.ArrayList;

/** Displays PlotBorder shop purchases and usage timestamps for a player. */
public final class PlotBorderLog {
    public static final String PERMISSION = "ethriaplotaddon.plotborder.log";
    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss[.S][.SS][.SSS]");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int ROWS_PER_PAGE = 10;
    private final EthriaPlotAddon plugin;

    public PlotBorderLog(EthriaPlotAddon plugin) { this.plugin = plugin; }

    public boolean execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.getMessageManager().getMessage("no_permission"));
            return true;
        }
        if ((args.length < 1 || args.length > 2) || args[0].isBlank()) {
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_log_usage"));
            return true;
        }
        int page = 0;
        if (args.length == 2) {
            try { page = Math.max(0, Integer.parseInt(args[1])); }
            catch (NumberFormatException exception) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_log_usage"));
                return true;
            }
        }
        try {
            List<PurchaseLogEntry> entries = plugin.getPlotBorderDatabase().getPurchaseLog(args[0]);
            int totalRows = entries.stream().mapToInt(entry -> entry.used() ? 2 : 1).sum();
            int pageCount = Math.max(1, (int) Math.ceil(totalRows / (double) ROWS_PER_PAGE));
            page = Math.min(page, pageCount - 1);
            player.sendMessage(message("plotborder_log_top", Map.of("name", args[0], "page", String.valueOf(page + 1), "pages", String.valueOf(pageCount))));
            List<LogRow> rows = new ArrayList<>();
            for (PurchaseLogEntry entry : entries) {
                if (entry.used()) rows.add(row(player, "plotborder_log_used", entry.datetimeUsed(), entry.blockName()));
                rows.add(row(player, "plotborder_log_buy", entry.datetimeBuy(), entry.blockName()));
            }
            int headerActionWidth = visibleLength(plugin.getMessageManager().getRawMessage("plotborder_log_action"));
            int rowActionWidth = Math.max(headerActionWidth,
                    rows.stream().mapToInt(row -> visibleLength(row.action())).max().orElse(0)) + 2;
            int dateWidth = Math.max(visibleLength(plugin.getMessageManager().getRawMessage("plotborder_log_date")),
                    rows.stream().mapToInt(row -> visibleLength(row.date())).max().orElse(0));
            int timeWidth = Math.max(visibleLength(plugin.getMessageManager().getRawMessage("plotborder_log_time")),
                    rows.stream().mapToInt(row -> visibleLength(row.time())).max().orElse(0));
            player.sendMessage(message("plotborder_log_header", Map.of(
                    "action", padRight(plugin.getMessageManager().getRawMessage("plotborder_log_action"), headerActionWidth),
                    "date", padRight(plugin.getMessageManager().getRawMessage("plotborder_log_date"), dateWidth),
                    "time", padRight(plugin.getMessageManager().getRawMessage("plotborder_log_time"), timeWidth),
                    "block", plugin.getMessageManager().getRawMessage("plotborder_log_block"))));
            int skip = page * ROWS_PER_PAGE;
            int shown = 0;
            for (LogRow row : rows) {
                if (skip > 0) { skip--; continue; }
                if (shown >= ROWS_PER_PAGE) break;
                player.sendMessage(message("plotborder_log_row", Map.of(
                        "action", padRight(row.action(), rowActionWidth),
                        "date", padRight(row.date(), dateWidth),
                        "time", padRight(row.time(), timeWidth),
                        "block", row.block())));
                shown++;
            }
            if (entries.isEmpty()) player.sendMessage(plugin.getMessageManager().getComponent("plotborder_log_empty", Map.of("name", args[0])));
            if (pageCount > 1) {
                if (page > 0) player.sendMessage(link("plotborder_log_previous", args[0], page - 1));
                if (page + 1 < pageCount) player.sendMessage(link("plotborder_log_next", args[0], page + 1));
            }
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Plotborder-Kauflog konnte nicht geladen werden", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
        }
        return true;
    }

    private Component message(String key, Map<String, String> replacements) {
        return plugin.getMessageManager().getComponent(key, replacements, false);
    }

    private Component link(String key, String name, int page) {
        return message(key, Map.of("name", name)).clickEvent(ClickEvent.runCommand("/plotborder log " + name + " " + page));
    }

    private LogRow row(Player player, String actionKey, String timestamp, String blockName) {
        String action = plugin.getMessageManager().getRawMessage(actionKey);
        LocalDateTime dateTime = parse(timestamp);
        if (dateTime == null) {
            return new LogRow(action, timestamp == null ? "" : timestamp, "", localizedBlockName(player, blockName));
        }
        return new LogRow(action, dateTime.format(DATE), dateTime.format(TIME), localizedBlockName(player, blockName));
    }

    private String padRight(String value, int width) {
        return value + " ".repeat(Math.max(0, width - visibleLength(value)));
    }

    private int visibleLength(String value) {
        return value.codePointCount(0, value.length());
    }

    private String localizedBlockName(Player player, String blockName) {
        if (blockName == null || blockName.isBlank()) return "unbekannt";
        Material material = Material.matchMaterial(blockName);
        if (material == null && blockName.startsWith("minecraft:")) {
            material = Material.matchMaterial(blockName.substring("minecraft:".length()));
        }
        if (material == null) return blockName;

        String configuredLanguage = plugin.getConfigManager().getLanguage().replace('_', '-');
        Locale locale = Locale.forLanguageTag(configuredLanguage);
        if (locale.getLanguage().equalsIgnoreCase("de")) try {
            String germanName = plugin.getPlotBorderDatabase().getTranslations().get(material.translationKey());
            if (germanName != null && !germanName.isBlank()) return germanName;
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.FINE, "Minecraft-Materialübersetzung für Plotborder-Log konnte nicht geladen werden", exception);
        }
        return material.name().toLowerCase(locale).replace('_', ' ');
    }

    private LocalDateTime parse(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.replace('T', ' ');
        try { return LocalDateTime.parse(normalized, INPUT); }
        catch (RuntimeException ignored) {
            try { return java.sql.Timestamp.valueOf(normalized).toLocalDateTime(); }
            catch (RuntimeException ignoredAgain) { return null; }
        }
    }

    private record LogRow(String action, String date, String time, String block) { }
}
