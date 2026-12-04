package me.lovkar.seasons.winter;

import java.util.List;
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

    /** The value with this id, or {@link #AUTO}. */
    public static WinterGroundMode fromId(final String id) {
        for (final WinterGroundMode mode : values()) {
            if (mode.id.equals(id)) {
                return mode;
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
