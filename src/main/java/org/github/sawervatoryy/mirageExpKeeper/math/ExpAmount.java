package org.github.sawervatoryy.mirageExpKeeper.math;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Количество опыта, введённое игроком.
 * «N уровней» всегда равно суммарному опыту от 0 до N уровня, поэтому операция полностью обратима.
 *
 * @param points количество очков XP (игнорируется при {@code all})
 * @param all    «весь доступный опыт»
 */
public record ExpAmount(long points, boolean all) {

    public enum Unit { LEVELS, POINTS }

    private static final long MAX_POINTS = 1_000_000_000_000L;
    private static final Pattern FORMAT =
            Pattern.compile("^(\\d{1,15})\\s*(l|lvl|ур\\.?|уровней|уровня|уровень|xp|p|опыта|опыт)?$");

    public static ExpAmount everything() {
        return new ExpAmount(0, true);
    }

    public static ExpAmount levels(int levels) {
        return new ExpAmount(ExpMathUtil.totalForLevel(Math.min(levels, ExpMathUtil.MAX_LEVEL)), false);
    }

    /** Разбирает строки вида {@code all}, {@code 30}, {@code 30L}, {@code 500xp}. */
    public static Optional<ExpAmount> parse(String input, Unit defaultUnit) {
        String text = input.trim().toLowerCase(Locale.ROOT);
        if (text.equals("all") || text.equals("все") || text.equals("всё")) {
            return Optional.of(everything());
        }
        Matcher matcher = FORMAT.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        long value = Long.parseLong(matcher.group(1));
        String suffix = matcher.group(2);
        Unit unit = defaultUnit;
        if (suffix != null) {
            unit = switch (suffix) {
                case "xp", "p", "опыт", "опыта" -> Unit.POINTS;
                default -> Unit.LEVELS;
            };
        }
        if (unit == Unit.LEVELS) {
            return value > ExpMathUtil.MAX_LEVEL ? Optional.empty() : Optional.of(levels((int) value));
        }
        return value > MAX_POINTS ? Optional.empty() : Optional.of(new ExpAmount(value, false));
    }
}
