import me.lovkar.seasons.styles.Choice;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.StyleRules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Unit test of the supporter looks' rule table (0.4.0, chunk S1, build plan 2.1 and 2.2): the rank each row needs, written
 * out here by hand so a wrong rank in the table cannot agree with itself; the clamp of each part on its own; the start
 * grace and supporter looks off. Run by tools/checks.sh against the built jar (a plain
 * `java -cp <jar> StyleRulesTest.java`, no Minecraft class is loaded). One line per failure, "StyleRulesTest: OK" or exit 1.
 *
 * <p>Chunk S2 (build plan 3.2): the values a look gives the block properties (style, finish, shape, the needles), for
 * every style and star of the table and for unknown ids, and the same rules on a block state written as a property map
 * (every look and back to Classic gives the state back, every other property kept). {@code Styles.apply} itself needs
 * the game's block states: the csstyles probe (mode place) checks it on every state of every styled block.</p>
 */
public class StyleRulesTest {
    static int failures;

    static void check(final String what, final boolean ok, final Object detail) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what + ": " + detail);
        }
    }

    static void eq(final String what, final Object got, final Object want) {
        check(what, got == null ? want == null : got.equals(want), "got " + got + ", want " + want);
    }

    /** Build plan 2.1 by hand: part, id, rank. */
    static final String[][] PLAN = {
            {"style", "classic", "0"}, {"style", "palette_1", "1"}, {"style", "palette_2", "1"}, {"style", "palette_3", "1"},
            {"style", "palette_4", "1"}, {"style", "gold", "2"}, {"style", "mantle", "3"},
            {"star", "classic", "0"}, {"star", "shape_1", "2"}, {"star", "shape_2", "2"}, {"star", "shape_3", "2"},
            {"emblem", "none", "0"}, {"emblem", "colossus", "2"}, {"emblem", "titan", "3"},
            {"plaque", "on", "3"}, {"plaque", "off", "3"}};

    static void table() {
        eq("the table has one row per line of the plan", StyleRules.TABLE.size(), PLAN.length);
        final Set<String> seen = new HashSet<>();
        for (final String[] line : PLAN) {
            final StyleRules.Row row = StyleRules.row(line[0], line[1]);
            check("row " + line[0] + "." + line[1] + " exists", row != null, "");
            if (row != null) {
                eq("row " + line[0] + "." + line[1] + " needs rank " + line[2], row.rank(), Integer.parseInt(line[2]));
            }
            check("row " + line[0] + "." + line[1] + " is listed once", seen.add(line[0] + "." + line[1]), "");
        }
        for (final StyleRules.Row row : StyleRules.TABLE) {
            check("every id is a short lower-case word (it is saved and sent)", row.id().matches("[a-z0-9_]{1," + StyleRules.MAX_ID + "}"), row.id());
            check("every part is known", StyleRules.knownPart(row.part()), row.part());
        }
        eq("the parts in the tab's order", StyleRules.LISTED, List.of("style", "star", "emblem"));
        eq("every part", StyleRules.PARTS, List.of("style", "star", "emblem", "plaque"));
        eq("no row for an unknown id", StyleRules.row("style", "rainbow"), null);
        eq("no row for an unknown part", StyleRules.row("colour", "gold"), null);
        check("an unknown part is not known", !StyleRules.knownPart("colour") && !StyleRules.knownPart(""), "");
        eq("the star's rows in order", ids(StyleRules.rows("star")), List.of("classic", "shape_1", "shape_2", "shape_3"));
        eq("the lang key of a look", StyleRules.langKey("style", "gold"), "com.colony_seasons.style.style.gold");
        eq("the tier names", List.of(StyleRules.tierName(0), StyleRules.tierName(1), StyleRules.tierName(2), StyleRules.tierName(3)),
                List.of("", "Waker", "Colossus", "Titan"));
        eq("the Classic look", Look.CLASSIC, new Look("classic", "classic", "none", false));
        eq("the default choice (Classic, the plaque on)", Choice.DEFAULT, new Choice("classic", "classic", "none", true));
    }

    static List<String> ids(final List<StyleRules.Row> rows) {
        final List<String> out = new ArrayList<>();
        for (final StyleRules.Row row : rows) {
            out.add(row.id());
        }
        return out;
    }

    static void unlocks() {
        for (final String[] line : PLAN) {
            final int need = Integer.parseInt(line[2]);
            for (int rank = 0; rank <= 3; rank++) {
                eq("rank " + rank + " and " + line[0] + "." + line[1], StyleRules.unlocked(line[0], line[1], rank), rank >= need);
            }
        }
        check("an unknown id is never unlocked", !StyleRules.unlocked("style", "rainbow", 3), "");
        check("a negative rank counts as 0", StyleRules.unlocked("style", "classic", -1) && !StyleRules.unlocked("style", "palette_1", -1), "");
    }

    static void clamps() {
        final Choice all = new Choice("gold", "shape_2", "titan", true);
        eq("Titan: everything as chosen", StyleRules.effective(all, 3), new Look("gold", "shape_2", "titan", true));
        eq("Colossus: gold and the star, the Titan mark falls to none, no plaque", StyleRules.effective(all, 2),
                new Look("gold", "shape_2", "none", false));
        eq("Waker: gold falls to classic, not to a palette", StyleRules.effective(all, 1), new Look("classic", "classic", "none", false));
        eq("nobody: Classic", StyleRules.effective(all, 0), Look.CLASSIC);
        eq("Waker with a palette keeps it", StyleRules.effective(new Choice("palette_3", "classic", "none", true), 1),
                new Look("palette_3", "classic", "none", false));
        eq("Colossus with Mantle: the style falls alone, the star and the mark stay", StyleRules.effective(new Choice("mantle", "shape_1", "colossus", true), 2),
                new Look("classic", "shape_1", "colossus", false));
        eq("Titan with the plaque off: no plaque", StyleRules.effective(new Choice("mantle", "classic", "titan", false), 3),
                new Look("mantle", "classic", "titan", false));
        eq("unknown ids count as Classic", StyleRules.effective(new Choice("aurora", "shape_9", "comet", true), 3),
                new Look("classic", "classic", "none", true));
        eq("no choice: Classic", StyleRules.effective(null, 3), Look.CLASSIC);
        eq("the default choice for a Titan: Classic with the plaque", StyleRules.effective(Choice.DEFAULT, 3),
                new Look("classic", "classic", "none", true));
        eq("the default choice for a Colossus: Classic", StyleRules.effective(Choice.DEFAULT, 2), Look.CLASSIC);
    }

    static void choices() {
        final Choice c = Choice.DEFAULT.with("style", "gold").with("star", "shape_1").with("emblem", "colossus").with("plaque", "off");
        eq("a choice part by part", c, new Choice("gold", "shape_1", "colossus", false));
        eq("the plaque on again", c.with("plaque", "on").plaque(), true);
        eq("an unknown part changes nothing", c.with("colour", "red"), c);
        eq("the values by part", List.of(c.value("style"), c.value("star"), c.value("emblem"), c.value("plaque"), c.value("colour")),
                List.of("gold", "shape_1", "colossus", "off", ""));
        eq("the Classic values", List.of(StyleRules.classic("style"), StyleRules.classic("star"), StyleRules.classic("emblem"), StyleRules.classic("plaque")),
                List.of("classic", "classic", "none", "off"));
    }

    static void inForce() {
        final Choice gold = new Choice("gold", "shape_1", "colossus", true);
        final Look shown = new Look("palette_2", "classic", "none", false);
        final long grace = StyleRules.GRACE_MS;
        eq("the grace is ten minutes", grace, 10 * 60 * 1000L);
        eq("looks off: Classic, whatever was shown or chosen", StyleRules.inForce(false, false, 0, shown, gold, 3), Look.CLASSIC);
        eq("looks off after the read: Classic", StyleRules.inForce(false, true, grace * 2, shown, gold, 3), Look.CLASSIC);
        eq("before the first read: the look shown", StyleRules.inForce(true, false, 0, shown, gold, 0), shown);
        eq("before the first read, the grace's last moment: the look shown", StyleRules.inForce(true, false, grace - 1, shown, gold, 0), shown);
        eq("the grace over, the list still unread: nobody is a supporter", StyleRules.inForce(true, false, grace, shown, gold, 0), Look.CLASSIC);
        eq("the list read: the choice for the rank, at once", StyleRules.inForce(true, true, 0, shown, gold, 2),
                new Look("gold", "shape_1", "colossus", false));
        eq("the list read, the owner not listed: Classic", StyleRules.inForce(true, true, 0, shown, gold, 0), Look.CLASSIC);
        eq("no shown look in the grace: Classic", StyleRules.inForce(true, false, 0, null, gold, 3), Look.CLASSIC);
    }

    /** Build plan 3.2 by hand: the finish and the needles of each style (rules 2 and 4). */
    static final String[][] FINISH = {
            {"classic", "classic", "classic"}, {"palette_1", "classic", "classic"}, {"palette_2", "classic", "classic"},
            {"palette_3", "classic", "classic"}, {"palette_4", "classic", "classic"}, {"gold", "gold", "gold"},
            {"mantle", "mantle", "mantle"}};
    static final String[] STARS = {"classic", "shape_1", "shape_2", "shape_3"};

    static void onBlocks() {
        eq("the finishes, in the block property's order", StyleRules.FINISHES, List.of("classic", "gold", "mantle"));
        eq("the properties a look sets", StyleRules.LOOK_PROPERTIES, List.of("style", "finish", "shape"));
        eq("the signal star is no star anybody can choose", StyleRules.row(StyleRules.STAR, StyleRules.SIGNAL), null);
        check("gilded needles are on (the owner, 11 Dec 2026: a Gold tree has gold-tipped needles)", StyleRules.NEEDLES_GOLD, "");
        eq("finish of no look: classic", StyleRules.finishOf(null), "classic");
        eq("shape of no look: classic", StyleRules.shapeOf(null), "classic");
        eq("style of no look: classic", StyleRules.styleOf(null), "classic");
        for (final String[] f : FINISH) {
            for (final String star : STARS) {
                final Look look = new Look(f[0], star, "none", false);
                final String at = f[0] + "/" + star;
                eq("style of " + at, StyleRules.styleOf(look), f[0]);
                eq("finish of " + at, StyleRules.finishOf(look), f[1]);
                eq("needles of " + at, StyleRules.needlesOf(look), f[2]);
                eq("shape of " + at, StyleRules.shapeOf(look), "mantle".equals(f[0]) ? "signal" : star);
                eq("valueFor style of " + at, StyleRules.valueFor("style", look), StyleRules.styleOf(look));
                eq("valueFor finish of " + at, StyleRules.valueFor("finish", look), StyleRules.finishOf(look));
                eq("valueFor shape of " + at, StyleRules.valueFor("shape", look), StyleRules.shapeOf(look));
                for (final String other : new String[]{"lit", "facing", "half", "variant", "persistent", "distance", "axis", "emblem", null}) {
                    eq("a look leaves " + other + " alone (" + at + ")", StyleRules.valueFor(other, look), null);
                }
            }
        }
        final Look unknown = new Look("velvet", "comet", "none", false);
        eq("an unknown style is classic", StyleRules.styleOf(unknown), "classic");
        eq("an unknown style has the classic finish", StyleRules.finishOf(unknown), "classic");
        eq("an unknown star is classic", StyleRules.shapeOf(unknown), "classic");
        eq("an unknown style has classic needles", StyleRules.needlesOf(unknown), "classic");
        eq("a palette keeps a chosen star", StyleRules.shapeOf(new Look("palette_2", "shape_3", "none", false)), "shape_3");
        eq("Mantle's star is the signal star, whatever was chosen", StyleRules.shapeOf(new Look("mantle", "shape_1", "titan", true)), "signal");
        for (final String p : StyleRules.LOOK_PROPERTIES) {
            eq("Classic gives " + p + " classic", StyleRules.valueFor(p, Look.CLASSIC), "classic");
        }

        // the rules on a block state as a property map: a look sets only its own properties, Classic gives the state back
        final List<java.util.Map<String, String>> states = List.of(
                java.util.Map.of("facing", "east", "style", "classic"),
                java.util.Map.of("facing", "west", "lit", "true", "variant", "2", "style", "classic"),
                java.util.Map.of("lit", "true", "style", "classic"),
                java.util.Map.of("lit", "true", "finish", "classic", "shape", "classic"),
                java.util.Map.of("half", "upper", "lit", "false", "finish", "classic", "shape", "classic"),
                java.util.Map.of("facing", "north", "finish", "classic"),
                java.util.Map.of("finish", "classic"),
                java.util.Map.of("axis", "y"));
        for (final java.util.Map<String, String> s : states) {
            for (final String[] f : FINISH) {
                for (final String star : STARS) {
                    final Look look = new Look(f[0], star, "titan", true);
                    final java.util.Map<String, String> styled = applied(s, look);
                    for (final java.util.Map.Entry<String, String> e : s.entrySet()) {
                        if (!StyleRules.LOOK_PROPERTIES.contains(e.getKey())) {
                            eq("a look keeps " + e.getKey() + " of " + s + " (" + look + ")", styled.get(e.getKey()), e.getValue());
                        }
                    }
                    eq("the same properties after a look (" + s + ", " + look + ")", styled.keySet(), s.keySet());
                    eq("a look and back to Classic gives the state back (" + s + ", " + look + ")", applied(styled, Look.CLASSIC), s);
                }
            }
        }
    }

    /** Rules 1 to 3 of build plan 3.2 on a property map, as Styles.apply puts them on a block state. */
    static java.util.Map<String, String> applied(final java.util.Map<String, String> state, final Look look) {
        final java.util.Map<String, String> out = new java.util.TreeMap<>(state);
        for (final java.util.Map.Entry<String, String> e : state.entrySet()) {
            final String value = StyleRules.valueFor(e.getKey(), look);
            if (value != null) {
                out.put(e.getKey(), value);
            }
        }
        return out;
    }

    public static void main(final String[] args) {
        table();
        unlocks();
        clamps();
        choices();
        inForce();
        onBlocks();
        System.out.println(failures == 0 ? "StyleRulesTest: OK" : "StyleRulesTest: " + failures + " FAILED");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
