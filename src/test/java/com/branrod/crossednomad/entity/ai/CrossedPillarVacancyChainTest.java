package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedPillarVacancyChainTest {
    @Test
    void partialRealSidestepMayFreeSourceWithoutReachingArbitraryCenter() {
        BlockPos source = new BlockPos(0, 65, 0), target = source.east();
        Vec3d physicallyClear = new Vec3d(1.35D, 65.0D, 0.53D);
        Box body = new Box(1.05D, 65.0D, 0.23D, 1.65D, 66.8D, 0.83D);
        assertTrue(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body, physicallyClear, true, source, target),
                "real full body entirely outside old cube makes a usable physical vacancy");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body.offset(-0.12D, 0.0D, 0.0D), physicallyClear.add(-0.12D, 0.0D, 0.0D),
                true, source, target), "an AABB still touching old source cannot complete a chain stage");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body, physicallyClear, false, source, target), "airborne is not supported clearance");
        assertFalse(CrossedPillarVacancyChain.hasPhysicallyVacatedStep(
                body.offset(3.0D, 0.0D, 0.0D), physicallyClear.add(3.0D, 0.0D, 0.0D),
                true, source, target), "a distant movement is not this committed one-step vacancy");
    }

    @Test
    void physicalReservationsProtectNearbyBodyFootprintsButNotDistantIndependentClaims() {
        BlockPos base = new BlockPos(-18_000_000, -58, 17_000_000);
        assertTrue(CrossedPillarVacancyChain.reservedBodyCellsOverlap(base, base.north()));
        assertTrue(CrossedPillarVacancyChain.reservedBodyCellsOverlap(base, base.east().north()),
                "diagonally adjacent reserved bodies still require collision separation");
        assertFalse(CrossedPillarVacancyChain.reservedBodyCellsOverlap(base, base.east(8)),
                "distant same-target real pillars should not globally serialize");
        assertFalse(CrossedPillarVacancyChain.reservedBodyCellsOverlap(base, base.up(3)),
                "a supported upper deck does not collide with the lower two-block body corridor");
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
