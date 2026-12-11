package me.lovkar.seasons.styles;

import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.StyleProps;
import me.lovkar.seasons.decor.DecorPlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A look on a block state (0.4.0, chunk S2, build plan 3.2): the state the Decorator puts up in a colony with this look.
 * A pure function of the state and the look: it reads no world and sets no block (only {@code DecorPlacer} sets blocks,
 * tools/check_decor.py rule 2). The values come from {@link StyleRules} (pure, unit-tested); here they go onto the block
 * properties of {@link StyleProps}.
 *
 * <p>The rules, in this order:</p>
 * <ol>
 *   <li>a state with {@code style} takes the look's style;</li>
 *   <li>a state with {@code finish} takes gold for Gold, mantle for Mantle, classic otherwise (a palette does not
 *       change the stars, the gift pile or the crate);</li>
 *   <li>a state with {@code shape} takes the signal star under Mantle, else the look's star;</li>
 *   <li>the game's spruce leaves of the tree become {@code festival_needles} with the needles' finish when that is not
 *       classic ({@link StyleRules#needlesOf}: Mantle; Gold only with {@link StyleRules#NEEDLES_GOLD});</li>
 *   <li>{@code festival_needles} whose finish becomes classic are the spruce leaves again, as the Decorator puts them
 *       ({@code DecorPlacer.normalise(spruce_leaves[persistent=true])}).</li>
 * </ol>
 *
 * <p>Every other property is kept ({@code lit}, {@code facing}, {@code half}, the lantern string's {@code variant}), and
 * any other block is returned as it is. {@code apply(apply(s, look), Look.CLASSIC) == s} for every state the Decorator
 * puts up (the csstyles probe, mode place, proves it on the live registry). Owner question Q1's default: under Mantle
 * the wall decorations take Mantle's palette too (rule 1), so the colony matches its tree; Mantle on the tree only would
 * be one line here.</p>
 */
public final class Styles {
    private Styles() {
    }

    /** The state {@code s} in the look {@code look} (the rules above); {@code s} itself when the look changes nothing. */
    public static BlockState apply(final BlockState s, final Look look) {
        if (s == null) {
            return null;
        }
        final Look l = look == null ? Look.CLASSIC : look;
        if (s.is(Blocks.SPRUCE_LEAVES)) {
            final String needles = StyleRules.needlesOf(l);
            return StyleRules.CLASSIC.equals(needles) ? s
                    : SeasonsBlocks.FESTIVAL_NEEDLES.get().defaultBlockState().setValue(StyleProps.FINISH, StyleProps.Finish.byId(needles));
        }
        if (s.is(SeasonsBlocks.FESTIVAL_NEEDLES.get())) {
            final String needles = StyleRules.needlesOf(l);
            return StyleRules.CLASSIC.equals(needles) ? spruce() : s.setValue(StyleProps.FINISH, StyleProps.Finish.byId(needles));
        }
        BlockState out = s;
        if (out.hasProperty(StyleProps.STYLE)) {
            out = out.setValue(StyleProps.STYLE, StyleProps.Style.byId(StyleRules.valueFor("style", l)));
        }
        if (out.hasProperty(StyleProps.FINISH)) {
            out = out.setValue(StyleProps.FINISH, StyleProps.Finish.byId(StyleRules.valueFor("finish", l)));
        }
        if (out.hasProperty(StyleProps.SHAPE)) {
            out = out.setValue(StyleProps.SHAPE, StyleProps.Shape.byId(StyleRules.valueFor("shape", l)));
        }
        return out;
    }

    /** The tree's spruce leaves as the Decorator puts them (rule 5). */
    public static BlockState spruce() {
        return DecorPlacer.normalise(Blocks.SPRUCE_LEAVES.defaultBlockState(), BlockPos.ZERO);
    }
}
