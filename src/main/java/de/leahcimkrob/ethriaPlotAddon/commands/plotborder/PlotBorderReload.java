package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import org.bukkit.entity.Player;

/** Reloads the language files and PlotBorder addon configuration. */
public final class PlotBorderReload {
    private static final String PERMISSION = "ethriaplotaddon.plotborder.config";
    private final EthriaPlotAddon plugin;

    public PlotBorderReload(EthriaPlotAddon plugin) {
        this.plugin = plugin;
    }

    public boolean execute(Player player) {
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(plugin.getMessageManager().getMessage("no_permission"));
            return true;
        }
        plugin.reloadConfigs();
        player.sendMessage(plugin.getMessageManager().getComponent("config_reloaded"));
        return true;
    }
}
