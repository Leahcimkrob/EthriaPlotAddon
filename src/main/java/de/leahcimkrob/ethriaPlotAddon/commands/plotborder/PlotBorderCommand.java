package de.leahcimkrob.ethriaPlotAddon.commands.plotborder;

import de.leahcimkrob.ethriaPlotAddon.EthriaPlotAddon;
import de.leahcimkrob.ethriaPlotAddon.commands.SubcommandExecutor;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.BorderEntry;
import de.leahcimkrob.ethriaPlotAddon.database.PlotBorderDatabase.PermissionEntry;
import de.leahcimkrob.ethriaPlotAddon.config.PlotBorderBlockList;
import de.leahcimkrob.ethriaPlotAddon.gui.plotborder.PlotBorderOverviewGui;
import de.leahcimkrob.ethriaPlotAddon.gui.plotborder.PlotBorderPermissionConfigGui;
import de.leahcimkrob.ethriaPlotAddon.gui.shared.ItemSwapGui;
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
import net.kyori.adventure.text.event.ClickEvent;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Admin GUI for adding plot border materials to the catalog. */
public final class PlotBorderCommand implements SubcommandExecutor, Listener {
    private static final String PERMISSION = "ethriaplotaddon.plotborder.config";
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private final EthriaPlotAddon plugin;
    private final ItemSwapGui itemSwapGui;
    private final PlotBorderConvert convertCommand;
    private final PlotBorderReload reloadCommand;
    private final PlotBorderLog logCommand;
    private final PlotBorderCleanUsed cleanUsedCommand;
    private final NamespacedKey actionKey;
    private final NamespacedKey materialKey;
    private final NamespacedKey permissionKey;
    private PlotBorderOverviewGui overviewGui;
    private PlotBorderPermissionConfigGui permissionConfigGui;
    private PlotBorderBlockList blockList;
    private final Map<UUID, Material> selectedMaterials = new HashMap<>();
    private final Map<UUID, String> selectedTypes = new HashMap<>();
    private final Map<UUID, Integer> blockPickerPages = new HashMap<>();
    private final Map<UUID, Long> editingBorderIds = new HashMap<>();
    private final Map<UUID, Long> editingEntryIds = new HashMap<>();
    private final Map<UUID, String> blockSearchTerms = new HashMap<>();
    private Map<String, String> germanTranslations = Map.of();
    private final Map<UUID, Long> editingPermissionIds = new HashMap<>();
    private final Map<UUID, String> permissionMenuBlocks = new HashMap<>();
    private final Map<UUID, String> selectedPermissions = new HashMap<>();
    private final Map<UUID, String> originalPermissions = new HashMap<>();
    private final java.util.Set<UUID> permissionGuiTransitions = new java.util.HashSet<>();
    private final java.util.Set<UUID> pendingOnceBorderChanges = new java.util.HashSet<>();
    private final Map<UUID, PendingPurchase> pendingPurchases = new ConcurrentHashMap<>();
    private FileConfiguration gui;

