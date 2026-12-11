package me.lovkar.seasons.client;

import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.StyleProps;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/**
 * The colour of the ornament and tinsel leaves (S10d): their models draw the game's own spruce-leaf texture with
 * tint index 0 under our ornaments, and this gives that index the fixed evergreen colour vanilla gives spruce leaves
 * ({@link FoliageColor#getEvergreenColor()}, #619961 with full alpha), in the world and in the inventory, so the
 * blocks look as they did when the colour was baked into a copy of the texture. Every other tint index (the ornaments
 * and the lights) is left alone (-1).
 *
 * <p>Supporter looks (0.4.0, S2): the festival needles ({@code festival_needles}) use the same model, and a Mantle tree's
 * needles (the needles, and the ornament and tinsel leaves with {@code style=mantle}) take {@link #MANTLE_NEEDLES};
 * gilded needles, if the design ever asks for them, {@link #GOLD_NEEDLES}. The two colours are PLACEHOLDERS: chunk S3
 * (the design pass) sets the final ones. Items always show the Classic colour.</p>
 */
public final class LeafColors {

    /** PLACEHOLDER (S3 replaces it): Mantle's dark needles, full alpha. */
    public static final int MANTLE_NEEDLES = 0xFF3A524A;
    /** PLACEHOLDER (S3 replaces it): gilded needles, full alpha; used only if {@code StyleRules.NEEDLES_GOLD} is switched on. */
    public static final int GOLD_NEEDLES = 0xFFC9A23A;

    private LeafColors() {
    }

    /** Mod-bus listeners; called from {@link SeasonsClient#init} on the physical client only. */
    public static void init(final IEventBus modEventBus) {
        modEventBus.addListener(LeafColors::blocks);
        modEventBus.addListener(LeafColors::items);
    }

    /** The colour of tint index {@code index}: the evergreen colour for 0 (full alpha: the item renderer reads it), else none. */
    public static int colour(final int index) {
        return index == 0 ? FoliageColor.getEvergreenColor() : -1;
    }

    /** The colour of tint index {@code index} of a placed state: the needles' colour of its look for 0, else none. */
    public static int colour(final BlockState state, final int index) {
        if (index != 0) {
            return -1;
        }
        if (state.hasProperty(StyleProps.STYLE) && state.getValue(StyleProps.STYLE) == StyleProps.Style.MANTLE) {
            return MANTLE_NEEDLES;
        }
        if (state.hasProperty(StyleProps.FINISH)) {
            return switch (state.getValue(StyleProps.FINISH)) {
                case MANTLE -> MANTLE_NEEDLES;
                case GOLD -> GOLD_NEEDLES;
                default -> FoliageColor.getEvergreenColor();
            };
        }
        return FoliageColor.getEvergreenColor();
    }

    private static void blocks(final RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> colour(state, index), SeasonsBlocks.ORNAMENT_LEAVES.get(), SeasonsBlocks.TINSEL_LEAVES.get(),
                SeasonsBlocks.FESTIVAL_NEEDLES.get());
    }

    private static void items(final RegisterColorHandlersEvent.Item event) {
        event.register((stack, index) -> colour(index), SeasonsBlocks.ORNAMENT_LEAVES_ITEM.get(), SeasonsBlocks.TINSEL_LEAVES_ITEM.get());
    }
}
