package me.lovkar.seasons.styles;

import java.util.ArrayList;
import java.util.List;

/**
 * The supporter looks of the Decorator's work and who may choose them: cosmetic only, the same decorations (items, costs,
 * work and behaviour) in every look.
 *
 * <p>{@link #TABLE} is the whole rule, one {@link Row} per choosable value (the Colonies at War {@code WagonStyles.TABLE}
 * pattern), so one more look is one more line. A row names its part, its id and the supporter rank it needs: 0 for
 * everyone, 1 for Waker (a Discord booster counts as Waker), 2 for Colossus, 3 for Titan
 * ({@link me.lovkar.seasons.supporters.Supporters#rank(java.util.UUID)}). The ids are saved as strings
 * ({@link StyleData}) and are never renumbered or renamed; their display names are lang lines only,
 * {@code com.colony_seasons.style.<part>.<id>} ({@link #langKey}; tools/check_lang.py reads the rows of this table).</p>
 *
 * <p>The tier that counts is always the colony owner's. {@link #effective} clamps each part on its own: a part the
 * owner's rank does not unlock shows its Classic value (never a lower paid value), and the choice is kept, so it comes
 * back with the tier. {@link #inForce} adds the server's two other rules: supporter looks off, and the start grace.</p>
 *
 * <p>Pure: no Minecraft class, no state. The unit test (tools/unit/StyleRulesTest.java) and the csstyles probe ask it.</p>
 */
public final class StyleRules {
    private StyleRules() {
    }

    /** The parts. */
    public static final String STYLE = "style";
    public static final String STAR = "star";
    public static final String EMBLEM = "emblem";
    public static final String PLAQUE = "plaque";

    /** The Classic value of the style and the star, and of the emblem: what everyone has. */
    public static final String CLASSIC = "classic";
    public static final String NONE = "none";
    /** The two values of the plaque switch. */
    public static final String ON = "on";
    public static final String OFF = "off";

    /** The parts the Style tab lists as rows of looks, in its order (the plaque is a switch and sent apart). */
    public static final List<String> LISTED = List.of(STYLE, STAR, EMBLEM);
    /** Every part a choice can name. */
    public static final List<String> PARTS = List.of(STYLE, STAR, EMBLEM, PLAQUE);

    /** The longest part or id a client may send ({@code ChooseStylePayload} reads both with this limit). */
    public static final int MAX_ID = 32;

    /**
     * The start grace: after a server start, while the supporter list has not been read yet, a colony keeps the look it
     * showed before the restart for at most this long, so a restart never flips every styled colony to Classic and back.
     */
    public static final long GRACE_MS = 10 * 60 * 1000L;

    /**
     * One choosable value: its part, its stable id (saved, never renumbered) and the supporter rank it needs.
     *
     * @param part one of {@link #PARTS}
     * @param id   the value's id, also the end of its lang key
     * @param rank 0 everyone, 1 Waker, 2 Colossus, 3 Titan
     */
    public record Row(String part, String id, int rank) {
    }

    /**
     * The whole rule (build plan 2.1). Classic for everyone; four colour palettes from Waker up; Gold, the three tree
     * star shapes and the Colossus firework mark from Colossus up; Mantle, the Titan mark and the plaque for a Titan.
     * The plaque has two rows, on and off, both Titan rows: only a Titan colony switches it.
     */
    public static final List<Row> TABLE = List.of(
            new Row("style", "classic", 0),
            new Row("style", "palette_1", 1),
            new Row("style", "palette_2", 1),
            new Row("style", "palette_3", 1),
            new Row("style", "palette_4", 1),
            new Row("style", "gold", 2),
            new Row("style", "mantle", 3),
            new Row("star", "classic", 0),
            new Row("star", "shape_1", 2),
            new Row("star", "shape_2", 2),
            new Row("star", "shape_3", 2),
            new Row("emblem", "none", 0),
            new Row("emblem", "colossus", 2),
            new Row("emblem", "titan", 3),
            new Row("plaque", "on", 3),
            new Row("plaque", "off", 3));

    /** The row of this part and id, or null when the table has none. */
    public static Row row(final String part, final String id) {
        for (final Row row : TABLE) {
            if (row.part().equals(part) && row.id().equals(id)) {
                return row;
            }
        }
        return null;
    }

    /** The rows of one part, in table order (empty for an unknown part). */
    public static List<Row> rows(final String part) {
        final List<Row> out = new ArrayList<>();
        for (final Row row : TABLE) {
            if (row.part().equals(part)) {
                out.add(row);
            }
        }
        return List.copyOf(out);
    }

    /** Whether the table knows this part. */
    public static boolean knownPart(final String part) {
        return PARTS.contains(part);
    }

    /** The Classic value of a part: classic for the style and the star, none for the emblem, off for the plaque. */
    public static String classic(final String part) {
        return switch (part) {
            case EMBLEM -> NONE;
            case PLAQUE -> OFF;
            default -> CLASSIC;
        };
    }

    /** Whether an owner of this rank may have this value: a known row whose rank is not above the owner's. */
    public static boolean unlocked(final String part, final String id, final int rank) {
        final Row row = row(part, id);
        return row != null && Math.max(0, rank) >= row.rank();
    }

