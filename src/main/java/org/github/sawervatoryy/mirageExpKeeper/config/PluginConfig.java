package org.github.sawervatoryy.mirageExpKeeper.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.github.sawervatoryy.mirageExpKeeper.model.Price;
import org.github.sawervatoryy.mirageExpKeeper.model.TimerMode;

import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** Типизированный снимок config.yml. */
public record PluginConfig(
        boolean menuAnimation,
        int animationStepTicks,
        long clickCooldownMillis,
        int chatInputTimeoutSeconds,
        TimerMode timerMode,
        long maxStackedMillis,
        Price.Mode priceMode,
        boolean effectParticles,
        Artifact artifact,
        Invest invest) {

    public enum Activation { OFFHAND, INVENTORY }

    public record Artifact(Material material, String headTexture, String name, List<String> lore,
                           String emptyLine, String effectLine, Activation activation,
                           int maxActive, int maxEffects, boolean glowWhenCharged) {
    }

    public record Invest(boolean enabled, boolean requireMirageInvest, String placeholder, String valueType,
                         double fallbackMultiplier, double maxMultiplier, int refreshTicks,
                         boolean requirePlayerKiller, String command) {
    }

    public static PluginConfig from(FileConfiguration yaml, Logger logger) {
        Material material = Material.matchMaterial(yaml.getString("artifact.material", "HEART_OF_THE_SEA"));
        if (material == null || !material.isItem() || material.isAir()) {
            logger.warning("config.yml: неизвестный artifact.material, используется HEART_OF_THE_SEA");
            material = Material.HEART_OF_THE_SEA;
        }
        Artifact artifact = new Artifact(
                material,
                yaml.getString("artifact.head-texture", ""),
                yaml.getString("artifact.name", "&#00ACFFАртефакт"),
                List.copyOf(yaml.getStringList("artifact.lore")),
                yaml.getString("artifact.empty-line", "&7Пусто"),
                yaml.getString("artifact.effect-line", "&f{effect} {level} &#00ACFF[{time}]"),
                option(Activation.class, yaml.getString("artifact.activation"), Activation.OFFHAND, logger),
                Math.max(1, yaml.getInt("artifact.max-active", 1)),
                Math.max(1, yaml.getInt("artifact.max-effects", 8)),
                yaml.getBoolean("artifact.glow-when-charged", true));
        Invest invest = new Invest(
                yaml.getBoolean("invest.enabled", true),
                yaml.getBoolean("invest.require-mirageinvest", true),
                yaml.getString("invest.placeholder", "%mirageinvest_bonus_exp%"),
                yaml.getString("invest.value-type", "percent").toLowerCase(Locale.ROOT),
                Math.max(1.0, yaml.getDouble("invest.fallback-multiplier", 1.0)),
                Math.max(1.0, yaml.getDouble("invest.max-multiplier", 5.0)),
                Math.max(20, yaml.getInt("invest.refresh-ticks", 100)),
                yaml.getBoolean("invest.require-player-killer", true),
                yaml.getString("invest.command", "invest"));
        return new PluginConfig(
                yaml.getBoolean("menu-animation", true),
                Math.max(1, Math.min(2, yaml.getInt("animation-step-ticks", 1))),
                Math.max(100, yaml.getLong("click-cooldown-ms", 350)),
                Math.max(5, yaml.getInt("chat-input-timeout-seconds", 30)),
                option(TimerMode.class, yaml.getString("timer-mode"), TimerMode.REAL_TIME, logger),
                Math.max(1, yaml.getLong("max-stacked-hours", 72)) * 3_600_000L,
                option(Price.Mode.class, yaml.getString("level-price-mode"), Price.Mode.FIXED, logger),
                yaml.getBoolean("effect-particles", false),
                artifact,
                invest);
    }

    private static <E extends Enum<E>> E option(Class<E> type, String value, E fallback, Logger logger) {
        if (value == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            logger.warning("config.yml: неизвестное значение " + value + ", используется " + fallback);
            return fallback;
        }
    }
}
