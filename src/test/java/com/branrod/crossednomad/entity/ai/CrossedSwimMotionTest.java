package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

final class CrossedSwimMotionTest {
	private static final double PACE = 0.18D;

	@Test
	void neverExceedsItsPace() {
		for (double y = -12.0D; y <= 12.0D; y += 0.5D) {
			assertTrue(CrossedSwimMotion.toward(new Vec3d(9.0D, y, -4.0D), PACE).length() <= PACE + 1.0E-9D);
		}
	}

	/** Putting depth first pinned a swimmer under the roof of a passage until it drowned. */
	@Test
	void keepsMovingForwardWhileClimbing() {
		Vec3d velocity = CrossedSwimMotion.toward(new Vec3d(8.0D, 4.0D, 0.0D), PACE);
		assertTrue(velocity.x > PACE * 0.8D);
		assertTrue(velocity.y > PACE * 0.3D);
	}

	/** Once out of the water only gravity acts: over the bank, but not a hop. */
	@Test
	void leavesTheWaterNoHigherThanTheBankIs() {
		for (double bank = 0.0D; bank <= 0.55D; bank += 0.05D) {
			double y = 0.0D;
			double top = 0.0D;
			for (double speed = CrossedSwimMotion.leaveWater(bank); speed > 0.0D; speed = (speed - 0.08D) * 0.98D) {
				y += speed;
				top = Math.max(top, y);
			}
			assertTrue(top > bank + 0.05D && top < bank + 0.25D, "bank " + bank + " rise " + top);
		}
		assertEquals(0.3D, CrossedSwimMotion.leaveWater(1.0D), 1.0E-9D);
	}

	@Test
	void settlesAtItsDepthWithoutBobbing() {
		double y = -1.0D;
		Vec3d velocity = Vec3d.ZERO;
		int crossings = 0;
		for (int tick = 0; tick < 200; tick++) {
			velocity = CrossedSwimMotion.accelerate(velocity, CrossedSwimMotion.toward(new Vec3d(10.0D, -y, 0.0D), PACE));
			double next = y + velocity.y;
			if (y < -0.02D && next > 0.02D || y > 0.02D && next < -0.02D) { crossings++; }
			y = next;
		}
		assertEquals(0.0D, y, 0.01D);
		assertTrue(crossings <= 1);
	}

	@Test
	void turningTakesTimeAndARunCarriesIntoTheWater() {
		Vec3d running = new Vec3d(0.26D, 0.0D, 0.0D);
		assertTrue(CrossedSwimMotion.accelerate(running, new Vec3d(PACE, 0.0D, 0.0D)).x > 0.24D);
		Vec3d turned = CrossedSwimMotion.accelerate(new Vec3d(PACE, 0.0D, 0.0D), new Vec3d(-PACE, 0.0D, 0.0D));
		assertTrue(turned.x > 0.1D);
	}

	@Test
	void leadsAMovingQuarryButNotForever() {
		Vec3d led = CrossedSwimMotion.intercept(Vec3d.ZERO, new Vec3d(2.0D, 0.0D, 0.0D), new Vec3d(0.0D, 0.0D, 0.1D), 0.2D);
		assertEquals(1.0D, led.z, 1.0E-6D);
		Vec3d far = CrossedSwimMotion.intercept(Vec3d.ZERO, new Vec3d(30.0D, 0.0D, 0.0D), new Vec3d(0.0D, 0.0D, 0.1D), 0.2D);
		assertEquals(2.0D, far.z, 1.0E-6D);
	}

	@Test
	void keepsArmsLengthBesideTheQuarry() {
		Vec3d tooClose = CrossedSwimMotion.hold(new Vec3d(0.3D, 0.0D, 0.0D), Vec3d.ZERO, PACE);
		assertTrue(tooClose.x < 0.0D);
		Vec3d following = CrossedSwimMotion.hold(new Vec3d(CrossedSwimMotion.CONTACT_GAP, 0.0D, 0.0D), new Vec3d(0.1D, 0.0D, 0.0D), PACE);
		assertEquals(0.1D, following.x, 1.0E-6D);
	}
}
