package me.lovkar.seasons.client;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Image;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.core.client.gui.AbstractModuleWindow;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.colony.DecoratorStyleModule;
import me.lovkar.seasons.colony.DecoratorStyleModuleView;
import me.lovkar.seasons.network.ChooseStylePayload;
import me.lovkar.seasons.styles.StyleRules;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The Decorator's Style tab (0.4.0, chunk S1): the supporter looks of the colony's decorations in four groups, Look,
 * Tree star, New Year fireworks and Plaque, in one scrolling list. A row is a button with the look's name; the chosen row
 * carries a check mark, and when the look in force differs from the choice (the owner's tier no longer unlocks it, or
 * looks are off) the row in force says so. A row the colony owner's tier does not unlock shows a lock and the tier it
 * needs, and is greyed. With the style Mantle in force the star rows give way to one "Signal star (Mantle)" line, which
 * cannot be clicked. Above the list one line says when the server has supporter looks turned off or while the
 * decorations are being changed; below it a footer says the looks are cosmetic and the tier is the colony owner's.
 *
 * <p>The client decides nothing: a click sends {@link ChooseStylePayload} and the server checks it, saves it and sends
 * the hut's page again, which this window follows while it is open ({@link #onUpdate}).</p>
 */
public class DecoratorStyleWindow extends AbstractModuleWindow<DecoratorStyleModuleView> {

    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(ColonySeasons.MODID, "gui/decorator_style.xml");
    private static final int BLACK = 0x000000;
    private static final int GREY = 0x707070;
    /** The plaque's name line is gold on the real plaque; a darker gold reads on the window's paper. */
    private static final int DARK_GOLD = 0x8A6400;

    /** What one row of the list is: a group's head, a look's button, a grey line, the plaque preview's name. */
    enum Kind { HEAD, OPTION, NOTE, NAME }

    /**
     * One row: a group's head, a choosable look, or a line of text.
     *
     * @param clickable the server would take it: looks on, unlocked, and not already the choice
     */
    record Entry(Kind kind, Component text, String part, String id, int rank, boolean unlocked, boolean clickable) {

        static Entry head(final Component text) {
            return new Entry(Kind.HEAD, text, "", "", 0, true, false);
        }

        static Entry note(final Component text) {
            return new Entry(Kind.NOTE, text, "", "", 0, true, false);
        }

        static Entry name(final Component text) {
            return new Entry(Kind.NAME, text, "", "", 0, true, false);
        }
    }

    private DecoratorStyleModule.Tab drawn;
    private List<Entry> entries = List.of();
    private ScrollingList list;

    /** The window for a view, typed as BlockUI's base window (see {@link DecoratorStyleModuleView#getWindow}). */
    public static BOWindow create(final DecoratorStyleModuleView view) {
        return new DecoratorStyleWindow(view);
    }

    public DecoratorStyleWindow(final DecoratorStyleModuleView view) {
        super(view, LAYOUT);
        registerButton("rowButton", (Button button) -> clicked(button));
        final Text footer = findPaneOfTypeByID("footer", Text.class);
        if (footer != null) {
            footer.setText(Component.translatable("com.colony_seasons.gui.style.footer"));
        }
        list = findPaneOfTypeByID("rows", ScrollingList.class);
        if (list != null) {
            list.setDataProvider(new ScrollingList.DataProvider() {
                @Override
                public int getElementCount() {
                    return entries.size();
                }

                @Override
                public void updateElement(final int index, final Pane row) {
                    if (index < entries.size()) {
                        drawRow(entries.get(index), row);
                    }
                }
            });
        }
        redraw(view.tab());
    }

    /** Every client tick: when the server sent a new tab while the window is open, the rows are made again. */
    @Override
    public void onUpdate() {
        super.onUpdate();
        final DecoratorStyleModule.Tab now = moduleView.tab();
        if (!Objects.equals(now, drawn)) {
            redraw(now);
        }
    }

    private void redraw(final DecoratorStyleModule.Tab tab) {
        drawn = tab;
        entries = entries(tab);
        final Text status = findPaneOfTypeByID("status", Text.class);
        if (status != null) {
            status.setText(status(tab));
        }
        if (list != null) {
            list.refreshElementPanes();
        }
    }

    /** A click on a row's button: the row's look is asked for, if the server would take it. */
    private void clicked(final Button button) {
        if (list == null) {
            return;
        }
        final int index = list.getListElementIndexByPane(button);
        if (index < 0 || index >= entries.size()) {
            return;
        }
        final Entry entry = entries.get(index);
        if (entry.kind() == Kind.OPTION && entry.clickable()) {
            PacketDistributor.sendToServer(new ChooseStylePayload(buildingView.getID(), entry.part(), entry.id()));
        }
    }

