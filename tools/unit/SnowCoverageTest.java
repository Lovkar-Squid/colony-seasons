import me.lovkar.seasons.calendar.Season;
import me.lovkar.seasons.winter.SectionSweep;
import me.lovkar.seasons.winter.SnowCoverage;
import me.lovkar.seasons.winter.WinterGroundMode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Unit test of the snowed-over ground's arithmetic (chunk SN1): how much is covered on which day, the patches, the order
 * in which sections are drawn again and what the setting comes to. Run by tools/checks.sh against the built jar (a plain
 * `java -cp <jar> SnowCoverageTest.java`, no Minecraft class is loaded). One line per failure, "SnowCoverageTest: OK" or exit 1.
 */
public class SnowCoverageTest {
    static int failures;

    static void check(final String what, final boolean ok, final Object detail) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what + ": " + detail);
        }
    }

    static void near(final String what, final double got, final double want, final double tolerance) {
        check(what, Math.abs(got - want) <= tolerance, "got " + got + ", wanted " + want);
    }

    /** The share of a day without the festival. */
    static double day(final int dayOfYear, final int yearLength) {
        return SnowCoverage.share(false, Season.byOrdinal(dayOfYear / (yearLength / 4)), dayOfYear, yearLength);
    }

    static void share() {
        // the shipped year of 48 days: winter is days 36 to 47. By hand.
        final double[] winter = {1 / 3.0, 2 / 3.0, 1, 1, 1, 1, 1, 1, 1, 1, 2 / 3.0, 1 / 3.0};
        for (int day = 0; day < 48; day++) {
            near("day " + day + " of 48", day(day, 48), day < 36 ? 0 : winter[day - 36], 1e-9);
        }
        near("the last day of autumn", day(35, 48), 0, 0);
        near("the first day of spring: nothing is left", day(0, 48), 0, 0);
        // the festival, on every day of every season
        for (int day = 0; day < 48; day++) {
            near("Winter Festival on day " + day, SnowCoverage.share(true, Season.byOrdinal(day / 12), day, 48), 1, 0);
        }
        // Serene Seasons' year (96 days) and the longest
        near("day 72 of 96", day(72, 96), 1 / 3.0, 1e-9);
        near("day 74 of 96", day(74, 96), 1, 0);
        near("day 95 of 96", day(95, 96), 1 / 3.0, 1e-9);
        near("day 959 of 960", day(959, 960), 1 / 3.0, 1e-9);
        // short years: the snow still comes and goes the same way, and at least one day is all white
        for (int length = 4; length <= 960; length += 4) {
            final int season = length / 4;
            double most = 0;
            for (int d = 0; d < season; d++) {
                final double here = day(3 * season + d, length);
                near("year of " + length + ", winter's day " + d + " and its mirror", here, day(length - 1 - d, length), 1e-9);
                check("year of " + length + ", winter's day " + d + " has snow", here > 0 && here <= 1, here);
                most = Math.max(most, here);
            }
            near("year of " + length + ": a day that is all white", most, 1, 0);
            near("year of " + length + ": the first day of spring", day(0, length), 0, 0);
        }
        near("a year length a server should never send", SnowCoverage.share(false, Season.WINTER, 0, 0), 1, 0);
    }

    static void patches() {
        final int side = 600;
        for (final double share : new double[]{0.1, 1 / 3.0, 0.5, 2 / 3.0, 0.9}) {
            int covered = 0;
            int alike = 0;
            int alone = 0;
            for (int x = -side / 2; x < side / 2; x++) {
                for (int z = -side / 2; z < side / 2; z++) {
                    final boolean here = SnowCoverage.covered(x, z, share);
                    covered += here ? 1 : 0;
                    alike += here == SnowCoverage.covered(x + 1, z, share) ? 1 : 0;
                    alike += here == SnowCoverage.covered(x, z + 1, share) ? 1 : 0;
                    alone += here && !SnowCoverage.covered(x + 1, z, share) && !SnowCoverage.covered(x - 1, z, share)
                            && !SnowCoverage.covered(x, z + 1, share) && !SnowCoverage.covered(x, z - 1, share) ? 1 : 0;
                }
            }
            final double all = (double) side * side;
            near("a share of " + share + " covers that much of the ground", covered / all, share, 0.03);
            // single random blocks would be alike in share^2 + (1 - share)^2 of the pairs: 0.56 at a third, 0.50 at a half
            check("at " + share + " neighbours are alike: patches, not single blocks", alike / (2 * all) > 0.87, alike / (2 * all));
            check("at " + share + " almost no covered block stands alone", alone / all < 0.01, alone / all);
        }
        double low = 1;
        double high = 0;
        for (int x = -2000; x < 2000; x += 3) {
            for (int z = -50; z < 50; z++) {
                final double value = SnowCoverage.value(x, z);
                low = Math.min(low, value);
                high = Math.max(high, value);
                check("value in 0 to just under 1", value >= 0 && value < 1, value);
                check("the same every time", value == SnowCoverage.value(x, z), x + ", " + z);
                // what is covered at a third is covered at two thirds and at 1, and nothing at 0
                check("patches only grow", !SnowCoverage.covered(x, z, 1 / 3.0) || SnowCoverage.covered(x, z, 2 / 3.0), x + ", " + z);
                check("all at 1, none at 0", SnowCoverage.covered(x, z, 1) && !SnowCoverage.covered(x, z, 0), x + ", " + z);
            }
        }
        check("the values use the whole range", low < 0.02 && high > 0.98, low + " to " + high);
        check("far coordinates work", SnowCoverage.value(29_999_999, -29_999_999) >= 0 && SnowCoverage.value(-29_999_999, 29_999_999) < 1, "");
    }

    static void sweep() {
        final int radius = 6;
        final SectionSweep sweep = new SectionSweep(-4, 100, radius);
        final List<int[]> drawn = new ArrayList<>();
        int steps = 0;
        while (!sweep.done() && steps < 10_000) {
            final int before = drawn.size();
            // one chunk in five is not loaded, the others have one to three surface sections
            sweep.step(8, (x, z) -> {
                final int n = Math.floorMod(x * 7 + z, 5) == 0 ? 0 : 1 + Math.floorMod(x + z, 3);
                final int[] out = new int[n];
                for (int i = 0; i < n; i++) {
                    out[i] = 4 + i;
                }
                return out;
            }, (x, y, z) -> drawn.add(new int[]{x, y, z}));
            check("a step draws 8 sections, fewer only at the end", drawn.size() - before == 8 || sweep.done(), drawn.size() - before);
            steps++;
        }
        int want = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                final int x = -4 + dx;
                final int z = 100 + dz;
                want += Math.floorMod(x * 7 + z, 5) == 0 ? 0 : 1 + Math.floorMod(x + z, 3);
            }
        }
        check("every surface section of every chunk", drawn.size() == want, drawn.size() + " of " + want);
        final Set<String> once = new HashSet<>();
        long last = 0;
        for (final int[] one : drawn) {
            check("once", once.add(one[0] + "," + one[1] + "," + one[2]), one[0] + ", " + one[2]);
            final long distance = (long) (one[0] + 4) * (one[0] + 4) + (long) (one[2] - 100) * (one[2] - 100);
            check("the nearest first", distance >= last, one[0] + ", " + one[2]);
            check("inside the radius", Math.abs(one[0] + 4) <= radius && Math.abs(one[2] - 100) <= radius, one[0] + ", " + one[2]);
            last = distance;
        }
        sweep.step(8, (x, z) -> new int[]{1}, (x, y, z) -> check("nothing after the end", false, ""));
    }

    static void mode() {
        check("the ids of the config file", WinterGroundMode.IDS.equals(List.of("auto", "off", "light", "full")), WinterGroundMode.IDS);
        for (final WinterGroundMode mode : WinterGroundMode.values()) {
            check(mode + " reads back", WinterGroundMode.fromId(mode.id()) == mode, "");
            check(mode + " never resolves to auto", mode.resolve(true) != WinterGroundMode.AUTO && mode.resolve(false) != WinterGroundMode.AUTO, "");
            check(mode + ": the player's own choice stands next to Serene Seasons", mode == WinterGroundMode.AUTO || mode.resolve(true) == mode && mode.resolve(false) == mode, "");
        }
        check("auto is full", WinterGroundMode.AUTO.resolve(false) == WinterGroundMode.FULL, "");
        check("auto is off next to Serene Seasons", WinterGroundMode.AUTO.resolve(true) == WinterGroundMode.OFF, "");
        check("an unknown word is auto", WinterGroundMode.fromId("white") == WinterGroundMode.AUTO, "");
        check("a hand-edited 'Full' is a mode (the config's validator takes it)", WinterGroundMode.isId("Full") && WinterGroundMode.isId(" LIGHT ")
                && WinterGroundMode.fromId("Full") == WinterGroundMode.FULL && WinterGroundMode.fromId("OFF") == WinterGroundMode.OFF, "");
        check("an unknown word or none is no mode", !WinterGroundMode.isId("white") && !WinterGroundMode.isId(null) && WinterGroundMode.fromId(null) == WinterGroundMode.AUTO, "");
    }

    public static void main(final String[] args) {
        share();
        patches();
        sweep();
        mode();
        System.out.println(failures == 0 ? "SnowCoverageTest: OK" : "SnowCoverageTest: " + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
