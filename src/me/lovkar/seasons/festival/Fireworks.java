package me.lovkar.seasons.festival;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import it.unimi.dsi.fastutil.ints.IntList;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.block.FestivalMarkerBlock;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.calendar.CalendarManager;
import me.lovkar.seasons.calendar.FestivalCalendar;
import me.lovkar.seasons.colony.BuildingDecorator;
import me.lovkar.seasons.colony.BuildingTownSquare;
import me.lovkar.seasons.colony.DecoratorTexts;
import me.lovkar.seasons.colony.JobDecorator;
import me.lovkar.seasons.decor.DecorLedger;
import me.lovkar.seasons.decor.DecorWork;
import me.lovkar.seasons.decor.Squares;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Tuple;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.items.IItemHandler;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * New Year's fireworks (design 5). On the New Year days, at the first dusk of each real day with a player in the
 * colony, the big show goes up over the whole colony: the rockets leave from the square (the firework crate, else beside
 * the tree: {@link #site}) and from the roofs of the colony's buildings ({@link #spread}), one after another from
 * different places; on the other dusks a smaller sparkle, so the rockets last. If the server runs through real
 * midnight inside the New Year days ({@code events.midnightShow}), the colony's players see a countdown on the action bar and the big show starts at
 * 00:00. Every show uses the firework rockets in the Decorator's stock (his pack, then his hut; a rocket with its
 * own explosions flies as it is, a plain one gets the festival's colours); the Decorator makes the rockets himself (the
 * firework_rocket kit: paper and gunpowder, up to 24, the biggest single show), and with {@code decorator.needsMaterials}
 * off they are free. The rockets of a lit tree are a free greeting.
 *
 * <p>Who launches the dusk show (design 4, Hosting: he "launches the fireworks"): the dusk is after the colonists'
 * bedtime, so on the New Year evenings the mixin keeps the Decorator at work past bedtime while his colony's show is
 * still ahead ({@link #keepUp}); his Launching state takes him to the square, he launches the show there at dusk
 * ({@link #launchDusk}) and goes to bed. The server's own poll ({@link #dusk}) is the fallback: when he is not up (the
 * mixin is not applied, he is ill, hungry or it rains) it launches the show from the square at once, and when he is
 * up it waits {@link #LAUNCH_GRACE} ticks for him. {@link #DECORATOR_LAUNCHES} switches his part off. The midnight
 * show comes at a real hour, whatever the game clock says, so the server launches it. What a show did is noted in
 * {@link FestivalData} (real day of the big show, game day of the last dusk, the midnight), so a restart never repeats
 * one.</p>
 *
 * <p>The server log tells what the dusk did (S10c: in the third in-game test the clock was sprinted through the dusk,
 * the show went up unseen and nothing said so): one INFO line for every dusk show that goes up (colony, rockets, from how many
 * places, the time of day, the game day, by the Decorator or by the server), and one per colony and game day whenever
 * the reason a due dusk show has not gone up changes (no player in the colony, waiting for the Decorator, no square,
 * no Decorator, no rockets).</p>
 */
public final class Fireworks {
    public static final int SHOW_ROCKETS = 16;
    public static final int SPARKLE_ROCKETS = 3;
    public static final int LIGHTING_ROCKETS = 3;
    public static final int MIDNIGHT_ROCKETS = 24;
    /** Dusk on the game clock: the sky is dark enough from 12500, and the window closes at 13800. */
    public static final int DUSK_FROM = 12500;
    public static final int DUSK_UNTIL = 13800;
    /**
     * [O] Whether the Decorator launches the dusk show himself (an owner choice of S7): true, he stays up on the New
     * Year evenings until his colony's show has gone up; false, he goes to bed like everybody else and the server
     * launches it from the square.
     */
    public static final boolean DECORATOR_LAUNCHES = true;
    /** Ticks after {@link #DUSK_FROM} the server waits for a Decorator who is up before it launches the show itself. */
    public static final int LAUNCH_GRACE = 600;
    public static final int COUNTDOWN_SECONDS = 10;
    /** Ticks between two rockets of one show. */
    public static final int LAUNCH_GAP_TICKS = 6;
    /** The New Year shows leave from places at least this many blocks apart (the rockets' jitter is under 1.1 blocks, so two places never blur into one). */
    public static final int MIN_SPREAD = 6;
    /** The festival's own rockets fly this long (or one more): 2 or 3, up to about 45 blocks. A rocket somebody made keeps its own flight. */
    static final int FLIGHT_MIN = 2;
    private static final int[] COLOURS = {0xD8322E, 0xF0C030, 0x3FA34D, 0xF4F1EA, 0x3B6FD0, 0xC75BC2};

    /**
     * One rocket of a running show. {@code paid} is the rocket taken from the Decorator's stock for it (empty for a free
     * one), so a rocket that never takes off goes back to {@code colony}'s Workshop ({@link #refund}). {@code fallback} is the
     * show's own site, where the rocket leaves from when {@code at} (a roof of the colony) is not loaded any more at the
     * time it takes off; it is {@code null} for a rocket that leaves from the site anyway.
     */
    private record Pending(ResourceKey<Level> dimension, BlockPos at, ItemStack rocket, int delay, ItemStack paid, int colony, Run run,
                           BlockPos fallback) {
    }

    /**
     * One New Year show that may end in a supporter emblem ({@link Emblems}): the rockets of it still in the queue
     * ({@code left}) and how many of them took off. When the last one has left the queue and at least one flew, the
     * emblem follows {@link Emblems#DELAY} ticks later ({@link #tickQueue}). A show of another festival, and the lit tree's
     * greeting rockets, have no run.
     */
    private static final class Run {
        final ResourceKey<Level> dimension;
        final int colony;
        final BlockPos site;
        int left;
        int flown;
        /** The heights of the blocks the rockets that flew left from, added up: the emblem hangs at their mean ({@link #emblemSite}). */
        long launchY;
        /** Ticks to the emblem once the queue is through with the show; -1 while rockets are still waiting in it. */
        int wait = -1;

        Run(final ResourceKey<Level> dimension, final int colony, final BlockPos site, final int left) {
            this.dimension = dimension;
            this.colony = colony;
            this.site = site;
            this.left = left;
        }

        /** The square's site, lifted to the mean height the rockets left from when they went up from roofs higher than the square. */
        BlockPos emblemSite() {
            return flown > 0 ? new BlockPos(site.getX(), Math.max(site.getY(), (int) Math.round((double) launchY / flown)), site.getZ()) : site;
        }
    }

    /**
     * The kinds of show, each with the Decorator's status lines: he launched it, it went up from the square without
     * him (the server), the stock was empty.
     */
    public enum Show {
        DUSK(DecoratorTexts.LAUNCHED_DUSK, DecoratorTexts.WENT_UP_DUSK, DecoratorTexts.NO_ROCKETS_DUSK),
        SPARKLE(DecoratorTexts.LAUNCHED_SPARKLE, DecoratorTexts.WENT_UP_SPARKLE, DecoratorTexts.NO_ROCKETS_SPARKLE),
        MIDNIGHT(DecoratorTexts.WENT_UP_MIDNIGHT, DecoratorTexts.WENT_UP_MIDNIGHT, DecoratorTexts.NO_ROCKETS_MIDNIGHT);   // always the server's

        private final String launched;
        private final String wentUp;
        private final String empty;

        Show(final String launched, final String wentUp, final String empty) {
            this.launched = launched;
            this.wentUp = wentUp;
            this.empty = empty;
        }
    }

    private static final List<Pending> QUEUE = new ArrayList<>();
    /** The New Year shows whose rockets are in the queue or whose emblem is still to come. */
    private static final List<Run> RUNS = new ArrayList<>();
    private static LocalDateTime lastNow;
    private static long lastCountdown = -1;
    private static int shows;
    private static int rockets;
    private static int countdowns;
    private static int midnightShows;
    private static int decoratorShows;
    private static int serverShows;
    /** New Year shows whose finale came (the emblem is fired, whether or not the owner has a mark): the probe's count. */
    private static int finales;
    private static volatile int keptUp;
    /** Tests replace this ("is a player in the colony?"); null asks the level's real players. */
    private static BiPredicate<ServerLevel, IColony> presence;
    /** Why each colony's due dusk show has not gone up, by dimension and colony id: the game day and the reason last logged. */
    private static final Map<String, String> WAITING = new HashMap<>();

    private Fireworks() {
    }

    // ---------------------------------------------------------------- for the probe

    public static int shows() {
        return shows;
    }

    /** Rockets that took off since the server started. */
    public static int rockets() {
        return rockets;
    }

    public static int countdowns() {
        return countdowns;
    }

    public static int midnightShows() {
        return midnightShows;
    }

    /** New Year shows whose finale came: the emblem fired once their queue was through ({@link Emblems#DELAY} ticks after the last rocket). */
    public static int finales() {
        return finales;
    }

    /** Dusk shows the Decorator launched himself. */
    public static int decoratorShows() {
        return decoratorShows;
    }

    /** Dusk shows the server launched without him (the fallback). */
    public static int serverShows() {
        return serverShows;
    }

    /** How often the mixin kept a Decorator up for the show (0 when it is not applied). */
    public static int keptUp() {
        return keptUp;
    }

    /** Replaces the "a player is in the colony" test (the probe's fake players are not in the level's player list). */
    public static void setPresence(final BiPredicate<ServerLevel, IColony> test) {
        presence = test;
    }

    /**
     * The server is stopping (Q7, H29): the rockets of a show still queued have been taken from the Decorator's stock but
     * have not flown; they go back to the colony's Workshop now, while the world is still there to save them. Before,
     * a restart in the middle of a dusk show lost up to {@link #SHOW_ROCKETS} of them.
     */
    static void returnQueued(final MinecraftServer server) {
        for (final Pending p : QUEUE) {
            refund(server, p);
        }
        QUEUE.clear();
        RUNS.clear();                                 // the shows that were still up end without their emblem
    }

    /**
     * One queued rocket that will not fly: the rocket taken from the stock for it goes back to its colony's Workshop. Never
     * throws: a failure here must neither stop the server's stop (and its world save) nor keep the rocket in the queue,
     * where the next tick would give it back again.
     */
    private static void refund(final MinecraftServer server, final Pending p) {
        if (p.paid().isEmpty()) {
            return;                                   // a free rocket: nothing was taken
        }
        try {
            final ServerLevel level = server.getLevel(p.dimension());
            final IColony colony = level == null ? null : IColonyManager.getInstance().getColonyByWorld(p.colony(), level);
            final int[] lost = new int[1];
            DecorWork.sinkOf(colony, lost).give(p.paid().copy());
            if (lost[0] > 0) {
                ColonySeasons.LOGGER.info("A queued firework rocket of colony {} did not fly and had no Workshop to go back to: lost", p.colony());
            }
        } catch (final RuntimeException failed) {
            ColonySeasons.LOGGER.warn("A queued firework rocket of colony {} could not go back to its Workshop: lost", p.colony(), failed);
        }
    }

    static void reset() {
        QUEUE.clear();
        RUNS.clear();
        Emblems.reset();
        WAITING.clear();
        lastNow = null;
        lastCountdown = -1;
    }

    // ---------------------------------------------------------------- the clock

    /**
     * Every server tick: the rockets of running shows take off one by one, the emblem of a New Year show follows
     * {@link Emblems#DELAY} ticks after its last rocket left the queue (only if one of its rockets flew), and the emblems
     * that are up are drawn.
     */
    static void tickQueue(final MinecraftServer server) {
        if (!QUEUE.isEmpty()) {
            flyRockets(server);
        }
        if (!RUNS.isEmpty()) {
            endShows(server);
        }
        Emblems.tick(server);
    }

    private static void flyRockets(final MinecraftServer server) {
        final List<Pending> next = new ArrayList<>();
        final Iterator<Pending> it = QUEUE.iterator();
        while (it.hasNext()) {
            final Pending p = it.next();
            if (p.delay() > 0) {
                next.add(new Pending(p.dimension(), p.at(), p.rocket(), p.delay() - 1, p.paid(), p.colony(), p.run(), p.fallback()));
                continue;
            }
            final ServerLevel level = server.getLevel(p.dimension());
            boolean flew = false;
            // its place, else (a roof that is not loaded any more) the show's site, else it cannot take off
            final BlockPos base = level == null ? null : loaded(level, p.at()) ? p.at()
                    : p.fallback() != null && loaded(level, p.fallback()) ? p.fallback() : null;
            final BlockPos from = base == null ? null : clear(level, base);
            if (from == null) {
                refund(server, p);                    // it cannot take off: the rocket it was made of goes back
            } else {
                final RandomSource random = level.getRandom();
                final FireworkRocketEntity entity = new FireworkRocketEntity(level, from.getX() + 0.5 + (random.nextDouble() - 0.5) * 1.5,
                        from.getY() + 1.1, from.getZ() + 0.5 + (random.nextDouble() - 0.5) * 1.5, p.rocket());
                level.addFreshEntity(entity);
                rockets++;
                flew = true;
                if (p.run() != null) {
                    p.run().launchY += from.getY();
                }
            }
            if (p.run() != null) {
                p.run().left--;
                p.run().flown += flew ? 1 : 0;
                if (p.run().left <= 0) {
                    p.run().wait = Emblems.DELAY;    // the last rocket has left the queue: the emblem's countdown starts
                }
            }
        }
        QUEUE.clear();
        QUEUE.addAll(next);
    }

    /** True when the chunk of {@code pos} is loaded (the probe may say otherwise: {@link #setLoadedCheck}). */
    private static boolean loaded(final ServerLevel level, final BlockPos pos) {
        return loadedCheck != null ? loadedCheck.test(level, pos) : level.hasChunkAt(pos);
    }

    /** Tests replace this ("is this place loaded?"); {@code null} asks the level. */
    private static BiPredicate<ServerLevel, BlockPos> loadedCheck;

    /** Replaces the loaded-chunk test of the rockets (the probe unloads a roof that way); {@code null}: the level's own. */
    public static void setLoadedCheck(final BiPredicate<ServerLevel, BlockPos> check) {
        loadedCheck = check;
    }

    /** The countdown of every New Year show whose queue is through: at zero its emblem is fired, if a rocket of it flew. */
    private static void endShows(final MinecraftServer server) {
        final Iterator<Run> it = RUNS.iterator();
        while (it.hasNext()) {
            final Run run = it.next();
            if (run.wait < 0) {
                continue;
            }
            if (run.wait-- > 0) {
                continue;
            }
            it.remove();
            if (run.flown > 0) {
                finales++;
                Emblems.fire(server, run.dimension, run.colony, run.emblemSite());
            }
        }
    }

    /** True when a player is in the colony's claim (or the test says so). */
    static boolean playerIn(final ServerLevel level, final IColony colony) {
        if (presence != null) {
            return presence.test(level, colony);
        }
        return playersIn(level, colony, level.players());
    }

    /** True when one of {@code players} stands in this level inside the colony's claim (the probe hands its fake players in here). */
    public static boolean playersIn(final ServerLevel level, final IColony colony, final Collection<? extends Player> players) {
        for (final Player player : players) {
            if (player.level() == level && colony.isCoordInColony(level, player.blockPosition())) {
                return true;
            }
        }
        return false;
    }

    /** True on the New Year days (forced or real). */
    private static boolean newYearDays(final CalendarManager.Snapshot snapshot) {
        return snapshot != null && snapshot.festivals() != null && snapshot.festivals().days().contains(SeasonsConfig.NEW_YEAR);
    }

    /** True in the dusk hours of the game clock, when the show goes up. */
    public static boolean isDusk(final Level level) {
        final long time = level.getDayTime() % 24000L;
        return time >= DUSK_FROM && time < DUSK_UNTIL;
    }

    /**
     * True while the colony's dusk show of this game day is still to come: a New Year day, before the end of dusk, not
     * shown yet this game day, a player in the colony to see it and a square to launch it from.
     */
    public static boolean duskAhead(final ServerLevel level, final IColony colony) {
        if (!newYearDays(CalendarManager.current()) || level.getDayTime() % 24000L >= DUSK_UNTIL) {
            return false;
        }
        final FestivalData.ColonyState state = FestivalData.of(level).peek(colony.getID());
        if (state != null && state.lastDuskGameDay() == DecorWork.day(level)) {
            return false;
        }
        return playerIn(level, colony) && site(level, colony) != null;
    }

    /**
     * One colony at one poll, the server's part of the dusk show of the New Year days: when the Decorator is up for it
     * (he launches it himself, {@link #launchDusk}) it waits {@link #LAUNCH_GRACE} ticks for him; when he is not, or
     * the grace is over, it launches the show from the square itself.
     */
    static void dusk(final ServerLevel level, final IColony colony, final FestivalData data, final CalendarManager.Snapshot snapshot,
                     final long gameDay) {
        if (!newYearDays(snapshot) || !isDusk(level)) {
            return;
        }
        final FestivalData.ColonyState state = data.peek(colony.getID());
        if (state != null && state.lastDuskGameDay() == gameDay) {
            return;
        }
        if (!playerIn(level, colony)) {
            waiting(level, colony, gameDay, "no player in the colony to see it");
            return;                                   // nobody to see it: the rockets wait
        }
        if (DECORATOR_LAUNCHES && level.getDayTime() % 24000L < DUSK_FROM + LAUNCH_GRACE && decoratorUp(colony)) {
            waiting(level, colony, gameDay, "waiting for the Decorator, who is up to launch it");
            return;                                   // he is up for the show: his to launch
        }
        if (site(level, colony) == null) {
            waiting(level, colony, gameDay, "no square (no festival marker)");
            return;
        }
        if (decorator(colony) == null) {
            waiting(level, colony, gameDay, "no Decorator works in the colony");
            return;
        }
        if (launch(level, colony, data, snapshot, gameDay, false) == 0) {
            waiting(level, colony, gameDay, "no firework rockets in the Decorator's stock");
        }
    }

    /** One INFO line per colony and game day whenever the reason its due dusk show has not gone up changes. */
    private static void waiting(final ServerLevel level, final IColony colony, final long gameDay, final String why) {
        final String key = level.dimension().location() + "#" + colony.getID();
        final String now = gameDay + ":" + why;
        if (!now.equals(WAITING.put(key, now))) {
            ColonySeasons.LOGGER.info("New Year dusk of colony {} (game day {}, time {}): the show has not gone up yet: {}", colony.getID(),
                    gameDay, level.getDayTime() % 24000L, why);
        }
    }

    /**
     * The Decorator launches his colony's dusk show from the square, where he stands (his Launching state, on a New
     * Year evening). Returns the rockets that went up (0 with an empty stock: the show is still due, he tries again),
     * or -1 when no show is due now.
     */
    public static int launchDusk(final ServerLevel level, final IColony colony) {
        if (!isDusk(level) || !duskAhead(level, colony)) {
            return -1;
        }
        return launch(level, colony, FestivalData.of(level), CalendarManager.current(), DecorWork.day(level), true);
    }

    /**
     * The dusk show of game day {@code gameDay}: the big show at the first dusk of the real day, else a sparkle. Only a
     * show that sent rockets up is noted (the dusk, and the big show of the real day) and counted: with an empty stock
     * nothing is noted, so the dusk keeps trying until {@link #DUSK_UNTIL} and rockets that come into his stock during
     * it still give that dusk's show (S9, the S7 hand-off). Returns the rockets queued: 0 for an empty stock, -1 without
     * a square or a Decorator (nothing is noted either way, the next poll tries again).
     */
    private static int launch(final ServerLevel level, final IColony colony, final FestivalData data, final CalendarManager.Snapshot snapshot,
                              final long gameDay, final boolean byDecorator) {
        final int id = colony.getID();
        final FestivalData.ColonyState state = data.peek(id);
        final long realDay = snapshot.date().toEpochDay();
        final boolean big = state == null || state.bigShowRealDay() != realDay;
        final Shown shown = showWhere(level, colony, big ? SHOW_ROCKETS : SPARKLE_ROCKETS, big ? Show.DUSK : Show.SPARKLE, byDecorator);
        final int queued = shown.queued();
        if (queued <= 0) {
            return queued;
        }
        ColonySeasons.LOGGER.info("New Year dusk of colony {} (game day {}, time {}): the {} went up, {} rockets from {} places across the colony, "
                        + "launched by {}", id, gameDay, level.getDayTime() % 24000L, big ? "big show" : "sparkle", queued, shown.places(),
                byDecorator ? "the Decorator" : "the server");
        WAITING.remove(level.dimension().location() + "#" + id);
        data.setDusk(id, gameDay);
        if (big) {
            data.setBigShow(id, realDay);
        }
        if (byDecorator) {
            decoratorShows++;
        } else {
            serverShows++;
        }
        return queued;
    }

    /**
     * True while the colony's Decorator is up for the show: awake and at work (MineColonies' WORK, then WORKING; after
     * bedtime only {@link #keepUp} keeps him so).
     */
    static boolean decoratorUp(final IColony colony) {
        final BuildingDecorator hut = decorator(colony);
        if (hut == null) {
            return false;
        }
        for (final ICitizenData citizen : hut.getAllAssignedCitizen()) {
            if (citizen != null && citizen.getEntity().orElse(null) instanceof EntityCitizen entity && entity.getCitizenAI() != null
                    && (entity.getCitizenAI().getState() == CitizenAIState.WORK || entity.getCitizenAI().getState() == CitizenAIState.WORKING)
                    && (entity.getCitizenSleepHandler() == null || !entity.getCitizenSleepHandler().isAsleep())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Asked by the mixin at the head of {@code CitizenAI.calculateNextState} on every AI decision: true when this
     * colonist is a Decorator who should stay at work past bedtime because his colony's dusk show is still ahead this
     * New Year evening. Only between bedtime and the end of dusk, and never for anybody else (the job is looked at
     * first, so the question is cheap). Everything MineColonies would rightly stop work for still comes first:
     * sickness, mourning, a raid, rain; hunger is asked by the mixin itself.
     */
    public static boolean keepUp(final EntityCitizen citizen) {
        if (!DECORATOR_LAUNCHES || citizen == null) {
            return false;
        }
        final ICitizenData data = citizen.getCitizenData();
        if (data == null || !(data.getJob() instanceof JobDecorator job) || job.getWorkBuilding() == null || data.getColony() == null) {
            return false;
        }
        if (!(citizen.level() instanceof ServerLevel level) || level.isRaining()) {
            return false;
        }
        final long time = level.getDayTime() % 24000L;
        if (time <= Gathering.BEDTIME || time >= DUSK_UNTIL) {
            return false;                             // by day he works anyway; after dusk, bed
        }
        if (data.getCitizenDiseaseHandler() != null && (data.getCitizenDiseaseHandler().isSick() || data.getCitizenDiseaseHandler().isHurt())) {
            return false;
        }
        if (data.getCitizenMournHandler() != null && data.getCitizenMournHandler().isMourning()) {
            return false;
        }
        if (data.getColony().getRaiderManager() != null && data.getColony().getRaiderManager().isRaided()) {
            return false;
        }
        if (!duskAhead(level, data.getColony())) {
            return false;
        }
        keptUp++;
        return true;
    }

    /** Every poll: the countdown in the last seconds before a New Year midnight, and the show at 00:00. */
    static void midnight(final MinecraftServer server, final FestivalData data, final CalendarManager.Snapshot snapshot) {
        final LocalDateTime now = CalendarManager.now();
        final LocalDateTime before = lastNow;
        lastNow = now;
        if (!SeasonsConfig.midnightShow()) {
            return;
        }
        final String forced = snapshot.forced();
        final LocalDate today = now.toLocalDate();
        final LocalDate tomorrow = today.plusDays(1);
        final long left = Duration.between(now, tomorrow.atStartOfDay()).getSeconds();
        if (left >= 1 && left <= COUNTDOWN_SECONDS && left != lastCountdown && newYearOn(today, forced) && newYearOn(tomorrow, forced)) {
            lastCountdown = left;
            countdowns++;
            tell(server, Component.translatable("com.colony_seasons.festival.countdown", left));
        }
        if (before == null || !today.isAfter(before.toLocalDate()) || data.midnightShownDay() == today.toEpochDay()) {
            return;
        }
        if (!newYearOn(before.toLocalDate(), forced) || !newYearOn(today, forced)) {
            return;
        }
        data.setMidnightShown(today.toEpochDay());
        lastCountdown = -1;
        midnightShows++;
        tell(server, Component.translatable("com.colony_seasons.festival.happy_new_year"));
        for (final IColony colony : IColonyManager.getInstance().getAllColonies()) {
            if (colony.getWorld() instanceof ServerLevel level) {
                show(level, colony, MIDNIGHT_ROCKETS, Show.MIDNIGHT, false);
            }
        }
    }

    private static boolean newYearOn(final LocalDate date, final String forced) {
        return FestivalCalendar.fromConfig().at(date).with(forced).days().contains(SeasonsConfig.NEW_YEAR);
    }

    /** The action bar of every online player of a colony that has a show (members, and players standing in it). */
    private static void tell(final MinecraftServer server, final Component line) {
        final Map<UUID, Player> to = new LinkedHashMap<>();
        for (final IColony colony : IColonyManager.getInstance().getAllColonies()) {
            if (!(colony.getWorld() instanceof ServerLevel level) || site(level, colony) == null || decorator(colony) == null) {
                continue;
            }
            for (final Player player : colony.getMessagePlayerEntities()) {
                to.put(player.getUUID(), player);
            }
            for (final ServerPlayer player : level.players()) {
                if (colony.isCoordInColony(level, player.blockPosition())) {
                    to.put(player.getUUID(), player);
                }
            }
        }
        for (final Player player : to.values()) {
            player.displayClientMessage(line, true);
        }
    }

    // ---------------------------------------------------------------- shows

    /**
     * Where the colony's rockets go up (they leave from the top of this block): its firework crate; without one (hut
     * levels 1 and 2 have none) on a Town Square the cell of its {@code launch} tag when the sky is open above it (design
     * 4.1: the launch point); then the centrepiece's cell (the marker, or the square's tree cell) when nothing stands over
     * it, else the floor of the nearest standing place round the tree with open sky above, because the tree's trunk
     * stands on the centrepiece and a rocket started inside it bursts at once; {@code null} without a square or marker.
     */
    public static BlockPos site(final ServerLevel level, final IColony colony) {
        final DecorLedger ledger = DecorLedger.peek(level);
        final Squares.Centre centre = Squares.centre(ledger, colony.getID());
        if (centre == null || !level.hasChunkAt(centre.anchor())
                || !centre.onSquare() && !(level.getBlockState(centre.anchor()).getBlock() instanceof FestivalMarkerBlock)) {
            return null;
        }
        final BlockPos marker = centre.anchor();
        final DecorLedger.GroupView square = ledger.group(colony.getID(), DecorLedger.Owner.square(marker));
        if (square != null) {
            for (final Map.Entry<BlockPos, DecorLedger.Entry> e : square.entries().entrySet()) {
                if (e.getValue().state().is(SeasonsBlocks.FIREWORK_CRATE.get()) && level.getBlockState(e.getKey()) == e.getValue().state()) {
                    return e.getKey();
                }
            }
        }
        if (centre.onSquare()) {
            final BlockPos launch = launchBlock(level, Squares.building(colony, ledger));
            if (launch != null) {
                return launch;
            }
        }
        if (openSky(level, marker.above())) {
            return marker;
        }
        for (final BlockPos spot : Gathering.spots(level, colony, marker)) {
            if (openSky(level, spot)) {
                return spot.below();
            }
        }
        return marker;
    }

    /**
     * The block the rockets leave from at a Town Square's {@code launch} tag (the lowest cell should there be several):
     * the cell itself when something solid stands there, else the floor under it; {@code null} while the tag reads
     * empty, its chunk is not loaded or the sky above it is not open.
     */
    static BlockPos launchBlock(final ServerLevel level, final BuildingTownSquare square) {
        final List<BlockPos> cells = square == null ? null : square.getLocationsFromTag(BuildingTownSquare.TAG_LAUNCH);
        if (cells == null || cells.isEmpty()) {
            return null;
        }
        BlockPos cell = cells.get(0);
        for (final BlockPos other : cells) {
            if (other.compareTo(cell) < 0) {
                cell = other;
            }
        }
        if (!level.hasChunkAt(cell)) {
            return null;
        }
        final BlockPos block = level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() ? cell.below() : cell;
        return openSky(level, block.above()) ? block.immutable() : null;
    }

    /** True when nothing that stops a rocket stands at or above {@code pos} (the motion-blocking heightmap). */
    public static boolean openSky(final ServerLevel level, final BlockPos pos) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY();
    }

    /** The colony's staffed Decorator hut, or {@code null}. */
    static BuildingDecorator decorator(final IColony colony) {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values()) {
            if (b instanceof BuildingDecorator hut && !hut.getAllAssignedCitizen().isEmpty()) {
                return hut;
            }
        }
        return null;
    }

    /**
     * A show of up to {@code count} rockets from the colony's square, taken from the Decorator's stock (free with
     * {@code decorator.needsMaterials} off); {@code byDecorator} says whether he launched it (his status line). Returns
     * the rockets queued (0 when the stock is empty: his status says so, and nothing is counted as a show), or -1 when
     * the colony has no square or no Decorator. On the New Year days the rockets leave from places all over the colony
     * ({@link #spread}), otherwise from the square.
     */
    public static int show(final ServerLevel level, final IColony colony, final int count, final Show what, final boolean byDecorator) {
        return showWhere(level, colony, count, what, byDecorator).queued();
    }

    /** What a show did: the rockets queued (see {@link #show}) and how many different places they leave from. */
    private record Shown(int queued, int places) {
    }

    private static Shown showWhere(final ServerLevel level, final IColony colony, final int count, final Show what, final boolean byDecorator) {
        final BlockPos site = site(level, colony);
        final BuildingDecorator hut = decorator(colony);
        if (site == null || hut == null) {
            return new Shown(-1, 0);
        }
        IItemHandler pack = null;
        JobDecorator job = null;
        for (final ICitizenData citizen : hut.getAllAssignedCitizen()) {
            if (citizen != null) {
                pack = citizen.getInventory();
                job = citizen.getJob() instanceof JobDecorator j ? j : null;
                break;
            }
        }
        final IItemHandler store = hut.getItemHandlerCap();
        final boolean free = !SeasonsConfig.needsMaterials();
        // the New Year shows end in the owner's emblem (a Colossus or Titan colony); no other show does
        final Run run = what == Show.MIDNIGHT || newYearDays(CalendarManager.current()) ? new Run(level.dimension(), colony.getID(), site, 0) : null;
        // and they go up from all over the colony: the rockets are dealt over its roofs, never two in a row from one place
        final List<BlockPos> places = run == null ? List.of(site) : deal(spread(level, colony, site), count, level.getRandom());
        final java.util.Set<BlockPos> used = new java.util.HashSet<>();
        int queued = 0;
        for (int i = 0; i < count; i++) {
            ItemStack rocket = free ? ItemStack.EMPTY : takeRocket(pack);
            if (!free && rocket.isEmpty()) {
                rocket = takeRocket(store);
            }
            if (!free && rocket.isEmpty()) {
                break;
            }
            final BlockPos at = places.size() > i ? places.get(i) : site;
            used.add(at);
            queue(level, at, festive(rocket, level.getRandom()), i * LAUNCH_GAP_TICKS, rocket, colony.getID(), run, site);
            queued++;
        }
        if (queued > 0) {
            shows++;
            if (run != null) {
                run.left = queued;
                RUNS.add(run);
            }
        }
        if (job != null) {
            if (queued > 0) {
                job.setStatus(byDecorator ? what.launched : what.wentUp, queued);
            } else {
                job.setStatus(what.empty);
            }
        }
        return new Shown(queued, used.size());
    }

    /**
     * The places a New Year show can leave from, the square's {@code site} first: the top of what stands at each of the
     * colony's buildings (the Town Squares apart: the square is the site), where the sky is open and the colony's claim
     * and the loaded chunks reach. A place is a block with the rocket leaving from its top; places closer than
     * {@link #MIN_SPREAD} blocks to one already taken are left out. A colony with no other building in loaded chunks gives
     * only the site (today's show).
     */
    static List<BlockPos> spread(final ServerLevel level, final IColony colony, final BlockPos site) {
        final List<BlockPos> out = new ArrayList<>();
        out.add(site);
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values()) {
            if (b instanceof BuildingTownSquare) {
                continue;
            }
            final BlockPos column = column(b);
            final BlockPos top = column == null ? null : roof(level, column);
            if (top == null || !colony.isCoordInColony(level, top)) {
                continue;
            }
            boolean apart = true;
            for (final BlockPos other : out) {
                final int dx = other.getX() - top.getX();
                final int dz = other.getZ() - top.getZ();
                apart &= dx * dx + dz * dz >= MIN_SPREAD * MIN_SPREAD;
            }
            if (apart) {
                out.add(top);
            }
        }
        return out;
    }

    /** The building's middle (its corners' middle when they hold its hut, else the hut). */
    private static BlockPos column(final IBuilding b) {
        final BlockPos hut = b.getPosition();
        final Tuple<BlockPos, BlockPos> corners = b.getCorners();
        if (hut == null) {
            return null;
        }
        if (corners != null && corners.getA() != null && corners.getB() != null) {
            final int x0 = Math.min(corners.getA().getX(), corners.getB().getX());
            final int x1 = Math.max(corners.getA().getX(), corners.getB().getX());
            final int z0 = Math.min(corners.getA().getZ(), corners.getB().getZ());
            final int z1 = Math.max(corners.getA().getZ(), corners.getB().getZ());
            if (x1 > x0 && z1 > z0 && hut.getX() >= x0 - 1 && hut.getX() <= x1 + 1 && hut.getZ() >= z0 - 1 && hut.getZ() <= z1 + 1) {
                return new BlockPos((x0 + x1) / 2, hut.getY(), (z0 + z1) / 2);
            }
        }
        return hut;
    }

    /**
     * The block a rocket leaves from over {@code column}: the top of what stands there (the motion-blocking heightmap), or
     * of what stands in the 3 x 3 columns round it where that is higher, because the rocket's jitter is up to a block
     * wide. {@code null} when one of those chunks is not loaded or nothing stands there.
     */
    private static BlockPos roof(final ServerLevel level, final BlockPos column) {
        final int top = topAround(level, column);
        return top <= level.getMinBuildHeight() + 1 ? null : new BlockPos(column.getX(), top - 1, column.getZ());
    }

    /** The height of the motion-blocking heightmap over {@code column} and the 8 columns round it (the highest); the world's floor when one of them is not loaded. */
    private static int topAround(final ServerLevel level, final BlockPos column) {
        int top = level.getMinBuildHeight();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final BlockPos near = column.offset(dx, 0, dz);
                if (!loaded(level, near)) {
                    return level.getMinBuildHeight();
                }
                top = Math.max(top, level.getHeight(Heightmap.Types.MOTION_BLOCKING, near.getX(), near.getZ()));
            }
        }
        return top;
    }

    /**
     * Where a rocket really takes off over {@code at}: the block itself, or the top of a taller block next to it when its
     * jitter (up to a block wide) could start it inside that block, where it would burst at once.
     */
    private static BlockPos clear(final ServerLevel level, final BlockPos at) {
        final int top = topAround(level, at);
        return top - 1 > at.getY() && top > level.getMinBuildHeight() + 1 ? new BlockPos(at.getX(), top - 1, at.getZ()) : at;
    }

    /**
     * {@code count} places out of {@code places}, in turn: every round holds each place once, in a new random order, and no
     * two rockets in a row leave from the same place (when there are two or more).
     */
    static List<BlockPos> deal(final List<BlockPos> places, final int count, final RandomSource random) {
        final List<BlockPos> out = new ArrayList<>(count);
        final List<BlockPos> round = new ArrayList<>(places);
        while (out.size() < count && !round.isEmpty()) {
            for (int i = round.size() - 1; i > 0; i--) {
                final int j = random.nextInt(i + 1);
                final BlockPos swap = round.get(i);
                round.set(i, round.get(j));
                round.set(j, swap);
            }
            if (round.size() > 1 && !out.isEmpty() && round.get(0).equals(out.get(out.size() - 1))) {
                round.add(round.remove(0));
            }
            out.addAll(round);
        }
        return out.size() > count ? new ArrayList<>(out.subList(0, count)) : out;
    }

    /** A few free rockets from the colony's square (the lit tree's greeting); nothing without a square. */
    static void celebrate(final ServerLevel level, final int colonyId, final int count) {
        final IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, level);
        final BlockPos site = colony == null ? null : site(level, colony);
        if (site == null) {
            return;
        }
        for (int i = 0; i < count; i++) {
            queue(level, site, festive(ItemStack.EMPTY, level.getRandom()), i * LAUNCH_GAP_TICKS * 2, ItemStack.EMPTY, colonyId, null, null);
        }
    }

    private static void queue(final ServerLevel level, final BlockPos at, final ItemStack rocket, final int delay, final ItemStack paid,
                              final int colony, final Run run, final BlockPos fallback) {
        QUEUE.add(new Pending(level.dimension(), at.immutable(), rocket, delay, paid.copy(), colony, run, fallback == null ? null : fallback.immutable()));
    }

    /** One rocket out of a handler, with its components (a rocket somebody made with stars keeps them). */
    private static ItemStack takeRocket(final IItemHandler handler) {
        if (handler == null) {
            return ItemStack.EMPTY;
        }
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (handler.getStackInSlot(slot).is(Items.FIREWORK_ROCKET)) {
                final ItemStack one = handler.extractItem(slot, 1, false);
                if (!one.isEmpty()) {
                    return one;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** The rocket as it flies: its own explosions if it has any, else one in the festival's colours. */
    static ItemStack festive(final ItemStack from, final RandomSource random) {
        final net.minecraft.world.item.component.Fireworks own = from.isEmpty() ? null : from.get(DataComponents.FIREWORKS);
        if (own != null && !own.explosions().isEmpty()) {
            return from.copyWithCount(1);
        }
        final FireworkExplosion.Shape[] shapes = {FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.SMALL_BALL,
                FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};
        final int a = COLOURS[random.nextInt(COLOURS.length)];
        final int b = COLOURS[random.nextInt(COLOURS.length)];
        final FireworkExplosion explosion = new FireworkExplosion(shapes[random.nextInt(shapes.length)], IntList.of(a, b),
                IntList.of(0xFFF6D8), random.nextBoolean(), random.nextInt(3) == 0);
        final ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(FLIGHT_MIN + random.nextInt(2), List.of(explosion)));
        return rocket;
    }
}
