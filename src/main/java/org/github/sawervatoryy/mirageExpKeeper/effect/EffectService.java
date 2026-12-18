package org.github.sawervatoryy.mirageExpKeeper.effect;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectRow;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.storage.StorageManager;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Кэш эффектов игроков и Артефактов. Изменения — только из главного потока. */
public final class EffectService {

    private final JavaPlugin plugin;
    private final ConfigManager configs;
    private final StorageManager storage;
    private final Map<UUID, EffectSet> players = new ConcurrentHashMap<>();
    private final Map<UUID, EffectSet> artifacts = new ConcurrentHashMap<>();

    public EffectService(JavaPlugin plugin, ConfigManager configs, StorageManager storage) {
        this.plugin = plugin;
        this.configs = configs;
        this.storage = storage;
    }

    /** Все Артефакты загружаются при старте, чтобы быть доступными сразу. */
    public void loadArtifacts() {
        storage.loadAll(EffectSet.Kind.ARTIFACT).join().forEach((id, rows) ->
                artifacts.put(id, set(EffectSet.Kind.ARTIFACT, id, rows)));
    }

    private EffectSet set(EffectSet.Kind kind, UUID owner, List<EffectRow> rows) {
        return new EffectSet(kind, owner, rows, configs.config().timerMode());
    }

    /** Загрузка из async-потока входа. */
    public void preload(UUID uuid) {
        if (!players.containsKey(uuid)) {
            players.putIfAbsent(uuid,
                    set(EffectSet.Kind.PLAYER, uuid, storage.load(EffectSet.Kind.PLAYER, uuid).join()));
        }
    }

    public EffectSet player(UUID uuid) {
        return players.get(uuid);
    }

    public EffectSet artifact(UUID id) {
        return artifacts.get(id);
    }

    public EffectSet artifactOrCreate(UUID id) {
        return artifacts.computeIfAbsent(id, key -> set(EffectSet.Kind.ARTIFACT, key, List.of()));
    }

    public Collection<EffectSet> loadedPlayers() {
        return players.values();
    }

    /** Выполняет действие в главном потоке, при необходимости загрузив данные игрока. */
    public void withPlayer(UUID uuid, Consumer<EffectSet> action, Runnable onError) {
        EffectSet cached = players.get(uuid);
        if (cached != null) {
            action.accept(cached);
            return;
        }
        storage.load(EffectSet.Kind.PLAYER, uuid).whenComplete((rows, error) -> {
            if (!plugin.isEnabled()) {
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (error != null) {
                    onError.run();
                } else {
                    action.accept(players.computeIfAbsent(uuid, id -> set(EffectSet.Kind.PLAYER, id, rows)));
                }
            });
        });
    }

    public void add(EffectSet set, EffectOffer offer, long millis) {
        long now = System.currentTimeMillis();
        set.effects()
                .computeIfAbsent(offer.type(), key -> new ActiveEffect(new EffectRow(key, 0, 0, 0, false)))
                .extend(millis, offer.level() - 1, configs.config().maxStackedMillis(),
                        configs.config().timerMode(), now);
        save(set);
    }

    public void togglePause(EffectSet set, ActiveEffect effect) {
        effect.paused(!effect.paused(), configs.config().timerMode(), System.currentTimeMillis());
        save(set);
    }

    /** Переносит эффекты между наборами; оба набора пишутся одной транзакцией. */
    public void transfer(EffectSet from, EffectSet to, Collection<String> keys) {
        long now = System.currentTimeMillis();
        for (String key : List.copyOf(keys)) {
            ActiveEffect source = from.effects().remove(key);
            if (source == null || source.remaining(now) <= 0) {
                continue;
            }
            to.effects()
                    .computeIfAbsent(key, k -> new ActiveEffect(new EffectRow(k, 0, 0, 0, false)))
                    .extend(source.remaining(now), source.amplifier(), configs.config().maxStackedMillis(),
                            configs.config().timerMode(), now);
        }
        write(from, to);
    }

    public void save(EffectSet set) {
        write(set);
    }

    private void write(EffectSet... sets) {
        EffectSet.Snapshot[] snapshots = new EffectSet.Snapshot[sets.length];
        for (int i = 0; i < sets.length; i++) {
            snapshots[i] = sets[i].takeSnapshot();
        }
        storage.save(snapshots).exceptionally(error -> {
            for (EffectSet set : sets) {
                set.markDirty();
            }
            plugin.getLogger().log(Level.SEVERE, "Эффекты не сохранены, повторим позже");
            return null;
        });
    }

    public void flush() {
        players.values().stream().filter(EffectSet::dirty).forEach(this::save);
        artifacts.values().stream().filter(EffectSet::dirty).forEach(this::save);
    }

    /** Сохраняет эффекты вышедшего игрока и выгружает их после успешной записи. */
    public void unload(UUID uuid) {
        EffectSet set = players.get(uuid);
        if (set == null) {
            return;
        }
        storage.save(set.takeSnapshot()).whenComplete((ignored, error) -> {
            if (error != null) {
                set.markDirty();
            } else if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (Bukkit.getPlayer(uuid) == null && !set.dirty()) {
                        players.remove(uuid, set);
                    }
                });
            }
        });
    }
}
