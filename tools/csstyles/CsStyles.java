package me.lovkar.seasons.csstyles;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.ITickingModule;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.colony.BuildingDecorator;
import me.lovkar.seasons.colony.DecoratorModules;
import me.lovkar.seasons.colony.DecoratorSetup;
import me.lovkar.seasons.colony.DecoratorStyleModule;
import me.lovkar.seasons.colony.DecoratorStyleModuleView;
import me.lovkar.seasons.decor.DecorEvents;
import me.lovkar.seasons.decor.StyleSweep;
import me.lovkar.seasons.network.ChooseStylePayload;
import me.lovkar.seasons.network.ChooseStylePayload.Result;
import me.lovkar.seasons.styles.Choice;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.StyleData;
import me.lovkar.seasons.styles.StyleRules;
import me.lovkar.seasons.styles.SupporterStyles;
import me.lovkar.seasons.supporters.Supporters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Headless check of 0.4.0 chunk S1, the supporter looks' server side, on a hand-built colony: a town hall and two
 * Decorator's Workshops placed by hand, the owner a fake player. The supporter list is never fetched here: the probe
 * makes its own listing with its own made-up salt and hashes ({@link Supporters#listingForTests}); nothing in it is a
 * real supporter, salt or hash. Modes (the rig writes the word to probe-mode.txt):
 * <ul>
 *   <li>{@code tiers} (seeded config: supporterLooks false): with looks off the list is never fetched (fetchesStarted 0,
 *       also when asked to) and every colony is Classic; the list's parser (salt, ranks, the booster tag, broken entries,
 *       a short hash, a hash listed twice keeps its higher tier), the hash against a constant worked out by hand, the
 *       look in force for every tier (each part clamped on its own), and the start grace (before the list is read, the
 *       look shown before; at once the choice when it is);</li>
 *   <li>{@code choose}: every answer of {@link ChooseStylePayload#apply}: each refusal saves nothing and marks no hut; a
 *       good choice is written to the file at once and marks both Workshops; one choice per player per 10 ticks; the
 *       owner's tier counts, not the clicker's; the Style tab's bytes read back through its view; a tier change marks
 *       the hut by itself;</li>
 *   <li>{@code restart-save} then {@code restart-load} (tools/restart.sh): the choice and the look shown survive a
 *       restart, an unknown id is kept (also through a save after it), a file of a newer version (written here by hand
 *       on top of the saved one) reads with one warning, and the row of a colony that does not exist is dropped.</li>
 *   <li>{@code place} and {@code restyle} (chunk S2, {@link StyleBlocks}): the looks on the blocks; new pieces go up in
 *       the colony's look, pieces already up are restyled through the ledger.</li>
 *   <li>{@code plaque} (chunk S4, {@link StyleBlocks}): the Titan plaque by the festival tree, put up by the Decorator's
 *       own visit, named, kept, refreshed and taken down by the sweep.</li>
 * </ul>
 * In the S1 modes the restyle sweep is held ({@link StyleSweep#holdForTests}): they write the look shown by hand.
 * Prints "[csstyles] CHECK ...: OK|FAIL" lines and "[csstyles] RESULT csstyles: PASS|FAIL", then halts. The words
 * "error" and "exception" stay out of the details: the rig takes such a line for a failure.
 */
@Mod("colonyseasonsstyles")
public class CsStyles {
    private static final Logger LOGGER = LoggerFactory.getLogger("csstyles");
    private static final int SETUP_TICK = 60;
    private static final long WATCHDOG_SECONDS = 540;

    /** Made up for this probe: no real salt, hash or supporter is in this repository. */
    private static final String SALT = "csstyles-made-up-salt";
    private static final UUID HAND_UUID = UUID.fromString("12345678-1234-4123-8123-123456789abc");
    /** sha256("csstyles-made-up-salt:12345678-1234-4123-8123-123456789abc"), worked out apart from the mod (Python hashlib). */
    private static final String HAND_HASH = "adec137787380af98f2beba84585a10372cd2004663a2c40c52665e72d3f7c08";

    private static final BlockPos HUT_OFFSET = new BlockPos(14, 0, 0);
    private static final BlockPos HUT2_OFFSET = new BlockPos(-10, 0, 6);
    /** A row for a colony that never existed, written into the file by hand before the restart. */
    private static final int GONE_ID = 9999;

    private int ticks;
    private boolean failed;
    private boolean finished;
    private String mode = "";
    private long setupNanos;

    MinecraftServer server;
    ServerLevel level;
    ServerPlayer owner;
    private ServerPlayer stranger;
    private ServerPlayer officer;
    IColony colony;
    BlockPos center;
    BlockPos hutPos;
    BlockPos hut2Pos;
    BuildingDecorator hut;
    BuildingDecorator hut2;
    private BlockPos noColonyPos;
    private BlockPos farPos;

    /** restart-load: what the first look at the file found, before the colonies were ticked. */
    private boolean firstLookDone;
    private boolean firstHadGone;
    private boolean firstHadColony;
    private int firstWarnings = -1;

    private final List<Step> steps = new ArrayList<>();
    private int stepIndex;

    public CsStyles() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
        // read now, before the server starts: in every mode but tiers the list must never be fetched, so the probe's own
        // (empty) listing is in place before the reader's first try at ServerStartedEvent
        try {
            mode = readMode();
        } catch (final Exception unreadable) {
            mode = "";
        }
        if (!"tiers".equals(mode)) {
            Supporters.listingForTests = new Supporters.Listing(SALT, Map.of());
        }
        // the S1 modes write the look shown by hand and read it back: the restyle sweep (S2) must not rewrite it
        StyleSweep.holdForTests = !"place".equals(mode) && !"restyle".equals(mode) && !"plaque".equals(mode);
    }

    // ================================================================ logging

    void check(final String what, final boolean ok, final String detail) {
        LOGGER.info("[csstyles] CHECK {}: {} {}", what, ok ? "OK" : "FAIL", detail);
        failed |= !ok;
    }

    void checkEq(final String what, final Object actual, final Object expected) {
        check(what, Objects.equals(actual, expected), "got " + actual + (Objects.equals(actual, expected) ? "" : ", wanted " + expected));
    }

    static void note(final String text, final Object... args) {
        LOGGER.info("[csstyles] " + text, args);
    }

    // ================================================================ the tick

    private void onTick(final ServerTickEvent.Post event) {
        if (finished) {
            return;
        }
        ticks++;
        server = event.getServer();
        try {
            if (ticks == 1 && "restart-load".equals(mode)) {
                firstLook();
            }
            if (ticks == SETUP_TICK) {
                note("mode '{}'", mode);
                setupNanos = System.nanoTime();
                level = server.overworld();
                plan();
            }
            if (ticks >= SETUP_TICK) {
                if ((System.nanoTime() - setupNanos) / 1_000_000_000L > WATCHDOG_SECONDS) {
                    check("the run finished within " + WATCHDOG_SECONDS + " s of real time", false,
                            "stopped in step " + (stepIndex < steps.size() ? steps.get(stepIndex).name : "-"));
                    finish();
                    return;
                }
                runSteps();
            }
        } catch (final Throwable t) {
            check("the probe ran without a throwable", false, t.toString());
            LOGGER.info("[csstyles] at {}", t.getStackTrace().length > 0 ? t.getStackTrace()[0] : "-");
            finish();
        }
    }

    private void runSteps() {
        if (stepIndex >= steps.size()) {
            finish();
            return;
        }
        final Step step = steps.get(stepIndex);
        if (!step.started) {
            step.started = true;
            if (step.sprint) {
                server.tickRateManager().requestGameToSprint(step.maxTicks + 200);
            }
            step.start();
        }
        step.t++;
        final boolean done = !finished && step.tick();
        if (finished) {
            return;
        }
        if (done || step.t >= step.maxTicks) {
            note("step '{}' ran {} ticks", step.name, step.t);
            step.end(done);
            stepIndex++;
        }
    }

    void finish() {
        if (finished) {
            return;
        }
        finished = true;
        if (server != null) {
            server.tickRateManager().stopSprinting();
        }
        LOGGER.info("[csstyles] RESULT csstyles: {}", failed ? "FAIL" : "PASS");
        if (server != null) {
            server.halt(false);
        }
    }

    private static String readMode() throws Exception {
        final Path file = Path.of("probe-mode.txt");
        return Files.exists(file) ? Files.readString(file, StandardCharsets.US_ASCII).trim() : "";
    }

    /** One stretch of the run: up to {@code maxTicks} server ticks; {@code tick()} returning true ends it early. */
    abstract static class Step {
        final String name;
        final int maxTicks;
        final boolean sprint;
        boolean started;
        int t;

        Step(final String name, final int maxTicks, final boolean sprint) {
            this.name = name;
            this.maxTicks = maxTicks;
            this.sprint = sprint;
        }

        void start() {
        }

        boolean tick() {
            return false;
        }

        void end(final boolean done) {
        }
    }

    void step(final Step step) {
        steps.add(step);
    }

    void now(final String name, final Runnable body) {
        steps.add(new Step(name, 1, false) {
            @Override
            void start() {
                body.run();
            }
        });
    }

    /** Lets the rate limit of one choice per {@link ChooseStylePayload#RATE_TICKS} ticks pass. */
    private void pause() {
        steps.add(new Step("pause", ChooseStylePayload.RATE_TICKS + 2, false) {
        });
    }

    private void plan() {
        switch (mode) {
            case "tiers" -> planTiers();
            case "choose" -> planChoose();
            case "restart-save" -> planRestartSave();
            case "restart-load" -> planRestartLoad();
            case "place" -> new StyleBlocks(this).planPlace();
            case "restyle" -> new StyleBlocks(this).planRestyle();
            case "plaque" -> new StyleBlocks(this).planPlaque();
            case "emblem" -> new StyleEmblems(this).planEmblem();
            default -> {
                check("known mode (tiers, choose, restart-save, restart-load, place, restyle, plaque, emblem)", false, "'" + mode + "'");
                finish();
            }
        }
    }

    // ================================================================ the world and the listing

    void quietWorld() {
        server.setDifficulty(Difficulty.PEACEFUL, true);
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        server.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
    }

    /** supporterLooks switched as the server's config file would (the probe's way: the spec's value, its cache cleared). */
    void looks(final boolean on) {
        try {
            final Field f = SeasonsConfig.class.getDeclaredField("SUPPORTER_LOOKS");
            f.setAccessible(true);
            final ModConfigSpec.BooleanValue b = (ModConfigSpec.BooleanValue) f.get(null);
            b.set(on);
            b.clearCache();
        } catch (final ReflectiveOperationException | ClassCastException unreadable) {
            check("the switch supporters.supporterLooks can be set", false, unreadable.getClass().getSimpleName().replace("Exception", "X"));
        }
        checkEq("supporterLooks is now " + on, SeasonsConfig.supporterLooks(), on);
    }

    /** A supporters.json body as the service writes it, for these players and tiers, with the probe's salt. */
    private static String body(final Map<UUID, String> tiers) {
        final JsonObject root = new JsonObject();
        root.addProperty("salt", SALT);
        final JsonArray list = new JsonArray();
        for (final Map.Entry<UUID, String> e : tiers.entrySet()) {
            final JsonObject one = new JsonObject();
            one.addProperty("h", Supporters.hash(SALT, e.getKey()));
            one.addProperty("tier", e.getValue());
            list.add(one);
        }
        root.add("supporters", list);
        return root.toString();
    }

    /** The owner listed at this tier (null: nobody is listed), through the reader's own parser. */
    void ownerTier(final String tier) {
        Supporters.listingForTests = Supporters.parse(body(tier == null ? Map.of() : Map.of(owner.getUUID(), tier)));
    }

    /** Somebody else (not the owner) listed at this tier, through the reader's own parser (the plaque mode's second owner). */
    void listed(final ServerPlayer who, final String tier) {
        Supporters.listingForTests = Supporters.parse(body(Map.of(who.getUUID(), tier)));
    }

    ServerPlayer stranger() {
        return stranger;
    }

    Block block(final String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(null);
    }

    /** A MineColonies building on a hut block placed by hand. */
    private IBuilding register(final Block hutBlock, final BlockPos at, final int buildingLevel) {
        level.setBlock(at, hutBlock.defaultBlockState(), Block.UPDATE_ALL);
        final BlockEntity be = level.getBlockEntity(at);
        final IBuilding building = be instanceof AbstractTileEntityColonyBuilding te ? colony.getServerBuildingManager().addNewBuilding(te, level) : null;
        if (building != null) {
            building.setCorners(at, at);
            building.setBuildingLevel(buildingLevel);
            building.markDirty();
        }
        return building;
    }

    static void stand(final ServerPlayer player, final BlockPos at) {
        player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    /** A colony with a town hall and two Workshops; the owner, an officer and a stranger as fake players. */
    void buildColony() {
        final int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 2, 2) - 1;
        center = new BlockPos(2, ground + 1, 2);
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        owner = FakePlayerFactory.getMinecraft(level);
        stand(owner, center);
        colony = IColonyManager.getInstance().createColony(level, center, owner, "Styles Test", "Medieval Oak");
        check("the colony is made", colony != null, colony == null ? "none" : "colony " + colony.getID());
        if (colony == null) {
            finish();
            return;
        }
        final Block townHall = block("minecolonies:blockhuttownhall");
        final IBuilding hall = townHall == null ? null : register(townHall, center, 1);
        check("the town hall registers", hall != null, "");
        hutPos = center.offset(HUT_OFFSET);
        hut2Pos = center.offset(HUT2_OFFSET);
        hut = register(DecoratorSetup.HUT.get(), hutPos, 1) instanceof BuildingDecorator d ? d : null;
        hut2 = register(DecoratorSetup.HUT.get(), hut2Pos, 1) instanceof BuildingDecorator d ? d : null;
        check("two Decorator's Workshops register", hut != null && hut2 != null, hut + ", " + hut2);
        check("each Workshop has the Style module", hut != null && hut.getModule(DecoratorModules.STYLE) != null
                && hut2 != null && hut2.getModule(DecoratorModules.STYLE) != null, "");
        if (hut == null || hut2 == null) {
            finish();
            return;
        }
        stranger = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes("csstyles_stranger".getBytes(StandardCharsets.UTF_8)), "csstyles_stranger"));
        final GameProfile officerProfile = new GameProfile(UUID.nameUUIDFromBytes("csstyles_officer".getBytes(StandardCharsets.UTF_8)), "csstyles_officer");
        colony.getPermissions().addPlayer(officerProfile, colony.getPermissions().getRankOfficer());
        officer = FakePlayerFactory.get(level, officerProfile);
        check("the owner and the officer may manage huts, the stranger may not",
                colony.getPermissions().hasPermission(owner, Action.MANAGE_HUTS) && colony.getPermissions().hasPermission(officer, Action.MANAGE_HUTS)
                        && !colony.getPermissions().hasPermission(stranger, Action.MANAGE_HUTS), "");
        note("colony {} at {}, Workshops at {} and {}", colony.getID(), center.toShortString(), hutPos.toShortString(), hut2Pos.toShortString());
    }

    private Path styleFile() {
        final Path root = server.getWorldPath(LevelResource.ROOT);
        return DimensionType.getStorageFolder(level.dimension(), root).resolve("data").resolve(StyleData.FILE + ".dat");
    }

    /** The file as it is on disk now (its "data" tag), or null when there is none. */
    private CompoundTag readFile() {
        try {
            final Path file = styleFile();
            return Files.exists(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data") : null;
        } catch (final java.io.IOException unreadable) {
            check("the file can be read", false, unreadable.getClass().getSimpleName().replace("Exception", "X"));
            return null;
        }
    }

    private byte[] fileBytes() {
        try {
            final Path file = styleFile();
            return Files.exists(file) ? Files.readAllBytes(file) : null;
        } catch (final java.io.IOException unreadable) {
            return null;
        }
    }

    /** The colony's row in a file's data tag, or null. */
    private static CompoundTag row(final CompoundTag data, final int id) {
        if (data == null) {
            return null;
        }
        for (final Tag t : data.getList("colonies", Tag.TAG_COMPOUND)) {
            if (t instanceof CompoundTag one && one.getInt("id") == id) {
                return one;
            }
        }
        return null;
    }

    private static String rowText(final CompoundTag row) {
        return row == null ? "none" : row.getString("style") + "/" + row.getString("star") + "/" + row.getString("emblem") + "/" + row.getByte("plaque");
    }

    StyleData data() {
        return StyleData.get(level);
    }

    // ================================================================ choose: one click

    /** What a refusal must leave alone: the colony's row, the file on disk and the huts' dirty flags. */
    private record Snapshot(boolean has, Choice choice, Look shown, byte[] file) {
        boolean same(final Snapshot o) {
            return has == o.has && Objects.equals(choice, o.choice) && Objects.equals(shown, o.shown) && Arrays.equals(file, o.file);
        }
    }

    private Snapshot snapshot() {
        final StyleData d = data();
        return new Snapshot(d.has(colony.getID()), d.choice(colony.getID()), d.shown(colony.getID()), fileBytes());
    }

    private void clearHuts() {
        hut.clearDirty();
        hut2.clearDirty();
    }

    /** One click that must be refused: the answer, nothing saved, no hut marked, and the answer's chat line exists. */
    private void refused(final String what, final ServerPlayer player, final BlockPos standAt, final BlockPos at, final String part, final String value,
                         final Result want) {
        stand(player, standAt);
        clearHuts();
        final Snapshot before = snapshot();
        final Result got = ChooseStylePayload.apply(player, at, part, value);
        final Snapshot after = snapshot();
        checkEq("refused, " + what + " (" + part + " " + value + ")", got, want);
        check("refused, " + what + ": nothing saved, no Workshop marked", before.same(after) && !hut.isDirty() && !hut2.isDirty(),
                "row " + after.choice() + ", dirty " + hut.isDirty() + "/" + hut2.isDirty());
        check("refused, " + what + ": the chat line has a key", !want.key().isEmpty(), want.key());
    }

    /** One click that must be taken: the answer, the row and the file written at once, both Workshops marked. */
    private void chosen(final String what, final ServerPlayer player, final String part, final String value, final Choice want) {
        stand(player, hutPos.offset(0, 0, 4));
        clearHuts();
        final Result got = ChooseStylePayload.apply(player, hutPos, part, value);
        checkEq("chosen, " + what + " (" + part + " " + value + ")", got, Result.CHOSEN);
        checkEq("chosen, " + what + ": the colony's choice", data().choice(colony.getID()), want);
        final CompoundTag onDisk = row(readFile(), colony.getID());
        checkEq("chosen, " + what + ": the file on disk at once (style/star/emblem/plaque)", rowText(onDisk),
                want.style() + "/" + want.star() + "/" + want.emblem() + "/" + (want.plaque() ? 1 : 0));
        check("chosen, " + what + ": both Workshops are marked for their pages", hut.isDirty() && hut2.isDirty(), hut.isDirty() + "/" + hut2.isDirty());
    }

    /** The Style tab's bytes through its client view: every byte read, the same tab. */
    private DecoratorStyleModule.Tab viewRoundTrip(final String what, final BuildingDecorator which) {
        final DecoratorStyleModule module = which.getModule(DecoratorModules.STYLE);
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
        module.serializeToView(buf);
        final DecoratorStyleModuleView view = new DecoratorStyleModuleView();
        view.deserialize(buf);
        check(what + ": the view reads exactly the bytes the module wrote", buf.readableBytes() == 0, buf.readableBytes() + " left");
        checkEq(what + ": the view's tab is the module's", view.tab(), module.tab());
        return view.tab();
    }

    private static String rowsText(final DecoratorStyleModule.Part part) {
        final StringBuilder sb = new StringBuilder();
        for (final DecoratorStyleModule.Option o : part.rows()) {
            sb.append(o.id()).append(o.unlocked() ? "+" : "-").append(o.rank()).append(' ');
        }
        return sb.toString().trim();
    }

    // ================================================================ tiers

    private void planTiers() {
        step(new Step("looks off: the reader stays quiet", 260, false) {
            @Override
            void end(final boolean done) {
                checkEq("tiers: the seeded config has supporterLooks off", SeasonsConfig.supporterLooks(), false);
                checkEq("looks off: no read of the list was started (server start, " + ticks + " ticks)", Supporters.fetchesStarted(), 0);
                Supporters.refreshAsync();
                checkEq("looks off: asked to read the list, it still starts none", Supporters.fetchesStarted(), 0);
                check("looks off: the reader may not fetch and has read nothing", !Supporters.mayFetch() && !Supporters.listRead(), "");
            }
        });
        now("setup", () -> {
            quietWorld();
            buildColony();
        });
        now("looks off: Classic everywhere", () -> {
            ownerTier("titan");
            final int id = colony.getID();
            data().setChoice(id, new Choice("gold", "shape_1", "titan", true));
            data().setShown(id, new Look("palette_2", "classic", "none", false));
            checkEq("looks off: a Titan owner's colony that chose gold shows Classic", SupporterStyles.look(level, colony), Look.CLASSIC);
            checkEq("looks off: the owner's rank counts as 0", SupporterStyles.ownerRank(colony), 0);
            final DecoratorStyleModule.Tab tab = hut.getModule(DecoratorModules.STYLE).tab();
            check("looks off: the tab says so, supports nothing, every part in force is Classic, no plaque",
                    !tab.looksOn() && tab.supports() == 0 && "classic".equals(tab.part("style").effective()) && "classic".equals(tab.part("star").effective())
                            && "none".equals(tab.part("emblem").effective()) && !tab.plaqueEffective() && !tab.plaqueUnlocked(), String.valueOf(tab));
            check("looks off: only the Classic rows are unlocked", tab.parts().stream().allMatch(p -> p.rows().stream().allMatch(o -> o.unlocked() == (o.rank() == 0))),
                    rowsText(tab.part("style")));
            stand(owner, hutPos.offset(0, 0, 4));
            final Choice before = data().choice(id);
            checkEq("looks off: a choice is refused", ChooseStylePayload.apply(owner, hutPos, "style", "classic"), Result.LOOKS_OFF);
            checkEq("looks off: the refusal changed no choice", data().choice(id), before);
            Supporters.listingForTests = null;
        });
        now("the list's parser and hash", this::parserChecks);
        now("the start grace", () -> {
            final int id = colony.getID();
            Supporters.listingForTests = null;
            looks(true);
            // one tick: the reader's tick (every 100) must not find looks on with no listing of the probe's
            final long ms = SupporterStyles.msSinceStart();
            check("grace: the list has not been read since the start", !Supporters.listRead(), "");
            check("grace: the server started less than " + StyleRules.GRACE_MS + " ms ago", ms > 0 && ms < StyleRules.GRACE_MS, ms + " ms");
            final Look shown = data().shown(id);
            checkEq("grace: before the list is read, the colony keeps the look it showed", SupporterStyles.look(level, colony), shown);
            checkEq("grace: the tab shows that look in force", hut.getModule(DecoratorModules.STYLE).tab().part("style").effective(), "palette_2");
            ownerTier("titan");
            check("grace: the list now read", Supporters.listRead(), "");
            checkEq("grace: read, the choice for the owner's tier at once", SupporterStyles.look(level, colony), new Look("gold", "shape_1", "titan", true));
        });
        now("each tier, each part on its own", () -> {
            final int id = colony.getID();
            final Choice all = new Choice("gold", "shape_1", "titan", true);
            data().setChoice(id, all);
            ownerTier(null);
            checkEq("not listed: Classic", SupporterStyles.look(level, colony), Look.CLASSIC);
            ownerTier("waker");
            checkEq("Waker: gold, the star shape and the Titan mark fall to Classic", SupporterStyles.look(level, colony), Look.CLASSIC);
            ownerTier("colossus");
            checkEq("Colossus: gold and the star shape, the Titan mark falls to none, no plaque", SupporterStyles.look(level, colony),
                    new Look("gold", "shape_1", "none", false));
            checkEq("Colossus: the choice is kept as it was", data().choice(id), all);
            ownerTier("titan");
            checkEq("Titan: everything as chosen", SupporterStyles.look(level, colony), new Look("gold", "shape_1", "titan", true));
            data().setChoice(id, new Choice("palette_3", "classic", "colossus", false));
            ownerTier("waker");
            checkEq("Waker with a palette: the palette, the Colossus mark falls", SupporterStyles.look(level, colony), new Look("palette_3", "classic", "none", false));
            Supporters.listingForTests = Supporters.parse("{\"salt\":\"" + SALT + "\",\"supporters\":[{\"h\":\"" + Supporters.hash(SALT, owner.getUUID())
                    + "\",\"tier\":\"waker\",\"tag\":\"booster\"}]}");
            checkEq("a Discord booster counts as Waker: the palette", SupporterStyles.look(level, colony), new Look("palette_3", "classic", "none", false));
            final DecoratorStyleModule.Tab tab = hut.getModule(DecoratorModules.STYLE).tab();
            checkEq("booster: the tab's style rows", rowsText(tab.part("style")), "classic+0 palette_1+1 palette_2+1 palette_3+1 palette_4+1 gold-2 mantle-3");
            check("booster: the tab says the owner supports, never the tier", tab.supports() == 1, String.valueOf(tab.supports()));
        });
        now("looks off again", () -> {
            ownerTier("titan");
            looks(false);
            checkEq("off again: the Titan colony is Classic", SupporterStyles.look(level, colony), Look.CLASSIC);
            Supporters.listingForTests = null;
            Supporters.refreshAsync();
            checkEq("the whole run with looks off: no read of the list was ever started", Supporters.fetchesStarted(), 0);
        });
    }

    private void parserChecks() {
        checkEq("hash: sha256 of salt:uuid against the value worked out by hand", Supporters.hash(SALT, HAND_UUID), HAND_HASH);
        checkEq("tier names: waker, booster, colossus, titan, others, case and spaces",
                List.of(Supporters.rank("waker"), Supporters.rank("booster"), Supporters.rank(" Colossus "), Supporters.rank("TITAN"),
                        Supporters.rank("emperor"), Supporters.rank(""), Supporters.rank((String) null)), List.of(1, 1, 2, 3, 0, 0, 0));
        final Map<String, UUID> who = new LinkedHashMap<>();
        for (final String name : List.of("titan", "waker", "booster_tag", "booster_tier", "colossus_upper", "short", "no_tier", "unknown_tier",
                "listed_twice", "not_listed")) {
            who.put(name, UUID.nameUUIDFromBytes(("csstyles_" + name).getBytes(StandardCharsets.UTF_8)));
        }
        final JsonObject root = new JsonObject();
        root.addProperty("salt", SALT);
        final JsonArray list = new JsonArray();
        list.add(entry(Supporters.hash(SALT, who.get("titan")), "titan", null));
        list.add(entry(Supporters.hash(SALT, who.get("waker")), "waker", null));
        list.add(entry(Supporters.hash(SALT, who.get("booster_tag")), "waker", "booster"));
        list.add(entry(Supporters.hash(SALT, who.get("booster_tier")), "booster", null));
        list.add(entry(Supporters.hash(SALT, who.get("colossus_upper")).toUpperCase(java.util.Locale.ROOT), "Colossus", null));
        list.add(entry(Supporters.hash(SALT, who.get("short")).substring(1), "titan", null));
        final JsonObject noTier = new JsonObject();
        noTier.addProperty("h", Supporters.hash(SALT, who.get("no_tier")));
        list.add(noTier);
        list.add(entry(Supporters.hash(SALT, who.get("unknown_tier")), "emperor", null));
        list.add(entry(Supporters.hash(SALT, who.get("listed_twice")), "waker", null));
        list.add(entry(Supporters.hash(SALT, who.get("listed_twice")), "colossus", null));
        list.add(entry(Supporters.hash(SALT, who.get("titan")), "waker", null));
        list.add("not an entry");
        final JsonObject odd = new JsonObject();
        odd.add("h", new JsonObject());
        odd.addProperty("tier", "titan");
        list.add(odd);
        final JsonObject noHash = new JsonObject();
        noHash.addProperty("tier", "titan");
        list.add(noHash);
        root.add("supporters", list);
        final Supporters.Listing parsed = Supporters.parse(root.toString());
        checkEq("parse: the salt", parsed.salt(), SALT);
        checkEq("parse: six good entries kept, every broken one skipped (short hash, no tier, unknown tier, not an object, odd hash, no hash)",
                parsed.byHash().size(), 6);
        Supporters.listingForTests = parsed;
        final List<Integer> ranks = new ArrayList<>();
        for (final UUID id : who.values()) {
            ranks.add(Supporters.rank(id));
        }
        checkEq("ranks: titan, waker, booster tag, booster tier, upper-case colossus, short, no tier, unknown tier, listed twice (max), not listed",
                ranks, List.of(3, 1, 1, 1, 2, 0, 0, 0, 2, 0));
        checkEq("ranks: a hash listed again lower keeps its higher tier", Supporters.rank(who.get("titan")), 3);
        checkEq("ranks: nobody has a rank without a UUID", Supporters.rank((UUID) null), 0);
        Supporters.listingForTests = new Supporters.Listing("another-made-up-salt", parsed.byHash());
        checkEq("ranks: under another salt the same hashes know nobody", Supporters.rank(who.get("titan")), 0);
        Supporters.listingForTests = Supporters.parse("{\"salt\":\"" + SALT + "\"}");
        check("parse: a list without supporters is empty, everyone rank 0", Supporters.listingForTests.byHash().isEmpty() && Supporters.rank(who.get("titan")) == 0, "");
        Supporters.listingForTests = null;
    }

    private static JsonObject entry(final String hash, final String tier, final String tag) {
        final JsonObject one = new JsonObject();
        one.addProperty("h", hash);
        one.addProperty("tier", tier);
        if (tag != null) {
            one.addProperty("tag", tag);
        }
        return one;
    }

    // ================================================================ choose

    private void planChoose() {
        now("setup", () -> {
            quietWorld();
            buildColony();
            if (finished) {
                return;
            }
            ownerTier("colossus");
            // a place outside every colony, loaded; and one far away that no chunk ticket ever loaded
            final int cx = 20;
            final int cz = 20;
            level.setChunkForced(cx, cz, true);
            level.getChunk(cx, cz);
            final int x = cx * 16 + 8;
            final int z = cz * 16 + 8;
            noColonyPos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            farPos = new BlockPos(5000, 64, 5005);
            check("the place outside the colony is loaded, the far one is not", level.isLoaded(noColonyPos) && !level.isLoaded(farPos), "");
        });
        step(new Step("settle", 40, false) {
        });
        now("refusals", () -> {
            check("before any choice: no row, no file", !data().has(colony.getID()) && fileBytes() == null, "");
            refused("20 blocks from the hut", owner, hutPos.offset(0, 0, 20), hutPos, "style", "gold", Result.TOO_FAR);
            refused("far away and not loaded, 20 blocks off", owner, farPos.offset(0, 0, -20), farPos, "style", "gold", Result.TOO_FAR);
            check("the range check touched no chunk", !level.isLoaded(farPos), "");
            refused("a hut in an unloaded chunk", owner, farPos.offset(0, 0, -5), farPos, "style", "gold", Result.UNLOADED);
            check("the loaded check touched no chunk", !level.isLoaded(farPos), "");
            refused("no colony there", owner, noColonyPos.offset(0, 0, 3), noColonyPos, "style", "gold", Result.NO_COLONY);
            final BlockPos empty = center.offset(6, 0, 6);
            refused("no building there", owner, empty.offset(0, 0, 3), empty, "style", "gold", Result.NO_BUILDING);
            refused("a player who may not manage huts", stranger, hutPos.offset(0, 0, 4), hutPos, "style", "gold", Result.NO_PERMISSION);
            refused("the town hall", owner, center.offset(0, 0, 4), center, "style", "gold", Result.NOT_A_DECORATOR);
            looks(false);
            refused("supporter looks off", owner, hutPos.offset(0, 0, 4), hutPos, "style", "gold", Result.LOOKS_OFF);
            looks(true);
            refused("an unknown part", owner, hutPos.offset(0, 0, 4), hutPos, "colour", "gold", Result.UNKNOWN_PART);
            refused("an empty part", owner, hutPos.offset(0, 0, 4), hutPos, "", "gold", Result.UNKNOWN_PART);
            refused("an unknown look", owner, hutPos.offset(0, 0, 4), hutPos, "style", "rainbow", Result.UNKNOWN_VALUE);
            refused("a style id as a star", owner, hutPos.offset(0, 0, 4), hutPos, "star", "gold", Result.UNKNOWN_VALUE);
            refused("the plaque neither on nor off", owner, hutPos.offset(0, 0, 4), hutPos, "plaque", "maybe", Result.UNKNOWN_VALUE);
            refused("Mantle for a Colossus owner", owner, hutPos.offset(0, 0, 4), hutPos, "style", "mantle", Result.LOCKED);
            refused("the Titan mark for a Colossus owner", owner, hutPos.offset(0, 0, 4), hutPos, "emblem", "titan", Result.LOCKED);
            refused("the plaque off for a Colossus owner", owner, hutPos.offset(0, 0, 4), hutPos, "plaque", "off", Result.LOCKED);
            Supporters.listingForTests = Supporters.parse(body(Map.of(owner.getUUID(), "colossus", officer.getUUID(), "titan")));
            refused("Mantle by a Titan officer: the owner's tier counts", officer, hutPos.offset(0, 0, 4), hutPos, "style", "mantle", Result.LOCKED);
            final Component locked = ChooseStylePayload.refusal(Result.LOCKED, "style", "mantle");
            final boolean names = locked.getContents() instanceof TranslatableContents tc && tc.getKey().equals(Result.LOCKED.key())
                    && tc.getArgs().length == 2 && tc.getArgs()[0] instanceof Component look && look.getContents() instanceof TranslatableContents lc
                    && lc.getKey().equals("com.colony_seasons.style.style.mantle") && "Titan".equals(tc.getArgs()[1]);
            check("the locked line names the look and the tier it needs", names, locked.toString());
            check("still no row and no file after every refusal", !data().has(colony.getID()) && fileBytes() == null, "");
        });
        now("a good choice, then one too fast", () -> {
            chosen("gold by the Colossus owner", owner, "style", "gold", new Choice("gold", "classic", "none", true));
            checkEq("gold is in force for a Colossus", SupporterStyles.look(level, colony), new Look("gold", "classic", "none", false));
            refused("a second choice in the same tick", owner, hutPos.offset(0, 0, 4), hutPos, "star", "shape_1", Result.TOO_FAST);
            chosen("the Colossus mark by an officer who supports nothing (his own limit)", officer, "emblem", "colossus",
                    new Choice("gold", "classic", "colossus", true));
            final CompoundTag file = readFile();
            checkEq("the file says version 1", file == null ? -1 : file.getInt("version"), StyleData.VERSION);
        });
        pause();
        now("after the wait, and the Style tab's bytes", () -> {
            chosen("a star shape after 10 ticks", owner, "star", "shape_1", new Choice("gold", "shape_1", "colossus", true));
            final DecoratorStyleModule.Tab tab = viewRoundTrip("Colossus owner", hut);
            check("the tab: looks on, the owner supports, his name for the plaque line", tab.looksOn() && tab.supports() == 1
                    && tab.owner().equals(SupporterStyles.ownerName(colony)) && !tab.owner().isEmpty(), tab.owner());
            checkEq("the tab's style: chosen, in force", tab.part("style").chosen() + " " + tab.part("style").effective(), "gold gold");
            checkEq("the tab's star: chosen, in force", tab.part("star").chosen() + " " + tab.part("star").effective(), "shape_1 shape_1");
            checkEq("the tab's emblem: chosen, in force", tab.part("emblem").chosen() + " " + tab.part("emblem").effective(), "colossus colossus");
            checkEq("the tab's style rows for a Colossus", rowsText(tab.part("style")), "classic+0 palette_1+1 palette_2+1 palette_3+1 palette_4+1 gold+2 mantle-3");
            checkEq("the tab's emblem rows for a Colossus", rowsText(tab.part("emblem")), "none+0 colossus+2 titan-3");
            checkEq("the tab's plaque: chosen on, not in force, locked; nothing to restyle",
                    tab.plaqueChosen() + " " + tab.plaqueEffective() + " " + tab.plaqueUnlocked() + " " + tab.pending(), "true false false 0");
            checkEq("the second Workshop shows the same tab", hut2.getModule(DecoratorModules.STYLE).tab(), tab);
            ownerTier("titan");
        });
        pause();
        now("Titan: Mantle", () -> chosen("Mantle by a Titan owner", owner, "style", "mantle", new Choice("mantle", "shape_1", "colossus", true)));
        pause();
        now("Titan: the plaque off", () -> {
            chosen("the plaque off", owner, "plaque", "off", new Choice("mantle", "shape_1", "colossus", false));
            checkEq("no plaque in force", SupporterStyles.look(level, colony).plaque(), false);
        });
        pause();
        now("Titan: the plaque on", () -> {
            chosen("the plaque on", owner, "plaque", "on", new Choice("mantle", "shape_1", "colossus", true));
            checkEq("Mantle, the star, the mark and the plaque in force", SupporterStyles.look(level, colony), new Look("mantle", "shape_1", "colossus", true));
            final DecoratorStyleModule.Tab tab = viewRoundTrip("Titan owner", hut);
            check("the tab: Mantle in force (the window shows the Signal star), the plaque on and unlocked",
                    "mantle".equals(tab.part("style").effective()) && tab.plaqueEffective() && tab.plaqueUnlocked(), String.valueOf(tab));
        });
        now("the owner drops to Waker: the hut is marked by its colony tick", () -> {
            final DecoratorStyleModule module = hut.getModule(DecoratorModules.STYLE);
            check("the Style module is one of the hut's ticking modules", hut.getModulesByType(ITickingModule.class).contains(module), "");
            module.onColonyTick(colony);
            clearHuts();
            module.onColonyTick(colony);
            check("a colony tick with nothing changed marks nothing", !hut.isDirty(), "");
            ownerTier("waker");
            module.onColonyTick(colony);
            check("a colony tick after the tier changed marks the Workshop for its page, without a click", hut.isDirty(), "");
            checkEq("Waker: every part falls to Classic", SupporterStyles.look(level, colony), Look.CLASSIC);
            checkEq("Waker: the choice is kept for when the tier comes back", data().choice(colony.getID()),
                    new Choice("mantle", "shape_1", "colossus", true));
            final DecoratorStyleModule.Tab tab = viewRoundTrip("Waker owner", hut);
            checkEq("the tab after the drop: chosen mantle, in force classic", tab.part("style").chosen() + " " + tab.part("style").effective(),
                    "mantle classic");
        });
    }

    // ================================================================ restart

    private void planRestartSave() {
        now("setup", () -> {
            quietWorld();
            buildColony();
            if (!finished) {
                ownerTier("titan");
            }
        });
        step(new Step("settle", 40, false) {
        });
        now("save: Mantle", () -> chosen("Mantle", owner, "style", "mantle", new Choice("mantle", "classic", "none", true)));
        pause();
        now("save: a star", () -> chosen("a star shape", owner, "star", "shape_2", new Choice("mantle", "shape_2", "none", true)));
        pause();
        now("save: the plaque off, the look shown, an unknown id, the world saved", () -> {
            chosen("the plaque off", owner, "plaque", "off", new Choice("mantle", "shape_2", "none", false));
            final int id = colony.getID();
            // S2's sweep writes the look shown; here the probe does, through the same call
            data().setShown(id, new Look("palette_2", "shape_1", "colossus", true));
            // an id this version does not know (a later version's emblem, or a removed one): kept as written
            data().setChoice(id, data().choice(id).with("emblem", "comet"));
            data().flush(level);
            check("the world saved", server.saveEverything(false, true, true), "");
            final CompoundTag file = readFile();
            final CompoundTag row = row(file, id);
            checkEq("save: the file on disk (style/star/emblem/plaque)", rowText(row), "mantle/shape_2/comet/0");
            final CompoundTag shown = row == null ? new CompoundTag() : row.getCompound("shown");
            checkEq("save: the look shown in the file", shown.getString("style") + "/" + shown.getString("star") + "/" + shown.getString("emblem") + "/"
                    + shown.getByte("plaque"), "palette_2/shape_1/colossus/1");
            // a file of a later version: version 2, keys this version does not know, and a row of a colony that does not exist
            if (file != null) {
                file.putInt("version", StyleData.VERSION + 1);
                file.putString("later_key", "kept out of the way");
                final ListTag rows = file.getList("colonies", Tag.TAG_COMPOUND);
                for (final Tag t : rows) {
                    ((CompoundTag) t).putString("sparkle", "later");
                }
                final CompoundTag gone = new CompoundTag();
                gone.putInt("id", GONE_ID);
                gone.putString("style", "gold");
                gone.putString("star", "shape_3");
                gone.putString("emblem", "colossus");
                gone.putByte("plaque", (byte) 1);
                rows.add(gone);
                file.put("colonies", rows);
                final CompoundTag root = new CompoundTag();
                root.put("data", file);
                try {
                    NbtIo.writeCompressed(root, styleFile());
                } catch (final java.io.IOException unwritable) {
                    check("the later-version file is written", false, unwritable.getClass().getSimpleName().replace("Exception", "X"));
                }
                checkEq("save: the file now says version 2 with a row for colony " + GONE_ID, readFile().getInt("version") + " "
                        + (row(readFile(), GONE_ID) != null), (StyleData.VERSION + 1) + " true");
            }
            check("save: nothing left to write (the file stays as written by hand)", !data().isDirty(), "");
            note("saving: colony {}, choice {}, shown {}", id, data().choice(id), data().shown(id));
        });
    }

    /** restart-load, the first server tick: what the file gave when it was read (before the sweep's first pass). */
    private void firstLook() {
        final StyleData d = StyleData.peek(server.overworld());
        firstLookDone = true;
        firstHadColony = d != null && d.has(1);
        firstHadGone = d != null && d.has(GONE_ID);
        firstWarnings = StyleData.newerVersionWarnings();
    }

    private void planRestartLoad() {
        step(new Step("load: find the colony again", 2400, false) {
            @Override
            boolean tick() {
                final IColony found = IColonyManager.getInstance().getColonyByWorld(1, level);
                if (found == null || !DecorEvents.managerLoaded()) {
                    return false;
                }
                for (final IBuilding b : found.getServerBuildingManager().getBuildings().values()) {
                    if (b instanceof BuildingDecorator d) {
                        colony = found;
                        hut = d;
                        return t > 20;
                    }
                }
                return false;
            }

            @Override
            void end(final boolean done) {
                check("the colony and its Workshop are back", done, colony == null ? "no colony" : "colony " + colony.getID());
                if (!done) {
                    finish();
                    return;
                }
                quietWorld();
                hutPos = hut.getPosition();
                owner = FakePlayerFactory.getMinecraft(level);
                for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values()) {
                    if (b instanceof BuildingDecorator d && d != hut) {
                        hut2 = d;
                    }
                }
                check("both Workshops are back", hut2 != null, "");
                check("load: at the first server tick the file had given the colony's row and the row of colony " + GONE_ID,
                        firstLookDone && firstHadColony && firstHadGone, firstLookDone + " " + firstHadColony + " " + firstHadGone);
                checkEq("load: the version-2 file was warned about once, at its read", firstWarnings, 1);
                final int id = colony.getID();
                checkEq("load: the choice is back, the unknown emblem id as written", data().choice(id), new Choice("mantle", "shape_2", "comet", false));
                checkEq("load: the look shown is back", data().shown(id), new Look("palette_2", "shape_1", "colossus", true));
                ownerTier("titan");
                checkEq("load: in force for the Titan owner (the unknown emblem shows none)", SupporterStyles.look(level, colony),
                        new Look("mantle", "shape_2", "none", false));
                // the start grace after the restart: before the list is read, the look shown before
                Supporters.listingForTests = null;
                final long ms = SupporterStyles.msSinceStart();
                check("load: the list not read yet, within the grace", !Supporters.listRead() && ms > 0 && ms < StyleRules.GRACE_MS, ms + " ms");
                checkEq("load: in the grace, the look shown before the restart", SupporterStyles.look(level, colony),
                        new Look("palette_2", "shape_1", "colossus", true));
                ownerTier("titan");
                final DecoratorStyleModule.Tab tab = viewRoundTrip("after the restart", hut);
                checkEq("load: the tab's emblem: chosen comet, in force none", tab.part("emblem").chosen() + " " + tab.part("emblem").effective(), "comet none");
                checkEq("load: no read of the real list in the whole run", Supporters.fetchesStarted(), 0);
            }
        });
        step(new Step("load: the row of a colony that does not exist is dropped", SupporterStyles.DROP_INTERVAL + 200, true) {
            @Override
            boolean tick() {
                return !data().has(GONE_ID);
            }

            @Override
            void end(final boolean done) {
                check("load: the row of colony " + GONE_ID + " is dropped by the sweep", done, t + " ticks");
                checkEq("load: the file on disk no longer has it, and it says version 1", (row(readFile(), GONE_ID) == null) + " " + readFile().getInt("version"),
                        "true " + StyleData.VERSION);
                checkEq("load: the unknown emblem id is kept through that save", rowText(row(readFile(), colony.getID())), "mantle/shape_2/comet/0");
            }
        });
        now("load: a choice after the restart", () -> {
            chosen("a star after the restart", owner, "star", "shape_3", new Choice("mantle", "shape_3", "comet", false));
            checkEq("load: still the one warning", StyleData.newerVersionWarnings(), 1);
        });
    }
}
