package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.commands.SubcommandExecutor;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.BorderEntry;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.PermissionEntry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.sql.SQLException;
import java.util.Base64;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Admin GUI for adding plot border materials to the catalog. */
public final class PlotBorderCommand implements SubcommandExecutor, Listener {
    private static final String PERMISSION = "ethriaplotaddon.plotborder.config";
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private final EthriaPlotAddon plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey materialKey;
    private final NamespacedKey permissionKey;
    private final Map<UUID, Material> selectedMaterials = new HashMap<>();
    private final Map<UUID, Integer> blockPickerPages = new HashMap<>();
    private final Map<UUID, Long> editingBorderIds = new HashMap<>();
    private final Map<UUID, String> blockSearchTerms = new HashMap<>();
    private final Map<UUID, Long> editingPermissionIds = new HashMap<>();
    private final Map<UUID, Material> permissionMenuMaterials = new HashMap<>();
    private final Map<UUID, String> selectedPermissions = new HashMap<>();
    private final Map<UUID, String> originalPermissions = new HashMap<>();
    private final java.util.Set<UUID> permissionGuiTransitions = new java.util.HashSet<>();
    private FileConfiguration gui;

    public PlotBorderCommand(EthriaPlotAddon plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "plotborder_action");
        this.materialKey = new NamespacedKey(plugin, "plotborder_material");
        this.permissionKey = new NamespacedKey(plugin, "plotborder_permission");
        loadGui();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void loadGui() {
        File file = new File(plugin.getDataFolder(), "GUIs/plotborderGUI.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            plugin.saveResource("GUIs/plotborderGUI.yml", false);
        }
        gui = YamlConfiguration.loadConfiguration(file);
        try (var resource = plugin.getResource("GUIs/plotborderGUI.yml")) {
            if (resource != null) {
                FileConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(resource, java.nio.charset.StandardCharsets.UTF_8));
                boolean changed = false;
                for (String key : defaults.getKeys(true)) {
                    if (!defaults.isConfigurationSection(key) && !gui.contains(key)) {
                        gui.set(key, defaults.get(key));
                        changed = true;
                    }
                }
                if (changed) gui.save(file);
            }
        } catch (Exception exception) {
            plugin.getLogger().warning("Plotborder-GUI-Defaults konnten nicht ergänzt werden: " + exception.getMessage());
        }
    }

    @Override
    public boolean execute(Player player, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("border")) {
            openPlayerOverview(player, 0);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config") && args[1].equalsIgnoreCase("border")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            openOverview(player, 0);
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("config")
                && args[1].equalsIgnoreCase("permission") && args[2].equalsIgnoreCase("border")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            openPermissionAdmin(player);
            return true;
        }
        player.sendMessage(message("border_admin_usage"));
        return true;
    }

    @Override public boolean hasPermission(Player player) { return player.hasPermission(PERMISSION); }
    @Override public String getDescription() { return "Verwaltet Plotborder-Blöcke"; }
    @Override public String getUsage() { return "/plotborder <border|config border|config permission border>"; }

    public void openOverview(Player player, int page) {
        List<BorderEntry> borders;
        try {
            borders = plugin.getPlotBorderDatabase().getBorders();
        } catch (SQLException exception) {
            plugin.getLogger().warning("Plotborder-Einträge konnten nicht geladen werden: " + exception.getMessage());
            player.sendMessage(message("border_database_error"));
            return;
        }
        int rows = clamp(gui.getInt("overview.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("border_admin_title"));
        int itemSlots = (rows - 1) * 9;
        int start = Math.max(0, page) * itemSlots;
        for (int i = start; i < Math.min(start + itemSlots, borders.size()); i++) {
            BorderEntry entry = borders.get(i);
            Material material = material(entry.blockName());
            if (material == null || !material.isItem()) material = Material.STONE;
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
        meta.displayName(MINI.deserialize("<white>" + escape(entry.blockName()) + "</white>"));
            List<Component> lore = new ArrayList<>();
            for (String line : plugin.getMessageManager().getRawMessageList("border_admin_item_lore")) {
                lore.add(MINI.deserialize(line
                        .replace("<permission>", escape(entry.permission()))
                        .replace("<once>", entry.once() ? plugin.getMessageManager().getRawMessage("border_once_yes")
                                : plugin.getMessageManager().getRawMessage("border_once_no"))));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_entry_id"),
                    PersistentDataType.LONG, entry.id());
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, material.name());
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        fillButton(inventory, "add-block", "<green>Block hinzufügen", "add");
        if (page > 0) fillButton(inventory, "previous", "<yellow>Vorherige Seite", "prev:" + (page - 1));
        if (start + itemSlots < borders.size()) fillButton(inventory, "next-page", "<yellow>Nächste Seite", "next:" + (page + 1));
        if (page == 0) fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    private List<PermissionEntry> configuredPermissions() throws SQLException {
        String prefix = "plotborder.border.";
        List<PermissionEntry> entries = plugin.getPlotBorderDatabase().getPermissions().stream()
                .filter(entry -> entry.permission().startsWith(prefix) && !entry.permission().endsWith(".*"))
                .toList();
        if (!entries.isEmpty()) return entries;
        List<String> configured = plugin.getConfig().getStringList("plotborder.permissions").stream()
                .map(String::trim)
                .filter(value -> value.startsWith(prefix) && !value.endsWith(".*"))
                .distinct().toList();
        int order = 0;
        for (String permission : configured) plugin.getPlotBorderDatabase().addPermission(permission, order++);
        return plugin.getPlotBorderDatabase().getPermissions().stream()
                .filter(entry -> entry.permission().startsWith(prefix) && !entry.permission().endsWith(".*"))
                .toList();
    }

    public void openPermissionAdmin(Player player) {
        List<PermissionEntry> entries;
        try { entries = configuredPermissions(); }
        catch (SQLException exception) {
            player.sendMessage(message("border_database_error"));
            return;
        }
        int rows = clamp(gui.getInt("permission.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("border_permission_admin_title"));
        int perPage = (rows - 1) * 9;
        for (int i = 0; i < Math.min(perPage, entries.size()); i++) {
            PermissionEntry entry = entries.get(i);
            ItemStack item = deserializeDisplayItem(entry.displayItem());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(MINI.deserialize("<yellow>" + escape(entry.permission()) + "</yellow>"));
            meta.lore(plugin.getMessageManager().getRawMessageList("border_permission_admin_lore").stream().map(MINI::deserialize).toList());
            meta.getPersistentDataContainer().set(permissionKey, PersistentDataType.STRING, entry.permission());
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG, entry.id());
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
        fillButton(inventory, "add-permission", "<green>Permission hinzufügen", "permission-add");
        fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    private void openPermissionDialog(Player player, String initial, Long id) {
        editingPermissionIds.put(player.getUniqueId(), id == null ? -1L : id);
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Plotborder-Permission"))
                        .inputs(List.of(DialogInput.text("permission", 300, Component.text("Permission"), true,
                                initial == null ? "plotborder.border." : initial, 128,
                                TextDialogInput.MultilineOptions.create(null, 40))))
                        .canCloseWithEscape(true).build())
                .type(DialogType.confirmation(
                        ActionButton.create(Component.text("Speichern"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) {
                                        String value = response.getText("permission").strip();
                                        if (value.isBlank() || !value.startsWith("plotborder.border.") || value.endsWith(".*")) {
                                            clicker.sendMessage(plugin.getMessageManager().getComponent("border_permission_invalid"));
                                            openPermissionAdmin(clicker);
                                            return;
                                        }
                                        Long editingId = editingPermissionIds.remove(clicker.getUniqueId());
                                        try {
                                            if (editingId != null && editingId >= 0) plugin.getPlotBorderDatabase().updatePermission(editingId, value);
                                            else plugin.getPlotBorderDatabase().addPermission(value, plugin.getPlotBorderDatabase().getPermissions().size());
                                            clicker.sendMessage(plugin.getMessageManager().getComponent("border_permission_saved"));
                                        } catch (SQLException exception) {
                                            plugin.getLogger().warning("Permission konnte nicht gespeichert werden: " + exception.getMessage());
                                            clicker.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
                                        }
                                        openPermissionAdmin(clicker);
                                    }
                                }, ClickCallback.Options.builder().uses(1).build())),
                        ActionButton.create(Component.text("Abbrechen"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) openPermissionAdmin(clicker);
                                }, ClickCallback.Options.builder().uses(1).build())))));
        player.showDialog(dialog);
    }

    public void openPlayerOverview(Player player, int page) {
        List<BorderEntry> borders;
        try {
            borders = plugin.getPlotBorderDatabase().getBorders();
        } catch (SQLException exception) {
            player.sendMessage(message("border_database_error"));
            return;
        }
        int rows = clamp(gui.getInt("overview.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("border_player_title"));
        int itemSlots = (rows - 1) * 9;
        int start = Math.max(0, page) * itemSlots;
        for (int i = start; i < Math.min(start + itemSlots, borders.size()); i++) {
            BorderEntry entry = borders.get(i);
            if (!player.hasPermission(entry.permission())) continue;
            Material material = material(entry.blockName());
            if (material == null || !material.isItem()) material = Material.STONE;
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(MINI.deserialize("<white>" + escape(entry.blockName()) + "</white>"));
            meta.lore(List.of(MINI.deserialize(plugin.getMessageManager().getRawMessage("border_item_lore"))));
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        if (start > 0) fillButton(inventory, "previous", "<yellow>Vorherige Seite", "player-prev:" + (page - 1));
        if (start + itemSlots < borders.size()) fillButton(inventory, "next-page", "<yellow>Nächste Seite", "player-next:" + (page + 1));
        fillButton(inventory, "close", "<red>Schließen", "close");
        player.openInventory(inventory);
    }

    private void openPermissionMenu(Player player, Material material) {
        selectedMaterials.put(player.getUniqueId(), material);
        permissionMenuMaterials.put(player.getUniqueId(), material);
        String original = null;
        try {
            List<BorderEntry> existing = plugin.getPlotBorderDatabase().getBorders();
            for (BorderEntry entry : existing) {
                if (entry.blockName().equalsIgnoreCase(material.getKey().toString())) {
                    original = entry.permission();
                    break;
                }
            }
        } catch (SQLException exception) {
            plugin.getLogger().warning("Vorhandene Plotborder-Permission konnte nicht geladen werden: " + exception.getMessage());
        }
        if (original == null) selectedPermissions.remove(player.getUniqueId());
        else selectedPermissions.put(player.getUniqueId(), original);
        originalPermissions.put(player.getUniqueId(), original);
        openPermissionPage(player, 0);
    }

    private void openPermissionPage(Player player, int page) {
        Material material = permissionMenuMaterials.get(player.getUniqueId());
        if (material == null) return;
        List<String> permissions = getBorderPermissions();
        int rows = clamp(gui.getInt("permission.rows", 6), 2, 6);
        String titleKey = gui.getString("permission.title-message", "border_permission_title");
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component(titleKey));
        List<Integer> entrySlots = java.util.stream.IntStream.range(0, (rows - 1) * 9).boxed().toList();
        int pageSize = entrySlots.size();
        int start = Math.max(0, page) * pageSize;
        for (int index = 0; index < pageSize && start + index < permissions.size(); index++) {
            String permission = permissions.get(start + index);
            boolean selected = permission.equals(selectedPermissions.get(player.getUniqueId()));
            int messageSlot = entrySlots.get(index);
            Material entryMaterial = Material.matchMaterial(selected
                    ? gui.getString("permission.entries.selected-material", "GREEN_WOOL")
                    : gui.getString("permission.entries.material", "NAME_TAG"));
            if (entryMaterial == null) entryMaterial = selected ? Material.GREEN_WOOL : Material.NAME_TAG;
            ItemStack messageItem = new ItemStack(entryMaterial);
            ItemMeta messageMeta = messageItem.getItemMeta();
            String nameTemplate = gui.getString(selected ? "permission.entries.name-selected" : "permission.entries.name-unselected", selected ? "<green><permission></green>" : "<yellow><permission></yellow>");
            messageMeta.displayName(MINI.deserialize(nameTemplate.replace("<permission>", escape(permission))));
            String loreTemplate = gui.getString(selected ? "permission.entries.lore-selected" : "permission.entries.lore-unselected", selected ? "<green>Selected" : "<red>Not selected");
            messageMeta.lore(List.of(MINI.deserialize(loreTemplate)));
            messageMeta.getPersistentDataContainer().set(permissionKey, PersistentDataType.STRING, permission);
            messageMeta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, material.name());
            messageItem.setItemMeta(messageMeta);
            inventory.setItem(messageSlot, messageItem);

        }
        int buttonRow = (rows - 1) * 9;
        if (page > 0) fillSharedButton(inventory, "previous", "permission-prev:" + (page - 1));
        fillSharedButton(inventory, "back", "close");
        if (start + pageSize < permissions.size()) fillSharedButton(inventory, "next-page", "permission-next:" + (page + 1));
        permissionGuiTransitions.add(player.getUniqueId());
        player.openInventory(inventory);
    }

    private List<String> getBorderPermissions() {
        String prefix = "plotborder.border.";
        try {
            // Use the database-backed ordered permission list for both adding and editing a border.
            // configuredPermissions imports the configured defaults into the table only when no
            // border permissions have been stored yet.
            List<String> stored = configuredPermissions().stream()
                    .map(PermissionEntry::permission)
                    .filter(permission -> permission.startsWith(prefix) && !permission.endsWith(".*"))
                    .toList();
            if (!stored.isEmpty()) return stored;
        } catch (SQLException exception) {
            plugin.getLogger().warning("Plotborder-Permissions konnten nicht aus der Datenbank geladen werden: " + exception.getMessage());
        }
        return configuredBorderPermissions(prefix);
    }

    private List<String> configuredBorderPermissions(String prefix) {
        return plugin.getConfig().getStringList("plotborder.permissions").stream()
                .map(String::trim)
                .filter(permission -> permission.startsWith(prefix) && !permission.endsWith(".*"))
                .distinct()
                .toList();
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getView().getTopInventory().getHolder() instanceof PermissionItemSwapHolder holder) {
            int backSlot = permissionItemSwapBackSlot(holder.inventory.getSize());
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                if (event.getRawSlot() == backSlot) {
                    event.setCancelled(true);
                    player.closeInventory();
                } else if (event.getRawSlot() != holder.itemSlot) {
                    event.setCancelled(true);
                }
            } else if (event.getClick().isShiftClick()) {
                event.setCancelled(true);
            }
            return;
        }
        String title = plain(event.getView().title());
        if (title.equals(plain(component("border_admin_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String buttonAction = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
            if ("add".equals(buttonAction)) {
                openBlockPicker(player, 0);
                return;
            }
            if ("close".equals(buttonAction)) {
                player.closeInventory();
                return;
            }
            if (buttonAction != null && buttonAction.startsWith("next:")) {
                openOverview(player, Integer.parseInt(buttonAction.substring(5)));
                return;
            }
            if (buttonAction != null && buttonAction.startsWith("prev:")) {
                openOverview(player, Integer.parseInt(buttonAction.substring(5)));
                return;
            }
            if (event.isShiftClick() && event.isRightClick()) {
                Long id = clicked.getItemMeta().getPersistentDataContainer().get(
                        new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
                if (id != null) {
                    try {
                        plugin.getPlotBorderDatabase().deleteBorder(id);
                        player.sendMessage(plugin.getMessageManager().getComponent("border_admin_deleted"));
                        openOverview(player, 0);
                    } catch (SQLException exception) {
                        plugin.getLogger().warning("Plotborder konnte nicht gelöscht werden: " + exception.getMessage());
                        player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
                    }
                }
                return;
            }
            if (event.isLeftClick()) {
                Long id = clicked.getItemMeta().getPersistentDataContainer().get(
                        new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
                if (id != null) {
                    editingBorderIds.put(player.getUniqueId(), id);
                    Material blockMaterial = material(clicked.getItemMeta().getPersistentDataContainer().get(
                            materialKey, PersistentDataType.STRING));
                    if (blockMaterial == null) {
                        String blockId = plain(clicked.getItemMeta().displayName());
                        blockMaterial = material(blockId);
                    }
                    if (blockMaterial != null) openPermissionMenu(player, blockMaterial);
                    return;
                }
            }
            String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
            if ("add".equals(action)) {
                openBlockPicker(player, 0);
            } else if (action != null && action.startsWith("next:")) {
                openOverview(player, Integer.parseInt(action.substring(5)));
            } else if (action != null && action.startsWith("prev:")) {
                openOverview(player, Integer.parseInt(action.substring(5)));
            } else if ("close".equals(action)) player.closeInventory();
            return;
        }
        if (title.equals(plain(component("border_permission_admin_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack item = event.getCurrentItem();
            int entrySlots = (clamp(gui.getInt("permission.rows", 6), 2, 6) - 1) * 9;
            var data = item != null && item.hasItemMeta()
                    ? item.getItemMeta().getPersistentDataContainer() : null;
            String action = data == null ? null : data.get(actionKey, PersistentDataType.STRING);
            if ("permission-add".equals(action)) {
                openPermissionDialog(player, null, null);
                return;
            }
            if ("close".equals(action)) {
                player.closeInventory();
                return;
            }
            if (event.getSlot() >= entrySlots) return;
            Long id = data == null ? null : data.get(new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG);
            String permission = data == null ? null : data.get(permissionKey, PersistentDataType.STRING);
            if (event.isShiftClick() && event.isLeftClick()) {
                if (id != null && permission != null && id >= 0) openPermissionDialog(player, permission, id);
                return;
            }
            if (id == null || permission == null || id < 0) {
                // Permission entries can be moved only within the GUI; never allow them to escape it.
                if (action != null) return;
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()
                        && cursor.hasItemMeta()
                        && cursor.getItemMeta().getPersistentDataContainer().has(
                        new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG)) {
                    event.getView().getTopInventory().setItem(event.getSlot(), cursor.clone());
                    event.setCursor(null);
                }
                return;
            }
            if (event.isShiftClick() && event.isRightClick()) {
                try {
                    plugin.getPlotBorderDatabase().deletePermission(id);
                    player.sendMessage(plugin.getMessageManager().getComponent("border_permission_deleted"));
                    openPermissionAdmin(player);
                } catch (SQLException exception) {
                    player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
                }
            } else if (event.isRightClick()) {
                openPermissionItemSwap(player, id);
            } else {
                ItemStack cursor = event.getCursor();
                if (cursor == null || cursor.getType().isAir()) {
                    event.setCursor(item.clone());
                    event.getView().getTopInventory().setItem(event.getSlot(), null);
                } else if (cursor.hasItemMeta() && cursor.getItemMeta().getPersistentDataContainer().has(
                        new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG)) {
                    event.getView().getTopInventory().setItem(event.getSlot(), cursor.clone());
                    event.setCursor(item.clone());
                }
            }
            return;
        }
        // Keep configured management buttons responsive if a custom title changes.
        if (event.getClickedInventory() == event.getView().getTopInventory()
                && event.getCurrentItem() != null && event.getCurrentItem().hasItemMeta()) {
            String action = event.getCurrentItem().getItemMeta().getPersistentDataContainer()
                    .get(actionKey, PersistentDataType.STRING);
            if ("add".equals(action)) {
                event.setCancelled(true);
                openBlockPicker(player, 0);
            }
        }
        if (title.equals(plain(component("border_player_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
            if (action != null && action.startsWith("player-next:")) openPlayerOverview(player, Integer.parseInt(action.substring(12)));
            else if (action != null && action.startsWith("player-prev:")) openPlayerOverview(player, Integer.parseInt(action.substring(12)));
            else if ("close".equals(action)) player.closeInventory();
            return;
        }
        if (title.equals(plain(component("border_permission_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack item = event.getCurrentItem();
            if (item == null || !item.hasItemMeta()) return;
            var data = item.getItemMeta().getPersistentDataContainer();
            String action = data.get(actionKey, PersistentDataType.STRING);
            if (action != null && action.startsWith("permission-next:")) {
                openPermissionPage(player, Integer.parseInt(action.substring("permission-next:".length())));
            } else if (action != null && action.startsWith("permission-prev:")) {
                openPermissionPage(player, Integer.parseInt(action.substring("permission-prev:".length())));
            } else if ("close".equals(action)) {
                player.closeInventory();
            } else {
                String permission = data.get(permissionKey, PersistentDataType.STRING);
                if (permission == null) return;
                selectedPermissions.put(player.getUniqueId(), permission);
                openPermissionPage(player, permissionPageFor(permission));
            }
            return;
        }
        if (plain(event.getView().title()).equals(plain(component("border_permission_title")))) {
            return;
        }
        if (plain(event.getView().title()).equals(plain(component("border_block_picker_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack item = event.getCurrentItem();
            if (item == null || !item.hasItemMeta()) return;
            String action = item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
            if (action != null && action.startsWith("picker-next:")) {
                openBlockPicker(player, Integer.parseInt(action.substring(12)));
            } else if (action != null && action.startsWith("picker-prev:")) {
                openBlockPicker(player, Integer.parseInt(action.substring(12)));
            } else if ("picker-search".equals(action)) {
                openBlockSearchDialog(player);
            } else if ("cancel".equals(action)) {
                blockPickerPages.remove(player.getUniqueId());
                blockSearchTerms.remove(player.getUniqueId());
                openOverview(player, 0);
            } else if (item.getItemMeta().getPersistentDataContainer().has(materialKey, PersistentDataType.STRING)) {
                blockPickerPages.remove(player.getUniqueId());
                String materialName = item.getItemMeta().getPersistentDataContainer().get(materialKey, PersistentDataType.STRING);
                Material selected = Material.matchMaterial(materialName);
                if (selected != null) openPermissionMenu(player, selected);
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() == player
                && selectedMaterials.containsKey(player.getUniqueId())
                && event.getClickedInventory() == event.getView().getTopInventory()) {
            event.setCancelled(true);
            ItemStack item = event.getCurrentItem();
            if (item != null && item.getType().isBlock()) openPermissionMenu(player, item.getType());
        }
    }

    private ItemStack deserializeDisplayItem(String serialized) {
        if (serialized != null && !serialized.isBlank()) {
            try {
                ItemStack item = ItemStack.deserializeBytes(Base64.getDecoder().decode(serialized));
                if (item != null && !item.getType().isAir()) return item;
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Gespeichertes Plotborder-Permission-Item ist ungültig: " + exception.getMessage());
            }
        }
        return new ItemStack(Material.NAME_TAG);
    }

    private void openPermissionItemSwap(Player player, long permissionId) {
        int size = 4 * 9;
        int itemSlot = 13;
        PermissionItemSwapHolder holder = new PermissionItemSwapHolder(permissionId, itemSlot);
        Inventory inventory = Bukkit.createInventory(holder, size, component("border_permission_item_title"));
        holder.inventory = inventory;

        ItemStack filler = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        fillerMeta.displayName(MINI.deserialize("<gray> "));
        filler.setItemMeta(fillerMeta);
        for (int slot = 0; slot < size; slot++) inventory.setItem(slot, filler);

        try {
            PermissionEntry entry = plugin.getPlotBorderDatabase().getPermissions().stream()
                    .filter(candidate -> candidate.id() == permissionId).findFirst().orElse(null);
            String serialized = entry == null ? null : entry.displayItem();
            ItemStack stored = serialized == null || serialized.isBlank() ? null
                    : ItemStack.deserializeBytes(Base64.getDecoder().decode(serialized));
            inventory.setItem(itemSlot, stored == null || stored.getType().isAir()
                    ? new ItemStack(Material.PAPER) : stored);
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Plotborder-Permission-Item konnte nicht aus der Datenbank geladen werden.", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
            return;
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Ungültige Kodierung des gespeicherten Permission-Items (ID "
                    + permissionId + "); Slot 13 bleibt leer: " + exception.getMessage());
            inventory.setItem(itemSlot, new ItemStack(Material.PAPER));
        }

        int backSlot = permissionItemSwapBackSlot(size);
        String backName = gui.getString("button.back.name", "<red>Zurück / übernehmen");
        inventory.setItem(backSlot, createConfiguredButton("button.back", backName, "permission-item-back"));
        player.openInventory(inventory);
    }

    private int permissionItemSwapBackSlot(int inventorySize) {
        int configuredSlot = gui.getInt("button.back.slot", inventorySize - 5);
        return configuredSlot >= 0 && configuredSlot < inventorySize
                ? configuredSlot : inventorySize - 5;
    }

    private void savePermissionItemSwap(Player player, PermissionItemSwapHolder holder, Inventory inventory) {
        ItemStack selected = inventory.getItem(holder.itemSlot);
        String serialized = selected == null || selected.getType().isAir() ? null
                : Base64.getEncoder().encodeToString(selected.serializeAsBytes());
        try {
            plugin.getPlotBorderDatabase().updatePermissionDisplayItem(holder.permissionId, serialized);
            if (player.isOnline()) Bukkit.getScheduler().runTask(plugin, () -> openPermissionAdmin(player));
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Plotborder-Permission-Item konnte nicht gespeichert werden (ID "
                            + holder.permissionId + ").", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
        }
    }

    private void openBlockPicker(Player player, int page) {
        int rows = clamp(gui.getInt("block-picker.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("border_block_picker_title"));
        java.util.LinkedHashSet<Material> allowedBlocks = java.util.Arrays.stream(Material.values())
                .filter(Material::isBlock)
                .filter(Material::isItem)
                .filter(material -> material != Material.AIR)
                .filter(this::isAllowedBorderBlock)
                .filter(material -> matchesBlockSearch(player, material))
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        for (String materialName : configuredPatternMaterials()) {
            Material special = material(materialName);
            if (special != null && isAllowedBorderBlock(special) && matchesBlockSearch(player, special)) {
                allowedBlocks.add(special);
            }
        }
        List<Material> blocks = allowedBlocks.stream().sorted(java.util.Comparator.comparing(Material::name)).toList();
        int contentSlots = (rows - 1) * 9;
        int start = Math.max(0, page) * contentSlots;
        for (int i = start; i < Math.min(start + contentSlots, blocks.size()); i++) {
            Material material = blocks.get(i);
            ItemStack item = new ItemStack(blockPickerIcon(material));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(net.kyori.adventure.text.Component.translatable(material.translationKey())
                    .color(net.kyori.adventure.text.format.NamedTextColor.WHITE));
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, material.name());
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        if (page > 0) fillButton(inventory, "previous", "<yellow>Vorherige Seite", "picker-prev:" + (page - 1));
        if (start + contentSlots < blocks.size()) fillButton(inventory, "next-page", "<yellow>Nächste Seite", "picker-next:" + (page + 1));
        fillButton(inventory, "search", "<yellow>Blöcke suchen", "picker-search");
        fillButton(inventory, "close", "<red>Abbrechen", "cancel");
        blockPickerPages.put(player.getUniqueId(), page);
        player.openInventory(inventory);
    }

    private List<String> configuredPatternMaterials() {
        List<String> materials = new ArrayList<>();
        var section = plugin.getConfig().getConfigurationSection("pattern");
        if (section == null) return materials;
        for (String material : section.getKeys(false)) materials.add(material);
        return materials;
    }

    private Material blockPickerIcon(Material material) {
        return switch (material.name()) {
            case "WATER" -> Material.WATER_BUCKET;
            case "LAVA" -> Material.LAVA_BUCKET;
            case "POWDER_SNOW" -> Material.POWDER_SNOW_BUCKET;
            case "AIR" -> Material.BARRIER;
            default -> material;
        };
    }

    private boolean matchesBlockSearch(Player player, Material material) {
        String query = blockSearchTerms.getOrDefault(player.getUniqueId(), "").strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return true;
        return localizedMaterialName(material, player).toLowerCase(Locale.ROOT).contains(query)
                || germanMaterialName(material).toLowerCase(Locale.ROOT).contains(query)
                || material.getKey().toString().toLowerCase(Locale.ROOT).contains(query)
                || pretty(material).toLowerCase(Locale.ROOT).contains(query);
    }

    private void openBlockSearchDialog(Player player) {
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Plotborder-Blöcke suchen"))
                        .inputs(List.of(DialogInput.text("query", 300, Component.text("Name oder Teil des Namens"),
                                true, blockSearchTerms.getOrDefault(player.getUniqueId(), ""), 64,
                                TextDialogInput.MultilineOptions.create(null, 40))))
                        .canCloseWithEscape(true)
                        .build())
                .type(DialogType.confirmation(
                        ActionButton.create(Component.text("Suchen"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) {
                                        blockSearchTerms.put(clicker.getUniqueId(), response.getText("query").strip());
                                        openBlockPicker(clicker, 0);
                                    }
                                }, ClickCallback.Options.builder().uses(1).build())),
                        ActionButton.create(Component.text("Abbrechen"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) openBlockPicker(clicker, 0);
                                }, ClickCallback.Options.builder().uses(1).build())))));
        player.showDialog(dialog);
    }

    private String localizedMaterialName(Material material, Player player) {
        net.kyori.adventure.text.Component translated = net.kyori.adventure.text.Component.translatable(material.translationKey());
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(translated);
    }

    private String germanMaterialName(Material material) {
        String key = material.name().toLowerCase(Locale.ROOT);
        String special = switch (key) {
            case "water" -> "Wasser";
            case "lava" -> "Lava";
            case "air" -> "Luft";
            case "powder_snow" -> "Pulverschnee";
            case "stone" -> "Stein";
            case "cobblestone" -> "Bruchstein";
            case "dirt" -> "Erde";
            case "grass_block" -> "Grasblock";
            case "oak_planks" -> "Eichenholzbretter";
            case "oak_log" -> "Eichenstamm";
            case "glass" -> "Glas";
            case "sand" -> "Sand";
            case "gravel" -> "Kies";
            case "bricks" -> "Ziegelsteine";
            case "snow_block" -> "Schneeblock";
            case "packed_ice" -> "Packeis";
            case "ice" -> "Eis";
            case "obsidian" -> "Obsidian";
            case "bedrock" -> "Grundgestein";
            default -> null;
        };
        if (special != null) return special;
        return java.util.Arrays.stream(key.split("_"))
                .map(this::translateGermanMaterialWord)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    private String translateGermanMaterialWord(String word) {
        return switch (word) {
            case "oak" -> "eichen";
            case "spruce" -> "fichten";
            case "birch" -> "birken";
            case "jungle" -> "tropen";
            case "acacia" -> "akazien";
            case "dark" -> "dunkle";
            case "mangrove" -> "mangroven";
            case "cherry" -> "kirsch";
            case "bamboo" -> "bambus";
            case "crimson" -> "karmesin";
            case "warped" -> "wirr";
            case "planks" -> "holzbretter";
            case "stairs" -> "treppe";
            case "slab" -> "stufe";
            case "stone" -> "stein";
            case "brick", "bricks" -> "ziegel";
            case "sandstone" -> "sandstein";
            case "polished" -> "poliert";
            case "blackstone" -> "schwarzstein";
            case "copper" -> "kupfer";
            case "iron" -> "eisen";
            case "gold" -> "gold";
            case "diamond" -> "diamant";
            case "emerald" -> "smaragd";
            case "netherite" -> "netherit";
            case "block" -> "block";
            case "concrete" -> "beton";
            case "terracotta" -> "terracotta";
            case "wool" -> "wolle";
            case "red" -> "rot";
            case "blue" -> "blau";
            case "green" -> "grün";
            case "white" -> "weiß";
            case "black" -> "schwarz";
            case "yellow" -> "gelb";
            default -> word;
        };
    }

    private boolean isAllowedBorderBlock(Material material) {
        String name = material.name();
        if (name.equals("WATER") || name.equals("LAVA") || name.equals("AIR")
                || name.equals("POWDER_SNOW")) return true;
        if (name.endsWith("_DOOR") || name.endsWith("_TRAPDOOR")
                || name.endsWith("_FENCE") || name.endsWith("_FENCE_GATE")
                || name.endsWith("_SIGN") || name.endsWith("_WALL_SIGN")
                || name.endsWith("_HANGING_SIGN") || name.endsWith("_WALL_HANGING_SIGN")
                || name.equals("BELL") || name.endsWith("_BANNER")
                || name.endsWith("_WALL_BANNER") || name.endsWith("_PANE")
                || name.endsWith("_WALL") || name.equals("CHAIN") || name.endsWith("_CHAIN")
                || name.endsWith("_BED") || name.endsWith("_LANTERN")
                || name.equals("LANTERN") || name.equals("SOUL_LANTERN")
                || name.equals("DAYLIGHT_DETECTOR") || name.endsWith("_CORAL")
                || name.endsWith("_CORAL_FAN") || name.endsWith("_CORAL_WALL_FAN")
                || name.equals("BAMBOO") || name.equals("BAMBOO_SAPLING")
                || name.equals("SHELF") || name.endsWith("_SHELF")
                || name.equals("CONDUIT") || name.equals("SNIFFER_EGG")
                || name.equals("STRUCTURE_BLOCK") || name.equals("STRUCTURE_VOID")
                || name.equals("JIGSAW") || name.contains("SULFUR_SPIKE")
                || name.endsWith("_ROD") || name.endsWith("_PRESSURE_PLATE")
                || name.startsWith("SMALL_AMETHYST_BUD") || name.startsWith("MEDIUM_AMETHYST_BUD")
                || name.startsWith("LARGE_AMETHYST_BUD") || name.equals("AMETHYST_CLUSTER")) return false;
        if (name.contains("COMMAND_BLOCK") || name.equals("CHAIN_COMMAND_BLOCK")
                || name.equals("REPEATING_COMMAND_BLOCK") || name.equals("COMMAND_BLOCK_MINECART")
                || name.equals("TEST_BLOCK") || name.equals("TEST_INSTANCE_BLOCK")
                || name.endsWith("_ANVIL") || name.equals("ANVIL") || name.equals("CHIPPED_ANVIL")
                || name.equals("DAMAGED_ANVIL")) return false;
        if (name.endsWith("_STAIRS") || name.endsWith("_SLAB")) return true;
        if (material.isSolid()) return true;
        return false;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (event.getInventory().getHolder() instanceof PermissionItemSwapHolder holder) {
            savePermissionItemSwap(player, holder, event.getInventory());
            return;
        }
        if (permissionGuiTransitions.remove(player.getUniqueId())) return;
        if (plain(event.getView().title()).equals(plain(component("border_permission_admin_title")))) {
            Inventory inventory = event.getView().getTopInventory();
            ItemStack cursor = player.getItemOnCursor();
            NamespacedKey permissionIdKey = new NamespacedKey(plugin, "plotborder_permission_id");
            if (cursor != null && cursor.hasItemMeta() && cursor.getItemMeta().getPersistentDataContainer()
                    .has(permissionIdKey, PersistentDataType.LONG)) {
                for (int slot = 0; slot < (clamp(gui.getInt("permission.rows", 6), 2, 6) - 1) * 9; slot++) {
                    if (inventory.getItem(slot) == null || inventory.getItem(slot).getType().isAir()) {
                        inventory.setItem(slot, cursor.clone());
                        player.setItemOnCursor(null);
                        break;
                    }
                }
            }
            int order = 0;
            try {
                for (int slot = 0; slot < inventory.getSize(); slot++) {
                    ItemStack item = inventory.getItem(slot);
                    if (item == null || !item.hasItemMeta()) continue;
                    Long id = item.getItemMeta().getPersistentDataContainer().get(
                            new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG);
                    if (id != null && id >= 0) plugin.getPlotBorderDatabase().updatePermissionSortOrder(id, order++);
                }
            } catch (SQLException exception) {
                plugin.getLogger().warning("Plotborder-Permission-Reihenfolge konnte nicht gespeichert werden: " + exception.getMessage());
                player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
            }
            return;
        }
        if (event.getView().getTopInventory() != player.getInventory()
                && plain(event.getView().title()).equals(plain(component("border_admin_title")))) {
            return;
        }
        if (plain(event.getView().title()).equals(plain(component("border_permission_title")))) {
            Material material = permissionMenuMaterials.get(player.getUniqueId());
            String selected = selectedPermissions.get(player.getUniqueId());
            String original = originalPermissions.get(player.getUniqueId());
            if (material != null && selected != null && !selected.equals(original)) {
                try {
                    Long editingId = editingBorderIds.remove(player.getUniqueId());
                    if (editingId != null) plugin.getPlotBorderDatabase().updateBorderPermission(editingId, selected);
                    else plugin.getPlotBorderDatabase().addBorder(material.getKey().toString(), selected, false);
                    player.sendMessage(plugin.getMessageManager().getComponent("border_admin_added"));
                } catch (SQLException exception) {
                    plugin.getLogger().warning("Plotborder konnte nicht gespeichert werden: " + exception.getMessage());
                    player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
                }
            }
            clearPendingSelection(player);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) openOverview(player, 0);
            });
            return;
        }
        if (plain(event.getView().title()).equals(plain(component("border_block_picker_title")))) return;
        if (selectedMaterials.containsKey(player.getUniqueId())) clearPendingSelection(player);
    }

    @EventHandler
    public void onPermissionAdminDrag(InventoryDragEvent event) {
        if (plain(event.getView().title()).equals(plain(component("border_permission_admin_title")))) {
            event.setCancelled(true);
        } else if (event.getView().getTopInventory().getHolder() instanceof PermissionItemSwapHolder holder) {
            if (event.getRawSlots().stream().anyMatch(slot -> slot < event.getView().getTopInventory().getSize()
                    && slot != holder.itemSlot)) event.setCancelled(true);
        }
    }

    private static final class PermissionItemSwapHolder implements InventoryHolder {
        private final long permissionId;
        private final int itemSlot;
        private Inventory inventory;

        private PermissionItemSwapHolder(long permissionId, int itemSlot) {
            this.permissionId = permissionId;
            this.itemSlot = itemSlot;
        }

        @Override public Inventory getInventory() { return inventory; }
    }

    private void clearPendingSelection(Player player) {
        selectedMaterials.remove(player.getUniqueId());
        permissionMenuMaterials.remove(player.getUniqueId());
        blockPickerPages.remove(player.getUniqueId());
        selectedPermissions.remove(player.getUniqueId());
        originalPermissions.remove(player.getUniqueId());
        editingBorderIds.remove(player.getUniqueId());
        permissionGuiTransitions.remove(player.getUniqueId());
    }

    private int permissionPageFor(String permission) {
        List<String> permissions = getBorderPermissions();
        int index = permissions.indexOf(permission);
        if (index < 0) return 0;
        int size = Math.max(9, (clamp(gui.getInt("permission.rows", 6), 2, 6) - 1) * 9);
        return size <= 0 ? 0 : index / size;
    }

    private void fillButton(Inventory inventory, String button, String name, String action) {
        int slot = gui.getInt("button." + button + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        inventory.setItem(slot, createConfiguredButton("button." + button, name, action));
    }

    private void fillSimple(Inventory inventory, int slot, Material material, String name, String action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MINI.deserialize(name));
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        inventory.setItem(slot, item);
    }

    private void fillConfiguredButton(Inventory inventory, String path, String action) {
        int slot = gui.getInt(path + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        Material material = Material.matchMaterial(gui.getString(path + ".material", "PAPER"));
        if (material == null) material = Material.PAPER;
        String name = gui.getString(path + ".name", "<white>Button</white>");
        fillSimple(inventory, slot, material, name, action);
    }

    private void fillSharedButton(Inventory inventory, String button, String action) {
        int slot = gui.getInt("button." + button + ".slot", -1);
        if (slot < 0 || slot >= inventory.getSize()) return;
        String path = "button." + button;
        String title = gui.getString(path + ".name", "");
        if (title.isBlank()) title = button.equals("back") ? "<red>Zurück / übernehmen" : "<yellow>" + button;
        inventory.setItem(slot, createConfiguredButton(path, title, action));
    }

    private ItemStack createConfiguredButton(String path, String title, String action) {
        String headId = gui.getString(path + ".head-database-id", "");
        String itemId = gui.getString(path + ".item-id", "");
        String configuredMaterial = gui.getString(path + ".material", "PAPER");
        Material material = Material.matchMaterial(configuredMaterial);
        if (material == null) material = Material.PAPER;
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MINI.deserialize(title));
        if (!itemId.isBlank()) {
            try { meta.setCustomModelData(Integer.parseInt(itemId)); }
            catch (NumberFormatException ignored) { }
        }
        if (!headId.isBlank()) {
            ItemStack head = createHeadDatabaseItem(headId,
                    gui.getString(path + ".fallback-material", "PLAYER_HEAD"));
            if (head != null) {
                item = head;
                meta = item.getItemMeta();
                meta.displayName(MINI.deserialize(title));
                if (!itemId.isBlank()) {
                    try { meta.setCustomModelData(Integer.parseInt(itemId)); }
                    catch (NumberFormatException ignored) { }
                }
            }
        }
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createHeadDatabaseItem(String headId, String fallbackMaterialName) {
        try {
            org.bukkit.plugin.Plugin headDatabase = Bukkit.getPluginManager().getPlugin("HeadDatabase");
            if (headDatabase != null && headDatabase.isEnabled()) {
                ClassLoader loader = headDatabase.getClass().getClassLoader();
                Class<?> apiClass = loader.loadClass(" me.arcaniax.hdb.api.HeadDatabaseAPI".trim());
                Object api = apiClass.getConstructor().newInstance();
                Object result = apiClass.getMethod("getItemHead", String.class).invoke(api, headId);
                if (result instanceof ItemStack head) return head;
            }
        } catch (ReflectiveOperationException | LinkageError exception) {
            plugin.getLogger().fine("HeadDatabase-Item " + headId + " konnte nicht geladen werden: " + exception.getMessage());
        }
        Material fallback = Material.matchMaterial(fallbackMaterialName);
        if (fallback == null) fallback = Material.PLAYER_HEAD;
        return new ItemStack(fallback);
    }

    private Material material(String blockId) {
        Material material = Material.matchMaterial(blockId);
        if (material == null && blockId != null && blockId.startsWith("minecraft:")) {
            material = Material.matchMaterial(blockId.substring("minecraft:".length()));
        }
        return material;
    }

    private Component component(String key) { return MINI.deserialize(plugin.getMessageManager().getRawMessage(key)); }
    private Component message(String key) { return plugin.getMessageManager().getComponent(key); }
    private static String plain(Component component) { return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component); }
    private static String escape(String text) { return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    private static String pretty(Material material) { return material.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
}
