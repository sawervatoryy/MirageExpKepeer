package org.github.sawervatoryy.mirageExpKeeper.config;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.Map;

/** Сообщения из lang.yml. */
public final class Messages {

    private final FileConfiguration yaml;

    public Messages(FileConfiguration yaml) {
        this.yaml = yaml;
    }

    public String raw(String key) {
        // Без явного значения по умолчанию — чтобы работали дефолты из jar
        String value = yaml.getString(key);
        return value != null ? value : key;
    }

    public String format(String key, Map<String, String> values) {
        return Text.apply(raw(key), values);
    }

    public void send(CommandSender target, String key) {
        send(target, key, Map.of());
    }

    /** Отправляет сообщение с префиксом; пустая строка в lang.yml отключает его. */
    public void send(CommandSender target, String key, Map<String, String> values) {
        String message = raw(key);
        if (!message.isEmpty()) {
            target.sendMessage(Text.color(raw("prefix") + Text.apply(message, values)));
        }
    }

    public String effectName(String effectKey) {
        String value = yaml.getString("effect-names." + effectKey);
        return value != null ? value : effectKey;
    }

    /** «11ч 59м»; с точностью до минуты. */
    public String time(long millis) {
        long minutes = (millis + 59_999) / 60_000;
        return format(minutes >= 60 ? "time-hours" : "time-minutes", Map.of(
                "h", Long.toString(minutes / 60),
                "m", Long.toString(minutes >= 60 ? minutes % 60 : minutes)));
    }
}
