package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.Vec3d;

class CrossedFireLaneTest {
	private static final double SPEED = 1.75D;
	private static final double STRAY = 0.0172275D * 13.0D;
	private static final Vec3d LAUNCH = new Vec3d(0.0D, 1.64D, 0.0D);

	/** At somebody that far off along z, as {@link CrossedFireLane#aim} does it. */
	private static Vec3d aim(double away) { return new Vec3d(0.0D, 0.6D - LAUNCH.y + away * 0.2D, away); }

	private static double chance(double away, double x, double z) {
		return CrossedFireLane.hitChance(LAUNCH, aim(away), SPEED, STRAY, new Vec3d(x, 0.0D, z), 0.6D, 1.95D);
	}

	@Test
	void whoeverIsInFrontIsLikelyHit() { assertTrue(chance(8.0D, 0.0D, 4.0D) > 0.6D); }

	@Test
	void whoeverIsBesideOrBehindTheShooterIsNot() {
		assertEquals(0.0D, chance(8.0D, 0.7D, 0.0D));
		assertEquals(0.0D, chance(8.0D, 0.0D, -2.0D));
		assertEquals(0.0D, chance(8.0D, 4.0D, 5.0D));
	}

	@Test
	void theFartherToTheSideTheLessLikely() {
		double last = 1.0D;
		for (double x = 0.0D; x < 4.0D; x += 0.25D) {
			double next = chance(12.0D, x, 9.0D);
			assertTrue(next <= last, "at " + x);
			assertEquals(next, chance(12.0D, -x, 9.0D), 1.0E-9D);
			last = next;
		}
	}

	/** Against arrows flown tick by tick the way vanilla does it. */
	@Test
	void agreesWithArrowsFlownOneByOne() {
		Random random = new Random(5L);
		for (double[] at : new double[][] {{0.0D, 4.0D}, {1.0D, 6.0D}, {0.0D, 9.0D}, {1.5D, 11.0D}, {2.0D, 14.0D}}) {
			int hits = 0;
			int all = 20_000;
			for (int i = 0; i < all; i++) { hits += flies(random, aim(12.0D), at[0], at[1]) ? 1 : 0; }
			assertEquals(hits / (double) all, chance(12.0D, at[0], at[1]), 0.12D, "at " + at[0] + ", " + at[1]);
		}
	}

	private static boolean flies(Random random, Vec3d aim, double x, double z) {
		Vec3d way = aim.normalize();
		double vx = (way.x + STRAY * (random.nextDouble() - random.nextDouble())) * SPEED;
		double vy = (way.y + STRAY * (random.nextDouble() - random.nextDouble())) * SPEED;
		double vz = (way.z + STRAY * (random.nextDouble() - random.nextDouble())) * SPEED;
		double px = LAUNCH.x;
		double py = LAUNCH.y;
		double pz = LAUNCH.z;
		for (int tick = 0; tick < 20; tick++) {
			for (int part = 0; part < 20; part++) {
				px += vx / 20.0D;
				py += vy / 20.0D;
				pz += vz / 20.0D;
				if (Math.abs(px - x) <= 0.6D && Math.abs(pz - z) <= 0.6D && py >= -0.3D && py <= 2.25D) { return true; }
			}
			vx *= 0.99D;
			vy = vy * 0.99D - 0.05D;
			vz *= 0.99D;
		}
		return false;
	}
}
