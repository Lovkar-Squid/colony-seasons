package me.lovkar.seasons.csstyles;

import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.block.GiftPileBlockEntity;
import me.lovkar.seasons.block.LargeStarBlock;
import me.lovkar.seasons.block.Lights;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.StyleProps;
import me.lovkar.seasons.block.SupporterPlaqueBlock;
import me.lovkar.seasons.block.SupporterPlaqueBlockEntity;
import me.lovkar.seasons.block.FestivalMarkerBlock;
import me.lovkar.seasons.calendar.CalendarManager;
import me.lovkar.seasons.calendar.DateSource;
import me.lovkar.seasons.colony.DecoratorModules;
import me.lovkar.seasons.decor.DecorEvents;
import me.lovkar.seasons.decor.DecorLedger;
import me.lovkar.seasons.decor.DecorPlacer;
import me.lovkar.seasons.decor.DecorWork;
import me.lovkar.seasons.decor.PieceLoader;
import me.lovkar.seasons.decor.StyleSweep;
import me.lovkar.seasons.styles.Choice;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.StyleRules;
import me.lovkar.seasons.styles.Styles;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The csstyles modes of chunk S2 (0.4.0): the supporter looks on the blocks, on the hand-built colony of
 * {@link CsStyles} (owner a fake player listed as Titan in the probe's own made-up listing, supporterLooks on, the date
 * fixed inside the decorating window so the decor sweep keeps the groups). The groups are put up through
 * {@link DecorPlacer#place} like the Decorator's: a building's (the first Workshop's wall), the square's (a small tree
 * at a registered marker) and a seasonal touch (a kind that is never styled). What each look must give is written out
 * here from build plan 3.2 by hand ({@link #expected}), not taken from the mod's own rules.
 * <ul>
 *   <li>{@code place}: {@link Styles#apply} on every state of every styled block for every look of the table (and
 *       unknown ids): it keeps every other property, and a look then another gives the other's state (so a look and
 *       back to Classic gives the state back); then four looks one after another (Gold with star 2, palette 2 with
 *       star 1, Classic, Mantle): each piece goes up in the look (Classic exactly as before 0.4.0; Mantle's tree has
 *       festival needles), the ledger lists exactly what stands, the pieces cost the same items as Classic, the touch
 *       stays Classic, a wreath a player put up by hand stays Classic and unlisted, the sweep finds nothing to change
 *       afterwards, and the take-down hands back the items it took and leaves nothing;</li>
 *   <li>{@code restyle}: the same pieces (and many ornament leaves, so the sweep needs several ticks) put up Classic,
 *       some lit, a gift pile with stock, one wreath of the second Workshop in a far chunk that is then let go; Gold
 *       chosen in the Style tab's server path: every loaded piece restyled, at most 32 blocks a tick, lit kept, paid kept,
 *       the gift pile's block entity kept, both halves of the large star alike, the ledger equal to the world, the far
 *       wreath waiting and the tab counting it; the far chunk loaded again: done after the retry; Mantle: the needles;
 *       the owner's tier gone: Classic; back: Mantle again; supporterLooks off: Classic; on: Mantle; the wreath put up by
 *       hand untouched throughout; the take-down removes every styled block and hands back what was paid.</li>
 *   <li>{@code plaque} (chunk S4, the Titan plaque, plan section 4): a Titan colony that never chose gets a plaque beside
 *       its tree at the festival marker (one cell beyond the piece, facing the marker's way), the owner's account name in its
 *       block entity and in the client's update tag, listed in the square's group, and a row of its own in the styles file;
 *       no plaque with the owner not a Titan, with supporterLooks off or with the plaque switched off; the owner's tier
 *       gone (no choice ever saved) and the plaque switched off in the Style tab's server path: the sweep takes it down by
 *       the exact-state rule, the tree stays; the tier back or the plaque switched on: a visit puts it up again (the
 *       square is a place to go to again); an occupied cell does not block the tree (the plan of a soft plaque cell that is
 *       taken equals the plan without it) and is never touched; a change of the owner's account name is refreshed on the
 *       board by the sweep; the plaque goes with the square at take-down.</li>
 * </ul>
 */
final class StyleBlocks {
    /** Inside the winter decorating window (the decor sweep keeps groups while it is open). */
    private static final LocalDate DECOR_DAY = LocalDate.of(2026, 12, 10);
    private static final String FESTIVAL = SeasonsConfig.WINTER_FESTIVAL;
    /** The far wreath of the restyle mode: a chunk the probe lets go (as csfullcycle H10). */
    private static final BlockPos FAR = new BlockPos(3000, 0, 8);

    private final CsStyles p;

    private DecorLedger.Owner building;
    private DecorLedger.Owner building2;
    private DecorLedger.Owner square;
    private DecorLedger.Owner touches;
    private BlockPos marker;
    private BlockPos handPos;
    private BlockState handState;
    private BlockPos farPos;
    private BlockPos giftPos;
    private BlockPos starLower;
    private GiftPileBlockEntity giftEntity;

    /** Every cell the probe put up, with the Classic state it was planned in (normalised), by group. */
    private final Map<BlockPos, BlockState> classic = new LinkedHashMap<>();
    /** Cells switched on before a restyle (their light must survive it). */
    private final Set<BlockPos> lit = new LinkedHashSet<>();
    /** Paid flags of the ledger before the restyles. */
    private final Map<BlockPos, Boolean> paidBefore = new HashMap<>();
    /** Items the stock handed out for the groups up now. */
    private final Recording stock = new Recording();

    StyleBlocks(final CsStyles p) {
        this.p = p;
    }

    // ================================================================ helpers

    /** A stock that hands out every item and keeps what it gave and what came back. */
    private static final class Recording implements DecorPlacer.Stock {
        final Map<String, Integer> taken = new TreeMap<>();
        final Map<String, Integer> given = new TreeMap<>();

        @Override
        public boolean take(final Item item) {
            taken.merge(BuiltInRegistries.ITEM.getKey(item).toString(), 1, Integer::sum);
            return true;
        }

        @Override
        public void give(final ItemStack stack) {
            given.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
        }

        void clear() {
            taken.clear();
            given.clear();
        }
    }

    private DecorLedger ledger() {
        return DecorLedger.get(p.level);
    }

    private int id() {
        return p.colony.getID();
    }

    private static String name(final BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    private static void setDate(final net.minecraft.server.MinecraftServer server) {
        CalendarManager.setDateSource(DateSource.fixed(DECOR_DAY));
        CalendarManager.refresh(server);
    }

    /** The look as build plan 3.2 says it lands on a Classic state, written out here by hand. */
    static BlockState expected(final BlockState classicState, final String style, final String star) {
        if (classicState.is(Blocks.SPRUCE_LEAVES)) {
            return "mantle".equals(style) || "gold".equals(style)
                    ? SeasonsBlocks.FESTIVAL_NEEDLES.get().defaultBlockState().setValue(StyleProps.FINISH,
                            "gold".equals(style) ? StyleProps.Finish.GOLD : StyleProps.Finish.MANTLE)
                    : classicState;
        }
        BlockState s = classicState;
        if (s.hasProperty(StyleProps.STYLE)) {
            s = s.setValue(StyleProps.STYLE, StyleProps.Style.valueOf(style.toUpperCase(Locale.ROOT)));
        }
        if (s.hasProperty(StyleProps.FINISH)) {
            s = s.setValue(StyleProps.FINISH, "gold".equals(style) ? StyleProps.Finish.GOLD
                    : "mantle".equals(style) ? StyleProps.Finish.MANTLE : StyleProps.Finish.CLASSIC);
        }
        if (s.hasProperty(StyleProps.SHAPE)) {
            s = s.setValue(StyleProps.SHAPE, "mantle".equals(style) ? StyleProps.Shape.SIGNAL : StyleProps.Shape.valueOf(star.toUpperCase(Locale.ROOT)));
        }
        return s;
    }

    /** The state a cell must show in this look (lit if the probe switched it on). */
    private BlockState wanted(final BlockPos pos, final String style, final String star) {
        BlockState c = classic.get(pos);
        if (lit.contains(pos) && c.hasProperty(Lights.LIT)) {
            c = c.setValue(Lights.LIT, true);
        }
        return expected(c, style, star);
    }

    // ================================================================ the ground and the groups

    /** Clears the probe's corner of the colony and puts down a stone floor, a wall and the marker. */
    private void ground() {
        final BlockPos c = p.center;
        for (int dx = -10; dx <= 14; dx++) {
            for (int dz = -18; dz <= -3; dz++) {
                p.level.setBlock(c.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int dy = 0; dy <= 9; dy++) {
                    p.level.setBlock(c.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        // a wall facing north (its decorations hang on its north side, at z -12)
        for (int dx = -8; dx <= 3; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                p.level.setBlock(c.offset(dx, dy, -11), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        building = DecorLedger.Owner.building(p.hutPos);
        building2 = DecorLedger.Owner.building(p.hut2Pos);
        marker = c.offset(9, 0, -15);
        square = DecorLedger.Owner.square(marker);
        touches = DecorLedger.Owner.touches(marker);
        p.check("the square's marker is registered", ledger().registerMarker(id(), marker) || marker.equals(ledger().marker(id())),
                String.valueOf(ledger().marker(id())));
    }

    private static BlockState wall(final Block block) {
        return block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
    }

    /** The first Workshop's wall: two of each wall decoration. */
    private List<DecorPlacer.Slot> wallSlots() {
        final List<DecorPlacer.Slot> slots = new ArrayList<>();
        final Block[] kinds = {SeasonsBlocks.WREATH.get(), SeasonsBlocks.GARLAND.get(), SeasonsBlocks.LANTERN_STRING.get(),
                SeasonsBlocks.FAIRY_LIGHTS.get()};
        int x = -8;
        for (final Block kind : kinds) {
            for (int i = 0; i < 2; i++) {
                slots.add(new DecorPlacer.Slot(p.center.offset(x, 1 + i, -12), wall(kind), true));
                x++;
            }
        }
        return slots;
    }

    /**
     * The square's small tree at the marker: a trunk, spruce leaves round it, ornament and tinsel leaves, the tree star
     * on top, a large star beside it (its upper half free, as the square's pieces have it), a gift pile and the crate.
     * {@code ornaments} extra ornament leaves in a block beside it (restyle: more than one tick of work).
     */
    private List<DecorPlacer.Slot> squareSlots(final int ornaments) {
        final List<DecorPlacer.Slot> slots = new ArrayList<>();
        final BlockPos m = marker;
        final BlockState trunk = SeasonsBlocks.FESTIVAL_TRUNK.get().defaultBlockState();
        final BlockState spruce = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int dy = 0; dy < 3; dy++) {
            slots.add(new DecorPlacer.Slot(m.above(dy), trunk, true));
        }
        for (final Direction d : Direction.Plane.HORIZONTAL) {
            slots.add(new DecorPlacer.Slot(m.relative(d).above(1), spruce, true));
            slots.add(new DecorPlacer.Slot(m.relative(d).above(2), d.getAxis() == Direction.Axis.X ? spruce
                    : SeasonsBlocks.TINSEL_LEAVES.get().defaultBlockState(), true));
            slots.add(new DecorPlacer.Slot(m.relative(d).relative(d.getClockWise()).above(1), SeasonsBlocks.ORNAMENT_LEAVES.get().defaultBlockState(), true));
        }
        slots.add(new DecorPlacer.Slot(m.above(3), SeasonsBlocks.TREE_STAR.get().defaultBlockState(), true));
        starLower = m.offset(3, 0, 0);
        final BlockState star = SeasonsBlocks.LARGE_STAR.get().defaultBlockState();
        slots.add(new DecorPlacer.Slot(starLower, star, true));
        slots.add(new DecorPlacer.Slot(starLower.above(), star.setValue(LargeStarBlock.HALF, DoubleBlockHalf.UPPER), false));
        giftPos = m.offset(2, 0, 2);
        slots.add(new DecorPlacer.Slot(giftPos, SeasonsBlocks.GIFT_PILE.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), true));
        slots.add(new DecorPlacer.Slot(m.offset(-2, 0, 2), SeasonsBlocks.FIREWORK_CRATE.get().defaultBlockState(), false));
        int n = 0;
        for (int dy = 0; dy < 4 && n < ornaments; dy++) {
            for (int dx = -9; dx <= -3 && n < ornaments; dx++) {
                for (int dz = -2; dz <= 1 && n < ornaments; dz++) {
                    slots.add(new DecorPlacer.Slot(m.offset(dx, dy, dz), SeasonsBlocks.ORNAMENT_LEAVES.get().defaultBlockState(), true));
                    n++;
                }
            }
        }
        return slots;
    }

    private List<DecorPlacer.Slot> touchSlots() {
        return List.of(new DecorPlacer.Slot(marker.offset(4, 0, -2), SeasonsBlocks.GIFT_PILE.get().defaultBlockState(), true),
                new DecorPlacer.Slot(marker.offset(5, 0, -2), SeasonsBlocks.ORNAMENT_LEAVES.get().defaultBlockState(), true));
    }

    /** Puts a group up like the Decorator; every slot must go up. */
    private DecorPlacer.PlaceResult put(final String what, final DecorLedger.Owner owner, final List<DecorPlacer.Slot> slots) {
        final DecorPlacer.PlaceResult r = DecorPlacer.place(p.level, ledger(), id(), owner, FESTIVAL, 3, slots, stock);
        p.check(what + ": every piece goes up", r.count() == slots.size() && r.refused().isEmpty() && r.noStock() == 0,
                r.count() + " of " + slots.size() + (r.refused().isEmpty() ? "" : ", refused " + first(r.refused())));
        for (final DecorPlacer.Slot s : slots) {
            if (owner.kind() != DecorLedger.Kind.TOUCHES) {
                classic.put(s.pos(), DecorPlacer.normalise(s.state(), s.pos()));
            }
        }
        return r;
    }

    private static String first(final Map<BlockPos, String> m) {
        return m.entrySet().stream().limit(3).map(e -> e.getKey().toShortString() + " " + e.getValue()).toList().toString();
    }

    /** What the Classic pieces of these slots cost, worked out from the Classic states. */
    private static Map<String, Integer> classicCost(final List<DecorPlacer.Slot> slots) {
        final Map<String, Integer> cost = new TreeMap<>();
        for (final DecorPlacer.Slot s : slots) {
            final Item item = s.costs() ? DecorPlacer.itemOf(DecorPlacer.normalise(s.state(), s.pos())) : null;
            if (item != null) {
                cost.merge(BuiltInRegistries.ITEM.getKey(item).toString(), 1, Integer::sum);
            }
        }
        return cost;
    }

    /** A wreath a player puts up by hand on the wall (not the Decorator's: never listed, never styled). */
    private void handWreath() {
        handPos = p.center.offset(2, 1, -12);
        final BlockPos against = handPos.south();
        final ItemStack stack = new ItemStack(SeasonsBlocks.WREATH_ITEM.get(), 4);
        p.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        p.owner.setYRot(Direction.SOUTH.toYRot());
        final InteractionResult r = stack.useOn(new UseOnContext(p.owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(against).relative(Direction.NORTH, 0.5), Direction.NORTH, against, false)));
        p.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        handState = p.level.getBlockState(handPos);
        p.check("a wreath put up by hand: Classic and not listed", r.consumesAction() && handState.is(SeasonsBlocks.WREATH.get())
                && handState.getValue(StyleProps.STYLE) == StyleProps.Style.CLASSIC && ledger().at(handPos) == null, r + " -> " + handState);
    }

    private void handUntouched(final String when) {
        final BlockState now = p.level.getBlockState(handPos);
        p.check(when + ": the wreath put up by hand is untouched and not listed", now == handState && ledger().at(handPos) == null, String.valueOf(now));
    }

    /** Every cell the probe put up shows exactly this look, and the ledger lists exactly that state. */
    private boolean allIn(final String style, final String star, final boolean loadedOnly, final List<String> wrong) {
        for (final BlockPos pos : classic.keySet()) {
            if (!p.level.hasChunkAt(pos)) {
                if (!loadedOnly) {
                    wrong.add(pos.toShortString() + " not loaded");
                }
                continue;
            }
            final BlockState want = wanted(pos, style, star);
            final BlockState now = p.level.getBlockState(pos);
            final DecorLedger.Located at = ledger().at(pos);
            if (now != want || at == null || at.entry().state() != now) {
                wrong.add(pos.toShortString() + " " + now + (at == null ? " unlisted" : at.entry().state() == now ? "" : " listed " + at.entry().state())
                        + ", wanted " + want);
            }
        }
        return wrong.isEmpty();
    }

    private void checkAllIn(final String what, final String style, final String star, final boolean loadedOnly) {
        final List<String> wrong = new ArrayList<>();
        p.check(what, allIn(style, star, loadedOnly, wrong), classic.size() + " cells" + (wrong.isEmpty() ? ""
                : ", " + wrong.size() + " not as wanted, e.g. " + wrong.subList(0, Math.min(2, wrong.size()))));
    }

    /** The ledger equals the world for every loaded entry of the colony. */
    private void ledgerIsWorld(final String when) {
        int checked = 0;
        final List<String> wrong = new ArrayList<>();
        for (final Map.Entry<BlockPos, DecorLedger.Entry> e : ledger().entries(id()).entrySet()) {
            if (!p.level.hasChunkAt(e.getKey())) {
                continue;
            }
            checked++;
            if (p.level.getBlockState(e.getKey()) != e.getValue().state()) {
                wrong.add(e.getKey().toShortString() + " world " + p.level.getBlockState(e.getKey()) + ", listed " + e.getValue().state());
            }
        }
        p.check(when + ": the ledger equals the world", checked > 0 && wrong.isEmpty(), checked + " entries" + (wrong.isEmpty() ? "" : ", " + wrong.get(0)));
    }

    private void paidKept(final String when) {
        final List<String> wrong = new ArrayList<>();
        for (final Map.Entry<BlockPos, Boolean> e : paidBefore.entrySet()) {
            final DecorLedger.Located at = ledger().at(e.getKey());
            if (at == null || at.entry().paid() != e.getValue()) {
                wrong.add(e.getKey().toShortString() + (at == null ? " gone" : " paid " + at.entry().paid()));
            }
        }
        p.check(when + ": paid is kept", wrong.isEmpty(), paidBefore.size() + " entries" + (wrong.isEmpty() ? "" : ", " + wrong.get(0)));
    }

    private void starHalvesAgree(final String when) {
        final BlockState lower = p.level.getBlockState(starLower);
        final BlockState upper = p.level.getBlockState(starLower.above());
        p.check(when + ": both halves of the large star alike", lower.is(SeasonsBlocks.LARGE_STAR.get()) && upper.is(SeasonsBlocks.LARGE_STAR.get())
                && lower.getValue(StyleProps.FINISH) == upper.getValue(StyleProps.FINISH) && lower.getValue(StyleProps.SHAPE) == upper.getValue(StyleProps.SHAPE)
                && lower.getValue(Lights.LIT) == upper.getValue(Lights.LIT), lower + " / " + upper);
    }

    private void giftKept(final String when) {
        final BlockEntity be = p.level.getBlockEntity(giftPos);
        p.check(when + ": the gift pile keeps its block entity", be == giftEntity && giftEntity != null && giftEntity.getStock() == 7
                && giftEntity.takenOn().size() == 1, be == giftEntity ? "stock " + giftEntity.getStock() : "another: " + be);
    }

    /** Takes every group down; the items that come back are the items paid; nothing of ours is left. */
    private void takeDown(final String when, final Map<String, Integer> paid) {
        stock.given.clear();
        int removed = 0;
        int listed = 0;
        for (final DecorLedger.GroupView g : ledger().groups(id())) {
            listed += g.size();
            final DecorPlacer.Removed r = DecorPlacer.remove(p.level, ledger(), id(), g.owner(), stock);
            removed += r.removed();
        }
        final List<String> left = new ArrayList<>();
        for (final BlockPos pos : classic.keySet()) {
            if (p.level.hasChunkAt(pos) && !p.level.getBlockState(pos).isAir()) {
                left.add(pos.toShortString() + " " + p.level.getBlockState(pos));
            }
        }
        p.check(when + ": the take-down removes every piece, styled or not", removed == listed && listed > 0 && left.isEmpty()
                && ledger().entries(id()).isEmpty(), removed + " of " + listed + (left.isEmpty() ? "" : ", left " + left.get(0)));
        p.checkEq(when + ": the take-down hands back what was paid", stock.given, paid);
        classic.clear();
        lit.clear();
    }

    // ================================================================ place

    void planPlace() {
        p.now("setup", () -> {
            p.quietWorld();
            setDate(p.server);
            p.buildColony();
            p.looks(true);
            p.ownerTier("titan");
            p.check("MineColonies' colony manager is loaded (the sweep runs)", DecorEvents.managerLoaded(), "");
            ground();
            handWreath();
        });
        p.now("Styles.apply on every state of every styled block", this::rulesOnStates);
        final String[][] looks = {{"gold", "shape_2"}, {"palette_2", "shape_1"}, {"classic", "classic"}, {"mantle", "shape_3"}};
        final long[] restyledBefore = new long[1];
        for (final String[] look : looks) {
            final String style = look[0];
            final String star = look[1];
            p.now("place: " + style + " with star " + star, () -> {
                if (!classic.isEmpty()) {
                    takeDown("place, before " + style, new TreeMap<>(stock.taken));
                }
                stock.clear();
                p.data().setChoice(id(), new Choice(style, star, "none", false));
                p.data().flush(p.level);
                p.checkEq("place: the look in force", SupporterStyles.look(p.level, p.colony), new Look(style, star, "none", false));
                final List<DecorPlacer.Slot> walls = wallSlots();
                final List<DecorPlacer.Slot> tree = squareSlots(0);
                final List<DecorPlacer.Slot> touch = touchSlots();
                put("place " + style + ", the Workshop's wall", building, walls);
                put("place " + style + ", the square's tree", square, tree);
                final Map<String, Integer> paid = new TreeMap<>(stock.taken);
                put("place " + style + ", a seasonal touch", touches, touch);
                checkAllIn("place " + style + ": every piece in the look (Classic: exactly the 0.3.0 state)", style, star, false);
                final List<DecorPlacer.Slot> all = new ArrayList<>(walls);
                all.addAll(tree);
                p.checkEq("place " + style + ": the pieces cost the items of the Classic pieces", paid, classicCost(all));
                final List<String> touchWrong = new ArrayList<>();
                for (final DecorPlacer.Slot s : touch) {
                    final BlockState now = p.level.getBlockState(s.pos());
                    if (now != DecorPlacer.normalise(s.state(), s.pos())) {
                        touchWrong.add(now.toString());
                    }
                }
                p.check("place " + style + ": a seasonal touch (no styled kind) stays Classic", touchWrong.isEmpty(), touchWrong.toString());
                final DecorPlacer.Removed gone = DecorPlacer.remove(p.level, ledger(), id(), touches, stock);
                p.check("place " + style + ": the touch comes down", gone.removed() == touch.size(), String.valueOf(gone));
                stock.taken.clear();
                stock.taken.putAll(paid);
                if ("mantle".equals(style) || "gold".equals(style)) {
                    final StyleProps.Finish finish = "gold".equals(style) ? StyleProps.Finish.GOLD : StyleProps.Finish.MANTLE;
                    final long needles = classic.keySet().stream().filter(pos -> {
                        final BlockState now = p.level.getBlockState(pos);
                        return now.is(SeasonsBlocks.FESTIVAL_NEEDLES.get()) && now.getValue(StyleProps.FINISH) == finish;
                    }).count();
                    final long spruce = classic.values().stream().filter(s -> s.is(Blocks.SPRUCE_LEAVES)).count();
                    p.check("place " + style + ": the tree's spruce leaves are festival needles of the " + style + " finish", needles == spruce && spruce > 0,
                            needles + " of " + spruce);
                }
                handUntouched("place " + style);
                restyledBefore[0] = StyleSweep.restyled();
            });
            p.step(new CsStyles.Step("place " + style + ": the sweep's check comes and finds nothing to change", StyleSweep.CHECK_INTERVAL + 20, false) {
                @Override
                void end(final boolean done) {
                    p.checkEq("place " + style + ": the sweep restyled nothing (the pieces went up in the look)", StyleSweep.restyled(), restyledBefore[0]);
                    p.checkEq("place " + style + ": the look shown is the look in force", p.data().shown(id()), new Look(style, star, "none", false));
                    checkAllIn("place " + style + ": still every piece in the look", style, star, false);
                    p.checkEq("place " + style + ": nothing left to restyle", SupporterStyles.pendingCells(p.level, p.colony), 0);
                }
            });
        }
        p.now("place: the take-down", () -> {
            takeDown("place, at the end", new TreeMap<>(stock.taken));
            handUntouched("place, at the end");
        });
    }

    // ================================================================ plaque (chunk S4)

    /** The marker's facing: the tree piece is turned by it and the plaque stands in front of the marker, facing the same way. */
    private static final Direction MARKER_FACING = Direction.SOUTH;
    /** The tree at hut level 1: the small spruce. */
    private static final int HUT_LEVEL = 1;

    private BlockPos plaqueAt;
    private BlockState plaqueState;
    private int groupSize;
    /** The cells round the marker before anything was put up. */
    private final Map<BlockPos, BlockState> plaqueBefore = new HashMap<>();
    /** What the plaque's board should read: the owner's account name, cleaned. */
    private String plaqueName;

    private DecorWork.Target squareTarget() {
        return DecorWork.Target.square(marker, MARKER_FACING, PieceLoader.PACK);
    }

    private List<PieceLoader.PieceCell> fixtures() {
        return DecorWork.fixtures(p.level, id(), squareTarget(), HUT_LEVEL);
    }

    /** One decorating visit after another until the square is complete (or a visit places nothing). */
    private DecorWork.Outcome decorate() {
        DecorWork.Outcome o;
        int rounds = 0;
        do {
            o = DecorWork.decorate(p.level, id(), squareTarget(), HUT_LEVEL, DecorPlacer.Stock.FREE, DecorWork.day(p.level), ledger());
        } while (!o.complete() && o.placed() > 0 && ++rounds < 20);
        return o;
    }

    /** The cell the plaque must take, worked out here from the piece's own cells: one beyond the farthest one in front of the marker. */
    private BlockPos expectedCell() {
        final PieceLoader.Piece piece = PieceLoader.request(p.level, PieceLoader.PACK, PieceLoader.pathFor(HUT_LEVEL), MARKER_FACING);
        int far = 0;
        for (final PieceLoader.PieceCell cell : piece.cells()) {
            far = Math.max(far, cell.rel().getZ());          // south is +z
        }
        return marker.relative(MARKER_FACING, far + 1);
    }

    private SupporterPlaqueBlockEntity plaqueEntity() {
        return p.level.getBlockEntity(plaqueAt) instanceof SupporterPlaqueBlockEntity be ? be : null;
    }

    private boolean plaqueUp() {
        return p.level.getBlockState(plaqueAt) == plaqueState && ledger().isOurs(id(), square, plaqueAt, plaqueState);
    }

    private boolean plaqueGone() {
        return p.level.getBlockState(plaqueAt).isAir() && ledger().at(plaqueAt) == null;
    }

    private int groupEntries() {
        final DecorLedger.GroupView g = ledger().group(id(), square);
        return g == null ? 0 : g.entries().size();
    }

    /** The server's board and the client's: the name in the block entity and in the tag and packet clients read. */
    private void nameEverywhere(final String when, final String name) {
        final SupporterPlaqueBlockEntity be = plaqueEntity();
        p.check(when + ": the board reads the owner's account name", be != null && be.getName().equals(name), be == null ? "no block entity" : "'" + be.getName() + "', wanted '" + name + "'");
        if (be == null) {
            return;
        }
        final CompoundTag tag = be.getUpdateTag(p.level.registryAccess());
        final ClientboundBlockEntityDataPacket packet = be.getUpdatePacket() instanceof ClientboundBlockEntityDataPacket d ? d : null;
        final SupporterPlaqueBlockEntity client = new SupporterPlaqueBlockEntity(plaqueAt, plaqueState);
        client.handleUpdateTag(tag, p.level.registryAccess());                  // what a client does with the chunk's tag
        p.check(when + ": the client's tag and packet carry the same name", tag.getString("name").equals(name) && packet != null
                && packet.getType() == SeasonsBlocks.SUPPORTER_PLAQUE_ENTITY.get() && packet.getTag().getString("name").equals(name)
                && client.getName().equals(name), tag.toString());
    }

    void planPlaque() {
        p.now("setup", () -> {
            p.quietWorld();
            setDate(p.server);
            p.buildColony();
            p.looks(true);
            p.ownerTier("titan");
            p.check("MineColonies' colony manager is loaded (the sweep runs)", DecorEvents.managerLoaded(), "");
            ground();
            p.level.setBlock(marker, SeasonsBlocks.FESTIVAL_MARKER.get().defaultBlockState().setValue(FestivalMarkerBlock.FACING, MARKER_FACING),
                    Block.UPDATE_ALL);
            plaqueName = SupporterPlaqueBlockEntity.clean(p.colony.getPermissions().getOwnerName());
            p.check("the owner has an account name to put on a board", !plaqueName.isEmpty(), "'" + p.colony.getPermissions().getOwnerName() + "' -> '" + plaqueName + "'");
            p.check("the Titan colony that never chose has no row, and its look in force has the plaque (on by default)",
                    !p.data().has(id()) && SupporterStyles.look(p.level, p.colony).equals(new Look("classic", "classic", "none", true)),
                    String.valueOf(SupporterStyles.look(p.level, p.colony)));
        });
        p.step(new CsStyles.Step("plaque: the small spruce loads at the marker", 400, true) {
            @Override
            boolean tick() {
                return PieceLoader.request(p.level, PieceLoader.PACK, PieceLoader.pathFor(HUT_LEVEL), MARKER_FACING) != null;
            }

            @Override
            void end(final boolean done) {
                p.check("plaque: the small spruce piece loads", done, "after " + t + " ticks");
            }
        });
        p.now("plaque: what the plan asks for", () -> {
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    for (int dy = 0; dy <= 12; dy++) {
                        final BlockPos at = marker.offset(dx, dy, dz);
                        plaqueBefore.put(at, p.level.getBlockState(at));
                    }
                }
            }
            plaqueAt = expectedCell();
            plaqueState = SeasonsBlocks.SUPPORTER_PLAQUE.get().defaultBlockState().setValue(SupporterPlaqueBlock.FACING, MARKER_FACING);
            final List<PieceLoader.PieceCell> cells = fixtures();
            p.check("plaque: a Titan colony's marker plan has one fixture, the plaque, in front of the marker one beyond the tree, facing away",
                    cells.size() == 1 && cells.get(0).state() == plaqueState && marker.offset(cells.get(0).rel()).equals(plaqueAt)
                            && !cells.get(0).trunk() && !cells.get(0).giftPile() && !cells.get(0).tree(), cells + " at " + plaqueAt.toShortString());
            p.check("plaque: its cell is free paving now", p.level.getBlockState(plaqueAt).isAir() && p.level.getBlockState(plaqueAt.below()).isSolid(),
                    p.level.getBlockState(plaqueAt) + " over " + p.level.getBlockState(plaqueAt.below()));
            p.ownerTier("waker");
            p.checkEq("plaque: a Waker's colony has no plaque in its plan", fixtures().size(), 0);
            p.ownerTier("colossus");
            p.checkEq("plaque: a Colossus's colony has no plaque in its plan", fixtures().size(), 0);
            p.ownerTier("titan");
            p.looks(false);
            p.checkEq("plaque: with supporterLooks off there is none", fixtures().size(), 0);
            p.looks(true);
            p.checkEq("plaque: Titan and the looks on: there is one again", fixtures().size(), 1);
            p.check("plaque: a Titan colony with the plaque switched off has none in its plan, kept as the choice", offPlan(), "");
        });
        p.now("plaque: the Decorator puts the tree and the plaque up", () -> {
            final DecorWork.Outcome o = decorate();
            p.check("plaque: the square is complete", o.complete() && o.placed() >= 0, o.status());
            plaqueEntity();
            p.check("plaque: the plaque stands in the cell, listed exactly as it stands, free (nothing paid), in the square's group",
                    plaqueUp() && !ledger().at(plaqueAt).entry().paid() && ledger().group(id(), square).entries().containsKey(plaqueAt),
                    p.level.getBlockState(plaqueAt) + ", " + ledger().at(plaqueAt));
            nameEverywhere("plaque placed", plaqueName);
            groupEntries();
            groupSize = groupEntries();
            p.check("plaque: the tree stands too (a trunk and a star in the group)", groupSize > 20 && ledger().group(id(), square).entries().values().stream()
                    .anyMatch(e -> e.state().is(SeasonsBlocks.TREE_STAR.get()) || e.state().is(SeasonsBlocks.LARGE_STAR.get())), groupSize + " entries");
            p.check("plaque: the colony got a row in the styles file with the plaque shown (the sweep can find it later)",
                    p.data().has(id()) && p.data().shown(id()).plaque() && p.data().choice(id()).equals(Choice.DEFAULT), p.data().shown(id()) + " / " + p.data().choice(id()));
            ledgerIsWorld("plaque, placed");
        });
        p.now("plaque: with the plaque up, the square is no place to go to", () -> {
            final DecorWork.Target next = DecorWork.nextToDecorate(p.level, p.colony, HUT_LEVEL, marker, ledger(), DecorPlacer.Stock.FREE, DecorWork.day(p.level));
            p.check("plaque: nextToDecorate does not offer the finished square", next == null || !next.owner().equals(square), String.valueOf(next));
            p.checkEq("plaque: a further visit places nothing", DecorWork.decorate(p.level, id(), squareTarget(), HUT_LEVEL, DecorPlacer.Stock.FREE,
                    DecorWork.day(p.level), ledger()).placed(), 0);
        });
        // ---- the owner's tier goes: no choice was ever saved, the row the plaque made lets the sweep find it
        p.now("plaque: the owner stops supporting", () -> p.ownerTier(null));
        takenDown("the owner's tier gone");
        p.now("plaque: the owner is a Titan again, the square is a place to go to again", () -> {
            p.ownerTier("titan");
            p.checkEq("plaque: the look in force has the plaque again", SupporterStyles.look(p.level, p.colony).plaque(), true);
            final DecorWork.Target next = DecorWork.nextToDecorate(p.level, p.colony, HUT_LEVEL, marker, ledger(), DecorPlacer.Stock.FREE, DecorWork.day(p.level));
            p.check("plaque: the tier back: the finished square is offered again (a plaque is open)", next != null && next.owner().equals(square), String.valueOf(next));
            final DecorWork.Outcome o = decorate();
            p.check("plaque: a visit puts only the plaque up again, the same cell, the same name", o.complete() && plaqueUp() && groupEntries() == groupSize,
                    o.status() + ", " + groupEntries() + " entries");
            nameEverywhere("plaque back", plaqueName);
            ledgerIsWorld("plaque, back");
        });
        // ---- switched off in the Style tab's server path
        p.now("plaque: the owner switches the plaque off", () -> {
            SupporterStyles.choose(p.level, p.colony, "plaque", "off", "csstyles");
            p.checkEq("plaque: the look in force has none", SupporterStyles.look(p.level, p.colony).plaque(), false);
        });
        takenDown("the plaque switched off");
        p.now("plaque: a visit puts none up while it is off", () -> {
            final DecorWork.Outcome o = decorate();
            p.check("plaque: nothing placed, the cell stays empty", o.placed() == 0 && plaqueGone() && groupEntries() == groupSize - 1, o.status());
            SupporterStyles.choose(p.level, p.colony, "plaque", "on", "csstyles");
            final DecorWork.Outcome back = decorate();
            p.check("plaque: switched on again, a visit puts it up", back.complete() && plaqueUp() && groupEntries() == groupSize, back.status());
            nameEverywhere("plaque on again", plaqueName);
        });
        // ---- a name that changes: the sweep refreshes the board
        p.now("plaque: the colony gets another owner", () -> {
            p.listed(p.stranger(), "titan");
            final boolean set = p.colony.getPermissions().setOwner(p.stranger());
            plaqueName = SupporterPlaqueBlockEntity.clean(p.colony.getPermissions().getOwnerName());
            p.check("plaque: the colony's owner is another player now, with a name to show", set && plaqueName.length() > 0
                    && !plaqueName.equals(SupporterPlaqueBlockEntity.clean(p.owner.getName().getString())), set + " '" + p.colony.getPermissions().getOwnerName() + "'");
            p.checkEq("plaque: the new owner is a Titan too, the look is the same", SupporterStyles.look(p.level, p.colony).plaque(), true);
        });
        p.step(new CsStyles.Step("plaque: the sweep refreshes the name", StyleSweep.CHECK_INTERVAL * 3 + 200, true) {
            @Override
            boolean tick() {
                final SupporterPlaqueBlockEntity be = plaqueEntity();
                return be != null && be.getName().equals(plaqueName);
            }

            @Override
            void end(final boolean done) {
                p.check("plaque: the board shows the new owner's name after the sweep's own check", done, "after " + t + " ticks");
                nameEverywhere("plaque renamed", plaqueName);
                p.check("plaque: the same block, still listed exactly", plaqueUp(), String.valueOf(p.level.getBlockState(plaqueAt)));
            }
        });
        // ---- an occupied cell never blocks the tree, and is never touched
        p.now("plaque: the cell is taken", () -> {
            final DecorPlacer.Removed r = DecorPlacer.remove(p.level, ledger(), id(), square, DecorPlacer.Stock.FREE);
            p.check("plaque: the whole square comes down, the plaque with it", r.removed() == groupSize && plaqueGone() && ledger().group(id(), square) == null
                    && ledger().entries(id()).isEmpty(), r + ", " + groupSize + " listed");
            p.level.setBlock(plaqueAt, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
            p.checkEq("plaque: a taken cell is no plaque cell: the plan has none", fixtures().size(), 0);
            final PieceLoader.Piece piece = PieceLoader.request(p.level, PieceLoader.PACK, PieceLoader.pathFor(HUT_LEVEL), MARKER_FACING);
            final PieceLoader.PieceCell plaque = new PieceLoader.PieceCell(plaqueAt.subtract(marker), plaqueState, false, false, false, false, false);
            final PieceLoader.SquarePlan with = PieceLoader.plan(p.level, piece, marker, HUT_LEVEL, ledger(), id(), square, false, List.of(plaque));
            final PieceLoader.SquarePlan without = PieceLoader.plan(p.level, piece, marker, HUT_LEVEL, ledger(), id(), square, false, List.of());
            p.check("plaque: a plaque cell that is taken when the plan is made is soft: the same cells, none blocked, the tree fits, no slot for it",
                    with.cells() == without.cells() && with.blocked() == without.blocked() && with.fits() && without.fits()
                            && with.slots().size() == without.slots().size() && with.slots().stream().noneMatch(s -> s.pos().equals(plaqueAt)),
                    with.cells() + "/" + with.blocked() + "/" + with.slots().size() + " against " + without.cells() + "/" + without.blocked() + "/" + without.slots().size());
            final DecorWork.Outcome o = decorate();
            p.check("plaque: the tree goes up complete round the taken cell, and the cell is left alone",
                    o.complete() && groupEntries() == groupSize - 1 && p.level.getBlockState(plaqueAt).is(Blocks.COBBLESTONE) && ledger().at(plaqueAt) == null,
                    o.status() + ", " + groupEntries() + " of " + (groupSize - 1));
        });
        p.now("plaque: the cell is free again", () -> {
            p.level.setBlock(plaqueAt, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            final DecorWork.Target next = DecorWork.nextToDecorate(p.level, p.colony, HUT_LEVEL, marker, ledger(), DecorPlacer.Stock.FREE, DecorWork.day(p.level));
            p.check("plaque: the finished square is offered again for the plaque", next != null && next.owner().equals(square), String.valueOf(next));
            final DecorWork.Outcome o = decorate();
            p.check("plaque: and the plaque goes up", o.complete() && plaqueUp() && groupEntries() == groupSize, o.status());
        });
        // ---- the take-down
        p.now("plaque: the take-down", () -> {
            final DecorPlacer.Removed r = DecorPlacer.remove(p.level, ledger(), id(), square, DecorPlacer.Stock.FREE);
            final List<String> left = new ArrayList<>();
            for (final Map.Entry<BlockPos, BlockState> e : surroundings().entrySet()) {
                if (p.level.getBlockState(e.getKey()) != e.getValue()) {
                    left.add(e.getKey().toShortString() + " " + p.level.getBlockState(e.getKey()));
                }
            }
            p.check("plaque: the take-down removes the square with the plaque and leaves nothing", r.removed() == groupSize && plaqueGone()
                    && ledger().entries(id()).isEmpty() && left.isEmpty() && p.level.getEntitiesOfClass(ItemEntity.class, new AABB(marker).inflate(12)).isEmpty(),
                    r + ", left " + (left.isEmpty() ? "none" : left.get(0)));
            // a plaque cell that falls on a cell of the tree itself (a Town Square layout could put a side cell there): the
            // tree's cell wins, the plan holds one slot per cell and the plaque none
            final PieceLoader.Piece piece = PieceLoader.request(p.level, PieceLoader.PACK, PieceLoader.pathFor(HUT_LEVEL), MARKER_FACING);
            final BlockPos treeRel = piece.cells().get(piece.cells().size() - 1).rel();
            final PieceLoader.PieceCell onTree = new PieceLoader.PieceCell(treeRel, plaqueState, false, false, false, false, false);
            final PieceLoader.SquarePlan with = PieceLoader.plan(p.level, piece, marker, HUT_LEVEL, ledger(), id(), square, false, List.of(onTree));
            final PieceLoader.SquarePlan without = PieceLoader.plan(p.level, piece, marker, HUT_LEVEL, ledger(), id(), square, false, List.of());
            final long distinct = with.slots().stream().map(DecorPlacer.Slot::pos).distinct().count();
            p.check("plaque: a plaque cell on a cell of the tree is skipped: the same cells and slots, one slot per cell, no plaque slot",
                    with.cells() == without.cells() && with.slots().size() == without.slots().size() && distinct == with.slots().size()
                            && with.slots().stream().noneMatch(s -> s.state().getBlock() instanceof SupporterPlaqueBlock),
                    with.cells() + "/" + with.slots().size() + " (" + distinct + " cells) against " + without.cells() + "/" + without.slots().size());
        });
    }

    /** Every cell round the marker (the probe's wall, the marker itself, the bare air) as it is now: what the take-down must give back. */
    private Map<BlockPos, BlockState> surroundings() {
        final Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                for (int dy = 0; dy <= 12; dy++) {
                    final BlockPos at = marker.offset(dx, dy, dz);
                    all.put(at, plaqueBefore.getOrDefault(at, p.level.getBlockState(at)));
                }
            }
        }
        return all;
    }

    /** The plaque switched off in the plan: kept as the choice, no fixture. */
    private boolean offPlan() {
        final Choice before = p.data().choice(id());
        final boolean had = p.data().has(id());
        p.data().setChoice(id(), new Choice("classic", "classic", "none", false));
        final boolean none = fixtures().isEmpty();
        if (had) {
            p.data().setChoice(id(), before);
        } else {
            p.data().dropColony(id());
        }
        return none;
    }

    /** Waits for the sweep to take the plaque down by itself (tier gone, plaque off): the plaque gone, the tree not. */
    private void takenDown(final String why) {
        p.step(new CsStyles.Step("plaque: the sweep takes the plaque down (" + why + ")", StyleSweep.CHECK_INTERVAL * 3 + 200, true) {
            @Override
            boolean tick() {
                return plaqueGone() && SupporterStyles.pendingCells(p.level, p.colony) == 0;
            }

            @Override
            void end(final boolean done) {
                p.check("plaque, " + why + ": the sweep took the plaque down", done, "after " + t + " ticks");
                p.check("plaque, " + why + ": no plaque, nothing dropped, the ledger forgot it, the tree stands untouched", plaqueGone()
                        && groupEntries() == groupSize - 1 && p.level.getEntitiesOfClass(ItemEntity.class, new AABB(plaqueAt).inflate(3.0)).isEmpty(),
                        groupEntries() + " of " + (groupSize - 1));
                p.check("plaque, " + why + ": no plaque in the plan any more", fixtures().isEmpty(), String.valueOf(fixtures()));
                p.checkEq("plaque, " + why + ": the look shown has no plaque", p.data().shown(id()).plaque(), false);
                ledgerIsWorld("plaque, " + why);
            }
        });
    }

    /** {@link Styles#apply} on the live registry (build plan 3.2's unit test needs the game's block states). */
    private void rulesOnStates() {
        final List<Look> looks = new ArrayList<>();
        for (final StyleRules.Row style : StyleRules.rows(StyleRules.STYLE)) {
            for (final StyleRules.Row star : StyleRules.rows(StyleRules.STAR)) {
                looks.add(new Look(style.id(), star.id(), "none", false));
            }
        }
        looks.add(new Look("velvet", "comet", "none", false));
        final List<Block> blocks = new ArrayList<>();
        SeasonsBlocks.ALL.forEach(b -> blocks.add(b.get()));
        blocks.add(SeasonsBlocks.FESTIVAL_NEEDLES.get());
        blocks.add(Blocks.SPRUCE_LEAVES);
        blocks.add(SeasonsBlocks.FESTIVAL_TRUNK.get());
        int states = 0;
        int pairs = 0;
        final List<String> kept = new ArrayList<>();
        final List<String> composed = new ArrayList<>();
        final List<String> back = new ArrayList<>();
        final List<String> byHand = new ArrayList<>();
        for (final Block block : blocks) {
            for (final BlockState s : block.getStateDefinition().getPossibleStates()) {
                if (s.is(Blocks.SPRUCE_LEAVES) && (!s.getValue(LeavesBlock.PERSISTENT) || s.getValue(LeavesBlock.WATERLOGGED))) {
                    continue;                         // the Decorator puts spruce leaves up persistent and dry (normalise)
                }
                states++;
                for (final Look a : looks) {
                    final BlockState sa = Styles.apply(s, a);
                    if (!s.is(Blocks.SPRUCE_LEAVES) && !s.is(SeasonsBlocks.FESTIVAL_NEEDLES.get())) {
                        for (final Property<?> prop : s.getProperties()) {
                            if (!List.of("style", "finish", "shape").contains(prop.getName()) && !s.getValue(prop).equals(sa.getValue(prop))) {
                                kept.add(s + " " + a + " changed " + prop.getName());
                            }
                        }
                    }
                    final boolean isClassic = !s.is(SeasonsBlocks.FESTIVAL_NEEDLES.get()) && expected(s, "classic", "classic") == s;
                    if (isClassic && known(a)) {
                        final BlockState want = expected(s, a.style(), a.star());
                        if (sa != want) {
                            byHand.add(s + " " + a + " -> " + sa + ", wanted " + want);
                        }
                    }
                    if (isClassic && s.getValues().getOrDefault(LeavesBlock.DISTANCE, 7).equals(7) && Styles.apply(sa, Look.CLASSIC) != s) {
                        back.add(s + " " + a + " -> " + Styles.apply(sa, Look.CLASSIC));
                    }
                    for (final Look b : looks) {
                        pairs++;
                        final BlockState sab = Styles.apply(sa, b);
                        final BlockState sb = Styles.apply(s, b);
                        if (sab != sb && !(sab.is(Blocks.SPRUCE_LEAVES) && sb.is(Blocks.SPRUCE_LEAVES))) {
                            composed.add(s + " " + a + " then " + b + " -> " + sab + ", not " + sb);
                        }
                    }
                }
            }
        }
        p.check("Styles.apply keeps lit, facing, half, variant and every other property", kept.isEmpty(),
                states + " states x " + looks.size() + " looks" + (kept.isEmpty() ? "" : ", " + kept.get(0)));
        p.check("Styles.apply gives the look of build plan 3.2 on every Classic state", byHand.isEmpty(), byHand.isEmpty() ? "" : byHand.get(0));
        p.check("a look and back to Classic gives every Classic state back", back.isEmpty(), back.isEmpty() ? "" : back.get(0));
        p.check("a look and then another gives the other's state", composed.isEmpty(), pairs + " pairs" + (composed.isEmpty() ? "" : ", " + composed.get(0)));
        p.checkEq("Styles.apply of Classic on the Decorator's spruce leaves: the leaves", Styles.apply(Styles.spruce(), Look.CLASSIC), Styles.spruce());
        p.checkEq("Styles.apply of Mantle on the Decorator's spruce leaves: festival needles, finish mantle",
                Styles.apply(Styles.spruce(), new Look("mantle", "classic", "none", false)),
                SeasonsBlocks.FESTIVAL_NEEDLES.get().defaultBlockState().setValue(StyleProps.FINISH, StyleProps.Finish.MANTLE));
        p.checkEq("Styles.apply of Gold on spruce leaves: festival needles, finish gold (gilded needles)",
                Styles.apply(Styles.spruce(), new Look("gold", "shape_1", "none", false)),
                SeasonsBlocks.FESTIVAL_NEEDLES.get().defaultBlockState().setValue(StyleProps.FINISH, StyleProps.Finish.GOLD));
        p.checkEq("Styles.apply of a palette on spruce leaves: the leaves", Styles.apply(Styles.spruce(), new Look("palette_2", "shape_1", "none", false)),
                Styles.spruce());
        p.checkEq("Styles.apply leaves another block alone", Styles.apply(Blocks.STONE.defaultBlockState(), new Look("mantle", "classic", "none", false)),
                Blocks.STONE.defaultBlockState());
    }

    private static boolean known(final Look look) {
        return StyleRules.row(StyleRules.STYLE, look.style()) != null && StyleRules.row(StyleRules.STAR, look.star()) != null;
    }

    // ================================================================ restyle

    void planRestyle() {
        final String[] choice = {"classic", "classic"};
        p.now("setup", () -> {
            p.quietWorld();
            setDate(p.server);
            p.buildColony();
            p.looks(true);
            p.ownerTier("titan");
            p.data().setChoice(id(), new Choice("classic", "classic", "none", false));
            p.data().flush(p.level);
            p.check("MineColonies' colony manager is loaded (the sweep runs)", DecorEvents.managerLoaded(), "");
            ground();
            p.level.setChunkForced(FAR.getX() >> 4, FAR.getZ() >> 4, true);
        });
        p.step(new CsStyles.Step("restyle: the far chunk loads", 200, true) {
            @Override
            boolean tick() {
                return p.level.hasChunkAt(FAR) && t >= 20;
            }

            @Override
            void end(final boolean done) {
                p.check("restyle: the far chunk is loaded", done, "after " + t + " ticks");
                putUp();
                p.level.setChunkForced(FAR.getX() >> 4, FAR.getZ() >> 4, false);
            }
        });
        p.step(new CsStyles.Step("restyle: the far chunk unloads", 1200, true) {
            @Override
            boolean tick() {
                return !p.level.hasChunkAt(farPos);
            }

            @Override
            void end(final boolean done) {
                p.check("restyle: the far chunk unloaded (the rig lets it go)", done, "after " + t + " ticks");
            }
        });
        // Gold with star 2, chosen through the Style tab's server path
        choose(choice, "gold", "shape_2");
        sweep(choice, "Gold", true);
        p.now("restyle: the far chunk is loaded again", () -> p.level.setChunkForced(farPos.getX() >> 4, farPos.getZ() >> 4, true));
        p.step(new CsStyles.Step("restyle: the far wreath after the retry", StyleSweep.RETRY_TICKS + 400, true) {
            @Override
            boolean tick() {
                return p.level.hasChunkAt(farPos) && p.level.getBlockState(farPos) == wanted(farPos, choice[0], choice[1])
                        && SupporterStyles.pendingCells(p.level, p.colony) == 0;
            }

            @Override
            void end(final boolean done) {
                p.check("restyle: the far wreath is restyled after the sweep's retry, nothing left", done, "after " + t + " ticks: "
                        + p.level.getBlockState(farPos) + ", pending " + SupporterStyles.pendingCells(p.level, p.colony));
                checkAllIn("restyle Gold, with the far wreath: every piece in the look", choice[0], choice[1], false);
                ledgerIsWorld("restyle Gold, with the far wreath");
            }
        });
        choose(choice, "mantle", "shape_2");
        sweep(choice, "Mantle", false);
        p.now("restyle: Mantle's tree", () -> {
            final long needles = classic.keySet().stream().filter(pos -> p.level.getBlockState(pos).is(SeasonsBlocks.FESTIVAL_NEEDLES.get())).count();
            final long spruce = classic.values().stream().filter(s -> s.is(Blocks.SPRUCE_LEAVES)).count();
            p.check("restyle Mantle: the tree's spruce leaves are festival needles", needles == spruce && spruce > 0, needles + " of " + spruce);
            p.checkEq("restyle Mantle: the star's shape is the signal star", p.level.getBlockState(starLower).getValue(StyleProps.SHAPE), StyleProps.Shape.SIGNAL);
        });
        // the owner's tier goes (not listed): Classic at the next check; back: the old choice
        p.now("restyle: the owner is no supporter any more", () -> p.ownerTier(null));
        waitFor(choice, "classic", "classic", "the tier gone: Classic");
        p.now("restyle: Classic's tree", () -> {
            final long spruce = classic.entrySet().stream().filter(e -> e.getValue().is(Blocks.SPRUCE_LEAVES)
                    && p.level.getBlockState(e.getKey()).is(Blocks.SPRUCE_LEAVES) && p.level.getBlockState(e.getKey()).getValue(LeavesBlock.PERSISTENT)).count();
            p.check("restyle, the tier gone: the needles are persistent spruce leaves again",
                    spruce == classic.values().stream().filter(s -> s.is(Blocks.SPRUCE_LEAVES)).count(), spruce + " leaves");
            p.checkEq("restyle, the tier gone: the look shown is Classic", p.data().shown(id()), Look.CLASSIC);
        });
        p.now("restyle: the owner is a Titan again", () -> p.ownerTier("titan"));
        waitFor(choice, "mantle", "shape_2", "the tier back: the old choice");
        p.now("restyle: supporterLooks off", () -> p.looks(false));
        waitFor(choice, "classic", "classic", "supporterLooks off: Classic");
        p.now("restyle: supporterLooks on", () -> p.looks(true));
        waitFor(choice, "mantle", "shape_2", "supporterLooks on: the choice");
        p.now("restyle: the take-down", () -> {
            final Map<String, Integer> paid = new TreeMap<>(stock.taken);
            paid.merge("colony_seasons:wreath", 1, Integer::sum);        // the far wreath, listed paid by hand
            takeDown("restyle, at the end", paid);
            handUntouched("restyle, at the end");
            p.check("restyle: the sweep never set more than " + StyleSweep.RESTYLE_PER_TICK + " blocks in a tick",
                    StyleSweep.maxTick() > 0 && StyleSweep.maxTick() <= StyleSweep.RESTYLE_PER_TICK, "at most " + StyleSweep.maxTick());
        });
    }

    /** restyle: the groups up Classic, some lights on, the gift pile stocked, the far wreath, the wreath put up by hand. */
    private void putUp() {
        stock.clear();
        put("restyle, the Workshop's wall", building, wallSlots());
        put("restyle, the square's tree and many ornament leaves", square, squareSlots(70));
        // the far wreath: one of the second Workshop's, listed as the Decorator would have (as csfullcycle H10 does)
        final int y = p.level.getHeight(Heightmap.Types.MOTION_BLOCKING, FAR.getX(), FAR.getZ());
        farPos = new BlockPos(FAR.getX(), y + 1, FAR.getZ());
        p.level.setBlock(farPos.south(), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        final BlockState far = wall(SeasonsBlocks.WREATH.get());
        ledger().record(id(), building2, FESTIVAL, 3, farPos, far, true);
        p.level.setBlock(farPos, far, Block.UPDATE_ALL);
        classic.put(farPos, far);
        // lights on, the way the tree lighting switches them (the block tells the ledger: only lit changed)
        for (final BlockPos pos : List.copyOf(classic.keySet())) {
            final BlockState s = p.level.getBlockState(pos);
            if (s.hasProperty(Lights.LIT) && (pos.equals(starLower) || pos.equals(starLower.above()) || s.is(SeasonsBlocks.FAIRY_LIGHTS.get())
                    || s.is(SeasonsBlocks.TREE_STAR.get()) || s.is(SeasonsBlocks.ORNAMENT_LEAVES.get()) && pos.getY() == marker.getY() + 1)) {
                p.level.setBlock(pos, s.setValue(Lights.LIT, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                lit.add(pos);
            }
        }
        if (p.level.getBlockEntity(giftPos) instanceof GiftPileBlockEntity be) {
            giftEntity = be;
            be.setStock(7);
            be.markTaken(UUID.fromString("00000000-0000-4000-8000-00000000000a"), 20800L);
        }
        p.check("restyle: the gift pile has its block entity", giftEntity != null, String.valueOf(p.level.getBlockEntity(giftPos)));
        handWreath();
        for (final Map.Entry<BlockPos, DecorLedger.Entry> e : ledger().entries(id()).entrySet()) {
            paidBefore.put(e.getKey(), e.getValue().paid());
        }
        p.check("restyle: some pieces were put up free (the star's upper half, the crate)", paidBefore.containsValue(false) && paidBefore.containsValue(true), "");
        checkAllIn("restyle: everything up Classic, the lights on", "classic", "classic", false);
        ledgerIsWorld("restyle, Classic");
    }

    /** A choice made through the server half of the Style tab's packet (both parts), the sweep queued at once. */
    private void choose(final String[] choice, final String style, final String star) {
        p.now("restyle: " + style + " with star " + star + " chosen", () -> {
            SupporterStyles.choose(p.level, p.colony, "style", style, "csstyles");
            SupporterStyles.choose(p.level, p.colony, "star", star, "csstyles");
            choice[0] = style;
            choice[1] = star;
            final int pending = SupporterStyles.pendingCells(p.level, p.colony);
            p.check("restyle " + style + ": the sweep is queued with more cells than one tick's work", pending > StyleSweep.RESTYLE_PER_TICK, pending + " cells");
            p.checkEq("restyle " + style + ": the Style tab counts them", p.hut.getModule(DecoratorModules.STYLE).tab().pending(), pending);
            p.checkEq("restyle " + style + ": the look shown is the new look", p.data().shown(id()), SupporterStyles.look(p.level, p.colony));
        });
    }

    /** The sweep to the chosen look: every loaded piece in it within a few ticks, never more than 32 blocks a tick. */
    private void sweep(final String[] choice, final String what, final boolean farWaits) {
        p.step(new CsStyles.Step("restyle: the sweep to " + what, 400, false) {
            int worked;
            int most;
            int cells;

            @Override
            boolean tick() {
                final int one = StyleSweep.lastTick();
                most = Math.max(most, one);
                cells += one;
                worked += one > 0 ? 1 : 0;
                final List<String> wrong = new ArrayList<>();
                return allIn(choice[0], choice[1], true, wrong) && SupporterStyles.pendingCells(p.level, p.colony) == (farWaits ? 1 : 0);
            }

            @Override
            void end(final boolean done) {
                p.check("restyle " + what + ": every loaded piece in the look", done, "after " + t + " ticks, pending "
                        + SupporterStyles.pendingCells(p.level, p.colony));
                checkAllIn("restyle " + what + ": the pieces, lit kept", choice[0], choice[1], true);
                p.check("restyle " + what + ": at most " + StyleSweep.RESTYLE_PER_TICK + " blocks a tick, over several ticks",
                        most <= StyleSweep.RESTYLE_PER_TICK && worked >= (cells + StyleSweep.RESTYLE_PER_TICK - 1) / StyleSweep.RESTYLE_PER_TICK && worked >= 2,
                        cells + " blocks in " + worked + " ticks, at most " + most + " in one");
                ledgerIsWorld("restyle " + what);
                paidKept("restyle " + what);
                giftKept("restyle " + what);
                starHalvesAgree("restyle " + what);
                handUntouched("restyle " + what);
                if (farWaits) {
                    p.check("restyle " + what + ": the far wreath waits in its unloaded chunk, the tab counts it",
                            !p.level.hasChunkAt(farPos) && ledger().at(farPos) != null && ledger().at(farPos).entry().state() == classic.get(farPos)
                                    && p.hut.getModule(DecoratorModules.STYLE).tab().pending() == 1, "pending " + SupporterStyles.pendingCells(p.level, p.colony));
                }
            }
        });
    }

    /** A look change the sweep's own check finds (every 100 ticks): wait until every piece shows it. */
    private void waitFor(final String[] choice, final String style, final String star, final String what) {
        p.step(new CsStyles.Step("restyle: " + what, StyleSweep.CHECK_INTERVAL * 3 + 200, true) {
            @Override
            boolean tick() {
                final List<String> wrong = new ArrayList<>();
                return allIn(style, star, false, wrong) && SupporterStyles.pendingCells(p.level, p.colony) == 0;
            }

            @Override
            void end(final boolean done) {
                choice[0] = style;
                choice[1] = star;
                p.check("restyle, " + what + ": every piece restyled by the sweep's own check", done, "after " + t + " ticks");
                checkAllIn("restyle, " + what + ": the pieces, lit kept", style, star, false);
                p.checkEq("restyle, " + what + ": the look in force", SupporterStyles.look(p.level, p.colony).style(), style);
                ledgerIsWorld("restyle, " + what);
                paidKept("restyle, " + what);
                giftKept("restyle, " + what);
                starHalvesAgree("restyle, " + what);
                handUntouched("restyle, " + what);
            }
        });
    }
}
