package me.lovkar.seasons.styles;

import me.lovkar.seasons.ColonySeasons;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Each colony's supporter look choice, saved per level as {@code data/colony_seasons_styles.dat}, in the colony's own
 * level like the decoration ledger (MineColonies numbers colonies per dimension). Layout, version 1:
 *
 * <pre>
 * version: 1
 * colonies: [ { id: int, style: str, star: str, emblem: str, plaque: byte,
 *               shown: { style: str, star: str, emblem: str, plaque: byte } } ]
 * </pre>
 *
 * <p>{@code style}, {@code star}, {@code emblem} and {@code plaque} are the colony's {@link Choice}, kept as chosen
 * whatever the owner's tier is now. {@code shown} is the {@link Look} last applied to the world: the start grace answers
 * it ({@link StyleRules#inForce}), and the restyle sweep (chunk S2) compares the look in force against it and writes it.
 * A colony without a row has the default choice ({@link Choice#DEFAULT}: Classic, the plaque on) and shows Classic; a
 * row is written only after a first choice (or a first look shown).</p>
 *
 * <p>The rule of every version of this file is the ledger's: each version only adds. Ids are stored as written, so an id
 * a newer build wrote (a look this build does not know) is kept and written back unchanged, and it counts as Classic
 * ({@link StyleRules#effective}). A file with a newer {@code version} is read for what this version knows, with one
 * warning naming both versions; keys it does not know are ignored. A missing key reads as the default.</p>
 *
 * <p>The row of a colony MineColonies deleted is dropped by {@link SupporterStyles} once the colony manager is loaded.
 * The file is written at once on the server thread when asked ({@link #flush}) and by the level's save, as the ledger
 * is: vanilla would hand it to NeoForge's IO workers.</p>
 */
public final class StyleData extends SavedData {
    public static final String FILE = "colony_seasons_styles";
    /** The file format: 1 (0.4.0, chunk S1). */
    public static final int VERSION = 1;

    /** One colony's row: what it chose and what the world was last given. */
    public record Entry(Choice choice, Look shown) {
    }

    private final Map<Integer, Entry> colonies = new TreeMap<>();

    public static final SavedData.Factory<StyleData> FACTORY = new SavedData.Factory<>(StyleData::new, StyleData::load);

    public StyleData() {
    }

    /** The styles of one level (made on first use; an untouched one writes nothing). */
    public static StyleData get(final ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    /** The styles of one level if they exist (in memory or on disk), else {@code null}; never makes them. */
    public static StyleData peek(final ServerLevel level) {
        return level.getDataStorage().get(FACTORY, FILE);
    }

    // ---------------------------------------------------------------- rows

    /** The colonies with a row, in id order. */
    public List<Integer> colonies() {
        return List.copyOf(colonies.keySet());
    }

    /** Whether this colony has a row (it chose once, or a look was shown). */
    public boolean has(final int id) {
        return colonies.containsKey(id);
    }

    /** The colony's choice: as saved, or {@link Choice#DEFAULT} without a row. */
    public Choice choice(final int id) {
        final Entry e = colonies.get(id);
        return e == null ? Choice.DEFAULT : e.choice();
    }

    /** The look last applied to the colony's world: as saved, or {@link Look#CLASSIC} without a row. */
    public Look shown(final int id) {
        final Entry e = colonies.get(id);
        return e == null ? Look.CLASSIC : e.shown();
    }

    /** Saves a colony's choice (a row is made with nothing shown yet, Classic). True when anything changed. */
    public boolean setChoice(final int id, final Choice choice) {
        final Entry old = colonies.get(id);
        final Entry next = new Entry(choice, old == null ? Look.CLASSIC : old.shown());
        if (next.equals(old)) {
            return false;
        }
        colonies.put(id, next);
        setDirty();
        return true;
    }

    /** Saves the look last applied to a colony's world (chunk S2's sweep). True when anything changed. */
    public boolean setShown(final int id, final Look shown) {
        final Entry old = colonies.get(id);
        final Entry next = new Entry(old == null ? Choice.DEFAULT : old.choice(), shown);
        if (next.equals(old)) {
            return false;
        }
        colonies.put(id, next);
        setDirty();
        return true;
    }

    /** Forgets a colony's row: the colony is gone. True when it had one. */
    public boolean dropColony(final int id) {
        if (colonies.remove(id) == null) {
            return false;
        }
        setDirty();
        return true;
    }

    // ---------------------------------------------------------------- saving

    private int failedWrites;

    /** Writes this file now if anything changed since the last write (a choice must not wait for the next autosave). */
    public void flush(final ServerLevel level) {
        if (!isDirty()) {
            return;
        }
        final Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        final Path data = DimensionType.getStorageFolder(level.dimension(), root).resolve("data");
        save(data.resolve(FILE + ".dat").toFile(), level.registryAccess());
    }

    /**
     * The level's autosave and {@link #flush} both come here. Written at once on the calling (server) thread, to a
     * temporary file that then replaces the old one, and marked clean only once that worked (the ledger's way: vanilla
     * hands saved data to NeoForge's IO workers, where two quick writes race for the same file).
     */
    @Override
    public void save(final File file, final HolderLookup.Provider provider) {
        if (!isDirty()) {
            return;
        }
        final Path target = file.toPath();
        final Path temp = target.resolveSibling(target.getFileName() + ".cs-tmp");
        try {
            Files.createDirectories(target.getParent());
            final CompoundTag root = new CompoundTag();
            root.put("data", save(new CompoundTag(), provider));
            NbtUtils.addCurrentDataVersion(root);
            NbtIo.writeCompressed(root, temp);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (final AtomicMoveNotSupportedException noAtomic) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            setDirty(false);
            failedWrites = 0;
        } catch (final IOException unwritable) {
            if (failedWrites++ == 0) {
                ColonySeasons.LOGGER.warn("The supporter look choices could not be written now ({}); they are tried again with the level's next save",
                        unwritable.getClass().getSimpleName().replace("Exception", ""));
            }
        }
    }

    @Override
    public CompoundTag save(final CompoundTag tag, final HolderLookup.Provider provider) {
        tag.putInt("version", VERSION);
        final ListTag all = new ListTag();
        for (final Map.Entry<Integer, Entry> e : colonies.entrySet()) {
            final Choice c = e.getValue().choice();
            final Look s = e.getValue().shown();
            final CompoundTag one = new CompoundTag();
            one.putInt("id", e.getKey());
            one.putString("style", c.style());
            one.putString("star", c.star());
            one.putString("emblem", c.emblem());
            one.putByte("plaque", (byte) (c.plaque() ? 1 : 0));
            final CompoundTag shown = new CompoundTag();
            shown.putString("style", s.style());
            shown.putString("star", s.star());
            shown.putString("emblem", s.emblem());
            shown.putByte("plaque", (byte) (s.plaque() ? 1 : 0));
            one.put("shown", shown);
            all.add(one);
        }
        tag.put("colonies", all);
        return tag;
    }

    /** Files of a newer version read since the server started (each one warned about once; the probe counts them). */
    private static int newerVersionWarnings;

    public static int newerVersionWarnings() {
        return newerVersionWarnings;
    }

    /** A string key, or the default when it is missing. */
    private static String text(final CompoundTag tag, final String key, final String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? tag.getString(key) : fallback;
    }

    /** A byte flag, or the default when it is missing. */
    private static boolean flag(final CompoundTag tag, final String key, final boolean fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getByte(key) != 0 : fallback;
    }

    /**
     * Reads the file. A file without a version is version 1. A newer one is read for what this version knows (the
     * layout only ever gains keys), with one warning naming both versions. Ids are kept exactly as written.
     */
    public static StyleData load(final CompoundTag tag, final HolderLookup.Provider provider) {
        final StyleData data = new StyleData();
        final int version = tag.contains("version") ? tag.getInt("version") : 1;
        for (final Tag element : tag.getList("colonies", Tag.TAG_COMPOUND)) {
            final CompoundTag one = (CompoundTag) element;
            if (!one.contains("id", Tag.TAG_ANY_NUMERIC)) {
                continue;
            }
            final Choice d = Choice.DEFAULT;
            final Choice choice = new Choice(text(one, "style", d.style()), text(one, "star", d.star()), text(one, "emblem", d.emblem()),
                    flag(one, "plaque", d.plaque()));
            final CompoundTag s = one.getCompound("shown");
            final Look c = Look.CLASSIC;
            final Look shown = new Look(text(s, "style", c.style()), text(s, "star", c.star()), text(s, "emblem", c.emblem()),
                    flag(s, "plaque", c.plaque()));
            data.colonies.put(one.getInt("id"), new Entry(choice, shown));
        }
        if (version > VERSION) {
            newerVersionWarnings++;
            ColonySeasons.LOGGER.warn("Supporter look choices: the file was written by a newer version of the mod (file version {}, this version reads {}); "
                    + "what this version knows is loaded", version, VERSION);
        }
        return data;
    }
}
