package org.github.sawervatoryy.mirageExpKeeper.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpAmount;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.Price;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopCatalog;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopItem;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Все YAML-файлы плагина. Чтение при перезагрузке и запись из редактора идут в одном
 * IO-потоке, поэтому не пересекаются.
 */
public final class ConfigManager {

    private record Bundle(PluginConfig config, Messages messages, MenuConfig menu, ShopCatalog catalog) {
    }

    private static final Pattern DURATION = Pattern.compile("^(\\d{1,7})\\s*([smhd])$");

    private final JavaPlugin plugin;
    private final ExecutorService io = Executors.newSingleThreadExecutor(task -> new Thread(task, "MirageExpKeeper-IO"));
    private volatile Bundle bundle;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public PluginConfig config() {
        return bundle.config();
    }

    public Messages messages() {
        return bundle.messages();
    }

    public MenuConfig menu() {
        return bundle.menu();
    }

    public ShopCatalog catalog() {
        return bundle.catalog();
    }

    /** Синхронная загрузка — только при старте сервера. */
    public void loadNow() {
        bundle = read();
    }

    /** {@code after} вызывается в главном потоке, аргумент null при успехе. */
    public void reload(Consumer<Throwable> after) {
        CompletableFuture.supplyAsync(this::read, io).whenComplete((loaded, error) -> sync(() -> {
            if (loaded != null) {
                bundle = loaded;
            }
            after.accept(error);
        }));
    }

    /**
     * Записывает ассортимент и после успеха делает его действующим.
     * Вызывать из главного потока; переданный объект дальше не изменять.
     */
    public void saveCatalog(ShopCatalog catalog, Consumer<Throwable> after) {
        String items = itemsYaml(catalog).saveToString();
        String effects = effectsYaml(catalog).saveToString();
        CompletableFuture.runAsync(() -> {
            write("items.yml", items);
            write("effects.yml", effects);
        }, io).whenComplete((ignored, error) -> sync(() -> {
            if (error == null) {
                Bundle old = bundle;
                bundle = new Bundle(old.config(), old.messages(), old.menu(), catalog);
            } else {
                plugin.getLogger().log(Level.SEVERE, "Не удалось сохранить ассортимент", error);
            }
            after.accept(error);
        }));
    }

    public void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("Запись конфигов не успела завершиться");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void sync(Runnable task) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    private void write(String name, String content) {
        try {
            File target = new File(plugin.getDataFolder(), name);
            File temp = new File(plugin.getDataFolder(), name + ".tmp");
            Files.writeString(temp.toPath(), content, StandardCharsets.UTF_8);
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось записать " + name, exception);
        }
    }

    private Bundle read() {
        return new Bundle(
                PluginConfig.from(yaml("config.yml", true), plugin.getLogger()),
                new Messages(yaml("lang.yml", true)),
                MenuConfig.from(yaml("menus.yml", false), plugin.getLogger()),
                catalog(yaml("items.yml", false), yaml("effects.yml", false)));
    }

    private YamlConfiguration yaml(String name, boolean withDefaults) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (Exception exception) {
            throw new IllegalStateException("Ошибка в файле " + name + ": " + exception.getMessage(), exception);
        }
        if (withDefaults) {
            try (InputStream stream = plugin.getResource(name)) {
                if (stream != null) {
                    try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                        yaml.setDefaults(YamlConfiguration.loadConfiguration(reader));
                    }
                }
            } catch (IOException exception) {
                plugin.getLogger().warning("Не удалось прочитать значения по умолчанию: " + name);
            }
        }
        return yaml;
    }

    private ShopCatalog catalog(YamlConfiguration items, YamlConfiguration effects) {
        Price fallback = new Price(30, ExpAmount.Unit.LEVELS);
        List<ShopItem> shopItems = new ArrayList<>();
        ConfigurationSection section = items.getConfigurationSection("items");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                String data = section.getString(id + ".data");
                if (data != null) {
                    shopItems.add(new ShopItem(id, data, Price.parse(section.getString(id + ".price"), fallback)));
                }
            }
        }
        Map<String, EffectOffer> offers = new LinkedHashMap<>();
        ConfigurationSection list = effects.getConfigurationSection("effects");
        if (list != null) {
            for (String id : list.getKeys(false)) {
                ConfigurationSection offer = list.getConfigurationSection(id);
                if (offer == null) {
                    continue;
                }
                Material icon = Material.matchMaterial(offer.getString("icon", "POTION"));
                offers.put(id.toLowerCase(Locale.ROOT), new EffectOffer(
                        id.toLowerCase(Locale.ROOT),
                        offer.getString("type", id).toLowerCase(Locale.ROOT),
                        offer.getInt("level", 1),
                        Price.parse(offer.getString("price"), fallback),
                        seconds(offer.getString("duration", "12h")),
                        icon != null && icon.isItem() && !icon.isAir() ? icon : Material.POTION,
                        offer.getString("name", id),
                        offer.getBoolean("enabled", true)));
            }
        }
        return new ShopCatalog(items.getBoolean("artifact.enabled", true),
                Price.parse(items.getString("artifact.price"), fallback), shopItems, offers);
    }

    private long seconds(String raw) {
        Matcher matcher = DURATION.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if (!matcher.matches()) {
            plugin.getLogger().warning("effects.yml: некорректная длительность " + raw + ", используется 12h");
            return 43_200;
        }
        long value = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "s" -> value;
            case "m" -> value * 60;
            case "h" -> value * 3600;
            default -> value * 86_400;
        };
    }

    private static YamlConfiguration itemsYaml(ShopCatalog catalog) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("artifact.enabled", catalog.artifactEnabled());
        yaml.set("artifact.price", catalog.artifactPrice().serialize());
        for (ShopItem item : catalog.items()) {
            yaml.set("items." + item.id() + ".price", item.price().serialize());
            yaml.set("items." + item.id() + ".data", item.data());
        }
        return yaml;
    }

    private static YamlConfiguration effectsYaml(ShopCatalog catalog) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (EffectOffer offer : catalog.effects().values()) {
            String path = "effects." + offer.id() + ".";
            long s = offer.durationSeconds();
            yaml.set(path + "type", offer.type());
            yaml.set(path + "name", offer.name());
            yaml.set(path + "level", offer.level());
            yaml.set(path + "price", offer.price().serialize());
            yaml.set(path + "duration", s % 3600 == 0 ? s / 3600 + "h" : s % 60 == 0 ? s / 60 + "m" : s + "s");
            yaml.set(path + "icon", offer.icon().name());
            yaml.set(path + "enabled", offer.enabled());
        }
        return yaml;
    }
}
