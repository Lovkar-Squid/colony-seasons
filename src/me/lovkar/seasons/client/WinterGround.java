package me.lovkar.seasons.client;

import me.lovkar.seasons.SeasonsClientConfig;
import me.lovkar.seasons.calendar.SereneBridge;
import me.lovkar.seasons.network.SeasonStatePayload;
import me.lovkar.seasons.winter.SectionSweep;
import me.lovkar.seasons.winter.SnowCoverage;
import me.lovkar.seasons.winter.SnowRules;
import me.lovkar.seasons.winter.WinterGroundMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The snowed-over ground of winter (0.3.0): in winter the natural ground, the leaves and the roofs are drawn white
 * where they lie under the open sky. It is a look of this player's client and nothing else: no block changes, the
 * server knows nothing of it, and with the look off every model draws as before.
 *
 * <p>Three parts. When the models are made, the blocks' models are wrapped in {@link SnowedModel}. Once a tick the
 * season packet, the client config and the level are put together into one {@link View}, which the drawing threads read.
 * And when the view changes, the sections round the player that hold the surface are drawn again, the nearest first and
 * {@link #SECTIONS_PER_TICK} a tick, never all of them at once. The call that does it is the game's own
 * ({@code LevelRenderer.setSectionDirty}); Sodium answers the same call.</p>
 */
public final class WinterGround {

    /** Sections drawn again per tick while the snow spreads or melts: a view distance of 12 takes about 10 seconds. */
    public static final int SECTIONS_PER_TICK = 8;

    /** The game's own snow. */
    private static final Material SNOW = new Material(InventoryMenu.BLOCK_ATLAS, ResourceLocation.withDefaultNamespace("block/snow"));

    /**
     * Mods whose blocks are wrapped even with a block entity or a model class of their own. Elsewhere either often means a
     * model its own mod looks up and casts to its own class (covers, cables, storage, the preview of a connected texture),
     * which a wrapper would break; the models of these two are known.
     */
    private static final Set<String> KNOWN_MODS = Set.of("minecraft", "domum_ornamentum");

    /**
     * Fabric's rendering API, which Sodium brings along, gives every model this question: is it drawn from the faces it hands
     * out? {@code null} without that API. Looked up by name, so nothing here depends on it.
     */
    private static final Method DRAWN_FROM_FACES = drawnFromFaces();

    /**
     * What the drawing threads need to know, as one value that is replaced and never changed.
     *
     * @param level the level it is about
     * @param share how much of the ground is covered, above 0
     * @param full  leaves and roofs too
     * @param tags  a running number that grows when block tags arrive
     */
    private record View(ClientLevel level, double share, boolean full, int tags) {
    }

    private static final AtomicInteger TAGS = new AtomicInteger();
    /** {@code null}: nothing is snowed over. */
    private static volatile View view;
    /** What is still to be drawn again after the last change, or {@code null}. */
    private static SectionSweep sweep;

    private WinterGround() {
    }

    /** Called from {@link SeasonsClient#init} on the physical client only. */
    static void init(final IEventBus modEventBus) {
        // last, so the models other mods wrap or swap (connected textures, say) end up inside ours
        modEventBus.addListener(EventPriority.LOWEST, WinterGround::wrapModels);
        NeoForge.EVENT_BUS.addListener(WinterGround::onTags);
        NeoForge.EVENT_BUS.addListener(WinterGround::onTick);
    }

    // ---------------------------------------------------------------- the models

    /**
     * Which blocks are snowed over is said by tags, which are not there yet. So every block a tag could name is wrapped,
     * but for the models of {@link #mayBeWrapped}; the wrapper of a block that no tag names costs one comparison per drawn
     * block.
     */
    private static void wrapModels(final ModelEvent.ModifyBakingResult event) {
        final Map<ModelResourceLocation, BakedModel> models = event.getModels();
        final TextureAtlasSprite sprite = event.getTextureGetter().apply(SNOW);
        for (final Block block : BuiltInRegistries.BLOCK) {
            if (!mayBeSnowed(block)) {
                continue;
            }
            // states often share a model; they share the wrapper too. Read every state's own model before any is replaced.
            final Map<BakedModel, SnowedModel> wrappers = new IdentityHashMap<>();
            final Map<ModelResourceLocation, BakedModel> wrapped = new HashMap<>();
            for (final BlockState state : block.getStateDefinition().getPossibleStates()) {
                final ModelResourceLocation location = BlockModelShaper.stateToModelLocation(state);
                final BakedModel original = models.get(location);
                if (original != null && mayBeWrapped(block, original)) {
                    final BakedModel snowy = state.hasProperty(SnowyDirtBlock.SNOWY)
                            ? models.get(BlockModelShaper.stateToModelLocation(state.setValue(SnowyDirtBlock.SNOWY, true))) : null;
                    wrapped.put(location, wrappers.computeIfAbsent(original,
                            model -> new SnowedModel(model, snowy, sprite, WinterGround::decide)));
                }
            }
            models.putAll(wrapped);
        }
    }

    private static boolean mayBeSnowed(final Block block) {
        return block.defaultBlockState().getRenderShape() == RenderShape.MODEL
                && (!(block instanceof EntityBlock) || isKnown(block));
    }

    private static boolean isKnown(final Block block) {
        return KNOWN_MODS.contains(BuiltInRegistries.BLOCK.getKey(block).getNamespace());
    }

    /**
     * False for a model that has to stay the one the renderer and its own mod find: another mod's block with that mod's own
     * model class, and any model that draws itself through Fabric's rendering API (frost on window panes, say). A wrapper
     * hands out faces only, so what such a model draws beyond them would be gone all year round.
     */
    private static boolean mayBeWrapped(final Block block, final BakedModel model) {
        final String type = model.getClass().getName();
        if (!isKnown(block) && !type.startsWith("net.minecraft.") && !type.startsWith("net.neoforged.")) {
            return false;
        }
        try {
            return DRAWN_FROM_FACES == null || (Boolean) DRAWN_FROM_FACES.invoke(model);
        } catch (final ReflectiveOperationException unknown) {
            return false;
        }
    }

    private static Method drawnFromFaces() {
        try {
            return BakedModel.class.getMethod("isVanillaAdapter");
        } catch (final NoSuchMethodException noSuchApi) {
            return null;
        }
    }

    // ---------------------------------------------------------------- one block, on a drawing thread

    /** The answer for one block, asked by {@link SnowedModel#getModelData}. The renderer's copy of the world is too small, see {@link SnowRules}. */
    static SnowRules.Kind decide(final SnowedModel model, final BlockAndTintGetter renderers, final BlockPos pos, final BlockState state) {
        final View now = view;
        if (now == null) {
            return SnowRules.Kind.NONE;
        }
        final SnowRules.Kind kind = model.kind(state, now.tags());
        if (kind == SnowRules.Kind.NONE) {
            return kind;
        }
        try {
            final LevelChunk chunk = now.level().getChunkSource().getChunk(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()), false);
            // what lies deep under the surface, most of the world, is done here, before anything is made for it
            if (chunk == null || chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + SnowRules.LOOK_UP) {
                return SnowRules.Kind.NONE;
            }
            return SnowRules.covered(kind, state, pos, now.share(), now.full(), new SnowRules.InChunk(now.level(), chunk))
                    ? kind : SnowRules.Kind.NONE;
        } catch (final RuntimeException changing) {
            // the game thread is changing the very blocks that were read; the change has the section drawn again anyway
            return SnowRules.Kind.NONE;
        }
    }

    // ---------------------------------------------------------------- the view, once a tick

    private static void onTags(final TagsUpdatedEvent event) {
        TAGS.incrementAndGet();
    }

    private static void onTick(final ClientTickEvent.Post event) {
        final Minecraft game = Minecraft.getInstance();
        final View wanted = game.player == null ? null : look(game.level);
        final View before = view;
        if (!Objects.equals(before, wanted)) {
            view = wanted;
            // a level that has just been entered has nothing drawn yet but what came in this moment
            sweep = game.player == null ? null : new SectionSweep(game.player.chunkPosition().x, game.player.chunkPosition().z,
                    game.options.getEffectiveRenderDistance() + 1);
        }
        if (sweep != null && game.level != null) {
            final ClientLevel level = game.level;
            sweep.step(SECTIONS_PER_TICK, (x, z) -> surfaceSections(level, x, z), game.levelRenderer::setSectionDirty);
            if (sweep.done()) {
                sweep = null;
            }
        }
    }

    /** What this level should look like now, or {@code null} for as it is. */
    private static View look(final ClientLevel level) {
        final SeasonStatePayload state = ClientSeasonState.get();
        if (level == null || state == null || !level.dimensionType().hasSkyLight()) {
            return null;
        }
        final WinterGroundMode mode = SeasonsClientConfig.winterGround().resolve(ModList.get().isLoaded(SereneBridge.MOD_ID));
        if (mode == WinterGroundMode.OFF) {
            return null;
        }
        final double share = SnowCoverage.share(ClientSeasonState.festivalActive(ClothesRules.WINTER_FESTIVAL), state.season(),
                state.dayOfYear(), state.yearLength());
        return share <= 0.0 ? null : new View(level, share, mode == WinterGroundMode.FULL, TAGS.get());
    }

    /** The sections of a chunk that hold blocks the snow can lie on, or none when the chunk is not here. */
    private static int[] surfaceSections(final ClientLevel level, final int chunkX, final int chunkZ) {
        final LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
        if (chunk == null) {
            return new int[0];
        }
        final Set<Integer> sections = new TreeSet<>();
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                final int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                addSection(level, sections, top);
                // a fence or a post on top: the ground it stands on is a few blocks lower
                if (SnowRules.fallsPast(chunk.getBlockState(cursor.set(x, top, z)))) {
                    addSection(level, sections, top - SnowRules.LOOK_UP);
                }
            }
        }
        return sections.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Adds the section holding height {@code y} when the level has one there (an empty column's height is the level's floor, a full one's its ceiling). */
    private static void addSection(final ClientLevel level, final Set<Integer> sections, final int y) {
        final int section = SectionPos.blockToSectionCoord(y);
        if (section >= level.getMinSection() && section < level.getMaxSection()) {
            sections.add(section);
        }
    }
}
