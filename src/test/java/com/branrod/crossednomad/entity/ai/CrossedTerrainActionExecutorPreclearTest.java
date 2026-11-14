package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedTerrainActionExecutorPreclearTest {
    @Test
    void onlyGroundedNamedWithLivePreObstructionCenteringMayCheckRealClaimCell() {
        assertTrue(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                true, true, 0L, 40L, 0), "one bounded occupancy query can start real early clearance");
        assertFalse(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                true, true, 0L, 41L, 0), "no repeated world query every tick per actor");
        assertFalse(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                false, true, 0L, 40L, 0), "non-Named builders cannot summon crew yield");
        assertFalse(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                true, false, 0L, 40L, 0), "already airborne must use committed-jump safety");
        assertFalse(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                true, true, 82L, 40L, 0), "once physically obstructed use original deadline logic");
        assertTrue(CrossedTerrainActionExecutor.shouldCheckPrecenteringPillarBody(
                true, true, 0L, 43L, 2), "distribute bounded world checks across actor IDs");
    }
}
