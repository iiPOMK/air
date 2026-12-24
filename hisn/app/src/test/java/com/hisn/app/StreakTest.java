package com.hisn.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StreakTest {
    private static final long DAY = 86_400_000L;

    @Test
    public void countsWholeDays() {
        assertEquals(0, Streak.days(0, 5 * DAY));
        assertEquals(0, Streak.days(DAY, 2 * DAY - 1));
        assertEquals(1, Streak.days(DAY, 2 * DAY));
        assertEquals(0, Streak.days(5 * DAY, DAY)); // the clock was moved back
    }

    @Test
    public void raisesLevels() {
        assertEquals(0, Streak.level(2));
        assertEquals(1, Streak.level(3));
        assertEquals(3, Streak.level(29));
        assertEquals(5, Streak.level(400));
    }
}
