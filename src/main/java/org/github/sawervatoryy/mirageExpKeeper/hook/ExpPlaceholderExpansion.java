package org.github.sawervatoryy.mirageExpKeeper.hook;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.invest.InvestIntegrationService;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.stream.Collectors;

/** %mirageexp_...% — читает только кэш. */
public final class ExpPlaceholderExpansion extends PlaceholderExpansion {

    private final ConfigManager configs;
    private final EffectService effects;
    private final ActiveEffectTask task;
    private final InvestIntegrationService invest;
    private final String version;

    public ExpPlaceholderExpansion(ConfigManager configs, EffectService effects, ActiveEffectTask task,
                                   InvestIntegrationService invest, String version) {
        this.configs = configs;
        this.effects = effects;
        this.task = task;
        this.invest = invest;
        this.version = version;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "mirageexp";
    }

    @Override
    public @NotNull String getAuthor() {
        return "sawervatoryy";
    }

    @Override
    public @NotNull String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);
        if (key.equals("invest_bonus")) {
            return invest.formattedMultiplier();
        }
        if (player == null) {
            return "";
        }
        if (key.equals("active_effects")) {
            String list = task.activeKeys(player.getUniqueId()).stream()
                    .sorted()
                    .map(configs.messages()::effectName)
                    .collect(Collectors.joining(", "));
            return list.isEmpty() ? configs.messages().raw("status-empty-placeholder") : list;
        }
        if (key.startsWith("time_")) {
            String id = key.substring("time_".length());
            EffectOffer offer = configs.catalog().effects().get(id);
            EffectSet set = effects.player(player.getUniqueId());
            ActiveEffect active = set == null ? null : set.effects().get(offer == null ? id : offer.type());
            return active == null ? "0" : configs.messages().time(active.remaining(System.currentTimeMillis()));
        }
        return null;
    }
}
