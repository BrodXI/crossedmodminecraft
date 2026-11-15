package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedPillarTrafficTest {
    @Test
    void axisAlignedMovePreservesPerpendicularPhysicalSeparation() {
        Vec3d from = new Vec3d(10.18D, 5.0D, 20.81D);
        BlockPos base = new BlockPos(10, 5, 20);
        Vec3d west = CrossedPillarTraffic.axisAlignedTarget(from, base, base.west());
        assertEquals(9.5D, west.x);
        assertEquals(from.z, west.z, "west MOVE must not steer back into a north/south neighbor");
        Vec3d south = CrossedPillarTraffic.axisAlignedTarget(from, base, base.south());
        assertEquals(from.x, south.x, "south MOVE must not recenter toward an east/west neighbor");
        assertEquals(21.5D, south.z);
    }
    @Test
    void inwardCornerMoveMustActuallyVacateClaimNotOnlyItsCenteredPreview() {
        BlockPos claim = new BlockPos(0, 64, 0);
        BlockPos source = claim.add(1, -1, 1);
        BlockPos destination = source.west();
        Vec3d position = new Vec3d(1.02D, 63.0D, 1.02D);
        Box body = new Box(position.x - 0.3D, position.y, position.z - 0.3D,
                position.x + 0.3D, position.y + 1.8D, position.z + 0.3D);
        Vec3d actualTarget = CrossedPillarTraffic.axisAlignedTarget(position, source, destination);
        Box actualEndpoint = body.offset(actualTarget.x - position.x,
                actualTarget.y - position.y, actualTarget.z - position.z);
        Box centeredPreview = body.offset(0.5D - position.x, 0.0D, 1.5D - position.z);
        assertTrue(CrossedPillarTraffic.clearsClaimBox(centeredPreview, claim),
                "the centered preview would incorrectly claim this corner is vacant");
        assertFalse(CrossedPillarTraffic.clearsClaimBox(actualEndpoint, claim),
                "the real sideways offset still physically intersects the protected upper cube");
        assertTrue(CrossedPillarTraffic.boundedCardinal(claim, source, destination));
    }

    @Test
    void completedBatchesCannotOverfillTwelveBodyBound() {
        assertTrue(CrossedPillarTraffic.withinTotalActorLimit(0, 4));
        assertTrue(CrossedPillarTraffic.withinTotalActorLimit(10, 2));
        assertTrue(CrossedPillarTraffic.withinTotalActorLimit(11, 1));
        assertFalse(CrossedPillarTraffic.withinTotalActorLimit(11, 2));
        assertFalse(CrossedPillarTraffic.withinTotalActorLimit(10, 3));
        assertFalse(CrossedPillarTraffic.withinTotalActorLimit(12, 1));
        assertFalse(CrossedPillarTraffic.withinTotalActorLimit(0, 0));
    }

    @Test
    void alreadyMovingExactClearanceHasOnlyItsOriginalBoundedLeaseGrace() {
        long firstBlock = 993L;
        long originalDeadline = firstBlock + 45L;
        long actionDeadline = firstBlock + 76L;
        long existingLeaseExpiry = 1067L;
        assertTrue(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                1039L, originalDeadline, actionDeadline, existingLeaseExpiry, true),
                "a genuine movement stage at 1037 must not be discarded at the 1038 builder deadline");
        assertFalse(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                1039L, originalDeadline, actionDeadline, existingLeaseExpiry, false),
                "scheduled-only chains never extend a builder's obstruction window");
        assertFalse(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                existingLeaseExpiry, originalDeadline, actionDeadline, existingLeaseExpiry, true),
                "the 40-tick traffic lease cannot renew implicitly");
        assertFalse(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                actionDeadline + 1L, originalDeadline, actionDeadline, actionDeadline + 40L, true),
                "a traffic lease cannot bypass the executor's original action expiry");
        assertFalse(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                originalDeadline, originalDeadline, actionDeadline, existingLeaseExpiry, true),
                "ordinary centering is governed by the unchanged original deadline");
        assertFalse(CrossedPillarTraffic.withinExistingPhysicalLeaseGrace(
                1039L, 0L, actionDeadline, existingLeaseExpiry, true));
    }

    @Test
    void fullySearchedUnsupportedCrowdYieldsWithoutInventingPhysicalExit() {
        assertTrue(CrossedPillarTraffic.shouldYieldForCertifiedNoExit(true, true, 2, false),
                "two unsupported roots with all cardinal directions rejected cannot progress under this claim");
        assertFalse(CrossedPillarTraffic.shouldYieldForCertifiedNoExit(false, true, 2, false),
                "a real running physical chain must keep its original lease");
        assertFalse(CrossedPillarTraffic.shouldYieldForCertifiedNoExit(true, false, 2, false),
                "a transient unrelated or ineligible blocker must not force an immediate yield");
        assertFalse(CrossedPillarTraffic.shouldYieldForCertifiedNoExit(true, true, 0, false),
                "no search is not a negative certificate");
        assertFalse(CrossedPillarTraffic.shouldYieldForCertifiedNoExit(true, true, 28, true),
                "bounded search or charged physical probe exhaustion is UNKNOWN");
    }

    @Test
    void lowerGroundedTorsoMayPhysicallyBlockTheNextClaimedPillar() {
        BlockPos upperClaim = new BlockPos(12, 64, 10);
        BlockPos lowerFoot = upperClaim.down();
        assertTrue(CrossedPillarTraffic.validClaimBlockingFootHeight(
                upperClaim.getY(), lowerFoot.getY()));
        assertTrue(CrossedPillarTraffic.boundedCardinal(upperClaim, lowerFoot, lowerFoot.east()),
                "real body feet one lower can escape horizontally on its own supported ground");
        assertFalse(CrossedPillarTraffic.boundedCardinal(upperClaim, lowerFoot, lowerFoot.east().up()),
                "no teleport or synthetic rise onto the upper claim");
        assertFalse(CrossedPillarTraffic.boundedCardinal(upperClaim,
                upperClaim.down(2), upperClaim.down(2).east()),
                "a body two lower cannot physically occupy this upper claim");
        assertFalse(CrossedPillarTraffic.boundedCardinal(upperClaim,
                upperClaim.up(), upperClaim.up().east()),
                "a body above cannot inherit the lower-body clearance permit");
    }

    @Test
    void supportedVacancyTopologyCannotSkipCellsOrInventAerialMovement() {
        BlockPos base = new BlockPos(-17_345_678, -58, 11_234_567);
        assertTrue(CrossedPillarTraffic.boundedCardinal(base, base, base.west()));
        assertTrue(CrossedPillarTraffic.boundedCardinal(base, base.west(3), base.west(4)));
        assertFalse(CrossedPillarTraffic.boundedCardinal(base, base.west(4), base.west(5)));
        assertFalse(CrossedPillarTraffic.boundedCardinal(base, base, base.north().east()));
        assertFalse(CrossedPillarTraffic.boundedCardinal(base, base, base.up()));
        assertFalse(CrossedPillarTraffic.boundedCardinal(base, base, base));
    }
}
