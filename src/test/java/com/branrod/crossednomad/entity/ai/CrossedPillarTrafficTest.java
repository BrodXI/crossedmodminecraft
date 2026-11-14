package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;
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
