package org.github.sawervatoryy.mirageExpKeeper.editor;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ItemSerializer;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.config.MenuConfig;
import org.github.sawervatoryy.mirageExpKeeper.gui.Items;
import org.github.sawervatoryy.mirageExpKeeper.gui.MenuHolder;
import org.github.sawervatoryy.mirageExpKeeper.input.ChatInputService;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpAmount;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.github.sawervatoryy.mirageExpKeeper.model.Price;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopCatalog;
import org.github.sawervatoryy.mirageExpKeeper.model.ShopItem;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Редактор ассортимента. Все администраторы видят один общий черновик,
 * поэтому не затирают изменения друг друга.
 */
public final class EditorGUI {

    private enum Kind { ARTIFACT, ITEM, EFFECT }

    private record Target(Kind kind, String id) {
    }

    public static final class EditorHolder extends MenuHolder {
        private boolean effectsTab;
        private int page;
        private Target editing;

        private EditorHolder(String title) {
            super(title);
        }
    }

    private static final String ADMIN = "mirageexp.admin";

    private final ConfigManager configs;
    private final ArtifactService artifacts;
    private final ItemSerializer serializer;
    private final ChatInputService chat;
    private ShopCatalog draft;

    public EditorGUI(ConfigManager configs, ArtifactService artifacts,
                     ItemSerializer serializer, ChatInputService chat) {
        this.configs = configs;
        this.artifacts = artifacts;
        this.serializer = serializer;
        this.chat = chat;
    }

    public void open(Player player) {
        show(player, new EditorHolder(configs.menu().editorTitle()));
    }

    public void discardDraft() {
        draft = null;
    }

    private ShopCatalog draft() {
        if (draft == null) {
            draft = configs.catalog().copy();
        }
        return draft;
    }

    private void show(Player player, EditorHolder holder) {
        render(player, holder);
        player.openInventory(holder.getInventory());
    }

    private void render(Player player, EditorHolder holder) {
        holder.getInventory().clear();
        holder.actions().clear();
        MenuConfig menu = configs.menu();
        menu.borderSlots().forEach(slot -> set(holder, slot, Items.named(menu.border(), " ", List.of()), null));
        if (holder.editing == null) {
            renderList(player, holder);
        } else {
            renderEdit(player, holder);
        }
    }

