package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Converts the configured PlotBorder database between SQLite and MySQL. */
public final class PlotBorderConvert {
    public static final String PERMISSION = "ethriaplotaddon.plotborder.admin";
    private static final List<String> TYPES = List.of("sqlite", "mysql");
    private final EthriaPlotAddon plugin;

    public PlotBorderConvert(EthriaPlotAddon plugin) { this.plugin = plugin; }

    public boolean execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.getMessageManager().getMessage("no_permission"));
            return true;
        }
        if (args.length != 2) {
            player.sendMessage(plugin.getMessageManager().getComponent("convert_usage",
                    Map.of("usage", getUsage())));
            return true;
        }
        String from = args[0].toLowerCase(Locale.ROOT);
        String to = args[1].toLowerCase(Locale.ROOT);
        if (!TYPES.contains(from) || !TYPES.contains(to) || from.equals(to)) {
            player.sendMessage(plugin.getMessageManager().getComponent("convert_invalid_types"));
            return true;
        }
        try {
            plugin.getPlotBorderDatabase().convertBetween(from, to);
            player.sendMessage(plugin.getMessageManager().getComponent("convert_success", Map.of("from", from, "to", to)));
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "PlotBorder-Datenbankkonvertierung fehlgeschlagen.", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("convert_failed",
                    Map.of("error", exception.getMessage() == null ? "unknown" : exception.getMessage())));
        }
        return true;
    }

    public String getUsage() { return "/plotborder convert <sqlite|mysql> <sqlite|mysql>"; }
}
