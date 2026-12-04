package me.lovkar.seasons.client;

import me.lovkar.seasons.winter.SnowRules;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * A block's model with the snowed-over look on top of it (0.3.0). {@link #getModelData}, the one call that knows the
 * position, decides and notes the answer in the model data; {@link #getRenderTypes} and {@link #getQuads} only read the
 * note. Without the note every call goes straight to the wrapped model, so an uncovered block, an item, a block that is
 * drawn without a place in the world and the whole look when it is off are exactly as before.
 *
 * <p>The note is added to the data the wrapped model made ({@link ModelData#derive}), never put in its place: Domum
 * Ornamentum reads the materials of a shingle from it.</p>
 */
final class SnowedModel extends BakedModelWrapper<BakedModel> {

    /**
     * Who decides for a position; the client's answer is {@link WinterGround#decide}. The rule under which the block is
     * covered there, or {@link SnowRules.Kind#NONE} for a block that is drawn as ever.
     */
    @FunctionalInterface
    interface Decision {
        SnowRules.Kind decide(SnowedModel model, BlockAndTintGetter level, BlockPos pos, BlockState state);
    }

    /**
     * The note of a covered block: the model and the state that are drawn (a grass block's snowy ones), the layers they
     * are drawn in, and the one layer its snow goes to.
     */
    record Snow(BakedModel model, BlockState state, ChunkRenderTypeSet layers, RenderType layer, boolean manyLayers, float least) {
    }

    static final ModelProperty<Snow> SNOW = new ModelProperty<>();

    private static final SnowRules.Kind[] KINDS = SnowRules.Kind.values();

    /** The model of the same block with a snow layer on it (grass, podzol, mycelium), or {@code null}. */
    private final BakedModel snowy;
    private final TextureAtlasSprite sprite;
    private final Decision decision;
    /** The block's rule and the tags it was read from, in one number, because several threads draw at once. */
    private int kindAndTags = -1;

    SnowedModel(final BakedModel original, final BakedModel snowy, final TextureAtlasSprite sprite, final Decision decision) {
        super(original);
        this.snowy = snowy;
        this.sprite = sprite;
        this.decision = decision;
    }

    /**
     * The rule of the block this model belongs to. It comes from block tags, which a server sends long after the models
     * are made and may send again, so it is looked up on first use and again whenever {@code tags} (a running number of
     * the tags' state, 0 and up) has changed.
     */
    SnowRules.Kind kind(final BlockState state, final int tags) {
        final int known = kindAndTags;
        if (known >= 0 && known / KINDS.length == tags) {
            return KINDS[known % KINDS.length];
        }
        final SnowRules.Kind kind = SnowRules.kindOf(state);
        kindAndTags = tags * KINDS.length + kind.ordinal();
        return kind;
    }

    @Override
    public ModelData getModelData(final BlockAndTintGetter level, final BlockPos pos, final BlockState state, final ModelData data) {
        final SnowRules.Kind rule = decision.decide(this, level, pos, state);
        if (rule == SnowRules.Kind.NONE) {
            return originalModel.getModelData(level, pos, state, data);
        }
        final BakedModel model = snowy != null ? snowy : originalModel;
        final BlockState drawn = snowy != null ? state.setValue(SnowyDirtBlock.SNOWY, true) : state;
        final ModelData own = model.getModelData(level, pos, drawn, data);
        final ChunkRenderTypeSet layers = model.getRenderTypes(drawn, RandomSource.create(state.getSeed(pos)), own);
        final List<RenderType> all = layers.asList();
        if (all.isEmpty()) {
            return own;
        }
        // the snow is drawn in a layer the block is drawn in anyway: solid where it has that one (a shingle always does),
        // else its first (cutout_mipped for grass and for fancy leaves; fast leaves are solid)
        final RenderType layer = layers.contains(RenderType.solid()) ? RenderType.solid() : all.getFirst();
        final float least = rule.roof() ? SnowQuads.SLOPE : SnowQuads.LEVEL;
        return own.derive().with(SNOW, new Snow(model, drawn, layers, layer, all.size() > 1, least)).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(final BlockState state, final RandomSource rand, final ModelData data) {
        final Snow snow = data.get(SNOW);
        return snow != null ? snow.layers() : originalModel.getRenderTypes(state, rand, data);
    }

    @Override
    public List<BakedQuad> getQuads(final BlockState state, final Direction side, final RandomSource rand, final ModelData data,
                                    final RenderType renderType) {
        final Snow snow = data.get(SNOW);
        if (snow == null) {
            return originalModel.getQuads(state, side, rand, data, renderType);
        }
        if (renderType == null || !snow.manyLayers()) {
            return covered(snow.model().getQuads(snow.state(), side, rand, data, renderType), snow.least());
        }
        // Several layers: a face may be handed out for more than one of them, and its snow must be drawn once. The same
        // number starts every layer's dice, so a model with random variants shows one and the same in all of them.
        final long seed = rand.nextLong();
        final List<BakedQuad> here = new ArrayList<>();
        final List<BakedQuad> upward = new ArrayList<>();
        for (final RenderType layer : snow.layers()) {
            for (final BakedQuad quad : snow.model().getQuads(snow.state(), side, RandomSource.create(seed), data, layer)) {
                if (layer == renderType) {
                    here.add(quad);
                }
                if (SnowQuads.facesUp(quad, snow.least()) && upward.stream().noneMatch(known -> SnowQuads.samePlace(known, quad))) {
                    upward.add(quad);
                }
            }
        }
        final List<BakedQuad> open = SnowQuads.open(upward);
        final List<BakedQuad> out = new ArrayList<>(here.size());
        for (final BakedQuad quad : here) {
            if (!SnowQuads.facesUp(quad, snow.least()) || open.stream().noneMatch(snowed -> SnowQuads.samePlace(snowed, quad))) {
                out.add(quad);
            }
        }
        if (renderType == snow.layer()) {
            for (final BakedQuad quad : open) {
                out.add(SnowQuads.snowed(quad, sprite));
            }
        }
        return out;
    }

    /** The faces with the open upward ones as snow; the list itself when there is none. */
    private List<BakedQuad> covered(final List<BakedQuad> quads, final float least) {
        List<BakedQuad> upward = null;
        for (final BakedQuad quad : quads) {
            if (SnowQuads.facesUp(quad, least)) {
                if (upward == null) {
                    upward = new ArrayList<>();
                }
                upward.add(quad);
            }
        }
        if (upward == null) {
            return quads;
        }
        final List<BakedQuad> open = SnowQuads.open(upward);
        final List<BakedQuad> out = new ArrayList<>(quads.size());
        for (final BakedQuad quad : quads) {
            out.add(open.contains(quad) ? SnowQuads.snowed(quad, sprite) : quad);
        }
        return out;
    }
}
