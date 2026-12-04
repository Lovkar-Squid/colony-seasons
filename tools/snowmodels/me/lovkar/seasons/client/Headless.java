package me.lovkar.seasons.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ldtteam.domumornamentum.block.decorative.ShingleBlock;
import com.ldtteam.domumornamentum.block.decorative.ShingleSlabBlock;
import com.ldtteam.domumornamentum.client.model.baked.MateriallyTexturedBakedModel;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockElementRotation;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.WeightedBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The game's client models without a game (test code of chunk SN1): boots the registries in a plain JVM, reads the real
 * block states and models of Minecraft, Domum Ornamentum and this mod from the class path, bakes them with the game's own
 * {@link FaceBakery} and builds the game's own {@link SimpleBakedModel}, {@link MultiPartBakedModel},
 * {@link WeightedBakedModel} and Domum Ornamentum's own {@link MateriallyTexturedBakedModel}. Only the sprites are
 * stand-ins (a real one needs a window): the true name and size and a place of their own in a made-up atlas.
 */
final class Headless {

    private static final int ATLAS = 4096;
    private static final sun.misc.Unsafe UNSAFE = unsafe();
    private static final Map<ResourceLocation, TextureAtlasSprite> SPRITES = new HashMap<>();
    private static final Map<TextureAtlasSprite, BufferedImage> IMAGES = new IdentityHashMap<>();
    private static final Map<String, BakedModel> STATES = new HashMap<>();
    private static final Map<TagKey<Block>, List<Holder<Block>>> TAGS = new HashMap<>();
    /** What the game's BlockModelShaper answers (Domum Ornamentum asks it for its materials). */
    static final Map<BlockState, BakedModel> SHAPER = new IdentityHashMap<>();

    private Headless() {
    }

    /** A sprite of the made-up atlas. */
    private static final class Sprite extends TextureAtlasSprite {
        private Sprite(final SpriteContents contents, final int x, final int y) {
            super(ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png"), contents, ATLAS, ATLAS, x, y);
        }
    }

    // ---------------------------------------------------------------- the registries, the tags, the game object

    /** Boots Minecraft's blocks, adds Domum Ornamentum's shingles and binds every block tag this chunk reads. */
    static void boot() throws Exception {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final MappedRegistry<Block> blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        blocks.unfreeze();
        for (final String name : List.of("shingle", "shingle_flat", "shingle_flat_lower", "shingle_steep", "shingle_steep_lower")) {
            final Block block = Registry.register(blocks, ResourceLocation.fromNamespaceAndPath("domum_ornamentum", name), new ShingleBlock());
            block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        }
        Registry.register(blocks, ResourceLocation.fromNamespaceAndPath("domum_ornamentum", "shingle_slab"), new ShingleSlabBlock())
                .getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        // another mod's block with a block entity: its model must be left alone
        Registry.register(blocks, ResourceLocation.parse("othermod:cable"), new ShingleBlock());
        // and one without: it depends on whose model class it has
        Registry.register(blocks, ResourceLocation.parse("othermod:rock"), new Block(BlockBehaviour.Properties.of()));
        blocks.freeze();
        bindTags(blocks);

        final Minecraft game = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        final BlockRenderDispatcher dispatcher = (BlockRenderDispatcher) UNSAFE.allocateInstance(BlockRenderDispatcher.class);
        final BlockModelShaper shaper = new BlockModelShaper(null);
        shaper.replaceCache(SHAPER);
        set(BlockRenderDispatcher.class, dispatcher, "blockModelShaper", shaper);
        set(Minecraft.class, game, "blockRenderer", dispatcher);
        set(Minecraft.class, game, "itemColors", new ItemColors());
        final Field instance = Minecraft.class.getDeclaredField("instance");
        UNSAFE.putObject(UNSAFE.staticFieldBase(instance), UNSAFE.staticFieldOffset(instance), game);
    }

