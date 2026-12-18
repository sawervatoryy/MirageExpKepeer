package org.github.sawervatoryy.mirageExpKeeper.gui;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.scheduler.BukkitTask;
import org.github.sawervatoryy.mirageExpKeeper.config.MenuConfig;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Базовый держатель меню: действия по слотам и текущая анимация. */
public class MenuHolder implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();
    private BukkitTask animation;

    public MenuHolder(String title) {
        this.inventory = Bukkit.createInventory(this, MenuConfig.SIZE, Text.color(title));
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public Map<Integer, Consumer<InventoryClickEvent>> actions() {
        return actions;
    }

    public boolean animating() {
        return animation != null && !animation.isCancelled();
    }

    void animation(BukkitTask task) {
        animation = task;
    }

    public void stopAnimation() {
        if (animation != null) {
            animation.cancel();
            animation = null;
        }
    }

    public boolean isViewing(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder(false) == this;
    }
}