    private static void drawRow(final Entry entry, final Pane row) {
        final Text head = row.findPaneOfTypeByID("rowHead", Text.class);
        final Button button = row.findPaneOfTypeByID("rowButton", Button.class);
        final Image lock = row.findPaneOfTypeByID("rowLock", Image.class);
        final Text tier = row.findPaneOfTypeByID("rowTier", Text.class);
        if (head == null || button == null || lock == null || tier == null) {
            return;
        }
        if (entry.kind() != Kind.OPTION) {
            head.show();
            head.setText(entry.text());
            head.setColors(switch (entry.kind()) {
                case HEAD -> BLACK;
                case NAME -> DARK_GOLD;
                default -> GREY;
            });
            button.hide();
            lock.hide();
            tier.hide();
            return;
        }
        head.hide();
        button.show();
        // the layout's color="black" sets BlockUI's disabled text colour to black too, and the button keeps its texture
        // when disabled: a row that cannot be taken (locked, or looks off) is greyed here; the chosen row has its own colour
        button.setColors(BLACK, BLACK, GREY);
        button.setText(entry.text());
        if (entry.clickable()) {
            button.enable();
        } else {
            button.disable();
        }
        lock.setVisible(!entry.unlocked());
        tier.setVisible(!entry.unlocked());
        tier.setText(Component.literal(StyleRules.tierName(entry.rank())));
    }

    /** The line above the list: looks off, or the restyle running, or nothing. */
    static Component status(final DecoratorStyleModule.Tab tab) {
        if (!tab.looksOn()) {
            return Component.translatable("com.colony_seasons.gui.style.looks_off").withStyle(ChatFormatting.DARK_RED);
        }
        if (tab.pending() > 0) {
            return Component.translatable("com.colony_seasons.gui.style.changing", tab.pending());
        }
        return Component.empty();
    }

    /** The list's rows for a tab: the four groups and their rows. */
    static List<Entry> entries(final DecoratorStyleModule.Tab tab) {
        final List<Entry> out = new ArrayList<>();
        out.add(Entry.head(Component.translatable("com.colony_seasons.gui.style.group.style")));
        options(out, tab, StyleRules.STYLE);
        out.add(Entry.head(Component.translatable("com.colony_seasons.gui.style.group.star")));
        final DecoratorStyleModule.Part style = tab.part(StyleRules.STYLE);
        if (style != null && "mantle".equals(style.effective())) {
            out.add(Entry.note(Component.translatable("com.colony_seasons.gui.style.signal")));
        } else {
            options(out, tab, StyleRules.STAR);
        }
        out.add(Entry.head(Component.translatable("com.colony_seasons.gui.style.group.emblem")));
        options(out, tab, StyleRules.EMBLEM);
        out.add(Entry.head(Component.translatable("com.colony_seasons.gui.style.group.plaque")));
        final StyleRules.Row on = StyleRules.row(StyleRules.PLAQUE, StyleRules.ON);
        final int plaqueRank = on == null ? 3 : on.rank();
        out.add(option(tab, StyleRules.PLAQUE, StyleRules.ON, plaqueRank, tab.plaqueUnlocked(), tab.plaqueChosen(), tab.plaqueEffective()));
        out.add(option(tab, StyleRules.PLAQUE, StyleRules.OFF, plaqueRank, tab.plaqueUnlocked(), !tab.plaqueChosen(), !tab.plaqueEffective()));
        if (!tab.owner().isEmpty()) {
            // the plaque's two lines as S4's plaque shows them (each fits a row: the name is at most 16 characters)
            out.add(Entry.note(Component.translatable("com.colony_seasons.gui.style.plaque.preview")));
            out.add(Entry.note(Component.translatable("com.colony_seasons.plaque.line1")));
            out.add(Entry.name(Component.literal(tab.owner())));
        }
        return out;
    }

    private static void options(final List<Entry> out, final DecoratorStyleModule.Tab tab, final String part) {
        final DecoratorStyleModule.Part p = tab.part(part);
        if (p == null) {
            return;
        }
        for (final DecoratorStyleModule.Option row : p.rows()) {
            out.add(option(tab, part, row.id(), row.rank(), row.unlocked(), row.id().equals(p.chosen()), row.id().equals(p.effective())));
        }
    }

    /** One look's row: its name, a check mark when chosen (green while in force), "(in use)" when it is in force in place of the choice. */
    private static Entry option(final DecoratorStyleModule.Tab tab, final String part, final String id, final int rank, final boolean unlocked,
                                final boolean chosen, final boolean shown) {
        MutableComponent text = Component.translatable(StyleRules.langKey(part, id));
        if (chosen) {
            text = Component.literal("\u2714 ").append(text).withStyle(shown ? ChatFormatting.DARK_GREEN : ChatFormatting.GRAY);
        } else if (shown) {
            text = Component.translatable("com.colony_seasons.gui.style.shown", text);
        }
        return new Entry(Kind.OPTION, text, part, id, rank, unlocked, tab.looksOn() && unlocked && !chosen);
    }
}
