package me.lovkar.seasons.winter;

import me.lovkar.seasons.calendar.Season;

import java.util.Arrays;

/**
 * How much of the ground is drawn snowed over, and where (the winter look of 0.3.0): pure arithmetic, no game class.
 *
 * <p><b>How much.</b> A share from 0 to 1, read off the fields of the season packet and nothing else, so it changes
 * once per game day and is the same for every player. It is 1 all the time while the Winter Festival is on, whatever
 * the season in the game. Otherwise it is 0 outside the in-game winter; in it, it arrives over the first
 * {@link #RAMP_DAYS} days (a third, two thirds, then all) and melts the same way over the last {@link #RAMP_DAYS}
 * (two thirds, a third, gone on the first day of spring). Melting is over before spring, so a new world that starts on
 * the first day of spring has no old snow. A winter too short for that (years under 20 days) arrives and melts faster,
 * so at least one of its days is all white.</p>
 *
 * <p><b>Where.</b> {@link #value} gives each column of the world a fixed number from 0 to 1; the column is covered while
 * that number is below the share. The numbers are smooth noise, so neighbours are alike and the snow comes in patches
 * a few blocks wide, the first ones grow and none of them moves. They are spread evenly, so a share of a third covers
 * a third of the ground.</p>
 */
public final class SnowCoverage {

    /** Days the snow takes to arrive, and to melt. */
    public static final int RAMP_DAYS = 2;

    /** Blocks from one patch to the next, about: the coarse noise, and the finer one that frays the edges. */
    private static final int COARSE = 7;
    private static final int FINE = 3;
    private static final double COARSE_SHARE = 0.76;
    private static final double FINE_SHARE = 0.20;
    private static final double GRAIN_SHARE = 1.0 - COARSE_SHARE - FINE_SHARE;

    /** The noise at evenly spaced ranks, lowest first: it turns the bell shape of the noise into an even spread. */
    private static final double[] RANKS = ranks();

    private SnowCoverage() {
    }

    /**
     * The share of the ground that is covered.
     *
     * @param winterFestival the server says the Winter Festival is on
     * @param season         the season of the packet
     * @param dayOfYear      the day of the packet, 0 to yearLength - 1
     * @param yearLength     the days in the year
     */
    public static double share(final boolean winterFestival, final Season season, final int dayOfYear, final int yearLength) {
        if (winterFestival) {
            return 1.0;
        }
        if (season != Season.WINTER) {
            return 0.0;
        }
        final int length = Math.max(1, yearLength / Season.values().length);
        final int day = Math.floorMod(dayOfYear, length);
        final int ramp = Math.min(RAMP_DAYS, (length - 1) / 2);
        final double steps = ramp + 1.0;
        return Math.min(1.0, Math.min((day + 1) / steps, (length - day) / steps));
    }

    /** True when the column at (x, z) is covered at this share. */
    public static boolean covered(final int x, final int z, final double share) {
        if (share <= 0.0) {
            return false;
        }
        return share >= 1.0 || value(x, z) < share;
    }

    /** The fixed number of the column at (x, z), from 0 (covered first, bare last) to just under 1. */
    public static double value(final int x, final int z) {
        final double noise = noise(x, z);
        int low = 0;
        int high = RANKS.length - 1;
        while (high - low > 1) {
            final int middle = (low + high) >>> 1;
            if (RANKS[middle] <= noise) {
                low = middle;
            } else {
                high = middle;
            }
        }
        final double width = RANKS[high] - RANKS[low];
        final double inside = width <= 0.0 ? 0.0 : Math.clamp((noise - RANKS[low]) / width, 0.0, 1.0);
        return Math.min((low + inside) / (RANKS.length - 1), Math.nextDown(1.0));
    }

    /** Two layers of value noise on a lattice turned off the block grid, and a little grain of each column's own. */
    private static double noise(final int x, final int z) {
        // turned by the angle of the 3-4-5 triangle, so the patches do not line up with the blocks
        final double across = 0.8 * x + 0.6 * z;
        final double along = 0.8 * z - 0.6 * x;
        return COARSE_SHARE * smooth(across / COARSE, along / COARSE, 0x5EA50001)
                + FINE_SHARE * smooth(across / FINE, along / FINE, 0x5EA50002)
                + GRAIN_SHARE * hash(x, z, 0x5EA50003);
    }

    private static double smooth(final double x, final double z, final int salt) {
        final int cellX = (int) Math.floor(x);
        final int cellZ = (int) Math.floor(z);
        final double inX = fade(x - cellX);
        final double inZ = fade(z - cellZ);
        final double near = lerp(inX, hash(cellX, cellZ, salt), hash(cellX + 1, cellZ, salt));
        final double far = lerp(inX, hash(cellX, cellZ + 1, salt), hash(cellX + 1, cellZ + 1, salt));
        return lerp(inZ, near, far);
    }

    private static double fade(final double t) {
        return t * t * (3.0 - 2.0 * t);
    }

    private static double lerp(final double t, final double from, final double to) {
        return from + t * (to - from);
    }

    /** A stable hash of a lattice point, 0 to just under 1. */
    private static double hash(final int x, final int z, final int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static double[] ranks() {
        final int side = 128;
        final double[] samples = new double[side * side];
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                samples[i * side + j] = noise(i * 37 + j, j * 41 - i);
            }
        }
        Arrays.sort(samples);
        final double[] out = new double[257];
        for (int i = 0; i < out.length; i++) {
            out[i] = samples[(int) ((long) i * (samples.length - 1) / (out.length - 1))];
        }
        return out;
    }
}
