package me.lovkar.seasons.client;

import com.ldtteam.domumornamentum.block.decorative.ShingleSlabBlock;
import com.ldtteam.domumornamentum.client.model.data.MaterialTextureData;
import com.ldtteam.domumornamentum.client.model.properties.ModProperties;
import me.lovkar.seasons.winter.SnowRules;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The snowed-over look's models, quads in and quads out, without a window (chunk SN1): {@link SnowedModel} round the real
 * models of Minecraft and Domum Ornamentum (see {@link Headless}), drawn the way both chunk renderers do it (the model
 * data, then the layers, then the faces of every layer), and {@link SnowRules} on little worlds with the real tags.
 * Run by tools/snowmodels.sh. Prints one line per failure and "SnowModelsTest: OK", or exits 1.
 */
public final class SnowModelsTest {
    private static final BlockPos POS = new BlockPos(5, 64, -3);
    private static final SnowedModel.Decision BARE = (model, level, pos, state) -> SnowRules.Kind.NONE;
    private static final List<String> SHINGLES = List.of("shingle", "shingle_flat", "shingle_flat_lower", "shingle_steep", "shingle_steep_lower",
            "shingle_slab");
    private static int failures;
    private static int checks;

    private SnowModelsTest() {
    }

    private static void check(final String what, final boolean ok, final Object detail) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what + ": " + detail);
        }
    }

    private static void eq(final String what, final Object got, final Object want) {
        check(what, Objects.equals(got, want), "got " + got + ", wanted " + want);
    }

    /** One face as a renderer gets it: the layer, the side it is culled with (or null) and the face. */
    private record Drawn(RenderType layer, Direction side, BakedQuad quad) {
        boolean snow() {
            return picture().equals("minecraft:block/snow");
        }

        String picture() {
            return quad.getSprite().contents().name().toString();
        }

        boolean upward() {
            return SnowQuads.facesUp(quad, SnowQuads.SLOPE);
        }
    }

    /** Draws one block as SectionCompiler and Sodium's BlockRenderer do: one seed, started again before every call. */
    private static List<Drawn> draw(final BakedModel model, final BlockState state, final ModelData fromBlockEntity) {
        final ModelData data = model.getModelData(null, POS, state, fromBlockEntity);
        final long seed = state.getSeed(POS);
        final RandomSource random = RandomSource.create(seed);
        final List<Drawn> out = new ArrayList<>();
        for (final RenderType layer : model.getRenderTypes(state, random, data)) {
            for (int i = 0; i <= 6; i++) {
                final Direction side = i == 6 ? null : Direction.values()[i];
                random.setSeed(seed);
                for (final BakedQuad quad : model.getQuads(state, side, random, data, layer)) {
                    out.add(new Drawn(layer, side, quad));
                }
            }
        }
        return out;
    }

    private static SnowedModel wrap(final BlockState state, final SnowRules.Kind kind) {
        final BakedModel snowy = state.hasProperty(SnowyDirtBlock.SNOWY) ? Headless.model(state.setValue(SnowyDirtBlock.SNOWY, true)) : null;
        return new SnowedModel(Headless.model(state), snowy, Headless.sprite("minecraft:block/snow"), (model, level, pos, asked) -> kind);
    }

    private static float at(final BakedQuad quad, final int corner, final int part) {
        return Float.intBitsToFloat(quad.getVertices()[corner * IQuadTransformer.STRIDE + part]);
    }

    /** A snow face: the game's sprite, no tint, white, and the sprite lies over the block grid (u = x, v = z) when it is level. */
    private static void checkSnow(final String what, final Drawn drawn, final boolean level) {
        final BakedQuad quad = drawn.quad();
        final TextureAtlasSprite snow = Headless.sprite("minecraft:block/snow");
        check(what + ": no biome tint", quad.getTintIndex() == -1 && !quad.isTinted(), quad.getTintIndex());
        boolean inside = true;
        boolean grid = true;
        boolean white = true;
        for (int corner = 0; corner < 4; corner++) {
            final float u = at(quad, corner, IQuadTransformer.UV0);
            final float v = at(quad, corner, IQuadTransformer.UV0 + 1);
            inside &= u >= snow.getU0() && u <= snow.getU1() && v >= snow.getV0() && v <= snow.getV1();
            grid &= Math.abs((u - snow.getU0()) / (snow.getU1() - snow.getU0()) - at(quad, corner, 0)) < 0.01F
                    && Math.abs((v - snow.getV0()) / (snow.getV1() - snow.getV0()) - at(quad, corner, 2)) < 0.01F;
            white &= quad.getVertices()[corner * IQuadTransformer.STRIDE + IQuadTransformer.COLOR] == -1;
        }
        check(what + ": stays inside the snow sprite", inside, quad);
        check(what + ": white", white, quad);
        if (level) {
            check(what + ": the picture goes on from block to block (u = x, v = z)", grid, quad);
        }
    }

    // ---------------------------------------------------------------- ground

    private static List<String> pictures(final List<Drawn> faces, final Direction side) {
        return faces.stream().filter(d -> d.side() == side).map(Drawn::picture).toList();
    }

    private static void ground() {
        for (final Block block : List.of(Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.DIRT, Blocks.MOSS_BLOCK, Blocks.SAND, Blocks.GRAVEL,
                Blocks.STONE, Blocks.ANDESITE, Blocks.DEEPSLATE)) {
            final BlockState state = block.defaultBlockState();
            final String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
            final List<Drawn> before = draw(Headless.model(state), state, ModelData.EMPTY);
            final List<Drawn> after = draw(wrap(state, SnowRules.Kind.GROUND), state, ModelData.EMPTY);
            final List<Drawn> snow = after.stream().filter(Drawn::snow).toList();
            eq(name + ": one snow face", snow.size(), 1);
            check(name + ": it is the top, culled like the top", snow.size() == 1 && snow.getFirst().side() == Direction.UP
                    && snow.getFirst().quad().getDirection() == Direction.UP, snow);
            snow.forEach(one -> checkSnow(name, one, true));
            eq(name + ": in the block's own layer", snow.getFirst().layer(), before.getFirst().layer());
            eq(name + ": nothing of the old top is left", after.stream().filter(d -> d.side() == Direction.UP).count(), 1L);
            final boolean snowySides = state.hasProperty(SnowyDirtBlock.SNOWY);
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                eq(name + ": side " + side, pictures(after, side), snowySides ? List.of("minecraft:block/grass_block_snow") : pictures(before, side));
            }
            eq(name + ": the bottom", pictures(after, Direction.DOWN), pictures(before, Direction.DOWN));

            final List<Drawn> bare = draw(new SnowedModel(Headless.model(state), null, Headless.sprite("minecraft:block/snow"), BARE), state, ModelData.EMPTY);
            eq(name + ": an uncovered block hands out the very same faces", bare, before);
        }
    }

    // ---------------------------------------------------------------- the model data

    private static void modelData() {
        final ModelProperty<String> theirs = new ModelProperty<>();
        final ModelProperty<String> fromModel = new ModelProperty<>();
        final List<String> seen = new ArrayList<>();
        final BlockState state = Blocks.STONE.defaultBlockState();
        final BakedModel spy = new BakedModelWrapper<>(Headless.model(state)) {
            @Override
            public ModelData getModelData(final BlockAndTintGetter level, final BlockPos pos, final BlockState asked, final ModelData data) {
                return data.derive().with(fromModel, "made for " + data.get(theirs)).build();
            }

            @Override
            public List<BakedQuad> getQuads(final BlockState asked, final Direction side, final RandomSource rand, final ModelData data, final RenderType type) {
                seen.add(data.get(theirs) + " / " + data.get(fromModel));
                return super.getQuads(asked, side, rand, data, type);
            }
        };
        final ModelData given = ModelData.builder().with(theirs, "a block entity's").build();
        for (final SnowRules.Kind kind : List.of(SnowRules.Kind.GROUND, SnowRules.Kind.NONE)) {
            seen.clear();
            draw(new SnowedModel(spy, null, Headless.sprite("minecraft:block/snow"), (model, level, pos, asked) -> kind), state, given);
            check("model data: the wrapped model keeps the incoming data and its own (" + kind + ")",
                    !seen.isEmpty() && seen.stream().allMatch("a block entity's / made for a block entity's"::equals), seen);
        }
        check("model data: without a position (an item, a falling block) nothing is covered",
                wrap(state, SnowRules.Kind.GROUND).getQuads(state, Direction.UP, RandomSource.create(1), ModelData.EMPTY, RenderType.solid()).stream()
                        .noneMatch(quad -> quad.getSprite() == Headless.sprite("minecraft:block/snow")), "");
    }

    // ---------------------------------------------------------------- leaves, stairs, slabs

    private static void leaves() {
        for (final boolean fancy : new boolean[]{true, false}) {
            ItemBlockRenderTypes.setFancy(fancy);
            for (final Block block : List.of(Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.CHERRY_LEAVES)) {
                final BlockState state = block.defaultBlockState();
                final String name = BuiltInRegistries.BLOCK.getKey(block).getPath() + (fancy ? " (fancy)" : " (fast)");
                final List<Drawn> after = draw(wrap(state, SnowRules.Kind.LEAVES), state, ModelData.EMPTY);
                final List<Drawn> snow = after.stream().filter(Drawn::snow).toList();
                eq(name + ": one snow face", snow.size(), 1);
                eq(name + ": in the layer these leaves are drawn in", snow.getFirst().layer(), fancy ? RenderType.cutoutMipped() : RenderType.solid());
                eq(name + ": the other five faces stay", after.stream().filter(d -> !d.snow()).count(), 5L);
                checkSnow(name, snow.getFirst(), true);
            }
        }
        ItemBlockRenderTypes.setFancy(true);
    }

    /**
     * Over a raster of the block: wherever the model has an upward face, the highest one is snow now. Returns the first
     * point where it is not, or null. Its outer sixteenth is left out: some corner shingles show a pixel of their base board
     * there, which keeps its picture and lies under the next shingle's overhang.
     */
    private static String notSnowFromAbove(final List<Drawn> before, final List<Drawn> after) {
        for (int i = 1; i < 15; i++) {
            for (int j = 1; j < 15; j++) {
                final float x = (i + 0.53F) / 16;
                final float z = (j + 0.53F) / 16;
                final float was = highest(before, x, z, false);
                if (was > Float.NEGATIVE_INFINITY && Math.abs(was - highest(after, x, z, true)) > 0.002F) {
                    return x + ", " + z + ": the model's height is " + was + ", the snow's " + highest(after, x, z, true);
                }
            }
        }
        return null;
    }

    private static float highest(final List<Drawn> faces, final float x, final float z, final boolean snow) {
        float out = Float.NEGATIVE_INFINITY;
        for (final Drawn one : faces) {
            if (one.upward() && (!snow || one.snow())) {
                out = Math.max(out, SnowQuads.plane(one.quad()).heightAt(x, z));
            }
        }
        return out;
    }

    private static void stairsAndSlabs() {
        for (final BlockState state : Blocks.SPRUCE_STAIRS.getStateDefinition().getPossibleStates()) {
            if (state.getValue(BlockStateProperties.WATERLOGGED)) {
                continue;
            }
            final List<Drawn> before = draw(Headless.model(state), state, ModelData.EMPTY);
            final List<Drawn> after = draw(wrap(state, SnowRules.Kind.ROOF_OVER_ROOM), state, ModelData.EMPTY);
            final List<Drawn> snow = after.stream().filter(Drawn::snow).toList();
            final String name = state.toString();
            eq(name + ": as many faces as before", after.size(), before.size());
            final String hole = notSnowFromAbove(before, after);
            check(name + ": seen from above, all of it is snow", hole == null, hole);
            snow.forEach(one -> checkSnow(name, one, true));
            eq(name + ": every other face is the model's own", after.stream().filter(d -> !d.snow()).toList(), before.stream().filter(d -> !d.upward()).toList());
        }
        for (final SlabType type : SlabType.values()) {
            final BlockState state = Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, type);
            final List<Drawn> snow = draw(wrap(state, SnowRules.Kind.ROOF_OVER_ROOM), state, ModelData.EMPTY).stream().filter(Drawn::snow).toList();
            eq(state + ": one snow face", snow.size(), 1);
            check(state + ": at the slab's own height", Math.abs(at(snow.getFirst().quad(), 0, 1) - (type == SlabType.BOTTOM ? 0.5F : 1.0F)) < 0.001F, "");
            checkSnow(state.toString(), snow.getFirst(), true);
        }
    }

    // ---------------------------------------------------------------- Domum Ornamentum's shingles

    static ModelData shingles(final Block roof, final Block support) {
        final Map<ResourceLocation, Block> materials = new HashMap<>();
        materials.put(ResourceLocation.withDefaultNamespace("block/clay"), roof);
        materials.put(ResourceLocation.withDefaultNamespace("block/oak_planks"), support);
        return ModelData.builder().with(ModProperties.MATERIAL_TEXTURE_PROPERTY, new MaterialTextureData(materials)).build();
    }

    /** The same for the state's own kind: a shingle slab calls its two materials by other names. */
    private static ModelData shingles(final BlockState state, final Block roof, final Block support) {
        if (!(state.getBlock() instanceof ShingleSlabBlock slab)) {
            return shingles(roof, support);
        }
        final Map<ResourceLocation, Block> materials = new HashMap<>();
        materials.put(slab.getComponents().get(0).getId(), roof);
        materials.put(slab.getComponents().get(1).getId(), support);
        return ModelData.builder().with(ModProperties.MATERIAL_TEXTURE_PROPERTY, new MaterialTextureData(materials)).build();
    }

    static Block shingle(final String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("domum_ornamentum", name));
    }

    private static void domum() {
        // The materials' own models are wrapped as well in the game, and a shingle asks them for their faces. Those wrappers
        // would cover anything they are asked about: a shingle must never get snow out of its material.
        final List<Block> materials = List.of(Blocks.SPRUCE_PLANKS, Blocks.BRICKS, Blocks.OAK_LEAVES, Blocks.STONE_BRICKS);
        final Map<BlockState, BakedModel> plain = new HashMap<>();
        for (final Block material : materials) {
            plain.put(s(material), Headless.model(s(material)));
            Headless.SHAPER.put(s(material), wrap(s(material), SnowRules.Kind.GROUND));
        }
        int states = 0;
        long hidden = 0;
        for (final String name : SHINGLES) {
            for (final BlockState state : shingle(name).getStateDefinition().getPossibleStates()) {
                if (state.getValue(BlockStateProperties.WATERLOGGED)) {
                    continue;
                }
                states++;
                final ModelData data = shingles(state, Blocks.BRICKS, Blocks.SPRUCE_PLANKS);
                final List<Drawn> before = draw(Headless.model(state), state, data);
                final List<Drawn> after = draw(wrap(state, SnowRules.Kind.ROOF), state, data);
                final List<Drawn> snow = after.stream().filter(Drawn::snow).toList();
                final String what = state.toString();
                eq(what + ": the shingle itself draws its two materials here", before.stream().map(Drawn::picture).distinct().sorted().toList(),
                        List.of("minecraft:block/bricks", "minecraft:block/spruce_planks"));
                check(what + ": snow lies on it", !snow.isEmpty(), "");
                eq(what + ": as many faces as before", after.size(), before.size());
                snow.forEach(one -> checkSnow(what, one, false));
                check(what + ": every other face is the shingle's own, with its material", before.containsAll(after.stream().filter(d -> !d.snow()).toList()), "");
                final String hole = notSnowFromAbove(before, after);
                check(what + ": seen from above, all of it is snow", hole == null, hole);
                hidden += after.stream().filter(d -> !d.snow() && d.upward()).count();

                // leaves as the roof material: a second layer. The snow is in the solid one, each face once.
                final List<Drawn> two = draw(wrap(state, SnowRules.Kind.ROOF), state, shingles(state, Blocks.OAK_LEAVES, Blocks.SPRUCE_PLANKS));
                final List<Drawn> twoSnow = two.stream().filter(Drawn::snow).toList();
                check(what + ", leaf shingles: the model has two layers", two.stream().map(Drawn::layer).distinct().count() == 2, "");
                check(what + ", leaf shingles: the snow is in the solid layer", twoSnow.stream().allMatch(d -> d.layer() == RenderType.solid()), "");
                eq(what + ", leaf shingles: the same snow as on the one-layer shingle", twoSnow.size(), snow.size());
                checkOnce(what + ", leaf shingles", twoSnow);
            }
        }
        eq("domum: every state was looked at", states, (SHINGLES.size() - 1) * 4 * 2 * 5 + 4 * 6);
        check("domum: boards and beams under the shingles keep their own picture (seen from inside)", hidden > 0, hidden);
        twoLayerMaterial();
        Headless.SHAPER.putAll(plain);
    }

    /** A material that is drawn in two layers: the shingle hands out its faces twice, the snow must be there once. */
    private static void twoLayerMaterial() {
        final BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState();
        final BakedModel plain = Headless.model(bricks);
        Headless.SHAPER.put(bricks, new BakedModelWrapper<>(plain) {
            @Override
            public ChunkRenderTypeSet getRenderTypes(final BlockState asked, final RandomSource rand, final ModelData data) {
                return ChunkRenderTypeSet.of(RenderType.solid(), RenderType.cutout());
            }
        });
        final BlockState state = shingle("shingle").defaultBlockState();
        final ModelData data = shingles(Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS);
        final List<Drawn> before = draw(Headless.model(state), state, data);
        final long all = before.stream().filter(d -> d.picture().equals("minecraft:block/stone_bricks")).count();
        final long cutout = before.stream().filter(d -> d.picture().equals("minecraft:block/stone_bricks") && d.layer() == RenderType.cutout()).count();
        check("two-layer material: the shingle hands out its faces for both layers", cutout > 0 && all == 2 * cutout, cutout + " of " + all);
        final List<Drawn> after = draw(wrap(state, SnowRules.Kind.ROOF), state, data);
        final List<Drawn> snow = after.stream().filter(Drawn::snow).toList();
        checkOnce("two-layer material", snow);
        check("two-layer material: no snow outside the solid layer", snow.stream().allMatch(d -> d.layer() == RenderType.solid()), "");
        check("two-layer material: no shingle face is left in the other layer where the snow is", after.stream()
                .filter(d -> d.layer() == RenderType.cutout()).noneMatch(d -> snow.stream().anyMatch(s -> SnowQuads.samePlace(s.quad(), d.quad()))), "");
        Headless.SHAPER.put(bricks, plain);
    }

    private static void checkOnce(final String what, final List<Drawn> snow) {
        boolean once = !snow.isEmpty();
        for (int i = 0; i < snow.size(); i++) {
            for (int j = i + 1; j < snow.size(); j++) {
                once &= !SnowQuads.samePlace(snow.get(i).quad(), snow.get(j).quad());
            }
        }
        check(what + ": every snow face is there once", once, snow.size() + " faces");
    }

    // ---------------------------------------------------------------- the wrapping, through the real event

    private static void wrapping() throws NoSuchMethodException {
        final Map<ModelResourceLocation, BakedModel> models = new HashMap<>();
        final Map<ModelResourceLocation, BakedModel> before = new HashMap<>();
        final List<Block> wrapped = List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.OAK_LEAVES, Blocks.SPRUCE_STAIRS, Blocks.CLAY, shingle("shingle_steep"));
        final Block cable = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("othermod:cable"));
        final BakedModel stone = Headless.model(s(Blocks.STONE));
        for (final Block block : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.OAK_LEAVES, Blocks.SPRUCE_STAIRS, Blocks.CLAY, shingle("shingle_steep"), Blocks.CHEST, cable)) {
            for (final BlockState state : block.getStateDefinition().getPossibleStates()) {
                models.put(BlockModelShaper.stateToModelLocation(state), block == Blocks.CHEST || block == cable ? stone : Headless.model(state));
            }
        }
        final ModelResourceLocation item = ModelResourceLocation.inventory(ResourceLocation.withDefaultNamespace("dirt"));
        models.put(item, Headless.model(s(Blocks.DIRT)));
        before.putAll(models);
        final IEventBus bus = BusBuilder.builder().build();
        WinterGround.init(bus);
        bus.post(new ModelEvent.ModifyBakingResult(models, material -> Headless.sprite(material.texture().toString()), null));
        eq("wrapping: no model is added or lost", models.keySet(), before.keySet());
        for (final Block block : wrapped) {
            boolean all = true;
            for (final BlockState state : block.getStateDefinition().getPossibleStates()) {
                all &= models.get(BlockModelShaper.stateToModelLocation(state)) instanceof SnowedModel;
            }
            check("wrapping: every state of " + block + " is wrapped (a tag may name it)", all, "");
        }
        for (final Block block : List.of(Blocks.CHEST, cable)) {
            check("wrapping: " + block + " keeps its own model (drawn by its block entity, or another mod's)",
                    models.get(BlockModelShaper.stateToModelLocation(s(block))) == stone, "");
        }
        check("wrapping: an item's model is left alone", models.get(item) == before.get(item), "");
        final ModelResourceLocation grass = BlockModelShaper.stateToModelLocation(s(Blocks.GRASS_BLOCK));
        othersModels(bus);
        eq("wrapping: with no season known, the grass block is drawn as ever", draw(models.get(grass), s(Blocks.GRASS_BLOCK), ModelData.EMPTY),
                draw(before.get(grass), s(Blocks.GRASS_BLOCK), ModelData.EMPTY));
    }

    /** A model that draws itself through Fabric's rendering API says so with this method, which that API adds to the game's models. */
    private static final class DrawsItself extends BakedModelWrapper<BakedModel> {
        private DrawsItself(final BakedModel original) {
            super(original);
        }

        public boolean isVanillaAdapter() {
            return false;
        }
    }

    /** Models that must stay the outermost ones: a renderer or their own mod looks for them there, all year round. */
    private static void othersModels(final IEventBus bus) throws NoSuchMethodException {
        check("wrapping: this game's models have the question of Fabric's rendering API", BakedModel.class.getMethod("isVanillaAdapter").isDefault(), "");
        final Block rock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("othermod:rock"));
        final BakedModel stone = Headless.model(s(Blocks.STONE));
        final BakedModel theirs = new BakedModelWrapper<>(stone) {
        };
        final BakedModel frosted = new DrawsItself(stone);
        // who draws the block; is it wrapped
        final Map<Block, Map<BakedModel, Boolean>> cases = Map.of(
                rock, Map.of(stone, true, theirs, false, frosted, false),
                Blocks.GLASS, Map.of(stone, true, theirs, true, frosted, false));
        cases.forEach((block, all) -> all.forEach((model, wanted) -> {
            final ModelResourceLocation location = BlockModelShaper.stateToModelLocation(s(block));
            final Map<ModelResourceLocation, BakedModel> models = new HashMap<>(Map.of(location, model));
            bus.post(new ModelEvent.ModifyBakingResult(models, material -> Headless.sprite(material.texture().toString()), null));
            final String what = "wrapping: " + block + " with " + (model == stone ? "the game's model class" : model == theirs ? "another mod's model class" : "a model that draws itself");
            check(what + (wanted ? " is wrapped" : " keeps its own model"), wanted ? models.get(location) instanceof SnowedModel : models.get(location) == model, models.get(location));
        }));
    }

    // ---------------------------------------------------------------- the tags are read when a block is drawn

    private static void tagsRead() {
        final BlockState clay = Blocks.CLAY.defaultBlockState();
        final SnowedModel model = wrap(clay, SnowRules.Kind.NONE);
        eq("tags: clay is in none", model.kind(clay, 0), SnowRules.Kind.NONE);
        Headless.addToTag("colony_seasons:winter_ground/natural", Blocks.CLAY);
        eq("tags: an answer is kept while the tags stand", model.kind(clay, 0), SnowRules.Kind.NONE);
        eq("tags: a pack's addition counts as soon as new tags have come", model.kind(clay, 1), SnowRules.Kind.GROUND);
        eq("tags: and is kept", model.kind(clay, 1), SnowRules.Kind.GROUND);
    }

    // ---------------------------------------------------------------- the rules, on little worlds

    private static BlockState s(final Block block) {
        return block.defaultBlockState();
    }

    /** Asks the rules for the block at (0, 0, 0). */
    private static boolean covered(final Grid world) {
        final BlockState state = world.at(0, 0, 0);
        return SnowRules.covered(SnowRules.kindOf(state), state, BlockPos.ZERO, 1.0, true, world);
    }

    /** A column of {@code under} with {@code block} on top at (0, 0, 0), grass on its four sides. */
    private static Grid on(final Block block, final Block under) {
        final Grid world = new Grid().set(0, 0, 0, s(block));
        for (int y = -1; y >= Grid.FLOOR; y--) {
            world.set(0, y, 0, s(under));
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            world.set(side.getStepX(), 0, side.getStepZ(), s(Blocks.GRASS_BLOCK));
        }
        return world;
    }

    private static void rules() {
        final Block dirt = Blocks.DIRT;
        final Block grass = Blocks.GRASS_BLOCK;
        for (final Block block : List.of(grass, dirt, Blocks.PODZOL, Blocks.COARSE_DIRT, Blocks.MYCELIUM, Blocks.MOSS_BLOCK, Blocks.SAND,
                Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES)) {
            check("rules: " + block + " under the sky is covered", covered(on(block, dirt)), "");
        }
        for (final Block block : List.of(Blocks.DIRT_PATH, Blocks.FARMLAND, Blocks.WHEAT, Blocks.WATER, Blocks.ICE, Blocks.SNOW_BLOCK, Blocks.SNOW,
                Blocks.WHITE_CARPET, Blocks.STONE_BRICKS, Blocks.COBBLESTONE, Blocks.OAK_PLANKS, Blocks.BRICKS, Blocks.POLISHED_ANDESITE)) {
            check("rules: " + block + " stays as it is", !covered(on(block, dirt)), "");
        }
        for (final Block plant : List.of(Blocks.SHORT_GRASS, Blocks.FERN, Blocks.POPPY, Blocks.PINK_PETALS, Blocks.OAK_SAPLING, Blocks.BROWN_MUSHROOM, Blocks.TORCH,
                Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE_GATE)) {
            check("rules: ground under " + plant + " is covered", covered(on(grass, dirt).set(0, 1, 0, s(plant))), "");
        }
        for (final Block cover : List.of(Blocks.GLASS, Blocks.OAK_LEAVES, Blocks.OAK_PLANKS, Blocks.WATER, Blocks.SNOW, Blocks.RED_CARPET, Blocks.OAK_SLAB, Blocks.RAIL,
                Blocks.OAK_TRAPDOOR)) {
            check("rules: ground right under " + cover + " stays bare", !covered(on(grass, dirt).set(0, 1, 0, s(cover))), "");
        }
        for (final int height : new int[]{3, SnowRules.LOOK_UP, SnowRules.LOOK_UP + 1, 30}) {
            for (final Block roof : List.of(Blocks.GLASS, Blocks.OAK_LEAVES, Blocks.OAK_PLANKS)) {
                check("rules: ground " + height + " blocks under " + roof + " stays bare", !covered(on(grass, dirt).set(0, height, 0, s(roof))), "");
            }
        }
        check("rules: a lamp post (fence, fence, lantern) does not keep the snow off its foot", covered(on(grass, dirt)
                .set(0, 1, 0, s(Blocks.OAK_FENCE)).set(0, 2, 0, s(Blocks.OAK_FENCE)).set(0, 3, 0, s(Blocks.LANTERN))), "");
        check("rules: a carpet as an awning keeps it off", !covered(on(grass, dirt).set(0, 4, 0, s(Blocks.RED_CARPET))), "");
        streets();
        roofs();

        final Grid dry = on(grass, dirt);
        dry.precipitation = false;
        check("rules: a biome without rain or snow stays bare", !covered(dry), "");
        final Grid world = on(grass, dirt);
        check("rules: light has the ground", SnowRules.covered(SnowRules.Kind.GROUND, s(grass), BlockPos.ZERO, 1.0, false, world), "");
        check("rules: light has no leaves", !SnowRules.covered(SnowRules.Kind.LEAVES, s(Blocks.OAK_LEAVES), BlockPos.ZERO, 1.0, false, on(Blocks.OAK_LEAVES, dirt)), "");
        check("rules: light has no roofs", !SnowRules.covered(SnowRules.Kind.ROOF, s(grass), BlockPos.ZERO, 1.0, false, world), "");
        check("rules: nothing at share 0", !SnowRules.covered(SnowRules.Kind.GROUND, s(grass), BlockPos.ZERO, 0.0, true, world), "");
        check("rules: a block drawn with another place's coordinates (a blueprint's preview) stays as it is",
                !SnowRules.covered(SnowRules.Kind.ROOF, s(Blocks.SPRUCE_STAIRS), BlockPos.ZERO, 1.0, true, world), "");
    }

    /** Streets, and gravel and stone that nobody laid. */
    private static void streets() {
        final Block dirt = Blocks.DIRT;
        check("rules: a gravel street (one block on dirt) stays bare", !covered(on(Blocks.GRAVEL, dirt)), "");
        check("rules: gravel lying deep is ground", covered(on(Blocks.GRAVEL, Blocks.GRAVEL)), "");
        check("rules: deep gravel beside a dirt path belongs to the street", !covered(on(Blocks.GRAVEL, Blocks.GRAVEL).set(1, 0, 0, s(Blocks.DIRT_PATH))), "");
        check("rules: stone on stone is ground", covered(on(Blocks.STONE, Blocks.STONE)), "");
        check("rules: andesite on granite is ground", covered(on(Blocks.ANDESITE, Blocks.GRANITE)), "");
        check("rules: andesite laid on dirt is a street", !covered(on(Blocks.ANDESITE, dirt)), "");
        check("rules: andesite on stone beside stone bricks is paving (the Town Square on a hill)",
                !covered(on(Blocks.ANDESITE, Blocks.STONE).set(0, 0, 1, s(Blocks.STONE_BRICKS))), "");
        check("rules: grass beside a street is ground",
                covered(on(Blocks.GRASS_BLOCK, dirt).set(1, 0, 0, s(Blocks.DIRT_PATH)).set(0, 0, 1, s(Blocks.COBBLESTONE))), "");
    }

    private static void roofs() {
        for (final Block block : List.of(Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.STONE_BRICK_STAIRS)) {
            final BlockState planks = s(Blocks.OAK_PLANKS);
            check("rules: " + block + " on the ground is no roof", !covered(on(block, Blocks.DIRT)), "");
            final Grid room = on(block, Blocks.AIR).set(0, -5, 0, planks);
            check("rules: " + block + " over a room is a roof", covered(room), "");
            check("rules: " + block + " on two blocks over a room is a roof", covered(room.set(0, -1, 0, planks).set(0, -2, 0, planks)), "");
            check("rules: " + block + " on three blocks over a room is not", !covered(room.set(0, -3, 0, planks)), "");
            // the part of a roof that rests on a wall: the roof goes on beside it, a step higher or lower, over the room
            for (final int[] next : new int[][]{{1, 1, 0}, {-1, -1, 0}, {0, 0, 1}, {1, 1, 1}, {-1, 0, -1}}) {
                final Grid wall = on(block, Blocks.BRICKS).set(next[0], next[1], next[2], s(block)).set(next[0], -6, next[2], planks);
                check("rules: " + block + " on a wall, the roof going on at " + next[0] + ", " + next[1] + ", " + next[2], covered(wall), "");
                check("rules: " + block + " on a wall with the same block on the ground beside it is no roof",
                        !covered(wall.set(next[0], next[1] - 1, next[2], planks).set(next[0], next[1] - 2, next[2], planks).set(next[0], next[1] - 3, next[2], planks)), "");
            }
            check("rules: " + block + " over water (a bridge, a jetty) is no roof", !covered(on(block, Blocks.AIR).set(0, -4, 0, s(Blocks.WATER))), "");
            check("rules: " + block + " under another roof stays bare", !covered(on(block, Blocks.AIR).set(0, -5, 0, planks).set(0, 6, 0, planks)), "");
        }
        for (final String name : SHINGLES) {
            check("rules: " + name + " is always a roof", covered(on(shingle(name), Blocks.OAK_PLANKS)), "");
        }
    }

    public static void main(final String[] args) throws Exception {
        Headless.boot();
        ground();
        modelData();
        leaves();
        stairsAndSlabs();
        domum();
        rules();
        wrapping();
        tagsRead();
        System.out.println(failures == 0 ? "SnowModelsTest: OK (" + checks + " checks)" : "SnowModelsTest: " + failures + " of " + checks + " FAILED");
        // the registries' threads would keep a plain JVM alive
        System.exit(failures == 0 ? 0 : 1);
    }
}
