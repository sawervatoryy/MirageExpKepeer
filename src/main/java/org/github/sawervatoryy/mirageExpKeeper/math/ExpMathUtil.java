package org.github.sawervatoryy.mirageExpKeeper.math;

import org.bukkit.entity.Player;

/**
 * Точная математика ванильного опыта Minecraft 1.21.
 * Всё хранение ведётся в целых очках XP (long), уровни вычисляются только для отображения.
 */
public final class ExpMathUtil {

    /** Максимальный уровень, суммарный опыт которого ещё помещается в int. */
    public static final int MAX_LEVEL = 21_863;

    private ExpMathUtil() {
    }

    /** Суммарный опыт от 0 до указанного уровня. */
    public static long totalForLevel(long level) {
        long l = Math.max(0, level);
        if (l <= 16) {
            return l * l + 6 * l;
        }
        if (l <= 31) {
            return (5 * l * l - 81 * l + 720) / 2;
        }
        return (9 * l * l - 325 * l + 4440) / 2;
    }

    /** Опыт, нужный для перехода с уровня {@code level} на следующий. */
    public static long toNextLevel(long level) {
        if (level <= 15) {
            return 2 * level + 7;
        }
        if (level <= 30) {
            return 5 * level - 38;
        }
        return 9 * level - 158;
    }

    /** Полный уровень, соответствующий количеству очков опыта. */
    public static long levelFor(long points) {
        if (points <= 0) {
            return 0;
        }
        double estimate;
        if (points <= 352) {
            estimate = Math.sqrt(points + 9.0) - 3.0;
        } else if (points <= 1507) {
            estimate = (81.0 + Math.sqrt(40.0 * points - 7839.0)) / 10.0;
        } else {
            estimate = (325.0 + Math.sqrt(72.0 * points - 54215.0)) / 18.0;
        }
        long level = (long) estimate;
        // Корректируем возможную погрешность double
        while (totalForLevel(level) > points) {
            level--;
        }
        while (totalForLevel(level + 1) <= points) {
            level++;
        }
        return level;
    }

    /**
     * Фактический опыт игрока. {@link Player#getTotalExperience()} не используется:
     * он не уменьшается при трате уровней на зачарование.
     */
    public static long getPoints(Player player) {
        int level = player.getLevel();
        return totalForLevel(level) + Math.round((double) player.getExp() * toNextLevel(level));
    }

    /** Устанавливает игроку ровно указанное количество очков опыта. */
    public static void setPoints(Player player, long points) {
        long safe = Math.max(0, Math.min(points, totalForLevel(MAX_LEVEL)));
        int level = (int) levelFor(safe);
        long remainder = safe - totalForLevel(level);
        player.setLevel(level);
        player.setExp((float) ((double) remainder / toNextLevel(level)));
    }
}
