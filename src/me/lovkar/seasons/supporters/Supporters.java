package me.lovkar.seasons.supporters;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.calendar.DateSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Who supports Lovkar's mods, read the way Colonies at War, The Waking World and the Lovkar Hub read it (this class is
 * a copy of Colonies at War's reader): {@code supporters.json} from the supporter service lists a salted SHA-256 of each
 * supporter's UUID with their tier (waker, colossus, titan; a Discord server booster is waker with
 * {@code "tag": "booster"} and counts as waker here). Only the server reads it, off the game thread, at start and every
 * 10 minutes (every minute until the first good read); every failure is swallowed, so with the service unreachable
 * nobody is a supporter and nothing breaks. A failed refresh keeps the last good listing: {@link #listing} is replaced
 * only on a good read.
 *
 * <p>The list holds hashes, not names: with the salt it can answer "is this UUID listed", never "who is listed". Nothing
 * in this repository names a supporter or carries a real salt or hash; the rig probe makes its own listing
 * ({@link #listingForTests}). Nothing about the list is sent to a client except what the Decorator's Style tab needs
 * (whether the colony owner supports at all, and which rows that unlocks: {@code DecoratorStyleModule}).
 * {@code supporterLooks=false} in the server config stops all fetching, and every colony shows the Classic look.</p>
 *
 * <p>Changed from the copy: the names (thread, config, log), and the real clock is read through
 * {@link DateSource#wallMillis} (tools/check_clock.py: one file of this mod reads the clock).</p>
 *
 * <p>Everything this unlocks is cosmetic (the Decorator's decoration looks, {@code me.lovkar.seasons.styles}). README and
 * the CurseForge page say that this mod reads {@value #DEFAULT_SERVICE}.</p>
 */
public final class Supporters {
    private Supporters() {
    }

    /** The supporter service. Public, the same one the other mods read; there is no setting to point it elsewhere. */
    public static final String DEFAULT_SERVICE = "https://supporters.lovkarsquid.com";

    private static final long INTERVAL_MS = 10 * 60 * 1000L;
    private static final long RETRY_MS = 60 * 1000L;
    /** The supporter list is a few kilobytes; anything over 1 MiB is not it. */
    private static final int MAX_BODY = 1 << 20;

    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "colony_seasons-supporters");
        t.setDaemon(true);
        return t;
    });
    private static volatile HttpClient http;

    /** A read of supporters.json: the salt and the rank (1 waker, 2 colossus, 3 titan) by hash. */
    public record Listing(String salt, Map<String, Integer> byHash) {
    }

    private static volatile Listing listing = new Listing("", Map.of());
    /** Set only by the rig probe: this listing is used as the whole truth, and nothing is fetched. */
    public static volatile Listing listingForTests = null;

    private static final java.util.concurrent.atomic.AtomicInteger STARTED = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile long lastFetch = 0;
    private static volatile boolean fetching = false;
    private static volatile boolean everLoaded = false;
    private static long ticks;

    /** Hooks the reader up on the game bus; called once from the mod constructor. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(Supporters::onStarted);
        NeoForge.EVENT_BUS.addListener(Supporters::onTick);
    }

    // ------------------------------------------------------------------ the list

    /** The rank of a tier name: 1 waker (and booster), 2 colossus, 3 titan, 0 for anything else. */
    public static int rank(final String tier) {
        if (tier == null) {
            return 0;
        }
        return switch (tier.trim().toLowerCase(Locale.ROOT)) {
            case "waker", "booster" -> 1;
            case "colossus" -> 2;
            case "titan" -> 3;
            default -> 0;
        };
    }

    /** This player's rank: 0 for everyone who is not listed, and for everyone when the list could not be read. */
    public static int rank(final UUID id) {
        if (id == null) {
            return 0;
        }
        final Listing li = listingForTests != null ? listingForTests : listing;
        if (li.byHash().isEmpty()) {
            return 0;
        }
        return li.byHash().getOrDefault(hash(li.salt(), id), 0);
    }

    /** SHA-256 of {@code salt:uuid} (the UUID in lower case), as lower-case hex: what the list holds instead of a UUID. */
    public static String hash(final String salt, final UUID id) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] d = md.digest((salt + ":" + id.toString().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
            final StringBuilder sb = new StringBuilder(64);
            for (final byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (final Exception e) {
            return "";
        }
    }

    /**
     * Reads supporters.json. An entry is a 64-hex hash and a tier we know; "waker" with {@code "tag": "booster"} is waker.
     * Anything else (an unknown tier, a broken entry) is skipped, never fatal. A hash listed twice keeps its higher rank.
     */
    public static Listing parse(final String body) {
        final JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        final String salt = root.has("salt") ? root.get("salt").getAsString() : "";
        final JsonArray arr = root.has("supporters") && root.get("supporters").isJsonArray() ? root.getAsJsonArray("supporters") : null;
        final Map<String, Integer> next = new HashMap<>();
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                try {
                    final JsonObject o = arr.get(i).getAsJsonObject();
                    if (!o.has("h") || !o.has("tier")) {
                        continue;
                    }
                    final String h = o.get("h").getAsString().toLowerCase(Locale.ROOT);
                    final int rank = rank(o.get("tier").getAsString());
                    if (h.length() == 64 && rank > 0) {
                        next.merge(h, rank, Math::max);
                    }
                } catch (final RuntimeException ignored) {
                    // one odd entry does not spoil the list
                }
            }
        }
        return new Listing(salt, Map.copyOf(next));
    }

    /** How many reads of the list have been started since the server began: 0 with {@code supporterLooks} off. */
    public static int fetchesStarted() {
        return STARTED.get();
    }

    /** True once the list has been read since the start: before that nobody is known to be a supporter. */
    public static boolean listRead() {
        return everLoaded || listingForTests != null;
    }

    // ------------------------------------------------------------------ fetching

    private static void onStarted(final ServerStartedEvent e) {
        refreshAsync();
    }

    private static void onTick(final ServerTickEvent.Post e) {
        ticks++;
        if (ticks % 100 == 0) {
            final long wait = everLoaded ? INTERVAL_MS : RETRY_MS;
            if (!fetching && DateSource.wallMillis() - lastFetch >= wait) {
                refreshAsync();
            }
        }
    }

    /** Whether the list may be fetched at all: {@code supporterLooks} is on, and the rig probe has not set a listing of its own. */
    public static boolean mayFetch() {
        return listingForTests == null && SeasonsConfig.supporterLooks();
    }

    /** Fetches the list on the pool's thread, unless {@link #mayFetch} says no. */
    public static void refreshAsync() {
        if (fetching || !mayFetch()) {
            return;
        }
        fetching = true;
        lastFetch = DateSource.wallMillis();
        STARTED.incrementAndGet();
        POOL.execute(() -> {
            try {
                if (http == null) {
                    http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
                }
                final HttpRequest req = HttpRequest.newBuilder(URI.create(DEFAULT_SERVICE + "/supporters.json"))
                        .timeout(Duration.ofSeconds(10)).header("accept", "application/json").GET().build();
                final HttpResponse<java.io.InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                final String body;
                try (java.io.InputStream in = res.body()) {
                    if (res.statusCode() != 200) {
                        ColonySeasons.LOGGER.debug("[supporters] HTTP {}", res.statusCode());
                        return;
                    }
                    final byte[] raw = in.readNBytes(MAX_BODY + 1);
                    if (raw.length > MAX_BODY) {
                        ColonySeasons.LOGGER.debug("[supporters] list larger than {} bytes, ignored", MAX_BODY);
                        return;
                    }
                    body = new String(raw, StandardCharsets.UTF_8);
                }
                listing = parse(body);
                everLoaded = true;
            } catch (final Throwable ex) {
                ColonySeasons.LOGGER.debug("[supporters] fetch failed: {}", ex.toString());
            } finally {
                fetching = false;
            }
        });
    }
}
