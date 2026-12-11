package me.lovkar.seasons.colony;

import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModuleView;
import me.lovkar.seasons.client.DecoratorStyleWindow;
import me.lovkar.seasons.styles.StyleRules;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The client's copy of the Decorator's Style tab: it reads what {@link DecoratorStyleModule#serializeToView} wrote, field
 * for field. MineColonies deserializes a building's module views in place when the server sends the building again, so
 * an open window reads the new tab from this same object. The client never decides a look: it shows what the server
 * sent and asks for a choice, which the server checks.
 */
public class DecoratorStyleModuleView extends AbstractBuildingModuleView {

    private DecoratorStyleModule.Tab tab = empty();

    /** The tab before the first packet: looks on, no supporter, every part Classic with no rows. */
    static DecoratorStyleModule.Tab empty() {
        final List<DecoratorStyleModule.Part> parts = new ArrayList<>();
        for (final String part : StyleRules.LISTED) {
            parts.add(new DecoratorStyleModule.Part(StyleRules.classic(part), StyleRules.classic(part), List.of()));
        }
        return new DecoratorStyleModule.Tab(true, 0, "", List.copyOf(parts), true, false, false, 0);
    }

    @Override
    public void deserialize(final @NotNull RegistryFriendlyByteBuf buf) {
        final boolean looksOn = buf.readBoolean();
        final int supports = buf.readVarInt();
        final String owner = buf.readUtf();
        final List<DecoratorStyleModule.Part> parts = new ArrayList<>();
        for (int p = 0; p < StyleRules.LISTED.size(); p++) {
            final String chosen = buf.readUtf();
            final String effective = buf.readUtf();
            final int count = buf.readVarInt();
            final List<DecoratorStyleModule.Option> rows = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                rows.add(new DecoratorStyleModule.Option(buf.readUtf(), buf.readVarInt(), buf.readBoolean()));
            }
            parts.add(new DecoratorStyleModule.Part(chosen, effective, List.copyOf(rows)));
        }
        final boolean plaqueChosen = buf.readBoolean();
        final boolean plaqueEffective = buf.readBoolean();
        final boolean plaqueUnlocked = buf.readBoolean();
        final int pending = buf.readVarInt();
        tab = new DecoratorStyleModule.Tab(looksOn, supports, owner, List.copyOf(parts), plaqueChosen, plaqueEffective, plaqueUnlocked, pending);
    }

    /** The tab as the last packet said. */
    public DecoratorStyleModule.Tab tab() {
        return tab;
    }

    /** Typed as BlockUI's base window, so a dedicated server can load this view without the window classes. */
    @Override
    public BOWindow getWindow() {
        return DecoratorStyleWindow.create(this);
    }

    @Override
    public ResourceLocation getIconResourceLocation() {
        return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/gui/modules/custom.png");
    }

    @Override
    public Component getDesc() {
        return Component.translatable("com.colony_seasons.gui.style.tab");
    }
}
