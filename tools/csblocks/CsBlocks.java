package me.lovkar.seasons.csblocks;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.lovkar.seasons.block.FestivalMarkerBlockEntity;
import me.lovkar.seasons.block.GiftPileBlockEntity;
import me.lovkar.seasons.block.LanternStringBlock;
import me.lovkar.seasons.block.LargeStarBlock;
import me.lovkar.seasons.block.Lights;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.StyleProps;
import me.lovkar.seasons.block.SupporterPlaqueBlock;
import me.lovkar.seasons.block.SupporterPlaqueBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Headless check of the decoration blocks (chunk S2) on the dedicated test server:
 * <ul>
 *   <li>every block and its item are registered, the creative tab lists every decoration, every block state has a
 *       variant in its blockstate file (and every model it names is in the jar), a crafting recipe makes each one;</li>
 *   <li>placed by hand (a fake player using the item on a block face): the wall blocks in all four facings, the gift
 *       pile and the marker facing each of four players, the rest once; the large star as two halves;</li>
 *   <li>the wall blocks have no collision, break at once and pop off (dropping their item) when the wall behind
 *       them is removed; the leaves and the crate have collision; the leaves are in the leaves and hoe tags, never
 *       random-tick and have no distance/persistent property;</li>
 *   <li>each block drops its own item through its loot table (the large star only from its lower half);</li>
 *   <li>{@code lit} gives exactly the block's light level and none when off, in the state and in the world's block
 *       light; an empty hand switches it, a full hand does not;</li>
 *   <li>the gift pile's and the marker's block entity fields survive an NBT round trip;</li>
 *   <li>0.2.0, Q11: the street pieces placed by hand: the two snowmen facing each of four players, with collision and not
 *       solid; the lantern post as two halves facing the player, lit, one item for two halves, the lantern's light in its
 *       upper half and the bulbs' in its lower one, one half switching both, room needed; the block-only street garland
 *       and street lights (no item, no collision, nothing dropped, the lights pop off with their fence); the Decorator's
 *       wand (one per stack, its recipe).</li>
 *   <li>0.4.0, supporter looks (chunk S2): a block placed by hand is Classic (style, finish and shape); every styled state
 *       drops the plain item; the festival needles (a Mantle tree's spruce leaves) have no item, every state a variant,
 *       the leaves and hoe tags, no decay, a full leaf cube, spruce leaves to shears and to silk touch and nothing by hand,
 *       spruce leaves on pick-block, fire, lava and pistons as for spruce leaves.</li>
 *   <li>0.4.0, chunk S4: the supporter plaque: no item, in no list, every state a variant, nothing dropped, no pick-block,
 *       collision at the post only, breaks with the block it stands on, its block entity (type, the name cleaned to at most
 *       16 characters of [A-Za-z0-9_] on load, NBT round trip, the update tag and packet clients read it from).</li>
 * </ul>
 * Prints "[csblocks] CHECK ..." lines and "[csblocks] RESULT csblocks: PASS|FAIL", then halts. The words "error"
 * and "exception" stay out of the details: the rig takes such a line for a failure.
 */
@Mod("colonyseasonsblocks")
public class CsBlocks {
    private static final Logger LOGGER = LoggerFactory.getLogger("csblocks");
    private static final String NS = "colony_seasons";
    private static final int START = 100;
    private static final int LIGHT_ON_CHECK = START + 50;
    private static final int LIGHT_OFF_CHECK = START + 100;

    private int ticks = 0;
    private boolean failed = false;
    private boolean done = false;
    private ServerLevel level;
    private FakePlayer player;
    private BlockPos origin;
    /** Lit blocks set out for the world light check, and the light each should give. */
    private final Map<BlockPos, Integer> lightSpots = new LinkedHashMap<>();

    public CsBlocks() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void check(final String what, final boolean ok, final String detail) {
        LOGGER.info("[csblocks] CHECK {}: {} {}", what, ok ? "OK" : "FAIL", detail);
        failed |= !ok;
    }

    private void checkEq(final String what, final Object actual, final Object expected) {
        check(what, Objects.equals(actual, expected), "got " + actual + (Objects.equals(actual, expected) ? "" : ", wanted " + expected));
    }

    private void onTick(final ServerTickEvent.Post event) {
        if (done) {
            return;
        }
        ticks++;
        final MinecraftServer server = event.getServer();
        try {
            if (ticks == START) {
                level = server.overworld();
                player = FakePlayerFactory.getMinecraft(level);
                final BlockPos spawn = level.getSharedSpawnPos();
                origin = new BlockPos(spawn.getX() - 20, level.getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ()),
                        spawn.getZ() - 20);
                player.setPos(origin.getX(), origin.getY(), origin.getZ());
                registration(server);
                blockstateFiles();
                wallBlocks();
                floorBlocks();
                otherBlocks();
                largeStar();
                streetPieces();
                drops();
                blockEntities();
                lightInState();
                festivalNeedles();
                supporterPlaque();
                styledDrops();
                setOutLights();
            } else if (ticks == LIGHT_ON_CHECK) {
                lightsOnThenSwitchOff();
            } else if (ticks == LIGHT_OFF_CHECK) {
                lightsOff();
                finish(server);
            }
        } catch (final Throwable t) {
            check("probe ran to the end", false, t.toString());
            finish(server);
        }
    }

    private void finish(final MinecraftServer server) {
        done = true;
        LOGGER.info("[csblocks] RESULT csblocks: {}", failed ? "FAIL" : "PASS");
        server.halt(false);
    }

    private static ResourceLocation id(final String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static String name(final DeferredBlock<? extends Block> block) {
        return block.getId().getPath();
    }

    // ------------------------------------------------------------------ registration, tab, recipes
    private void registration(final MinecraftServer server) {
        checkEq("fourteen decoration blocks with an item (Q11: the two snowmen and the lantern post)", SeasonsBlocks.ALL.size(), 14);
        for (final DeferredBlock<? extends Block> block : SeasonsBlocks.ALL) {
            final ResourceLocation rl = block.getId();
            final Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
            check("registered " + rl, BuiltInRegistries.BLOCK.containsKey(rl) && item instanceof BlockItem bi && bi.getBlock() == block.get(),
                    "block and its block item");
            final var recipe = server.getRecipeManager().byKey(rl);
            check("recipe " + rl, recipe.isPresent() && recipe.get().value().getResultItem(server.registryAccess()).is(item),
                    recipe.map(r -> "makes " + r.value().getResultItem(server.registryAccess())).orElse("missing"));
        }
        final CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(id("main"));
        check("creative tab colony_seasons:main", tab != null, String.valueOf(tab == null ? null : tab.getDisplayName().getString()));
        if (tab != null) {
            tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
            final List<String> missing = new ArrayList<>();
            for (final var item : SeasonsBlocks.ITEMS) {
                if (tab.getDisplayItems().stream().noneMatch(s -> s.is(item.get()))) {
                    missing.add(item.getId().getPath());
                }
            }
            // the decorations, since S7 the gift (festival/Gifts puts it into this tab) and since Q11 the wand; nothing else
            final boolean gift = tab.getDisplayItems().stream().anyMatch(s -> s.is(me.lovkar.seasons.festival.Gifts.GIFT.get()));
            final boolean wand = tab.getDisplayItems().stream().anyMatch(s -> s.is(SeasonsBlocks.DECORATORS_WAND.get()));
            check("creative tab lists every decoration, the gift and the wand", missing.isEmpty() && gift && wand
                            && tab.getDisplayItems().size() == SeasonsBlocks.ITEMS.size() + 2,
                    tab.getDisplayItems().size() + " items" + (missing.isEmpty() ? "" : ", missing " + missing) + (gift ? "" : ", no gift")
                            + (wand ? "" : ", no wand"));
            check("the block-only street pieces are in no list and have no item", BuiltInRegistries.ITEM.getOptional(id("street_garland")).isEmpty()
                    && BuiltInRegistries.ITEM.getOptional(id("street_lights")).isEmpty()
                    && SeasonsBlocks.ALL.stream().noneMatch(d -> d == SeasonsBlocks.STREET_GARLAND || d == SeasonsBlocks.STREET_LIGHTS), "");
            check("the supporter plaque is in no list and has no item or recipe", BuiltInRegistries.ITEM.getOptional(id("supporter_plaque")).isEmpty()
                    && SeasonsBlocks.SUPPORTER_PLAQUE.get().asItem() == Items.AIR
                    && SeasonsBlocks.ALL.stream().noneMatch(d -> d == SeasonsBlocks.SUPPORTER_PLAQUE)
                    && server.getRecipeManager().byKey(id("supporter_plaque")).isEmpty(), "");
        }
    }

    /** Every state of every block matches a variant of its blockstate file, and every model it names is in the jar. */
    private void blockstateFiles() throws java.io.IOException {
        final var file = ModList.get().getModFileById(NS).getFile();
        final List<DeferredBlock<? extends Block>> all = new ArrayList<>(SeasonsBlocks.ALL);
        all.add(SeasonsBlocks.STREET_GARLAND);
        all.add(SeasonsBlocks.STREET_LIGHTS);
        all.add(SeasonsBlocks.FESTIVAL_NEEDLES);
        all.add(SeasonsBlocks.SUPPORTER_PLAQUE);
        for (final DeferredBlock<? extends Block> block : all) {
            final Path path = file.findResource("assets", NS, "blockstates", name(block) + ".json");
            if (!Files.exists(path)) {
                check("blockstate file " + name(block), false, "not in the jar");
                continue;
            }
            final JsonObject variants = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("variants");
            int uncovered = 0;
            String firstUncovered = "";
            for (final BlockState state : block.get().getStateDefinition().getPossibleStates()) {
                boolean covered = false;
                for (final String key : variants.keySet()) {
                    if (matches(state, key)) {
                        covered = true;
                        break;
                    }
                }
                if (!covered) {
                    uncovered++;
                    firstUncovered = state.toString();
                }
            }
            int badKeys = 0;
            int missingModels = 0;
            for (final Map.Entry<String, JsonElement> e : variants.entrySet()) {
                final boolean any = block.get().getStateDefinition().getPossibleStates().stream().anyMatch(s -> matches(s, e.getKey()));
                badKeys += any ? 0 : 1;
                final List<JsonElement> models = new ArrayList<>();
                if (e.getValue().isJsonArray()) {
                    e.getValue().getAsJsonArray().forEach(models::add);
                } else {
                    models.add(e.getValue());
                }
                for (final JsonElement m : models) {
                    final String ref = m.getAsJsonObject().get("model").getAsString();
                    final String modelPath = ref.substring(ref.indexOf(':') + 1);
                    if (!Files.exists(file.findResource(("assets/" + NS + "/models/" + modelPath + ".json").split("/")))) {
                        missingModels++;
                    }
                }
            }
            check("blockstate file " + name(block), uncovered == 0 && badKeys == 0 && missingModels == 0,
                    block.get().getStateDefinition().getPossibleStates().size() + " states, " + variants.size() + " variants"
                            + (uncovered == 0 ? "" : ", " + uncovered + " states without a variant, e.g. " + firstUncovered)
                            + (badKeys == 0 ? "" : ", " + badKeys + " variants match no state")
                            + (missingModels == 0 ? "" : ", " + missingModels + " models missing"));
        }
    }

    private static boolean matches(final BlockState state, final String key) {
        if (key.isEmpty()) {
            return true;
        }
        for (final String kv : key.split(",")) {
            final String[] p = kv.split("=");
            final Property<?> property = state.getBlock().getStateDefinition().getProperty(p[0]);
            if (property == null || !valueName(state, property).equals(p[1])) {
                return false;
            }
        }
        return true;
    }

    private static <T extends Comparable<T>> String valueName(final BlockState state, final Property<T> property) {
        return property.getName(state.getValue(property));
    }

    // ------------------------------------------------------------------ placing by hand
    private InteractionResult use(final Item item, final BlockPos against, final Direction face, final float yaw, final float pitch) {
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setYHeadRot(yaw);
        player.setXRot(pitch);
        player.xRotO = pitch;
        final ItemStack stack = new ItemStack(item, 16);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        final Vec3 hit = Vec3.atCenterOf(against).relative(face, 0.5);
        final InteractionResult result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, face, against, false)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return result;
    }

    /** An interaction result in words that the rig's failure match does not mistake for a failed check. */
    private static String said(final InteractionResult r) {
        return r.consumesAction() ? "placed" : "refused";
    }

    /** A block's collision in words: "no collision" or its bounds. */
    private String shape(final BlockState state, final BlockPos pos) {
        final var c = state.getCollisionShape(level, pos);
        return c.isEmpty() ? "no collision" : "collides " + c.bounds();
    }

    private BlockPos spot(final int dx, final int dz) {
        return origin.offset(dx, 0, dz);
    }

    private int dropsNear(final BlockPos pos, final Item item) {
        int n = 0;
        for (final ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.5))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    private void clearDrops(final BlockPos pos) {
        level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).forEach(ItemEntity::discard);
    }

    private void wallBlocks() {
        int k = 0;
        for (final DeferredBlock<? extends Block> block : SeasonsBlocks.WALL) {
            int f = 0;
            for (final Direction facing : Direction.Plane.HORIZONTAL) {
                final BlockPos wall = spot(4 * k, 4 * f).above();
                final BlockPos at = wall.relative(facing);
                level.setBlock(wall, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
                // the player stands in front and looks at the wall: towards -facing
                final InteractionResult r = use(block.get().asItem(), wall, facing, facing.getOpposite().toYRot(), 0);
                final BlockState placed = level.getBlockState(at);
                final String where = name(block) + " facing " + facing;
                check("placed by hand: " + where, r.consumesAction() && placed.is(block.get())
                        && placed.getValue(HorizontalDirectionalBlock.FACING) == facing, r + " -> " + placed);
                if (!placed.is(block.get())) {
                    f++;
                    continue;
                }
                if (placed.hasProperty(Lights.LIT)) {
                    check("comes on when placed: " + where, placed.getValue(Lights.LIT), placed.toString());
                }
                if (placed.hasProperty(LanternStringBlock.VARIANT)) {
                    checkEq("colour order along the wall: " + where, placed.getValue(LanternStringBlock.VARIANT),
                            LanternStringBlock.variantAt(at, facing));
                }
                check("placed by hand is Classic: " + where, classic(placed), placed.toString());
                check("no collision: " + where, placed.getCollisionShape(level, at).isEmpty(), shape(placed, at));
                checkEq("breaks at once: " + where, placed.getDestroySpeed(level, at), 0.0F);
                // the wall goes: the decoration pops off and drops as an item
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                check("pops off without its wall: " + where, level.getBlockState(at).isAir(), String.valueOf(level.getBlockState(at)));
                checkEq("drops its item when it pops off: " + where, dropsNear(at, block.get().asItem()), 1);
                clearDrops(at);
                f++;
            }
            k++;
        }
        // three lantern strings hung side by side by hand show the three colour orders, along an x and a z wall
        for (final Direction facing : List.of(Direction.NORTH, Direction.EAST)) {
            final List<Integer> orders = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                final BlockPos wall = (facing == Direction.NORTH ? spot(i, -4) : spot(-4, i)).above();
                level.setBlock(wall, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
                use(SeasonsBlocks.LANTERN_STRING_ITEM.get(), wall, facing, facing.getOpposite().toYRot(), 0);
                final BlockState hung = level.getBlockState(wall.relative(facing));
                orders.add(hung.is(SeasonsBlocks.LANTERN_STRING.get()) ? hung.getValue(LanternStringBlock.VARIANT) : -1);
                level.setBlock(wall.relative(facing), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            check("lantern string colour orders cycle along a wall facing " + facing,
                    !orders.contains(-1) && new HashSet<>(orders).size() == 3, "variants " + orders);
        }
        // a wall block will not go where there is nothing to hang on: clicked on the ground, in the open
        final BlockPos open = spot(20, 0);
        final InteractionResult r = use(SeasonsBlocks.WREATH_ITEM.get(), open.below(), Direction.UP, 0, 90);
        check("no wreath without a wall behind", !r.consumesAction() && level.getBlockState(open).isAir(),
                said(r) + " -> " + level.getBlockState(open));
        level.setBlock(open, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private void floorBlocks() {
        int k = 0;
        for (final DeferredBlock<? extends Block> block : List.of(SeasonsBlocks.GIFT_PILE, SeasonsBlocks.FESTIVAL_MARKER)) {
            int f = 0;
            for (final Direction look : Direction.Plane.HORIZONTAL) {
                final BlockPos at = spot(4 * k, 20 + 3 * f);
                final InteractionResult r = use(block.get().asItem(), at.below(), Direction.UP, look.toYRot(), 60);
                final BlockState placed = level.getBlockState(at);
                final String where = name(block) + " placed by a player looking " + look;
                check("placed by hand: " + where, r.consumesAction() && placed.is(block.get())
                        && placed.getValue(HorizontalDirectionalBlock.FACING) == look.getOpposite(), r + " -> " + placed);
                check("placed by hand is Classic: " + where, classic(placed), placed.toString());
                if (block == SeasonsBlocks.FESTIVAL_MARKER) {
                    check("no collision: " + where, placed.getCollisionShape(level, at).isEmpty(), shape(placed, at));
                    final BlockEntity be = level.getBlockEntity(at);
                    check("marker keeps who placed it: " + where, be instanceof FestivalMarkerBlockEntity m
                            && player.getUUID().equals(m.getPlacedBy()) && m.getColonyId() == FestivalMarkerBlockEntity.NO_COLONY,
                            be instanceof FestivalMarkerBlockEntity m ? m.getPlacedBy() + ", colony " + m.getColonyId() : String.valueOf(be));
                } else {
                    check("collision: " + where, !placed.getCollisionShape(level, at).isEmpty(), "the boxes are solid");
                    check("block entity: " + where, level.getBlockEntity(at) instanceof GiftPileBlockEntity, String.valueOf(level.getBlockEntity(at)));
                }
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                f++;
            }
            k++;
        }
    }

    private void otherBlocks() {
        int k = 0;
        for (final DeferredBlock<? extends Block> block : List.of(SeasonsBlocks.ORNAMENT_LEAVES, SeasonsBlocks.TINSEL_LEAVES,
                SeasonsBlocks.TREE_STAR, SeasonsBlocks.FIREWORK_CRATE)) {
            final BlockPos at = spot(12 + 3 * k, 20);
            final InteractionResult r = use(block.get().asItem(), at.below(), Direction.UP, 0, 60);
            final BlockState placed = level.getBlockState(at);
            check("placed by hand: " + name(block), r.consumesAction() && placed.is(block.get()), r + " -> " + placed);
            if (placed.hasProperty(Lights.LIT)) {
                check("comes on when placed: " + name(block), placed.getValue(Lights.LIT), placed.toString());
            }
            check("placed by hand is Classic: " + name(block), classic(placed), placed.toString());
            k++;
            if (block == SeasonsBlocks.TREE_STAR) {
                check("no collision: tree_star", placed.getCollisionShape(level, at).isEmpty(), shape(placed, at));
            } else {
                check("collision: " + name(block), !placed.getCollisionShape(level, at).isEmpty(), "solid");
            }
            if (block == SeasonsBlocks.FIREWORK_CRATE) {
                check("mineable with an axe: firework_crate", placed.is(BlockTags.MINEABLE_WITH_AXE), "tag");
            }
            if (block == SeasonsBlocks.ORNAMENT_LEAVES || block == SeasonsBlocks.TINSEL_LEAVES) {
                check("full leaf cube: " + name(block), placed.isCollisionShapeFullBlock(level, at), "collision is the whole block");
                check("leaves tags: " + name(block), placed.is(BlockTags.LEAVES) && placed.is(BlockTags.MINEABLE_WITH_HOE),
                        "#minecraft:leaves and #minecraft:mineable/hoe");
                check("never decays: " + name(block), !placed.isRandomlyTicking() && !placed.hasProperty(BlockStateProperties.DISTANCE)
                        && !placed.hasProperty(BlockStateProperties.PERSISTENT) && !placed.hasProperty(BlockStateProperties.WATERLOGGED),
                        "no random tick, no distance, persistent or waterlogged property: " + placed.getProperties());
            }
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private void largeStar() {
        final LargeStarBlock star = SeasonsBlocks.LARGE_STAR.get();
        final BlockPos at = spot(12, 26);
        InteractionResult r = use(star.asItem(), at.below(), Direction.UP, 0, 60);
        final BlockState lower = level.getBlockState(at);
        final BlockState upper = level.getBlockState(at.above());
        check("placed by hand: large_star, two halves", r.consumesAction() && lower.is(star) && upper.is(star)
                && lower.getValue(LargeStarBlock.HALF) == DoubleBlockHalf.LOWER && upper.getValue(LargeStarBlock.HALF) == DoubleBlockHalf.UPPER
                && lower.getValue(Lights.LIT) && upper.getValue(Lights.LIT), lower + " / " + upper);
        check("placed by hand is Classic: large_star, both halves", classic(lower) && classic(upper), lower + " / " + upper);
        check("no collision: large_star", lower.getCollisionShape(level, at).isEmpty() && upper.getCollisionShape(level, at.above()).isEmpty(),
                shape(lower, at) + " / " + shape(upper, at.above()));
        // switching one half switches both
        final InteractionResult sw = level.getBlockState(at.above()).useWithoutItem(level, player,
                new BlockHitResult(Vec3.atCenterOf(at.above()), Direction.NORTH, at.above(), false));
        check("large_star: one half switches both", sw.consumesAction() && !level.getBlockState(at).getValue(Lights.LIT)
                && !level.getBlockState(at.above()).getValue(Lights.LIT), level.getBlockState(at) + " / " + level.getBlockState(at.above()));
        // the top goes: the bottom goes with it and drops the one item
        level.destroyBlock(at.above(), true);
        check("large_star: no lower half without the upper", level.getBlockState(at).isAir(), String.valueOf(level.getBlockState(at)));
        checkEq("large_star: one item for two halves", dropsNear(at, star.asItem()), 1);
        clearDrops(at);
        // and the other way round
        use(star.asItem(), at.below(), Direction.UP, 0, 60);
        level.destroyBlock(at, true);
        check("large_star: no upper half without the lower", level.getBlockState(at.above()).isAir(), String.valueOf(level.getBlockState(at.above())));
        checkEq("large_star: one item again", dropsNear(at, star.asItem()), 1);
        clearDrops(at);
        // no room above: no star
        level.setBlock(at.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        r = use(star.asItem(), at.below(), Direction.UP, 0, 60);
        check("large_star needs room for its top", !level.getBlockState(at).is(star), said(r) + " -> " + level.getBlockState(at));
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    // ------------------------------------------------------------------ the street pieces (Q11)
    private void streetPieces() {
        // the two snowmen: facing the player who put them down, with collision, not solid
        int k = 0;
        for (final DeferredBlock<? extends Block> block : List.of(SeasonsBlocks.SNOWMAN, SeasonsBlocks.SNOWMAN_B)) {
            int f = 0;
            for (final Direction look : Direction.Plane.HORIZONTAL) {
                final BlockPos at = spot(36 + 4 * k, 20 + 3 * f);
                final InteractionResult r = use(block.get().asItem(), at.below(), Direction.UP, look.toYRot(), 60);
                final BlockState placed = level.getBlockState(at);
                final String where = name(block) + " placed by a player looking " + look;
                check("placed by hand: " + where, r.consumesAction() && placed.is(block.get())
                        && placed.getValue(HorizontalDirectionalBlock.FACING) == look.getOpposite(), r + " -> " + placed);
                check("collision, not solid: " + where, !placed.getCollisionShape(level, at).isEmpty() && !placed.isSolid(), shape(placed, at));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                f++;
            }
            k++;
        }
        // the lantern post: two halves facing the player, lit; one half switches both; one item for two halves; room needed
        final Block post = SeasonsBlocks.LANTERN_POST.get();
        final BlockPos at = spot(36, 34);
        InteractionResult r = use(post.asItem(), at.below(), Direction.UP, Direction.EAST.toYRot(), 60);
        final BlockState lower = level.getBlockState(at);
        final BlockState upper = level.getBlockState(at.above());
        check("placed by hand: lantern_post, two halves facing the player, lit", r.consumesAction() && lower.is(post) && upper.is(post)
                && lower.getValue(LargeStarBlock.HALF) == DoubleBlockHalf.LOWER && upper.getValue(LargeStarBlock.HALF) == DoubleBlockHalf.UPPER
                && lower.getValue(HorizontalDirectionalBlock.FACING) == Direction.WEST && upper.getValue(HorizontalDirectionalBlock.FACING) == Direction.WEST
                && lower.getValue(Lights.LIT) && upper.getValue(Lights.LIT), lower + " / " + upper);
        check("lantern_post: the crook turns and mirrors with a pasted blueprint", lower.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90)
                .getValue(HorizontalDirectionalBlock.FACING) == Direction.NORTH && lower.mirror(net.minecraft.world.level.block.Mirror.FRONT_BACK)
                .getValue(HorizontalDirectionalBlock.FACING) == Direction.EAST, lower.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90) + "");
        check("lantern_post: collision in both halves, not solid", !lower.getCollisionShape(level, at).isEmpty()
                && !upper.getCollisionShape(level, at.above()).isEmpty() && !lower.isSolid() && !upper.isSolid(), shape(lower, at) + " / " + shape(upper, at.above()));
        checkEq("lantern_post: the lantern's light in the upper half, the bulbs' in the lower", List.of(upper.getLightEmission(), lower.getLightEmission()),
                List.of(Lights.LANTERN_POST, Lights.LANTERN_POST_BULBS));
        lightSpots.put(at.above(), Lights.LANTERN_POST);
        final InteractionResult sw = level.getBlockState(at).useWithoutItem(level, player,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
        check("lantern_post: one half switches both", sw.consumesAction() && !level.getBlockState(at).getValue(Lights.LIT)
                && !level.getBlockState(at.above()).getValue(Lights.LIT) && level.getBlockState(at.above()).getLightEmission() == 0, "");
        level.getBlockState(at.above()).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(at.above()), Direction.NORTH, at.above(), false));
        check("lantern_post: and back on from the upper half", level.getBlockState(at).getValue(Lights.LIT) && level.getBlockState(at.above()).getValue(Lights.LIT), "");
        final BlockPos second = spot(40, 34);
        use(post.asItem(), second.below(), Direction.UP, 0, 60);
        level.destroyBlock(second.above(), true);
        check("lantern_post: no lower half without the upper", level.getBlockState(second).isAir(), String.valueOf(level.getBlockState(second)));
        checkEq("lantern_post: one item for two halves", dropsNear(second, post.asItem()), 1);
        clearDrops(second);
        level.setBlock(second.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        r = use(post.asItem(), second.below(), Direction.UP, 0, 60);
        check("lantern_post needs room for its top", !level.getBlockState(second).is(post), said(r) + " -> " + level.getBlockState(second));
        level.setBlock(second, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(second.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        final List<ItemStack> top = Block.getDrops(level.getBlockState(at.above()), level, at.above(), null);
        check("lantern_post upper half drops nothing", top.isEmpty(), top.toString());
        // the block-only pieces: no collision, nothing dropped; the lights stand only on a fence or a wall and pop off with it
        final BlockPos fence = spot(44, 34);
        level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
        final BlockState lights = SeasonsBlocks.STREET_LIGHTS.get().defaultBlockState().setValue(Lights.LIT, true);
        check("street_lights stand on a fence, not on the ground", lights.canSurvive(level, fence.above())
                && !lights.canSurvive(level, spot(46, 34)), "");
        level.setBlock(fence.above(), lights, Block.UPDATE_ALL);
        check("street_lights: no collision, break at once, light " + Lights.STREET_LIGHTS + " when lit",
                level.getBlockState(fence.above()).getCollisionShape(level, fence.above()).isEmpty()
                        && level.getBlockState(fence.above()).getDestroySpeed(level, fence.above()) == 0.0F
                        && level.getBlockState(fence.above()).getLightEmission() == Lights.STREET_LIGHTS, String.valueOf(level.getBlockState(fence.above())));
        level.setBlock(fence, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        check("street_lights pop off with their fence and drop nothing", level.getBlockState(fence.above()).isAir()
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(fence).inflate(2)).isEmpty(), String.valueOf(level.getBlockState(fence.above())));
        final BlockState garland = SeasonsBlocks.STREET_GARLAND.get().defaultBlockState();
        check("street_garland: no collision, breaks at once, drops nothing", garland.getCollisionShape(level, fence).isEmpty()
                && garland.getDestroySpeed(level, fence) == 0.0F && Block.getDrops(garland, level, fence, null).isEmpty()
                && Block.getDrops(lights, level, fence, null).isEmpty(), "");
        // the wand: one per stack, crafted
        final Item wand = SeasonsBlocks.DECORATORS_WAND.get();
        checkEq("the wand stacks to one", new ItemStack(wand).getMaxStackSize(), 1);
        final var recipe = level.getServer().getRecipeManager().byKey(id("decorators_wand"));
        check("recipe colony_seasons:decorators_wand", recipe.isPresent() && recipe.get().value().getResultItem(level.registryAccess()).is(wand), "");
    }

    // ------------------------------------------------------------------ supporter looks (0.4.0, chunk S2)
    /** Every look property the state has is classic (a block placed by hand, from an item, from a blueprint). */
    private static boolean classic(final BlockState state) {
        return (!state.hasProperty(StyleProps.STYLE) || state.getValue(StyleProps.STYLE) == StyleProps.Style.CLASSIC)
                && (!state.hasProperty(StyleProps.FINISH) || state.getValue(StyleProps.FINISH) == StyleProps.Finish.CLASSIC)
                && (!state.hasProperty(StyleProps.SHAPE) || state.getValue(StyleProps.SHAPE) == StyleProps.Shape.CLASSIC);
    }

    /** A styled state drops the plain item, exactly as the Classic one (a look cannot be taken out of a colony). */
    private void styledDrops() {
        final BlockPos at = spot(30, 30);
        int styled = 0;
        final List<String> wrong = new ArrayList<>();
        for (final DeferredBlock<? extends Block> block : SeasonsBlocks.ALL) {
            for (final BlockState state : block.get().getStateDefinition().getPossibleStates()) {
                if (classic(state) || state.hasProperty(LargeStarBlock.HALF) && state.getValue(LargeStarBlock.HALF) == DoubleBlockHalf.UPPER) {
                    continue;
                }
                styled++;
                final List<ItemStack> drops = Block.getDrops(state, level, at, null);
                if (!one(drops, block.get().asItem())) {
                    wrong.add(state + " -> " + drops);
                }
            }
        }
        check("every styled state drops the plain item", styled > 0 && wrong.isEmpty(),
                styled + " styled states" + (wrong.isEmpty() ? "" : ", " + wrong.size() + " wrong, e.g. " + wrong.get(0)));
        final List<String> withLook = new ArrayList<>();
        for (final DeferredBlock<? extends Block> block : SeasonsBlocks.ALL) {
            if (!classic(block.get().defaultBlockState())) {
                withLook.add(name(block));
            }
        }
        check("every default state is Classic", withLook.isEmpty(), withLook.toString());
        checkEq("the look properties of the styled blocks (wreath, ornament leaves, star shape, large star, gifts, crate, lantern post)",
                SeasonsBlocks.WREATH.get().defaultBlockState().hasProperty(StyleProps.STYLE) + " "
                        + SeasonsBlocks.ORNAMENT_LEAVES.get().defaultBlockState().hasProperty(StyleProps.STYLE) + " "
                        + SeasonsBlocks.TREE_STAR.get().defaultBlockState().hasProperty(StyleProps.SHAPE) + " "
                        + SeasonsBlocks.LARGE_STAR.get().defaultBlockState().hasProperty(StyleProps.FINISH) + " "
                        + SeasonsBlocks.GIFT_PILE.get().defaultBlockState().hasProperty(StyleProps.FINISH) + " "
                        + SeasonsBlocks.FIREWORK_CRATE.get().defaultBlockState().hasProperty(StyleProps.FINISH) + " "
                        + SeasonsBlocks.LANTERN_POST.get().defaultBlockState().hasProperty(StyleProps.STYLE),
                "true true true true true true false");
    }

    /** The supporter plaque (0.4.0, S4): no item, nothing dropped, the post's collision, breaks with its support, its block entity. */
    private void supporterPlaque() {
        final Block plaque = SeasonsBlocks.SUPPORTER_PLAQUE.get();
        final var registries = level.registryAccess();
        final BlockPos at = spot(48, 10);
        level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        for (final Direction facing : Direction.Plane.HORIZONTAL) {
            level.setBlock(at, plaque.defaultBlockState().setValue(SupporterPlaqueBlock.FACING, facing), Block.UPDATE_ALL);
            final BlockState placed = level.getBlockState(at);
            final var collision = placed.getCollisionShape(level, at).bounds();
            final var outline = placed.getShape(level, at).bounds();
            // the post only: 2 x 6 x 2 px; the outline is the board and the post, 14 px along the board
            check("supporter_plaque facing " + facing + ": collision at the post only, outline the whole board",
                    placed.is(plaque) && Math.abs(collision.getXsize() - 2 / 16.0) < 1e-6 && Math.abs(collision.getZsize() - 2 / 16.0) < 1e-6
                            && Math.abs(collision.getYsize() - 6 / 16.0) < 1e-6
                            && Math.abs((facing.getAxis() == Direction.Axis.Z ? outline.getXsize() : outline.getZsize()) - 14 / 16.0) < 1e-6
                            && Math.abs(outline.getYsize() - 1.0) < 1e-6, "collision " + collision + ", outline " + outline);
        }
        final BlockState state = plaque.defaultBlockState().setValue(SupporterPlaqueBlock.FACING, Direction.EAST);
        level.setBlock(at, state, Block.UPDATE_ALL);
        check("supporter_plaque: nothing dropped, nothing on pick-block", Block.getDrops(state, level, at, null).isEmpty()
                && plaque.getCloneItemStack(level, at, state).isEmpty(), Block.getDrops(state, level, at, null).toString());
        check("supporter_plaque: has a block entity of its own type", SupporterPlaqueBlockEntity.class.isInstance(level.getBlockEntity(at))
                && SeasonsBlocks.SUPPORTER_PLAQUE_ENTITY.get().isValid(state)
                && !SeasonsBlocks.SUPPORTER_PLAQUE_ENTITY.get().isValid(SeasonsBlocks.GIFT_PILE.get().defaultBlockState()), String.valueOf(level.getBlockEntity(at)));
        if (level.getBlockEntity(at) instanceof SupporterPlaqueBlockEntity be) {
            checkEq("supporter_plaque: new plaque has no name", be.getName(), "");
            checkEq("supporter_plaque: the name is cleaned when set (illegal characters dropped, 16 at most)",
                    SupporterPlaqueBlockEntity.clean("Ab c!?_9-" + (char) 233 + "Z".repeat(16)), "Abc_9" + "Z".repeat(11));
            check("supporter_plaque: a name is set and reported as changed once", be.setName("Test_Owner_1") && !be.setName("Test_Owner_1")
                    && be.getName().equals("Test_Owner_1"), be.getName());
            final CompoundTag tag = be.saveWithFullMetadata(registries);
            checkEq("supporter_plaque saved id", tag.getString("id"), NS + ":supporter_plaque");
            final BlockEntity back = BlockEntity.loadStatic(at, state, tag, registries);
            check("supporter_plaque NBT round trip", back instanceof SupporterPlaqueBlockEntity b && b.getName().equals("Test_Owner_1"),
                    back instanceof SupporterPlaqueBlockEntity b ? b.getName() : String.valueOf(back));
            final CompoundTag dirty = tag.copy();
            dirty.putString("name", "x y<z>/" + "Q".repeat(40));
            final BlockEntity cleaned = BlockEntity.loadStatic(at, state, dirty, registries);
            check("supporter_plaque: a bad name in a save is cleaned on load", cleaned instanceof SupporterPlaqueBlockEntity b
                    && b.getName().equals("xyz" + "Q".repeat(13)), cleaned instanceof SupporterPlaqueBlockEntity b ? b.getName() : String.valueOf(cleaned));
            final CompoundTag update = be.getUpdateTag(registries);
            final SupporterPlaqueBlockEntity client = new SupporterPlaqueBlockEntity(at, state);
            client.handleUpdateTag(update, registries);                        // what a client does with the chunk's tag
            final var packet = be.getUpdatePacket();
            check("supporter_plaque: the update tag and packet carry the name", update.getString("name").equals("Test_Owner_1")
                    && client.getName().equals("Test_Owner_1") && packet instanceof net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket d
                    && d.getTag().getString("name").equals("Test_Owner_1"), update.toString());
        } else {
            check("supporter_plaque block entity", false, String.valueOf(level.getBlockEntity(at)));
        }
        // stands like a sign: the block below goes, the plaque goes with it and nothing is dropped
        level.setBlock(at.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        check("supporter_plaque breaks with the block it stands on, and drops nothing", level.getBlockState(at).isAir()
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2.0)).isEmpty(), String.valueOf(level.getBlockState(at)));
        check("supporter_plaque cannot stand on air", !state.canSurvive(level, at), "");
    }

    /** The festival needles (0.4.0): a Mantle tree's spruce leaves, no item, the drops and tags of the leaves they stand for. */
    private void festivalNeedles() {
        final Block needles = SeasonsBlocks.FESTIVAL_NEEDLES.get();
        check("festival_needles: no item, in no list", BuiltInRegistries.ITEM.getOptional(id("festival_needles")).isEmpty()
                && needles.asItem() == Items.AIR && SeasonsBlocks.ALL.stream().noneMatch(d -> d == SeasonsBlocks.FESTIVAL_NEEDLES), "");
        checkEq("festival_needles: its one property, classic by default", needles.defaultBlockState().getProperties().size() + " "
                + needles.defaultBlockState().getValue(StyleProps.FINISH).getSerializedName(), "1 classic");
        final BlockPos at = spot(12, 32);
        level.setBlock(at, needles.defaultBlockState().setValue(StyleProps.FINISH, StyleProps.Finish.MANTLE), Block.UPDATE_ALL);
        final BlockState placed = level.getBlockState(at);
        check("festival_needles: set in the world", placed.is(needles) && placed.getValue(StyleProps.FINISH) == StyleProps.Finish.MANTLE,
                placed.toString());
        check("festival_needles: full leaf cube", placed.isCollisionShapeFullBlock(level, at), "collision is the whole block");
        check("festival_needles: leaves tags", placed.is(BlockTags.LEAVES) && placed.is(BlockTags.MINEABLE_WITH_HOE),
                "#minecraft:leaves and #minecraft:mineable/hoe");
        check("festival_needles: never decays", !placed.isRandomlyTicking() && !placed.hasProperty(BlockStateProperties.DISTANCE)
                && !placed.hasProperty(BlockStateProperties.PERSISTENT) && !placed.hasProperty(BlockStateProperties.WATERLOGGED),
                placed.getProperties().toString());
        check("festival_needles: pick-block gives spruce leaves", needles.getCloneItemStack(level, at, placed).is(Items.SPRUCE_LEAVES), "");
        // cosmetic only: fire, lava and pistons treat a Mantle tree's needles as the Classic tree's spruce leaves
        final BlockState spruce = Blocks.SPRUCE_LEAVES.defaultBlockState();
        check("festival_needles: burns, catches lava and breaks on a piston like spruce leaves",
                placed.isFlammable(level, at, Direction.UP) && placed.getFlammability(level, at, Direction.UP) == spruce.getFlammability(level, at, Direction.UP)
                        && placed.getFireSpreadSpeed(level, at, Direction.UP) == spruce.getFireSpreadSpeed(level, at, Direction.UP)
                        && placed.ignitedByLava() == spruce.ignitedByLava() && placed.getPistonPushReaction() == spruce.getPistonPushReaction(),
                "flammability " + placed.getFlammability(level, at, Direction.UP) + "/" + spruce.getFlammability(level, at, Direction.UP)
                        + ", spread " + placed.getFireSpreadSpeed(level, at, Direction.UP) + "/" + spruce.getFireSpreadSpeed(level, at, Direction.UP)
                        + ", lava " + placed.ignitedByLava() + ", piston " + placed.getPistonPushReaction() + "/" + spruce.getPistonPushReaction());
        final ItemStack shears = new ItemStack(Items.SHEARS);
        final ItemStack silk = new ItemStack(Items.DIAMOND_HOE);
        silk.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        for (final StyleProps.Finish finish : StyleProps.Finish.values()) {
            final BlockState state = needles.defaultBlockState().setValue(StyleProps.FINISH, finish);
            final List<ItemStack> byHand = Block.getDrops(state, level, at, null, player, ItemStack.EMPTY);
            final List<ItemStack> sheared = Block.getDrops(state, level, at, null, player, shears);
            final List<ItemStack> silky = Block.getDrops(state, level, at, null, player, silk);
            check("festival_needles[" + finish.getSerializedName() + "]: spruce leaves to shears and to silk touch, nothing by hand",
                    byHand.isEmpty() && one(sheared, Items.SPRUCE_LEAVES) && one(silky, Items.SPRUCE_LEAVES),
                    "hand " + byHand + ", shears " + sheared + ", silk touch " + silky);
        }
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static boolean one(final List<ItemStack> drops, final Item item) {
        return drops.size() == 1 && drops.get(0).is(item) && drops.get(0).getCount() == 1;
    }

    // ------------------------------------------------------------------ drops through the loot tables
    private void drops() {
        final BlockPos at = spot(30, 30);
        for (final DeferredBlock<? extends Block> block : SeasonsBlocks.ALL) {
            final List<ItemStack> drops = Block.getDrops(block.get().defaultBlockState(), level, at, null);
            check("drops itself: " + name(block), drops.size() == 1 && drops.get(0).is(block.get().asItem()) && drops.get(0).getCount() == 1,
                    drops.toString());
        }
        final List<ItemStack> top = Block.getDrops(SeasonsBlocks.LARGE_STAR.get().defaultBlockState()
                .setValue(LargeStarBlock.HALF, DoubleBlockHalf.UPPER), level, at, null);
        check("large_star upper half drops nothing", top.isEmpty(), top.toString());
    }

    // ------------------------------------------------------------------ block entities
    private void blockEntities() {
        final var registries = level.registryAccess();
        final BlockPos pile = spot(24, 20);
        use(SeasonsBlocks.GIFT_PILE_ITEM.get(), pile.below(), Direction.UP, 0, 60);
        final BlockState pileState = level.getBlockState(pile);
        check("gift_pile block entity type lists the block", SeasonsBlocks.GIFT_PILE_ENTITY.get().isValid(pileState)
                && !SeasonsBlocks.GIFT_PILE_ENTITY.get().isValid(SeasonsBlocks.FESTIVAL_MARKER.get().defaultBlockState()), "own type");
        if (level.getBlockEntity(pile) instanceof GiftPileBlockEntity be) {
            checkEq("new gift pile is empty", be.getStock() + " " + be.takenOn(), "0 {}");
            final UUID a = UUID.fromString("00000000-0000-4000-8000-00000000000a");
            final UUID b = UUID.fromString("00000000-0000-4000-8000-00000000000b");
            be.setStock(7);
            be.markTaken(a, 20811L);
            be.markTaken(b, 20812L);
            final CompoundTag tag = be.saveWithFullMetadata(registries);
            final BlockEntity back = BlockEntity.loadStatic(pile, pileState, tag, registries);
            check("gift_pile NBT round trip", back instanceof GiftPileBlockEntity g && g.getStock() == 7
                    && Long.valueOf(20811L).equals(g.dayTakenBy(a)) && Long.valueOf(20812L).equals(g.dayTakenBy(b)) && g.takenOn().size() == 2,
                    back instanceof GiftPileBlockEntity g ? "stock " + g.getStock() + ", taken " + g.takenOn() : String.valueOf(back));
            checkEq("gift_pile saved id", tag.getString("id"), NS + ":gift_pile");
        } else {
            check("gift_pile block entity", false, String.valueOf(level.getBlockEntity(pile)));
        }
        level.setBlock(pile, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

        final BlockPos mark = spot(27, 20);
        use(SeasonsBlocks.FESTIVAL_MARKER_ITEM.get(), mark.below(), Direction.UP, 0, 60);
        final BlockState markState = level.getBlockState(mark);
        if (level.getBlockEntity(mark) instanceof FestivalMarkerBlockEntity be) {
            be.setColonyId(42);
            final CompoundTag tag = be.saveWithFullMetadata(registries);
            final BlockEntity back = BlockEntity.loadStatic(mark, markState, tag, registries);
            check("festival_marker NBT round trip", back instanceof FestivalMarkerBlockEntity m && m.getColonyId() == 42
                    && player.getUUID().equals(m.getPlacedBy()),
                    back instanceof FestivalMarkerBlockEntity m ? m.getPlacedBy() + ", colony " + m.getColonyId() : String.valueOf(back));
            checkEq("festival_marker saved id", tag.getString("id"), NS + ":festival_marker");
            final CompoundTag empty = new FestivalMarkerBlockEntity(mark, markState).saveWithFullMetadata(registries);
            final BlockEntity none = BlockEntity.loadStatic(mark, markState, empty, registries);
            check("festival_marker without a placer reads back", none instanceof FestivalMarkerBlockEntity m && m.getPlacedBy() == null
                    && m.getColonyId() == FestivalMarkerBlockEntity.NO_COLONY, String.valueOf(empty));
        } else {
            check("festival_marker block entity", false, String.valueOf(level.getBlockEntity(mark)));
        }
        level.setBlock(mark, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    // ------------------------------------------------------------------ light
    private static Map<DeferredBlock<? extends Block>, Integer> lights() {
        final Map<DeferredBlock<? extends Block>, Integer> m = new LinkedHashMap<>();
        m.put(SeasonsBlocks.LANTERN_STRING, Lights.LANTERN_STRING);
        m.put(SeasonsBlocks.FAIRY_LIGHTS, Lights.FAIRY_LIGHTS);
        m.put(SeasonsBlocks.ORNAMENT_LEAVES, Lights.ORNAMENT_LEAVES);
        m.put(SeasonsBlocks.TINSEL_LEAVES, Lights.TINSEL_LEAVES);
        m.put(SeasonsBlocks.TREE_STAR, Lights.TREE_STAR);
        m.put(SeasonsBlocks.LARGE_STAR, Lights.LARGE_STAR);
        return m;
    }

    private void lightInState() {
        for (final var e : lights().entrySet()) {
            final BlockState off = e.getKey().get().defaultBlockState();
            check("off by default, no light: " + name(e.getKey()), !off.getValue(Lights.LIT) && off.getLightEmission() == 0,
                    "light " + off.getLightEmission());
            checkEq("light when lit: " + name(e.getKey()), off.setValue(Lights.LIT, true).getLightEmission(), e.getValue());
        }
        for (final DeferredBlock<? extends Block> b : List.of(SeasonsBlocks.WREATH, SeasonsBlocks.GARLAND, SeasonsBlocks.GIFT_PILE,
                SeasonsBlocks.FIREWORK_CRATE, SeasonsBlocks.FESTIVAL_MARKER)) {
            check("no light and no lit property: " + name(b), !b.get().defaultBlockState().hasProperty(Lights.LIT)
                    && b.get().defaultBlockState().getLightEmission() == 0, b.get().defaultBlockState().toString());
        }
    }

    /** Puts each light out lit, 12 blocks apart (so no other light reaches one at its own level), on a wall where needed. */
    private void setOutLights() {
        int i = 0;
        for (final var e : lights().entrySet()) {
            final BlockPos at = origin.offset(4 + 12 * (i % 3), 1, 40 + 12 * (i / 3));
            BlockState state = e.getKey().get().defaultBlockState().setValue(Lights.LIT, true);
            if (state.hasProperty(HorizontalDirectionalBlock.FACING)) {
                level.setBlock(at.south(), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
                state = state.setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
            }
            level.setBlock(at, state, Block.UPDATE_ALL);
            if (state.hasProperty(LargeStarBlock.HALF)) {
                level.setBlock(at.above(), state.setValue(LargeStarBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
            }
            lightSpots.put(at, e.getValue());
            i++;
        }
    }

    private void lightsOnThenSwitchOff() {
        for (final var e : lightSpots.entrySet()) {
            final BlockPos at = e.getKey();
            final BlockState state = level.getBlockState(at);
            final String what = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            checkEq("world block light when lit: " + what, level.getBrightness(LightLayer.BLOCK, at), e.getValue());
            final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false);
            // something in the hand: no switch (that click places or uses the item)
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(state.getBlock().asItem()));
            final InteractionResult full = state.useWithoutItem(level, player, hit);
            check("a full hand does not switch: " + what, !full.consumesAction() && level.getBlockState(at).getValue(Lights.LIT), full.toString());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            final InteractionResult empty = level.getBlockState(at).useWithoutItem(level, player, hit);
            check("an empty hand switches it off: " + what, empty.consumesAction() && !level.getBlockState(at).getValue(Lights.LIT),
                    empty + " -> " + level.getBlockState(at));
        }
    }

    private void lightsOff() {
        for (final var e : lightSpots.entrySet()) {
            final BlockPos at = e.getKey();
            final String what = BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).getPath();
            checkEq("world block light when off: " + what, level.getBrightness(LightLayer.BLOCK, at), 0);
        }
    }
}
