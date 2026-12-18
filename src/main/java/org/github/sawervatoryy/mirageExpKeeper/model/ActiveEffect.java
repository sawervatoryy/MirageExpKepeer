package org.github.sawervatoryy.mirageExpKeeper.model;

/**
 * Эффект с таймером. Изменяется только из главного потока,
 * volatile — для безопасного чтения плейсхолдерами.
 */
public final class ActiveEffect {

    private final String key;
    private volatile int amplifier;
    private volatile long remaining;
    private volatile long expiresAt;
    private volatile boolean paused;

    public ActiveEffect(EffectRow row) {
        this.key = row.key();
        this.amplifier = row.amplifier();
        this.remaining = row.remaining();
        this.expiresAt = row.expiresAt();
        this.paused = row.paused();
    }

    public String key() {
        return key;
    }

    public int amplifier() {
        return amplifier;
    }

    public boolean paused() {
        return paused;
    }

    public long remaining(long now) {
        long end = expiresAt;
        return Math.max(0, end > 0 ? end - now : remaining);
    }

    /** Приводит поля к выбранному режиму таймера. */
    public void normalize(TimerMode mode, long now) {
        if (mode == TimerMode.REAL_TIME && !paused && expiresAt == 0) {
            expiresAt = now + remaining;
        } else if (mode == TimerMode.ONLINE_ONLY && expiresAt > 0) {
            remaining = remaining(now);
            expiresAt = 0;
        }
    }

    /** Списывает прошедшее время в режиме ONLINE_ONLY. */
    public void consume(long elapsed) {
        if (!paused && expiresAt == 0) {
            remaining = Math.max(0, remaining - elapsed);
        }
    }

    /** Добавляет время (не выше лимита) и задаёт уровень. */
    public void extend(long millis, int newAmplifier, long cap, TimerMode mode, long now) {
        long total = Math.min(cap, remaining(now) + millis);
        amplifier = newAmplifier;
        remaining = total;
        expiresAt = 0;
        normalize(mode, now);
    }

    public void paused(boolean value, TimerMode mode, long now) {
        remaining = remaining(now);
        expiresAt = 0;
        paused = value;
        normalize(mode, now);
    }

    public EffectRow toRow(long now) {
        return new EffectRow(key, amplifier, remaining(now), expiresAt, paused);
    }
}