    private static void bindTags(final MappedRegistry<Block> blocks) throws IOException {
        final Map<String, Set<Block>> known = new HashMap<>();
        final Map<TagKey<Block>, List<Holder<Block>>> bound = new HashMap<>();
        for (final String tag : List.of("colony_seasons:winter_ground/natural", "colony_seasons:winter_ground/stone", "colony_seasons:winter_ground/leaves",
                "colony_seasons:winter_ground/roofs", "colony_seasons:winter_ground/roofs_over_rooms", "colony_seasons:winter_ground/paving",
                "colony_seasons:winter_ground/bare", "colony_seasons:winter_ground/snow_falls_past", "minecolonies:pathblocks")) {
            final List<Holder<Block>> holders = new ArrayList<>();
            for (final Block block : tag(tag, known)) {
                holders.add(blocks.wrapAsHolder(block));
            }
            bound.put(TagKey.create(Registries.BLOCK, ResourceLocation.parse(tag)), holders);
        }
        blocks.bindTags(bound);
        TAGS.putAll(bound);
    }

    /** What a data pack does: one more block in a tag, and the tags bound anew. */
    static void addToTag(final String tag, final Block block) {
        TAGS.get(TagKey.create(Registries.BLOCK, ResourceLocation.parse(tag))).add(BuiltInRegistries.BLOCK.wrapAsHolder(block));
        BuiltInRegistries.BLOCK.bindTags(TAGS);
    }

