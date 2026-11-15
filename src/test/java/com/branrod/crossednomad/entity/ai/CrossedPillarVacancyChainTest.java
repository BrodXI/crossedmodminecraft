package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedPillarVacancyChainTest {
    @Test
    void completedPhysicalVacancyCannotBlockRenewedRealPillarObstructionUntilLeaseExpiry() {
        assertTrue(CrossedPillarVacancyChain.hasUnfinishedLeasedMovement(true, 1, 4),
                "an actual unfinished four-body chain retains its original lease");
        assertFalse(CrossedPillarVacancyChain.hasUnfinishedLeasedMovement(true, 4, 4),
                "a fully physically vacated chain must not monopolize a reoccupied pillar cube");
        assertFalse(CrossedPillarVacancyChain.hasUnfinishedLeasedMovement(false, 1, 4),
                "lost claims never authorize lingering physical movement orders");
        assertFalse(CrossedPillarVacancyChain.hasUnfinishedLeasedMovement(true, 0, 0),
                "an empty plan cannot block a real new clearance search");
    }

    @Test
    void cardinalVacancyPreservesUnchangedAxisAndRequiresActualSourceAndClaimClearance() {
        BlockPos source = new BlockPos(0, 64, 1);
        BlockPos destination = source.east();
        BlockPos claim = new BlockPos(0, 64, 0);
        Vec3d offCenter = new Vec3d(0.65D, 64.0D, 1.85D);
        assertEquals(new Vec3d(1.5D, 64.0D, 1.85D),
                CrossedPillarVacancyChain.axisAlignedTarget(offCenter, source, destination),
                "horizontal clearance must not introduce a diagonal correction toward another body");
        assertEquals(new Vec3d(0.65D, 64.0D, 2.5D),
                CrossedPillarVacancyChain.axisAlignedTarget(offCenter, source, source.south()),
                "north/south clearance must preserve the actor's actual X offset");
        assertTrue(CrossedPillarVacancyChain.isOnLivePlannedStep(source, claim, source, destination));
        assertTrue(CrossedPillarVacancyChain.isOnLivePlannedStep(destination, claim, source, destination));
        assertFalse(CrossedPillarVacancyChain.isOnLivePlannedStep(
                source.south(), claim, source, destination),
                "a pushed actor cannot receive a distant stale vacancy MOVE");

        Box stillInSource = new Box(0.8D, 64.0D, 1.55D, 1.4D, 65.95D, 2.15D);
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                stillInSource, destination, true, source, destination, claim),
                "entering the destination block is not physical source vacancy");
        Box cleared = stillInSource.offset(0.45D, 0.0D, 0.0D);
        assertTrue(CrossedPillarVacancyChain.physicallyVacatedStep(
                cleared, destination, true, source, destination, claim),
                "a grounded, off-center real body can finish after fully leaving its original source");
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                cleared, destination, false, source, destination, claim),
                "midair block coordinates are never a completed physical vacancy");
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                cleared, source, true, source, destination, claim),
                "source coordinates cannot impersonate arrival at the real destination");
        // Place the protected claim beside the destination. This box clears
        // the original source, so the failure isolates claim overlap alone.
        BlockPos adjacentClaim = new BlockPos(1, 64, 0);
        Box stillInsideClaim = new Box(1.1D, 64.0D, 0.72D, 1.7D, 65.95D, 1.32D);
        assertFalse(stillInsideClaim.intersects(new Box(source)));
        assertTrue(stillInsideClaim.intersects(new Box(adjacentClaim)));
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                stillInsideClaim, destination, true, source, destination, adjacentClaim),
                "the entire torso must clear the protected pillar cube");
    }

    @Test
    void pillarObstructionWaitCoversExpiredAndReplacementVacancyLeases() {
        long obstructionStartedAt = 1_004L;
        long firstLeaseExpiresAt = obstructionStartedAt + CrossedPillarVacancyChain.LEASE_TICKS;
        long replacementLeaseExpiresAt = firstLeaseExpiresAt + CrossedPillarVacancyChain.LEASE_TICKS;
        long obstructionDeadline = obstructionStartedAt
                + CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS;

        assertEquals(42L, CrossedPillarVacancyChain.LEASE_TICKS);
        assertEquals(90L, CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS);
        assertTrue(obstructionDeadline >= replacementLeaseExpiresAt + 6L,
                "one expired 42-tick vacancy plan must not leave only three ticks for its replacement");
    }

    @Test
    void boundedVacancyEdgesNeverInventUnloadedLongRangeOrVerticalMoves() {
        BlockPos base = new BlockPos(-18_000_000, -58, 17_000_000);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(base, base, base.north()));
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base.north(3), base.north(4)));
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base.north(4), base.north(5)), "never escape bounded local clearance graph");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base, base.north().east()), "no diagonal body jump through blocks");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base, base.up()), "no fabricated vertical support");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base, base), "no fake physical progress");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                base, base.north(7), base.north(8)), "no distant unsolicited pursuit command");
    }
}
