package org.github.sawervatoryy.mirageExpKeeper.gui;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.github.sawervatoryy.mirageExpKeeper.config.MenuConfig;
import org.github.sawervatoryy.mirageExpKeeper.util.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Сборка предметов меню. */
public final class Items {

    private Items() {
    }

    public static ItemStack button(MenuConfig.Button button, Map<String, String> values) {
        return named(button.material(), Text.apply(button.name(), values),
                button.lore().stream().map(line -> Text.apply(line, values)).toList());
    }

    public static ItemStack named(Material material, String name, List<String> lore) {
        return named(new ItemStack(material), name, lore);
    }

    /** Копия предмета с заменёнными названием и лором. */
    public static ItemStack named(ItemStack original, String name, List<String> lore) {
        ItemStack item = original.clone();
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.item(name));
        meta.lore(lore.stream().flatMap(String::lines).map(Text::item).toList());
        item.setItemMeta(meta);
        return item;
    }

    /** Копия предмета с дописанными строками лора; оригинальные данные сохраняются. */
    public static ItemStack withLore(ItemStack original, List<String> extra) {
        ItemStack item = original.clone();
        ItemMeta meta = item.getItemMeta();
        var lore = meta.lore() == null ? new ArrayList<net.kyori.adventure.text.Component>()
                : new ArrayList<>(meta.lore());
        extra.stream().flatMap(String::lines).map(Text::item).forEach(lore::add);
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
