package de.leahcimkrob.ethriaPlotAddon.gui.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.BorderEntry;
import de.leahcimkrob.ethriaPlotAddon.config.PlotBorderBlockList;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Builds the player and administrator overview inventories for plot border entries. */
public final class PlotBorderOverviewGui {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private final EthriaPlotAddon plugin;
    private final FileConfiguration gui;
    private final PlotBorderBlockList blockList;
    private final NamespacedKey actionKey;
    private final NamespacedKey materialKey;
    private final ButtonFactory buttonFactory;

    public PlotBorderOverviewGui(EthriaPlotAddon plugin, FileConfiguration gui, PlotBorderBlockList blockList, NamespacedKey actionKey,
                                 NamespacedKey materialKey, ButtonFactory buttonFactory) {
        this.plugin = Objects.requireNonNull(plugin);
        this.gui = Objects.requireNonNull(gui);
        this.blockList = Objects.requireNonNull(blockList);
        this.actionKey = Objects.requireNonNull(actionKey);
        this.materialKey = Objects.requireNonNull(materialKey);
        this.buttonFactory = Objects.requireNonNull(buttonFactory);
    }

    public void openAdmin(Player player, List<BorderEntry> borders, int page, String type) {
        int rows = clamp(gui.getInt("overview.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("wall".equals(type) ? "wall_admin_title" : "border_admin_title"));
        int pageSize = (rows - 1) * 9;
        int start = Math.max(0, page) * pageSize;
        for (int i = start; i < Math.min(start + pageSize, borders.size()); i++) {
            BorderEntry entry = borders.get(i);
            Material material = material(entry.blockName());
            if (material == null) material = Material.STONE;
            Material icon = displayIcon(entry.blockName(), material);
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(blockDisplayName(entry.blockName(), material));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String line : plugin.getMessageManager().getRawMessageList("border_admin_item_lore")) {
                if (line.toLowerCase(java.util.Locale.ROOT).contains("shift-left-click: edit price")
                        || line.toLowerCase(java.util.Locale.ROOT).contains("shift-linksklick: preis bearbeiten")) {
                    if (!entry.permission().toLowerCase(java.util.Locale.ROOT).endsWith(".adminshop")) continue;
                }
                lore.add(MINI.deserialize(line
                        .replace("<permission>", escape(entry.permission()))
                        .replace("<price>", entry.price() == null ? "nicht gesetzt" : entry.price().stripTrailingZeros().toPlainString())
                                .replace("<once>", entry.once()
                                ? plugin.getMessageManager().getRawMessage("border_once_yes")
                                : plugin.getMessageManager().getRawMessage("border_once_no"))));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, entry.blockName());
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_entry_id"),
                    PersistentDataType.LONG, entry.id());
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        fillButton(inventory, "add-block", "<green>Block hinzufügen", "add");
        if (page > 0) fillButton(inventory, "previous", "<yellow>Vorherige Seite", "prev:" + (page - 1));
        if (start + pageSize < borders.size()) fillButton(inventory, "next-page", "<yellow>Nächste Seite", "next:" + (page + 1));
        if (page == 0) fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    public void openPlayer(Player player, List<BorderEntry> borders, int page, String type) {
        int rows = clamp(gui.getInt("overview.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("wall".equals(type) ? "wall_player_title" : "border_player_title"));
        List<BorderEntry> permittedBorders = borders.stream()
                .filter(entry -> player.hasPermission("plotborder." + type + ".admin")
                        || player.hasPermission(entry.permission())
                        || (entry.permission().toLowerCase(java.util.Locale.ROOT).endsWith(".adminshop")
                        && entry.price() != null))
                .toList();
        java.util.Set<Long> purchasedIds = new java.util.HashSet<>();
        try {
            for (BorderEntry entry : permittedBorders) {
                if (entry.permission().toLowerCase(java.util.Locale.ROOT).endsWith(".adminshop") && entry.price() != null
                        && plugin.getPlotBorderDatabase().hasPurchase(type, entry.id(), player.getUniqueId())) {
                    purchasedIds.add(entry.id());
                }
            }
        } catch (java.sql.SQLException exception) {
            plugin.getLogger().warning("Plotborder-Kaufstatus konnte nicht für die Lore geladen werden: " + exception.getMessage());
        }
        int pageSize = (rows - 1) * 9;
        int start = Math.max(0, page) * pageSize;
        for (int i = start; i < Math.min(start + pageSize, permittedBorders.size()); i++) {
            BorderEntry entry = permittedBorders.get(i);
            boolean adminShop = entry.permission().toLowerCase(java.util.Locale.ROOT).endsWith(".adminshop");
            boolean bought = purchasedIds.contains(entry.id());
            Material material = material(entry.blockName());
            if (material == null) material = Material.STONE;
            ItemStack item = new ItemStack(displayIcon(entry.blockName(), material));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(blockDisplayName(entry.blockName(), material));
            if (entry.blockName() != null && entry.blockName().contains("[lit=true]")) meta.setEnchantmentGlintOverride(true);
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            if (entry.description() != null && !entry.description().isBlank()) {
                lore.add(MINI.deserialize(plugin.getMessageManager().getRawMessage("border_permission_description")
                        .replace("<description>", entry.description())));
            }
            if (adminShop) {
                String shopDescriptionKey = bought ? "border_shop_purchased_description" : "border_shop_default_description";
                lore.add(MINI.deserialize(plugin.getMessageManager().getRawMessage(shopDescriptionKey)));
            }
            if (adminShop && !bought && entry.price() != null) {
                lore.add(MINI.deserialize(plugin.getMessageManager().getRawMessage("border_shop_price")
                        .replace("<price>", entry.price().stripTrailingZeros().toPlainString())));
            }
            String actionLoreKey = adminShop && !bought && entry.price() != null
                    ? "border_shop_click_to_buy" : "border_item_lore";
            lore.add(MINI.deserialize(plugin.getMessageManager().getRawMessage(actionLoreKey)));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, entry.blockName());
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_entry_id"),
                    PersistentDataType.LONG, entry.id());
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_permission"),
                    PersistentDataType.STRING, entry.permission());
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        if (start > 0) fillButton(inventory, "previous", "<yellow>Vorherige Seite", "player-prev:" + (page - 1));
        if (start + pageSize < permittedBorders.size()) fillButton(inventory, "next-page", "<yellow>Nächste Seite", "player-next:" + (page + 1));
        fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    private void fillButton(Inventory inventory, String button, String defaultName, String action) {
        String path = "button." + button;
        int slot = gui.getInt(path + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        String title = gui.getString(path + ".name", defaultName);
        inventory.setItem(slot, buttonFactory.create(path, title, action));
    }

    private net.kyori.adventure.text.Component component(String key) {
        return MINI.deserialize(plugin.getMessageManager().getRawMessage(key));
    }

    private Material material(String name) {
        int stateStart = name == null ? -1 : name.indexOf('[');
        String baseName = stateStart < 0 ? name : name.substring(0, stateStart);
        Material result = Material.matchMaterial(baseName);
        if (result == null && name != null && name.startsWith("minecraft:")) {
            result = Material.matchMaterial(baseName.substring("minecraft:".length()));
        }
        return result;
    }

    private Material displayIcon(String blockName, Material logicalMaterial) {
        Material patternIcon = blockList.patternIcon(blockName);
        if (patternIcon != null) return patternIcon;
        if (blockName != null && blockName.contains("[lit=true]")) return logicalMaterial;
        return logicalMaterial.isItem() ? logicalMaterial : Material.STONE;
    }

    private net.kyori.adventure.text.Component materialDisplayName(Material material) {
        return net.kyori.adventure.text.Component.translatable(material.translationKey())
                .color(net.kyori.adventure.text.format.NamedTextColor.WHITE);
    }

    private net.kyori.adventure.text.Component blockDisplayName(String blockId, Material material) {
        net.kyori.adventure.text.Component name = materialDisplayName(material);
        return blockId != null && blockId.contains("[lit=true]")
                ? name.append(net.kyori.adventure.text.Component.text(" (leuchtend)")) : name;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    @FunctionalInterface
    public interface ButtonFactory {
        ItemStack create(String path, String title, String action);
    }
}
