package org.github.sawervatoryy.mirageExpKeeper.listener;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.input.ChatInputService;

import java.util.concurrent.CompletionException;

/** Сохранение эффектов после входа, смерти и молока. */
public final class EffectListener implements Listener {

    private final JavaPlugin plugin;
    private final EffectService effects;
    private final ActiveEffectTask task;
    private final ChatInputService chat;
    private final GuiListener gui;

    public EffectListener(JavaPlugin plugin, EffectService effects, ActiveEffectTask task,
                          ChatInputService chat, GuiListener gui) {
        this.plugin = plugin;
        this.effects = effects;
        this.task = task;
        this.chat = chat;
        this.gui = gui;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            effects.preload(event.getUniqueId());
        } catch (CompletionException exception) {
            plugin.getLogger().warning("Не удалось предзагрузить эффекты " + event.getName());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        effects.withPlayer(player.getUniqueId(), set -> task.sync(player), () -> { });
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        task.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        nextTick(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (event.getItem().getType() == Material.MILK_BUCKET) {
            nextTick(event.getPlayer());
        }
    }

    private void nextTick(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> task.sync(player));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        task.clear(player);
        chat.cancel(player.getUniqueId());
        gui.forget(player.getUniqueId());
        effects.unload(player.getUniqueId());
    }
}
