package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;

final class CrossedPillarTrafficTest {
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
