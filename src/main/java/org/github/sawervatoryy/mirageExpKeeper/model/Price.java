package org.github.sawervatoryy.mirageExpKeeper.model;

import org.bukkit.entity.Player;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpAmount;
import org.github.sawervatoryy.mirageExpKeeper.math.ExpMathUtil;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Цена в уровнях ({@code 30L}) или очках опыта ({@code 500xp}). */
public record Price(long amount, ExpAmount.Unit unit) {

    /** FIXED: N уровней = опыт от 0 до N. TOP: у игрока снимается N верхних уровней. */
    public enum Mode { FIXED, TOP }

    private static final Pattern FORMAT = Pattern.compile("^(\\d{1,9})\\s*(l|xp)?$");

    public Price {
        long max = unit == ExpAmount.Unit.LEVELS ? ExpMathUtil.MAX_LEVEL : 2_000_000_000L;
        amount = Math.max(1, Math.min(max, amount));
    }

    public static Price parse(String raw, Price fallback) {
        if (raw == null) {
            return fallback;
        }
        Matcher matcher = FORMAT.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if (!matcher.matches()) {
            return fallback;
        }
        ExpAmount.Unit unit = "xp".equals(matcher.group(2)) ? ExpAmount.Unit.POINTS : ExpAmount.Unit.LEVELS;
        return new Price(Long.parseLong(matcher.group(1)), unit);
    }

    public String serialize() {
        return amount + (unit == ExpAmount.Unit.LEVELS ? "L" : "xp");
    }

    public Price add(long delta) {
        return new Price(amount + delta, unit);
    }

    public Price switchUnit() {
        return new Price(amount, unit == ExpAmount.Unit.LEVELS ? ExpAmount.Unit.POINTS : ExpAmount.Unit.LEVELS);
    }

    /** Сколько очков XP спишется у конкретного игрока. {@link Long#MAX_VALUE} — уровней не хватает. */
    public long cost(Player player, Mode mode) {
        if (unit == ExpAmount.Unit.POINTS) {
            return amount;
        }
        if (mode == Mode.FIXED) {
            return ExpMathUtil.totalForLevel(amount);
        }
        long target = player.getLevel() - amount;
        if (target < 0) {
            return Long.MAX_VALUE;
        }
        long remaining = ExpMathUtil.totalForLevel(target)
                + Math.round((double) player.getExp() * ExpMathUtil.toNextLevel(target));
        return ExpMathUtil.getPoints(player) - remaining;
    }
}
