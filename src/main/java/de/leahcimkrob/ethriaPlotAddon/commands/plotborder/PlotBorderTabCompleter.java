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
            if (player.hasPermission("ethriaplotaddon.command.plotborder.border.use") && "border".startsWith(prefix)) options.add("border");
            if (player.hasPermission("ethriaplotaddon.command.plotborder.wall.use") && "wall".startsWith(prefix)) options.add("wall");
            if ("help".startsWith(prefix)) options.add("help");
            if (player.hasPermission(PlotBorderConvert.PERMISSION) && "convert".startsWith(prefix)) options.add("convert");
            if (player.hasPermission("ethriaplotaddon.plotborder.config") && "config".startsWith(prefix)) options.add("config");
            if (player.hasPermission("ethriaplotaddon.plotborder.config") && "reload".startsWith(prefix)) options.add("reload");
            if (player.hasPermission(PlotBorderLog.PERMISSION) && "log".startsWith(prefix)) options.add("log");
            if (player.hasPermission(PlotBorderCleanUsed.PERMISSION) && "clean-used".startsWith(prefix)) options.add("clean-used");
            if (player.hasPermission("ethriaplotaddon.plotborder.translations") && "translations".startsWith(prefix)) options.add("translations");
            return options;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("convert")
                && player.hasPermission(PlotBorderConvert.PERMISSION)) {
            return List.of("sqlite", "mysql").stream()
                    .filter(option -> option.startsWith(args[1].toLowerCase(java.util.Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("log")
                && player.hasPermission(PlotBorderLog.PERMISSION)) {
            String prefix = args[1].toLowerCase(java.util.Locale.ROOT);
            return org.bukkit.Bukkit.getOnlinePlayers().stream().map(org.bukkit.entity.Player::getName)
                    .filter(name -> name.toLowerCase(java.util.Locale.ROOT).startsWith(prefix)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("convert")
                && player.hasPermission(PlotBorderConvert.PERMISSION)) {
            return List.of("sqlite", "mysql").stream()
                    .filter(option -> option.startsWith(args[2].toLowerCase(java.util.Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config")
                && player.hasPermission("ethriaplotaddon.plotborder.config")) {
            String prefix = args[1].toLowerCase(java.util.Locale.ROOT);
            return List.of("border", "wall", "permission").stream()
                    .filter(option -> option.startsWith(prefix)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("config")
                && args[1].equalsIgnoreCase("permission")
                && player.hasPermission("ethriaplotaddon.plotborder.config")
                && List.of("border", "wall").stream().anyMatch(option -> option.startsWith(args[2].toLowerCase(java.util.Locale.ROOT)))) {
            return List.of("border", "wall").stream()
                    .filter(option -> option.startsWith(args[2].toLowerCase(java.util.Locale.ROOT))).toList();
        }
        return List.of();
    }
}
