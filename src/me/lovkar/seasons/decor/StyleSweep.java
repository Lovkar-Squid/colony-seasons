package me.lovkar.seasons.decor;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.block.LargeStarBlock;
import me.lovkar.seasons.block.SupporterPlaqueBlock;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.StyleData;
import me.lovkar.seasons.styles.Styles;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The restyle sweep (0.4.0, chunk S2, build plan 3.4): brings the decorations a colony already has up to its look in
 * force when the look changes (a choice in the Style tab, the owner's tier going up or down, {@code supporterLooks}
 * switched, the end of the start grace). Cosmetic only; it touches nothing but the {@code style}, {@code finish} and
 * {@code shape} of the Decorator's own blocks (and the tree's needles), and only through {@link DecorPlacer#restyle},
 * so the ledger equals the world after every cell.
 *
 * <p><b>Trigger.</b> Every {@link #CHECK_INTERVAL} server ticks, for every level and every colony with a
 * {@link StyleData} row, {@link SupporterStyles#look} is compared with the look the row says is shown; when it differs,
 * {@code shown} becomes the new look and the colony is queued. A choice queues its colony at once
 * ({@link SupporterStyles#queueRestyle}). The first check after MineColonies' colony manager has loaded queues every
 * row, so a sweep cut short by a server stop is finished after the start.</p>
 *
 * <p><b>The sweep.</b> A queued colony's cells are snapshotted at once: every entry of its groups of kind
 * {@code BUILDING} and {@code SQUARE} (not one being taken down) that the look would change. They are worked off at
 * most {@link #RESTYLE_PER_TICK} blocks set per server tick over all colonies, and at most {@link #VISITS_PER_TICK}
 * cells looked at. A cell whose chunk is not loaded is counted as waiting (no chunk is ever loaded for it); a sweep that
 * ends with waiting cells looks at the colony again after {@link #RETRY_TICKS} ticks. A cell the world no longer holds
 * exactly as listed is left to the ordinary rules (a vanilla leaf that only re-read its distance is followed first).
 * A cell the look would not change is left alone. A new look for a colony replaces its old sweep. At the end of a
 * square's group the tree's vanilla leaves are followed and, when needles turned back into spruce leaves, settled to
 * their distance ({@link DecorPlacer#followLeaves}, {@link DecorPlacer#settleLeaves}), as after a placement.</p>
 *
 * <p>The supporter plaque (0.4.0, S4) is looked at in every sweep of its colony: taken down by the exact-state rule when
 * the look has no plaque ({@link DecorPlacer#removeAt}), else its name refreshed. The check also queues a colony whose owner's
 * account name changed. A Titan colony that never chose has no row until its plaque goes up ({@link SupporterStyles#noteShown}).</p>
 *
 * <p>A block a player placed is never in the ledger, so it is never restyled. This class sets no block itself
 * (tools/check_decor.py rule 2: only DecorPlacer does).</p>
 */
public final class StyleSweep {
    private StyleSweep() {
    }

    /** How often, in server ticks, every colony's look in force is compared with the look shown. */
    public static final int CHECK_INTERVAL = 100;
    /** At most this many blocks are restyled per server tick, over all colonies (a large star counts as its two halves). */
    public static final int RESTYLE_PER_TICK = 32;
    /** At most this many cells are looked at per server tick, restyled or not. */
    public static final int VISITS_PER_TICK = 256;
    /** A sweep that ended with cells in unloaded chunks looks at its colony again after this many server ticks. */
    public static final int RETRY_TICKS = 1200;

    /**
     * For the S1 probe modes only (tools/csstyles: tiers, choose, restart-save, restart-load), which write the look shown
     * by hand and read it back: while true the sweep neither checks nor works and a choice queues nothing. Never set
     * by the mod.
     */
    public static volatile boolean holdForTests;

    private record Key(ResourceKey<Level> dimension, int colony) {
    }

    /** One cell to look at, or ({@code pos == null}) the end of a square's group. */
    private record Cell(BlockPos pos, DecorLedger.Owner owner) {
    }

    private static final class Job {
        final Look look;
        final ArrayDeque<Cell> cells = new ArrayDeque<>();
        /** Real cells (not group ends) still in {@link #cells}. */
        int left;
        /** Cells found in unloaded chunks in this pass. */
        int waiting;
        /** Square groups whose needles turned back into spruce leaves in this pass: settled at the group's end. */
        final Set<DecorLedger.Owner> leavesBack = new HashSet<>();
        /** The server tick at which the waiting cells are looked at again; -1 while the pass runs. */
        long retryAt = -1;

        Job(final Look look) {
            this.look = look;
        }
    }

    private static final Map<Key, Job> JOBS = new LinkedHashMap<>();
    /** The owner's account name each colony's plaque was last checked against (a change of owner or of name queues it again). */
    private static final Map<Key, String> NAMES = new HashMap<>();
    private static boolean firstCheckDone;
    private static long restyled;
    private static int lastTick;
    private static int maxTick;
    private static int queued;

    /** One server tick (from {@code DecorEvents}, after its queue): the check every {@link #CHECK_INTERVAL} ticks, then the work. */
    public static void tick(final MinecraftServer server) {
        lastTick = 0;
        if (holdForTests || !DecorEvents.managerLoaded()) {
            return;
        }
        if (!firstCheckDone || server.getTickCount() % CHECK_INTERVAL == 0) {
            check(server, !firstCheckDone);
            firstCheckDone = true;
        }
        work(server);
    }

    /** Compares every row's look in force with the look shown; a colony whose look changed (or every one, {@code all}) is queued. */
    private static void check(final MinecraftServer server, final boolean all) {
        for (final ServerLevel level : server.getAllLevels()) {
            final StyleData data = StyleData.peek(level);
            if (data == null) {
                continue;
            }
            for (final int id : data.colonies()) {
                final IColony colony = colonyOf(level, id);
                if (colony == null) {
                    continue;                         // a deleted colony: SupporterStyles.dropGone drops its row
                }
                final Look look = SupporterStyles.look(level, colony);
                // 0.4.0 (S4): the plaque's name follows the owner's account name; the first check of a start reads it
                final String name = SupporterStyles.ownerName(colony);
                final String known = NAMES.put(new Key(level.dimension(), id), name);
                final boolean renamed = known != null && !known.equals(name);
                if (data.setShown(id, look) || all || renamed) {
                    queue(level, id, look);
                }
            }
        }
    }

    /**
     * Queues a colony's sweep to {@code look}, replacing one it had: the cells to change are snapshotted now. Returns how
     * many there are (0: nothing to change, nothing queued).
     */
    public static int queue(final ServerLevel level, final int colony, final Look look) {
        if (holdForTests || level == null || look == null) {
            return 0;
        }
        final Key key = new Key(level.dimension(), colony);
        final Job job = snapshot(level, colony, look);
        if (job.left == 0) {
            JOBS.remove(key);
            return 0;
        }
        JOBS.put(key, job);
        queued++;
        return job.left;
    }

    /** The cells of the colony's styled groups that {@code look} would change, square groups closed by their end mark. */
    private static Job snapshot(final ServerLevel level, final int colony, final Look look) {
        final Job job = new Job(look);
        final DecorLedger ledger = DecorLedger.peek(level);
        if (ledger == null) {
            return job;
        }
        for (final DecorLedger.GroupView group : ledger.groups(colony)) {
            if (group.removing() || !DecorPlacer.styled(group.owner())) {
                continue;
            }
            int mine = 0;
            for (final Map.Entry<BlockPos, DecorLedger.Entry> e : group.entries().entrySet()) {
                final BlockState recorded = e.getValue().state();
                // the plaque is no look of a block's state: it goes when the look has none, and its name is refreshed otherwise
                if (recorded.getBlock() instanceof SupporterPlaqueBlock || Styles.apply(recorded, look) != recorded) {
                    job.cells.add(new Cell(e.getKey().immutable(), group.owner()));
                    mine++;
                }
            }
            job.left += mine;
            if (mine > 0 && group.owner().kind() == DecorLedger.Kind.SQUARE) {
                job.cells.add(new Cell(null, group.owner()));
            }
        }
        return job;
    }

    private static void work(final MinecraftServer server) {
        int budget = RESTYLE_PER_TICK;
        int visits = VISITS_PER_TICK;
        final long now = server.getTickCount();
        final Iterator<Map.Entry<Key, Job>> it = JOBS.entrySet().iterator();
        while (it.hasNext() && budget > 0 && visits > 0) {
            final Map.Entry<Key, Job> entry = it.next();
            final Key key = entry.getKey();
            Job job = entry.getValue();
            final ServerLevel level = server.getLevel(key.dimension());
            final DecorLedger ledger = level == null ? null : DecorLedger.peek(level);
            if (ledger == null) {
                it.remove();
                continue;
            }
            if (job.retryAt >= 0) {
                if (now < job.retryAt) {
                    continue;
                }
                job = snapshot(level, key.colony(), job.look);   // the waiting cells, and anything else still in the old look
                if (job.left == 0) {
                    it.remove();
                    continue;
                }
                entry.setValue(job);
            }
            boolean full = false;
            while (!job.cells.isEmpty() && budget > 0 && visits > 0) {
                final Cell cell = job.cells.poll();
                if (cell.pos() == null) {
                    endOfSquare(level, ledger, key.colony(), job, cell.owner());
                    continue;
                }
                job.left--;
                visits--;
                final int set = visit(level, ledger, key.colony(), job, cell, budget);
                if (set < 0) {
                    job.cells.addFirst(cell);         // a large star and one block of budget left: both halves next tick
                    job.left++;
                    full = true;
                    break;
                }
                budget -= set;
            }
            if (job.cells.isEmpty()) {
                if (job.waiting > 0) {
                    job.retryAt = now + RETRY_TICKS;
                } else {
                    it.remove();
                }
            }
            if (full) {
                break;
            }
        }
        final int setThisTick = RESTYLE_PER_TICK - budget;
        lastTick = setThisTick;
        maxTick = Math.max(maxTick, setThisTick);
        restyled += setThisTick;
    }

    /** One cell: returns the blocks set (0 to 2), or -1 when a large star would need more than the budget left. */
    private static int visit(final ServerLevel level, final DecorLedger ledger, final int colony, final Job job, final Cell cell,
                             final int budget) {
        final BlockPos pos = cell.pos();
        final DecorLedger.Located at = ledger.at(pos);
        if (at == null || at.colony() != colony || !at.owner().equals(cell.owner())) {
            return 0;                                 // taken down or forgotten since the snapshot
        }
        if (!level.hasChunkAt(pos)) {
            job.waiting++;
            return 0;
        }
        if (at.entry().state().getBlock() instanceof SupporterPlaqueBlock) {
            return plaque(level, ledger, colony, job, pos, at);
        }
        BlockState recorded = at.entry().state();
        final BlockState world = level.getBlockState(pos);
        if (world != recorded) {
            if (!DecorPlacer.leafDistanceOnly(recorded, world)) {
                return 0;                             // changed by someone: the ordinary rules deal with it
            }
            ledger.restate(pos, world);               // our leaf re-read its distance: the entry follows first
            recorded = world;
        }
        final BlockState target = Styles.apply(recorded, job.look);
        if (target == recorded) {
            return 0;
        }
        if (recorded.getBlock() instanceof LargeStarBlock && budget < 2) {
            return -1;
        }
        final int set = DecorPlacer.restyle(level, ledger, pos, recorded, target);
        if (set > 0 && target.getBlock() instanceof LeavesBlock) {
            job.leavesBack.add(cell.owner());
        }
        return set;
    }

    /**
     * A listed plaque (0.4.0, S4, plan section 4): taken down by the exact-state rule when the look has no plaque (a
     * block a player changed or put in its place is left to the ordinary rules), else its name refreshed from the
     * colony owner's account name. Returns the blocks set (0 or 1).
     */
    private static int plaque(final ServerLevel level, final DecorLedger ledger, final int colony, final Job job, final BlockPos pos,
                              final DecorLedger.Located at) {
        if (level.getBlockState(pos) != at.entry().state()) {
            return 0;
        }
        if (!job.look.plaque()) {
            return DecorPlacer.removeAt(level, ledger, colony, at.owner(), pos, DecorPlacer.Stock.FREE).removed();
        }
        DecorPlacer.writePlaqueName(level, pos, colonyOf(level, colony), job.look);
        return 0;
    }

    /** The end of a square's group: its vanilla leaves followed, and settled when needles turned back into spruce leaves. */
    private static void endOfSquare(final ServerLevel level, final DecorLedger ledger, final int colony, final Job job,
                                    final DecorLedger.Owner owner) {
        if (job.leavesBack.remove(owner)) {
            DecorPlacer.settleLeaves(level, ledger, colony, owner);
        }
        DecorPlacer.followLeaves(level, ledger, colony, owner);
    }

    private static IColony colonyOf(final ServerLevel level, final int id) {
        try {
            return IColonyManager.getInstance().getColonyByWorld(id, level);
        } catch (final RuntimeException unavailable) {
            ColonySeasons.LOGGER.debug("Colony {} not looked up for its look: {}", id, unavailable.toString());
            return null;
        }
    }

    // ---------------------------------------------------------------- read by the Style tab and the probes

    /** The colony's cells still waiting for their restyle (left in this pass, plus those found in unloaded chunks); 0 when idle. */
    public static int pending(final ServerLevel level, final int colony) {
        if (level == null) {
            return 0;
        }
        final Job job = JOBS.get(new Key(level.dimension(), colony));
        return job == null ? 0 : job.left + job.waiting;
    }

    /** Whether the colony has a sweep queued or waiting for its retry. */
    public static boolean queued(final ServerLevel level, final int colony) {
        return level != null && JOBS.containsKey(new Key(level.dimension(), colony));
    }

    /** Blocks restyled since the server started. */
    public static long restyled() {
        return restyled;
    }

    /** Blocks restyled in the last server tick. */
    public static int lastTick() {
        return lastTick;
    }

    /** The most blocks restyled in one server tick since the server started (never above {@link #RESTYLE_PER_TICK}). */
    public static int maxTick() {
        return maxTick;
    }

    /** Sweeps queued since the server started. */
    public static int queuedCount() {
        return queued;
    }

    /** Forgets every sweep (server stopped). */
    public static void clear() {
        JOBS.clear();
        NAMES.clear();
        firstCheckDone = false;
        restyled = 0;
        lastTick = 0;
        maxTick = 0;
        queued = 0;
    }
}
