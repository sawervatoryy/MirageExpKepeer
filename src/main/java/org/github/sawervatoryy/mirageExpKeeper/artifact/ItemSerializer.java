package org.github.sawervatoryy.mirageExpKeeper.artifact;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Нативная сериализация Paper: сохраняет все Data Components и PDC. */
public final class ItemSerializer {

    private final Logger logger;
    private final Map<String, Optional<ItemStack>> cache = new ConcurrentHashMap<>();

    public ItemSerializer(Logger logger) {
        this.logger = logger;
    }

    public String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    /** Каждый вызов возвращает новую копию предмета. */
    public Optional<ItemStack> decode(String data) {
        return cache.computeIfAbsent(data, key -> {
            try {
                return Optional.of(ItemStack.deserializeBytes(Base64.getDecoder().decode(key)));
            } catch (RuntimeException exception) {
                logger.warning("Не удалось восстановить предмет из items.yml: " + exception.getMessage());
                return Optional.empty();
            }
        }).map(ItemStack::clone);
    }
}
