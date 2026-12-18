package org.github.sawervatoryy.mirageExpKeeper.input;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Одноразовый ввод значения в чат. */
public final class ChatInputService {

    private record Session(Consumer<String> handler, long expiresAt) {
    }

    private final JavaPlugin plugin;
    private final ConfigManager configs;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    public ChatInputService(JavaPlugin plugin, ConfigManager configs) {
        this.plugin = plugin;
        this.configs = configs;
    }

    /** @param handler получает null при отмене; вызывается в главном потоке */
    public void await(Player player, Consumer<String> handler) {
        int seconds = configs.config().chatInputTimeoutSeconds();
        Session session = new Session(handler, System.currentTimeMillis() + seconds * 1000L);
        sessions.put(player.getUniqueId(), session);
        configs.messages().send(player, "input-prompt", Map.of("seconds", Integer.toString(seconds)));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (sessions.remove(player.getUniqueId(), session) && player.isOnline()) {
                configs.messages().send(player, "input-timeout");
            }
        }, seconds * 20L);
    }

    /** Из async-потока чата. true — сообщение было вводом и его нужно скрыть. */
    public boolean handle(Player player, String message) {
        Session session = sessions.remove(player.getUniqueId());
        if (session == null || session.expiresAt() < System.currentTimeMillis()) {
            return false;
        }
        String text = message.trim();
        boolean cancelled = text.equalsIgnoreCase("отмена") || text.equalsIgnoreCase("cancel");
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                session.handler().accept(cancelled ? null : text);
            }
        });
        return true;
    }

    public void cancel(UUID uuid) {
        sessions.remove(uuid);
    }
}
