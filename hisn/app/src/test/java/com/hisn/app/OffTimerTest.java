package com.hisn.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OffTimerTest {
    @Test
    public void waitsThenOpensThenExpires() {
        OffTimer t = OffTimer.of(1000, 500, 1);
        assertEquals(OffTimer.State.WAITING, t.tick(1499, 1).state);
        assertEquals(OffTimer.State.READY, t.tick(1500, 1).state);
        assertEquals(OffTimer.State.READY, t.tick(1499 + OffTimer.WINDOW, 1).state);
        assertEquals(OffTimer.State.NONE, t.tick(1500 + OffTimer.WINDOW, 1).state);
    }

    @Test
    public void rebootKeepsProgressAndAddsOnlyUptime() {
        OffTimer t = OffTimer.of(1000, 5000, 1).tick(5400, 1);
        assertEquals(600, t.remaining);
        t = t.tick(100, 2);
        assertEquals(500, t.remaining);
        assertEquals(OffTimer.State.READY, t.tick(600, 2).state);
    }
}
