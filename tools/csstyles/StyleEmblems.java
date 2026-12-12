package me.lovkar.seasons.csstyles;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.authlib.GameProfile;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.block.FestivalMarkerBlock;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.calendar.CalendarManager;
import me.lovkar.seasons.calendar.DateSource;
import me.lovkar.seasons.colony.DecoratorModules;
import me.lovkar.seasons.decor.DecorLedger;
import me.lovkar.seasons.festival.Emblems;
import me.lovkar.seasons.festival.FestivalDirector;
import me.lovkar.seasons.festival.Fireworks;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * The csstyles mode of chunk S5 (0.4.0, build plan section 6): the supporter emblem at the end of a New Year show, on
 * the hand-built colony of {@link CsStyles} (a Decorator's Workshop with a hired Decorator, the festival marker as the
 * launch site, the owner a fake player listed in the probe's own made-up listing). Every show is launched through the
 * mod's real paths ({@code Fireworks.launchDusk}, {@code Fireworks.show}, {@code FestivalDirector.poll} for the midnight)
 * with the audience a fake player 30 blocks from the site (and another 200 blocks away, out of range).
 * <ul>
 *   <li>the bitmaps: at most 24x24 cells, at most 220 lit points, at most 4 colours; the geometry: a vertical plane
 *       facing the viewer for four directions, the first column on the viewer's left, the first row on top, a cell
 *       {@link Emblems#CELL} blocks;</li>
 *   <li>the rockets' burst height is measured on the rig (every rocket of the shows below is followed to its last tick)
 *       and {@link Emblems#BURST_HEIGHT} must lie between the lowest and the highest;</li>
 *   <li>a Titan owner who chose the Titan mark: the big dusk show, the sparkle of another game day and the midnight show
 *       each end in exactly one burst, {@link Emblems#DELAY} ticks after the last rocket took off, four drawings five
 *       ticks apart, as many points as the bitmap has lit cells to the near player and none to the far one, the show's
 *       rockets unchanged; Colossus mark likewise; an owner whose tier is too low for the mark, a Waker, no supporter,
 *       supporterLooks off and the choice {@code none}: no burst;</li>
 *   <li>never another festival (a show asked for in the winter festival), none with no rockets, with
 *       {@code midnightShow = false} or with the New Year festival off (no show at all); with the stock paying (the
 *       rockets the show takes, no more); a Classic colony's show flies the same rockets.</li>
 * </ul>
 */
final class StyleEmblems {
    private static final LocalDate NY_DAY = LocalDate.of(2026, 12, 31);
    private static final LocalDate NY_NEXT = LocalDate.of(2027, 1, 1);
    private static final LocalDate WINTER_DAY = LocalDate.of(2026, 12, 25);
    private static final int DUSK = 12600;
    private static final UUID FAR_ID = UUID.nameUUIDFromBytes("csstyles_far".getBytes(StandardCharsets.UTF_8));

    private final CsStyles p;
    private BlockPos marker;
    private ServerPlayer near;
    private ServerPlayer far;
    private boolean present;
    private int hand;
    private ICitizenData decorator;

    /** Rockets seen in flight: entity id to the last height they were seen at and the climb of that tick. */
    private final Map<Integer, double[]> flying = new HashMap<>();
    private final List<Double> heights = new ArrayList<>();
    private final Map<Integer, List<Double>> byFlight = new java.util.TreeMap<>();

    StyleEmblems(final CsStyles p) {
        this.p = p;
    }

    // ================================================================ helpers

    private int id() {
        return p.colony.getID();
    }

    private void setBool(final Class<?> owner, final String field, final boolean on, final String what) {
        try {
            final Field f = owner.getDeclaredField(field);
            f.setAccessible(true);
            final ModConfigSpec.BooleanValue b = (ModConfigSpec.BooleanValue) f.get(null);
            b.set(on);
            b.clearCache();
        } catch (final ReflectiveOperationException | ClassCastException unreadable) {
            p.check(what + " can be set", false, unreadable.getClass().getSimpleName());
        }
    }

    private void needsMaterials(final boolean on) {
        setBool(SeasonsConfig.class, "NEEDS_MATERIALS", on, "decorator.needsMaterials");
        p.checkEq("decorator.needsMaterials is now " + on, SeasonsConfig.needsMaterials(), on);
    }

    private void midnightShow(final boolean on) {
        setBool(SeasonsConfig.class, "MIDNIGHT_SHOW", on, "events.midnightShow");
        p.checkEq("events.midnightShow is now " + on, SeasonsConfig.midnightShow(), on);
    }

    /** festivals.new_year.enabled set as the file would (the probe's way: the spec's value, its cache cleared). */
    private void newYearOn(final boolean on) {
        try {
            final Field f = SeasonsConfig.class.getDeclaredField("FESTIVALS");
            f.setAccessible(true);
            final Object keys = ((Map<?, ?>) f.get(null)).get(SeasonsConfig.NEW_YEAR);
            final java.lang.reflect.Method m = keys.getClass().getDeclaredMethod("enabled");
            m.setAccessible(true);
            final ModConfigSpec.BooleanValue b = (ModConfigSpec.BooleanValue) m.invoke(keys);
            b.set(on);
            b.clearCache();
        } catch (final ReflectiveOperationException | ClassCastException unreadable) {
            p.check("festivals.new_year.enabled can be set", false, unreadable.getClass().getSimpleName());
        }
        p.checkEq("festivals.new_year.enabled is now " + on, SeasonsConfig.festivalEnabled(SeasonsConfig.NEW_YEAR), on);
    }

    private void date(final LocalDate day) {
        CalendarManager.setDateSource(DateSource.fixed(day));
        CalendarManager.refresh(p.server);
    }

    /** A new game day at this time of day (a dusk show of the same game day is not made twice). */
    private void gameDay(final int time) {
        p.level.setDayTime((p.level.getDayTime() / 24000L + 1) * 24000L + time);
    }

    private int stock() {
        return p.hut.stock(Items.FIREWORK_ROCKET);
    }

    private void choose(final String value) {
        SupporterStyles.choose(p.level, p.colony, "emblem", value, "csstyles");
    }

    // ================================================================ the plan

    void planEmblem() {
        p.now("setup", () -> {
            p.quietWorld();
            date(NY_DAY);
            p.buildColony();
            p.looks(true);
            p.ownerTier("titan");
            ground();
            final DecorLedger ledger = DecorLedger.get(p.level);
            p.check("the festival marker is the colony's square (the launch site)", ledger.registerMarker(id(), marker) || marker.equals(ledger.marker(id())),
                    String.valueOf(ledger.marker(id())));
            decorator = p.colony.getCitizenManager().createAndRegisterCivilianData();
            p.check("a citizen is hired as the Decorator (his Workshop has a staff)", p.hut.getModule(DecoratorModules.WORK).assignCitizen(decorator)
                    && !p.hut.getAllAssignedCitizen().isEmpty(), decorator.getName());
            near = p.stranger();
            far = FakePlayerFactory.get(p.level, new GameProfile(FAR_ID, "csstyles_far"));
            CsStyles.stand(near, marker.offset(30, 0, 0));
            CsStyles.stand(far, marker.offset(0, 0, 200));
            Emblems.setAudience(level -> List.of(near, far));
            Fireworks.setPresence((level, colony) -> present && colony.getID() == id());
            p.check("the launch site is the marker", marker.equals(Fireworks.site(p.level, p.colony)), String.valueOf(Fireworks.site(p.level, p.colony)));
            needsMaterials(false);
            midnightShow(true);
            p.level.setDayTime(6000);
        });
        p.now("the bitmaps and the geometry", this::bitmaps);
        // ---- a Titan owner who chose the Titan mark
        p.now("Titan owner, the Titan mark chosen", () -> {
            choose("titan");
            p.checkEq("the look in force has the Titan mark", SupporterStyles.look(p.level, p.colony).emblem(), "titan");
        });
        dusk("big dusk show (Titan mark)", "titan", Fireworks.SHOW_ROCKETS);
        dusk("a sparkle later the same real day (Titan mark)", "titan", Fireworks.SPARKLE_ROCKETS);
        // ---- the Colossus mark
        p.now("the Titan owner chooses the Colossus mark", () -> {
            choose("colossus");
            p.checkEq("the look in force has the Colossus mark", SupporterStyles.look(p.level, p.colony).emblem(), "colossus");
        });
        dusk("Titan owner with the Colossus mark", "colossus", Fireworks.SPARKLE_ROCKETS);
        p.now("a Colossus owner keeps the Colossus mark", () -> {
            p.ownerTier("colossus");
            p.checkEq("the look in force has the Colossus mark", SupporterStyles.look(p.level, p.colony).emblem(), "colossus");
        });
        dusk("Colossus owner with the Colossus mark", "colossus", Fireworks.SPARKLE_ROCKETS);
        p.now("a Colossus owner whose saved choice is the Titan mark", () -> {
            choose("titan");
            p.checkEq("the Titan mark is above his tier: no mark (Classic, not the lower paid one)", SupporterStyles.look(p.level, p.colony).emblem(), "none");
        });
        dusk("Colossus owner with the Titan mark saved", null, Fireworks.SPARKLE_ROCKETS);
        p.now("a Waker", () -> p.ownerTier("waker"));
        dusk("Waker", null, Fireworks.SPARKLE_ROCKETS);
        p.now("no supporter", () -> p.ownerTier(null));
        dusk("no supporter", null, Fireworks.SPARKLE_ROCKETS);
        p.now("a Titan again, the mark switched off", () -> {
            p.ownerTier("titan");
            choose("none");
            p.checkEq("the look in force has no mark", SupporterStyles.look(p.level, p.colony).emblem(), "none");
        });
        dusk("Titan owner with the mark none", null, Fireworks.SPARKLE_ROCKETS);
        p.now("a Titan with the Titan mark and supporterLooks off", () -> {
            choose("titan");
            p.looks(false);
            p.checkEq("the look in force is Classic", SupporterStyles.look(p.level, p.colony), Look.CLASSIC);
        });
        dusk("supporterLooks off", null, Fireworks.SPARKLE_ROCKETS);
        p.now("supporterLooks on again: the choice was kept", () -> {
            p.looks(true);
            p.checkEq("the look in force has the Titan mark again", SupporterStyles.look(p.level, p.colony).emblem(), "titan");
        });
        // ---- the audience: out of range gets nothing
        p.now("the near player walks out of range", () -> CsStyles.stand(near, marker.offset(170, 0, 0)));
        dusk("both players beyond 160 blocks: the burst happens, nobody is sent a point", "titan", Fireworks.SPARKLE_ROCKETS, 0);
        p.now("the near player is back", () -> CsStyles.stand(near, marker.offset(30, 0, 0)));
        // ---- the midnight show
        midnight("midnight show (Titan mark)", 2026, "titan", Fireworks.MIDNIGHT_ROCKETS);
        // ---- never another festival
        p.now("the winter festival", () -> {
            date(WINTER_DAY);
            p.checkEq("the winter festival is on and New Year is not", CalendarManager.current().festivals().days().contains(SeasonsConfig.WINTER_FESTIVAL)
                    && !CalendarManager.current().festivals().days().contains(SeasonsConfig.NEW_YEAR), true);
            gameDay(DUSK);
            p.checkEq("the dusk show is not due in the winter festival", launchDusk(), -1);
        });
        show("a show asked for in the winter festival flies and has no mark", () -> Fireworks.show(p.level, p.colony, 5, Fireworks.Show.DUSK, false), null, 5, 0);
        // ---- no rockets: the Decorator's stock pays
        p.now("New Year again, the stock pays and is empty", () -> {
            date(NY_NEXT);
            needsMaterials(true);
            gameDay(DUSK);
            p.checkEq("no rocket in his stock", stock(), 0);
        });
        show("no rockets in his stock: no show, no mark", this::launchDusk, null, 0, 0);
        p.now("thirty rockets in the Workshop", () -> {
            hand = stock();
            p.check("the rockets fit in the Workshop", ItemHandlerHelper.insertItemStacked(p.hut.getItemHandlerCap(), new ItemStack(Items.FIREWORK_ROCKET, 30), false).isEmpty(), "");
            hand = stock() - hand;
            p.checkEq("the stock holds them", hand, 30);
            gameDay(DUSK);
        });
        show("with the stock paying, the big show takes its sixteen rockets and no more", this::launchDusk, "titan", Fireworks.SHOW_ROCKETS, 1);
        p.now("the stock after the show", () -> {
            p.checkEq("the show took exactly its rockets from the stock (the mark takes none)", stock(), 30 - Fireworks.SHOW_ROCKETS);
            needsMaterials(false);
            gameDay(DUSK);
        });
        // ---- the settings that switch the New Year shows off
        p.now("midnightShow switched off", () -> midnightShow(false));
        midnight("midnightShow = false: no midnight show, no mark", 2027, null, 0);
        p.now("midnightShow back on, the New Year festival switched off", () -> {
            midnightShow(true);
            newYearOn(false);
            date(LocalDate.of(2027, 12, 31));
            gameDay(DUSK);
            p.checkEq("no New Year day with the festival off", CalendarManager.current().festivals().days().contains(SeasonsConfig.NEW_YEAR), false);
        });
        show("the festival off: no dusk show, no mark", this::launchDusk, null, 0, 0);
        midnight("the festival off: no midnight show, no mark", 2028, null, 0);
        p.now("the festival back on", () -> newYearOn(true));
        // ---- a Classic colony's show is the same show
        p.now("a colony with no mark", () -> {
            choose("none");
            date(LocalDate.of(2029, 12, 31));
        });
        midnight("midnight show with no mark flies the same rockets", 2029, null, Fireworks.MIDNIGHT_ROCKETS);
        p.now("the burst height", this::burstHeight);
        p.now("the end", () -> {
            Emblems.setAudience(null);
            Fireworks.setPresence(null);
            needsMaterials(true);
            p.looks(true);
        });
    }

    // ================================================================ the site

    private void ground() {
        final BlockPos c = p.center;
        marker = c.offset(2, 0, -30);
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                p.level.setBlock(marker.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int dy = 0; dy <= 40; dy++) {
                    p.level.setBlock(marker.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        p.level.setBlock(marker, SeasonsBlocks.FESTIVAL_MARKER.get().defaultBlockState().setValue(FestivalMarkerBlock.FACING, Direction.SOUTH),
                Block.UPDATE_ALL);
    }

    // ================================================================ the bitmaps and the geometry

    private void bitmaps() {
        for (final Map.Entry<String, Emblems.Bitmap> e : Map.of("colossus", Emblems.COLOSSUS, "titan", Emblems.TITAN).entrySet()) {
            final Emblems.Bitmap b = e.getValue();
            final String name = e.getKey();
            p.check(name + " bitmap: at most 24x24 cells", b.width() <= 24 && b.height() <= 24, b.width() + "x" + b.height());
            p.check(name + " bitmap: at most 220 lit points and at least one", b.lit() >= 1 && b.lit() <= 220, "" + b.lit());
            p.check(name + " bitmap: at most 4 colours, every letter has one", b.palette().length <= 4 && highest(b) < b.palette().length,
                    b.palette().length + " colours, highest letter index " + highest(b));
            p.check(name + " bitmap: every row is as long as the first", java.util.Arrays.stream(b.rows()).allMatch(r -> r.length() == b.width()), "");
            p.check(name + " bitmap: the id finds it", Emblems.bitmap(name) == b, "");
        }
        p.check("none and an unknown id have no bitmap", Emblems.bitmap("none") == null && Emblems.bitmap("gold") == null && Emblems.bitmap(null) == null, "");
        for (final Emblems.Bitmap b : List.of(Emblems.COLOSSUS, Emblems.TITAN)) {
            final Vec3 centre = new Vec3(10, 50, -4);
            for (final double[] n : new double[][]{{0, 1}, {1, 0}, {0, -1}, {-3, 4}, {0, 0}}) {
                final List<Vec3> pts = Emblems.points(b, centre, n[0], n[1]);
                final double len = Math.hypot(n[0], n[1]);
                final double ux = len > 0 ? n[0] / len : 0;
                final double uz = len > 0 ? n[1] / len : 1;
                final double rx = uz;
                final double rz = -ux;                     // the viewer's right, worked out apart from the mod: facing -n, right = (nz, -nx)
                final String at = "normal (" + n[0] + ", " + n[1] + "), " + b.width() + "x" + b.height();
                p.checkEq("geometry: one point per lit cell, " + at, pts.size(), b.lit());
                boolean flat = true;
                double minAcross = Double.MAX_VALUE;
                double maxAcross = -Double.MAX_VALUE;
                double minUp = Double.MAX_VALUE;
                double maxUp = -Double.MAX_VALUE;
                for (final Vec3 v : pts) {
                    flat &= Math.abs((v.x - centre.x) * ux + (v.z - centre.z) * uz) < 1e-9;
                    final double across = (v.x - centre.x) * rx + (v.z - centre.z) * rz;
                    minAcross = Math.min(minAcross, across);
                    maxAcross = Math.max(maxAcross, across);
                    minUp = Math.min(minUp, v.y - centre.y);
                    maxUp = Math.max(maxUp, v.y - centre.y);
                }
                p.check("geometry: a vertical plane through the centre facing the viewer, " + at, flat, "");
                // every point is where its cell says (column across, row up), the first column on the viewer's left
                final char[] letters = b.letters();
                boolean placed = pts.size() == letters.length;
                int k = 0;
                for (int row = 0; placed && row < b.height(); row++) {
                    for (int col = 0; placed && col < b.width(); col++) {
                        if (b.rows()[row].charAt(col) == '.') {
                            continue;
                        }
                        final Vec3 v = pts.get(k++);
                        placed &= Math.abs((v.x - centre.x) * rx + (v.z - centre.z) * rz - (col - (b.width() - 1) / 2.0) * Emblems.CELL) < 1e-9
                                && Math.abs(v.y - centre.y - ((b.height() - 1) / 2.0 - row) * Emblems.CELL) < 1e-9;
                    }
                }
                p.check("geometry: every point is at its cell's column across and row up, " + at, placed, "");
                p.check("geometry: it fits the bitmap's box at half a block a cell, " + at, maxAcross - minAcross <= (b.width() - 1) * Emblems.CELL + 1e-9
                        && maxUp - minUp <= (b.height() - 1) * Emblems.CELL + 1e-9, (maxAcross - minAcross) + " x " + (maxUp - minUp));
            }
        }
        // the world's own left and right, worked out by hand: a viewer south of the mark faces north and has east on his right
        // (the x of the points grows with the column), a viewer east of it faces west and has north on his right (z shrinks),
        // one north of it has west on his right (x shrinks)
        final Emblems.Bitmap flag = Emblems.TITAN;
        final Vec3 mid = new Vec3(0, 50, 0);
        final List<Vec3> south = Emblems.points(flag, mid, 0, 5);
        final List<Vec3> east = Emblems.points(flag, mid, 5, 0);
        final List<Vec3> north = Emblems.points(flag, mid, 0, -5);
        final String bottom = flag.rows()[flag.height() - 1];                // the crown's bottom row starts in its first column
        p.check("the crown's bottom row starts in column 0", bottom.charAt(0) != '.', bottom);
        final int bottomFirst = flag.lit() - bottom.replace(".", "").length();   // index of that cell among the points
        p.check("geometry: seen from the south the first column is to the west, from the east to the south, from the north to the east",
                south.get(bottomFirst).x < -4 && east.get(bottomFirst).z > 4 && north.get(bottomFirst).x > 4,
                south.get(bottomFirst) + " " + east.get(bottomFirst) + " " + north.get(bottomFirst));
        p.check("the mark is centred at the burst height, and never lower than the floor keeps it", Emblems.centre(marker, Emblems.COLOSSUS).y
                >= marker.getY() + 1.1 + Math.max(Emblems.BURST_HEIGHT, Emblems.COLOSSUS.height() * Emblems.CELL / 2 + Emblems.FLOOR) - 1e-9,
                String.valueOf(Emblems.centre(marker, Emblems.COLOSSUS)));
    }

    private static int highest(final Emblems.Bitmap b) {
        int top = -1;
        for (final String row : b.rows()) {
            for (final char c : row.toCharArray()) {
                if (c != '.') {
                    top = Math.max(top, c - 'a');
                }
            }
        }
        return top;
    }

    // ================================================================ the shows

    /** The server's own dusk poll for this colony, with a player in the claim for the length of the call only. */
    private int launchDusk() {
        present = true;
        try {
            return Fireworks.launchDusk(p.level, p.colony);
        } finally {
            present = false;
        }
    }

    private void dusk(final String what, final String emblem, final int rockets) {
        dusk(what, emblem, rockets, 1);
    }

    private void dusk(final String what, final String emblem, final int rockets, final int playersInRange) {
        p.now("dusk: a new game day", () -> gameDay(DUSK));
        show(what, this::launchDusk, emblem, rockets, playersInRange);
    }

    /** The clock steps over a New Year's midnight of {@code year}: the real midnight path of FestivalDirector.poll. */
    private void midnight(final String what, final int year, final String emblem, final int rockets) {
        p.now("midnight: the clock before it", () -> p.level.setDayTime((p.level.getDayTime() / 24000L + 1) * 24000L + 6000));
        show(what, () -> {
            // the poll before it is in June: a poll that jumps from one New Year day to another would count as a midnight
            CalendarManager.setDateSource(DateSource.fixed(LocalDate.of(year, 6, 1)));
            CalendarManager.refresh(p.server);
            FestivalDirector.poll(p.server);
            CalendarManager.setDateSource(DateSource.fixed(LocalDateTime.of(year, 12, 31, 23, 59, 59)));
            CalendarManager.refresh(p.server);
            FestivalDirector.poll(p.server);
            CalendarManager.setDateSource(DateSource.fixed(LocalDateTime.of(year + 1, 1, 1, 0, 0, 1)));
            CalendarManager.refresh(p.server);
            final int before = Fireworks.shows();
            FestivalDirector.poll(p.server);
            return Fireworks.shows() > before ? rockets : 0;
        }, emblem, rockets, 1);
    }

    /**
     * One show: {@code launch} starts it (returning the rockets it queued, 0 or less for none); {@code emblem} is the mark
     * that must follow (null: none must). Checks the rockets, the delay after the last rocket, the four drawings and the points.
     */
    private void show(final String what, final IntSupplier launch, final String emblem, final int rockets, final int playersInRange) {
        p.step(new CsStyles.Step("show: " + what, 600, true) {
            int bursts0;
            int draws0;
            int rockets0;
            int shows0;
            int points0;
            int queued;
            int lastRocketTick = -1;
            int lastSeenDraws;
            final List<Integer> drawTicks = new ArrayList<>();

            @Override
            void start() {
                bursts0 = Emblems.bursts();
                draws0 = Emblems.draws();
                rockets0 = Fireworks.rockets();
                shows0 = Fireworks.shows();
                points0 = Emblems.pointsSent();
                lastSeenDraws = draws0;
                queued = launch.getAsInt();
            }

            @Override
            boolean tick() {
                follow();
                if (lastRocketTick < 0 && rockets > 0 && Fireworks.rockets() - rockets0 >= rockets) {
                    lastRocketTick = t;
                }
                while (Emblems.draws() > lastSeenDraws) {
                    lastSeenDraws++;
                    drawTicks.add(t);
                }
                if (emblem != null) {
                    return drawTicks.size() >= Emblems.DRAWS;
                }
                return t >= Math.max(rockets, 1) * Fireworks.LAUNCH_GAP_TICKS + Emblems.DELAY + 60;
            }

            @Override
            void end(final boolean done) {
                p.checkEq(what + ": rockets queued", Math.max(queued, 0), rockets);
                p.checkEq(what + ": rockets that took off (the mark adds none)", Fireworks.rockets() - rockets0, rockets);
                p.checkEq(what + ": shows counted", Fireworks.shows() - shows0, rockets > 0 ? 1 : 0);
                if (emblem == null) {
                    p.checkEq(what + ": no mark", Emblems.bursts() - bursts0, 0);
                    p.checkEq(what + ": no drawing", Emblems.draws() - draws0, 0);
                    p.checkEq(what + ": no point sent", Emblems.pointsSent() - points0, 0);
                    return;
                }
                final Emblems.Bitmap bitmap = Emblems.bitmap(emblem);
                p.check(what + ": the mark came", done, "after " + t + " ticks");
                p.checkEq(what + ": exactly one burst", Emblems.bursts() - bursts0, 1);
                p.checkEq(what + ": it is the " + emblem + " mark", Emblems.lastEmblem(), emblem);
                p.checkEq(what + ": four drawings", Emblems.draws() - draws0, Emblems.DRAWS);
                if (drawTicks.size() >= Emblems.DRAWS) {
                    p.check(what + ": the first drawing " + Emblems.DELAY + " ticks after the last rocket took off",
                            lastRocketTick >= 0 && Math.abs(drawTicks.get(0) - lastRocketTick - Emblems.DELAY) <= 1,
                            "last rocket at " + lastRocketTick + ", drawings at " + drawTicks);
                    boolean gaps = true;
                    for (int i = 1; i < drawTicks.size(); i++) {
                        gaps &= drawTicks.get(i) - drawTicks.get(i - 1) == Emblems.DRAW_GAP;
                    }
                    p.check(what + ": the drawings " + Emblems.DRAW_GAP + " ticks apart", gaps, drawTicks.toString());
                }
                p.checkEq(what + ": a drawing sends as many points as the bitmap has lit cells", playersInRange > 0 ? Emblems.lastPoints() : 0,
                        playersInRange > 0 ? bitmap.lit() : 0);
                p.checkEq(what + ": points sent to the players in range, over all drawings", Emblems.pointsSent() - points0,
                        Emblems.DRAWS * bitmap.lit() * playersInRange);
            }
        });
    }

    // ================================================================ the burst height

    /** Follows the rockets of the shows: the height each was last seen at, and the climb of that tick (where it burst, about). */
    private void follow() {
        final AABB box = new AABB(marker).inflate(120, 120, 120);
        final List<FireworkRocketEntity> up = p.level.getEntitiesOfClass(FireworkRocketEntity.class, box);
        final Map<Integer, Boolean> seen = new HashMap<>();
        for (final FireworkRocketEntity e : up) {
            seen.put(e.getId(), true);
            final net.minecraft.world.item.component.Fireworks own = e.getItem().get(net.minecraft.core.component.DataComponents.FIREWORKS);
            // [3] is the height it left from: the top of the block it took off over (the show leaves from roofs, so each rocket has its own)
            final double[] before = flying.get(e.getId());
            flying.put(e.getId(), new double[]{e.getY(), e.getDeltaMovement().y, own == null ? 0 : own.flightDuration(),
                    before != null ? before[3] : Math.floor(e.getY() - 1.1 + 1e-6) + 1.1});
        }
        flying.entrySet().removeIf(en -> {
            if (seen.containsKey(en.getKey())) {
                return false;
            }
            final double h = en.getValue()[0] + en.getValue()[1] - en.getValue()[3];
            heights.add(h);
            byFlight.computeIfAbsent((int) en.getValue()[2], k -> new ArrayList<>()).add(h);
            return true;
        });
    }

    private void burstHeight() {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double sum = 0;
        for (final double h : heights) {
            min = Math.min(min, h);
            max = Math.max(max, h);
            sum += h;
        }
        final int n = heights.size();
        CsStyles.note("rocket burst heights above the launch point (rig measurement): {} rockets, lowest {}, mean {}, highest {}",
                n, String.format("%.1f", min), String.format("%.1f", n == 0 ? 0 : sum / n), String.format("%.1f", max));
        for (final Map.Entry<Integer, List<Double>> e : byFlight.entrySet()) {
            final double lo = e.getValue().stream().mapToDouble(Double::doubleValue).min().orElse(0);
            final double hi = e.getValue().stream().mapToDouble(Double::doubleValue).max().orElse(0);
            final double mean = e.getValue().stream().mapToDouble(Double::doubleValue).average().orElse(0);
            CsStyles.note("rocket burst heights, flight {}: {} rockets, lowest {}, mean {}, highest {}", e.getKey(), e.getValue().size(),
                    String.format("%.1f", lo), String.format("%.1f", mean), String.format("%.1f", hi));
        }
        final double mean = n == 0 ? 0 : sum / n;
        p.check("enough rockets were followed to their burst", n >= 20, "" + n);
        p.check("Emblems.BURST_HEIGHT (" + Emblems.BURST_HEIGHT + ") lies between the lowest and the highest burst measured, within 3 blocks of the mean",
                n > 0 && Emblems.BURST_HEIGHT >= min && Emblems.BURST_HEIGHT <= max && Math.abs(Emblems.BURST_HEIGHT - mean) <= 3,
                String.format("%.1f to %.1f, mean %.1f", min, max, mean));
    }
}
