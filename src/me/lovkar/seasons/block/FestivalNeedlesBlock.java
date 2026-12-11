package me.lovkar.seasons.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The festival tree's needles in a supporter look (0.4.0, chunk S2, build plan 3.1): the spruce leaves of the tree in
 * Mantle's dark needles (and gilded needles, should the design ask for them: {@code StyleRules.NEEDLES_GOLD}). Only the
 * Decorator places it, in place of a {@code minecraft:spruce_leaves} of the tree ({@code Styles.apply}); a Classic tree
 * keeps the vanilla leaves.
 *
 * <p>Like {@link OrnamentLeavesBlock} it is no {@code LeavesBlock}: no {@code distance}, {@code persistent} or
 * {@code waterlogged} the world could change behind the ledger's back, no random tick, so it never decays; it is in the
 * {@code #minecraft:leaves} tag (shears and hoes). Its one property is {@code finish}. It tells the decoration ledger
 * about every change from {@code onRemove} and passes its drops through {@code DecorDrops.filter}.</p>
 *
 * <p>Cosmetic only, so it costs and drops what the needles it stands for do: it has no item of its own, the Decorator
 * pays one spruce leaves block for it ({@code DecorPlacer.itemOf}) and gets one back at the take-down, and a player who
 * breaks it gets spruce leaves with shears or silk touch and nothing otherwise (its loot table). Pick-block gives spruce
 * leaves. The model is the game's spruce-leaf texture, tinted by the client by its finish ({@code client/LeafColors}).</p>
 */
public class FestivalNeedlesBlock extends Block {
    public static final MapCodec<FestivalNeedlesBlock> CODEC = simpleCodec(FestivalNeedlesBlock::new);

    public FestivalNeedlesBlock(final Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(StyleProps.FINISH, StyleProps.Finish.CLASSIC));
    }

    @Override
    public @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    /** Tells the decoration ledger about every change of this block on the server (design 3.3: anything but a light switched is forgotten). */
    @Override
    protected void onRemove(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos,
                            final @NotNull BlockState now, final boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        me.lovkar.seasons.decor.DecorLedger.blockChanged(level, pos, state, now);
    }

    /**
     * What it drops: its loot table, except when the Decorator put it up for free, or it is the tree's gift pile or
     * firework crate (S10d, the owner's answer of 20 Nov 2026; see {@link me.lovkar.seasons.decor.DecorDrops}).
     */
    @Override
    protected @NotNull List<ItemStack> getDrops(final @NotNull BlockState state, final LootParams.@NotNull Builder params) {
        return me.lovkar.seasons.decor.DecorDrops.filter(state, params, super.getDrops(state, params));
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(StyleProps.FINISH);
    }

    @Override
    protected boolean isRandomlyTicking(final @NotNull BlockState state) {
        return false;
    }

    /** Burns like the spruce leaves it stands for (cosmetic only: a Mantle tree burns as a Classic one does). */
    @Override
    public int getFlammability(final @NotNull BlockState state, final @NotNull BlockGetter level, final @NotNull BlockPos pos,
                               final @NotNull Direction direction) {
        return Blocks.SPRUCE_LEAVES.defaultBlockState().getFlammability(level, pos, direction);
    }

    /** Spreads fire like the spruce leaves it stands for. */
    @Override
    public int getFireSpreadSpeed(final @NotNull BlockState state, final @NotNull BlockGetter level, final @NotNull BlockPos pos,
                                  final @NotNull Direction direction) {
        return Blocks.SPRUCE_LEAVES.defaultBlockState().getFireSpreadSpeed(level, pos, direction);
    }

    /** Pick-block: the spruce leaves it stands for (the block has no item). */
    @Override
    public @NotNull ItemStack getCloneItemStack(final @NotNull LevelReader level, final @NotNull BlockPos pos, final @NotNull BlockState state) {
        return new ItemStack(Items.SPRUCE_LEAVES);
    }
}
