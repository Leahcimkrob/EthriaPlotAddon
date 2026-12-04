package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Map;

/** Removes used PlotBorder shop records after the 30-day retention period. */
public final class PlotBorderCleanUsed {
    public static final String PERMISSION = "ethriaplotaddon.plotborder.admin";
    private final EthriaPlotAddon plugin;

    public PlotBorderCleanUsed(EthriaPlotAddon plugin) {
        this.plugin = plugin;
    }

    public boolean execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.getMessageManager().getMessage("no_permission"));
            return true;
        }
        if (args.length != 0) {
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_clean_used_usage"));
            return true;
        }
        try {
            int deleted = plugin.getPlotBorderDatabase().deleteUsedPurchasesOlderThan30Days();
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_clean_used_success",
                    Map.of("count", String.valueOf(deleted))));
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Alte verwendete Plotborder-Kaufdaten konnten nicht gelöscht werden", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_clean_used_failed"));
        }
        return true;
    }
}
