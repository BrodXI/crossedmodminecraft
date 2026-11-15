package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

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
    void planTimeBuilderSweepRejectsWrongWayCardinalDespiteAnEmptyEndpoint() {
        BlockPos base = new BlockPos(0, 64, 0);
        Box builder = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        // The bystander is genuinely off-center inside the actual claim cube.
        // Moving west clears the endpoint, but first penetrates the builder.
        Box bystander = new Box(0.45D, 64D, 0.2D, 1.05D, 65.8D, 0.8D);
        Vec3d actualPosition = bystander.getCenter();
        Vec3d west = CrossedPillarVacancyChain.axisAlignedTarget(
                actualPosition, base, base.west());
        Box westEnd = bystander.offset(west.x - actualPosition.x, 0D, west.z - actualPosition.z);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(base, base, base.west()));
        assertTrue(bystander.intersects(builder), "this is a real, preexisting owner overlap");
        assertFalse(westEnd.intersects(builder), "endpoint-only tests miss the unsafe swept path");
        assertFalse(CrossedPillarVacancyChain.hasSafeBuilderSweep(bystander, westEnd, builder),
                "do not issue a vacancy instruction that actual live MOVE must deny");
    }

    @Test
    void planTimeBuilderSweepAllowsRealSeparationWithoutMakingTheBuilderMove() {
        BlockPos base = new BlockPos(0, 64, 0);
        Box builder = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        Box bystander = new Box(0.45D, 64D, 0.2D, 1.05D, 65.8D, 0.8D);
        Vec3d current = bystander.getCenter();
        Vec3d east = CrossedPillarVacancyChain.axisAlignedTarget(current, base, base.east());
        Box eastEnd = bystander.offset(east.x - current.x, 0D, east.z - current.z);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(base, base, base.east()));
        assertFalse(eastEnd.intersects(builder));
        assertTrue(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(
                bystander.contract(0.001D), eastEnd.contract(0.001D), builder),
                "the same strict separation certificate must also hold in live MOVE");
        assertTrue(CrossedPillarVacancyChain.hasSafeBuilderSweep(bystander, eastEnd, builder),
                "a physically safe exit must not be lost while rejecting wrong-way moves");
    }

    @Test
    void planTimeBuilderSweepRejectsNewSweptContactsAndPreservesParallelRoutes() {
        Box bystander = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        Box future = bystander.offset(1D, 0D, 0D);
        Box builderInCorridor = new Box(0.9D, 64D, 0.2D, 1.1D, 65.8D, 0.8D);
        assertFalse(bystander.intersects(builderInCorridor));
        assertFalse(future.intersects(builderInCorridor));
        assertTrue(bystander.union(future).intersects(builderInCorridor));
        assertFalse(CrossedPillarVacancyChain.hasSafeBuilderSweep(
                bystander, future, builderInCorridor),
                "a new swept collision cannot be legalized by a vacant endpoint");

        Box builderBesideCorridor = builderInCorridor.offset(0D, 0D, 2D);
        assertTrue(CrossedPillarVacancyChain.hasSafeBuilderSweep(
                bystander, future, builderBesideCorridor),
                "parallel cardinal movement must remain possible without new world probes");
        assertFalse(CrossedPillarVacancyChain.hasSafeBuilderSweep(null, future, builderBesideCorridor));

        // Preserve the same strict wrong-way rule on the north/south axis.
        Box north = new Box(0.2D, 64D, 0.45D, 0.8D, 65.8D, 1.05D);
        Box builder = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        assertFalse(CrossedPillarVacancyChain.hasSafeBuilderSweep(
                north, north.offset(0D, 0D, -1D), builder));
        assertTrue(CrossedPillarVacancyChain.hasSafeBuilderSweep(
                north, north.offset(0D, 0D, 1D), builder));
    }

    @Test
    void sweptCorridorFindsRealIntermediateBodyMissedByEndpointOnlyPlanning() {
        Box from = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        Box to = from.offset(1D, 0D, 0D);
        Box middleCrew = new Box(0.9D, 64D, 0.2D, 1.1D, 65.8D, 0.8D);
        assertFalse(from.intersects(middleCrew));
        assertFalse(to.intersects(middleCrew), "the old endpoint-only query incorrectly sees no blocker");
        assertTrue(from.union(to).intersects(middleCrew));
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                from, to, middleCrew, null),
                "the new bounded planner must find and physically drain a body in the corridor");
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                from, to, middleCrew, middleCrew.offset(0.2D, 0D, 0D)),
                "a scheduled earlier stage cannot be assumed clear while its projected body still intersects");
        assertTrue(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                from, to, middleCrew, middleCrew.offset(0D, 0D, 2D)),
                "a real cardinal evacuation to outside the swept corridor makes the later route feasible");
    }

    @Test
    void separationOfExistingOverlapIsAllowedButNewContactAndWrongDirectionAreNot() {
        Box builder = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D);
        Box bystander = new Box(0.45D, 64D, 0.2D, 1.05D, 65.8D, 0.8D);
        assertTrue(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                bystander.contract(0.001D), bystander.offset(1D, 0D, 0D).contract(0.001D),
                builder, null),
                "preexisting overlaps that strictly separate need no additional vacancy stage");
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                bystander.contract(0.001D), bystander.offset(-1D, 0D, 0D).contract(0.001D),
                builder, null),
                "moving through the original overlapping body must fail closed");
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                bystander.contract(0.001D), bystander.offset(0D, 1D, 0D).contract(0.001D),
                builder, null),
                "an unapproved vertical displacement cannot claim a separating cardinal vacancy");
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(null,
                bystander, builder, null), "missing physical bodies never authorize progress");
    }

    @Test
    void multipleRealClaimBlockersCanReserveDistinctPhysicalStagesWithoutFabricatingVacancy() {
        BlockPos base = new BlockPos(0, 64, 0);
        Box left = new Box(0.05D, 64D, 0.2D, 0.65D, 65.8D, 0.8D);
        Box right = new Box(0.55D, 64D, 0.2D, 1.15D, 65.8D, 0.8D);
        Box leftEnd = left.offset(-1.0D, 0D, 0D);
        Box rightEnd = right.offset(1.0D, 0D, 0D);
        var first = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 1L), base, base.west(), leftEnd);
        var second = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 2L), base, base.east(), rightEnd);
        assertTrue(left.intersects(new Box(base)) && right.intersects(new Box(base)),
                "both original blockers occupy the same real placement cube");
        assertTrue(CrossedPillarVacancyChain.priorProjectedStagesClear(
                right.contract(0.001D), rightEnd.contract(0.001D), List.of(first)),
                "the next genuine blocker may be scheduled after an independently supported first exit");
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(base, first.source(), first.destination()));
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(base, second.source(), second.destination()));
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                left, base, true, first.source(), first.destination(), base),
                "no stage is complete merely because a future AABB was reserved");
        assertTrue(CrossedPillarVacancyChain.physicallyVacatedStep(
                leftEnd, base.west(), true, first.source(), first.destination(), base));
        assertTrue(CrossedPillarVacancyChain.physicallyVacatedStep(
                rightEnd, base.east(), true, second.source(), second.destination(), base));
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                rightEnd, base.east(), false, second.source(), second.destination(), base));
    }

    @Test
    void plannedFirstStageCannotMoveIntoLaterStagesSweptBodyEvenFromOutsideIt() {
        BlockPos source = new BlockPos(0, 64, 1);
        Box secondBody = new Box(0.2D, 64D, 1.2D, 0.8D, 65.8D, 1.8D);
        Box secondEnd = secondBody.offset(1D, 0D, 0D);
        // First mover's current body is entirely outside the second one's
        // corridor, but its RESERVED future body would enter the corridor.
        Box outerCurrent = new Box(1.2D, 64D, 2.2D, 1.8D, 65.8D, 2.8D);
        Box futureInside = outerCurrent.offset(0D, 0D, -1D);
        assertFalse(secondBody.union(secondEnd).intersects(outerCurrent));
        assertTrue(secondBody.union(secondEnd).intersects(futureInside));
        var badStage = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 3L), source.east().south(), source.east(), futureInside);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(
                source, badStage.source(), badStage.destination()));
        assertFalse(CrossedPillarVacancyChain.priorProjectedStagesClear(
                secondBody.contract(0.001D), secondEnd.contract(0.001D), List.of(badStage)),
                "a future intersecting AABB cannot be hidden by a presently empty corridor");
        var goodStage = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 3L), source.east().south(), source.east().south(2),
                outerCurrent.offset(0D, 0D, 1D));
        assertTrue(CrossedPillarVacancyChain.priorProjectedStagesClear(
                secondBody.contract(0.001D), secondEnd.contract(0.001D), List.of(goodStage)));
        assertFalse(CrossedPillarVacancyChain.priorProjectedStagesClear(null,
                secondEnd, List.of(goodStage)));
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
