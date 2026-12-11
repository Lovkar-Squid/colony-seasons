package me.lovkar.seasons.colony;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.ITickingModule;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.styles.Choice;
import me.lovkar.seasons.styles.Look;
import me.lovkar.seasons.styles.StyleRules;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The Decorator's Style tab (0.4.0, chunk S1): which supporter look the colony chose for its decorations, the look in
 * force, and which rows the colony owner's tier unlocks. Cosmetic only. It keeps nothing of its own (the choice lives in
 * {@link me.lovkar.seasons.styles.StyleData}, per colony), so a Workshop from 0.3.0 gets this module on load with
 * nothing to read. Choices come back through {@link me.lovkar.seasons.network.ChooseStylePayload}; the server checks
 * each one.
 *
 * <p>{@link #serializeToView} writes, in this order (build plan 3.5): whether supporter looks are on; whether the owner
 * supports at all ({@code min(1, rank)}: never which tier); the owner's name (the plaque line's preview); for each of
 * style, star and emblem the chosen id, the id in force and the rows (id, rank needed, unlocked for the owner); the
 * plaque chosen, in force and unlocked; the cells still waiting for a restyle. {@link DecoratorStyleModuleView} reads it
 * field for field; tools/check_packets.py pairs the two.</p>
 *
 * <p>MineColonies sends a hut's page again only when the hut is marked dirty. A choice marks every Workshop of the colony
 * ({@link SupporterStyles#choose}); every colony tick this module also reads its tab and marks the hut when it differs
 * from the last reading (the owner's tier changed with the list, looks were switched off, the restyle went on).</p>
 */
public class DecoratorStyleModule extends AbstractBuildingModule implements ITickingModule {

    /** One row of a part: its id, the supporter rank it needs, and whether the colony owner's rank unlocks it. */
    public record Option(String id, int rank, boolean unlocked) {
    }

    /** One part of the tab: the chosen id, the id in force and the part's rows. */
    public record Part(String chosen, String effective, List<Option> rows) {
    }

    /**
     * The whole tab as the server sends it.
     *
     * @param looksOn  {@code supporterLooks} is on
     * @param supports 1 when the colony owner supports at all, 0 otherwise (never the tier)
     * @param owner    the colony owner's account name, "" when there is none
     * @param parts    style, star and emblem, in the order of {@link StyleRules#LISTED}
     * @param pending  decoration cells still waiting for a restyle, 0 when idle
     */
    public record Tab(boolean looksOn, int supports, String owner, List<Part> parts, boolean plaqueChosen, boolean plaqueEffective,
                      boolean plaqueUnlocked, int pending) {

        /** The part by its name ({@link StyleRules#LISTED}), or null. */
        public Part part(final String name) {
            final int at = StyleRules.LISTED.indexOf(name);
            return at < 0 || at >= parts.size() ? null : parts.get(at);
        }
    }

    /** The page as the last colony tick read it (never saved: after a restart the first tick sends it once). */
    private Tab lastSeen;

    /** Set after the first failed reading, so a broken page warns once and not every colony tick. */
    private boolean warned;

    @Override
    public void onColonyTick(final @NotNull IColony colony) {
        final Tab now;
        try {
            now = tab();
        } catch (final RuntimeException unread) {
            // MineColonies ticks every building of the colony in one loop: a throw here would stop the huts after this one
            if (!warned) {
                warned = true;
                ColonySeasons.LOGGER.warn("Decorator's Workshop Style tab could not be read on a colony tick: {}", String.valueOf(unread));
            }
            return;
        }
        if (!now.equals(lastSeen)) {
            lastSeen = now;
            markDirty();
        }
    }

    /** The tab for this module's hut (a module with no hut or colony yet: the tab of a colony that never chose). */
    public Tab tab() {
        final IColony colony = building == null ? null : building.getColony();
        final ServerLevel level = colony != null && colony.getWorld() instanceof ServerLevel server ? server : null;
        return tab(level, colony);
    }

    /** The tab of a colony in its own level; with either missing, the tab of a colony that never chose, everything Classic. */
    public static Tab tab(final ServerLevel level, final IColony colony) {
        final boolean looksOn = SeasonsConfig.supporterLooks();
        final int rank = level == null || colony == null ? 0 : SupporterStyles.ownerRank(colony);
        final Choice choice = SupporterStyles.choice(level, colony);
        final Look look = SupporterStyles.look(level, colony);
        final List<Part> parts = new ArrayList<>();
        for (final String part : StyleRules.LISTED) {
            final List<Option> rows = new ArrayList<>();
            for (final StyleRules.Row row : StyleRules.rows(part)) {
                rows.add(new Option(row.id(), row.rank(), StyleRules.unlocked(part, row.id(), rank)));
            }
            parts.add(new Part(choice.value(part), lookValue(look, part), List.copyOf(rows)));
        }
        return new Tab(looksOn, Math.min(1, rank), SupporterStyles.ownerName(colony), List.copyOf(parts), choice.plaque(), look.plaque(),
                StyleRules.unlocked(StyleRules.PLAQUE, StyleRules.ON, rank), level == null || colony == null ? 0 : SupporterStyles.pendingCells(level, colony));
    }

    /** One part of a look as its id. */
    static String lookValue(final Look look, final String part) {
        return switch (part) {
            case StyleRules.STYLE -> look.style();
            case StyleRules.STAR -> look.star();
            case StyleRules.EMBLEM -> look.emblem();
            default -> "";
        };
    }

    @Override
    public void serializeToView(final @NotNull RegistryFriendlyByteBuf buf) {
        final Tab tab = tab();
        buf.writeBoolean(tab.looksOn());
        buf.writeVarInt(tab.supports());
        buf.writeUtf(tab.owner());
        for (final Part part : tab.parts()) {
            buf.writeUtf(part.chosen());
            buf.writeUtf(part.effective());
            buf.writeVarInt(part.rows().size());
            for (final Option row : part.rows()) {
                buf.writeUtf(row.id());
                buf.writeVarInt(row.rank());
                buf.writeBoolean(row.unlocked());
            }
        }
        buf.writeBoolean(tab.plaqueChosen());
        buf.writeBoolean(tab.plaqueEffective());
        buf.writeBoolean(tab.plaqueUnlocked());
        buf.writeVarInt(tab.pending());
    }
}
