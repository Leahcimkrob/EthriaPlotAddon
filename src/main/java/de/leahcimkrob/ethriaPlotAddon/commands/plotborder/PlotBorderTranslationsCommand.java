package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.commands.SubcommandExecutor;
import de.leahcimkrob.ethriaPlotAddon.util.PermissionManager;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;

/** Manually refreshes Minecraft's German block name cache. */
public final class PlotBorderTranslationsCommand implements SubcommandExecutor {
    private final EthriaPlotAddon plugin;

    public PlotBorderTranslationsCommand(EthriaPlotAddon plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean execute(Player player, String[] args) {
        player.sendMessage("§eMinecraft-Übersetzungen werden aktualisiert …");
        plugin.refreshPlotBorderTranslations(true, result -> {
            plugin.reloadPlotBorderTranslationsCache();
            if (player.isOnline()) player.sendMessage(result.success()
                    ? "§aMinecraft-Übersetzungen aktualisiert: " + result.count() + " Namen (" + result.version() + ")."
                    : "§cÜbersetzungen konnten nicht aktualisiert werden: " + result.message());
        });
        return true;
    }

    @Override
    public boolean hasPermission(Player player) {
        return PermissionManager.hasAdminPermission(player);
    }

    @Override
    public boolean hasPermission(CommandSender sender) {
        return sender.hasPermission("ethriaplotaddon.admin.bordertranslations");
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        sender.sendMessage("§eMinecraft-Übersetzungen werden aktualisiert …");
        plugin.refreshPlotBorderTranslations(true, result -> {
            plugin.reloadPlotBorderTranslationsCache();
            sender.sendMessage(result.success()
                    ? "§aMinecraft-Übersetzungen aktualisiert: " + result.count() + " Namen (" + result.version() + ")."
                    : "§cÜbersetzungen konnten nicht aktualisiert werden: " + result.message());
        });
        return true;
    }

    @Override
    public String getDescription() {
        return "Aktualisiert den Cache deutscher Minecraft-Blocknamen";
    }

    @Override
    public String getUsage() {
        return "/plotborder translations";
    }
}
