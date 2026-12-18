package org.github.sawervatoryy.mirageExpKeeper.gui;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;

import java.util.Map;

/** Каскад по диагоналям: от левого верхнего угла к правому нижнему. */
public final class GuiAnimationService {

    private static final int LAST_FRAME = 13; // 5 строк + 8 столбцов

    private final JavaPlugin plugin;
    private final ConfigManager configs;

    public GuiAnimationService(JavaPlugin plugin, ConfigManager configs) {
        this.plugin = plugin;
        this.configs = configs;
    }

    void play(Player player, MenuHolder holder, Map<Integer, ItemStack> layout) {
        holder.stopAnimation();
        holder.getInventory().clear();
        if (!configs.config().menuAnimation()) {
            layout.forEach(holder.getInventory()::setItem);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.2f);
            return;
        }
        holder.animation(new BukkitRunnable() {
            private int frame;

            @Override
            public void run() {
                if (!player.isOnline() || !holder.isViewing(player)) {
                    cancel();
                    return;
                }
                layout.forEach((slot, item) -> {
                    if (slot / 9 + slot % 9 == frame) {
                        holder.getInventory().setItem(slot, item);
                    }
                });
                if (frame % 2 == 0) {
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                            0.25f, 0.8f + frame * 0.08f);
                }
                if (frame++ >= LAST_FRAME) {
                    player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.2f);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, configs.config().animationStepTicks()));
    }
}
