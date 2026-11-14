package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;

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
