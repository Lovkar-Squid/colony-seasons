package me.lovkar.seasons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.lovkar.seasons.ColonySeasons;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.SupporterPlaqueBlock;
import me.lovkar.seasons.block.SupporterPlaqueBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the two lines on the supporter plaque's board, the way a sign draws its text (0.4.0, chunk S4, plan section 4):
 * line 1 is "With the support of" ({@value #LINE1_KEY}) in white, line 2 is the colony owner's account name in gold,
 * larger. Both are scaled to fit the board's field (12 px wide, tools/textures/plaque.py), and a long name is scaled down
 * to fit. The colours are the plan's ({@link #WHITE}, {@link #GOLD}; NOTES.md of the design names none, its board is
 * off-white with brown text, which the owner's "gold and white" replaces). No lighting tricks and no glow: the text takes
 * the block's own light, as a sign's does.
 *
 * <p>Client only: registered from {@link DecoratorClient#init}, which the server never loads.</p>
 */
public final class SupporterPlaqueRenderer implements BlockEntityRenderer<SupporterPlaqueBlockEntity> {
    public static final String LINE1_KEY = "com.colony_seasons.plaque.line1";
    /** Line 1's colour (opaque, RGB {@code F4F1EA}) and line 2's ({@code F0C030}). */
    public static final int WHITE = 0xFFF4F1EA;
    public static final int GOLD = 0xFFF0C030;

    /** A sign's text unit: one font pixel is 1/96 of a block (a standing sign's 0.6667 x 1/64 text scale). */
    private static final float UNIT = 1.0F / 96.0F;
    /**
     * The width the lines may take, in text units: the board's 12 px field (tools/textures/plaque.py) is 72 units, less
     * half a pixel at each side so that no line touches the gold frame.
     */
    static final float FIELD_WIDTH = 66.0F;
    /** The field's height, 8 px, in text units. */
    static final float FIELD_HEIGHT = 48.0F;
    /** The gap between the two lines, in text units. */
    static final float GAP = 3.0F;
    /** The name is drawn at most this much larger than a sign's text; line 1 at most as large as a sign's. */
    static final float NAME_MAX_SCALE = 2.4F;
    static final float LINE1_MAX_SCALE = 1.0F;
    /** The board's front face is 1/2 px (1/32 of a block) in front of the block's middle; the text goes a hair before it. */
    private static final float FACE = 0.5F / 16.0F + 0.001F;
    /** The field's centre, 11 px up the block (board y 6 to 16 px, frame 1 px). */
    private static final float CENTRE_Y = 11.0F / 16.0F;

    private final Font font;

    public SupporterPlaqueRenderer(final BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    /** The scale (1 = a sign's text) at which a line {@code width} font pixels wide fits the field, at most {@code max}; never below a readable 0.3. */
    static float fit(final float width, final float max) {
        return width <= 0 ? max : Math.max(0.3F, Math.min(max, FIELD_WIDTH / width));
    }

    @Override
    public void render(final @NotNull SupporterPlaqueBlockEntity plaque, final float partialTick, final @NotNull PoseStack pose,
                       final @NotNull MultiBufferSource buffers, final int light, final int overlay) {
        final String name = plaque.getName();
        if (name.isEmpty() || !(plaque.getBlockState().getBlock() instanceof SupporterPlaqueBlock)) {
            return;
        }
        final Direction facing = plaque.getBlockState().getValue(SupporterPlaqueBlock.FACING);
        final Component line1 = Component.translatable(LINE1_KEY);
        final Component line2 = Component.literal(name);
        final float scale1 = fit(font.width(line1), LINE1_MAX_SCALE);
        final float scale2 = fit(font.width(line2), NAME_MAX_SCALE);
        final float height1 = 8.0F * scale1;
        final float height2 = 8.0F * scale2;
        final float total = height1 + GAP + height2;
        pose.pushPose();
        // into the block's middle, turned so that its +z is the way the board looks (as a standing sign's yaw is), then
        // out to the board's front face: the model is drawn facing north, so its text face is 1/2 px in front of the middle
        pose.translate(0.5F, CENTRE_Y, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(0.0F, 0.0F, FACE);
        drawLine(pose, buffers, light, line1, scale1, (total / 2.0F) * UNIT, WHITE);
        drawLine(pose, buffers, light, line2, scale2, (total / 2.0F - height1 - GAP) * UNIT, GOLD);
        pose.popPose();
    }

    /** One centred line: its top edge at {@code top} blocks above the board's centre, at {@code scale} times a sign's text. */
    private void drawLine(final PoseStack pose, final MultiBufferSource buffers, final int light, final Component text, final float scale,
                          final float top, final int colour) {
        pose.pushPose();
        pose.translate(0.0F, top, 0.0F);
        pose.scale(UNIT * scale, -UNIT * scale, UNIT * scale);
        font.drawInBatch(text, -font.width(text) / 2.0F, 0.0F, colour, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    /** Hooks the renderer up on the mod bus; called once from {@link DecoratorClient#init} on the physical client. */
    static void init(final IEventBus modBus) {
        modBus.addListener(SupporterPlaqueRenderer::register);
    }

    private static void register(final EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(SeasonsBlocks.SUPPORTER_PLAQUE_ENTITY.get(), SupporterPlaqueRenderer::new);
        ColonySeasons.LOGGER.debug("Supporter plaque renderer registered");
    }
}
