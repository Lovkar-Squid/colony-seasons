package me.lovkar.seasons.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.IQuadTransformer;

import java.util.List;

/**
 * The geometry of the snowed-over look: which faces of a model lie open to the sky, and the same face drawn with the
 * game's snow texture. Nothing is added or moved; a face keeps its place, its light and its shade, and only its picture
 * changes. The models' vertices are in block units, 0 to 1 inside the block.
 */
final class SnowQuads {

    /** A face counts as level from here on (the upward part of its unit normal). */
    static final float LEVEL = 0.95F;
    /** A roof's face counts as facing up from here on: slopes of up to 70 degrees. */
    static final float SLOPE = 0.34F;

    private static final int STRIDE = IQuadTransformer.STRIDE;
    private static final int UV = IQuadTransformer.UV0;
    private static final int COLOR = IQuadTransformer.COLOR;
    private static final int CORNERS = 4;
    private static final float CLOSE = 1.0E-3F;
    /** Where on a face it is asked whether another one lies over it, along each edge. */
    private static final float[] SAMPLES = {0.1F, 0.5F, 0.9F};

    private SnowQuads() {
    }

    /** True when the face points up at least this much, measured from its corners (a turned face's direction is rounded). */
    static boolean facesUp(final BakedQuad quad, final float least) {
        return normal(quad.getVertices())[1] >= least;
    }

    /**
     * True when the sky sees at least a part of this upward face: some point of it has no other upward face of the same
     * model above it. A shingle roof is a model of many layers, and its boards and beams must keep their own picture
     * for whoever looks at them from inside.
     */
    static boolean open(final BakedQuad quad, final List<BakedQuad> upward) {
        if (upward.size() < 2) {
            return true;
        }
        final int[] v = quad.getVertices();
        for (final float s : SAMPLES) {
            for (final float t : SAMPLES) {
                final float x = between(v, 0, s, t);
                final float y = between(v, 1, s, t);
                final float z = between(v, 2, s, t);
                if (!under(x, y, z, quad, upward)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean under(final float x, final float y, final float z, final BakedQuad self, final List<BakedQuad> upward) {
        for (final BakedQuad other : upward) {
            if (other != self && heightAt(other.getVertices(), x, z) > y + 2 * CLOSE) {
                return true;
            }
        }
        return false;
    }

    /** The height of an upward face at (x, z), or minus infinity when it does not reach there. */
    static float heightAt(final int[] v, final float x, final float z) {
        if (x < low(v, 0) || x > high(v, 0) || z < low(v, 2) || z > high(v, 2)) {
            return Float.NEGATIVE_INFINITY;
        }
        final float[] n = normal(v);
        return at(v, 0, 1) - (n[0] * (x - at(v, 0, 0)) + n[2] * (z - at(v, 0, 2))) / n[1];
    }

    /** The same face as snow: the sprite laid over the block grid, no biome tint, no colour of its own. */
    static BakedQuad snowed(final BakedQuad quad, final TextureAtlasSprite snow) {
        final int[] v = quad.getVertices().clone();
        final float[] n = normal(v);
        // level faces take the picture from above; a steep one from the side it leans to, so it is never stretched much.
        // Both follow the block's own coordinates, so the picture goes on from block to block.
        final boolean leansX = Math.abs(n[0]) > 1.05F * n[1] && Math.abs(n[0]) >= Math.abs(n[2]);
        final boolean leansZ = !leansX && Math.abs(n[2]) > 1.05F * n[1];
        final float[] us = new float[CORNERS];
        final float[] vs = new float[CORNERS];
        for (int corner = 0; corner < CORNERS; corner++) {
            us[corner] = leansX ? at(v, corner, 2) : at(v, corner, 0);
            vs[corner] = leansX || leansZ ? 1.0F - at(v, corner, 1) : at(v, corner, 2);
        }
        intoSprite(us);
        intoSprite(vs);
        // the game draws a sprite a hair smaller than it is, so its neighbours in the atlas never show at the edges
        final float shrink = snow.uvShrinkRatio();
        final float middleU = (us[0] + us[1] + us[2] + us[3]) / CORNERS;
        final float middleV = (vs[0] + vs[1] + vs[2] + vs[3]) / CORNERS;
        for (int corner = 0; corner < CORNERS; corner++) {
            final int offset = corner * STRIDE;
            v[offset + UV] = Float.floatToRawIntBits(snow.getU(Mth.lerp(shrink, us[corner], middleU)));
            v[offset + UV + 1] = Float.floatToRawIntBits(snow.getV(Mth.lerp(shrink, vs[corner], middleV)));
            v[offset + COLOR] = -1;
        }
        return new BakedQuad(v, -1, quad.getDirection(), snow, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** True when the two faces have the same corners (in the same order): one face that a model hands out for two layers. */
    static boolean samePlace(final BakedQuad one, final BakedQuad other) {
        for (int corner = 0; corner < CORNERS; corner++) {
            for (int axis = 0; axis < 3; axis++) {
                if (Math.abs(at(one.getVertices(), corner, axis) - at(other.getVertices(), corner, axis)) > CLOSE) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Moves a run of block coordinates by whole blocks into 0 to 1, where the sprite is. A face that reaches over the
     * block's edge (a shingle's lower end) cannot be moved by whole blocks; it starts at the sprite's edge instead.
     */
    private static void intoSprite(final float[] run) {
        final float low = Math.min(Math.min(run[0], run[1]), Math.min(run[2], run[3]));
        final float high = Math.max(Math.max(run[0], run[1]), Math.max(run[2], run[3]));
        final float whole = (float) Math.floor(low + CLOSE);
        final float start = high - whole > 1.0F + CLOSE ? low : whole;
        final float size = Math.max(1.0F, high - start);
        for (int i = 0; i < run.length; i++) {
            run[i] = Mth.clamp((run[i] - start) / size, 0.0F, 1.0F);
        }
    }

    /** The unit normal, from the two diagonals. */
    private static float[] normal(final int[] v) {
        final float ax = at(v, 2, 0) - at(v, 0, 0);
        final float ay = at(v, 2, 1) - at(v, 0, 1);
        final float az = at(v, 2, 2) - at(v, 0, 2);
        final float bx = at(v, 3, 0) - at(v, 1, 0);
        final float by = at(v, 3, 1) - at(v, 1, 1);
        final float bz = at(v, 3, 2) - at(v, 1, 2);
        final float x = ay * bz - az * by;
        final float y = az * bx - ax * bz;
        final float z = ax * by - ay * bx;
        final float length = Mth.sqrt(x * x + y * y + z * z);
        return length < 1.0E-9F ? new float[]{0.0F, 0.0F, 0.0F} : new float[]{x / length, y / length, z / length};
    }

    private static float at(final int[] v, final int corner, final int axis) {
        return Float.intBitsToFloat(v[corner * STRIDE + axis]);
    }

    private static float between(final int[] v, final int axis, final float s, final float t) {
        return Mth.lerp(t, Mth.lerp(s, at(v, 0, axis), at(v, 1, axis)), Mth.lerp(s, at(v, 3, axis), at(v, 2, axis)));
    }

    private static float low(final int[] v, final int axis) {
        return Math.min(Math.min(at(v, 0, axis), at(v, 1, axis)), Math.min(at(v, 2, axis), at(v, 3, axis)));
    }

    private static float high(final int[] v, final int axis) {
        return Math.max(Math.max(at(v, 0, axis), at(v, 1, axis)), Math.max(at(v, 2, axis), at(v, 3, axis)));
    }
}
