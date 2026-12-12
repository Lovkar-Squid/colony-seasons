package me.lovkar.seasons.festival;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;

/**
 * The supporter emblem in the New Year fireworks (0.4.0, build plan section 6): at the end of a colony's New Year show a
 * mark of its owner's tier hangs in the sky for about a second and a half, made of server particles in a point pattern
 * (a small bitmap, one lit cell is one dust point). It appears only when the colony's effective look
 * ({@link SupporterStyles#look}) has the emblem {@code colossus} or {@code titan}; {@link Fireworks} starts it
 * ({@link #fire}) about {@link #DELAY} ticks after the last rocket of a New Year show left the queue, and only when that
 * show launched at least one. It takes no rocket and adds none, and it changes nothing but what the players see: the
 * server decides it, a client never picks it, and with the supporter list unreadable or {@code supporterLooks} off
 * every colony shows no emblem.
 *
 * <p>The pattern is a vertical plane over the launch site ({@link Fireworks#site}) at the height the show's rockets burst,
 * turned to face each player (its normal is the horizontal direction from the site to that player), so everyone sees it
 * head-on. It is sent only to players within {@link #RANGE} blocks of the site, with the particle limiter overridden
 * (the default would drop it beyond 32 blocks), and drawn {@link #DRAWS} times, {@link #DRAW_GAP} ticks apart. The mod
 * has no client switch for it. Vanilla's particle setting does not hide it either: the client draws a particle sent with
 * the limiter overridden whatever that setting is (LevelRenderer.addParticleInternal), as it does for vanilla's own
 * long-distance particles.</p>
 */
public final class Emblems {
    private Emblems() {
    }

    /** Most cells a bitmap is wide or high, and most lit cells it may have (tools/emblems.py --check holds the rows to both). */
    public static final int MAX_SIDE = 24;
    public static final int MAX_POINTS = 220;

    /**
     * Ticks from the last rocket of a show leaving the queue to the emblem: a rocket flies about 20 to 40 ticks before it
     * bursts (flight 2 or 3, {@link #BURST_HEIGHT}), so the mark comes as the last bursts fade (the slowest flight 3
     * rockets are still bursting in its first drawing).
     */
    public static final int DELAY = 30;
    /** The mark is drawn this many times, this many ticks apart: it hangs about 1.5 seconds. */
    public static final int DRAWS = 4;
    public static final int DRAW_GAP = 5;
    /** Players within this many blocks of the launch site see it. */
    public static final double RANGE = 160;
    /** Blocks between two neighbouring cells of a bitmap. */
    public static final double CELL = 0.5;
    /** The dust point's size, and one point in this many also gets a firework spark. */
    public static final float DUST_SIZE = 1.6f;
    public static final int SPARK_EVERY = 4;
    /**
     * [MEASURED] How high above the launch block the show's rockets burst, in blocks. Measured on the rig (csstyles emblem,
     * 12 Dec 2026, after the festival's rockets were given flight 2 or 3 and a show leaves from roofs all over the colony):
     * the probe follows every festive rocket of its shows to its last tick, from the block it took off over, and the mean
     * over flight 2 (54 rockets, 23 to 38 blocks, mean 30) and flight 3 (58 rockets, 37 to 56 blocks, mean 46), which the
     * festive rockets take in turn, is 38. The mark is centred here above the mean height the show's rockets took off from
     * (the square's launch block, or higher when the show went up from roofs), but never so low that its bottom row is
     * nearer than {@link #FLOOR} blocks to the launch block. The probe holds this number between the lowest and the highest
     * burst it measures and within 3 blocks of the mean, so a change in the rockets' flight shows up there.
     */
    public static final double BURST_HEIGHT = 38.0;
    /** Blocks the lowest row of a mark keeps above the launch block, however low the rockets burst. */
    public static final double FLOOR = 3.0;

    // ---------------------------------------------------------------- the bitmaps (tools/emblems.py)

    /** The rows of a bitmap ('.' empty, 'a' to 'd' an index into its palette) and the palette (0xRRGGBB, at most 4 colours). */
    public record Bitmap(String[] rows, int[] palette) {
        public int width() {
            return rows[0].length();
        }

        public int height() {
            return rows.length;
        }

        /** The lit cells: the points one drawing sends. */
        public int lit() {
            return letters().length;
        }

        /** The letter of every lit cell, in reading order (the order {@link #points} gives the positions in). */
        public char[] letters() {
            final StringBuilder out = new StringBuilder();
            for (final String row : rows) {
                for (int i = 0; i < row.length(); i++) {
                    if (row.charAt(i) != '.') {
                        out.append(row.charAt(i));
                    }
                }
            }
            return out.toString().toCharArray();
        }
    }

