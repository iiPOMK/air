package com.hisn.app;

/** Turns the time since the streak began into days and a fortress level. */
final class Streak {
    /** Day on which each level (R.array.levels) is reached. */
    static final int[] LEVELS = {0, 3, 7, 14, 30, 90};
    private static final long DAY = 24 * 60 * 60 * 1000L;

    private Streak() {}

    static int days(long startedAt, long now) {
        return startedAt <= 0 || now < startedAt ? 0 : (int) ((now - startedAt) / DAY);
    }

    static int level(int days) {
        int level = 0;
        while (level + 1 < LEVELS.length && days >= LEVELS[level + 1]) level++;
        return level;
    }

    /** How much of the way to the next level is done, 0 to 1. */
    static float progress(int days) {
        int level = level(days);
        if (level + 1 == LEVELS.length) return 1;
        return (days - LEVELS[level]) / (float) (LEVELS[level + 1] - LEVELS[level]);
    }

    /** The number with its noun as Arabic grammar wants it; two is one word that has cases. */
    static String days(int n, String two) {
        if (n == 1) return "يوم واحد";
        if (n == 2) return two;
        int r = n % 100;
        return n + (r >= 3 && r <= 10 ? " أيام" : r < 3 ? " يوم" : " يومًا");
    }
}
