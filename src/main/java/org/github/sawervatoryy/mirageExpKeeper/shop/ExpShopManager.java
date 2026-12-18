package org.github.sawervatoryy.mirageExpKeeper.shop;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ItemSerializer;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpAmount;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpMathUtil;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.model.Price;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopItem;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Покупки за опыт и перенос эффектов на Артефакт. */
public final class ExpShopManager {

    private final ConfigManager configs;
    private final EffectService effects;
    private final ActiveEffectTask task;
    private final ArtifactService artifacts;
    private final ItemSerializer serializer;

    public ExpShopManager(ConfigManager configs, EffectService effects, ActiveEffectTask task,
                          ArtifactService artifacts, ItemSerializer serializer) {
        this.configs = configs;
        this.effects = effects;
        this.task = task;
        this.artifacts = artifacts;
        this.serializer = serializer;
    }

    public void buyArtifact(Player player) {
        if (configs.catalog().artifactEnabled()) {
            buy(player, artifacts.create(), configs.catalog().artifactPrice());
        } else {
            configs.messages().send(player, "offer-changed");
        }
    }

    public void buyItem(Player player, ShopItem item) {
        // Товар мог быть удалён или изменён, пока меню было открыто
        if (!configs.catalog().items().contains(item)) {
            configs.messages().send(player, "offer-changed");
            return;
        }
        serializer.decode(item.data()).ifPresent(stack -> buy(player, stack, item.price()));
    }

    private void buy(Player player, ItemStack stack, Price price) {
        if (!fits(player, stack)) {
            configs.messages().send(player, "inventory-full");
            return;
        }
        if (!charge(player, price)) {
            return;
        }
        player.getInventory().addItem(stack).values()
                .forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
        success(player, "bought-item", Map.of("price", describe(price)));
    }

    public void buyEffect(Player player, EffectOffer offer) {
        if (!offer.equals(configs.catalog().effects().get(offer.id())) || !offer.enabled()
                || ActiveEffectTask.type(offer.type()) == null) {
            configs.messages().send(player, "offer-changed");
            return;
        }
        EffectSet set = effects.player(player.getUniqueId());
        if (set == null) {
            configs.messages().send(player, "data-error");
            return;
        }
        ActiveEffect active = set.effects().get(offer.type());
        if (active != null
                && active.remaining(System.currentTimeMillis()) >= configs.config().maxStackedMillis() - 60_000) {
            configs.messages().send(player, "effect-max");
            return;
        }
        if (!charge(player, offer.price())) {
            return;
        }
        effects.add(set, offer, offer.durationSeconds() * 1000);
        task.sync(player);
        success(player, "bought-effect", Map.of("effect", offer.name(), "price", describe(offer.price())));
    }

    /** Списывает точное количество очков опыта. */
    private boolean charge(Player player, Price price) {
        long cost = price.cost(player, configs.config().priceMode());
        long current = ExpMathUtil.getPoints(player);
        if (cost > current) {
            configs.messages().send(player, "not-enough-exp", Map.of("price", describe(price)));
            return false;
        }
        ExpMathUtil.setPoints(player, current - cost);
        return true;
    }

    public String describe(Price price) {
        return configs.messages().format(
                price.unit() == ExpAmount.Unit.LEVELS ? "price-levels" : "price-points",
                Map.of("amount", Text.number(price.amount())));
    }

    private static boolean fits(Player player, ItemStack stack) {
        int left = stack.getAmount();
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                left -= stack.getMaxStackSize();
            } else if (slot.isSimilar(stack)) {
                left -= Math.max(0, stack.getMaxStackSize() - slot.getAmount());
            }
        }
        return left <= 0;
    }

    /** Переносит все личные эффекты на пустой Артефакт в руке. */
    public void transferAll(Player player) {
        transfer(player, null);
    }

    /** Переносит один эффект на Артефакт в руке. */
    public void transferOne(Player player, String key) {
        transfer(player, key);
    }

    private void transfer(Player player, String key) {
        PlayerInventory inventory = player.getInventory();
        boolean offhand = artifacts.isArtifact(inventory.getItemInOffHand());
        ItemStack item = (offhand ? inventory.getItemInOffHand() : inventory.getItemInMainHand()).clone();
        UUID id = artifacts.id(item);
        EffectSet own = effects.player(player.getUniqueId());
        if (id == null || item.getAmount() != 1) {
            configs.messages().send(player, "artifact-not-held");
            return;
        }
        if (own == null) {
            configs.messages().send(player, "data-error");
            return;
        }
        Collection<String> keys = key == null ? List.copyOf(own.effects().keySet()) : List.of(key);
        if (keys.isEmpty() || !own.effects().keySet().containsAll(keys)) {
            configs.messages().send(player, "no-effects");
            return;
        }
        EffectSet target = effects.artifactOrCreate(id);
        if (key == null && !target.effects().isEmpty()) {
            configs.messages().send(player, "artifact-not-empty");
            return;
        }
        if (!hasRoom(target, keys)) {
            configs.messages().send(player, "artifact-full");
            return;
        }
        effects.transfer(own, target, keys);
        artifacts.render(item, target);
        if (offhand) {
            inventory.setItemInOffHand(item);
        } else {
            inventory.setItemInMainHand(item);
        }
        task.sync(player);
        success(player, "transferred", Map.of());
    }

    /** Поместятся ли эффекты с учётом лимита Артефакта. */
    public boolean hasRoom(EffectSet target, Collection<String> incoming) {
        long added = incoming.stream().filter(k -> !target.effects().containsKey(k)).count();
        return target.effects().size() + added <= configs.config().artifact().maxEffects();
    }

    private void success(Player player, String key, Map<String, String> values) {
        configs.messages().send(player, key, values);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.1f);
    }
}
