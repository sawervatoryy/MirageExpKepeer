package org.github.sawervatoryy.mirageExpKeeper.hook;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.OfflinePlayer;

/** Обращаться к классу только если PlaceholderAPI установлен. */
public final class PapiBridge {

    private PapiBridge() {
    }

    public static String apply(OfflinePlayer player, String text) {
        return PlaceholderAPI.setPlaceholders(player, text);
    }
}
