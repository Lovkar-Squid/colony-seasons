package me.lovkar.seasons.client;

import me.lovkar.seasons.winter.SnowRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

import java.util.HashMap;
import java.util.Map;

/** A little world of block states for the tests and the pictures of chunk SN1, with the game's own height map rules. */
final class Grid implements BlockGetter, SnowRules.Surroundings {

    static final int FLOOR = -16;
    static final int TOP = 48;

    final Map<BlockPos, BlockState> blocks = new HashMap<>();
    boolean precipitation = true;

    Grid set(final int x, final int y, final int z, final BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
        return this;
    }

    private int highest(final Heightmap.Types type, final int x, final int z) {
        for (int y = TOP - 1; y >= FLOOR; y--) {
            if (type.isOpaque().test(at(x, y, z))) {
                return y;
            }
        }
        return FLOOR - 1;
    }

    @Override
    public int surface(final int x, final int z) {
        return highest(Heightmap.Types.WORLD_SURFACE, x, z);
    }

    @Override
    public int blocking(final int x, final int z) {
        return highest(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    @Override
    public BlockState at(final int x, final int y, final int z) {
        return blocks.getOrDefault(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
    }

    @Override
    public boolean hasPrecipitation(final BlockPos pos) {
        return precipitation;
    }

    @Override
    public BlockEntity getBlockEntity(final BlockPos pos) {
        return null;
    }

    @Override
    public BlockState getBlockState(final BlockPos pos) {
        return at(pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public FluidState getFluidState(final BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public int getHeight() {
        return TOP - FLOOR;
    }

    @Override
    public int getMinBuildHeight() {
        return FLOOR;
    }
}
