package de.leahcimkrob.ethriaPlotAddon.gui.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.PermissionEntry;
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

import java.util.List;
import java.util.Objects;

/** Builds permission management and permission selection inventories. */
public final class PlotBorderPermissionConfigGui {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private final EthriaPlotAddon plugin;
    private final FileConfiguration gui;
    private final NamespacedKey actionKey;
    private final NamespacedKey permissionKey;
    private final NamespacedKey materialKey;
    private final AdminButtonFactory buttonFactory;
    private final DisplayItemFactory displayItemFactory;

    public PlotBorderPermissionConfigGui(EthriaPlotAddon plugin, FileConfiguration gui, NamespacedKey actionKey,
                                         NamespacedKey permissionKey, NamespacedKey materialKey,
                                         AdminButtonFactory buttonFactory, DisplayItemFactory displayItemFactory) {
        this.plugin = Objects.requireNonNull(plugin);
        this.gui = Objects.requireNonNull(gui);
        this.actionKey = Objects.requireNonNull(actionKey);
        this.permissionKey = Objects.requireNonNull(permissionKey);
        this.materialKey = Objects.requireNonNull(materialKey);
        this.buttonFactory = Objects.requireNonNull(buttonFactory);
        this.displayItemFactory = Objects.requireNonNull(displayItemFactory);
    }

    public void openAdmin(Player player, List<PermissionEntry> entries, String type) {
        int rows = clamp(gui.getInt("permission.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("wall".equals(type) ? "wall_permission_admin_title" : "border_permission_admin_title"));
        int perPage = (rows - 1) * 9;
        for (int i = 0; i < Math.min(perPage, entries.size()); i++) {
            PermissionEntry entry = entries.get(i);
            ItemStack item = displayItemFactory.create(entry.displayItem());
            ItemMeta meta = item.getItemMeta();
            String permissionName = "<yellow>" + escape(entry.permission()) + "</yellow>";
            if (entry.once()) {
                String suffix = plugin.getMessageManager().getRawMessage("border_permission_once_suffix");
                permissionName += " " + suffix.replace("<permission>", escape(entry.permission()));
            }
            meta.displayName(MINI.deserialize(permissionName));
            List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>(plugin.getMessageManager().getRawMessageList("border_permission_admin_lore")
                    .stream().map(MINI::deserialize).toList());
            if (entry.description() != null && !entry.description().isBlank()) {
                lore.add(0, MINI.deserialize(plugin.getMessageManager().getRawMessage("border_permission_description")
                        .replace("<description>", entry.description())));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(permissionKey, PersistentDataType.STRING, entry.permission());
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_permission_id"),
                    PersistentDataType.LONG, entry.id());
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
        fillButton(inventory, "add-permission", "<green>Permission hinzufügen", "permission-add");
        fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    public void openSelection(Player player, Material material, List<String> permissions, String selected, int page, String type) {
        int rows = clamp(gui.getInt("permission.rows", 6), 2, 6);
        String titleKey = "wall".equals(type) ? "wall_permission_title" : gui.getString("permission.title-message", "border_permission_title");
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component(titleKey));
        int pageSize = (rows - 1) * 9;
        int start = Math.max(0, page) * pageSize;
        for (int index = 0; index < pageSize && start + index < permissions.size(); index++) {
            String permission = permissions.get(start + index);
            boolean isSelected = permission.equals(selected);
            Material entryMaterial = Material.matchMaterial(gui.getString(isSelected
                    ? "permission.entries.selected-material" : "permission.entries.material",
                    isSelected ? "GREEN_WOOL" : "NAME_TAG"));
            if (entryMaterial == null) entryMaterial = isSelected ? Material.GREEN_WOOL : Material.NAME_TAG;
            ItemStack item = new ItemStack(entryMaterial);
            ItemMeta meta = item.getItemMeta();
            String nameTemplate = gui.getString(isSelected ? "permission.entries.name-selected"
                    : "permission.entries.name-unselected", isSelected ? "<green><permission></green>" : "<yellow><permission></yellow>");
            meta.displayName(MINI.deserialize(nameTemplate.replace("<permission>", escape(permission))));
            String lore = gui.getString(isSelected ? "permission.entries.lore-selected"
                    : "permission.entries.lore-unselected", isSelected ? "<green>Selected" : "<red>Not selected");
            boolean once = false;
            try {
                once = plugin.getPlotBorderDatabase().isPermissionOnce(permission);
            } catch (java.sql.SQLException exception) {
                plugin.getLogger().warning("Permission-Status konnte nicht geladen werden: " + exception.getMessage());
            }
            meta.lore(List.of(MINI.deserialize(lore), MINI.deserialize(once
                    ? "<red>Wird nur einmal vergeben" : "<gray>Wiederverwendbar")));
            meta.getPersistentDataContainer().set(permissionKey, PersistentDataType.STRING, permission);
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, material.name());
            item.setItemMeta(meta);
            inventory.setItem(index, item);
        }
        if (page > 0) fillSharedButton(inventory, "previous", "permission-prev:" + (page - 1));
        fillSharedButton(inventory, "back", "permission-save");
        if (start + pageSize < permissions.size()) fillSharedButton(inventory, "next-page", "permission-next:" + (page + 1));
        player.openInventory(inventory);
    }

    private void fillButton(Inventory inventory, String button, String title, String action) {
        String path = "button." + button;
        int slot = gui.getInt(path + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        inventory.setItem(slot, buttonFactory.create(path, gui.getString(path + ".name", title), action));
    }

    private void fillSharedButton(Inventory inventory, String button, String action) {
        String path = "button." + button;
        int slot = gui.getInt(path + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        String title = gui.getString(path + ".name", "");
        if (title.isBlank()) title = button.equals("back") ? "<red>Zurück / übernehmen" : "<yellow>" + button;
        inventory.setItem(slot, buttonFactory.create(path, title, action));
    }

    private net.kyori.adventure.text.Component component(String key) {
        return MINI.deserialize(plugin.getMessageManager().getRawMessage(key));
    }
    private static String escape(String text) { return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    @FunctionalInterface public interface AdminButtonFactory {
        ItemStack create(String path, String title, String action);
    }
    @FunctionalInterface public interface DisplayItemFactory { ItemStack create(String serialized); }
}
