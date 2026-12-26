package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

/** The player stands at the centre cell; the pursuer starts twenty cells (forty blocks) west of them. */
final class CrossedShoreRouteTest {
	private static final int GROUND = 64;
	private static final int SIZE = CrossedShoreRoute.SIZE;
	private static final int MID = CrossedShoreRoute.RADIUS;
	private static final Vec3d PLAYER = at(MID);
	private final int[] surface = new int[SIZE * SIZE];
	private final boolean[] wet = new boolean[SIZE * SIZE];

	CrossedShoreRouteTest() {
		Arrays.fill(this.surface, GROUND);
	}

	@Test
	void walksRoundWhenThatIsQuicker() {
		lake(MID - 15, MID - 3, MID - 8, SIZE);
		CrossedShoreRoute.Waypoint waypoint = solve().from(at(MID - 20));
		assertFalse(waypoint.crossesWater());
		assertTrue(waypoint.pos().getZ() < MID * CrossedShoreRoute.CELL, "heads for the dry end of the lake");
	}

	@Test
	void swimsWhenThereIsNoWayRound() {
		lake(MID - 15, MID - 3, 0, SIZE);
		CrossedShoreRoute.Waypoint waypoint = solve().from(at(MID - 20));
		assertTrue(waypoint.crossesWater());
		assertTrue(waypoint.pos().getX() > (MID - 20) * CrossedShoreRoute.CELL);
	}

	@Test
	void swimsAShortStretchRatherThanRunFar() {
		lake(MID - 5, MID - 4, 2, SIZE);
		assertTrue(solve().from(at(MID - 20)).crossesWater());
	}

	/** Mid-lake the remaining time only ever falls along the route, so a swimmer never turns back. */
	@Test
	void aSwimmerNeverTurnsBack() {
		lake(MID - 15, MID - 3, 0, SIZE);
		CrossedShoreRoute.Survey survey = solve();
		float previous = Float.POSITIVE_INFINITY;
		Vec3d position = at(MID - 20);
		for (int leg = 0; leg < 3; leg++) {
			CrossedShoreRoute.Waypoint waypoint = survey.from(position);
			assertTrue(waypoint.ticks() < previous);
			previous = waypoint.ticks();
			position = Vec3d.ofBottomCenter(waypoint.pos());
		}
	}

	@Test
	void saysNothingWhenCliffsCutThePlayerOff() {
		for (int x = MID - 6; x <= MID + 6; x++) {
			for (int z = MID - 6; z <= MID + 6; z++) {
				if (Math.max(Math.abs(x - MID), Math.abs(z - MID)) > 3) { this.surface[x * SIZE + z] = GROUND + 9; }
			}
		}
		assertNull(solve().from(at(MID - 20)));
	}

	@Test
	void saysNothingForAPursuerOrPlayerFarFromTheSurface() {
		assertNotNull(solve().from(at(MID - 20)));
		assertNull(solve().from(at(MID - 20).subtract(0.0D, 20.0D, 0.0D)));
		CrossedShoreRoute.Survey buried = CrossedShoreRoute.solve(this.surface, this.wet, 0, 0,
				PLAYER.subtract(0.0D, 20.0D, 0.0D), 0L);
		assertNull(buried.from(at(MID - 20)));
		assertEquals(GROUND, solve().from(at(MID - 20)).pos().getY());
	}

	private CrossedShoreRoute.Survey solve() {
		return CrossedShoreRoute.solve(this.surface, this.wet, 0, 0, PLAYER, 0L);
	}

	private void lake(int fromX, int toX, int fromZ, int toZ) {
		for (int x = fromX; x <= toX; x++) {
			for (int z = fromZ; z < toZ; z++) { this.wet[x * SIZE + z] = true; }
		}
	}

	private static Vec3d at(int cellX) {
		return new Vec3d(cellX * CrossedShoreRoute.CELL + 1.0D, GROUND, MID * CrossedShoreRoute.CELL + 1.0D);
	}
}
