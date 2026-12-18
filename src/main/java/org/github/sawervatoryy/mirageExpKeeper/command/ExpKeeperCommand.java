package org.github.sawervatoryy.mirageExpKeeper.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.github.sawervatoryy.mirageExpKeeper.artifact.ArtifactService;
import org.github.sawervatoryy.mirageExpKeeper.config.ConfigManager;
import org.github.sawervatoryy.mirageExpKeeper.editor.EditorGUI;
import org.github.sawervatoryy.mirageExpKeeper.effect.ActiveEffectTask;
import org.github.sawervatoryy.mirageExpKeeper.effect.EffectService;
import org.github.sawervatoryy.mirageExpKeeper.gui.ShopGUI;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectOffer;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** /expkeeper (алиас /exp). */
public final class ExpKeeperCommand implements TabExecutor {

    private static final String ADMIN = "mirageexp.admin";

    private final ConfigManager configs;
    private final ShopGUI shop;
    private final EditorGUI editor;
    private final EffectService effects;
    private final ActiveEffectTask task;
    private final ArtifactService artifacts;
    private final Consumer<CommandSender> reload;

    public ExpKeeperCommand(ConfigManager configs, ShopGUI shop, EditorGUI editor, EffectService effects,
                            ActiveEffectTask task, ArtifactService artifacts, Consumer<CommandSender> reload) {
        this.configs = configs;
        this.shop = shop;
        this.editor = editor;
        this.effects = effects;
        this.task = task;
        this.artifacts = artifacts;
        this.reload = reload;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                shop.open(player, ShopGUI.Tab.ITEMS);
            } else {
                configs.messages().send(sender, "players-only");
            }
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("open")) {
            open(sender, args);
            return true;
        }
        if (!sender.hasPermission(ADMIN)) {
            configs.messages().send(sender, "no-permission");
            return true;
        }
        switch (sub) {
            case "edit" -> {
                if (sender instanceof Player player) {
                    editor.open(player);
                } else {
                    configs.messages().send(sender, "players-only");
                }
            }
            case "reload" -> reload.accept(sender);
            case "giveartifact" -> giveArtifact(sender, args);
            case "giveeffect" -> giveEffect(sender, args);
            default -> configs.messages().send(sender, "help-admin");
        }
        return true;
    }

    private void open(CommandSender sender, String[] args) {
        Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1])
                : sender instanceof Player player ? player : null;
        if (args.length > 1 && !sender.equals(target) && !sender.hasPermission(ADMIN)) {
            configs.messages().send(sender, "no-permission");
            return;
        }
        if (target == null) {
            configs.messages().send(sender, "player-not-found");
            return;
        }
        ShopGUI.Tab tab = args.length > 2 && args[2].equalsIgnoreCase("effects")
                ? ShopGUI.Tab.EFFECTS : ShopGUI.Tab.ITEMS;
        shop.open(target, tab);
    }

    private void giveArtifact(CommandSender sender, String[] args) {
        Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
        if (target == null) {
            configs.messages().send(sender, "player-not-found");
            return;
        }
        target.getInventory().addItem(artifacts.create()).values()
                .forEach(rest -> target.getWorld().dropItem(target.getLocation(), rest));
        configs.messages().send(sender, "admin-done");
    }

    private void giveEffect(CommandSender sender, String[] args) {
        if (args.length < 3) {
            configs.messages().send(sender, "help-admin");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        EffectOffer offer = configs.catalog().effects().get(args[2].toLowerCase(Locale.ROOT));
        if (target == null) {
            configs.messages().send(sender, "player-not-found");
            return;
        }
        if (offer == null || ActiveEffectTask.type(offer.type()) == null
                || (args.length > 3 && !args[3].matches("[1-9]\\d{0,3}"))) {
            configs.messages().send(sender, "help-admin");
            return;
        }
        long seconds = args.length > 3 ? Long.parseLong(args[3]) * 3600 : offer.durationSeconds();
        effects.withPlayer(target.getUniqueId(), set -> {
            effects.add(set, offer, seconds * 1000);
            task.sync(target);
            configs.messages().send(sender, "admin-done");
            configs.messages().send(target, "effect-received", Map.of("effect", offer.name()));
        }, () -> configs.messages().send(sender, "data-error"));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            return List.of();
        }
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("edit", "reload", "giveartifact", "giveeffect", "open"));
        } else if (args.length == 2) {
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("open")) {
            options.addAll(List.of("items", "effects"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("giveeffect")) {
            options.addAll(configs.catalog().effects().keySet());
        } else if (args.length == 4 && args[0].equalsIgnoreCase("giveeffect")) {
            options.addAll(List.of("12", "24"));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
