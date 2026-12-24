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
}