    // BEGIN GENERATED (tools/emblems.py)
    static final String[] COLOSSUS_ROWS = {
            "......aaaaa......",
            "....aa..a..aa....",
            "...a....a....a...",
            "..a.....a.....a..",
            ".a......a......a.",
            "aaaaaaaaaaaaaaaaa",
            "a...............a",
            "a...............a",
            "a...............a",
            "a.aaaa.....aaaa.a",
            "a...............a",
            "a..bbb.....bbb..a",
            "a.......a.......a",
            "a.......a.......a",
            "a......aaa......a",
            "a...............a",
            ".a.............a.",
            ".a....aaaaa....a.",
            "..a...........a..",
            "...a.........a...",
            "....aa.....aa....",
            "......aaaaa......",
    };
    static final int[] COLOSSUS_PALETTE = {0xA46CF0, 0xFFFFFF};
    static final String[] TITAN_ROWS = {
            "a.........a.........a",
            "..........b..........",
            "b.........b.........b",
            "bb.......b.b.......bb",
            "b.b.....b...b.....b.b",
            "b..b...b.....b...b..b",
            "b...b.b.......b.b...b",
            "b....b.........b....b",
            "b...................b",
            "b...................b",
            "b...................b",
            "b...................b",
            "bbbbbbbbbbbbbbbbbbbbb",
            "bbbbbbbbbbabbbbbbbbbb",
            "bbbbabbbbaaabbbbabbbb",
            "bbbbbbbbbbabbbbbbbbbb",
            "bbbbbbbbbbbbbbbbbbbbb",
    };
    static final int[] TITAN_PALETTE = {0xFFFFFF, 0xF7D055};
    // END GENERATED

    /** The Colossus mark: a colossus head in purple sparks with white eye slits (the design pass's emblem_colossus). */
    public static final Bitmap COLOSSUS = new Bitmap(COLOSSUS_ROWS, COLOSSUS_PALETTE);
    /** The Titan mark: a gold crown with white jewels (the design pass's emblem_crown). */
    public static final Bitmap TITAN = new Bitmap(TITAN_ROWS, TITAN_PALETTE);

    /** The bitmap of an emblem id ({@code colossus}, {@code titan}); null for {@code none} and for an id this build does not know. */
    public static Bitmap bitmap(final String emblem) {
        return "colossus".equals(emblem) ? COLOSSUS : "titan".equals(emblem) ? TITAN : null;
    }

    // ---------------------------------------------------------------- the geometry (pure: the probe reads it)

    /**
     * The world position of every lit cell of {@code bitmap}: a vertical plane through {@code centre}, normal
     * {@code (nx, 0, nz)} (the horizontal direction to the viewer, not necessarily unit length), {@link #CELL} blocks between
     * cells, the first column on the viewer's left and the first row at the top, in reading order.
     */
    public static List<Vec3> points(final Bitmap bitmap, final Vec3 centre, final double nx, final double nz) {
        double length = Math.hypot(nx, nz);
        double ux = 0;
        double uz = 1;                                 // a viewer straight above the site: look from the south
        if (length > 1e-6) {
            ux = nx / length;
            uz = nz / length;
        }
        // the viewer looks along -n; his right-hand side is -n x up = (nz, 0, -nx)
        final double rx = uz;
        final double rz = -ux;
        final List<Vec3> out = new ArrayList<>();
        final double midX = (bitmap.width() - 1) / 2.0;
        final double midY = (bitmap.height() - 1) / 2.0;
        for (int row = 0; row < bitmap.height(); row++) {
            final String cells = bitmap.rows()[row];
            for (int col = 0; col < cells.length(); col++) {
                if (cells.charAt(col) == '.') {
                    continue;
                }
                final double across = (col - midX) * CELL;
                final double up = (midY - row) * CELL;
                out.add(new Vec3(centre.x + rx * across, centre.y + up, centre.z + rz * across));
            }
        }
        return out;
    }

    /** The mark's centre over a launch block: {@link #BURST_HEIGHT} above it, or higher when the mark would come lower than {@link #FLOOR}. */
    public static Vec3 centre(final BlockPos site, final Bitmap bitmap) {
        final double half = bitmap.height() * CELL / 2.0;
        return new Vec3(site.getX() + 0.5, site.getY() + 1.1 + Math.max(BURST_HEIGHT, half + FLOOR), site.getZ() + 0.5);
    }

