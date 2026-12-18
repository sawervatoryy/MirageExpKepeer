package org.github.sawervatoryy.mirageExpKeeper.model;

import org.bukkit.Material;

/**
 * Товар вкладки «Эффекты».
 *
 * @param type  ключ эффекта Minecraft, например {@code speed}
 * @param level уровень (1 = I)
 */
public record EffectOffer(String id, String type, int level, Price price, long durationSeconds,
                          Material icon, String name, boolean enabled) {

    public EffectOffer {
        level = Math.max(1, Math.min(255, level));
        durationSeconds = Math.max(60, durationSeconds);
    }

    public EffectOffer withPrice(Price value) {
        return new EffectOffer(id, type, level, value, durationSeconds, icon, name, enabled);
    }

    public EffectOffer withLevel(int value) {
        return new EffectOffer(id, type, value, price, durationSeconds, icon, name, enabled);
    }

    public EffectOffer withDuration(long seconds) {
        return new EffectOffer(id, type, level, price, seconds, icon, name, enabled);
    }

    public EffectOffer withIcon(Material value) {
        return new EffectOffer(id, type, level, price, durationSeconds, value, name, enabled);
    }

    public EffectOffer toggled() {
        return new EffectOffer(id, type, level, price, durationSeconds, icon, name, !enabled);
    }
}
