package me.lovkar.seasons.network;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.SeasonsConfig;
import me.lovkar.seasons.colony.BuildingDecorator;
import me.lovkar.seasons.styles.StyleRules;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A row clicked in the Workshop's Style tab (0.4.0, S1): the client names the hut, the part (style, star, emblem or
 * plaque) and the value; the server decides. Cosmetic only. Modelled on {@link UpgradeStoragePayload}: a refusal changes
 * nothing and answers with one chat line. A good choice is saved per colony ({@link SupporterStyles#choose}), queues the
 * colony's restyle, marks every Workshop of the colony dirty and logs one info line.
 *
 * @param hut   the Decorator's Workshop's hut block
 * @param part  one of {@link StyleRules#PARTS}, at most {@link StyleRules#MAX_ID} characters on the wire
 * @param value a row id of that part ({@code on} or {@code off} for the plaque), at most {@link StyleRules#MAX_ID} characters
 */
public record ChooseStylePayload(BlockPos hut, String part, String value) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ChooseStylePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ColonySeasons.MODID, "choose_style"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChooseStylePayload> STREAM_CODEC =
            StreamCodec.ofMember(ChooseStylePayload::write, ChooseStylePayload::read);

    /** MineColonies' range for a building message ({@code IRangeRestrictedPacket}): within 15 blocks of the hut. */
    public static final int MAX_RANGE = 15;

    /** One accepted choice per player per this many server ticks. */
    public static final int RATE_TICKS = 10;

    /** The server tick of each player's last accepted choice. */
    private static final Map<UUID, Integer> LAST_CHOICE = new HashMap<>();

    /** What the server made of one click. Every outcome but {@link #CHOSEN} changed nothing. */
    public enum Result {
        CHOSEN(""),
        TOO_FAR("com.colony_seasons.gui.style.refused.too_far"),
        UNLOADED("com.colony_seasons.gui.style.refused.no_hut"),
        NO_COLONY("com.colony_seasons.gui.style.refused.no_hut"),
        NO_BUILDING("com.colony_seasons.gui.style.refused.no_hut"),
        NO_PERMISSION("com.colony_seasons.gui.style.refused.permission"),
        NOT_A_DECORATOR("com.colony_seasons.gui.style.refused.no_hut"),
        LOOKS_OFF("com.colony_seasons.gui.style.refused.looks_off"),
        UNKNOWN_PART("com.colony_seasons.gui.style.refused.unknown"),
        UNKNOWN_VALUE("com.colony_seasons.gui.style.refused.unknown"),
        LOCKED("com.colony_seasons.gui.style.refused.locked"),
        TOO_FAST("com.colony_seasons.gui.style.refused.too_fast");

        private final String key;

        Result(final String key) {
            this.key = key;
        }

        /** The chat line for a refusal (lang key), "" for none. */
        public String key() {
            return key;
        }
    }

    private void write(final RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(hut);
        buf.writeUtf(part, StyleRules.MAX_ID);
        buf.writeUtf(value, StyleRules.MAX_ID);
    }

    private static ChooseStylePayload read(final RegistryFriendlyByteBuf buf) {
        return new ChooseStylePayload(buf.readBlockPos(), buf.readUtf(StyleRules.MAX_ID), buf.readUtf(StyleRules.MAX_ID));
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server when the packet arrives: the work goes to the server thread. */
    public static void handle(final ChooseStylePayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                final Result result = apply(player, payload.hut(), payload.part(), payload.value());
                if (result != Result.CHOSEN) {
                    player.sendSystemMessage(refusal(result, payload.part(), payload.value()));
                }
            }
        });
    }

    /** The chat line for a refusal: a locked row names the look and the tier it needs. */
    public static Component refusal(final Result result, final String part, final String value) {
        if (result == Result.LOCKED) {
            final StyleRules.Row row = StyleRules.row(part, value);
            return Component.translatable(result.key(), Component.translatable(StyleRules.langKey(part, value)),
                    StyleRules.tierName(row == null ? 0 : row.rank()));
        }
        return Component.translatable(result.key());
    }

    /**
     * One click, checked in this order (build plan 3.5): the range (the position comes from the client, so nothing that
     * touches a chunk runs before it; MineColonies' colony lookup by position loads the chunk), that the chunk is loaded,
     * the colony and the building at {@code hut} in the player's level, the player's right to manage huts (owner question
     * Q3: the same right as the other hut settings), that it is a Decorator's Workshop, that supporter looks are on, that
     * the part and the value are known ({@code on} or {@code off} for the plaque), that the colony OWNER's tier unlocks the
     * row (whoever clicks), and one accepted choice per player per {@link #RATE_TICKS} ticks; then the choice is saved.
     */
    public static Result apply(final ServerPlayer player, final BlockPos hut, final String part, final String value) {
        if (player.blockPosition().distSqr(hut) > (double) MAX_RANGE * MAX_RANGE) {
            return Result.TOO_FAR;
        }
        if (!player.level().isLoaded(hut)) {
            return Result.UNLOADED;
        }
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), hut);
        if (colony == null) {
            return Result.NO_COLONY;
        }
        final IBuilding building = colony.getServerBuildingManager().getBuilding(hut);
        if (building == null) {
            return Result.NO_BUILDING;
        }
        if (!colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS)) {
            return Result.NO_PERMISSION;
        }
        if (!(building instanceof BuildingDecorator)) {
            return Result.NOT_A_DECORATOR;
        }
        if (!SeasonsConfig.supporterLooks()) {
            return Result.LOOKS_OFF;
        }
        if (part == null || !StyleRules.knownPart(part)) {
            return Result.UNKNOWN_PART;
        }
        if (value == null || StyleRules.row(part, value) == null) {
            return Result.UNKNOWN_VALUE;
        }
        if (!StyleRules.unlocked(part, value, SupporterStyles.ownerRank(colony))) {
            return Result.LOCKED;
        }
        final int now = player.server.getTickCount();
        final Integer last = LAST_CHOICE.get(player.getUUID());
        if (last != null && now >= last && now - last < RATE_TICKS) {
            return Result.TOO_FAST;
        }
        LAST_CHOICE.put(player.getUUID(), now);
        SupporterStyles.choose(player.serverLevel(), colony, part, value, player.getGameProfile().getName());
        return Result.CHOSEN;
    }
}
