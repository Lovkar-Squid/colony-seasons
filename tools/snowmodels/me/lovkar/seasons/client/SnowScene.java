package me.lovkar.seasons.client;

import me.lovkar.seasons.winter.SnowRules;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Pictures of the snowed-over look (chunk SN1), drawn without a game: a small village of real block states, decided by
 * {@link SnowRules}, drawn with the faces {@link SnowedModel} hands out, through a little software rasteriser with the
 * game's flat side shading and no smooth lighting, shadows or shaders. It shows which faces turn white and how the snow
 * comes in patches, not what a shader pack makes of them.
 */
public final class SnowScene {

    private static final int SIZE = 30;
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 800;
    /** Every picture is drawn this much larger and scaled down. */
    private static final int FINE = 2;

    private static final Grid WORLD = new Grid();
    /** The shingles' materials; made once the registries are there. */
    private static ModelData roof;

    private SnowScene() {
    }

    private static BlockState s(final Block block) {
        return block.defaultBlockState();
    }

    private static void fill(final int x1, final int y1, final int z1, final int x2, final int y2, final int z2, final BlockState state) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    WORLD.set(x, y, z, state);
                }
            }
        }
    }

    private static BlockState stairs(final Block block, final Direction facing) {
        return s(block).setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(BlockStateProperties.HALF, Half.BOTTOM);
    }

    private static void tree(final int x, final int z, final int y, final Block log, final Block leaves, final boolean pointed) {
        final int height = pointed ? 7 : 5;
        final BlockState leaf = s(leaves).setValue(BlockStateProperties.PERSISTENT, true);
        for (int dy = 2; dy <= height; dy++) {
            final int r = pointed ? dy == height ? 0 : dy % 2 == 0 ? 2 : 1 : dy >= height ? 1 : 2;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) < 2 * r || r == 0 || r == 1 && !pointed && dy < height) {
                        WORLD.set(x + dx, y + dy, z + dz, leaf);
                    }
                }
            }
        }
        fill(x, y, z, x, y + height - 1, z, s(log));
        WORLD.set(x, y + height, z, leaf);
    }

    /** A house with its ridge along x: walls from (x1, z1) to (x2, z2), a roof of {@code roof} with eaves of one block. */
    private static void house(final int x1, final int z1, final int x2, final int z2, final Block wall, final Block corner, final Block roof) {
        final int eaves = 4;
        fill(x1, 0, z1, x2, 0, z2, s(Blocks.SPRUCE_PLANKS));
        fill(x1, 1, z1, x2, eaves, z2, s(wall));
        fill(x1 + 1, 1, z1 + 1, x2 - 1, eaves, z2 - 1, s(Blocks.AIR));
        for (final int x : new int[]{x1, x2}) {
            for (final int z : new int[]{z1, z2}) {
                fill(x, 1, z, x, eaves, z, s(corner));
            }
        }
        for (int x = x1 + 2; x < x2; x += 3) {
            WORLD.set(x, 2, z2, s(Blocks.GLASS));
        }
        final int middle = (z1 + z2) / 2;
        for (int step = 0; z1 - 1 + step < middle; step++) {
            for (int x = x1 - 1; x <= x2 + 1; x++) {
                WORLD.set(x, eaves + step, z1 - 1 + step, stairs(roof, Direction.SOUTH));
                WORLD.set(x, eaves + step, z2 + 1 - step, stairs(roof, Direction.NORTH));
            }
            for (int z = z1 + step; z <= z2 - step; z++) {
                WORLD.set(x1, eaves + step, z, s(wall));
                WORLD.set(x2, eaves + step, z, s(wall));
            }
        }
        final int top = eaves + middle - z1 + 1;
        for (int x = x1 - 1; x <= x2 + 1; x++) {
            WORLD.set(x, top, middle, roof == Blocks.SPRUCE_STAIRS ? s(Blocks.SPRUCE_SLAB) : s(Blocks.DEEPSLATE_TILE_SLAB));
        }
        fill(x1 + 1, top - 1, middle, x2 - 1, top - 1, middle, s(Blocks.SPRUCE_PLANKS));
        WORLD.set(x1, top - 1, middle, s(wall));
        WORLD.set(x2, top - 1, middle, s(wall));
    }

    private static void village() {
        fill(0, -4, 0, SIZE - 1, -1, SIZE - 1, s(Blocks.DIRT));
        fill(0, 0, 0, SIZE - 1, 0, SIZE - 1, s(Blocks.GRASS_BLOCK));
        // the houses: Domum Ornamentum's shingles, and vanilla stairs
        house(3, 4, 11, 10, Blocks.WHITE_TERRACOTTA, Blocks.SPRUCE_LOG, SnowModelsTest.shingle("shingle"));
        house(18, 4, 25, 10, Blocks.BRICKS, Blocks.STRIPPED_SPRUCE_LOG, Blocks.SPRUCE_STAIRS);
        // a street of dirt path with a gravel and a stone stretch, and a paved bit of square
        fill(0, 0, 14, SIZE - 1, 0, 16, s(Blocks.DIRT_PATH));
        fill(8, 0, 14, 12, 0, 16, s(Blocks.GRAVEL));
        fill(13, 0, 13, 17, 0, 17, s(Blocks.STONE_BRICKS));
        for (final int[] cell : new int[][]{{13, 14}, {15, 13}, {16, 16}, {14, 17}, {17, 15}}) {
            WORLD.set(cell[0], 0, cell[1], s(cell[0] % 2 == 0 ? Blocks.COBBLESTONE : Blocks.ANDESITE));
        }
        fill(14, 0, 11, 15, 0, 12, s(Blocks.DIRT_PATH));
        // a fenced field and its crops
        fill(1, 0, 20, 8, 0, 26, s(Blocks.FARMLAND));
        fill(1, 1, 20, 8, 1, 26, s(Blocks.WHEAT).setValue(BlockStateProperties.AGE_7, 6));
        fill(4, 0, 20, 4, 0, 26, s(Blocks.WATER));
        fill(4, 1, 20, 4, 1, 26, s(Blocks.AIR));
        for (int x = 0; x <= 9; x++) {
            fence(x, 19);
            fence(x, 27);
        }
        for (int z = 20; z <= 26; z++) {
            fence(0, z);
            fence(9, z);
        }
        // a lamp post, plants, a glass house with grass in it
        fill(19, 1, 12, 19, 3, 12, s(Blocks.SPRUCE_FENCE));
        WORLD.set(19, 4, 12, s(Blocks.LANTERN));
        for (final int[] cell : new int[][]{{2, 12}, {6, 12}, {13, 3}, {15, 6}, {14, 9}, {21, 19}, {24, 18}, {12, 22}, {27, 12}, {28, 8}, {12, 1}, {11, 19}}) {
            WORLD.set(cell[0], 1, cell[1], s(cell[0] % 3 == 0 ? Blocks.POPPY : Blocks.SHORT_GRASS));
        }
        fill(12, 1, 20, 16, 3, 24, s(Blocks.GLASS));
        fill(13, 1, 21, 15, 2, 23, s(Blocks.AIR));
        // a pond with a slab bridge
        fill(19, 0, 20, 23, 0, 26, s(Blocks.WATER));
        fill(19, -1, 20, 23, -1, 26, s(Blocks.SAND));
        fill(21, 1, 19, 21, 1, 27, s(Blocks.SPRUCE_SLAB));
        // a rocky rise with trees
        fill(25, 1, 20, 29, 1, 29, s(Blocks.STONE));
        fill(25, 0, 20, 29, 0, 29, s(Blocks.STONE));
        fill(26, 2, 22, 29, 2, 29, s(Blocks.STONE));
        fill(27, 3, 24, 29, 3, 29, s(Blocks.GRASS_BLOCK));
        tree(14, 5, 1, Blocks.OAK_LOG, Blocks.OAK_LEAVES, false);
        tree(28, 27, 4, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, true);
        tree(27, 13, 1, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, true);
        tree(1, 2, 1, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, true);
    }

    private static void fence(final int x, final int z) {
        WORLD.set(x, 1, z, s(Blocks.SPRUCE_FENCE));
    }

    private static void joinFences() {
        for (final Map.Entry<BlockPos, BlockState> entry : new ArrayList<>(WORLD.blocks.entrySet())) {
            if (entry.getValue().is(Blocks.SPRUCE_FENCE)) {
                BlockState state = entry.getValue();
                for (final Direction side : Direction.Plane.HORIZONTAL) {
                    state = state.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side),
                            WORLD.getBlockState(entry.getKey().relative(side)).is(Blocks.SPRUCE_FENCE));
                }
                WORLD.blocks.put(entry.getKey(), state);
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    /** A camera, the colour buffer and the depth buffer. */
    private static final class View {
        final double[] eye;
        final double[] right;
        final double[] up;
        final double[] ahead;
        final double zoom;
        final int w = WIDTH * FINE;
        final int h = HEIGHT * FINE;
        final int[] colour = new int[w * h];
        final float[] depth = new float[w * h];

        View(final double[] eye, final double[] target, final double degrees) {
            this.eye = eye;
            ahead = unit(new double[]{target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]});
            right = unit(new double[]{-ahead[2], 0, ahead[0]});
            up = new double[]{right[1] * ahead[2] - right[2] * ahead[1], right[2] * ahead[0] - right[0] * ahead[2], right[0] * ahead[1] - right[1] * ahead[0]};
            zoom = h / 2.0 / Math.tan(Math.toRadians(degrees) / 2);
            for (int y = 0; y < h; y++) {
                final float t = (float) y / h;
                Arrays.fill(colour, y * w, y * w + w, 0xFF000000 | (int) (150 + 60 * t) << 16 | (int) (180 + 40 * t) << 8 | (int) (215 + 20 * t));
            }
        }

        private static double[] unit(final double[] v) {
            final double length = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            return new double[]{v[0] / length, v[1] / length, v[2] / length};
        }

        /** Screen x, screen y and 1 / distance. */
        private double[] project(final double x, final double y, final double z) {
            final double dx = x - eye[0];
            final double dy = y - eye[1];
            final double dz = z - eye[2];
            final double far = dx * ahead[0] + dy * ahead[1] + dz * ahead[2];
            return new double[]{w / 2.0 + zoom * (dx * right[0] + dy * right[1] + dz * right[2]) / far,
                    h / 2.0 - zoom * (dx * up[0] + dy * up[1] + dz * up[2]) / far, 1 / far};
        }

        void quad(final BakedQuad quad, final BlockPos pos, final int tint, final float shade, final float opacity) {
            final double[][] p = new double[4][];
            final double[][] uv = new double[4][2];
            final TextureAtlasSprite sprite = quad.getSprite();
            for (int i = 0; i < 4; i++) {
                p[i] = project(pos.getX() + at(quad, i, 0), pos.getY() + at(quad, i, 1), pos.getZ() + at(quad, i, 2));
                uv[i][0] = (at(quad, i, IQuadTransformer.UV0) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
                uv[i][1] = (at(quad, i, IQuadTransformer.UV0 + 1) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
                if (p[i][2] <= 0.005) {
                    return;
                }
            }
            final BufferedImage image = Headless.image(sprite);
            triangle(p, uv, 0, 1, 2, image, tint, shade, opacity);
            triangle(p, uv, 0, 2, 3, image, tint, shade, opacity);
        }

        private void triangle(final double[][] p, final double[][] uv, final int a, final int b, final int c, final BufferedImage image,
                              final int tint, final float shade, final float opacity) {
            final double area = (p[b][0] - p[a][0]) * (p[c][1] - p[a][1]) - (p[b][1] - p[a][1]) * (p[c][0] - p[a][0]);
            if (area >= 0) {
                return; // a back face (the models wind the other way round on a screen whose y points down)
            }
            final int x1 = (int) Math.max(0, Math.floor(Math.min(p[a][0], Math.min(p[b][0], p[c][0]))));
            final int x2 = (int) Math.min(w - 1, Math.ceil(Math.max(p[a][0], Math.max(p[b][0], p[c][0]))));
            final int y1 = (int) Math.max(0, Math.floor(Math.min(p[a][1], Math.min(p[b][1], p[c][1]))));
            final int y2 = (int) Math.min(h - 1, Math.ceil(Math.max(p[a][1], Math.max(p[b][1], p[c][1]))));
            for (int y = y1; y <= y2; y++) {
                for (int x = x1; x <= x2; x++) {
                    final double wb = ((x + 0.5 - p[a][0]) * (p[c][1] - p[a][1]) - (y + 0.5 - p[a][1]) * (p[c][0] - p[a][0])) / area;
                    final double wc = ((p[b][0] - p[a][0]) * (y + 0.5 - p[a][1]) - (p[b][1] - p[a][1]) * (x + 0.5 - p[a][0])) / area;
                    final double wa = 1 - wb - wc;
                    if (wa < 0 || wb < 0 || wc < 0) {
                        continue;
                    }
                    final double near = wa * p[a][2] + wb * p[b][2] + wc * p[c][2];
                    if (near <= depth[y * w + x]) {
                        continue;
                    }
                    final double u = (wa * uv[a][0] * p[a][2] + wb * uv[b][0] * p[b][2] + wc * uv[c][0] * p[c][2]) / near;
                    final double v = (wa * uv[a][1] * p[a][2] + wb * uv[b][1] * p[b][2] + wc * uv[c][1] * p[c][2]) / near;
                    final int texel = image.getRGB(Math.clamp((int) (u * 16), 0, 15), Math.clamp((int) (v * 16), 0, 15));
                    if (texel >>> 24 < 100) {
                        continue;
                    }
                    final int under = colour[y * w + x];
                    int out = 0xFF000000;
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        final float lit = (texel >> shift & 255) * (tint >> shift & 255) / 255.0F * shade;
                        out |= (int) (opacity * lit + (1 - opacity) * (under >> shift & 255)) << shift;
                    }
                    colour[y * w + x] = out;
                    if (opacity == 1) {
                        depth[y * w + x] = (float) near;
                    }
                }
            }
        }

        BufferedImage image(final String title) {
            final BufferedImage large = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            large.setRGB(0, 0, w, h, colour, 0, w);
            final BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            final Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.drawImage(large, 0, 0, WIDTH, HEIGHT, null);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRect(0, 0, g.getFontMetrics().stringWidth(title) + 28, 38);
            g.setColor(Color.WHITE);
            g.drawString(title, 14, 27);
            g.dispose();
            return out;
        }
    }

    private static float at(final BakedQuad quad, final int corner, final int part) {
        return Float.intBitsToFloat(quad.getVertices()[corner * IQuadTransformer.STRIDE + part]);
    }

    private static int tint(final BlockState state, final BakedQuad quad) {
        if (!quad.isTinted() || quad.getTintIndex() > 255) {
            return 0xFFFFFF;
        }
        return state.is(Blocks.SPRUCE_LEAVES) ? 0x619961 : state.is(Blocks.OAK_LEAVES) ? 0x77AB2F : 0x91BD59;
    }

    private static float shade(final BakedQuad quad) {
        return !quad.isShade() ? 1 : switch (quad.getDirection()) {
            case UP -> 1;
            case DOWN -> 0.5F;
            case NORTH, SOUTH -> 0.8F;
            case EAST, WEST -> 0.6F;
        };
    }

    private static BufferedImage draw(final double share, final boolean full, final double[] eye, final double[] target, final double degrees, final String title) {
        final View view = new View(eye, target, degrees);
        final TextureAtlasSprite snow = Headless.sprite("minecraft:block/snow");
        for (final Map.Entry<BlockPos, BlockState> entry : WORLD.blocks.entrySet()) {
            final BlockState state = entry.getValue();
            final BlockPos pos = entry.getKey();
            if (state.isAir() || !state.getFluidState().isEmpty()) {
                continue;
            }
            final BakedModel snowy = state.hasProperty(SnowyDirtBlock.SNOWY) ? Headless.model(state.setValue(SnowyDirtBlock.SNOWY, true)) : null;
            final SnowedModel model = new SnowedModel(Headless.model(state), snowy, snow, (self, level, at, asked) -> {
                final SnowRules.Kind kind = self.kind(asked, 0);
                return SnowRules.covered(kind, asked, at, share, full, WORLD) ? kind : SnowRules.Kind.NONE;
            });
            final boolean shingle = state.getBlock() instanceof com.ldtteam.domumornamentum.block.decorative.ShingleBlock;
            final ModelData data = model.getModelData(null, pos, state, shingle ? roof : ModelData.EMPTY);
            final long seed = state.getSeed(pos);
            final RandomSource random = RandomSource.create(seed);
            for (final RenderType layer : model.getRenderTypes(state, random, data)) {
                for (int i = 0; i <= 6; i++) {
                    final Direction side = i == 6 ? null : Direction.values()[i];
                    if (side != null && !Block.shouldRenderFace(state, WORLD, pos, side, pos.relative(side))) {
                        continue;
                    }
                    random.setSeed(seed);
                    for (final BakedQuad quad : model.getQuads(state, side, random, data, layer)) {
                        view.quad(quad, pos, tint(state, quad), shade(quad), 1);
                    }
                }
            }
        }
        // the water last: one flat face a little under the block's top
        final BakedQuad top = Headless.model(s(Blocks.STONE)).getQuads(s(Blocks.STONE), Direction.UP, RandomSource.create(1), ModelData.EMPTY, null).getFirst();
        final BakedQuad water = SnowQuads.snowed(top, Headless.sprite("minecraft:block/water_still"));
        for (final Map.Entry<BlockPos, BlockState> entry : WORLD.blocks.entrySet()) {
            if (entry.getValue().is(Blocks.WATER)) {
                view.quad(water, entry.getKey(), 0x3F76E4, 1, 0.7F);
            }
        }
        return view.image(title);
    }

    private static void sheet(final File file, final List<BufferedImage> pictures, final int columns) throws Exception {
        final int rows = (pictures.size() + columns - 1) / columns;
        final BufferedImage out = new BufferedImage(columns * WIDTH, rows * HEIGHT, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = out.createGraphics();
        for (int i = 0; i < pictures.size(); i++) {
            g.drawImage(pictures.get(i), i % columns * WIDTH, i / columns * HEIGHT, null);
        }
        g.dispose();
        ImageIO.write(out, "png", file);
        System.out.println("wrote " + file.getName());
    }

    public static void main(final String[] args) throws Exception {
        Headless.boot();
        for (final Block material : List.of(Blocks.DEEPSLATE_TILES, Blocks.SPRUCE_PLANKS)) {
            Headless.model(s(material));
        }
        roof = SnowModelsTest.shingles(Blocks.DEEPSLATE_TILES, Blocks.SPRUCE_PLANKS);
        village();
        joinFences();
        final File folder = new File(args[0]);
        final String name = args[1] + "-sn1-";
        final double[] eye = {-8, 24, 44};
        final double[] target = {14, 0, 13};
        sheet(new File(folder, name + "coming.png"), List.of(
                draw(0, true, eye, target, 38, "before winter (or winterGround = off)"),
                draw(1 / 3.0, true, eye, target, 38, "first day of winter: a third"),
                draw(2 / 3.0, true, eye, target, 38, "second day: two thirds"),
                draw(1, true, eye, target, 38, "from the third day on, and all through the Winter Festival")), 2);
        sheet(new File(folder, name + "light.png"), List.of(draw(1, false, eye, target, 38, "winterGround = light: the natural ground only")), 1);
        sheet(new File(folder, name + "close.png"), List.of(
                draw(1, true, new double[]{-3, 12, 19}, new double[]{8, 5, 8}, 42, "Domum Ornamentum shingles"),
                draw(1, true, new double[]{30, 11, 20}, new double[]{20, 4, 8}, 42, "vanilla stairs, a lamp post, the street"),
                draw(1, true, new double[]{12, 7, 33}, new double[]{17, 0, 21}, 46, "a glass house, a pond and its slab bridge, the rocky rise"),
                draw(1, true, new double[]{-5, 6, 29}, new double[]{5, 0, 21}, 46, "farmland, crops and water stay; the ground under the fences is white")), 2);
        System.exit(0);
    }
}