    // ---------------------------------------------------------------- showing it

    /** One mark that is being drawn: where, which, how many drawings are left and the ticks to the next one. */
    private static final class Burst {
        final ResourceKey<Level> dimension;
        final BlockPos site;
        final Bitmap bitmap;
        int left = DRAWS;
        int wait;

        Burst(final ResourceKey<Level> dimension, final BlockPos site, final Bitmap bitmap) {
            this.dimension = dimension;
            this.site = site;
            this.bitmap = bitmap;
        }
    }

    private static final List<Burst> ACTIVE = new ArrayList<>();
    private static int bursts;
    private static int draws;
    private static int lastPoints;
    private static int sent;
    private static String lastEmblem = "";
    /** Tests replace this ("who sees it?": the probe's fake players are not in the level's player list); null asks the level. */
    private static Function<ServerLevel, Collection<ServerPlayer>> audience;

    /** Marks started since the server started (one per show that showed an emblem). */
    public static int bursts() {
        return bursts;
    }

    /** Drawings done: {@link #DRAWS} per burst once it is over. */
    public static int draws() {
        return draws;
    }

    /** The points of the last drawing to one player: equal to the bitmap's lit cells. */
    public static int lastPoints() {
        return lastPoints;
    }

    /** Points sent to players since the server started, over every drawing. */
    public static int pointsSent() {
        return sent;
    }

    /** The emblem id of the last burst ("" before the first). */
    public static String lastEmblem() {
        return lastEmblem;
    }

    /** Replaces the players who see it (the probe's fake players); null: the level's own. */
    public static void setAudience(final Function<ServerLevel, Collection<ServerPlayer>> who) {
        audience = who;
    }

    static void reset() {
        ACTIVE.clear();
    }

    /**
     * The end of a New Year show of {@code colony} that launched rockets from {@code site}: starts its mark when the colony's
     * effective look has one (Colossus or Titan owner, supporter looks on), else nothing. Never throws on a colony that is
     * gone or a level that is not loaded.
     */
    static void fire(final MinecraftServer server, final ResourceKey<Level> dimension, final int colonyId, final BlockPos site) {
        final ServerLevel level = server.getLevel(dimension);
        final IColony colony = level == null ? null : IColonyManager.getInstance().getColonyByWorld(colonyId, level);
        if (colony == null) {
            return;
        }
        final String emblem = SupporterStyles.look(level, colony).emblem();
        final Bitmap bitmap = bitmap(emblem);
        if (bitmap == null) {
            return;
        }
        bursts++;
        lastEmblem = emblem;
        ACTIVE.add(new Burst(dimension, site.immutable(), bitmap));
    }

    /** Every server tick: the drawings of the marks that are up (the first the tick a burst starts, then every {@link #DRAW_GAP} ticks). */
    static void tick(final MinecraftServer server) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        final Iterator<Burst> it = ACTIVE.iterator();
        while (it.hasNext()) {
            final Burst b = it.next();
            if (b.wait > 0) {
                b.wait--;
                continue;
            }
            final ServerLevel level = server.getLevel(b.dimension);
            if (level != null) {
                draw(level, b);
            }
            b.left--;
            b.wait = DRAW_GAP - 1;
            if (b.left <= 0 || level == null) {
                it.remove();
            }
        }
    }

    /** One drawing, to every player within {@link #RANGE} blocks of the site, each in a plane facing him. */
    private static void draw(final ServerLevel level, final Burst b) {
        draws++;
        final Vec3 at = Vec3.atCenterOf(b.site);
        final Vec3 centre = centre(b.site, b.bitmap);
        final Collection<ServerPlayer> players = audience != null ? audience.apply(level) : new ArrayList<>(level.players());
        for (final ServerPlayer player : players) {
            if (player.level() != level || player.position().distanceToSqr(at) > RANGE * RANGE) {
                continue;
            }
            final List<Vec3> points = points(b.bitmap, centre, player.getX() - at.x, player.getZ() - at.z);
            final char[] letters = b.bitmap.letters();
            for (int i = 0; i < points.size(); i++) {
                final Vec3 point = points.get(i);
                level.sendParticles(player, dust(b.bitmap.palette()[letters[i] - 'a']), true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
                if (i % SPARK_EVERY == 0) {
                    level.sendParticles(player, ParticleTypes.FIREWORK, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
                }
            }
            lastPoints = points.size();
            sent += points.size();
        }
    }

    private static ParticleOptions dust(final int rgb) {
        return new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), DUST_SIZE);
    }
}
