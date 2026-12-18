package org.github.sawervatoryy.mirageExpKeeper;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ItemSerializer;
import org.github.sawervatoryy.mirageExpKeeper.command.ExpKeeperCommand;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.editor.EditorGUI;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.gui.GuiAnimationService;
import org.github.sawervatoryy.mirageExpKeeper.gui.MenuHolder;
import org.github.sawervatoryy.mirageExpKeeper.gui.ShopGUI;
import org.github.sawervatoryy.mirageExpKeeper.hook.ExpPlaceholderExpansion;
import org.github.sawervatoryy.mirageExpKeeper.input.ChatInputService;
import org.github.sawervatoryy.mirageExpKeeper.invest.InvestIntegrationService;
import org.github.sawervatoryy.mirageExpKeeper.listener.ArtifactListener;
import org.github.sawervatoryy.mirageExpKeeper.listener.ChatListener;
import org.github.sawervatoryy.mirageExpKeeper.listener.EffectListener;
import org.github.sawervatoryy.mirageExpKeeper.listener.GuiListener;
import org.github.sawervatoryy.mirageExpKeeper.listener.MobDeathListener;
import org.github.sawervatoryy.mirageExpKeeper.shop.ExpShopManager;
import org.github.sawervatoryy.mirageExpKeeper.storage.SqliteStorageManager;
import org.github.sawervatoryy.mirageExpKeeper.storage.StorageManager;

import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

/** Точка входа: создаёт сервисы и связывает их между собой. */
public final class MirageExpKeeper extends JavaPlugin {

    private static final long FLUSH_PERIOD_TICKS = 600L;

    private ConfigManager configs;
    private StorageManager storage;
    private EffectService effects;
    private ActiveEffectTask effectTask;
    private InvestIntegrationService invest;
    private ShopGUI shopGui;
    private EditorGUI editorGui;
    private BukkitTask investTask;

    @Override
    public void onEnable() {
        configs = new ConfigManager(this);
        ArtifactService artifacts;
        try {
            configs.loadNow();
            storage = new SqliteStorageManager(getDataFolder(), getLogger());
            storage.init().join();
            effects = new EffectService(this, configs, storage);
            effects.loadArtifacts();
            artifacts = new ArtifactService(this, configs);
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "Не удалось запустить плагин", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        ItemSerializer serializer = new ItemSerializer(getLogger());
        effectTask = new ActiveEffectTask(configs, effects, artifacts);
        invest = new InvestIntegrationService(configs);
        ExpShopManager shop = new ExpShopManager(configs, effects, effectTask, artifacts, serializer);
        ChatInputService chat = new ChatInputService(this, configs);
        shopGui = new ShopGUI(configs, shop, effects, artifacts, serializer, invest,
                new GuiAnimationService(this, configs));
        editorGui = new EditorGUI(configs, artifacts, serializer, chat);

        GuiListener guiListener = new GuiListener(this, configs, editorGui);
        List.of(guiListener,
                        new ArtifactListener(configs, artifacts, effects, shop, effectTask),
                        new EffectListener(this, effects, effectTask, chat, guiListener),
                        new ChatListener(chat),
                        new MobDeathListener(configs, invest))
                .forEach(listener -> getServer().getPluginManager().registerEvents(listener, this));

        PluginCommand command = Objects.requireNonNull(getCommand("expkeeper"));
        ExpKeeperCommand executor = new ExpKeeperCommand(
                configs, shopGui, editorGui, effects, effectTask, artifacts, this::reload);
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getServer().getScheduler().runTaskTimer(this, () -> {
            effectTask.run();
            Bukkit.getOnlinePlayers().forEach(shopGui::refresh);
        }, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, effects::flush, FLUSH_PERIOD_TICKS, FLUSH_PERIOD_TICKS);
        scheduleInvestRefresh();

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new ExpPlaceholderExpansion(configs, effects, effectTask, invest, getPluginMeta().getVersion())
                    .register();
        }
        // Загрузка плагина на уже работающем сервере
        for (Player player : Bukkit.getOnlinePlayers()) {
            effects.withPlayer(player.getUniqueId(), set -> effectTask.sync(player), () -> { });
        }
    }

    @Override
    public void onDisable() {
        closeMenus();
        if (effectTask != null) {
            Bukkit.getOnlinePlayers().forEach(effectTask::clear);
        }
        if (effects != null) {
            effects.flush();
            // Сохраняем всех онлайн-игроков, чтобы зафиксировать остаток времени
            effects.loadedPlayers().forEach(effects::save);
        }
        if (storage != null) {
            storage.shutdown();
        }
        if (configs != null) {
            configs.shutdown();
        }
    }

    private void closeMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof MenuHolder holder) {
                holder.stopAnimation();
                player.closeInventory();
            }
        }
    }

    private void reload(CommandSender sender) {
        configs.reload(error -> {
            if (error != null) {
                getLogger().log(Level.SEVERE, "Ошибка перезагрузки", error);
                configs.messages().send(sender, "reload-error");
                return;
            }
            closeMenus();
            editorGui.discardDraft();
            shopGui.invalidate();
            scheduleInvestRefresh();
            configs.messages().send(sender, "reloaded");
        });
    }

    private void scheduleInvestRefresh() {
        if (investTask != null) {
            investTask.cancel();
        }
        investTask = getServer().getScheduler().runTaskTimer(
                this, invest::refresh, 20L, configs.config().invest().refreshTicks());
    }
}
