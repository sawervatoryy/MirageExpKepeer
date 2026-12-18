package org.github.sawervatoryy.mirageExpKeeper.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ItemSerializer;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.MenuConfig;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.invest.InvestIntegrationService;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpMathUtil;
import org.github.sawervatoryy.mirageExpKeeper.model.ActiveEffect;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopCatalog;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopItem;
import org.github.sawervatoryy.mirageExpKeeper.shop.ExpShopManager;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Меню магазина с двумя вкладками. */
public final class ShopGUI {

    public enum Tab { ITEMS, EFFECTS }

    private static final class ShopHolder extends MenuHolder {
        private Tab tab;
        private int page;

        private ShopHolder(String title) {
            super(title);
        }
    }

    private final ConfigManager configs;
    private final ExpShopManager shop;
    private final EffectService effects;
    private final ArtifactService artifacts;
    private final ItemSerializer serializer;
    private final InvestIntegrationService invest;
    private final GuiAnimationService animations;
    private ItemStack artifactHead;

    public ShopGUI(ConfigManager configs, ExpShopManager shop, EffectService effects, ArtifactService artifacts,
                   ItemSerializer serializer, InvestIntegrationService invest, GuiAnimationService animations) {
        this.configs = configs;
        this.shop = shop;
        this.effects = effects;
        this.artifacts = artifacts;
        this.serializer = serializer;
        this.invest = invest;
        this.animations = animations;
    }

    /** Сброс кэша после перезагрузки конфига. */
    public void invalidate() {
        artifactHead = null;
    }

    public void open(Player player, Tab tab) {
        effects.withPlayer(player.getUniqueId(), set -> {
            if (!player.isOnline()) {
                return;
            }
            ShopHolder holder = new ShopHolder(configs.menu().shopTitle());
            holder.tab = tab;
            player.openInventory(holder.getInventory());
            animations.play(player, holder, layout(player, holder));
        }, () -> configs.messages().send(player, "data-error"));
    }

