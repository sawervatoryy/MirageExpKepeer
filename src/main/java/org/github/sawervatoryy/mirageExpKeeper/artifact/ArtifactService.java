package org.github.sawervatoryy.mirageExpKeeper.artifact;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.PluginConfig;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Предмет «Артефакт». В самом предмете хранится только его UUID,
 * эффекты и таймеры — в базе, поэтому копии предмета не умножают время.
 */
public final class ArtifactService {

    private final ConfigManager configs;
    private final NamespacedKey idKey;
    private final NamespacedKey stateKey;

    public ArtifactService(JavaPlugin plugin, ConfigManager configs) {
        this.configs = configs;
        this.idKey = new NamespacedKey(plugin, "artifact_id");
        this.stateKey = new NamespacedKey(plugin, "artifact_state");
    }

    /** UUID Артефакта или null, если это другой предмет. */
    public UUID id(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public boolean isArtifact(ItemStack item) {
        return id(item) != null;
    }

    /** Новый пустой Артефакт с уникальным UUID. */
    public ItemStack create() {
        PluginConfig.Artifact settings = configs.config().artifact();
        ItemStack item = new ItemStack(settings.material());
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, UUID.randomUUID().toString());
        meta.setMaxStackSize(1);
        if (settings.material() == Material.PLAYER_HEAD && !settings.headTexture().isBlank()
                && meta instanceof SkullMeta skull) {
            PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(settings.headTexture().getBytes()));
            profile.setProperty(new ProfileProperty("textures", settings.headTexture()));
            skull.setPlayerProfile(profile);
        }
        item.setItemMeta(meta);
        render(item, null);
        return item;
    }

    /**
     * Обновляет название и лор, только если видимое содержимое изменилось.
     *
     * @return true, если предмет изменён
     */
    public boolean render(ItemStack item, EffectSet set) {
        PluginConfig.Artifact settings = configs.config().artifact();
        List<String> effectLines = describe(set);
        List<String> lines = new ArrayList<>();
        for (String line : settings.lore()) {
            if (line.equals("{effects}")) {
                lines.addAll(effectLines.isEmpty() ? List.of(settings.emptyLine()) : effectLines);
            } else {
                lines.add(line);
            }
        }
        String state = Integer.toHexString((settings.name() + lines + settings.glowWhenCharged()).hashCode());
        ItemMeta meta = item.getItemMeta();
        if (state.equals(meta.getPersistentDataContainer().get(stateKey, PersistentDataType.STRING))) {
            return false;
        }
        meta.getPersistentDataContainer().set(stateKey, PersistentDataType.STRING, state);
        meta.displayName(Text.item(settings.name()));
        meta.lore(lines.stream().<Component>map(Text::item).toList());
        Boolean glint = settings.glowWhenCharged() && !effectLines.isEmpty() ? Boolean.TRUE : null;
        meta.setEnchantmentGlintOverride(glint);
        item.setItemMeta(meta);
        return true;
    }

    private List<String> describe(EffectSet set) {
        if (set == null) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        return set.effects().values().stream()
                .filter(effect -> effect.remaining(now) > 0)
                .sorted(Comparator.comparing(ActiveEffect::key))
                .map(effect -> Text.apply(configs.config().artifact().effectLine(), Map.of(
                        "effect", configs.messages().effectName(effect.key()),
                        "level", Text.roman(effect.amplifier() + 1),
                        "time", configs.messages().time(effect.remaining(now)))))
                .toList();
    }
}
