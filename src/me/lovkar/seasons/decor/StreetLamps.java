package me.lovkar.seasons.decor;

import me.lovkar.seasons.block.LanternPostBlock;
import me.lovkar.seasons.block.Lights;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The Decorator's lantern posts light themselves (0.3.0): every post he put up on a marked spot (a ledger entry of a
 * {@link DecorLedger.Kind#STREET} group) is lit from {@link LampClock#LIT_FROM_TICK} to {@link LampClock#LIT_UNTIL_TICK} of the world's day
 * time and unlit by day, for as long as it stands, whether the festival tree is lit or not. The tree's lighting does not
 * switch them ({@link me.lovkar.seasons.festival.TreeLighting}); a post a player placed himself is no ledger entry and
 * stays fully manual.
 *
 * <p>The decision is the day time of the post's own dimension, never the weather ({@link #clock}): a dimension with a
 * fixed time (the Nether, the End) holds one phase for good and so never flickers. A sweep every {@link #INTERVAL}
 * ticks per level looks at the posts of the level's colonies; for each loaded post it applies the current phase once
 * (the phase is the numbered stretch of day or night, {@link LampClock#phaseOf}), so a hand on a post stays until the next dusk or
 * dawn sets it again. Nothing about the phase is saved: after a restart, a {@code /time set}, sleeping through the
 * night or a chunk that loads late, the first sweep that sees the post applies the phase it finds. It reads no unloaded
 * chunk and loads none; a post goes through the same exact-state rule and LIT-only ledger path as the tree's lighting
 * did, so the ledger equals the world and a take-down of a lit or an unlit post both work.</p>
 *
 * <p>A post put up at night comes up lit ({@link #atPlacing}), so the sweep has nothing to do for it.</p>
 */
public final class StreetLamps {
    /** Game ticks between two looks at the posts of a level. */
    public static final int INTERVAL = 20;

    /** Per dimension: the phase each post (by its lower half's position) was last set to. In memory only. */
    private static final Map<ResourceKey<Level>, Map<Long, Long>> APPLIED = new HashMap<>();
    private static boolean held;

    private StreetLamps() {
    }

    // ---------------------------------------------------------------- the clock

    /** The time the level's day runs on: its fixed time when the dimension has one, else the day time. */
    private static long raw(final ServerLevel level) {
        return level.dimensionType().fixedTime().orElse(level.getDayTime());
    }

    /** The time of day, 0 to 23999, of the level. */
    public static long clock(final ServerLevel level) {
        return Math.floorMod(raw(level), LampClock.DAY);
    }

    /** True when the posts of this level belong lit now. */
    public static boolean night(final ServerLevel level) {
        return LampClock.night(clock(level));
    }

    /** The number of the stretch of lit night or unlit day the level is in ({@link LampClock#phaseOf}). */
    static long phase(final ServerLevel level) {
        return LampClock.phaseOf(raw(level));
    }

    // ---------------------------------------------------------------- placing

    /**
     * The state a block goes up in: a Decorator's lantern post (a STREET group) takes {@code lit} from the clock (so a
     * post put up at night comes on lit); every other state is returned as it is.
     */
    static BlockState atPlacing(final ServerLevel level, final DecorLedger.Owner owner, final BlockState state) {
        if (owner.kind() == DecorLedger.Kind.STREET && state.getBlock() instanceof LanternPostBlock) {
            return state.setValue(Lights.LIT, night(level));
        }
        return state;
    }

    /** A post of the mark at {@code mark} was just put up in the phase the level is in: the sweep leaves it to a hand until the next phase. */
    static void placed(final ServerLevel level, final BlockPos mark) {
        APPLIED.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(mark.asLong(), phase(level));
    }

    // ---------------------------------------------------------------- the sweep

    /**
     * One look at the posts of every colony of the level: each loaded post that has not had this phase applied is set to
     * it (both halves), through the exact-state rule. Returns the blocks switched.
     */
    public static int sweep(final ServerLevel level) {
        if (held) {
            return 0;
        }
        final DecorLedger ledger = DecorLedger.peek(level);
        if (ledger == null) {
            return 0;
        }
        final long phase = phase(level);
        final boolean lit = night(level);
        final Map<Long, Long> applied = APPLIED.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        final Set<Long> seen = new HashSet<>();
        int switched = 0;
        for (final int colony : ledger.colonies()) {
            for (final StreetMarks.Mark mark : ledger.marks(colony)) {
                if (mark.type() != StreetMarks.Type.POST) {
                    continue;
                }
                final long key = mark.pos().asLong();
                seen.add(key);
                final Long was = applied.get(key);
                if (was != null && was == phase) {
                    continue;
                }
                final DecorLedger.GroupView group = ledger.group(colony, DecorLedger.Owner.street(mark.pos()));
                if (group == null || !level.hasChunkAt(mark.pos())) {
                    continue;                         // not up, or its chunk is not loaded: looked at again when it is
                }
                switched += set(level, ledger, group.entries().get(mark.pos()), mark.pos(), lit)
                        + set(level, ledger, group.entries().get(mark.pos().above()), mark.pos().above(), lit);
                applied.put(key, phase);
            }
        }
        applied.keySet().retainAll(seen);             // a mark that is gone leaves nothing behind
        if (switched > 0) {
            ledger.flush(level);
        }
        return switched;
    }

    /** Sets one listed half to {@code lit} through {@link DecorPlacer#switchLit} (the posts are the only blocks of ours that are not lights in any other way). */
    private static int set(final ServerLevel level, final DecorLedger ledger, final DecorLedger.Entry entry, final BlockPos pos, final boolean lit) {
        if (entry == null || !(entry.state().getBlock() instanceof LanternPostBlock)) {
            return 0;
        }
        return DecorPlacer.switchLit(level, ledger, pos, entry.state(), lit) ? 1 : 0;
    }

    /** True when the entry at {@code pos} belongs to a street mark's group (a post the tree's lighting leaves alone). */
    public static boolean isStreetPost(final DecorLedger ledger, final BlockPos pos, final BlockState state) {
        if (!(state.getBlock() instanceof LanternPostBlock)) {
            return false;
        }
        final DecorLedger.Located at = ledger.at(pos);
        return at != null && at.owner().kind() == DecorLedger.Kind.STREET;
    }

    // ---------------------------------------------------------------- the probe

    /** For the probe: the sweep stands still while held (a world can be saved with the posts as they were). */
    public static void hold(final boolean on) {
        held = on;
    }

    /** The server stopped: the next server run applies the phase to every post again. */
    static void clear() {
        APPLIED.clear();
        held = false;
    }
}
