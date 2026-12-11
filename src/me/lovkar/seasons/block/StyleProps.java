package me.lovkar.seasons.block;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * The supporter looks as block state properties (0.4.0, chunk S2, build plan 3.1): one block id per decoration, the
 * look a property of its state. Cosmetic only: a styled block is the same block, so it costs, drops and behaves exactly
 * as the Classic one (its item, recipe, loot table and tags are untouched).
 *
 * <ul>
 *   <li>{@link #STYLE} on the wreath, the garland, the lantern string, the fairy lights and the ornament and tinsel
 *       leaves: classic, palette_1 to palette_4, gold, mantle;</li>
 *   <li>{@link #FINISH} on the two stars, the gift pile, the firework crate and the festival needles: classic, gold,
 *       mantle (a palette does not change them);</li>
 *   <li>{@link #SHAPE} on the two stars: classic, shape_1 to shape_3, and signal (Mantle's star, never chosen).</li>
 * </ul>
 *
 * <p>Every default is classic, so the blueprints, the items, a player's own placement and the 0.3.0 worlds stay exactly
 * as they were. The serialized names are the ids of {@link me.lovkar.seasons.styles.StyleRules#TABLE} (saved, never
 * renamed); the server picks the value ({@link me.lovkar.seasons.styles.Styles#apply}), never a client.</p>
 */
public final class StyleProps {
    private StyleProps() {
    }

    /** The decorations' look: the style part of the table. */
    public enum Style implements StringRepresentable {
        CLASSIC, PALETTE_1, PALETTE_2, PALETTE_3, PALETTE_4, GOLD, MANTLE;

        @Override
        public @NotNull String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The value of this id; an unknown id (or null) is Classic. */
        public static Style byId(final String id) {
            for (final Style one : values()) {
                if (one.getSerializedName().equals(id)) {
                    return one;
                }
            }
            return CLASSIC;
        }
    }

    /** The finish of the stars, the gift pile, the crate and the needles: Gold and Mantle only (a palette keeps Classic). */
    public enum Finish implements StringRepresentable {
        CLASSIC, GOLD, MANTLE;

        @Override
        public @NotNull String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The value of this id; an unknown id (or null) is Classic. */
        public static Finish byId(final String id) {
            for (final Finish one : values()) {
                if (one.getSerializedName().equals(id)) {
                    return one;
                }
            }
            return CLASSIC;
        }
    }

    /** The star's shape: the star part of the table, and {@code signal}, the star a Mantle tree always has. */
    public enum Shape implements StringRepresentable {
        CLASSIC, SHAPE_1, SHAPE_2, SHAPE_3, SIGNAL;

        @Override
        public @NotNull String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The value of this id; an unknown id (or null) is Classic. */
        public static Shape byId(final String id) {
            for (final Shape one : values()) {
                if (one.getSerializedName().equals(id)) {
                    return one;
                }
            }
            return CLASSIC;
        }
    }

    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final EnumProperty<Finish> FINISH = EnumProperty.create("finish", Finish.class);
    public static final EnumProperty<Shape> SHAPE = EnumProperty.create("shape", Shape.class);
}