    /** One part of a choice as it shows for this rank: the value, or the part's Classic value. */
    private static String clamp(final String part, final String id, final int rank) {
        return unlocked(part, id, rank) ? id : classic(part);
    }

    /**
     * The look a choice gives an owner of this rank. Each part is clamped on its own: a part whose row needs more than
     * the rank falls to its Classic value, not to a lower paid one (a Waker who once chose gold gets classic, not a
     * palette). An id the table does not know counts as Classic. The plaque stands only for a Titan with it switched on.
     */
    public static Look effective(final Choice choice, final int rank) {
        if (choice == null) {
            return Look.CLASSIC;
        }
        return new Look(clamp(STYLE, choice.style(), rank), clamp(STAR, choice.star(), rank), clamp(EMBLEM, choice.emblem(), rank),
                choice.plaque() && unlocked(PLAQUE, ON, rank));
    }

    /**
     * The look in force (build plan 2.2), the one rule {@link SupporterStyles#look} applies to the server's state:
     * <ol>
     *   <li>supporter looks off: Classic;</li>
     *   <li>the start grace, while the list has not been read since the server started and less than {@link #GRACE_MS}
     *       has passed: the look the colony showed ({@code shown}, saved in {@link StyleData});</li>
     *   <li>otherwise {@link #effective} for the owner's rank (an unreadable list after the grace: nobody is a supporter).</li>
     * </ol>
     */
    public static Look inForce(final boolean looksOn, final boolean listRead, final long msSinceStart, final Look shown,
                               final Choice choice, final int rank) {
        if (!looksOn) {
            return Look.CLASSIC;
        }
        if (!listRead && msSinceStart < GRACE_MS) {
            return shown == null ? Look.CLASSIC : shown;
        }
        return effective(choice, rank);
    }

    // ---------------------------------------------------------------- a look on the blocks (chunk S2, build plan 3.2)

    /** The block-only star value: a Mantle tree's star is always the signal star, and nobody can choose it. */
    public static final String SIGNAL = "signal";
    /** The style ids that Gold and Mantle are (a style and a finish). */
    public static final String GOLD = "gold";
    public static final String MANTLE = "mantle";
    /** The finishes of the stars, the gift pile, the crate and the needles, in the order of the block property. */
    public static final List<String> FINISHES = List.of(CLASSIC, GOLD, MANTLE);
    /** The block properties a look sets (block/StyleProps); every other property of a state is kept. */
    public static final List<String> LOOK_PROPERTIES = List.of("style", "finish", "shape");

    /**
     * Whether a Gold tree also gets gilded needles. True (the owner, 11 Dec 2026: the needles may be gilded "so that it
     * looks nice"): the Gold tree's plain needles are festival needles with the gold finish, mostly green with gold
     * tips (texture {@code gold_leaves}), next to the gold ornaments, tinsel and star. False gives the Gold tree the
     * game's own green spruce leaves again.
     */
    public static final boolean NEEDLES_GOLD = true;

    /** The {@code style} value of the decorations under a look: its style when the table knows it, else classic. */
    public static String styleOf(final Look look) {
        return look != null && row(STYLE, look.style()) != null ? look.style() : CLASSIC;
    }

    /** The {@code finish} of the stars, the gift pile and the crate: gold for Gold, mantle for Mantle, classic otherwise (a palette too). */
    public static String finishOf(final Look look) {
        final String style = styleOf(look);
        return GOLD.equals(style) || MANTLE.equals(style) ? style : CLASSIC;
    }

    /** The star's {@code shape}: the signal star under Mantle, else the look's star when the table knows it, else classic. */
    public static String shapeOf(final Look look) {
        if (MANTLE.equals(styleOf(look))) {
            return SIGNAL;
        }
        return look != null && row(STAR, look.star()) != null ? look.star() : CLASSIC;
    }

    /**
     * The finish of the tree's needles: mantle under Mantle (Mantle's dark needles); gold under Gold with
     * {@link #NEEDLES_GOLD} (gilded needles); classic otherwise, which means the game's own spruce leaves.
     */
    public static String needlesOf(final Look look) {
        final String style = styleOf(look);
        if (MANTLE.equals(style)) {
            return MANTLE;
        }
        return GOLD.equals(style) && NEEDLES_GOLD ? GOLD : CLASSIC;
    }

    /**
     * The value a look gives one block property: {@code style}, {@code finish} or {@code shape} (rules 1 to 3 of build
     * plan 3.2); {@code null} for every other property, which a look never changes ({@code lit}, {@code facing},
     * {@code half}, {@code variant}, ...).
     */
    public static String valueFor(final String property, final Look look) {
        if (property == null) {
            return null;
        }
        return switch (property) {
            case "style" -> styleOf(look);
            case "finish" -> finishOf(look);
            case "shape" -> shapeOf(look);
            default -> null;
        };
    }

    /** A tier's name: proper nouns, the same in every language ("" for rank 0). */
    public static String tierName(final int rank) {
        return switch (rank) {
            case 1 -> "Waker";
            case 2 -> "Colossus";
            case 3 -> "Titan";
            default -> "";
        };
    }

    /** The lang key of a value's display name: {@code com.colony_seasons.style.<part>.<id>}. */
    public static String langKey(final String part, final String id) {
        return "com.colony_seasons.style." + part + "." + id;
    }
}
