package org.github.sawervatoryy.mirageExpKeeper.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Эффекты одного владельца: игрока или Артефакта. Ключ карты — ключ эффекта Minecraft. */
public final class EffectSet {

    public enum Kind { PLAYER, ARTIFACT }

    public record Snapshot(Kind kind, UUID owner, List<EffectRow> rows) {
    }

    private final Kind kind;
    private final UUID owner;
    private final Map<String, ActiveEffect> effects = new ConcurrentHashMap<>();
    private volatile boolean dirty;

    public EffectSet(Kind kind, UUID owner, List<EffectRow> rows, TimerMode mode) {
        this.kind = kind;
        this.owner = owner;
        long now = System.currentTimeMillis();
        for (EffectRow row : rows) {
            ActiveEffect effect = new ActiveEffect(row);
            effect.normalize(mode, now);
            effects.put(row.key(), effect);
        }
    }

    public UUID owner() {
        return owner;
    }

    public Map<String, ActiveEffect> effects() {
        return effects;
    }

    public boolean dirty() {
        return dirty;
    }

    public void markDirty() {
        dirty = true;
    }

    public Snapshot takeSnapshot() {
        dirty = false;
        long now = System.currentTimeMillis();
        return new Snapshot(kind, owner, effects.values().stream().map(e -> e.toRow(now)).toList());
    }
}
