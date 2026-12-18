package org.github.sawervatoryy.mirageExpKeeper.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Разметка меню из menus.yml. Все меню имеют 54 слота. */
public record MenuConfig(String shopTitle, String editorTitle, Material border, Material accent,
                         List<Integer> borderSlots, List<Integer> accentSlots, List<Integer> content,
                         Map<String, Button> buttons) {

    public static final int SIZE = 54;

    public record Button(int slot, Material material, String name, List<String> lore) {
    }

    private static final Button MISSING = new Button(-1, Material.BARRIER, " ", List.of());

    public Button button(String id) {
        return buttons.getOrDefault(id, MISSING);
    }

    public static MenuConfig from(FileConfiguration yaml, Logger logger) {
        Map<String, Button> buttons = new HashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("buttons");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection button = section.getConfigurationSection(id);
                if (button == null) {
                    continue;
                }
                int slot = button.getInt("slot", -1);
                if (slot >= 0 && slot < SIZE) {
                    buttons.put(id, new Button(slot,
                            material(button.getString("material"), Material.STONE, logger),
                            button.getString("name", " "), List.copyOf(button.getStringList("lore"))));
                }
            }
        }
        List<Integer> content = slots(yaml, "content-slots");
        if (content.isEmpty()) {
            content = List.of(19, 20, 21, 22, 23, 24, 25);
        }
        return new MenuConfig(
                yaml.getString("shop-title", "Хранитель опыта"),
                yaml.getString("editor-title", "Редактор"),
                material(yaml.getString("border.material"), Material.BLACK_STAINED_GLASS_PANE, logger),
                material(yaml.getString("accent.material"), Material.LIGHT_BLUE_STAINED_GLASS_PANE, logger),
                slots(yaml, "border.slots"), slots(yaml, "accent.slots"), content, Map.copyOf(buttons));
    }

    private static List<Integer> slots(FileConfiguration yaml, String path) {
        List<Integer> slots = new ArrayList<>(yaml.getIntegerList(path));
        slots.removeIf(slot -> slot < 0 || slot >= SIZE);
        return slots.stream().distinct().toList();
    }

    private static Material material(String name, Material fallback, Logger logger) {
        Material material = name == null ? null : Material.matchMaterial(name);
        if (material == null || !material.isItem() || material.isAir()) {
            logger.warning("Неизвестный материал в menus.yml: " + name);
            return fallback;
        }
        return material;
    }
}
