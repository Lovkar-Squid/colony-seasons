package me.lovkar.seasons.decor;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.lovkar.seasons.block.SeasonsBlocks;
import me.lovkar.seasons.block.SupporterPlaqueBlock;
import me.lovkar.seasons.colony.BuildingTownSquare;
import me.lovkar.seasons.styles.SupporterStyles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Where the supporter plaque of a Titan colony goes (0.4.0, chunk S4, plan section 4): a soft fixture of the square's
 * group, planned beside the festival tree while the colony's look in force has the plaque on ({@link
 * me.lovkar.seasons.styles.Look#plaque}). It only reads: it sets no block, and the cell it names is one the cell rule
 * would take ({@link DecorPlacer#refusal}): air, on a block that is solid on top, inside the colony's claim and not
 * listed by another group. When no such cell is found there is no plaque, and the tree is planned as if it had never
 * been asked for ({@link PieceLoader#plan}: a plaque cell that is occupied when the plan is made is skipped and counted
 * nowhere, as the tree's foot is).
 *
 * <ul>
 *   <li>on a Town Square: the first free cell beside the {@code gift} tag cell, in the order {@link #beside} gives (the
 *       cells to its two sides, then the one behind it; never the one between the gift pile and the tree, which may be a
 *       cell of the tree and would put the board's face against the gift pile), facing away from the tree;</li>
 *   <li>at the festival marker: the cell in front of the marker (the way its pennant faces), one beyond the footprint of
 *       the marker's tree piece, facing the way the marker does.</li>
 * </ul>
 *
 * <p>A cell that already holds a plaque of this group is chosen first, so a plaque that stands is never joined by a
 * second one when an earlier cell frees up.</p>
 */
final class PlaqueFixture {
    private PlaqueFixture() {
    }

    /** The cells beside a gift cell whose outward direction is {@code away}, in the order they are tried (never towards the tree). */
    static List<Direction> beside(final Direction away) {
        return List.of(away.getClockWise(), away.getCounterClockWise(), away);
    }

    /** The plaque as a plan cell ({@code rel} to the anchor), or {@code null}: none wanted, or no cell for it. */
    static PieceLoader.PieceCell onSquare(final BuildingTownSquare square, final DecorWork.Target target, final Set<BlockPos> others) {
        final IColony colony = square.getColony();
        if (colony == null || !(colony.getWorld() instanceof ServerLevel level) || !wanted(level, colony)) {
            return null;
        }
        final Spot spot = squareSpot(level, colony.getID(), square, target, others);
        return spot == null ? null : cell(target.owner().pos(), spot);
    }

    /** The plaque of a festival marker's tree, or {@code null}. {@code level} and {@code colonyId} are the target's own. */
    static PieceLoader.PieceCell atMarker(final ServerLevel level, final int colonyId, final DecorWork.Target target, final int pieceLevel) {
        if (level == null || colonyId < 0) {
            return null;
        }
        final IColony colony = colonyOf(level, colonyId);
        if (colony == null || !wanted(level, colony)) {
            return null;
        }
        final Spot spot = markerSpot(level, colonyId, target, pieceLevel);
        return spot == null ? null : cell(target.owner().pos(), spot);
    }

    /** The world cell of a Town Square's plaque ({@code null}: none), for the square's box: it stands on the paving like its fixtures. */
    static BlockPos squareCell(final BuildingTownSquare square, final DecorWork.Target target, final Set<BlockPos> others) {
        final PieceLoader.PieceCell cell = onSquare(square, target, others);
        return cell == null ? null : target.owner().pos().offset(cell.rel());
    }

    /** Whether the colony's look in force wants a plaque (the server decides: the owner's tier and the choice, never a client). */
    private static boolean wanted(final ServerLevel level, final IColony colony) {
        return SupporterStyles.look(level, colony).plaque();
    }

    private static IColony colonyOf(final ServerLevel level, final int id) {
        try {
            return IColonyManager.getInstance().getColonyByWorld(id, level);
        } catch (final RuntimeException unavailable) {
            return null;
        }
    }

    private record Spot(BlockPos pos, Direction facing) {
    }

    private static PieceLoader.PieceCell cell(final BlockPos anchor, final Spot spot) {
        return new PieceLoader.PieceCell(spot.pos().subtract(anchor), SeasonsBlocks.SUPPORTER_PLAQUE.get().defaultBlockState()
                .setValue(SupporterPlaqueBlock.FACING, spot.facing()), false, false, false, false, false);
    }

    private static Spot squareSpot(final ServerLevel level, final int colony, final BuildingTownSquare square, final DecorWork.Target target,
                                   final Set<BlockPos> others) {
        final BlockPos anchor = target.owner().pos();
        final List<BlockPos> gifts = square.getLocationsFromTag(BuildingTownSquare.TAG_GIFT);
        BlockPos gift = null;
        if (gifts != null) {
            for (final BlockPos g : gifts) {
                if (gift == null || g.compareTo(gift) < 0) {
                    gift = g;
                }
            }
        }
        if (gift == null) {
            return null;
        }
        final BlockPos rel = gift.subtract(anchor);
        final Direction away = rel.getX() == 0 && rel.getZ() == 0 ? Direction.NORTH : Direction.getNearest(rel.getX(), 0, rel.getZ());
        final List<BlockPos> candidates = new ArrayList<>();
        for (final Direction d : beside(away)) {
            final BlockPos c = gift.relative(d);
            if (!c.equals(anchor) && !others.contains(c)) {
                candidates.add(c.immutable());
            }
        }
        final BlockPos at = choose(level, colony, target.owner(), candidates);
        return at == null ? null : new Spot(at, facingAway(at, anchor, away));
    }

    private static Spot markerSpot(final ServerLevel level, final int colony, final DecorWork.Target target, final int pieceLevel) {
        final BlockPos marker = target.owner().pos();
        final Direction facing = PieceLoader.facing(target.rotation());
        final PieceLoader.Piece piece = PieceLoader.request(level, target.pack(), PieceLoader.pathFor(pieceLevel), target.rotation());
        if (piece == null) {
            return null;                              // the tree piece is still loading: no plaque yet, the tree does not wait for it
        }
        final BlockPos lo = piece.min();
        final BlockPos hi = piece.max();
        final int reach = switch (facing) {
            case NORTH -> -lo.getZ();
            case SOUTH -> hi.getZ();
            case WEST -> -lo.getX();
            default -> hi.getX();
        };
        final BlockPos at = choose(level, colony, target.owner(), List.of(marker.relative(facing, Math.max(0, reach) + 1)));
        return at == null ? null : new Spot(at, facing);
    }

    /** The way a plaque at {@code at} faces: away from the anchor (the tree), {@code fallback} when it stands on the anchor's column. */
    private static Direction facingAway(final BlockPos at, final BlockPos anchor, final Direction fallback) {
        final int dx = at.getX() - anchor.getX();
        final int dz = at.getZ() - anchor.getZ();
        return dx == 0 && dz == 0 ? fallback : Direction.getNearest(dx, 0, dz);
    }

    /**
     * The cell for the plaque: one of {@code candidates} that already holds a plaque this group lists, else the first
     * that is free, else {@code null}. Reads loaded chunks only.
     */
    private static BlockPos choose(final ServerLevel level, final int colony, final DecorLedger.Owner owner, final List<BlockPos> candidates) {
        final DecorLedger ledger = DecorLedger.peek(level);
        for (final BlockPos c : candidates) {
            if (level.hasChunkAt(c) && level.getBlockState(c).getBlock() instanceof SupporterPlaqueBlock) {
                final DecorLedger.Located at = ledger == null ? null : ledger.at(c);
                if (at != null && at.colony() == colony && at.owner().equals(owner)) {
                    return c;
                }
            }
        }
        for (final BlockPos c : candidates) {
            if (free(level, ledger, colony, c)) {
                return c;
            }
        }
        return null;
    }

    private static boolean free(final ServerLevel level, final DecorLedger ledger, final int colony, final BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.hasChunkAt(pos.below()) || !level.getBlockState(pos).isAir()
                || ledger != null && ledger.at(pos) != null || DecorPlacer.colonyAt(level, pos) != colony) {
            return false;
        }
        final BlockState below = level.getBlockState(pos.below());
        return below.isFaceSturdy(level, pos.below(), Direction.UP);
    }
}
