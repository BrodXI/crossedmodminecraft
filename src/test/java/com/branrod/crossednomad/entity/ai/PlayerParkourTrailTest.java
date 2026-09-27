package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class PlayerParkourTrailTest {
	@Test
	void recordsLaunchToLandingAfterRealAirborneMovement() {
		PlayerParkourTrail trail = new PlayerParkourTrail();
		UUID player = UUID.randomUUID();

		trail.observe(player, new BlockPos(0, 4, 0), new Vec3d(0.5D, 4.0D, 0.5D), true, 10L);
		trail.observe(player, new BlockPos(1, 4, 0), new Vec3d(1.4D, 4.42D, 0.5D), false, 11L);
		PlayerParkourTrail.Link recorded = trail.observe(
				player, new BlockPos(2, 4, 0), new Vec3d(2.5D, 4.0D, 0.5D), true, 14L);

		assertEquals(1, trail.links(14L).size());
		assertEquals(trail.links(14L).getFirst(), recorded);
		PlayerParkourTrail.Link link = trail.links(14L).getFirst();
		assertEquals(new BlockPos(0, 4, 0), link.launch());
		assertEquals(new BlockPos(2, 4, 0), link.landing());
		assertEquals(10L, link.launchTick());
		assertEquals(14L, link.landingTick());
	}

	@Test
	void groundedWalkingDoesNotManufactureParkourLinks() {
		PlayerParkourTrail trail = new PlayerParkourTrail();
		UUID player = UUID.randomUUID();

		trail.observe(player, new BlockPos(0, 4, 0), new Vec3d(0.5D, 4.0D, 0.5D), true, 20L);
		trail.observe(player, new BlockPos(1, 4, 0), new Vec3d(1.5D, 4.0D, 0.5D), true, 21L);
		trail.observe(player, new BlockPos(2, 4, 0), new Vec3d(2.5D, 4.0D, 0.5D), true, 22L);

		assertTrue(trail.links(22L).isEmpty());
	}

	@Test
	void changingPlayerIdentityRetiresOldTrail() {
		PlayerParkourTrail trail = new PlayerParkourTrail();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();

		trail.observe(first, new BlockPos(0, 4, 0), new Vec3d(0.5D, 4.0D, 0.5D), true, 30L);
		trail.observe(first, new BlockPos(1, 4, 0), new Vec3d(1.4D, 4.3D, 0.5D), false, 31L);
		trail.observe(first, new BlockPos(2, 4, 0), new Vec3d(2.5D, 4.0D, 0.5D), true, 34L);
		assertEquals(1, trail.links(34L).size());

		trail.observe(second, new BlockPos(8, 4, 0), new Vec3d(8.5D, 4.0D, 0.5D), true, 35L);
		assertTrue(trail.links(35L).isEmpty());
	}

	@Test
	void staleLinksExpireQuickly() {
		PlayerParkourTrail trail = new PlayerParkourTrail();
		UUID player = UUID.randomUUID();

		trail.observe(player, new BlockPos(0, 4, 0), new Vec3d(0.5D, 4.0D, 0.5D), true, 40L);
		trail.observe(player, new BlockPos(1, 4, 0), new Vec3d(1.4D, 4.3D, 0.5D), false, 41L);
		trail.observe(player, new BlockPos(2, 4, 0), new Vec3d(2.5D, 4.0D, 0.5D), true, 44L);

		assertEquals(1, trail.links(44L).size());
		assertTrue(trail.links(44L + PlayerParkourTrail.LINK_TTL_TICKS + 1L).isEmpty());
	}
}
