package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedPillarVacancyChainTest {
    @Test
    void noSafeSearchesOnlyTrackTheExactObstructionAndNeverShortenThePillarWait() {
        BlockPos base = new BlockPos(12, -58, 34);
        UUID blocker = new UUID(0L, 101L);
        UUID replacementBlocker = new UUID(0L, 102L);

        var first = CrossedPillarVacancyChain.observeNoSafeSearch(
                null, base, 7L, Set.of(blocker), 100L);
        assertEquals(1, first.searches());

        var second = CrossedPillarVacancyChain.observeNoSafeSearch(
                first, base, 7L, Set.of(blocker), 110L);
        assertEquals(2, second.searches());

        var third = CrossedPillarVacancyChain.observeNoSafeSearch(
                second, base, 7L, Set.of(blocker), 120L);
        assertEquals(3, third.searches());
        assertEquals(100L, third.firstAt());
        assertEquals(120L, third.lastAt());
        assertEquals(90L, CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS,
                "three no-safe searches are diagnostic and cannot shorten the fixed wait");

        var changedBlocker = CrossedPillarVacancyChain.observeNoSafeSearch(
                third, base, 7L, Set.of(replacementBlocker), 130L);
        assertEquals(1, changedBlocker.searches(), "a different real blocker starts a new witness");

        var changedClaim = CrossedPillarVacancyChain.observeNoSafeSearch(
                third, base, 8L, Set.of(blocker), 130L);
        assertEquals(1, changedClaim.searches(), "a replacement live claim starts a new witness");

        var changedBase = CrossedPillarVacancyChain.observeNoSafeSearch(
                third, base.east(), 7L, Set.of(blocker), 130L);
        assertEquals(1, changedBase.searches(), "a different pillar cube starts a new witness");

        var staleGap = CrossedPillarVacancyChain.observeNoSafeSearch(
                third, base, 7L, Set.of(blocker), 150L);
        assertEquals(1, staleGap.searches(), "a gap beyond two retry intervals breaks consecutiveness");
    }

    @Test
    void expiredPillarObstructionLearnsOnlyAfterTheFixedDeadlineForTheCurrentObjective() {
        long startedAt = 500L;
        long deadline = startedAt + CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS;
        assertFalse(CrossedTerrainActionExecutor.shouldRetireExpiredPillarObstruction(
                deadline - 1L, deadline, true));
        assertFalse(CrossedTerrainActionExecutor.shouldRetireExpiredPillarObstruction(
                deadline, deadline, true), "the full 90-tick window is inclusive");
        assertFalse(CrossedTerrainActionExecutor.shouldRetireExpiredPillarObstruction(
                deadline + 1L, deadline, false), "a changed objective is not poisoned");
        assertTrue(CrossedTerrainActionExecutor.shouldRetireExpiredPillarObstruction(
                deadline + 1L, deadline, true));
        assertTrue(CrossedTerrainActionExecutor.shouldAllowExpiredPillarObstructionThroughValidity(
                true, true, deadline + 1L, deadline, true),
                "only a current CENTERING PILLAR_UP may pass generic expiry for retirement");
        assertFalse(CrossedTerrainActionExecutor.shouldAllowExpiredPillarObstructionThroughValidity(
                false, true, deadline + 1L, deadline, true), "other actions keep generic expiry");
        assertFalse(CrossedTerrainActionExecutor.shouldAllowExpiredPillarObstructionThroughValidity(
                true, false, deadline + 1L, deadline, true), "other pillar phases keep generic expiry");
        assertFalse(CrossedTerrainActionExecutor.shouldAllowExpiredPillarObstructionThroughValidity(
                true, true, deadline + 1L, deadline, false), "changed objectives keep generic expiry");
        assertTrue(CrossedTerrainActionExecutor.ActionInvalidation.NO_PROGRESS.learnsAction(),
                "retiring the exact blocked action must prevent immediate same-action renewal");
    }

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
    void newlyDiscoveredDependencyMustAlsoClearTheParentsEntireSweptBody() {
        BlockPos claim = new BlockPos(0, 64, 0);
        Box parentFrom = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D).contract(0.001D);
        Box parentTo = parentFrom.offset(1D, 0D, 0D);
        Box earlierAtStart = new Box(1.1D, 64D, 1.2D, 1.7D, 65.8D, 1.8D);
        Box earlierPlannedAtEnd = earlierAtStart.offset(0D, 0D, -1D);
        var previouslyUnknown = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 51L), claim.east().south(), claim.east(), earlierPlannedAtEnd);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(
                claim, previouslyUnknown.source(), previouslyUnknown.destination()));
        assertFalse(parentFrom.union(parentTo).intersects(earlierAtStart),
                "the dependent actor is outside the original parent's scan");
        assertTrue(CrossedPillarVacancyChain.priorProjectedStagesClear(parentFrom, parentTo, List.of()),
                "the planner originally sees an apparently safe parent sweep");
        assertFalse(CrossedPillarVacancyChain.priorProjectedStagesClear(
                parentFrom, parentTo, List.of(previouslyUnknown)),
                "a recursively added predecessor must not be allowed to MOVE into that same corridor");
        var physicallyClear = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 52L), claim.east().south(), claim.east().south(2),
                earlierAtStart.offset(0D, 0D, 1D));
        assertTrue(CrossedPillarVacancyChain.priorProjectedStagesClear(
                parentFrom, parentTo, List.of(physicallyClear)),
                "a certified cardinal exit to a physically disjoint body must remain eligible");
    }

    @Test
    void genuineSeparatingBodyOverlapDoesNotDeadlockAProjectedEarlierStage() {
        Box moving = new Box(0.2D, 64D, 0.2D, 0.8D, 65.8D, 0.8D).contract(0.001D);
        Box parentEast = moving.offset(1D, 0D, 0D);
        Box alreadyProjected = new Box(0.0D, 64D, 0.2D, 0.6D, 65.8D, 0.8D);
        var stage = new CrossedPillarVacancyChain.Step(
                new UUID(0L, 54L), new BlockPos(-1, 64, 1), new BlockPos(-1, 64, 0), alreadyProjected);
        assertTrue(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(
                moving, parentEast, alreadyProjected));
        assertTrue(CrossedPillarVacancyChain.priorProjectedStagesClear(
                moving, parentEast, List.of(stage)),
                "a physical body may move strictly away from an existing overlap");
        assertFalse(CrossedPillarVacancyChain.priorProjectedStagesClear(
                moving, moving.offset(-1D, 0D, 0D), List.of(stage)),
                "same two bodies cannot be made collision-safe by reversing toward the overlap");
    }

    @Test
    void persistentPhysicalMoveDenialRetiresOnlyTheSameConsecutiveRealStage() {
        assertTrue(CrossedPillarVacancyChain.isNewDeniedStage(-1, Long.MIN_VALUE, 0, 100L));
        assertFalse(CrossedPillarVacancyChain.isNewDeniedStage(0, 100L, 0, 101L));
        assertTrue(CrossedPillarVacancyChain.isNewDeniedStage(0, 100L, 1, 101L),
                "a new stage does not inherit the old physical denial");
        assertTrue(CrossedPillarVacancyChain.isNewDeniedStage(0, 100L, 0, 102L),
                "a missed or permitted tick breaks a consecutive denial sequence");
        assertTrue(CrossedPillarVacancyChain.isNewDeniedStage(0, 101L, 0, 100L),
                "clock rollback must not accumulate rejected ticks");
        for (long tick = 100; tick < 106; tick++) {
            assertFalse(CrossedPillarVacancyChain.shouldRetirePhysicalDenial(100L, tick));
        }
        assertTrue(CrossedPillarVacancyChain.shouldRetirePhysicalDenial(100L, 106L),
                "continuously refused real MOVE should yield the plan for bounded replanning");
        assertFalse(CrossedPillarVacancyChain.shouldRetirePhysicalDenial(Long.MIN_VALUE, 106L));
        assertFalse(CrossedPillarVacancyChain.shouldRetirePhysicalDenial(107L, 106L));
    }

    @Test
    void vacancyCapacityNeverExceedsFourRealActorsOrSharedTwentyEightVisits() {
        assertTrue(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(0, 0));
        assertTrue(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(3, 27));
        assertFalse(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(4, 0));
        assertFalse(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(0, 28));
        assertFalse(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(-1, 0));
        assertFalse(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(0, -1));
    }

    @Test
    void distantOriginalCrowdPillarsCanClearIndependentlyWithoutOverlappingBoundedBodies() {
        BlockPos west = new BlockPos(6, -58, 3);
        BlockPos east = new BlockPos(2, -58, 11);
        assertTrue(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(west, east),
                "the recorded original crowded fixture has two genuinely separate obstructed sites");
        assertTrue(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(
                new BlockPos(0, 64, 0), new BlockPos(0, 64, 11)));
        assertTrue(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(7, 5),
                "four actual movers and their live pillar builder fit the existing twelve-person ceiling");
        assertTrue(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(10, 2),
                "one remaining real mover and their builder may use the last two positions");
    }

    @Test
    void touchingClaimFrontiersWrongHeightsAndThirteenthBodyRemainDenied() {
        BlockPos origin = new BlockPos(0, 64, 0);
        assertFalse(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(
                origin, origin.east(10)), "the full radius and collision margin must not be cut short");
        assertFalse(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(
                origin, origin.east(4).south(6)),
                "diagonal separation must account for both local search radii");
        assertFalse(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(
                origin, origin.east(11).up()), "another elevation cannot justify a same-plane corridor proof");
        assertFalse(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(null, origin));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(8, 5));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(11, 2));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(0, 6),
                "one builder cannot recruit more than four original physical movers");
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(-1, 1));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(0, 0));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(11, 1),
                "a vacancy cannot omit its original real builder from the global count");
        assertTrue(CrossedPillarVacancyChain.spatiallyIndependentPillarClaims(
                new BlockPos(-18_000_000, -58, 17_000_000),
                new BlockPos(18_000_000, -58, -17_000_000)),
                "world-scale positions must use long subtraction without overflow");
    }

    @Test
    void disjointOriginalClaimBlockerCanPhysicallyMoveAlongsideSeparateThreeActorVacancyChain() {
        BlockPos base = new BlockPos(0, 64, 0);
        // Exact ordering observed on original strict20 at tick 1045: one
        // independent northern blocker and a three-person eastbound queue.
        var steps = List.of(
                plannedCardinal(61L, base.north(), base.north(2)),
                plannedCardinal(62L, base.east(2), base.east(3)),
                plannedCardinal(63L, base.east(), base.east(2)),
                plannedCardinal(64L, base, base.east()));
        assertEquals(0, CrossedPillarVacancyChain.physicalPredecessorMask(steps, 0));
        assertEquals(0, CrossedPillarVacancyChain.physicalPredecessorMask(steps, 1),
                "a proven disjoint second MOVE can start at the same real tick as the first");
        assertEquals(1 << 1, CrossedPillarVacancyChain.physicalPredecessorMask(steps, 2));
        assertEquals(1 << 2, CrossedPillarVacancyChain.physicalPredecessorMask(steps, 3));
        assertTrue(CrossedPillarVacancyChain.physicalPredecessorsCompleted(
                CrossedPillarVacancyChain.physicalPredecessorMask(steps, 1), 0));
        assertFalse(CrossedPillarVacancyChain.physicalPredecessorsCompleted(
                CrossedPillarVacancyChain.physicalPredecessorMask(steps, 2), 0),
                "the inner chain cannot move while the original outer body is still in its sweep");
        assertTrue(CrossedPillarVacancyChain.physicalPredecessorsCompleted(
                CrossedPillarVacancyChain.physicalPredecessorMask(steps, 2), 1 << 1),
                "only actual completed outer movement releases its dependent real stage");
        assertFalse(CrossedPillarVacancyChain.physicalPredecessorsCompleted(
                CrossedPillarVacancyChain.physicalPredecessorMask(steps, 3), 1 << 1));
        assertTrue(CrossedPillarVacancyChain.physicalPredecessorsCompleted(
                CrossedPillarVacancyChain.physicalPredecessorMask(steps, 3), (1 << 1) | (1 << 2)),
                "the separate northern actor may still be moving without blocking a disjoint corridor");
        assertEquals(4, steps.size(), "concurrent work never grows the original four-actor limit");
    }

    @Test
    void crossingFutureSweepsCannotRunConcurrentlyEvenWhenOriginalBodiesAreDisjoint() {
        BlockPos from = new BlockPos(0, 64, 0);
        var east = plannedCardinal(65L, from, from.east());
        var south = plannedCardinal(66L, from.east().north(), from.east());
        assertFalse(east.sourceBody().intersects(south.sourceBody()),
                "the original bodies alone do not detect the intersecting future paths");
        assertEquals(1, CrossedPillarVacancyChain.physicalPredecessorMask(List.of(east, south), 1),
                "full projected swept corridors, not endpoint occupancy, determine parallel safety");
        assertFalse(CrossedPillarVacancyChain.physicalPredecessorsCompleted(1, 0),
                "a crossing actor must wait for its predecessor's real physical clearance");
        assertFalse(CrossedPillarVacancyChain.physicalPredecessorsCompleted(-1, 0),
                "a missing geometric certificate cannot authorize any MOVE");
    }

    private static CrossedPillarVacancyChain.Step plannedCardinal(long id, BlockPos source,
            BlockPos destination) {
        Box realSource = new Box(source.getX() + 0.2D, source.getY(), source.getZ() + 0.2D,
                source.getX() + 0.8D, source.getY() + 1.8D, source.getZ() + 0.8D);
        Box realDestination = realSource.offset(destination.getX() - source.getX(),
                0D, destination.getZ() - source.getZ());
        return new CrossedPillarVacancyChain.Step(
                new UUID(0L, id), source, destination, realDestination, realSource);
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

    @Test
    void secondTierPillarMayRecruitOnlyGroundedSameFootHeightCardinalTorsoClearance() {
        BlockPos placement = new BlockPos(0, 65, 0);
        BlockPos lowerFeet = placement.down();
        BlockPos east = lowerFeet.east();
        assertTrue(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(placement, placement));
        assertTrue(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(placement, lowerFeet));
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, lowerFeet, east));
        assertTrue(CrossedPillarVacancyChain.isOnLivePlannedStep(lowerFeet, placement, lowerFeet, east));
        assertTrue(CrossedPillarVacancyChain.isOnLivePlannedStep(east, placement, lowerFeet, east));
        assertFalse(CrossedPillarVacancyChain.isOnLivePlannedStep(
                lowerFeet.south(), placement, lowerFeet, east), "a displaced actor cannot inherit the instruction");

        assertFalse(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(placement, placement.up()));
        assertFalse(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(placement, placement.down(2)));
        assertFalse(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(null, lowerFeet));
        assertFalse(CrossedPillarVacancyChain.isGroundedPillarVacancyLevel(placement, null));
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, placement.up(), placement.up().east()));
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, placement.down(2), placement.down(2).east()));
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, lowerFeet, placement.east()),
                "same X/Z with rising feet is never a horizontal vacancy");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, lowerFeet, lowerFeet.east().south()),
                "no diagonal MOVE even if it clears the placement cube");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(
                placement, lowerFeet.east(4), lowerFeet.east(5)), "the original four-step radius is unchanged");
    }

    @Test
    void lowerFeetTorsoIsRealClaimObstructionUntilGroundedBodyFullyEvacuates() {
        BlockPos placement = new BlockPos(0, 65, 0);
        BlockPos feet = placement.down();
        BlockPos east = feet.east();
        Box source = new Box(0.30D, 64.0D, 0.20D, 0.90D, 65.95D, 0.80D);
        Box end = source.offset(1D, 0D, 0D);
        assertTrue(source.intersects(new Box(placement)), "torso above the lower feet blocks the higher cube");
        assertFalse(end.intersects(new Box(placement).expand(0.02D)));
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                source, feet, true, feet, east, placement), "original block and torso are not completion");
        assertTrue(CrossedPillarVacancyChain.physicallyVacatedStep(
                end, east, true, feet, east, placement), "actual grounded, separate body can complete");
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                end, east, false, feet, east, placement), "falling actors never complete a stage");
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                end, feet, true, feet, east, placement), "a claimed endpoint never overrides real actor location");

        Box marginal = new Box(1.01D, 64D, 0.20D, 1.61D, 65.95D, 0.80D);
        assertFalse(marginal.intersects(new Box(placement)));
        assertFalse(marginal.intersects(new Box(feet)));
        assertFalse(CrossedPillarVacancyChain.physicallyVacatedStep(
                marginal, east, true, feet, east, placement), "the real claim clearance margin must also be free");
    }

    @Test
    void lowerFeetCardinalEvacuationNeverCutsThroughBuilderOrNewSweptBodies() {
        BlockPos placement = new BlockPos(0, 65, 0);
        BlockPos feet = placement.down();
        Box actor = new Box(0.30D, 64D, 0.20D, 0.90D, 65.95D, 0.80D);
        Box east = actor.offset(1D, 0D, 0D);
        Box west = actor.offset(-1D, 0D, 0D);
        Box builder = new Box(-0.10D, 64D, 0.20D, 0.50D, 65.95D, 0.80D);
        assertTrue(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, feet, feet.east()));
        assertTrue(CrossedPillarVacancyChain.hasSafeBuilderSweep(actor, east, builder),
                "an existing lower-feet overlap may separate monotonically");
        assertFalse(CrossedPillarVacancyChain.hasSafeBuilderSweep(actor, west, builder),
                "moving through the same builder is not evacuation");
        Box newlyTouchedBody = new Box(0.95D, 64D, 0.20D, 1.05D, 65.95D, 0.80D);
        assertFalse(actor.intersects(newlyTouchedBody));
        assertFalse(east.intersects(newlyTouchedBody));
        assertFalse(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                actor.contract(0.001D), east.contract(0.001D), newlyTouchedBody, null),
                "an empty endpoint cannot approve a new body collision in the corridor");
        assertTrue(CrossedPillarVacancyChain.sweptBodyClearAfterEarlierVacancy(
                actor.contract(0.001D), east.contract(0.001D), newlyTouchedBody,
                newlyTouchedBody.offset(0D, 0D, 2D)),
                "only a separately completed predecessor may clear the swept corridor");
        assertFalse(CrossedPillarVacancyChain.isBoundedCardinalStep(placement, feet, feet.east().up()));
        assertEquals(42L, CrossedPillarVacancyChain.LEASE_TICKS);
        assertTrue(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(3, 27));
        assertFalse(CrossedPillarVacancyChain.hasAvailableVacancyCapacity(4, 27));
        assertFalse(CrossedPillarVacancyChain.hasAggregateVacancyCapacity(8, 5));
    }
}
