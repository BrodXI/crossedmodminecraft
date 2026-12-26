package com.branrod.crossednomad.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Independent supplement: live shape changes and directional controls, never forced motion. */
public final class NamedCrewCanopyGeometryGameTests implements FabricGameTest {
	private static final Logger LOG = LoggerFactory.getLogger(NamedCrewCanopyGeometryGameTests.class);
	private static final BlockPos CENTER = new BlockPos(16, 7, 9);
	private enum Change { NONE, ADD, REMOVE }
	private enum Lane { STRAIGHT, CORNER, INWARD, OPPOSITE, STRIP }

	@GameTest(templateName = "crossed_nomad_gametest:large_empty",
			batchId = "named_canopy_pair_live_geometry", required = true)
	public void actualLiveFootingGovernsCornersSlabsInwardAndChangedSupport(TestContext c) {
		BlockState leaf = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
		BlockState bottom = Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
		BlockState top = Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP);
		for (int x = 14; x <= 30; x++) {
			for (int z = 5; z <= 11; z++) {
				for (int y = 1; y <= 11; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				if (x >= 25 && z >= 6 && z <= 8) c.setBlockState(new BlockPos(x, 7, z), leaf);
			}
		}
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.4D, 8.0D, 7.5D)), 0F, 0F);
		var failures = new ArrayList<String>();
		try {
			check(c, player, failures, "corner-wide", leaf, 8, Lane.CORNER, true, Change.NONE);
			check(c, player, failures, "corner-edge", leaf, 8, Lane.CORNER, false, Change.NONE);
			check(c, player, failures, "lower-wide", bottom, 7.5D, Lane.STRAIGHT, true, Change.NONE);
			check(c, player, failures, "lower-edge", bottom, 7.5D, Lane.STRAIGHT, false, Change.NONE);
			check(c, player, failures, "upper-wide", top, 8, Lane.STRAIGHT, true, Change.NONE);
			check(c, player, failures, "upper-edge", top, 8, Lane.STRAIGHT, false, Change.NONE);
			check(c, player, failures, "inward", leaf, 8, Lane.INWARD, true, Change.NONE);
			check(c, player, failures, "leaf-added", leaf, 8, Lane.STRAIGHT, true, Change.ADD);
			check(c, player, failures, "leaf-removed", leaf, 8, Lane.STRAIGHT, false, Change.REMOVE);
			check(c, player, failures, "lower-added", bottom, 7.5D, Lane.STRAIGHT, true, Change.ADD);
			check(c, player, failures, "lower-removed", bottom, 7.5D, Lane.STRAIGHT, false, Change.REMOVE);
			check(c, player, failures, "opposite-bank", leaf, 8, Lane.OPPOSITE, false, Change.NONE);
			check(c, player, failures, "lateral-strip", leaf, 8, Lane.STRIP, true, Change.NONE);
			c.assertTrue(failures.isEmpty(), "CANOPY_GEOMETRY_RED " + failures);
			LOG.info("CANOPY_GEOMETRY_PASS cases=13");
		} finally {
			player.discard();
		}
		c.complete();
	}

	private static void check(TestContext c, PlayerEntity player, List<String> failed, String name,
			BlockState surface, double y, Lane lane, boolean safe, Change change) {
		for (int x = 15; x <= 16; x++) {
			for (int z = 8; z <= 10; z++) c.setBlockState(new BlockPos(x, 7, z), Blocks.AIR);
		}
		boolean corner = lane == Lane.CORNER;
		boolean inward = lane == Lane.INWARD;
		boolean strip = lane == Lane.STRIP;
		boolean oppositeBank = lane == Lane.OPPOSITE;
		BlockPos original = new BlockPos(corner || strip ? 15 : 16, 7, 8);
		c.setBlockState(original, surface);
		if (inward || oppositeBank) c.setBlockState(new BlockPos(16, 7, 10), surface);
		if (strip) c.setBlockState(new BlockPos(15, 7, 9), surface);
		boolean initialCenter = !inward && !strip && (change == Change.REMOVE || (safe && change == Change.NONE));
		if (initialCenter) c.setBlockState(CENTER, surface);
		var outer = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(16, 8, 8));
		var inner = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(16, 8, 8));
		try {
			setup(c, outer, player, corner ? 16.29D : strip ? 16.20D : 16.5D, y, 9.29D);
			setup(c, inner, player, corner ? 15.89D : strip ? 16.20D : 16.5D, y, corner ? 8.89D : inward ? 9.79D : 8.79D);
			UUID first = outer.getUuid(), second = inner.getUuid(), target = player.getUuid();
			var initialStep = outer.getSteppingPos();
			var before = outer.getPos();
			var innerBefore = inner.getPos();
			c.assertTrue(!first.equals(second) && valid(outer, player, first) && valid(inner, player, second)
							&& outer.getBoundingBox().intersects(inner.getBoundingBox())
							&& grounded(c, outer) && grounded(c, inner) && contact(c, player, 0, 0)
							&& Math.abs(c.getRelative(before).y - y) < 1.0E-6D
							&& Math.abs(c.getRelative(innerBefore).y - y) < 1.0E-6D
							&& initialStep.equals(c.getAbsolutePos(initialCenter ? CENTER : strip ? new BlockPos(15, 7, 9) : original))
							&& outer.getVelocity().horizontalLengthSquared() < 1.0E-12D
							&& inner.getVelocity().horizontalLengthSquared() < 1.0E-12D,
					"INVALID_FIXTURE geometry=" + name + " initialStep=" + initialStep + " outer=" + c.getRelative(before));
			// No actor movement or tick between the edit and the real pair impulse.
			if (change == Change.ADD) c.setBlockState(CENTER, surface);
			if (change == Change.REMOVE) c.setBlockState(CENTER, Blocks.AIR);
			double expectedX = corner ? 0.031622777D : 0.0D;
			double expectedZ = corner ? 0.031622777D : inward ? -0.035355340D : 0.035355340D;
			c.assertTrue(grounded(c, outer) && grounded(c, inner)
							&& outer.getPos().equals(before) && inner.getPos().equals(innerBefore)
							&& c.getBlockState(CENTER).isAir() == (!safe || inward || strip)
							&& (!oppositeBank && !strip || contact(c, outer, 0, 0.52D))
							&& contact(c, outer, expectedX, expectedZ) == safe
							&& contact(c, inner, -expectedX, -expectedZ),
					"INVALID_FIXTURE geometry=" + name + " live marginal support or expected transfer");
			var atPush = outer.getSteppingPos();
			outer.pushAwayFrom(inner);
			Vec3d impulse = outer.getVelocity(), opposite = inner.getVelocity();
			int loss = 0;
			boolean lostGround = false;
			for (int t = 1; t <= 4; t++) {
				outer.travel(Vec3d.ZERO);
				inner.travel(Vec3d.ZERO);
				boolean supported = contact(c, outer, 0, 0);
				c.assertTrue(target.equals(player.getUuid()) && contact(c, player, 0, 0)
								&& valid(outer, player, first) && valid(inner, player, second) && grounded(c, inner),
						"INVALID_FIXTURE geometry=" + name + " inner support, identities, target or owner changed at " + t);
				if (!supported && loss == 0) loss = t;
				lostGround |= !outer.isOnGround();
			}
			boolean separates = Math.abs(impulse.x - expectedX) < 1.0E-5D
					&& Math.abs(impulse.z - expectedZ) < 1.0E-5D
					&& Math.abs(opposite.x + expectedX) < 1.0E-5D
					&& Math.abs(opposite.z + expectedZ) < 1.0E-5D
					&& (outer.getZ() - before.z) * expectedZ > 0 && (inner.getZ() - innerBefore.z) * expectedZ < 0
					&& (!corner || outer.getX() > before.x && inner.getX() < innerBefore.x);
			String result = loss > 0 ? "CONTACT_LOSS" : lostGround ? "GROUND_LOSS"
					: safe && !separates ? "SAFE_SEPARATION_BLOCKED" : "PASS";
			LOG.info("CANOPY_GEOMETRY_CASE name={} result={} firstLoss={} initialStep={} atPush={} impulses={} / {} outerEnd={} innerEnd={} outerContact={} outerGround={}",
					name, result, loss, initialStep, atPush, impulse, opposite, c.getRelative(outer.getPos()),
					c.getRelative(inner.getPos()), contact(c, outer, 0, 0), outer.isOnGround());
			if (!"PASS".equals(result)) failed.add(name + ":" + result);
		} finally {
			outer.discard();
			inner.discard();
		}
	}

	private static void setup(TestContext c, NamedCrewCrossedEntity a, PlayerEntity p, double x, double y, double z) {
		GameTestEntityAccess.restoreDefaultGoals(a);
		GameTestEntityAccess.clearTargetGoals(a);
		a.refreshPositionAndAngles(c.getAbsolute(new Vec3d(x, y, z)), -90F, 0F);
		a.setTarget(p);
		a.travel(Vec3d.ZERO);
		a.travel(Vec3d.ZERO);
	}

	private static boolean valid(NamedCrewCrossedEntity a, PlayerEntity p, UUID id) {
		return a.getUuid().equals(id) && a.isAlive() && a.getTarget() == p && a.isValidLiveTarget(p)
				&& a.isPushable() && !a.getTraversalGoal().isCommittedPhysicalEdgeTransition()
				&& !a.getTraversalGoal().isTerrainServiceSteering();
	}

	private static boolean grounded(TestContext c, Entity a) {
		return a.isOnGround() && contact(c, a, 0, 0);
	}

	private static boolean contact(TestContext c, Entity a, double dx, double dz) {
		Box b = a.getBoundingBox();
		Box slice = new Box(b.minX + dx, b.minY - 0.13D, b.minZ + dz,
				b.maxX + dx, b.minY - 0.002D, b.maxZ + dz);
		return c.getWorld().getBlockCollisions(a, slice).iterator().hasNext();
	}
}
