package me.lovkar.seasons.decor;

/**
 * When the Decorator's lantern posts are lit (0.3.0): the one pair of times in the day of 24000 ticks, and the numbering
 * of the stretches of lit night and unlit day. Pure arithmetic on a time, no world: {@link StreetLamps} feeds it a
 * level's day time (or its fixed time).
 */
public final class LampClock {
    /** Ticks in a game day. */
    public static final long DAY = 24000L;
    /** Day time from which the posts are lit: dusk, a little before the sun is down. */
    public static final long LIT_FROM_TICK = 12500;
    /** Day time at which the posts go out: dawn, a little before the sun is up. */
    public static final long LIT_UNTIL_TICK = 23500;

    private LampClock() {
    }

    /** True when the posts belong lit at this time of day (0 to 23999). */
    public static boolean night(final long clock) {
        return clock >= LIT_FROM_TICK && clock < LIT_UNTIL_TICK;
    }

    /**
     * The number of the stretch of lit night or unlit day that {@code raw} (any day time, however many days in) lies in:
     * it changes at {@link #LIT_FROM_TICK} and at {@link #LIT_UNTIL_TICK} of every day, never at midnight, so a jump
     * of the clock into another stretch (a command, sleeping) is a new stretch and a day that merely turns over is not.
     */
    public static long phaseOf(final long raw) {
        final long day = Math.floorDiv(raw, DAY);
        final long clock = Math.floorMod(raw, DAY);
        if (night(clock)) {
            return day * 2 + 1;
        }
        return clock >= LIT_UNTIL_TICK ? day * 2 + 2 : day * 2;
    }
}
