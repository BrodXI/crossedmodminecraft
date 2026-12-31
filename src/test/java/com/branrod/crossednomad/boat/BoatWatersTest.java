package com.branrod.crossednomad.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

class BoatWatersTest {
	private static final Vec3d FROM = new Vec3d(5.5D, 62.0D, 5.5D);
	private static final Vec3d TO = new Vec3d(65.5D, 62.0D, 5.5D);

	@Test
	void openWaterIsOneStretch() {
		assertEquals(List.of(TO), new BoatWaters((x, z) -> true).route(FROM, TO));
	}

	@Test
	void anIslandIsGoneRoundWithRoomForTheBoat() {
		BoatWaters waters = new BoatWaters((x, z) -> !(x >= 30 && x <= 40 && z >= -20 && z <= 12));
		assertFalse(waters.clear(FROM, TO));
		Vec3d at = FROM;
		for (Vec3d turn : waters.route(FROM, TO)) {
			assertTrue(waters.clear(at, turn), at + " to " + turn);
			at = turn;
		}
		assertTrue(at.isInRange(TO, 1.5D), "ended at " + at);
	}

	@Test
	void aClosedLakeEndsAtItsNearestShore() {
		BoatWaters waters = new BoatWaters((x, z) -> x >= 0 && x < 40 && z >= 0 && z < 20);
		List<Vec3d> way = waters.route(FROM, TO);
		assertEquals(38.5D, way.get(way.size() - 1).x);
		assertTrue(new BoatWaters((x, z) -> false).route(FROM, TO).isEmpty());
	}

	/** The game's own numbers: the spin fades by a tenth each tick, a stroke adds one degree. */
	@Test
	void theBowComesRoundAndStaysThere() {
		float spin = 0.0F, off = 170.0F;
		for (int tick = 0; tick < 80; tick++) {
			Strokes strokes = Strokes.toward(off, spin, true);
			assertFalse(strokes.left() && strokes.right());
			spin = spin * 0.9F + (strokes.right() ? 1.0F : 0.0F) - (strokes.left() ? 1.0F : 0.0F);
			off -= spin;
			if (tick > 50) { assertTrue(Math.abs(off) < 12.0F, "swings at " + tick + ": " + off); }
		}
	}
}
