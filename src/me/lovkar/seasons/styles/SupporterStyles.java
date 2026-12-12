package me.lovkar.seasons.styles;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.calendar.DateSource;
import me.lovkar.seasons.colony.BuildingDecorator;
import me.lovkar.seasons.decor.DecorEvents;
import me.lovkar.seasons.decor.StyleSweep;
import me.lovkar.seasons.supporters.Supporters;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.UUID;

/**
 * The look in force for a colony's decorations, the one function every consumer asks ({@link #look}), and the server
 * side of a choice made in the Decorator's Style tab ({@link #choose}). Cosmetic only: a look changes how the
 * decorations look and nothing else. The server decides every look; a client never picks one for itself.
 *
 * <p>It sets no blocks. Bringing placed decorations to a new look is the restyle sweep ({@code decor/StyleSweep}, chunk
 * S2), which {@link #queueRestyle} starts and {@link #pendingCells} reads; it writes {@link StyleData#setShown}.</p>
 */
public final class SupporterStyles {
    private SupporterStyles() {
    }

    /** The start grace ({@link StyleRules#GRACE_MS}): after a start, a colony keeps the look it showed until the list is read, at most this long. */
    public static final long GRACE_MS = StyleRules.GRACE_MS;

    /** How often, in game ticks, the rows of colonies MineColonies deleted are looked for. */
    public static final int DROP_INTERVAL = 1200;

    /** When this server started (ServerStartedEvent), in wall-clock milliseconds; 0 before it did. */
    private static volatile long startedAt;

    /** Hooks up the start time of the grace and the drop of deleted colonies' rows; called once from the mod constructor. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(SupporterStyles::onStarted);
        NeoForge.EVENT_BUS.addListener(SupporterStyles::onLevelTick);
    }

    private static void onStarted(final ServerStartedEvent event) {
        startedAt = DateSource.wallMillis();
    }

    private static void onLevelTick(final LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % DROP_INTERVAL == 0) {
            dropGone(level);
        }
    }

    /** Milliseconds since this server started; 0 before ServerStartedEvent (the whole start counts as the grace). */
    public static long msSinceStart() {
        final long at = startedAt;
        return at == 0 ? 0 : Math.max(0, DateSource.wallMillis() - at);
    }

    // ---------------------------------------------------------------- the look in force

    /** The colony's owner, or null (the null-safe lookup of Colonies at War's {@code CaravanLookModule.ownerOf}). */
    public static UUID ownerOf(final IColony colony) {
        try {
            return colony == null || colony.getPermissions() == null ? null : colony.getPermissions().getOwner();
        } catch (final Throwable t) {
            return null;
        }
    }

    /** The colony owner's account name, or "" (for the plaque line). */
    public static String ownerName(final IColony colony) {
        try {
            final String name = colony == null || colony.getPermissions() == null ? null : colony.getPermissions().getOwnerName();
            return name == null ? "" : name;
        } catch (final Throwable t) {
            return "";
        }
    }

    /** The supporter rank that counts for this colony: its owner's, 0 with {@code supporterLooks} off and for no owner. */
    public static int ownerRank(final IColony colony) {
        return SeasonsConfig.supporterLooks() ? Supporters.rank(ownerOf(colony)) : 0;
    }

    /**
     * The look in force for this colony's decorations (build plan 2.2): Classic with {@code supporterLooks} off; during
     * the start grace (the list not read since the start, less than {@link #GRACE_MS} gone) the look it showed before;
     * otherwise its choice for its owner's rank. {@code level} is the colony's own level (where its {@link StyleData} is).
     */
    public static Look look(final ServerLevel level, final IColony colony) {
        if (!SeasonsConfig.supporterLooks() || level == null || colony == null) {
            return Look.CLASSIC;
        }
        final StyleData data = StyleData.peek(level);
        final int id = colony.getID();
        final Choice choice = data == null ? Choice.DEFAULT : data.choice(id);
        final Look shown = data == null ? Look.CLASSIC : data.shown(id);
        return StyleRules.inForce(true, Supporters.listRead(), msSinceStart(), shown, choice, Supporters.rank(ownerOf(colony)));
    }

