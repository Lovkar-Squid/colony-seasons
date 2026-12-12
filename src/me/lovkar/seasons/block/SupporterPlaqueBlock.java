package me.lovkar.seasons.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The supporter plaque (0.4.0, chunk S4, docs/supporter-styles.md section 4): a small standing board on a short post
 * that the Decorator puts up beside the festival tree of a Titan colony whose plaque is switched on. Its block entity
 * ({@link SupporterPlaqueBlockEntity}) holds the colony owner's account name, which the renderer draws under "With the
 * support of". Cosmetic only.
 *
 * <p>{@code facing} is the way the board's text looks (away from the tree). Collision is the thin post only (the board has none, so
 * nothing is boxed in by it and nothing can stand on it); the outline is the whole board.
 * It has no item, no recipe and no loot table ({@code noLootTable()} in the registration): only the Decorator puts it up,
 * for free, and pick-block gives nothing. It stands like a sign: on any block below that is solid on top, and it breaks
 * (nothing dropped) when that block goes.</p>
 *
 * <p>Like every block the Decorator places it tells the decoration ledger about every change from {@code onRemove} and
 * passes its drops through {@code DecorDrops.filter} (tools/check_decor.py).</p>
 */
public class SupporterPlaqueBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<SupporterPlaqueBlock> CODEC = simpleCodec(SupporterPlaqueBlock::new);
    /** The post (tools/textures/plaque.py: 2 x 6 x 2 px); the only part with collision. */
    private static final VoxelShape POST = Block.box(7, 0, 7, 9, 6, 9);
    /** The board and the post, facing north or south (the board runs along x), and facing east or west (along z). */
    private static final VoxelShape OUTLINE_X = net.minecraft.world.phys.shapes.Shapes.or(POST, Block.box(1, 6, 7, 15, 16, 9));
    private static final VoxelShape OUTLINE_Z = net.minecraft.world.phys.shapes.Shapes.or(POST, Block.box(7, 6, 1, 9, 16, 15));

    public SupporterPlaqueBlock(final Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected @NotNull MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected @NotNull VoxelShape getShape(final @NotNull BlockState state, final @NotNull BlockGetter level,
                                           final @NotNull BlockPos pos, final @NotNull CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? OUTLINE_X : OUTLINE_Z;
    }

    /** The thin post only. */
    @Override
    protected @NotNull VoxelShape getCollisionShape(final @NotNull BlockState state, final @NotNull BlockGetter level,
                                                    final @NotNull BlockPos pos, final @NotNull CollisionContext context) {
        return POST;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(final @NotNull BlockPos pos, final @NotNull BlockState state) {
        return new SupporterPlaqueBlockEntity(pos, state);
    }

    /** Tells the decoration ledger about every change of this block on the server (design 3.3: anything else forgotten). */
    @Override
    protected void onRemove(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos,
                            final @NotNull BlockState now, final boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        me.lovkar.seasons.decor.DecorLedger.blockChanged(level, pos, state, now);
    }

    /** Nothing (no loot table), through the same filter as every other block the Decorator places. */
    @Override
    protected @NotNull List<ItemStack> getDrops(final @NotNull BlockState state, final LootParams.@NotNull Builder params) {
        return me.lovkar.seasons.decor.DecorDrops.filter(state, params, super.getDrops(state, params));
    }

    /** Stands on a block that is solid on top, as a sign does. */
    @Override
    protected boolean canSurvive(final @NotNull BlockState state, final @NotNull LevelReader level, final @NotNull BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Breaks when the block it stands on goes. */
    @Override
    protected @NotNull BlockState updateShape(final @NotNull BlockState state, final @NotNull Direction direction,
                                              final @NotNull BlockState neighbour, final @NotNull LevelAccessor level,
                                              final @NotNull BlockPos pos, final @NotNull BlockPos neighbourPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    /** Pick-block gives nothing: the block has no item. */
    @Override
    public @NotNull ItemStack getCloneItemStack(final @NotNull LevelReader level, final @NotNull BlockPos pos, final @NotNull BlockState state) {
        return ItemStack.EMPTY;
    }
}
