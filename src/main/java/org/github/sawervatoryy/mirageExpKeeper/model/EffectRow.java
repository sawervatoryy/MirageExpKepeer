package org.github.sawervatoryy.mirageExpKeeper.model;

/** Неизменяемое состояние эффекта для БД. */
public record EffectRow(String key, int amplifier, long remaining, long expiresAt, boolean paused) {
}