    private static Set<Block> tag(final String name, final Map<String, Set<Block>> known) throws IOException {
        final Set<Block> done = known.get(name);
        if (done != null) {
            return done;
        }
        final Set<Block> out = new LinkedHashSet<>();
        known.put(name, out);
        final ResourceLocation id = ResourceLocation.parse(name);
        final var files = Headless.class.getClassLoader().getResources("data/" + id.getNamespace() + "/tags/block/" + id.getPath() + ".json");
        while (files.hasMoreElements()) {
            try (InputStream in = files.nextElement().openStream()) {
                for (final JsonElement value : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("values")) {
                    final String entry = value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
                    if (entry.startsWith("#")) {
                        out.addAll(tag(entry.substring(1), known));
                    } else {
                        BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(entry)).ifPresent(out::add);
                    }
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- sprites

    static TextureAtlasSprite sprite(final String name) {
        return SPRITES.computeIfAbsent(ResourceLocation.parse(name), id -> {
            try (InputStream in = Headless.class.getResourceAsStream("/assets/" + id.getNamespace() + "/textures/" + id.getPath() + ".png")) {
                if (in == null) {
                    throw new IllegalStateException("no texture " + id);
                }
                final BufferedImage image = ImageIO.read(in);
                final SpriteContents contents = (SpriteContents) UNSAFE.allocateInstance(SpriteContents.class);
                set(SpriteContents.class, contents, "name", id);
                UNSAFE.putInt(contents, UNSAFE.objectFieldOffset(SpriteContents.class.getDeclaredField("width")), 16);
                UNSAFE.putInt(contents, UNSAFE.objectFieldOffset(SpriteContents.class.getDeclaredField("height")), 16);
                final int place = SPRITES.size();
                final TextureAtlasSprite sprite = new Sprite(contents, 16 * (place % 256), 16 * (place / 256));
                IMAGES.put(sprite, image);
                return sprite;
            } catch (final Exception failed) {
                throw new IllegalStateException("sprite " + id, failed);
            }
        });
    }

    static BufferedImage image(final TextureAtlasSprite sprite) {
        return IMAGES.get(sprite);
    }

    // ---------------------------------------------------------------- block states and models

    /** The game's model of a state, from the real block state file. */
    static BakedModel model(final BlockState state) {
        return SHAPER.computeIfAbsent(state, wanted -> {
            final ResourceLocation id = BuiltInRegistries.BLOCK.getKey(wanted.getBlock());
            return STATES.computeIfAbsent(wanted.toString(), key -> readState(json("blockstates", id), wanted));
        });
    }

    private static BakedModel readState(final JsonObject file, final BlockState state) {
        if (file.has("variants")) {
            for (final Map.Entry<String, JsonElement> variant : file.getAsJsonObject("variants").entrySet()) {
                if (matches(variant.getKey(), state)) {
                    return bake(variant.getValue());
                }
            }
            throw new IllegalStateException("no variant for " + state);
        }
        final MultiPartBakedModel.Builder parts = new MultiPartBakedModel.Builder();
        for (final JsonElement part : file.getAsJsonArray("multipart")) {
            final JsonObject one = part.getAsJsonObject();
            final Predicate<BlockState> when = one.has("when") ? condition(one.getAsJsonObject("when")) : any -> true;
            parts.add(when, bake(one.get("apply")));
        }
        return parts.build();
    }

    private static Predicate<BlockState> condition(final JsonObject when) {
        for (final String join : List.of("OR", "AND")) {
            if (when.has(join)) {
                final List<Predicate<BlockState>> all = new ArrayList<>();
                when.getAsJsonArray(join).forEach(one -> all.add(condition(one.getAsJsonObject())));
                return state -> "OR".equals(join) ? all.stream().anyMatch(p -> p.test(state)) : all.stream().allMatch(p -> p.test(state));
            }
        }
        return state -> when.entrySet().stream().allMatch(entry -> List.of(entry.getValue().getAsString().split("\\|")).contains(value(state, entry.getKey())));
    }

    private static boolean matches(final String variant, final BlockState state) {
        for (final String pair : variant.split(",")) {
            final int eq = pair.indexOf('=');
            if (eq > 0 && !pair.substring(eq + 1).equals(value(state, pair.substring(0, eq)))) {
                return false;
            }
        }
        return true;
    }

    private static String value(final BlockState state, final String name) {
        final Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? null : name(state, property);
    }

    private static <T extends Comparable<T>> String name(final BlockState state, final Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static BakedModel bake(final JsonElement apply) {
        if (apply.isJsonArray()) {
            final WeightedBakedModel.Builder all = new WeightedBakedModel.Builder();
            apply.getAsJsonArray().forEach(one -> all.add(bake(one), one.getAsJsonObject().has("weight") ? one.getAsJsonObject().get("weight").getAsInt() : 1));
            return all.build();
        }
        final JsonObject one = apply.getAsJsonObject();
        final ResourceLocation id = ResourceLocation.parse(one.get("model").getAsString());
        final BlockModelRotation turn = BlockModelRotation.by(one.has("x") ? one.get("x").getAsInt() : 0, one.has("y") ? one.get("y").getAsInt() : 0);
        return bake(id, new Variant(id, turn.getRotation(), one.has("uvlock") && one.get("uvlock").getAsBoolean(), 1));
    }

    /** A model file with its parents, baked with the game's face bakery; Domum Ornamentum's loader gives its own model class. */
    static BakedModel bake(final ResourceLocation id, final ModelState turn) {
        final Map<String, String> textures = new HashMap<>();
        JsonArray elements = null;
        Boolean occlusion = null;
        boolean material = false;
        for (ResourceLocation at = id; at != null; ) {
            final JsonObject file = json("models", at);
            if (file.has("textures")) {
                file.getAsJsonObject("textures").entrySet().forEach(entry -> textures.putIfAbsent(entry.getKey(), entry.getValue().getAsString()));
            }
            if (elements == null && file.has("elements")) {
                elements = file.getAsJsonArray("elements");
            }
            if (occlusion == null && file.has("ambientocclusion")) {
                occlusion = file.get("ambientocclusion").getAsBoolean();
            }
            material |= file.has("loader") && "domum_ornamentum:materially_textured".equals(file.get("loader").getAsString());
            at = file.has("parent") ? ResourceLocation.parse(file.get("parent").getAsString()) : null;
        }
        final List<BakedQuad> free = new ArrayList<>();
        final Map<Direction, List<BakedQuad>> culled = new EnumMap<>(Direction.class);
        for (final Direction side : Direction.values()) {
            culled.put(side, new ArrayList<>());
        }
        final FaceBakery bakery = new FaceBakery();
        for (final JsonElement element : elements == null ? new JsonArray() : elements) {
            final JsonObject one = element.getAsJsonObject();
            final Vector3f from = vector(one.getAsJsonArray("from"));
            final Vector3f to = vector(one.getAsJsonArray("to"));
            BlockElementRotation rotation = null;
            if (one.has("rotation")) {
                final JsonObject turned = one.getAsJsonObject("rotation");
                rotation = new BlockElementRotation(vector(turned.getAsJsonArray("origin")).mul(0.0625F),
                        Direction.Axis.byName(turned.get("axis").getAsString()), turned.get("angle").getAsFloat(),
                        turned.has("rescale") && turned.get("rescale").getAsBoolean());
            }
            final boolean shade = !one.has("shade") || one.get("shade").getAsBoolean();
            final Map<Direction, BlockElementFace> faces = new EnumMap<>(Direction.class);
            for (final Map.Entry<String, JsonElement> entry : one.getAsJsonObject("faces").entrySet()) {
                final JsonObject face = entry.getValue().getAsJsonObject();
                final float[] uv = face.has("uv") ? floats(face.getAsJsonArray("uv")) : null;
                faces.put(Direction.byName(entry.getKey()), new BlockElementFace(face.has("cullface") ? Direction.byName(face.get("cullface").getAsString()) : null,
                        face.has("tintindex") ? face.get("tintindex").getAsInt() : -1, face.get("texture").getAsString(),
                        new BlockFaceUV(uv, face.has("rotation") ? face.get("rotation").getAsInt() : 0)));
            }
            // the element fills in the UVs its file leaves out
            final BlockElement whole = new BlockElement(from, to, faces, rotation, shade);
            for (final Map.Entry<Direction, BlockElementFace> entry : whole.faces.entrySet()) {
                String texture = entry.getValue().texture();
                while (texture.startsWith("#")) {
                    texture = textures.get(texture.substring(1));
                }
                final BakedQuad quad = bakery.bakeQuad(from, to, entry.getValue(), sprite(texture), entry.getKey(), turn, rotation, shade);
                final Direction cull = entry.getValue().cullForDirection();
                (cull == null ? free : culled.get(Direction.rotate(turn.getRotation().getMatrix(), cull))).add(quad);
            }
        }
        String particle = textures.getOrDefault("particle", "minecraft:block/stone");
        while (particle.startsWith("#")) {
            particle = textures.get(particle.substring(1));
        }
        final BakedModel simple = new SimpleBakedModel(free, culled, occlusion == null || occlusion, true, true, sprite(particle),
                ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY);
        return material ? new MateriallyTexturedBakedModel(simple) : simple;
    }

    private static JsonObject json(final String kind, final ResourceLocation id) {
        final String path = "/assets/" + id.getNamespace() + "/" + kind + "/" + id.getPath() + ".json";
        try (InputStream in = Headless.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no " + path);
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (final IOException failed) {
            throw new IllegalStateException(path, failed);
        }
    }

    private static Vector3f vector(final JsonArray array) {
        return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
    }

    private static float[] floats(final JsonArray array) {
        final float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }

    // ---------------------------------------------------------------- what a plain JVM needs help with

    private static void set(final Class<?> owner, final Object target, final String field, final Object value) throws NoSuchFieldException {
        UNSAFE.putObject(target, UNSAFE.objectFieldOffset(owner.getDeclaredField(field)), value);
    }

    private static sun.misc.Unsafe unsafe() {
        try {
            final Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (sun.misc.Unsafe) field.get(null);
        } catch (final ReflectiveOperationException failed) {
            throw new IllegalStateException(failed);
        }
    }
}