    /** Обновляет таймеры и опыт в открытом меню (раз в секунду и после действий). */
    public void refresh(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof ShopHolder holder
                && !holder.animating()) {
            Map<Integer, ItemStack> layout = layout(player, holder);
            for (int slot = 0; slot < MenuConfig.SIZE; slot++) {
                ItemStack item = layout.get(slot);
                ItemStack old = holder.getInventory().getItem(slot);
                if (item == null ? old != null : !item.equals(old)) {
                    holder.getInventory().setItem(slot, item);
                }
            }
        }
    }

    private void switchTo(Player player, ShopHolder holder, Tab tab) {
        if (holder.tab != tab) {
            holder.tab = tab;
            holder.page = 0;
            animations.play(player, holder, layout(player, holder));
        }
    }

    private Map<Integer, ItemStack> layout(Player player, ShopHolder holder) {
        MenuConfig menu = configs.menu();
        Map<Integer, ItemStack> layout = new HashMap<>();
        holder.actions().clear();
        menu.borderSlots().forEach(slot -> layout.put(slot, Items.named(menu.border(), " ", List.of())));
        menu.accentSlots().forEach(slot -> layout.put(slot, Items.named(menu.accent(), " ", List.of())));

        List<Entry> entries = holder.tab == Tab.ITEMS ? itemEntries(player) : effectEntries(player);
        int size = menu.content().size();
        int pages = Math.max(1, (entries.size() + size - 1) / size);
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        for (int i = 0; i < size && holder.page * size + i < entries.size(); i++) {
            Entry entry = entries.get(holder.page * size + i);
            put(layout, holder, menu.content().get(i), entry.icon(), entry.action());
        }

        Map<String, String> values = Map.of(
                "level", Integer.toString(player.getLevel()),
                "xp", Text.number(ExpMathUtil.getPoints(player)),
                "multiplier", invest.formattedMultiplier(),
                "percent", Long.toString(invest.bonusPercent()),
                "page", Integer.toString(holder.page + 1),
                "pages", Integer.toString(pages));

        button(layout, holder, "tab-items", values, event -> switchTo(player, holder, Tab.ITEMS));
        button(layout, holder, "tab-effects", values, event -> switchTo(player, holder, Tab.EFFECTS));
        button(layout, holder, "info", values, null);
        button(layout, holder, "invest", values, event -> {
            player.closeInventory();
            player.performCommand(configs.config().invest().command());
        });
        button(layout, holder, "close", values, event -> player.closeInventory());
        if (holder.page > 0) {
            button(layout, holder, "prev", values, event -> {
                holder.page--;
                refresh(player);
            });
        }
        if (holder.page < pages - 1) {
            button(layout, holder, "next", values, event -> {
                holder.page++;
                refresh(player);
            });
        }
        if (holder.tab == Tab.EFFECTS) {
            button(layout, holder, "transfer", values, event -> {
                shop.transferAll(player);
                refresh(player);
            });
        }
        return layout;
    }

    private record Entry(ItemStack icon, Consumer<InventoryClickEvent> action) {
    }

    private List<Entry> itemEntries(Player player) {
        ShopCatalog catalog = configs.catalog();
        List<Entry> entries = new ArrayList<>();
        if (catalog.artifactEnabled()) {
            // Витрина строится без UUID, чтобы иконка не менялась при обновлении меню
            ItemStack icon = Items.named(configs.config().artifact().material(),
                    configs.config().artifact().name(), loreOfArtifact(catalog));
            if (icon.getType() == org.bukkit.Material.PLAYER_HEAD) {
                if (artifactHead == null) {
                    artifactHead = artifacts.create();
                }
                icon = Items.named(artifactHead, configs.config().artifact().name(), loreOfArtifact(catalog));
            }
            entries.add(new Entry(icon, event -> {
                shop.buyArtifact(player);
                refresh(player);
            }));
        }
        for (ShopItem item : catalog.items()) {
            serializer.decode(item.data()).ifPresent(stack -> entries.add(new Entry(
                    Items.withLore(stack, List.of(configs.messages().format(
                            "shop-price", Map.of("price", shop.describe(item.price()))))),
                    event -> {
                        shop.buyItem(player, item);
                        refresh(player);
                    })));
        }
        return entries;
    }

    private List<String> loreOfArtifact(ShopCatalog catalog) {
        List<String> lore = new ArrayList<>();
        for (String line : configs.config().artifact().lore()) {
            lore.add(line.equals("{effects}") ? configs.config().artifact().emptyLine() : line);
        }
        lore.add(configs.messages().format("shop-price",
                Map.of("price", shop.describe(catalog.artifactPrice()))));
        return lore;
    }

    private List<Entry> effectEntries(Player player) {
        EffectSet set = effects.player(player.getUniqueId());
        Map<String, EffectOffer> offers = new LinkedHashMap<>(configs.catalog().effects());
        List<Entry> entries = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (EffectOffer offer : offers.values()) {
            if (!offer.enabled() || ActiveEffectTask.type(offer.type()) == null) {
                continue;
            }
            ActiveEffect active = set == null ? null : set.effects().get(offer.type());
            String status = active == null ? configs.messages().raw("status-none")
                    : configs.messages().format(active.paused() ? "status-paused" : "status-active", Map.of(
                    "level", Text.roman(active.amplifier() + 1),
                    "time", configs.messages().time(active.remaining(now))));
            ItemStack icon = Items.named(offer.icon(),
                    "&#00ACFF" + offer.name() + " &f" + Text.roman(offer.level()),
                    List.of(configs.messages().format("effect-lore", Map.of(
                            "price", shop.describe(offer.price()),
                            "duration", configs.messages().time(offer.durationSeconds() * 1000),
                            "status", status))));
            entries.add(new Entry(icon, event -> {
                if (event.isShiftClick() && event.isLeftClick()) {
                    shop.transferOne(player, offer.type());
                } else if (event.isRightClick()) {
                    ActiveEffect current = set == null ? null : set.effects().get(offer.type());
                    if (current != null) {
                        effects.togglePause(set, current);
                    }
                } else if (event.isLeftClick()) {
                    shop.buyEffect(player, offer);
                }
                refresh(player);
            }));
        }
        return entries;
    }

    private void button(Map<Integer, ItemStack> layout, ShopHolder holder, String id,
                        Map<String, String> values, Consumer<InventoryClickEvent> action) {
        MenuConfig.Button button = configs.menu().button(id);
        if (button.slot() >= 0) {
            put(layout, holder, button.slot(), Items.button(button, values), action);
        }
    }

    private void put(Map<Integer, ItemStack> layout, ShopHolder holder, int slot,
                     ItemStack item, Consumer<InventoryClickEvent> action) {
        layout.put(slot, item);
        if (action != null) {
            holder.actions().put(slot, action);
        }
    }
}