    /**
     * Makes the colony's row in {@link StyleData} when it has none, with {@code look} as the look shown, so the restyle sweep
     * (which only visits colonies with a row) looks after what was put up in it. A colony with a row is left as it is: its
     * shown look is the sweep's to move, never a placement's. Used when the Decorator puts up the plaque of a Titan colony
     * that never made a choice (the plaque is on by default).
     */
    public static void noteShown(final ServerLevel level, final IColony colony, final Look look) {
        if (level == null || colony == null || look == null) {
            return;
        }
        final StyleData data = StyleData.get(level);
        if (!data.has(colony.getID())) {
            data.setShown(colony.getID(), look);
        }
    }

    /** The colony's saved choice ({@link Choice#DEFAULT} when it never chose). */
    public static Choice choice(final ServerLevel level, final IColony colony) {
        final StyleData data = level == null || colony == null ? null : StyleData.peek(level);
        return data == null ? Choice.DEFAULT : data.choice(colony.getID());
    }

    // ---------------------------------------------------------------- a choice

    /**
     * Saves one choice the server has checked ({@code ChooseStylePayload}): the colony's {@link StyleData} row, written
     * at once; the colony queued for its restyle; every Decorator's Workshop of the colony marked dirty, so open Style
     * tabs show the new state; one info line in the log. Returns the colony's choice now.
     */
    public static Choice choose(final ServerLevel level, final IColony colony, final String part, final String value, final String who) {
        final StyleData data = StyleData.get(level);
        final Choice next = data.choice(colony.getID()).with(part, value);
        data.setChoice(colony.getID(), next);
        data.flush(level);
        queueRestyle(level, colony);
        markHuts(colony);
        ColonySeasons.LOGGER.info("Colony {}: {} chose the supporter look {} {} (in force now: {})", colony.getID(), who, part, value, look(level, colony));
        return next;
    }

    /** Marks every Decorator's Workshop of the colony dirty: MineColonies sends the huts' pages again. */
    public static void markHuts(final IColony colony) {
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            if (building instanceof BuildingDecorator) {
                building.markDirty();
            }
        }
    }

    /**
     * Queues the colony for its restyle: the decorations it has up are brought to the look in force, which becomes the
     * look shown in its row ({@link StyleData#setShown}; a colony without a row has nothing styled and gets none).
     */
    public static void queueRestyle(final ServerLevel level, final IColony colony) {
        if (level == null || colony == null || StyleSweep.holdForTests) {
            return;
        }
        final Look now = look(level, colony);
        final StyleData data = StyleData.peek(level);
        if (data != null && data.has(colony.getID())) {
            data.setShown(colony.getID(), now);
        }
        StyleSweep.queue(level, colony.getID(), now);
    }

    /** Decoration cells of the colony still waiting for their restyle, for the Style tab's line ("N left"); 0 when idle. */
    public static int pendingCells(final ServerLevel level, final IColony colony) {
        return level == null || colony == null ? 0 : StyleSweep.pending(level, colony.getID());
    }

    // ---------------------------------------------------------------- deleted colonies

    /**
     * Drops the rows of colonies MineColonies does not have any more, once its colony manager is loaded (before that a
     * missing colony means nothing): the deleted colony's choice must not pass to a new colony that gets its id. Returns
     * the rows dropped. The ledger's own path for deleted colonies ({@code DecorEvents.gone}) reaches only colonies with
     * decorations listed, so this one looks at every row.
     */
    public static int dropGone(final ServerLevel level) {
        if (!DecorEvents.managerLoaded()) {
            return 0;
        }
        final StyleData data = StyleData.peek(level);
        if (data == null) {
            return 0;
        }
        int dropped = 0;
        for (final int id : data.colonies()) {
            if (IColonyManager.getInstance().getColonyByWorld(id, level) == null && data.dropColony(id)) {
                dropped++;
                ColonySeasons.LOGGER.info("Colony {} is gone: its supporter look choice is dropped", id);
            }
        }
        if (dropped > 0) {
            data.flush(level);
        }
        return dropped;
    }
}