    private void renderList(Player player, EditorHolder holder) {
        List<ItemStack> icons = new ArrayList<>();
        List<Consumer<InventoryClickEvent>> actions = new ArrayList<>();
        if (holder.effectsTab) {
            for (EffectOffer offer : draft().effects().values()) {
                icons.add(Items.named(offer.icon(), "&#00ACFF" + offer.name() + " &f" + Text.roman(offer.level()),
                        List.of(configs.messages().format("editor-effect-lore", Map.of(
                                "price", offer.price().serialize(),
                                "duration", configs.messages().time(offer.durationSeconds() * 1000),
                                "enabled", configs.messages().raw(offer.enabled() ? "yes" : "no"))))));
                actions.add(event -> {
                    if (event.isRightClick()) {
                        draft().effects().computeIfPresent(offer.id(), (id, old) -> old.toggled());
                    } else {
                        holder.editing = new Target(Kind.EFFECT, offer.id());
                    }
                    render(player, holder);
                });
            }
        } else {
            ShopCatalog catalog = draft();
            icons.add(Items.withLore(artifacts.create(), List.of(configs.messages().format("editor-artifact-lore",
                    Map.of("price", catalog.artifactPrice().serialize(),
                            "enabled", configs.messages().raw(catalog.artifactEnabled() ? "yes" : "no"))))));
            actions.add(event -> {
                if (event.isRightClick()) {
                    draft().artifactEnabled(!draft().artifactEnabled());
                } else {
                    holder.editing = new Target(Kind.ARTIFACT, "artifact");
                }
                render(player, holder);
            });
            for (ShopItem item : catalog.items()) {
                ItemStack stack = serializer.decode(item.data())
                        .orElseGet(() -> Items.named(Material.BARRIER, "&c" + item.id(), List.of()));
                icons.add(Items.withLore(stack, List.of(configs.messages().format(
                        "editor-item-lore", Map.of("price", item.price().serialize())))));
                actions.add(event -> {
                    if (event.isRightClick()) {
                        draft().items().removeIf(other -> other.id().equals(item.id()));
                    } else {
                        holder.editing = new Target(Kind.ITEM, item.id());
                    }
                    render(player, holder);
                });
            }
        }

        List<Integer> content = configs.menu().content();
        // Всегда есть хотя бы один свободный слот для нового товара
        int pages = icons.size() / content.size() + 1;
        holder.page = Math.max(0, Math.min(holder.page, pages - 1));
        for (int i = 0; i < content.size() && holder.page * content.size() + i < icons.size(); i++) {
            int index = holder.page * content.size() + i;
            set(holder, content.get(i), icons.get(index), actions.get(index));
        }

        button(holder, "tab-items", event -> tab(player, holder, false));
        button(holder, "tab-effects", event -> tab(player, holder, true));
        button(holder, "editor-help", null);
        if (holder.page > 0) {
            button(holder, "prev", event -> {
                holder.page--;
                render(player, holder);
            });
        }
        if (holder.page < pages - 1) {
            button(holder, "next", event -> {
                holder.page++;
                render(player, holder);
            });
        }
        button(holder, "save", event -> save(player));
        button(holder, "discard", event -> {
            discardDraft();
            render(player, holder);
        });
        button(holder, "close", event -> player.closeInventory());
    }

    private void tab(Player player, EditorHolder holder, boolean effectsTab) {
        holder.effectsTab = effectsTab;
        holder.page = 0;
        render(player, holder);
    }

    private Price price(Target target) {
        return switch (target.kind()) {
            case ARTIFACT -> draft().artifactPrice();
            case ITEM -> draft().items().stream().filter(i -> i.id().equals(target.id()))
                    .map(ShopItem::price).findFirst().orElse(null);
            case EFFECT -> {
                EffectOffer offer = draft().effects().get(target.id());
                yield offer == null ? null : offer.price();
            }
        };
    }

    private void price(Target target, Price value) {
        switch (target.kind()) {
            case ARTIFACT -> draft().artifactPrice(value);
            case ITEM -> draft().items().replaceAll(
                    i -> i.id().equals(target.id()) ? new ShopItem(i.id(), i.data(), value) : i);
            case EFFECT -> effect(target, offer -> offer.withPrice(value));
        }
    }

    private void effect(Target target, UnaryOperator<EffectOffer> change) {
        draft().effects().computeIfPresent(target.id(), (id, offer) -> change.apply(offer));
    }

