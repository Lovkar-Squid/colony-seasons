package me.lovkar.seasons.winter;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The values of the client setting {@code winterGround}: how much of the world is drawn snowed over in winter. */
public enum WinterGroundMode {
    /** {@link #FULL}, or {@link #OFF} when Serene Seasons is installed: that mod lays real snow in winter. */
    AUTO("auto"),
    /** Nothing. */
    OFF("off"),
    /** The natural ground only. */
    LIGHT("light"),
    /** The natural ground, the leaves and the roofs. */
    FULL("full");

    /** The ids, as they stand in the config file. */
    public static final List<String> IDS = Stream.of(values()).map(WinterGroundMode::id).toList();

    private final String id;

    WinterGroundMode(final String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** True when {@code id} names a mode, in any letter case ("Full" in a hand-edited file is as good as "full"). */
    public static boolean isId(final String id) {
        return id != null && IDS.contains(id.strip().toLowerCase(Locale.ROOT));
    }

    /** The value with this id (in any letter case), or {@link #AUTO}. */
    public static WinterGroundMode fromId(final String id) {
        if (id != null) {
            final String wanted = id.strip().toLowerCase(Locale.ROOT);
            for (final WinterGroundMode mode : values()) {
                if (mode.id.equals(wanted)) {
                    return mode;
                }
            }
        }
        return AUTO;
    }

    /** What the setting comes to: never {@link #AUTO}. Only the player's own choice draws snow next to Serene Seasons. */
    public WinterGroundMode resolve(final boolean sereneSeasonsInstalled) {
        if (this != AUTO) {
            return this;
        }
        return sereneSeasonsInstalled ? OFF : FULL;
    }
}
