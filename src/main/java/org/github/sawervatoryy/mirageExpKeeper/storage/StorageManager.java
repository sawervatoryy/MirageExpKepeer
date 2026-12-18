package org.github.sawervatoryy.mirageExpKeeper.storage;

import org.github.sawervatoryy.mirageExpKeeper.model.EffectRow;
import org.github.sawervatoryy.mirageExpKeeper.model.EffectSet;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Асинхронное хранилище таймеров эффектов. Запросы выполняются строго по очереди. */
public interface StorageManager {

    CompletableFuture<Void> init();

    CompletableFuture<List<EffectRow>> load(EffectSet.Kind kind, UUID owner);

    CompletableFuture<Map<UUID, List<EffectRow>>> loadAll(EffectSet.Kind kind);

    /** Заменяет эффекты всех переданных владельцев одной транзакцией. */
    CompletableFuture<Void> save(EffectSet.Snapshot... snapshots);

    void shutdown();
}
