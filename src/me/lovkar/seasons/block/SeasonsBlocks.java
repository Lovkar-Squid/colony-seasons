package me.lovkar.seasons.block;

import me.lovkar.seasons.ColonySeasons;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The decoration blocks of chunk S2 (design 3.1), their items, the three block entity types and the mod's creative
 * tab. The blocks and items go into {@link ColonySeasons#BLOCKS} and {@link ColonySeasons#ITEMS}; the tab has its own
 * register here, hooked to the mod bus by {@link #register}.
 *
 * <p>The ids are fixed: the tree pieces, the Decorator and the ledger of later chunks name them. Textures, models and
 * blockstates come from tools/textures/*.py; loot tables, recipes and tags from tools/gen_blockdata.py.</p>
 */
public final class SeasonsBlocks {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ColonySeasons.MODID);

    // ---- on a wall face: no collision, break at once, pop off with the wall behind
    public static final DeferredBlock<WallDecorationBlock> WREATH = ColonySeasons.BLOCKS.register("wreath",
            () -> new WallDecorationBlock(wall(SoundType.GRASS, MapColor.PLANT)));
    public static final DeferredBlock<WallDecorationBlock> GARLAND = ColonySeasons.BLOCKS.register("garland",
            () -> new WallDecorationBlock(wall(SoundType.GRASS, MapColor.PLANT)));
    public static final DeferredBlock<LanternStringBlock> LANTERN_STRING = ColonySeasons.BLOCKS.register("lantern_string",
            () -> new LanternStringBlock(wall(SoundType.WOOL, MapColor.COLOR_ORANGE).lightLevel(Lights.whenLit(Lights.LANTERN_STRING))));
    public static final DeferredBlock<LitWallDecorationBlock> FAIRY_LIGHTS = ColonySeasons.BLOCKS.register("fairy_lights",
            () -> new LitWallDecorationBlock(wall(SoundType.CHAIN, MapColor.COLOR_GRAY).lightLevel(Lights.whenLit(Lights.FAIRY_LIGHTS))));

    // ---- the tree pieces
    public static final DeferredBlock<OrnamentLeavesBlock> ORNAMENT_LEAVES = ColonySeasons.BLOCKS.register("ornament_leaves",
            () -> new OrnamentLeavesBlock(leaves().lightLevel(Lights.whenLit(Lights.ORNAMENT_LEAVES))));
    public static final DeferredBlock<OrnamentLeavesBlock> TINSEL_LEAVES = ColonySeasons.BLOCKS.register("tinsel_leaves",
            () -> new OrnamentLeavesBlock(leaves().lightLevel(Lights.whenLit(Lights.TINSEL_LEAVES))));
    public static final DeferredBlock<TreeStarBlock> TREE_STAR = ColonySeasons.BLOCKS.register("tree_star",
            () -> new TreeStarBlock(star().lightLevel(Lights.whenLit(Lights.TREE_STAR))));
    public static final DeferredBlock<LargeStarBlock> LARGE_STAR = ColonySeasons.BLOCKS.register("large_star",
            () -> new LargeStarBlock(star().lightLevel(Lights.whenLit(Lights.LARGE_STAR))));
    /**
     * The festival tree's trunk (S10c): a spruce log to look at, in no log tag, so MineColonies' Forester never cuts the
     * tree. No item, no recipe and not in {@link #ALL}: only the Decorator places it, and it drops a spruce log.
     */
    public static final DeferredBlock<FestivalTrunkBlock> FESTIVAL_TRUNK = ColonySeasons.BLOCKS.register("festival_trunk",
            () -> new FestivalTrunkBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_LOG)));
    /**
     * The festival tree's needles in a supporter look (0.4.0, S2): the Decorator puts it in place of the tree's spruce
     * leaves in a Mantle colony. No item, no recipe and not in {@link #ALL}; it costs and drops spruce leaves. The same
     * properties as the ornament leaves (a full leaf cube with collision, no light of its own), and like the spruce
     * leaves it stands for it catches fire from lava and a piston breaks it (cosmetic only: a Mantle tree behaves as a
     * Classic one; its flammability is in {@link FestivalNeedlesBlock}).
     */
    public static final DeferredBlock<FestivalNeedlesBlock> FESTIVAL_NEEDLES = ColonySeasons.BLOCKS.register("festival_needles",
            () -> new FestivalNeedlesBlock(leaves().ignitedByLava().pushReaction(PushReaction.DESTROY)));

    /**
     * The supporter plaque (0.4.0, S4): the Decorator puts it beside the festival tree of a Titan colony whose plaque is
     * on. No item, no recipe and not in {@link #ALL}; it drops nothing ({@code noLootTable()}). It stands like a sign
     * (breaks at once and with its support) and has collision at its post only.
     */
    public static final DeferredBlock<SupporterPlaqueBlock> SUPPORTER_PLAQUE = ColonySeasons.BLOCKS.register("supporter_plaque",
            () -> new SupporterPlaqueBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.0F)
                    .sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.DESTROY).noLootTable()));

    // ---- on the square
    public static final DeferredBlock<GiftPileBlock> GIFT_PILE = ColonySeasons.BLOCKS.register("gift_pile",
            () -> new GiftPileBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(0.5F)
                    .sound(SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<FireworkCrateBlock> FIREWORK_CRATE = ColonySeasons.BLOCKS.register("firework_crate",
            () -> new FireworkCrateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<FestivalMarkerBlock> FESTIVAL_MARKER = ColonySeasons.BLOCKS.register("festival_marker",
            () -> new FestivalMarkerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.5F)
                    .sound(SoundType.WOOD).noCollission().noOcclusion().pushReaction(PushReaction.DESTROY)));

    // ---- the storeroom's dressing (S10g, docs/storage-look-design.md, variant A): placed only by the Decorator, for free.
    // Block only: no item, no recipe, no loot table (noLootTable: they drop nothing) and not in ALL; no collision, break
    // at once, stand on the barrel below them like a carpet (StoragePieceBlock).
    public static final DeferredBlock<StorageBoxBlock> STORAGE_BOX = ColonySeasons.BLOCKS.register("storage_box",
            () -> new StorageBoxBlock(storagePiece(SoundType.WOOD, MapColor.WOOD).noLootTable()));
    public static final DeferredBlock<StorageCoilBlock> STORAGE_COIL = ColonySeasons.BLOCKS.register("storage_coil",
            () -> new StorageCoilBlock(storagePiece(SoundType.GRASS, MapColor.PLANT).noLootTable()));

    // ---- the street pieces (0.2.0, Q11): the Decorator puts them on the spots the player marks with his wand; players
    // may craft and place them by hand too. They have collision (a spot the player chose, the owner's answer of 20 Nov
    // 2026) and are not "solid" (forceSolidOff), so a dirt path under them stays a dirt path.
    public static final DeferredBlock<SnowmanBlock> SNOWMAN = ColonySeasons.BLOCKS.register("snowman",
            () -> new SnowmanBlock(snowman()));
    public static final DeferredBlock<SnowmanBlock> SNOWMAN_B = ColonySeasons.BLOCKS.register("snowman_b",
            () -> new SnowmanBlock(snowman()));
    public static final DeferredBlock<LanternPostBlock> LANTERN_POST = ColonySeasons.BLOCKS.register("lantern_post",
            () -> new LanternPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.0F)
                    .sound(SoundType.LANTERN).noOcclusion().forceSolidOff().pushReaction(PushReaction.DESTROY)
                    .lightLevel(LanternPostBlock::light)));
    // block only, placed by the Decorator for free (no item, no recipe, noLootTable: they drop nothing), not in ALL: the
    // garland across a street between two marked posts, and the thin lights on fences (decorator.streetLights)
    public static final DeferredBlock<StreetGarlandBlock> STREET_GARLAND = ColonySeasons.BLOCKS.register("street_garland",
            () -> new StreetGarlandBlock(wall(SoundType.GRASS, MapColor.PLANT).noLootTable()));
    public static final DeferredBlock<StreetLightsBlock> STREET_LIGHTS = ColonySeasons.BLOCKS.register("street_lights",
            () -> new StreetLightsBlock(wall(SoundType.CHAIN, MapColor.COLOR_GRAY).lightLevel(Lights.whenLit(Lights.STREET_LIGHTS)).noLootTable()));

    /** Every decoration block with an item, in creative-tab order. */
    public static final List<DeferredBlock<? extends Block>> ALL = List.of(WREATH, GARLAND, LANTERN_STRING, FAIRY_LIGHTS,
            ORNAMENT_LEAVES, TINSEL_LEAVES, TREE_STAR, LARGE_STAR, GIFT_PILE, FIREWORK_CRATE, FESTIVAL_MARKER, SNOWMAN, SNOWMAN_B,
            LANTERN_POST);
    /** The street pieces with an item (Q11): the two snowmen and the lantern post. */
    public static final List<DeferredBlock<? extends Block>> STREET = List.of(SNOWMAN, SNOWMAN_B, LANTERN_POST);
    /** The wall blocks (no collision, instant break, support behind). */
    public static final List<DeferredBlock<? extends WallDecorationBlock>> WALL = List.of(WREATH, GARLAND, LANTERN_STRING, FAIRY_LIGHTS);

    public static final DeferredItem<BlockItem> WREATH_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(WREATH);
    public static final DeferredItem<BlockItem> GARLAND_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(GARLAND);
    public static final DeferredItem<BlockItem> LANTERN_STRING_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(LANTERN_STRING);
    public static final DeferredItem<BlockItem> FAIRY_LIGHTS_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(FAIRY_LIGHTS);
    public static final DeferredItem<BlockItem> ORNAMENT_LEAVES_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(ORNAMENT_LEAVES);
    public static final DeferredItem<BlockItem> TINSEL_LEAVES_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(TINSEL_LEAVES);
    public static final DeferredItem<BlockItem> TREE_STAR_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(TREE_STAR);
    public static final DeferredItem<BlockItem> LARGE_STAR_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(LARGE_STAR);
    public static final DeferredItem<BlockItem> GIFT_PILE_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(GIFT_PILE);
    public static final DeferredItem<BlockItem> FIREWORK_CRATE_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(FIREWORK_CRATE);
    public static final DeferredItem<BlockItem> FESTIVAL_MARKER_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(FESTIVAL_MARKER);
    public static final DeferredItem<BlockItem> SNOWMAN_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(SNOWMAN);
    public static final DeferredItem<BlockItem> SNOWMAN_B_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(SNOWMAN_B);
    public static final DeferredItem<BlockItem> LANTERN_POST_ITEM = ColonySeasons.ITEMS.registerSimpleBlockItem(LANTERN_POST);

    /** Every decoration item, in creative-tab order (the same order as {@link #ALL}). */
    public static final List<DeferredItem<BlockItem>> ITEMS = List.of(WREATH_ITEM, GARLAND_ITEM, LANTERN_STRING_ITEM,
            FAIRY_LIGHTS_ITEM, ORNAMENT_LEAVES_ITEM, TINSEL_LEAVES_ITEM, TREE_STAR_ITEM, LARGE_STAR_ITEM, GIFT_PILE_ITEM,
            FIREWORK_CRATE_ITEM, FESTIVAL_MARKER_ITEM, SNOWMAN_ITEM, SNOWMAN_B_ITEM, LANTERN_POST_ITEM);

    /**
     * The Decorator's wand (0.2.0, Q11): the player marks spots round the colony with it and picks what goes there
     * ({@link me.lovkar.seasons.item.DecoratorWandItem}). One per stack; in the creative tab after the decorations.
     */
    public static final DeferredItem<me.lovkar.seasons.item.DecoratorWandItem> DECORATORS_WAND = ColonySeasons.ITEMS.register("decorators_wand",
            () -> new me.lovkar.seasons.item.DecoratorWandItem(new net.minecraft.world.item.Item.Properties().stacksTo(1)));

    // ---- block entities: each type lists exactly its own block
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GiftPileBlockEntity>> GIFT_PILE_ENTITY =
            ColonySeasons.BLOCK_ENTITIES.register("gift_pile",
                    () -> BlockEntityType.Builder.of(GiftPileBlockEntity::new, GIFT_PILE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SupporterPlaqueBlockEntity>> SUPPORTER_PLAQUE_ENTITY =
            ColonySeasons.BLOCK_ENTITIES.register("supporter_plaque",
                    () -> BlockEntityType.Builder.of(SupporterPlaqueBlockEntity::new, SUPPORTER_PLAQUE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FestivalMarkerBlockEntity>> FESTIVAL_MARKER_ENTITY =
            ColonySeasons.BLOCK_ENTITIES.register("festival_marker",
                    () -> BlockEntityType.Builder.of(FestivalMarkerBlockEntity::new, FESTIVAL_MARKER.get()).build(null));

    /** The mod's own creative tab, "Colony Seasons" (id colony_seasons:main), listing {@link #ITEMS}; later chunks add theirs. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.colony_seasons"))
                    .icon(() -> new ItemStack(WREATH_ITEM.get()))
                    .displayItems((parameters, output) -> {
                        ITEMS.forEach(item -> output.accept(item.get()));
                        output.accept(DECORATORS_WAND.get());
                    })
                    .build());

    private SeasonsBlocks() {
    }

    /** Called once from the mod constructor: loads the registrations above and hooks the tab register to the mod bus. */
    public static void register(final IEventBus modEventBus) {
        TABS.register(modEventBus);
    }

    private static BlockBehaviour.Properties wall(final SoundType sound, final MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).noCollission().instabreak().noOcclusion()
                .sound(sound).pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties snowman() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(0.4F).sound(SoundType.SNOW).noOcclusion()
                .forceSolidOff().pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties storagePiece(final SoundType sound, final MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).noCollission().instabreak().noOcclusion()
                .sound(sound).pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties leaves() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).strength(0.2F).sound(SoundType.GRASS).noOcclusion()
                .isValidSpawn((state, level, pos, type) -> false).isSuffocating((state, level, pos) -> false)
                .isViewBlocking((state, level, pos) -> false).isRedstoneConductor((state, level, pos) -> false);
    }

    private static BlockBehaviour.Properties star() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(0.3F).sound(SoundType.METAL)
                .noCollission().noOcclusion().pushReaction(PushReaction.DESTROY);
    }
}
