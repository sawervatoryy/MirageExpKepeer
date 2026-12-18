package org.github.sawervatoryy.mirageExpKeeper.listener;

import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.PluginConfig;
import org.github.sawervatoryy.mirageExpKeeper.invest.InvestIntegrationService;

/** Умножает опыт с мобов на глобальный бонус инвестиций. */
public final class MobDeathListener implements Listener {

    private final ConfigManager configs;
    private final InvestIntegrationService invest;

    public MobDeathListener(ConfigManager configs, InvestIntegrationService invest) {
        this.configs = configs;
        this.invest = invest;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        PluginConfig.Invest settings = configs.config().invest();
        int base = event.getDroppedExp();
        if (!settings.enabled() || base <= 0 || !(event.getEntity() instanceof Mob mob)
                || (settings.requirePlayerKiller() && mob.getKiller() == null)) {
            return;
        }
        event.setDroppedExp(base + invest.rollBonus(base));
    }
}