    public PlotBorderCommand(EthriaPlotAddon plugin) {
        this.plugin = plugin;
        this.itemSwapGui = new ItemSwapGui(plugin);
        this.convertCommand = new PlotBorderConvert(plugin);
        this.reloadCommand = new PlotBorderReload(plugin);
        this.logCommand = new PlotBorderLog(plugin);
        this.cleanUsedCommand = new PlotBorderCleanUsed(plugin);
        this.actionKey = new NamespacedKey(plugin, "plotborder_action");
        this.materialKey = new NamespacedKey(plugin, "plotborder_material");
        this.permissionKey = new NamespacedKey(plugin, "plotborder_permission");
        loadGui();
        this.blockList = new PlotBorderBlockList(plugin);
        reloadGermanTranslations();
        this.overviewGui = createOverviewGui();
        this.permissionConfigGui = createPermissionConfigGui();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void reloadAddonConfigs() {
        loadGui();
        blockList = new PlotBorderBlockList(plugin);
        overviewGui = createOverviewGui();
        permissionConfigGui = createPermissionConfigGui();
        reloadGermanTranslations();
    }

    private void reloadGermanTranslations() {
        try {
            germanTranslations = plugin.getPlotBorderDatabase().getTranslations();
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not load cached Minecraft translations", exception);
            germanTranslations = Map.of();
        }
    }

    public void reloadTranslationsCache() {
        reloadGermanTranslations();
    }

    private PlotBorderOverviewGui createOverviewGui() {
        return new PlotBorderOverviewGui(plugin, gui, blockList, actionKey, materialKey,
                this::createConfiguredButton);
    }

    private PlotBorderPermissionConfigGui createPermissionConfigGui() {
        return new PlotBorderPermissionConfigGui(plugin, gui, actionKey, permissionKey,
                materialKey, this::createConfiguredButton, this::deserializeDisplayItem);
    }

    private void loadGui() {
        File file = new File(plugin.getDataFolder(), "addons/Plotborders/plotborderGUI.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            plugin.saveResource("addons/Plotborders/plotborderGUI.yml", false);
        }
        gui = YamlConfiguration.loadConfiguration(file);
        try (var resource = plugin.getResource("addons/Plotborders/plotborderGUI.yml")) {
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
        if (args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("help"))) {
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_title"));
            if (player.hasPermission("ethriaplotaddon.command.plotborder.border.use")) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_border"));
            }
            if (player.hasPermission("ethriaplotaddon.command.plotborder.wall.use")) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_wall"));
            }
            player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_aliases"));
            if (player.hasPermission(PERMISSION)) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_config"));
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_reload"));
            }
            if (player.hasPermission(PlotBorderConvert.PERMISSION)) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_convert"));
            }
            if (player.hasPermission(PlotBorderCleanUsed.PERMISSION)) {
                player.sendMessage(plugin.getMessageManager().getComponent("plotborder_help_clean_used"));
            }
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            return reloadCommand.execute(player);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("log")) {
            return logCommand.execute(player, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("clean-used")) {
            return cleanUsedCommand.execute(player, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 1 && (args[0].equalsIgnoreCase("buy-confirm") || args[0].equalsIgnoreCase("buy-cancel"))) {
            return handlePurchaseConfirmation(player, args[0].equalsIgnoreCase("buy-confirm") ? "confirm" : "cancel");
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("convert")) {
            return convertCommand.execute(player, java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("border")) {
            if (!player.hasPermission("ethriaplotaddon.command.plotborder.border.use")) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "border");
            openPlayerOverview(player, 0);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("wall")) {
            if (!player.hasPermission("ethriaplotaddon.command.plotborder.wall.use")) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "wall");
            openPlayerOverview(player, 0);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config") && args[1].equalsIgnoreCase("border")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "border");
            openOverview(player, 0);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config") && args[1].equalsIgnoreCase("wall")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "wall");
            openOverview(player, 0);
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("config")
                && args[1].equalsIgnoreCase("permission") && args[2].equalsIgnoreCase("border")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "border");
            openPermissionAdmin(player);
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("config")
                && args[1].equalsIgnoreCase("permission") && args[2].equalsIgnoreCase("wall")) {
            if (!player.hasPermission(PERMISSION)) {
                player.sendMessage(message("no_permission"));
                return true;
            }
            selectedTypes.put(player.getUniqueId(), "wall");
            openPermissionAdmin(player);
            return true;
        }
        player.sendMessage(message("border_admin_usage"));
        return true;
    }

    @Override public boolean hasPermission(Player player) { return player.hasPermission(PERMISSION); }
    @Override public String getDescription() { return "Verwaltet Plotborder-Blöcke"; }
    @Override public String getUsage() { return "/plotborder <border|wall|config border|config wall|config permission border|config permission wall|convert <sqlite|mysql> <sqlite|mysql>>"; }

    public void openOverview(Player player, int page) {
        List<BorderEntry> borders;
        try {
            List<PermissionEntry> permissionEntries = configuredPermissions(type(player));
            Map<String, Integer> permissionOrder = new HashMap<>();
            for (int index = 0; index < permissionEntries.size(); index++) {
                permissionOrder.put(permissionEntries.get(index).permission().toLowerCase(Locale.ROOT), index);
            }
            borders = entriesForType(type(player));
            borders = borders.stream()
                    .sorted(java.util.Comparator
                            .comparingInt((BorderEntry entry) -> permissionOrder.getOrDefault(
                                    entry.permission().toLowerCase(Locale.ROOT), Integer.MAX_VALUE))
                            .thenComparing(entry -> blockSortName(entry.blockName()), String.CASE_INSENSITIVE_ORDER)
                            .thenComparingLong(BorderEntry::id))
                    .toList();
        } catch (SQLException exception) {
            plugin.getLogger().warning("Plotborder-Einträge konnten nicht geladen werden: " + exception.getMessage());
            player.sendMessage(message("border_database_error"));
            return;
        }
        overviewGui.openAdmin(player, borders, page, type(player));
    }

    private String blockSortName(String blockId) {
        Material material = baseMaterial(blockId);
        if (material == null) return blockId == null ? "" : blockId;
        String translated = germanMaterialName(material);
        return translated.isBlank() ? pretty(material) : translated;
    }

    private List<PermissionEntry> configuredPermissions(String type) throws SQLException {
        String prefix = permissionPrefix(type);
        initializeDefaultPermissions();
        return plugin.getPlotBorderDatabase().getPermissions().stream()
                .filter(entry -> entry.permission().startsWith(prefix))
                .toList();
    }

    private void initializeDefaultPermissions() throws SQLException {
        if (!plugin.getPlotBorderDatabase().getPermissions().isEmpty()) return;
        File defaultsFile = new File(plugin.getDataFolder(), "addons/Plotborders/defaultPermission.yml");
        if (!defaultsFile.exists()) plugin.saveResource("addons/Plotborders/defaultPermission.yml", false);
        var defaults = YamlConfiguration.loadConfiguration(defaultsFile);
        List<?> entries = defaults.getList("plotborder.permissions", List.of());
        int order = 0;
        for (Object entry : entries) {
            String permission;
            boolean once = false;
            String description = null;
            if (entry instanceof String value) {
                permission = value.trim();
            } else if (entry instanceof Map<?, ?> values) {
                Object key = values.keySet().stream().findFirst().orElse(null);
                if (key == null) continue;
                permission = key.toString().trim();
                Object optionsObject = values.get(key);
                if (optionsObject instanceof Map<?, ?> options) {
                    Object onceValue = options.get("once");
                    once = onceValue instanceof Boolean bool && bool;
                    Object descriptionValue = options.get("description");
                    if (descriptionValue != null) description = descriptionValue.toString();
                }
            } else {
                continue;
            }
            if (permission.isBlank()) continue;
            var existing = plugin.getPlotBorderDatabase().getPermissions().stream()
                    .filter(saved -> saved.permission().equalsIgnoreCase(permission)).findFirst();
            if (existing.isEmpty()) {
                plugin.getPlotBorderDatabase().addPermission(permission, description, once, order++);
            }
        }
    }

    public void openPermissionAdmin(Player player) {
        List<PermissionEntry> entries;
        try { entries = configuredPermissions(type(player)); }
        catch (SQLException exception) {
            player.sendMessage(message("border_database_error"));
            return;
        }
        permissionConfigGui.openAdmin(player, entries, type(player));
    }

    private void openPermissionDialog(Player player, String initial, String initialDescription, Long id) {
        String permissionPrefix = permissionPrefix(type(player));
        editingPermissionIds.put(player.getUniqueId(), id == null ? -1L : id);
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Plotborder-Permission"))
                        .inputs(List.of(DialogInput.text("permission", 300, Component.text("Permission"), true,
                                initial == null ? permissionPrefix : initial, 128,
                                TextDialogInput.MultilineOptions.create(null, 40)),
                                DialogInput.text("description", 300,
                                        Component.empty(), false,
                                        initialDescription == null ? "" : initialDescription, 256,
                                        TextDialogInput.MultilineOptions.create(null, 40))))
                        .canCloseWithEscape(true).build())
                .type(DialogType.confirmation(
                        ActionButton.create(Component.text("Speichern"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) {
                                        String value = response.getText("permission").strip();
                                        String description = response.getText("description");
                                        if (description != null) description = description.strip();
                                        if (value.isBlank() || !value.startsWith(permissionPrefix)) {
                                            clicker.sendMessage(plugin.getMessageManager().getComponent("border_permission_invalid"));
                                            openPermissionAdmin(clicker);
                                            return;
                                        }
                                        Long editingId = editingPermissionIds.remove(clicker.getUniqueId());
                                        try {
                                            if (editingId != null && editingId >= 0) plugin.getPlotBorderDatabase().updatePermission(editingId, value, description);
                                            else plugin.getPlotBorderDatabase().addPermission(value, description,
                                                    plugin.getPlotBorderDatabase().getPermissions().size());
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
            ensureConfiguredPermissions(type(player));
            List<PermissionEntry> permissionEntries = configuredPermissions(type(player));
            Map<String, Integer> permissionOrder = new HashMap<>();
            for (int index = 0; index < permissionEntries.size(); index++) {
                permissionOrder.put(permissionEntries.get(index).permission().toLowerCase(Locale.ROOT), index);
            }
            borders = entriesForType(type(player)).stream()
                    .sorted(java.util.Comparator
                            .comparingInt((BorderEntry entry) -> permissionOrder.getOrDefault(
                                    entry.permission().toLowerCase(Locale.ROOT), Integer.MAX_VALUE))
                            .thenComparing(entry -> blockSortName(entry.blockName()), String.CASE_INSENSITIVE_ORDER)
                            .thenComparingLong(BorderEntry::id))
                    .toList();
        } catch (SQLException exception) {
            player.sendMessage(message("border_database_error"));
            return;
        }
        overviewGui.openPlayer(player, borders, page, type(player));
    }

    private void ensureConfiguredPermissions(String type) throws SQLException {
        initializeDefaultPermissions();
    }

    private void openPermissionMenu(Player player, String blockId) {
        Material material = material(blockId);
        if (material == null) return;
        selectedMaterials.put(player.getUniqueId(), material);
        permissionMenuBlocks.put(player.getUniqueId(), blockId);
        String original = null;
        try {
            List<BorderEntry> existing = entriesForType(type(player));
            for (BorderEntry entry : existing) {
                if (entry.blockName().equalsIgnoreCase(blockId)) {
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
        String blockId = permissionMenuBlocks.get(player.getUniqueId());
        if (blockId == null) return;
        Material material = material(blockId);
        List<String> permissions = getBorderPermissions(type(player));
        String selected = selectedPermissions.get(player.getUniqueId());
        permissionConfigGui.openSelection(player, material, permissions, selected, page, type(player));
        permissionGuiTransitions.add(player.getUniqueId());
    }

    private List<String> getBorderPermissions() {
        UUID playerId = permissionMenuBlocks.keySet().stream().findFirst().orElse(null);
        Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
        return getBorderPermissions(type(player));
    }

    private List<String> getBorderPermissions(String type) {
        String prefix = permissionPrefix(type);
        try {
            // Use the database-backed ordered permission list for both adding and editing a border.
            // configuredPermissions imports the configured defaults into the table only when no
            // border permissions have been stored yet.
            List<String> stored = configuredPermissions(type).stream()
                    .map(PermissionEntry::permission)
                    .filter(permission -> permission.startsWith(prefix))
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
                .filter(permission -> permission.startsWith(prefix))
                .distinct()
                .toList();
    }

    private String type(Player player) {
        return player != null && "wall".equals(selectedTypes.get(player.getUniqueId())) ? "wall" : "border";
    }

    private String permissionPrefix(String type) {
        return "plotborder." + type + ".";
    }

    private List<BorderEntry> entriesForType(String type) throws SQLException {
        return "wall".equals(type) ? plugin.getPlotBorderDatabase().getWalls()
                : plugin.getPlotBorderDatabase().getBorders();
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = plain(event.getView().title());
        if (title.equals(plain(typeComponent(player, "border_admin_title", "wall_admin_title")))) {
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
                        if ("wall".equals(type(player))) plugin.getPlotBorderDatabase().deleteWall(id);
                        else plugin.getPlotBorderDatabase().deleteBorder(id);
                        player.sendMessage(plugin.getMessageManager().getComponent("border_admin_deleted"));
                        openOverview(player, 0);
                    } catch (SQLException exception) {
                        plugin.getLogger().warning("Plotborder konnte nicht gelöscht werden: " + exception.getMessage());
                        player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
                    }
                }
                return;
            }
            if (event.isShiftClick() && event.isLeftClick()) {
                Long id = clicked.getItemMeta().getPersistentDataContainer().get(
                        new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
                if (id != null) openBlockPriceDialog(player, id);
                return;
            }
            if (event.isLeftClick()) {
                Long id = clicked.getItemMeta().getPersistentDataContainer().get(
                        new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
                if (id != null) {
                    editingEntryIds.put(player.getUniqueId(), id);
                    Material blockMaterial = material(clicked.getItemMeta().getPersistentDataContainer().get(
                            materialKey, PersistentDataType.STRING));
                    if (blockMaterial == null) {
                        String blockId = plain(clicked.getItemMeta().displayName());
                        blockMaterial = material(blockId);
                    }
                    String blockId = clicked.getItemMeta().getPersistentDataContainer().get(
                            materialKey, PersistentDataType.STRING);
                    if (blockId == null && blockMaterial != null) blockId = blockMaterial.getKey().toString();
                    if (blockId != null) openPermissionMenu(player, blockId);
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
        if (title.equals(plain(typeComponent(player, "border_permission_admin_title", "wall_permission_admin_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack item = event.getCurrentItem();
            int entrySlots = (clamp(gui.getInt("permission.rows", 6), 2, 6) - 1) * 9;
            var data = item != null && item.hasItemMeta()
                    ? item.getItemMeta().getPersistentDataContainer() : null;
            String action = data == null ? null : data.get(actionKey, PersistentDataType.STRING);
            if ("permission-add".equals(action)) {
                openPermissionDialog(player, null, null, null);
                return;
            }
            if ("close".equals(action)) {
                player.closeInventory();
                return;
            }
            if (event.getSlot() >= entrySlots) return;
            Long id = data == null ? null : data.get(new NamespacedKey(plugin, "plotborder_permission_id"), PersistentDataType.LONG);
            String permission = data == null ? null : data.get(permissionKey, PersistentDataType.STRING);
            if (id != null && id >= 0 && event.getClick() == org.bukkit.event.inventory.ClickType.MIDDLE) {
                try {
                    plugin.getPlotBorderDatabase().togglePermissionOnce(id);
                    openPermissionAdmin(player);
                } catch (SQLException exception) {
                    plugin.getLogger().warning("Einmalig-Status der Permission konnte nicht geändert werden: " + exception.getMessage());
                    player.sendMessage(message("border_database_error"));
                }
                return;
            }
            if (event.isShiftClick() && event.isLeftClick()) {
                if (id != null && permission != null && id >= 0) {
                    try {
                        String description = plugin.getPlotBorderDatabase().getPermissions().stream()
                                .filter(entry -> entry.id() == id).findFirst()
                                .map(PermissionEntry::description).orElse("");
                        openPermissionDialog(player, permission, description, id);
                    } catch (SQLException exception) {
                        player.sendMessage(message("border_database_error"));
                    }
                }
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
        if (title.equals(plain(typeComponent(player, "border_player_title", "wall_player_title")))) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
            if (action != null && action.startsWith("player-next:")) openPlayerOverview(player, Integer.parseInt(action.substring(12)));
            else if (action != null && action.startsWith("player-prev:")) openPlayerOverview(player, Integer.parseInt(action.substring(12)));
            else if ("close".equals(action)) player.closeInventory();
            else if (event.isLeftClick()) {
                if (!beginPurchaseIfNeeded(player, clicked)) applySelectedBorder(player, clicked);
            }
            return;
        }
        if (title.equals(plain(typeComponent(player, "border_permission_title", "wall_permission_title")))) {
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
            } else if ("permission-save".equals(action)) {
                savePendingBorderSelection(player);
                clearPendingSelection(player);
                openOverview(player, 0);
            } else if ("close".equals(action)) {
                player.closeInventory();
            } else {
                String permission = data.get(permissionKey, PersistentDataType.STRING);
                if (permission == null) return;
                selectedPermissions.put(player.getUniqueId(), permission);
                openPermissionPage(player, permissionPageFor(player, permission));
            }
            return;
        }
        if (plain(event.getView().title()).equals(plain(typeComponent(player, "border_permission_title", "wall_permission_title")))) {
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
                openPermissionMenu(player, materialName);
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() == player
                && selectedMaterials.containsKey(player.getUniqueId())
                && event.getClickedInventory() == event.getView().getTopInventory()) {
            event.setCancelled(true);
            ItemStack item = event.getCurrentItem();
            if (item != null && item.getType().isBlock()) openPermissionMenu(player, item.getType().getKey().toString());
        }
    }

    private void openBlockPriceDialog(Player player, long blockId) {
        String type = type(player);
        BorderEntry block;
        try {
            block = ("wall".equals(type) ? plugin.getPlotBorderDatabase().getWalls()
                    : plugin.getPlotBorderDatabase().getBorders()).stream()
                    .filter(entry -> entry.id() == blockId).findFirst().orElse(null);
        } catch (SQLException exception) {
            player.sendMessage(message("border_database_error"));
            return;
        }
        if (block == null) return;
        String initialPrice = block.price() == null ? "" : block.price().stripTrailingZeros().toPlainString();
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Blockpreis festlegen"))
                        .inputs(List.of(DialogInput.text("price", 300, Component.text("Preis (leer = keiner)"),
                                false, initialPrice, 32, TextDialogInput.MultilineOptions.create(null, 40))))
                        .canCloseWithEscape(true).build())
                .type(DialogType.confirmation(
                        ActionButton.create(Component.text("Speichern"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (!(audience instanceof Player clicker)) return;
                                    String input = response.getText("price");
                                    java.math.BigDecimal price = null;
                                    if (input != null && !input.isBlank()) {
                                        try {
                                            price = new java.math.BigDecimal(input.strip().replace(',', '.'));
                                            if (price.signum() < 0 || price.scale() > 4) throw new NumberFormatException();
                                        } catch (NumberFormatException exception) {
                                            clicker.sendMessage("§cBitte einen gültigen Preis (maximal 4 Nachkommastellen) eingeben.");
                                            return;
                                        }
                                    }
                                    try {
                                        if ("wall".equals(type)) plugin.getPlotBorderDatabase().updateWallPrice(blockId, price);
                                        else plugin.getPlotBorderDatabase().updateBorderPrice(blockId, price);
                                        clicker.sendMessage("§aBlockpreis gespeichert.");
                                        openOverview(clicker, 0);
                                    } catch (SQLException exception) {
                                        plugin.getLogger().warning("Plotborder-Blockpreis konnte nicht gespeichert werden: " + exception.getMessage());
                                        clicker.sendMessage(message("border_database_error"));
                                    }
                                }, ClickCallback.Options.builder().uses(1).build())),
                        ActionButton.create(Component.text("Abbrechen"), null, 150,
                                DialogAction.customClick((response, audience) -> {
                                    if (audience instanceof Player clicker) openOverview(clicker, 0);
                                }, ClickCallback.Options.builder().uses(1).build())))));
        player.showDialog(dialog);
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
        ItemStack stored;
        try {
            PermissionEntry entry = plugin.getPlotBorderDatabase().getPermissions().stream()
                    .filter(candidate -> candidate.id() == permissionId).findFirst().orElse(null);
            String serialized = entry == null ? null : entry.displayItem();
            stored = serialized == null || serialized.isBlank() ? null
                    : ItemStack.deserializeBytes(Base64.getDecoder().decode(serialized));
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Plotborder-Permission-Item konnte nicht aus der Datenbank geladen werden.", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
            return;
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Ungültige Kodierung des gespeicherten Permission-Items (ID "
                    + permissionId + "); Slot 13 bleibt leer: " + exception.getMessage());
            stored = new ItemStack(Material.PAPER);
        }

        int backSlot = permissionItemSwapBackSlot(size);
        String backName = gui.getString("button.back.name", "<red>Zurück / übernehmen");
        ItemStack initialItem = stored == null || stored.getType().isAir() ? new ItemStack(Material.PAPER) : stored;
        itemSwapGui.open(player, component("border_permission_item_title"), size, itemSlot, backSlot, inventory -> {
            ItemStack filler = new ItemStack(Material.RED_STAINED_GLASS_PANE);
            ItemMeta fillerMeta = filler.getItemMeta();
            fillerMeta.displayName(MINI.deserialize("<gray> "));
            filler.setItemMeta(fillerMeta);
            for (int slot = 0; slot < size; slot++) inventory.setItem(slot, filler.clone());
            inventory.setItem(backSlot, createConfiguredButton("button.back", backName, "permission-item-back"));
        }, initialItem, (closedBy, selected) -> savePermissionItemSwap(closedBy, permissionId, selected));
    }

    private int permissionItemSwapBackSlot(int inventorySize) {
        int configuredSlot = gui.getInt("button.back.slot", inventorySize - 5);
        return configuredSlot >= 0 && configuredSlot < inventorySize
                ? configuredSlot : inventorySize - 5;
    }

    private void savePermissionItemSwap(Player player, long permissionId, ItemStack selected) {
        String serialized = selected == null || selected.getType().isAir() ? null
                : Base64.getEncoder().encodeToString(selected.serializeAsBytes());
        try {
            plugin.getPlotBorderDatabase().updatePermissionDisplayItem(permissionId, serialized);
            if (player.isOnline()) Bukkit.getScheduler().runTask(plugin, () -> openPermissionAdmin(player));
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Plotborder-Permission-Item konnte nicht gespeichert werden (ID "
                            + permissionId + ").", exception);
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
        }
    }

    private void openBlockPicker(Player player, int page) {
        reloadGermanTranslations();
        int rows = clamp(gui.getInt("block-picker.rows", 6), 2, 6);
        Inventory inventory = Bukkit.createInventory(null, rows * 9, component("border_block_picker_title"));
        java.util.LinkedHashSet<Material> allowedBlocks = java.util.Arrays.stream(Material.values())
                .filter(Material::isBlock)
                .filter(material -> material.isItem() || blockList.isPatternMaterial(material))
                .filter(material -> material.isSolid() || blockList.isExplicitlyAllowed(material)
                        || blockList.isPatternMaterial(material))
                .filter(material -> !blockList.isBlocked(material))
                .filter(material -> matchesBlockSearch(player, material))
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        for (String materialName : blockList.patternMaterials()) {
            Material special = material(materialName);
            if (special != null && !blockList.isBlocked(special) && matchesBlockSearch(player, special)) {
                allowedBlocks.add(special);
            }
        }
        List<String> blocks = new java.util.ArrayList<>();
        allowedBlocks.stream().map(Material::getKey).map(Object::toString)
                .filter(blockId -> matchesBlockSearch(player, blockId))
                .forEach(blocks::add);
        if ("border".equals(type(player))) {
            blockList.blockStateVariants().stream()
                    .filter(blockId -> matchesBlockSearch(player, blockId))
                    .filter(blockId -> !blocks.contains(blockId))
                    .forEach(blocks::add);
        }
        blocks.sort(java.util.Comparator
                .comparing((String blockId) -> germanMaterialName(baseMaterial(blockId)), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(String::compareToIgnoreCase));
        int contentSlots = (rows - 1) * 9;
        int start = Math.max(0, page) * contentSlots;
        for (int i = start; i < Math.min(start + contentSlots, blocks.size()); i++) {
            String blockId = blocks.get(i);
            Material material = baseMaterial(blockId);
            if (material == null) continue;
            ItemStack item = new ItemStack(blockPickerIcon(material));
            if (blockId.endsWith("[lit=true]")) {
                item = new ItemStack(material);
            }
            ItemMeta meta = item.getItemMeta();
            meta.displayName(net.kyori.adventure.text.Component.translatable(material.translationKey())
                    .color(net.kyori.adventure.text.format.NamedTextColor.WHITE));
            if (blockId.endsWith("[lit=true]")) {
                meta.setEnchantmentGlintOverride(true);
                meta.displayName(net.kyori.adventure.text.Component.translatable(material.translationKey())
                        .append(net.kyori.adventure.text.Component.text(" (leuchtend)"))
                        .color(net.kyori.adventure.text.format.NamedTextColor.WHITE));
            }
            meta.getPersistentDataContainer().set(materialKey, PersistentDataType.STRING, blockId);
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

    private Material blockPickerIcon(Material material) {
        Material configuredPatternIcon = blockList.patternIcon(material.name());
        if (configuredPatternIcon != null) return configuredPatternIcon;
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
        return searchableMaterialName(germanMaterialName(material), query)
                || searchableMaterialName(material.getKey().toString(), query)
                || searchableMaterialName(pretty(material), query)
                || searchableMaterialName(localizedMaterialName(material, player), query);
    }

    private boolean matchesBlockSearch(Player player, String blockId) {
        String query = blockSearchTerms.getOrDefault(player.getUniqueId(), "").strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return true;
        String baseId = blockId.substring(0, blockId.indexOf('[') < 0 ? blockId.length() : blockId.indexOf('['));
        Material material = baseMaterial(baseId);
        return searchableMaterialName(blockId, query) || material != null && matchesBlockSearch(player, material);
    }

    private boolean searchableMaterialName(String name, String query) {
        String normalized = normalizeSearchText(name);
        return normalized.contains(normalizeSearchText(query));
    }

    private String normalizeSearchText(String value) {
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]", "");
    }

    private void openBlockSearchDialog(Player player) {
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Plotborder-Blöcke suchen"))
                        .inputs(List.of(DialogInput.text("query", 300, Component.text("Name oder Teil des Namens"),
                                true, blockSearchTerms.getOrDefault(player.getUniqueId(), ""), 256,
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
        return germanTranslations.getOrDefault(material.translationKey(), "");
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (permissionGuiTransitions.remove(player.getUniqueId())) return;
        if (plain(event.getView().title()).equals(plain(typeComponent(player, "border_permission_admin_title", "wall_permission_admin_title")))) {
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
                && plain(event.getView().title()).equals(plain(typeComponent(player, "border_admin_title", "wall_admin_title")))) {
            return;
        }
        if (plain(event.getView().title()).equals(plain(typeComponent(player, "border_permission_title", "wall_permission_title")))) {
            String blockId = permissionMenuBlocks.get(player.getUniqueId());
            if (blockId != null) savePendingBorderSelection(player);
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
        if (plain(event.getView().title()).equals(plain(typeComponent((Player) event.getWhoClicked(), "border_permission_admin_title", "wall_permission_admin_title")))) {
            event.setCancelled(true);
        }
    }

    private void clearPendingSelection(Player player) {
        selectedMaterials.remove(player.getUniqueId());
        permissionMenuBlocks.remove(player.getUniqueId());
        blockPickerPages.remove(player.getUniqueId());
        selectedPermissions.remove(player.getUniqueId());
        originalPermissions.remove(player.getUniqueId());
        editingBorderIds.remove(player.getUniqueId());
        editingEntryIds.remove(player.getUniqueId());
        permissionGuiTransitions.remove(player.getUniqueId());
    }

    private void applySelectedBorder(Player player, ItemStack clicked) {
        var data = clicked.getItemMeta().getPersistentDataContainer();
        String permission = data.get(new NamespacedKey(plugin, "plotborder_permission"), PersistentDataType.STRING);
        String materialName = data.get(materialKey, PersistentDataType.STRING);
        if (permission == null || materialName == null) return;
        String type = type(player);
        boolean admin = player.hasPermission("plotborder." + type + ".admin");
        boolean permissionGranted = admin || player.hasPermission(permission);
        boolean once;
        try {
            once = plugin.getPlotBorderDatabase().isPermissionOnce(permission);
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Einmalig-Status der Permission konnte nicht geprüft werden", exception);
            player.sendMessage(message("border_database_error"));
            return;
        }
        Long blockIdValue = data.get(new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
        long blockId = blockIdValue == null ? -1L : blockIdValue;
        boolean adminShop = permission.toLowerCase(Locale.ROOT).endsWith(".adminshop");
        boolean purchased = false;
        if (!permissionGranted && (once || adminShop) && blockId >= 0) {
            try {
                purchased = plugin.getPlotBorderDatabase().hasPurchase(type, blockId, player.getUniqueId());
            } catch (SQLException exception) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Plotborder-Kauf konnte nicht geprüft werden", exception);
                player.sendMessage(message("border_database_error"));
                return;
            }
        }
        if (!permissionGranted && !purchased) {
            player.sendMessage("§cDu hast keine Berechtigung oder keinen Kauf für diesen Plotrand.");
            return;
        }
        if (once && !admin && permissionGranted) {
            if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null
                    || !Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
                player.sendMessage("§cLuckPerms ist nicht verfügbar; die einmalige Permission wurde nicht verwendet.");
                return;
            }
        }
        if (once && !admin && (permissionGranted || purchased)
                && !pendingOnceBorderChanges.add(player.getUniqueId())) return;

        com.plotsquared.core.plot.Plot plot = de.leahcimkrob.ethriaPlotAddon.integration.PlotSquaredIntegration
                .getPlayerPlot(player);
        if (plot == null) {
            pendingOnceBorderChanges.remove(player.getUniqueId());
            player.sendMessage("§cDu musst dich auf einem Plot befinden.");
            return;
        }
        if (!admin && plot.getConnectedPlots().stream()
                .anyMatch(part -> !part.getOwners().contains(player.getUniqueId()))) {
            pendingOnceBorderChanges.remove(player.getUniqueId());
            player.sendMessage("§cDu musst Eigentümer aller verbundenen Plots sein.");
            return;
        }

        Material material = material(materialName);
        if (material == null || !material.isBlock()) {
            pendingOnceBorderChanges.remove(player.getUniqueId());
            return;
        }
        try {
            for (com.plotsquared.core.plot.Plot part : plot.getConnectedPlots()) {
                String component = materialName.contains("[") ? materialName : material.getKey().toString();
                if (!part.getPlotModificationManager().setComponent(type, component, null, null)) {
                    pendingOnceBorderChanges.remove(player.getUniqueId());
                    player.sendMessage("§cPlotSquared konnte diesen Plotrand nicht setzen.");
                    return;
                }
            }
            if (purchased) {
                try {
                    if (!plugin.getPlotBorderDatabase().consumePurchase(type, blockId, player.getUniqueId())) {
                        plugin.getLogger().warning("Plotborder-Kauf war nach erfolgreicher Änderung nicht mehr vorhanden: " + player.getUniqueId());
                    }
                } catch (SQLException exception) {
                    plugin.getLogger().log(java.util.logging.Level.SEVERE,
                            "Plotrand wurde geändert, aber der einmalige Kauf konnte nicht verbraucht werden.", exception);
                    player.sendMessage("§cPlot-Komponente geändert, aber Kauf konnte nicht verbraucht werden. Bitte Administrator informieren.");
                    pendingOnceBorderChanges.remove(player.getUniqueId());
                    return;
                }
                pendingOnceBorderChanges.remove(player.getUniqueId());
                player.sendMessage("§aPlot-Komponente geändert. Der einmalige Kauf wurde verwendet.");
                player.closeInventory();
            } else if (once && !admin && permissionGranted) {
                removeLuckPermsPlayerPermission(player.getUniqueId(), permission, failure -> {
                    pendingOnceBorderChanges.remove(player.getUniqueId());
                    if (!player.isOnline()) return;
                    if (failure != null) {
                        plugin.getLogger().log(java.util.logging.Level.WARNING,
                                "Einmalige LuckPerms-Permission konnte nach Änderung des Plotrands nicht entfernt werden: " + permission,
                                failure);
                        player.sendMessage("§cDer Plotrand wurde geändert, aber die einmalige Permission konnte nicht aus LuckPerms entfernt werden. Bitte Administrator informieren.");
                        return;
                    }
                    player.sendMessage("§aPlot-Komponente geändert. Die einmalige Permission wurde aus LuckPerms entfernt.");
                    player.closeInventory();
                });
            } else {
                player.sendMessage("§aPlot-Komponente wurde geändert.");
                player.closeInventory();
            }
        } catch (RuntimeException exception) {
            pendingOnceBorderChanges.remove(player.getUniqueId());
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "PlotSquared " + type + " component could not be applied for " + material.getKey(), exception);
            player.sendMessage("§cPlotSquared konnte diese Plot-Komponente nicht setzen.");
        }
    }

    private boolean beginPurchaseIfNeeded(Player player, ItemStack clicked) {
        var data = clicked.getItemMeta().getPersistentDataContainer();
        Long blockId = data.get(new NamespacedKey(plugin, "plotborder_entry_id"), PersistentDataType.LONG);
        String permission = data.get(new NamespacedKey(plugin, "plotborder_permission"), PersistentDataType.STRING);
        if (blockId == null || permission == null || player.hasPermission("plotborder." + type(player) + ".admin")
                || player.hasPermission(permission)) return false;
        try {
            boolean adminShop = permission.toLowerCase(Locale.ROOT).endsWith(".adminshop");
            if ((!adminShop && !plugin.getPlotBorderDatabase().isPermissionOnce(permission))
                    || plugin.getPlotBorderDatabase().hasAnyPurchase(type(player), blockId, player.getUniqueId())) return false;
            BorderEntry entry = ("wall".equals(type(player)) ? plugin.getPlotBorderDatabase().getWalls()
                    : plugin.getPlotBorderDatabase().getBorders()).stream()
                    .filter(candidate -> candidate.id() == blockId).findFirst().orElse(null);
            if (entry == null || entry.price() == null) return false;
            if (!vaultEconomy().isPresent()) {
                player.sendMessage("§cVault mit Economy-Provider ist nicht verfügbar.");
                return true;
            }
            PendingPurchase pending = new PendingPurchase(type(player), blockId, entry.price(), entry.blockName());
            pendingPurchases.put(player.getUniqueId(), pending);
            String amount = entry.price().stripTrailingZeros().toPlainString();
            Material blockMaterial = material(entry.blockName());
            String blockName = blockMaterial == null ? entry.blockName() : germanMaterialName(blockMaterial);
            player.sendMessage(MINI.deserialize(plugin.getMessageManager().getRawMessage("border_shop_confirm")
                    .replace("<block>", blockName)
                    .replace("<price>", amount)
                    .replace("<currency>", vaultEconomy().get().currencyNamePlural()))
                    .append(Component.text(" "))
                    .append(Component.text("[Bestätigen]", net.kyori.adventure.text.format.NamedTextColor.GREEN)
                            .clickEvent(ClickEvent.runCommand("/plotborder buy-confirm"))
                            .hoverEvent(Component.text("Kauf bestätigen")))
                    .append(Component.text(" ", net.kyori.adventure.text.format.NamedTextColor.GRAY))
                    .append(Component.text("[Abbrechen]", net.kyori.adventure.text.format.NamedTextColor.RED)
                            .clickEvent(ClickEvent.runCommand("/plotborder buy-cancel"))
                            .hoverEvent(Component.text("Kauf abbrechen"))));
            return true;
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Adminshop-Kauf konnte nicht vorbereitet werden", exception);
            player.sendMessage(message("border_database_error"));
            return true;
        }
    }

    public boolean handlePurchaseConfirmation(Player player, String action) {
        PendingPurchase pending = pendingPurchases.remove(player.getUniqueId());
        if (pending == null) {
            player.sendMessage("§cDu hast keinen offenen Plotborder-Kauf.");
            return true;
        }
        if (action.equalsIgnoreCase("cancel")) {
            player.sendMessage("§eKauf abgebrochen.");
            return true;
        }
        if (action.equalsIgnoreCase("confirm")) {
            purchaseBlock(player, pending);
            return true;
        }
        player.sendMessage("§cUnbekannte Aktion.");
        return true;
    }

    private void purchaseBlock(Player player, PendingPurchase pending) {
        var economy = vaultEconomy();
        if (economy.isEmpty()) {
            player.sendMessage("§cVault mit Economy-Provider ist nicht verfügbar.");
            return;
        }
        try {
            if (plugin.getPlotBorderDatabase().hasAnyPurchase(pending.type(), pending.blockId(), player.getUniqueId())) {
                player.sendMessage("§eDiesen Block hast du bereits gekauft.");
                return;
            }
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Vorhandener Adminshop-Kauf konnte nicht geprüft werden", exception);
            player.sendMessage(message("border_database_error"));
            return;
        }
        if (!economy.get().has(player, pending.price().doubleValue())) {
            player.sendMessage("§cDu hast nicht genug Geld für diesen Kauf.");
            return;
        }
        var response = economy.get().withdrawPlayer(player, pending.price().doubleValue());
        if (!response.transactionSuccess()) {
            player.sendMessage("§cDie Abbuchung ist fehlgeschlagen: " + response.errorMessage);
            return;
        }
        try {
            plugin.getPlotBorderDatabase().recordPurchase(pending.type(), pending.blockId(), player.getUniqueId(), player.getName());
            player.sendMessage("§aBlock gekauft. Du kannst ihn jetzt einmalig verwenden.");
        } catch (SQLException exception) {
            var refund = economy.get().depositPlayer(player, pending.price().doubleValue());
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Kaufdatensatz fehlgeschlagen; Abbuchung wurde zurückerstattet: "
                    + refund.transactionSuccess(), exception);
            player.sendMessage("§cDer Kauf konnte nicht gespeichert werden; der Betrag wurde zurückerstattet.");
        }
    }

    private java.util.Optional<net.milkbowl.vault.economy.Economy> vaultEconomy() {
        var registration = Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
        return registration == null ? java.util.Optional.empty() : java.util.Optional.of(registration.getProvider());
    }

    private record PendingPurchase(String type, long blockId, java.math.BigDecimal price, String blockName) { }

    private void removeLuckPermsPlayerPermission(UUID playerId, String permission,
                                                  java.util.function.Consumer<Throwable> completion) {
        try {
            net.luckperms.api.LuckPerms luckPerms = net.luckperms.api.LuckPermsProvider.get();
            luckPerms.getUserManager().modifyUser(playerId, user -> {
                boolean hasDirectPermission = user.data().toCollection().stream()
                        .anyMatch(node -> node.getKey().equalsIgnoreCase(permission) && node.getValue());
                if (!hasDirectPermission) {
                    throw new IllegalStateException("No direct LuckPerms node found for " + permission);
                }
                user.data().clear(node -> node.getKey().equalsIgnoreCase(permission));
            }).whenComplete((user, throwable) -> Bukkit.getScheduler().runTask(plugin,
                    () -> completion.accept(throwable)));
        } catch (Throwable throwable) {
            Bukkit.getScheduler().runTask(plugin, () -> completion.accept(throwable));
        }
    }

    private void savePendingBorderSelection(Player player) {
        String blockId = permissionMenuBlocks.get(player.getUniqueId());
        String selected = selectedPermissions.get(player.getUniqueId());
        String original = originalPermissions.get(player.getUniqueId());
        if (blockId == null || selected == null || selected.equals(original)) return;
        try {
            Long editingId = editingEntryIds.remove(player.getUniqueId());
            boolean wall = "wall".equals(type(player));
            if (wall) {
                if (editingId != null) plugin.getPlotBorderDatabase().updateWallPermission(editingId, selected);
                else plugin.getPlotBorderDatabase().addWall(blockId, selected);
            } else if (editingId != null) plugin.getPlotBorderDatabase().updateBorderPermission(editingId, selected);
            else plugin.getPlotBorderDatabase().addBorder(blockId, selected);

            player.sendMessage(plugin.getMessageManager().getComponent("border_admin_added"));
        } catch (SQLException exception) {
            plugin.getLogger().warning("Plotborder konnte nicht gespeichert werden: " + exception.getMessage());
            player.sendMessage(plugin.getMessageManager().getComponent("border_database_error"));
        }
    }

    private int permissionPageFor(Player player, String permission) {
        List<String> permissions = getBorderPermissions(type(player));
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

    private Material baseMaterial(String blockId) {
        int stateStart = blockId == null ? -1 : blockId.indexOf('[');
        String baseId = stateStart < 0 ? blockId : blockId.substring(0, stateStart);
        Material material = Material.matchMaterial(baseId);
        if (material == null && blockId != null && blockId.startsWith("minecraft:")) {
            int namespaceEnd = baseId.indexOf(':');
            material = Material.matchMaterial(baseId.substring(namespaceEnd + 1));
        }
        return material;
    }

    private Material material(String blockId) { return baseMaterial(blockId); }

    private Component component(String key) { return MINI.deserialize(plugin.getMessageManager().getRawMessage(key)); }
    private Component typeComponent(Player player, String borderKey, String wallKey) {
        return component("wall".equals(type(player)) ? wallKey : borderKey);
    }
    private Component message(String key) { return plugin.getMessageManager().getComponent(key); }
    private static String plain(Component component) { return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component); }
    private static String escape(String text) { return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    private static String pretty(Material material) { return material.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
}
