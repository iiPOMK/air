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

    @Test
    public void namesDaysAsArabicDoes() {
        assertEquals("يوم واحد", Streak.days(1, "يومان"));
        assertEquals("يومين", Streak.days(2, "يومين"));
        assertEquals("10 أيام", Streak.days(10, "يومان"));
        assertEquals("11 يومًا", Streak.days(11, "يومان"));
        assertEquals("100 يوم", Streak.days(100, "يومان"));
        assertEquals("103 أيام", Streak.days(103, "يومان"));
        assertEquals(.5f, Streak.progress(5), .01f);
        assertEquals(1, Streak.progress(90), 0);
    }
}
