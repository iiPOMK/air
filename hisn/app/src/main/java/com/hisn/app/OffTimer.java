package com.hisn.app;

/**
 * The wait before protection may be turned off. It counts time since boot, never the wall clock,
 * so changing the phone's date does not shorten it. Time spent powered off does not count.
 */
final class OffTimer {
    /** How long the "turn off" button stays available after the wait. */
    static final long WINDOW = 60 * 60 * 1000L;

    enum State { NONE, WAITING, READY }

    /** Milliseconds left; goes below zero during the window. */
    final long remaining;
    final long seenAt;
    final int boot;
    final State state;

    private OffTimer(State state, long remaining, long seenAt, int boot) {
        this.state = state;
        this.remaining = remaining;
        this.seenAt = seenAt;
        this.boot = boot;
    }

    static OffTimer none() {
        return new OffTimer(State.NONE, 0, 0, 0);
    }

    static OffTimer of(long remaining, long sinceBoot, int boot) {
        if (remaining <= -WINDOW) return none();
        return new OffTimer(remaining > 0 ? State.WAITING : State.READY, remaining, sinceBoot, boot);
    }

    OffTimer tick(long sinceBoot, int currentBoot) {
        if (state == State.NONE) return this;
        long passed = currentBoot == boot ? Math.max(0, sinceBoot - seenAt) : sinceBoot;
        return of(remaining - passed, sinceBoot, currentBoot);
    }
}
