package me.lovkar.seasons.csclient;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.decor.StreetLights;
import me.lovkar.seasons.winter.SnowRules;
import me.lovkar.seasons.winter.SnowRules.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * SN1, the rules of the snowed-over ground on a real server world: the block tags as a server loads them, the height maps
 * and palettes of real chunks, a real biome, the real Town Square and real MineColonies huts. The rules are the very class
 * the client asks ({@link SnowRules}); what the client draws with the answer is tools/snowmodels.sh's and the game's.
 */
final class SnowCheck {

    /** A plot far from spawn, two chunks wide: the little worlds stand on its chunk border too. */
    private static final int X = 640;
    private static final int Z = 640;
    private static final List<String> STYLES = List.of("Medieval Oak", "Nordic Spruce", "Colonial", "Fortress", "Caledonia");
    private static final List<String> HUTS = List.of("fundamentals/residence1", "fundamentals/residence4", "fundamentals/builder1", "fundamentals/townhall1",
            "craftsmanship/storage/warehouse1");

    /** The probe's own check line. */
    interface Report {
        void check(String what, boolean ok, String detail);
    }

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Logger log;
    private final Report report;
    /** The y of the flat world's grass. */
    private final int ground;

    SnowCheck(final MinecraftServer server, final Logger log, final Report report) {
        this.server = server;
        this.level = server.overworld();
        this.log = log;
        this.report = report;
        for (int x = X - 16; x <= X + 64; x += 16) {
            for (int z = Z - 16; z <= Z + 64; z += 16) {
                level.setChunkForced(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z), true);
                level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            }
        }
        ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, X, Z) - 1;
    }

    private static Block block(final String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(Blocks.AIR);
    }

    private void set(final int x, final int y, final int z, final Block block) {
        set(new BlockPos(X + x, ground + y, Z + z), block.defaultBlockState());
    }

    private void set(final BlockPos pos, final BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    }

    private boolean covered(final BlockPos pos, final double share, final boolean full) {
        final BlockState state = level.getBlockState(pos);
        final LevelChunk chunk = level.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return SnowRules.covered(SnowRules.kindOf(state), state, pos, share, full, new SnowRules.InChunk(level, chunk));
    }

    private boolean covered(final int x, final int y, final int z) {
        return covered(new BlockPos(X + x, ground + y, Z + z), 1.0, true);
    }

    private void want(final String what, final boolean got, final boolean want) {
        report.check("SN1: " + what, got == want, "covered " + got);
    }

    void run() throws Exception {
        tags();
        places();
        biome();
        for (int lv = 1; lv <= 5; lv++) {
            square(lv, Blocks.GRASS_BLOCK);
            square(lv, Blocks.STONE);
        }
        styles();
        time();
    }

    // ---------------------------------------------------------------- the tags as the server loaded them

    private void tags() {
        final Map<String, Kind> want = new LinkedHashMap<>();
        for (final String id : List.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium", "moss_block", "sand", "red_sand")) {
            want.put("minecraft:" + id, Kind.GROUND);
        }
        want.put("minecraft:gravel", Kind.GROUND_OR_STREET);
        for (final String id : List.of("stone", "granite", "diorite", "andesite", "deepslate", "tuff", "coal_ore")) {
            want.put("minecraft:" + id, Kind.STONE);
        }
        for (final String id : List.of("oak_leaves", "spruce_leaves", "birch_leaves", "cherry_leaves", "azalea_leaves")) {
            want.put("minecraft:" + id, Kind.LEAVES);
        }
        for (final String id : List.of("shingle", "shingle_flat", "shingle_flat_lower", "shingle_steep", "shingle_steep_lower", "shingle_slab")) {
            want.put("domum_ornamentum:" + id, Kind.ROOF);
        }
        for (final String id : List.of("minecraft:oak_stairs", "minecraft:stone_brick_slab", "domum_ornamentum:vanilla_stairs_compat", "domum_ornamentum:vanilla_slab_compat")) {
            want.put(id, Kind.ROOF_OVER_ROOM);
        }
        for (final String id : List.of("minecraft:dirt_path", "minecraft:farmland", "minecraft:wheat", "minecraft:snow", "minecraft:snow_block", "minecraft:ice", "minecraft:water",
                "minecraft:white_carpet", "minecraft:stone_bricks", "minecraft:cobblestone", "minecraft:polished_andesite", "minecraft:oak_planks", "minecraft:bricks",
                "domum_ornamentum:light_brick", "colony_seasons:ornament_leaves", "colony_seasons:tinsel_leaves")) {
            want.put(id, Kind.NONE);
        }
        final Map<String, String> wrong = new TreeMap<>();
        want.forEach((id, kind) -> {
            final Block block = block(id);
            final Kind got = SnowRules.kindOf(block.defaultBlockState());
            if (block == Blocks.AIR || got != kind) {
                wrong.put(id, (block == Blocks.AIR ? "no such block" : got) + ", wanted " + kind);
            }
        });
        report.check("SN1: " + want.size() + " blocks follow the rule the tags give them on a server", wrong.isEmpty(), String.valueOf(wrong));
        final List<String> ours = ColonySeasons.BLOCKS.getEntries().stream().filter(b -> SnowRules.kindOf(b.get().defaultBlockState()) != Kind.NONE)
                .map(b -> b.getId().getPath()).toList();
        report.check("SN1: no block of this mod is ever snowed over", ours.isEmpty(), String.valueOf(ours));
    }

    // ---------------------------------------------------------------- little places on real chunks

    private void places() {
        want("the flat world's grass", covered(0, 0, 0), true);
        want("the dirt under it", covered(0, -1, 0), false);
        want("the stone far under it", covered(0, -20, 0), false);
        report.check("SN1: the mode light has the ground", covered(new BlockPos(X, ground, Z), 1.0, false), "");
        report.check("SN1: nothing at share 0", !covered(new BlockPos(X, ground, Z), 0.0, true), "");

        set(2, 1, 0, Blocks.SHORT_GRASS);
        want("grass under short grass", covered(2, 0, 0), true);
        set(3, 1, 0, Blocks.OAK_FENCE);
        want("grass under a fence", covered(3, 0, 0), true);
        set(4, 1, 0, SeasonsBlocks.SNOWMAN.get());
        want("grass under our snowman", covered(4, 0, 0), true);
        set(5, 1, 0, Blocks.SNOW);
        want("grass under a real snow layer (it has its own look)", covered(5, 0, 0), false);
        set(6, 1, 0, Blocks.RED_CARPET);
        want("grass under a carpet", covered(6, 0, 0), false);
        set(7, 5, 0, Blocks.GLASS);
        want("grass under a glass roof", covered(7, 0, 0), false);
        set(8, 40, 0, Blocks.GLASS);
        want("grass under a glass roof 40 blocks up", covered(8, 0, 0), false);
        set(9, 6, 0, Blocks.OAK_LEAVES);
        want("grass under leaves", covered(9, 0, 0), false);
        want("the leaves", covered(9, 6, 0), true);
        set(9, 7, 0, Blocks.OAK_LEAVES);
        want("leaves under leaves", covered(9, 6, 0), false);
        set(9, 7, 0, Blocks.AIR);
        want("the leaves again once the upper ones are gone (the height map follows)", covered(9, 6, 0), true);
        set(10, 0, 0, Blocks.WATER);
        want("water", covered(10, 0, 0), false);
        want("the ground under water", covered(10, -1, 0), false);

        // the chunk border: the plot's chunk ends at 15
        set(15, 0, 4, Blocks.GRAVEL);
        set(15, -1, 4, Blocks.GRAVEL);
        want("deep gravel", covered(15, 0, 4), true);
        set(16, 0, 4, Blocks.DIRT_PATH);
        want("deep gravel beside a path in the next chunk", covered(15, 0, 4), false);
        set(2, 0, 4, Blocks.GRAVEL);
        want("a gravel street on dirt", covered(2, 0, 4), false);

        // a roof on a wall whose room is in the next chunk
        for (int y = 1; y <= 4; y++) {
            set(15, y, 8, Blocks.BRICKS);
        }
        set(15, 5, 8, Blocks.SPRUCE_STAIRS);
        want("stairs alone on a wall", covered(15, 5, 8), false);
        set(16, 6, 8, Blocks.SPRUCE_STAIRS);
        want("stairs on a wall, the roof going on in the next chunk", covered(15, 5, 8), true);
        want("the stairs over the room", covered(16, 6, 8), true);
        want("the floor of the room", covered(16, 0, 8), false);
        set(4, 1, 8, Blocks.SPRUCE_SLAB);
        want("a slab on the ground", covered(4, 1, 8), false);
    }

    private void biome() {
        final BlockPos a = new BlockPos(X + 32, ground, Z);
        want("grass in plains", covered(a, 1.0, true), true);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "fillbiome " + (a.getX() - 8) + " " + (ground - 8) + " " + (a.getZ() - 8)
                + " " + (a.getX() + 8) + " " + (ground + 8) + " " + (a.getZ() + 8) + " minecraft:desert");
        report.check("SN1: the biome is a desert now", level.getBiome(a).unwrapKey().map(k -> k.location().getPath().equals("desert")).orElse(false), "");
        want("the same grass in a desert", covered(a, 1.0, true), false);
    }

    // ---------------------------------------------------------------- the Town Square and MineColonies' huts

    /** The blueprint's blocks set at the plot, its bottom layer in the ground; substitution cells keep the ground. Returns what lies where. */
    private Map<BlockPos, BlockState> build(final Blueprint blueprint, final int sink, final Block terrain) {
        final BlockPos corner = new BlockPos(X, ground - sink, Z + 16);
        for (final BlockPos pos : BlockPos.betweenClosed(corner.offset(-2, -4, -2), corner.offset(44, 44, 44))) {
            final BlockState state = pos.getY() <= ground ? terrain.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (level.getBlockState(pos) != state) {
                set(pos.immutable(), state);
            }
        }
        final Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (final BlockInfo info : blueprint.getBlockInfoAsList()) {
            final BlockState state = info.getState();
            if (state != null && !state.isAir() && !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("structurize")) {
                final BlockPos at = corner.offset(info.getPos());
                set(at, state);
                out.put(at, state);
            }
        }
        return out;
    }

    private Blueprint load(final String pack, final String path) throws Exception {
        return StructurePacks.getBlueprintFuture(pack, path + ".blueprint", level.registryAccess()).get(60, TimeUnit.SECONDS);
    }

    /** No paving of the square turns white, on a meadow and on a rocky hill; the planters' grass does. */
    private void square(final int lv, final Block terrain) throws Exception {
        final String what = "the Town Square of level " + lv + " on " + BuiltInRegistries.BLOCK.getKey(terrain).getPath();
        final Blueprint blueprint = load("Colony Seasons", "square/townsquare" + lv);
        if (blueprint == null) {
            report.check("SN1: " + what, false, "the blueprint does not load");
            return;
        }
        final Map<BlockPos, BlockState> built = build(blueprint, 0, terrain);
        final Map<String, Integer> white = new TreeMap<>();
        int paving = 0;
        for (final BlockPos pos : built.keySet()) {
            final BlockState state = level.getBlockState(pos);
            paving += pos.getY() == ground ? 1 : 0;
            if (covered(pos, 1.0, true)) {
                white.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), 1, Integer::sum);
            }
        }
        final Map<String, Integer> all = new TreeMap<>(white);
        white.remove("grass_block"); // the raised beds
        // the bandstand's roof and the stalls' lids are stairs and slabs over air
        white.keySet().removeIf(id -> id.endsWith("_stairs") || id.endsWith("_slab"));
        report.check("SN1: " + what + ": none of its paving is snowed over", paving > 20 && white.isEmpty(), paving + " cells in the ground layer, snowed over: " + all);
        final long streets = built.keySet().stream().filter(p -> p.getY() == ground && covered(p, 1.0, true) && !level.getBlockState(p).is(Blocks.GRASS_BLOCK)).count();
        report.check("SN1: " + what + ": nothing in its ground layer is", streets == 0, streets + " cells");
    }

    /** Real huts of five styles: how much of their stairs, slabs and shingles under the open sky is taken for a roof. */
    private void styles() throws Exception {
        int huts = 0;
        int shingles = 0;
        int shinglesWhite = 0;
        int high = 0;
        int highWhite = 0;
        for (final String style : STYLES) {
            final Map<String, int[]> counts = new TreeMap<>();
            for (final String hut : HUTS) {
                final Blueprint blueprint = load(style, hut);
                if (blueprint == null) {
                    continue;
                }
                huts++;
                final int sink = blueprint.getPrimaryBlockOffset().getY() > 0 ? blueprint.getPrimaryBlockOffset().getY() - 1 : 0;
                for (final Map.Entry<BlockPos, BlockState> one : build(blueprint, sink, Blocks.GRASS_BLOCK).entrySet()) {
                    final BlockPos pos = one.getKey();
                    final BlockState state = level.getBlockState(pos);
                    final Kind kind = SnowRules.kindOf(state);
                    if (!kind.roof() || !state.getFluidState().isEmpty()
                            || !SnowRules.openSky(pos, new SnowRules.InChunk(level, level.getChunkAt(pos)))) {
                        continue;
                    }
                    final boolean white = covered(pos, 1.0, true);
                    if (kind == Kind.ROOF) {
                        shingles++;
                        shinglesWhite += white ? 1 : 0;
                    } else {
                        final boolean isHigh = pos.getY() > ground + 3;
                        final String key = (state.is(BlockTags.SLABS) ? "slabs" : "stairs") + (isHigh ? " above 3" : " low") + (state.is(StreetLights.PATHS) ? " (path blocks)" : "");
                        final int[] sum = counts.computeIfAbsent(key, k -> new int[2]);
                        sum[0]++;
                        sum[1] += white ? 1 : 0;
                        high += isHigh ? 1 : 0;
                        highWhite += isHigh && white ? 1 : 0;
                    }
                }
            }
            final StringBuilder line = new StringBuilder();
            counts.forEach((key, sum) -> line.append(", ").append(key).append(' ').append(sum[1]).append(" of ").append(sum[0]));
            log.info("[csclient] NOTE SN1 style {}: snowed over{}", style, line.isEmpty() ? " no stairs or slabs under the sky" : line.substring(1));
        }
        log.info("[csclient] NOTE SN1 {} huts: shingles {} of {}, stairs and slabs more than 3 above the ground {} of {}", huts, shinglesWhite, shingles, highWhite, high);
        report.check("SN1: the huts of at least four styles load", huts >= 16, String.valueOf(huts));
        report.check("SN1: every Domum Ornamentum shingle under the open sky of those huts is snowed over", shingles > 500 && shinglesWhite == shingles, shinglesWhite + " of " + shingles);
        report.check("SN1: so are at least nine in ten of their stairs and slabs more than 3 blocks up", high > 200 && highWhite * 10 >= high * 9, highWhite + " of " + high);
    }

    // ---------------------------------------------------------------- the cost

    /** What the decision costs a drawing thread: a whole section under the ground, and one with the surface. Printed, with a generous limit. */
    private void time() {
        final long[] best = {Long.MAX_VALUE, Long.MAX_VALUE};
        for (int round = 0; round < 60; round++) {
            for (int which = 0; which < 2; which++) {
                final int section = SectionPos.blockToSectionCoord(ground) - (which == 0 ? 2 : 0);
                final BlockPos low = new BlockPos(X - 16, SectionPos.sectionToBlockCoord(section), Z - 16);
                final long start = System.nanoTime();
                for (final BlockPos pos : BlockPos.betweenClosed(low, low.offset(15, 15, 15))) {
                    if (!level.getBlockState(pos).isAir()) {
                        covered(pos, 0.5, true);
                    }
                }
                best[which] = Math.min(best[which], System.nanoTime() - start);
            }
        }
        final String line = String.format(Locale.ROOT, "a section under the ground %.2f ms, one with the surface %.2f ms (the tags looked up every time)", best[0] / 1e6, best[1] / 1e6);
        log.info("[csclient] NOTE SN1 cost: {}", line);
        report.check("SN1: deciding for a whole section takes less than 5 ms", best[0] < 5_000_000 && best[1] < 5_000_000, line);
    }
}
