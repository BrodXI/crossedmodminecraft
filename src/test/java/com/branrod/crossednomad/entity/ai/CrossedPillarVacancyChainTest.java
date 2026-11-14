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
    void pillarObstructionWaitCoversFullFourStepLeaseAndBuilderTakeoffMargin() {
        long obstructionStartedAt = 1_004L;
        long leaseExpiresAt = obstructionStartedAt + CrossedPillarVacancyChain.LEASE_TICKS;
        long obstructionDeadline = obstructionStartedAt
                + CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS;

        assertEquals(84L, CrossedPillarVacancyChain.LEASE_TICKS);
        assertEquals(90L, CrossedPillarVacancyChain.PILLAR_OBSTRUCTION_WAIT_TICKS);
        assertTrue(obstructionDeadline >= leaseExpiresAt + 6L,
                "the builder must retain its fixed exact claim for the full four-step lease plus takeoff margin");
    }

    @Test
    void physicalProgressRenewsVacancyLeaseButNeverPastHardFourStageCap() {
        long createdAt = 1_000L;
        long maximumExpiry = createdAt + CrossedPillarVacancyChain.MAX_TOTAL_LEASE_TICKS;

        assertEquals(createdAt + CrossedPillarVacancyChain.LEASE_TICKS,
                CrossedPillarVacancyChain.nextExpiryAfterProgress(createdAt, maximumExpiry));
        assertEquals(1_160L,
                CrossedPillarVacancyChain.nextExpiryAfterProgress(1_076L, maximumExpiry));
        assertEquals(maximumExpiry,
                CrossedPillarVacancyChain.nextExpiryAfterProgress(maximumExpiry - 1L, maximumExpiry));
    }

    @Test
    void partialRealSidestepMayFreeSourceWithoutReachingArbitraryCenter() {
        BlockPos base = new BlockPos(0, 65, 1);
        BlockPos source = new BlockPos(0, 65, 0), target = source.east();
        Vec3d physicallyClear = new Vec3d(1.35D, 65.0D, 0.53D);
        Box body = new Box(1.05D, 65.0D, 0.23D, 1.65D, 66.8D, 0.83D);
        assertTrue(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body, physicallyClear, true, source, target, base),
                "real full body outside source and claimed base makes a usable physical vacancy");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body.offset(-0.12D, 0.0D, 0.0D), physicallyClear.add(-0.12D, 0.0D, 0.0D),
                true, source, target, base), "an AABB still touching old source cannot complete a chain stage");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body, physicallyClear, false, source, target, base), "airborne is not supported clearance");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body.offset(3.0D, 0.0D, 0.0D), physicallyClear.add(3.0D, 0.0D, 0.0D),
                true, source, target, base), "a distant movement is not this committed one-step vacancy");
    }

    @Test
    void cannotAdvanceWhileRealBodyStillOverlapsClaimedPillar() {
        BlockPos base = new BlockPos(0, 65, 0);
        BlockPos source = new BlockPos(0, 65, -1);
        BlockPos destination = new BlockPos(-1, 65, -1);
        Vec3d partialSidestep = new Vec3d(-0.2D, 65.0D, 0.3D);
        Box body = new Box(-0.5D, 65.0D, 0.0D, 0.1D, 66.8D, 0.6D);

        assertFalse(body.intersects(new Box(source)), "the previous source cube is physically clear");
        assertTrue(body.intersects(new Box(base)), "the lower body still overlaps the claimed placement cube");
        assertTrue(partialSidestep.squaredDistanceTo(Vec3d.ofBottomCenter(destination)) <= 0.81D,
                "the partial sidestep is within the old destination tolerance");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body, partialSidestep, true, source, destination, base),
                "source clearance alone cannot complete a stage while the builder's base remains occupied");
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
