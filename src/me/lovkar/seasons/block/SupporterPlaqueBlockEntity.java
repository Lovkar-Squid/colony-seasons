package me.lovkar.seasons.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The supporter plaque's one saved field: the colony owner's Minecraft account name, which the client's renderer
 * ({@code client/SupporterPlaqueRenderer}) draws on the board under "With the support of". The server writes it after
 * the Decorator puts the plaque up ({@code DecorPlacer}) and the restyle sweep refreshes it; it reaches clients through
 * the chunk's block entity packet ({@link #getUpdateTag}, {@link #getUpdatePacket}). Cosmetic only.
 *
 * <p>The name is at most {@link #MAX_NAME} characters of {@code [A-Za-z0-9_]} (a Minecraft account name): {@link #clean}
 * drops anything else, when it is set and when the block is loaded, so an edited save or a hostile packet can put no
 * other text on a board.</p>
 */
public class SupporterPlaqueBlockEntity extends BlockEntity {
    /** The longest account name. */
    public static final int MAX_NAME = 16;
    private static final String TAG_NAME = "name";

    private String name = "";

    public SupporterPlaqueBlockEntity(final BlockPos pos, final BlockState state) {
        super(SeasonsBlocks.SUPPORTER_PLAQUE_ENTITY.get(), pos, state);
    }

    /** {@code raw} with every character outside {@code [A-Za-z0-9_]} dropped, then cut to {@link #MAX_NAME} characters; "" for null. */
    public static String clean(final @Nullable String raw) {
        if (raw == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder(MAX_NAME);
        for (int i = 0; i < raw.length() && out.length() < MAX_NAME; i++) {
            final char c = raw.charAt(i);
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The name on the board ({@code ""} until the server writes one). */
    public String getName() {
        return name;
    }

    /** Sets the name (cleaned); when it changed the block is saved and clients are told. True when it changed. */
    public boolean setName(final @Nullable String raw) {
        final String next = clean(raw);
        if (next.equals(name)) {
            return false;
        }
        name = next;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        return true;
    }

    @Override
    protected void saveAdditional(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString(TAG_NAME, name);
    }

    @Override
    protected void loadAdditional(final @NotNull CompoundTag tag, final HolderLookup.@NotNull Provider registries) {
        super.loadAdditional(tag, registries);
        name = clean(tag.getString(TAG_NAME));
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(final HolderLookup.@NotNull Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
