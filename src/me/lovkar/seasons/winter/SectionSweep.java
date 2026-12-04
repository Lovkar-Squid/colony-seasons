package me.lovkar.seasons.winter;

import java.util.Arrays;

/**
 * Which sections of the world are drawn again after the snow changed, and in what order: every chunk round the player
 * once, the nearest first, a fixed number of sections per step, so a change rolls outwards and never costs a whole
 * redraw at once. Pure bookkeeping, no game class.
 */
public final class SectionSweep {

    /** What the sweep asks for: the sections of a chunk that hold its surface (none when the chunk is not loaded). */
    @FunctionalInterface
    public interface Surface {
        int[] sections(int chunkX, int chunkZ);
    }

    /** What the sweep does with a section. */
    @FunctionalInterface
    public interface Redraw {
        void section(int chunkX, int sectionY, int chunkZ);
    }

    private static final int[] NONE = new int[0];

    private final int centerX;
    private final int centerZ;
    private final int radius;
    /** The chunks as squared distance, then x and z from the centre, so sorting the numbers sorts the chunks. */
    private final long[] chunks;
    private int next;
    private int[] pending = NONE;
    private int pendingNext;

    public SectionSweep(final int centerX, final int centerZ, final int radius) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.radius = radius;
        final int side = 2 * radius + 1;
        chunks = new long[side * side];
        int i = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                chunks[i++] = (long) (dx * dx + dz * dz) << 32 | (long) (dx + radius) << 16 | dz + radius;
            }
        }
        Arrays.sort(chunks);
    }

    /** True once every chunk had its turn. */
    public boolean done() {
        return next >= chunks.length && pendingNext >= pending.length;
    }

    /** Redraw the next {@code budget} sections (fewer only at the end). */
    public void step(final int budget, final Surface surface, final Redraw redraw) {
        int left = budget;
        while (left > 0 && !done()) {
            if (pendingNext >= pending.length) {
                pending = surface.sections(chunkX(next), chunkZ(next));
                pendingNext = 0;
                next++;
                continue;
            }
            redraw.section(chunkX(next - 1), pending[pendingNext++], chunkZ(next - 1));
            left--;
        }
    }

    private int chunkX(final int index) {
        return centerX + (int) (chunks[index] >>> 16 & 0xFFFF) - radius;
    }

    private int chunkZ(final int index) {
        return centerZ + (int) (chunks[index] & 0xFFFF) - radius;
    }
}
