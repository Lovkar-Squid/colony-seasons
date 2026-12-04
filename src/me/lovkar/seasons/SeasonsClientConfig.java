package me.lovkar.seasons;

import me.lovkar.seasons.winter.WinterGroundMode;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The client config, {@code colony_seasons-client.toml} in the player's {@code config/} folder: what one player
 * wants to see, which never changes the world or what other players see (design section 9).
 *
 * <p>A CLIENT config is only loaded on the physical client. On a dedicated server, and on a client before the
 * file is read, the getters answer the defaults, like the server config's getters do. Nothing here names a
 * client class, so the mod class may register it on either side.</p>
 *
 * <p>S10i (the owner's answer of 21 Nov 2026): the {@code showParticles} key is gone; the mod has no particles of its
 * own and nothing read it. A file 0.1.0-beta.1 wrote still loads: NeoForge drops the unknown key, keeps the others and
 * writes the file back (csconfig seeded proves it with such a file).</p>
 */
public final class SeasonsClientConfig {

    /** The file name, in the player's {@code config/} folder. */
    public static final String FILE = ColonySeasons.MODID + "-client.toml";

    public static final boolean DEFAULT_SHOW_CLOTHES = true;
    /** One of {@link WinterGroundMode#IDS}. {@code auto} is {@code full}, or {@code off} next to Serene Seasons. */
    public static final String DEFAULT_WINTER_GROUND = "auto";

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue SHOW_CLOTHES;
    private static final ModConfigSpec.ConfigValue<String> WINTER_GROUND;

    static {
        final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("What this player sees. Nothing here changes the world or what other players see.").push("display");
        SHOW_CLOTHES = builder
                .comment("true: colonists wear a scarf (and some a wool hat) in winter and a festive scarf during the",
                        "Winter Festival. false: they look as MineColonies draws them.")
                .translation("com.colony_seasons.config.show_clothes")
                .define("showClothes", DEFAULT_SHOW_CLOTHES);
        WINTER_GROUND = builder
                .comment("In winter and during the Winter Festival the ground is drawn as if it had snowed. No block changes.",
                        "full: natural ground, leaves and roofs. light: the natural ground only. off: nothing.",
                        "auto: full, but off when Serene Seasons is installed (that mod lays real snow in winter).")
                .translation("com.colony_seasons.config.winter_ground")
                .define("winterGround", DEFAULT_WINTER_GROUND, value -> value instanceof String id && WinterGroundMode.IDS.contains(id));
        builder.pop();
        SPEC = builder.build();
    }

    private SeasonsClientConfig() {
    }

    private static <T> T read(final ModConfigSpec.ConfigValue<T> value) {
        if (!SPEC.isLoaded()) {
            return value.getDefault();
        }
        try {
            return value.get();
        } catch (final IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }

    /** Draw the winter clothes. */
    public static boolean showClothes() {
        return read(SHOW_CLOTHES);
    }

    /** How much of the world is drawn snowed over in winter, as the player set it ({@link WinterGroundMode#AUTO} included). */
    public static WinterGroundMode winterGround() {
        return WinterGroundMode.fromId(read(WINTER_GROUND));
    }
}
