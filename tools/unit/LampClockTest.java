import me.lovkar.seasons.decor.LampClock;

/**
 * Unit test of the lantern posts' clock (chunk SN2): when they are lit and how the stretches of lit night and unlit day
 * are numbered. Run by tools/checks.sh against the built jar (a plain `java -cp <jar> LampClockTest.java`, no Minecraft
 * class is loaded). One line per failure, "LampClockTest: OK" or exit 1.
 */
public class LampClockTest {
    static int failures;

    static void check(final String what, final boolean ok, final Object detail) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what + ": " + detail);
        }
    }

    static void night() {
        check("the pair is dusk before dawn, inside one day", LampClock.LIT_FROM_TICK > 6000 && LampClock.LIT_FROM_TICK < LampClock.LIT_UNTIL_TICK
                && LampClock.LIT_UNTIL_TICK < LampClock.DAY, LampClock.LIT_FROM_TICK + ".." + LampClock.LIT_UNTIL_TICK);
        check("noon is day", !LampClock.night(6000), "");
        check("the tick before dusk is day", !LampClock.night(LampClock.LIT_FROM_TICK - 1), "");
        check("dusk is night", LampClock.night(LampClock.LIT_FROM_TICK), "");
        check("midnight is night", LampClock.night(18000), "");
        check("the last tick before dawn is night", LampClock.night(LampClock.LIT_UNTIL_TICK - 1), "");
        check("dawn is day", !LampClock.night(LampClock.LIT_UNTIL_TICK), "");
        check("tick 0 (the morning) is day", !LampClock.night(0), "");
        check("the end of the day is day", !LampClock.night(LampClock.DAY - 1), "");
    }

    static void phases() {
        final long d = LampClock.DAY;
        final long a = LampClock.phaseOf(5 * d + 1000);
        check("a morning and the noon of its day are one stretch", LampClock.phaseOf(5 * d + 6000) == a, "");
        check("day turning over at tick 0 is no new stretch", LampClock.phaseOf(5 * d + LampClock.LIT_UNTIL_TICK + 10) == LampClock.phaseOf(6 * d + 10), "");
        final long dusk = LampClock.phaseOf(5 * d + LampClock.LIT_FROM_TICK);
        check("dusk is a new stretch", dusk != LampClock.phaseOf(5 * d + LampClock.LIT_FROM_TICK - 1), "");
        check("a night is one stretch", LampClock.phaseOf(5 * d + 18000) == dusk && LampClock.phaseOf(5 * d + LampClock.LIT_UNTIL_TICK - 1) == dusk, "");
        final long dawn = LampClock.phaseOf(5 * d + LampClock.LIT_UNTIL_TICK);
        check("dawn is a new stretch", dawn != dusk, "");
        check("every stretch is told from the next by the number", dusk > a && dawn > dusk && LampClock.phaseOf(6 * d + 1000) == dawn, "");
        // the same time of another day is another stretch (a command that sets the same time of a later day applies it again)
        check("the same time of another day is another stretch", LampClock.phaseOf(6 * d + 18000) != dusk, "");
        // a fixed time (a dimension without a sun): one time, one stretch, for as long as it is asked
        check("a fixed time never changes the stretch", LampClock.phaseOf(18000) == LampClock.phaseOf(18000) && LampClock.night(18000), "");
        check("times before the first day count too (midnight is no edge)", LampClock.phaseOf(-1) == LampClock.phaseOf(0) && LampClock.phaseOf(-6000) < LampClock.phaseOf(0) && LampClock.night(Math.floorMod(-6000L, d)), "");
    }

    public static void main(final String[] args) {
        night();
        phases();
        System.out.println(failures == 0 ? "LampClockTest: OK" : "LampClockTest: " + failures + " FAILED");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