    private void renderEdit(Player player, EditorHolder holder) {
        Target target = holder.editing;
        Price price = price(target);
        if (price == null) {
            // Товар удалён другим администратором
            holder.editing = null;
            render(player, holder);
            return;
        }
        EffectOffer offer = target.kind() == Kind.EFFECT ? draft().effects().get(target.id()) : null;
        ItemStack preview = switch (target.kind()) {
            case ARTIFACT -> artifacts.create();
            case ITEM -> draft().items().stream().filter(i -> i.id().equals(target.id())).findFirst()
                    .flatMap(i -> serializer.decode(i.data()))
                    .orElseGet(() -> new ItemStack(Material.BARRIER));
            case EFFECT -> Items.named(offer.icon(), "&#00ACFF" + offer.name() + " &f" + Text.roman(offer.level()),
                    List.of(configs.messages().time(offer.durationSeconds() * 1000)));
        };
        set(holder, configs.menu().button("preview").slot(), Items.withLore(preview, List.of(
                configs.messages().format("editor-price-line", Map.of("price", price.serialize())))), null);

        for (int delta : new int[]{-10, -5, 5, 10}) {
            button(holder, (delta < 0 ? "minus" : "plus") + Math.abs(delta), event -> {
                Price current = price(target);
                if (current != null) {
                    price(target, current.add(delta));
                }
                render(player, holder);
            });
        }
        button(holder, "unit", event -> {
            Price current = price(target);
            if (current != null) {
                price(target, current.switchUnit());
            }
            render(player, holder);
        });
        button(holder, "input", event -> input(player, holder, text -> {
            Price current = price(target);
            Price parsed = Price.parse(text, null);
            if (current == null || parsed == null) {
                configs.messages().send(player, "invalid-number");
            } else {
                price(target, parsed);
            }
        }));
        if (offer != null) {
            button(holder, "level-down", event -> {
                effect(target, o -> o.withLevel(o.level() - 1));
                render(player, holder);
            });
            button(holder, "level-up", event -> {
                effect(target, o -> o.withLevel(o.level() + 1));
                render(player, holder);
            });
            button(holder, "duration", event -> {
                if (event.isShiftClick()) {
                    input(player, holder, text -> {
                        if (text.matches("\\d{1,4}")) {
                            effect(target, o -> o.withDuration(Long.parseLong(text) * 3600));
                        } else {
                            configs.messages().send(player, "invalid-number");
                        }
                    });
                    return;
                }
                long step = event.isRightClick() ? -3600 : 3600;
                effect(target, o -> o.withDuration(o.durationSeconds() + step));
                render(player, holder);
            });
            // Иконка берётся с предмета на курсоре
            button(holder, "icon", event -> {
                ItemStack cursor = player.getItemOnCursor();
                if (!cursor.getType().isAir()) {
                    Material icon = cursor.getType();
                    effect(target, o -> o.withIcon(icon));
                    render(player, holder);
                }
            });
            button(holder, "toggle", event -> {
                effect(target, EffectOffer::toggled);
                render(player, holder);
            });
        }
        button(holder, "back", event -> {
            holder.editing = null;
            render(player, holder);
        });
        button(holder, "save", event -> save(player));
    }

    private void input(Player player, EditorHolder holder, Consumer<String> apply) {
        player.closeInventory();
        chat.await(player, text -> {
            if (!player.hasPermission(ADMIN)) {
                return;
            }
            if (text != null) {
                apply.accept(text);
            }
            show(player, holder);
        });
    }

    private void save(Player player) {
        ShopCatalog saved = draft().copy();
        configs.saveCatalog(saved, error ->
                configs.messages().send(player, error == null ? "editor-saved" : "editor-save-error"));
    }

    /** Добавляет копию предмета в черновик. Сам предмет у администратора не забирается. */
    public void addItem(Player player, EditorHolder holder, ItemStack source) {
        if (holder.effectsTab || holder.editing != null || source == null || source.getType().isAir()) {
            return;
        }
        if (artifacts.isArtifact(source)) {
            configs.messages().send(player, "editor-no-artifact");
            return;
        }
        String id = "item_" + UUID.randomUUID().toString().substring(0, 8);
        draft().items().add(new ShopItem(id, serializer.encode(source), new Price(30, ExpAmount.Unit.LEVELS)));
        render(player, holder);
    }

    private void button(EditorHolder holder, String id, Consumer<InventoryClickEvent> action) {
        MenuConfig.Button button = configs.menu().button(id);
        if (button.slot() >= 0) {
            set(holder, button.slot(), Items.button(button, Map.of()), action);
        }
    }

    private void set(EditorHolder holder, int slot, ItemStack item, Consumer<InventoryClickEvent> action) {
        if (slot < 0) {
            return;
        }
        holder.getInventory().setItem(slot, item);
        if (action == null) {
            holder.actions().remove(slot);
        } else {
            holder.actions().put(slot, action);
        }
    }
}
