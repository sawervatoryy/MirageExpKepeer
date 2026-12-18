package org.github.sawervatoryy.mirageExpKeeper.listener;

import org.bukkit.block.Crafter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.shop.ExpShopManager;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Наковальня и защита Артефакта.
 * <ul>
 *     <li>пустой Артефакт + пустой правый слот — привязка личных эффектов;</li>
 *     <li>Артефакт + заряженный Артефакт — объединение.</li>
 * </ul>
 */
public final class ArtifactListener implements Listener {

    private static final int RESULT_SLOT = 2;

    private final ConfigManager configs;
    private final ArtifactService artifacts;
    private final EffectService effects;
    private final ExpShopManager shop;
    private final ActiveEffectTask task;

    public ArtifactListener(ConfigManager configs, ArtifactService artifacts, EffectService effects,
                            ExpShopManager shop, ActiveEffectTask task) {
        this.configs = configs;
        this.artifacts = artifacts;
        this.effects = effects;
        this.shop = shop;
        this.task = task;
    }

    /**
     * @param source откуда переносить эффекты
     * @param target Артефакт-получатель
     */
    private record Merge(EffectSet source, UUID target) {
    }

    private Merge merge(Player player, AnvilInventory anvil, String renameText) {
        ItemStack left = anvil.getItem(0);
        ItemStack right = anvil.getItem(1);
        UUID target = artifacts.id(left);
        if (target == null || left.getAmount() != 1) {
            return null;
        }
        EffectSet existing = effects.artifact(target);
        boolean empty = existing == null || existing.effects().isEmpty();
        EffectSet source;
        if (right == null || right.getType().isAir()) {
            // Непустое поле переименования — обычное переименование, не вмешиваемся
            if (!empty || (renameText != null && !renameText.isBlank() && !renameText.equals(plainName(left)))) {
                return null;
            }
            source = effects.player(player.getUniqueId());
        } else {
            UUID other = artifacts.id(right);
            if (other == null || other.equals(target) || right.getAmount() != 1) {
                return null;
            }
            source = effects.artifact(other);
        }
        if (source == null || source.effects().isEmpty()) {
            return null;
        }
        boolean room = existing == null
                ? source.effects().size() <= configs.config().artifact().maxEffects()
                : shop.hasRoom(existing, source.effects().keySet());
        return room ? new Merge(source, target) : null;
    }

    private static String plainName(ItemStack item) {
        var name = item.getItemMeta().displayName();
        return name == null ? ""
                : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(name);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player)) {
            return;
        }
        AnvilInventory anvil = event.getInventory();
        Merge merge = merge(player, anvil, event.getView().getRenameText());
        if (merge == null) {
            ItemStack right = anvil.getItem(1);
            // Чужие предметы с Артефактом не комбинируются
            if (right != null && !right.getType().isAir()
                    && (artifacts.isArtifact(anvil.getItem(0)) || artifacts.isArtifact(right))) {
                event.setResult(null);
            }
            return;
        }
        // Предпросмотр: копия с будущим лором; настоящий перенос выполняется при клике
        ItemStack preview = anvil.getItem(0).clone();
        EffectSet existing = effects.artifact(merge.target());
        EffectSet view = new EffectSet(EffectSet.Kind.ARTIFACT, merge.target(), List.of(),
                configs.config().timerMode());
        if (existing != null) {
            view.effects().putAll(existing.effects());
        }
        view.effects().putAll(merge.source().effects());
        artifacts.render(preview, view);
        event.setResult(preview);
        event.getView().setRepairCost(1);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnvilTake(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory() instanceof AnvilInventory anvil)
                || event.getRawSlot() != RESULT_SLOT
                || !(event.getWhoClicked() instanceof Player player)
                || !artifacts.isArtifact(anvil.getItem(0))) {
            return;
        }
        String rename = event.getView() instanceof org.bukkit.inventory.view.AnvilView view
                ? view.getRenameText() : null;
        Merge merge = merge(player, anvil, rename);
        if (merge == null) {
            return;
        }
        // Операцию выполняем сами: уровни за неё не списываются
        event.setCancelled(true);
        boolean shift = event.isShiftClick();
        if (shift && player.getInventory().firstEmpty() < 0) {
            configs.messages().send(player, "inventory-full");
            return;
        }
        if (!shift && !player.getItemOnCursor().getType().isAir()) {
            return;
        }
        ItemStack result = anvil.getItem(0).clone();
        EffectSet target = effects.artifactOrCreate(merge.target());
        effects.transfer(merge.source(), target, merge.source().effects().keySet());
        artifacts.render(result, target);
        anvil.setItem(0, null);
        anvil.setItem(1, null);
        anvil.setItem(RESULT_SLOT, null);
        if (shift) {
            player.getInventory().addItem(result);
        } else {
            player.setItemOnCursor(result);
        }
        task.sync(player);
        configs.messages().send(player, "transferred");
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        if (Arrays.stream(event.getInventory().getMatrix()).anyMatch(artifacts::isArtifact)) {
            event.getInventory().setResult(null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onAutoCraft(CrafterCraftEvent event) {
        if (event.getBlock().getState() instanceof Crafter crafter
                && Arrays.stream(crafter.getInventory().getContents()).anyMatch(artifacts::isArtifact)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (artifacts.isArtifact(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }
}
