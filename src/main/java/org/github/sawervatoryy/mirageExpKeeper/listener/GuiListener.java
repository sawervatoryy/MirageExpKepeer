package org.github.sawervatoryy.mirageExpKeeper.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.editor.EditorGUI;
import org.github.sawervatoryy.mirageExpKeeper.gui.MenuHolder;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Клики по магазину и редактору: защита от выноса предметов и двойных покупок. */
public final class GuiListener implements Listener {

    private final JavaPlugin plugin;
    private final ConfigManager configs;
    private final EditorGUI editor;
    private final Map<UUID, Long> lastClick = new ConcurrentHashMap<>();

    public GuiListener(JavaPlugin plugin, ConfigManager configs, EditorGUI editor) {
        this.plugin = plugin;
        this.configs = configs;
        this.editor = editor;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof MenuHolder holder)
                || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        boolean isEditor = holder instanceof EditorGUI.EditorHolder;
        int slot = event.getRawSlot();
        boolean top = slot >= 0 && slot < holder.getInventory().getSize();

        if (isEditor && !player.hasPermission("mirageexp.admin")) {
            event.setCancelled(true);
            return;
        }
        if (!top) {
            // В редакторе администратор может брать предметы из своего инвентаря на курсор
            if (!isEditor || event.isShiftClick() || event.getClick() == ClickType.DOUBLE_CLICK) {
                event.setCancelled(true);
            }
            if (holder instanceof EditorGUI.EditorHolder editorHolder && event.isShiftClick()) {
                ItemStack current = event.getCurrentItem() == null ? null : event.getCurrentItem().clone();
                later(player, holder, () -> editor.addItem(player, editorHolder, current));
            }
            return;
        }
        event.setCancelled(true);
        if (event.getClick() == ClickType.DOUBLE_CLICK) {
            return;
        }
        Consumer<InventoryClickEvent> action = holder.actions().get(slot);
        ItemStack cursor = event.getCursor().clone();
        if (action == null || holder.getInventory().getItem(slot) == null) {
            if (holder instanceof EditorGUI.EditorHolder editorHolder && !cursor.getType().isAir()
                    && configs.menu().content().contains(slot)) {
                later(player, holder, () -> editor.addItem(player, editorHolder, cursor));
            }
            return;
        }
        long now = System.currentTimeMillis();
        long cooldown = isEditor ? 100 : configs.config().clickCooldownMillis();
        Long previous = lastClick.get(player.getUniqueId());
        if (previous == null || now - previous >= cooldown) {
            lastClick.put(player.getUniqueId(), now);
            // Открывать и закрывать инвентарь из самого события нельзя
            later(player, holder, () -> action.accept(event));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof MenuHolder holder)) {
            return;
        }
        int size = holder.getInventory().getSize();
        if (event.getRawSlots().stream().noneMatch(slot -> slot < size)) {
            return;
        }
        event.setCancelled(true);
        // Клик с едва заметным движением мыши приходит как drag в один слот
        if (holder instanceof EditorGUI.EditorHolder editorHolder && event.getWhoClicked() instanceof Player player
                && player.hasPermission("mirageexp.admin") && event.getRawSlots().size() == 1
                && configs.menu().content().contains(event.getRawSlots().iterator().next())) {
            ItemStack cursor = event.getOldCursor().clone();
            later(player, holder, () -> editor.addItem(player, editorHolder, cursor));
        }
    }

    private void later(Player player, MenuHolder holder, Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && holder.isViewing(player)) {
                task.run();
            }
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof MenuHolder holder) {
            holder.stopAnimation();
        }
    }

    public void forget(UUID uuid) {
        lastClick.remove(uuid);
    }
}
