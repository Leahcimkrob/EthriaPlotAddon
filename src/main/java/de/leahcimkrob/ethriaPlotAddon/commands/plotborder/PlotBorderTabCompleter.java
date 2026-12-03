package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/** Tab completion for /plotborder and its /rand alias. */
public final class PlotBorderTabCompleter implements TabCompleter {
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(java.util.Locale.ROOT);
            java.util.ArrayList<String> options = new java.util.ArrayList<>();
            if ("border".startsWith(prefix)) options.add("border");
            if (player.hasPermission("ethriaplotaddon.plotborder.config") && "config".startsWith(prefix)) options.add("config");
            if (player.hasPermission("ethriaplotaddon.admin.bordertranslations") && "translations".startsWith(prefix)) options.add("translations");
            return options;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config")
                && player.hasPermission("ethriaplotaddon.plotborder.config")) {
            String prefix = args[1].toLowerCase(java.util.Locale.ROOT);
            return List.of("border", "permission").stream()
                    .filter(option -> option.startsWith(prefix)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("config")
                && args[1].equalsIgnoreCase("permission")
                && player.hasPermission("ethriaplotaddon.plotborder.config")
                && "border".startsWith(args[2].toLowerCase(java.util.Locale.ROOT))) {
            return List.of("border");
        }
        return List.of();
    }
}
