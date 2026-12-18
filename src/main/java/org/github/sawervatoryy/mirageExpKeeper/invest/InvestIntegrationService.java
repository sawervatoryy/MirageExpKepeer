package org.github.sawervatoryy.mirageExpKeeper.invest;

import org.bukkit.Bukkit;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.PluginConfig;
import org.github.sawervatoryy.mirageExpKeeper.hook.PapiBridge;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Глобальный бонус опыта от /invest: кэшируется и обновляется по таймеру в главном потоке. */
public final class InvestIntegrationService {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:[.,]\\d+)?");
    private static final Pattern COLORS = Pattern.compile("(?i)[&§]#[0-9a-f]{6}|[&§][0-9a-fk-orx]");

    private final ConfigManager configs;
    private volatile double multiplier = 1.0;

    public InvestIntegrationService(ConfigManager configs) {
        this.configs = configs;
    }

    public void refresh() {
        PluginConfig.Invest invest = configs.config().invest();
        if (!invest.enabled()) {
            multiplier = 1.0;
            return;
        }
        double value = invest.fallbackMultiplier();
        boolean available = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")
                && (!invest.requireMirageInvest() || Bukkit.getPluginManager().isPluginEnabled("MirageInvest"));
        if (available && !invest.placeholder().isBlank()) {
            var viewer = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
            String result = PapiBridge.apply(viewer, invest.placeholder());
            // Неразобранный плейсхолдер возвращается без изменений
            if (!result.equals(invest.placeholder())) {
                Matcher matcher = NUMBER.matcher(COLORS.matcher(result).replaceAll(""));
                if (matcher.find()) {
                    double number = Double.parseDouble(matcher.group().replace(',', '.'));
                    value = invest.valueType().equals("multiplier") ? number : 1.0 + number / 100.0;
                }
            }
        }
        multiplier = Math.max(1.0, Math.min(invest.maxMultiplier(), value));
    }

    public double multiplier() {
        return multiplier;
    }

    public long bonusPercent() {
        return Math.round((multiplier - 1.0) * 100.0);
    }

    public String formattedMultiplier() {
        return String.format(Locale.ROOT, "%.2f", multiplier);
    }

    /** Бонусный опыт с вероятностным округлением дробной части (в среднем точно). */
    public int rollBonus(int baseExp) {
        double bonus = baseExp * (multiplier - 1.0);
        int whole = (int) bonus;
        return ThreadLocalRandom.current().nextDouble() < bonus - whole ? whole + 1 : whole;
    }
}
