package me.lovkar.seasons.styles;

/**
 * What a colony chose in the Decorator's Style tab, saved per colony in {@link StyleData}. It is kept as chosen whatever
 * the owner's tier is now: when the tier no longer unlocks a part, that part shows Classic ({@link StyleRules#effective})
 * and comes back with the tier. An id this build does not know (written by a newer build) is kept as written and counts
 * as Classic.
 *
 * <p>Pure data with no Minecraft class in it, so the unit test can load it.</p>
 *
 * @param style  the chosen look of the decorations
 * @param star   the chosen tree star shape
 * @param emblem the chosen New Year firework mark
 * @param plaque whether the plaque is switched on (it stands only for a Titan colony)
 */
public record Choice(String style, String star, String emblem, boolean plaque) {

    /** A colony that never chose: Classic, with the plaque on (owner question Q5: on until switched off). */
    public static final Choice DEFAULT = new Choice(StyleRules.CLASSIC, StyleRules.CLASSIC, StyleRules.NONE, true);

    /**
     * This choice with one part changed. The value is taken as it is ({@code on} switches the plaque on, anything else
     * off): the server has checked it against {@link StyleRules#TABLE} before. An unknown part changes nothing.
     */
    public Choice with(final String part, final String value) {
        return switch (part) {
            case StyleRules.STYLE -> new Choice(value, star, emblem, plaque);
            case StyleRules.STAR -> new Choice(style, value, emblem, plaque);
            case StyleRules.EMBLEM -> new Choice(style, star, value, plaque);
            case StyleRules.PLAQUE -> new Choice(style, star, emblem, StyleRules.ON.equals(value));
            default -> this;
        };
    }

    /** The chosen value of one part as its table id ({@code on} or {@code off} for the plaque), or "" for an unknown part. */
    public String value(final String part) {
        return switch (part) {
            case StyleRules.STYLE -> style;
            case StyleRules.STAR -> star;
            case StyleRules.EMBLEM -> emblem;
            case StyleRules.PLAQUE -> plaque ? StyleRules.ON : StyleRules.OFF;
            default -> "";
        };
    }
}
