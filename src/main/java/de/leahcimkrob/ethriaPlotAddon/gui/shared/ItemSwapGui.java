package de.leahcimkrob.ethriaPlotAddon.gui.shared;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import net.kyori.adventure.text.Component;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Generic inventory item swap. Layout and persistence are supplied by the calling addon. */
public final class ItemSwapGui implements Listener {
    private final Plugin plugin;

    public ItemSwapGui(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player, Component title, int size, int itemSlot, int backSlot,
                     Consumer<Inventory> layout, ItemStack initialItem,
                     BiConsumer<Player, ItemStack> onClose) {
        if (itemSlot < 0 || itemSlot >= size) {
            throw new IllegalArgumentException("Item slot outside swap inventory: " + itemSlot);
        }
        if (backSlot < 0 || backSlot >= size) {
            throw new IllegalArgumentException("Back slot outside swap inventory: " + backSlot);
        }
        SwapHolder holder = new SwapHolder(itemSlot, backSlot, onClose);
        Inventory inventory = Bukkit.createInventory(holder, size, title);
        holder.inventory = inventory;
        layout.accept(inventory);
        if (initialItem != null && !initialItem.getType().isAir()) inventory.setItem(itemSlot, initialItem.clone());
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SwapHolder holder)) return;
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            if (event.getRawSlot() == holder.backSlot && event.getWhoClicked() instanceof Player player) {
                event.setCancelled(true);
                player.closeInventory();
            } else if (event.getRawSlot() != holder.itemSlot) {
                event.setCancelled(true);
            }
        } else if (event.getClick().isShiftClick()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SwapHolder holder)) return;
        if (event.getRawSlots().stream().anyMatch(slot -> slot < holder.inventory.getSize()
                && slot != holder.itemSlot)) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SwapHolder holder)
                || !(event.getPlayer() instanceof Player player)) return;
        ItemStack item = holder.inventory.getItem(holder.itemSlot);
        holder.onClose.accept(player, item == null || item.getType().isAir() ? null : item.clone());
    }

    private static final class SwapHolder implements InventoryHolder {
        private Inventory inventory;
        private final int itemSlot;
        private final int backSlot;
        private final BiConsumer<Player, ItemStack> onClose;

        private SwapHolder(int itemSlot, int backSlot, BiConsumer<Player, ItemStack> onClose) {
            this.itemSlot = itemSlot;
            this.backSlot = backSlot;
            this.onClose = Objects.requireNonNull(onClose, "onClose");
        }

        @Override public Inventory getInventory() { return inventory; }
    }
}
