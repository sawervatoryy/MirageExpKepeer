package org.github.sawervatoryy.mirageExpKeeper.effect;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.PluginConfig;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.model.TimerMode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Раз в секунду списывает время, накладывает эффекты и снимает завершившиеся. */
public final class ActiveEffectTask implements Runnable {

    /*
     * Длительность обновляется редко: если продлевать каждую секунду,
     * регенерация срабатывала бы заметно чаще ванильной.
     * Порог выше 200 тиков, чтобы не мерцало ночное зрение.
     */
    private static final int APPLY_TICKS = 600;
    private static final int REFRESH_BELOW_TICKS = 240;
    private static final int OFFHAND_SLOT = 40;
    private static final int STORAGE_SLOTS = 36;

    private final ConfigManager configs;
    private final EffectService effects;
    private final ArtifactService artifacts;
    /** Что наложено нами: игрок → (ключ эффекта → усилитель). */
    private final Map<UUID, Map<String, Integer>> applied = new ConcurrentHashMap<>();
    private long lastRun = System.currentTimeMillis();

    public ActiveEffectTask(ConfigManager configs, EffectService effects, ArtifactService artifacts) {
        this.configs = configs;
        this.effects = effects;
        this.artifacts = artifacts;
    }

    @Override
    public void run() {
        long now = System.currentTimeMillis();
        long elapsed = Math.min(5_000, now - lastRun);
        lastRun = now;
        // Артефакт (и его копии) расходует время не более раза за проход
        Set<UUID> consumed = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            update(player, elapsed, consumed);
        }
    }

    /** Немедленно восстанавливает эффекты (вход, возрождение, молоко, покупка). */
    public void sync(Player player) {
        if (player.isOnline()) {
            update(player, 0, new HashSet<>());
        }
    }

    public Set<String> activeKeys(UUID uuid) {
        return Set.copyOf(applied.getOrDefault(uuid, Map.of()).keySet());
    }

    private void update(Player player, long elapsed, Set<UUID> consumed) {
        if (player.isDead()) {
            return;
        }
        Map<String, Integer> desired = new HashMap<>();
        EffectSet own = effects.player(player.getUniqueId());
        if (own != null) {
            tick(own, elapsed, player);
            collect(own, desired);
        }
        scanArtifacts(player, elapsed, consumed, desired);
        apply(player, desired);
    }

    private void scanArtifacts(Player player, long elapsed, Set<UUID> consumed, Map<String, Integer> desired) {
        PluginConfig.Artifact settings = configs.config().artifact();
        PlayerInventory inventory = player.getInventory();
        Set<UUID> active = new HashSet<>();
        // Левая рука первой — у неё приоритет в лимите max-active
        for (int i = -1; i < STORAGE_SLOTS; i++) {
            int slot = i < 0 ? OFFHAND_SLOT : i;
            ItemStack item = inventory.getItem(slot);
            UUID id = artifacts.id(item);
            if (id == null) {
                continue;
            }
            EffectSet set = effects.artifact(id);
            boolean enabled = slot == OFFHAND_SLOT || settings.activation() == PluginConfig.Activation.INVENTORY;
            if (set != null) {
                tick(set, 0, null);
                if (enabled && !set.effects().isEmpty() && active.size() < settings.maxActive() && active.add(id)) {
                    if (consumed.add(id)) {
                        tick(set, elapsed, null);
                    }
                    collect(set, desired);
                }
            }
            if (artifacts.render(item, set)) {
                inventory.setItem(slot, item);
            }
        }
    }

    private void tick(EffectSet set, long elapsed, Player notify) {
        long now = System.currentTimeMillis();
        boolean onlineOnly = configs.config().timerMode() == TimerMode.ONLINE_ONLY;
        boolean expired = false;
        for (ActiveEffect effect : set.effects().values()) {
            if (onlineOnly && elapsed > 0 && !effect.paused()) {
                effect.consume(elapsed);
                set.markDirty();
            }
            if (effect.remaining(now) <= 0) {
                set.effects().remove(effect.key());
                expired = true;
                if (notify != null) {
                    configs.messages().send(notify, "effect-expired",
                            Map.of("effect", configs.messages().effectName(effect.key())));
                }
            }
        }
        if (expired) {
            effects.save(set);
        }
    }

    private void collect(EffectSet set, Map<String, Integer> desired) {
        for (ActiveEffect effect : set.effects().values()) {
            if (!effect.paused()) {
                desired.merge(effect.key(), effect.amplifier(), Math::max);
            }
        }
    }

    private void apply(Player player, Map<String, Integer> desired) {
        Map<String, Integer> previous = applied.getOrDefault(player.getUniqueId(), Map.of());
        previous.forEach((key, amplifier) -> {
            if (!amplifier.equals(desired.get(key))) {
                remove(player, key, amplifier);
            }
        });
        boolean particles = configs.config().effectParticles();
        desired.forEach((key, amplifier) -> {
            PotionEffectType type = type(key);
            if (type == null) {
                return;
            }
            PotionEffect current = player.getPotionEffect(type);
            if (current == null || current.getAmplifier() < amplifier
                    || (current.getAmplifier() == amplifier && !current.isInfinite()
                    && current.getDuration() < REFRESH_BELOW_TICKS)) {
                player.addPotionEffect(new PotionEffect(type, APPLY_TICKS, amplifier, false, particles, true));
            }
        });
        applied.put(player.getUniqueId(), Map.copyOf(desired));
    }

    /** Снимает только то, что похоже на наложенное плагином, не трогая зелья и маяки подольше. */
    private void remove(Player player, String key, int amplifier) {
        PotionEffectType type = type(key);
        if (type == null) {
            return;
        }
        PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() == amplifier && !current.isInfinite()
                && current.getDuration() <= APPLY_TICKS) {
            player.removePotionEffect(type);
        }
    }

    /** Эффекты очищены игрой (смерть). */
    public void forget(UUID uuid) {
        applied.remove(uuid);
    }

    public void clear(Player player) {
        Map<String, Integer> previous = applied.remove(player.getUniqueId());
        if (previous != null) {
            previous.forEach((key, amplifier) -> remove(player, key, amplifier));
        }
    }

    public static PotionEffectType type(String key) {
        NamespacedKey namespaced = NamespacedKey.fromString(key);
        return namespaced == null ? null : PotionEffectType.getByKey(namespaced);
    }
}
