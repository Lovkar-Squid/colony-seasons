package me.lovkar.seasons.styles;

/**
 * A look in force for one colony's decorations: what the world should show. It is what {@link StyleRules#effective}
 * makes of a {@link Choice} for the colony owner's supporter rank, and what {@link SupporterStyles#look} answers. Every
 * part is a stable id of {@link StyleRules#TABLE} (saved as a string, never renumbered); {@code plaque} is whether the
 * Titan plaque stands by the tree.
 *
 * <p>Pure data with no Minecraft class in it, so the unit test (tools/unit/StyleRulesTest.java) can load it.</p>
 *
 * @param style  the decorations' look: classic, palette_1 to palette_4, gold or mantle
 * @param star   the tree star's shape: classic, shape_1 to shape_3
 * @param emblem the mark in the New Year fireworks: none, colossus or titan
 * @param plaque whether the plaque stands
 */
public record Look(String style, String star, String emblem, boolean plaque) {

    /** Today's look, everyone's: the default, and the look whenever supporter looks are off. */
    public static final Look CLASSIC = new Look(StyleRules.CLASSIC, StyleRules.CLASSIC, StyleRules.NONE, false);
}
