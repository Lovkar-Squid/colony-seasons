package me.lovkar.seasons.winter;

import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.decor.StreetLights;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Which blocks are drawn snowed over, at which places (the winter look of 0.3.0). It reads the world and never changes
 * it. Only game classes both sides have are named here, so the test server can ask the same rules as the client.
 *
 * <p><b>Which blocks</b> is said by the block tags below, {@code data/colony_seasons/tags/block/winter_ground/}; a data
 * pack adds to them or takes from them. Tags reach a client after its models are made, so they are read here, while a
 * section is drawn, and never when the models are wrapped.</p>
 *
 * <p><b>Which places</b>: the column's turn has come ({@link SnowCoverage}), nothing covers the block from above
 * ({@link #openSky}), it rains or snows in the biome, and the block's own rule holds ({@link Kind}).</p>
 *
 * <p>The client asks from its drawing threads. The world is therefore read from the loaded chunks themselves (their
 * height maps and block palettes, which another thread may read at any time) and never through the small copy a renderer
 * hands out: that copy ends two blocks above and below the section in Sodium. Every look up, down or aside has a fixed
 * limit.</p>
 */
public final class SnowRules {

    /** Natural ground: grass, dirt, podzol, mycelium, moss, sand, gravel. */
    public static final TagKey<Block> NATURAL = tag("natural");
    /** Natural stone. Streets are laid of it too, see {@link Kind#STONE}. */
    public static final TagKey<Block> STONE = tag("stone");
    /** Leaves of trees. */
    public static final TagKey<Block> LEAVES = tag("leaves");
    /** Blocks that are always a roof. */
    public static final TagKey<Block> ROOFS = tag("roofs");
    /** Blocks that are a roof only over a room, see {@link #roof}. */
    public static final TagKey<Block> ROOFS_OVER_ROOMS = tag("roofs_over_rooms");
    /** What a street is recognised by: stone or gravel right beside one of these belongs to the street. */
    public static final TagKey<Block> PAVING = tag("paving");
    /** Never snowed over, whatever the other tags say, and neither is the ground right under it. */
    public static final TagKey<Block> BARE = tag("bare");
    /** Thin things that stand on the ground: the snow lies round their foot as if they were not there. */
    public static final TagKey<Block> SNOW_FALLS_PAST = tag("snow_falls_past");

    /** Blocks looked at above the ground for something that covers it (the height map answers for the rest). */
    public static final int LOOK_UP = 8;
    /** The solid blocks a roof may have under its stairs or slabs before the room begins. */
    public static final int ROOF_THICKNESS = 2;
    /** How far down the floor of the room is looked for; a deeper drop counts as a room. */
    public static final int ROOM_HEIGHT = 24;

    /** Which rule a block follows. */
    public enum Kind {
        /** Never snowed over. */
        NONE,
        /** Natural ground: no rule of its own. */
        GROUND,
        /** Natural stone: ground where it lies on more stone and no street is beside it, else a street or a floor. */
        STONE,
        /**
         * Natural ground MineColonies' colonists also walk on as a street (gravel, of its tag {@code pathblocks}):
         * ground where the same block lies under it and no other street block is beside it.
         */
        GROUND_OR_STREET,
        LEAVES,
        ROOF,
        /** Stairs and slabs: a roof only over a room. */
        ROOF_OVER_ROOM;

        /** Part of {@link WinterGroundMode#LIGHT}. */
        public boolean ground() {
            return this == GROUND || this == STONE || this == GROUND_OR_STREET;
        }

        /** Sloped faces are snowed over too; on ground and leaves only the level ones. */
        public boolean roof() {
            return this == ROOF || this == ROOF_OVER_ROOM;
        }
    }

    /** What the rules read of the world round one block. */
    public interface Surroundings {
        /** The y of the highest block of the column that is not air. */
        int surface(int x, int z);

        /** The y of the highest block of the column that stops a walker, or is water or lava. */
        int blocking(int x, int z);

        /** A block of the column the question is about, or of one of the eight columns round it. */
        BlockState at(int x, int y, int z);

        /** True when it rains or snows in the biome here. */
        boolean hasPrecipitation(BlockPos pos);
    }

    private SnowRules() {
    }

    private static TagKey<Block> tag(final String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(ColonySeasons.MODID, "winter_ground/" + name));
    }

    /** The rule this block follows, from the tags as they are now. */
    public static Kind kindOf(final BlockState state) {
        if (state.is(BARE)) {
            return Kind.NONE;
        }
        if (state.is(LEAVES)) {
            return Kind.LEAVES;
        }
        if (state.is(ROOFS)) {
            return Kind.ROOF;
        }
        if (state.is(ROOFS_OVER_ROOMS)) {
            return Kind.ROOF_OVER_ROOM;
        }
        if (state.is(NATURAL)) {
            return state.is(StreetLights.PATHS) ? Kind.GROUND_OR_STREET : Kind.GROUND;
        }
        return state.is(STONE) ? Kind.STONE : Kind.NONE;
    }

    /**
     * True when the block is drawn snowed over.
     *
     * @param kind  {@link #kindOf} of the state
     * @param share {@link SnowCoverage#share}
     * @param full  leaves and roofs too, not only the ground
     */
    public static boolean covered(final Kind kind, final BlockState state, final BlockPos pos, final double share,
                                  final boolean full, final Surroundings world) {
        if (kind == Kind.NONE || !full && !kind.ground()) {
            return false;
        }
        // The height map first: it ends the question for everything that is underground or indoors, which is nearly all.
        // And the block itself is looked up: a renderer may draw a block of another place (a blueprint's preview, a moving
        // contraption) with that place's own coordinates, and such a block is never snowed over.
        return openSky(pos, world)
                && SnowCoverage.covered(pos.getX(), pos.getZ(), share)
                && world.at(pos.getX(), pos.getY(), pos.getZ()) == state
                && state.getFluidState().isEmpty()
                && ownRule(kind, state, pos, world)
                && world.hasPrecipitation(pos);
    }

    private static boolean ownRule(final Kind kind, final BlockState state, final BlockPos pos, final Surroundings world) {
        return switch (kind) {
            case NONE -> false;
            case GROUND, LEAVES, ROOF -> true;
            case STONE -> world.at(pos.getX(), pos.getY() - 1, pos.getZ()).is(STONE) && !besideStreet(pos, world);
            case GROUND_OR_STREET -> world.at(pos.getX(), pos.getY() - 1, pos.getZ()).is(state.getBlock()) && !besideStreet(pos, world);
            case ROOF_OVER_ROOM -> roof(pos, world);
        };
    }

    /**
     * Nothing between the block and the sky that snow would lie on: no roof, glass or leaves, no overhang, no water, no
     * carpet or real snow on top. Plants and the thin things of {@link #SNOW_FALLS_PAST} do not count.
     */
    public static boolean openSky(final BlockPos pos, final Surroundings world) {
        final int surface = world.surface(pos.getX(), pos.getZ());
        if (surface <= pos.getY()) {
            return true;
        }
        if (world.blocking(pos.getX(), pos.getZ()) > pos.getY() + LOOK_UP) {
            return false;
        }
        for (int y = pos.getY() + 1; y <= Math.min(surface, pos.getY() + LOOK_UP); y++) {
            if (!fallsPast(world.at(pos.getX(), y, pos.getZ()))) {
                return false;
            }
        }
        return true;
    }

    /** Snow falls past this block to the ground. */
    public static boolean fallsPast(final BlockState state) {
        if (state.isAir()) {
            return true;
        }
        if (!state.getFluidState().isEmpty()) {
            return false;
        }
        return state.is(SNOW_FALLS_PAST) || !blocksMotion(state) && !state.is(BARE);
    }

    @SuppressWarnings("deprecation") // the game's own height map asks the same
    private static boolean blocksMotion(final BlockState state) {
        return state.blocksMotion();
    }

    /** A street block (paving that is not itself natural ground or stone) lies on one of the four sides. */
    private static boolean besideStreet(final BlockPos pos, final Surroundings world) {
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            final BlockState beside = world.at(pos.getX() + side.getStepX(), pos.getY(), pos.getZ() + side.getStepZ());
            if (beside.is(PAVING) && !beside.is(NATURAL) && !beside.is(STONE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stairs or a slab count as a roof when there is a room under them ({@link #overRoom}), or under stairs or a slab that
     * touch them (beside or at a corner, up to one block higher or lower): the part of a roof that rests on a wall has the
     * wall under it, not the room. So a street or steps on the ground, a bench, a low wall's cap and a bridge or a jetty
     * over water stay bare. What it cannot tell from a roof: a bridge over a dry drop, an open wooden deck and an outside
     * staircase with nothing under it turn white. A roof that lies on solid blocks all over stays bare.
     */
    private static boolean roof(final BlockPos pos, final Surroundings world) {
        if (overRoom(pos.getX(), pos.getY(), pos.getZ(), world)) {
            return true;
        }
        for (int x = pos.getX() - 1; x <= pos.getX() + 1; x++) {
            for (int z = pos.getZ() - 1; z <= pos.getZ() + 1; z++) {
                for (int y = pos.getY() - 1; y <= pos.getY() + 1; y++) {
                    if ((x != pos.getX() || z != pos.getZ()) && world.at(x, y, z).is(ROOFS_OVER_ROOMS) && overRoom(x, y, z, world)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Air begins at most {@link #ROOF_THICKNESS} blocks under this place, and it does not end in water. */
    private static boolean overRoom(final int x, final int top, final int z, final Surroundings world) {
        int y = top - 1;
        for (int solid = 0; !world.at(x, y, z).isAir(); solid++, y--) {
            if (solid == ROOF_THICKNESS) {
                return false;
            }
        }
        for (int depth = 1; depth < ROOM_HEIGHT; depth++) {
            final BlockState under = world.at(x, y - depth, z);
            if (!under.isAir()) {
                return under.getFluidState().isEmpty();
            }
        }
        return true;
    }

    /** The surroundings of a block in a loaded chunk. */
    public static final class InChunk implements Surroundings {
        private final Level level;
        private final LevelChunk chunk;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        public InChunk(final Level level, final LevelChunk chunk) {
            this.level = level;
            this.chunk = chunk;
        }

        @Override
        public int surface(final int x, final int z) {
            return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        }

        @Override
        public int blocking(final int x, final int z) {
            return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        }

        /** Over the chunk's edge the next chunk is asked; one that is not loaded (the edge of the view) counts as air. */
        @Override
        public BlockState at(final int x, final int y, final int z) {
            final int chunkX = SectionPos.blockToSectionCoord(x);
            final int chunkZ = SectionPos.blockToSectionCoord(z);
            final LevelChunk here = chunkX == chunk.getPos().x && chunkZ == chunk.getPos().z ? chunk
                    : level.getChunkSource().getChunk(chunkX, chunkZ, false);
            return here == null ? Blocks.AIR.defaultBlockState() : here.getBlockState(cursor.set(x, y, z));
        }

        @Override
        public boolean hasPrecipitation(final BlockPos pos) {
            return level.getBiome(pos).value().hasPrecipitation();
        }
    }
}
