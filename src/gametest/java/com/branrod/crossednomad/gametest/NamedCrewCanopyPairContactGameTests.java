package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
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

/**
 * Reduced last-foot-contact witness, not a reconstruction of a particular
 * crowd trajectory. Both pairs use the real pair impulse and zero-input
 * Minecraft travel. No velocity assignment, ground flag, or post-spawn
 * repositioning supplies the measured outcome.
 */
public final class NamedCrewCanopyPairContactGameTests implements FabricGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger(NamedCrewCanopyPairContactGameTests.class);

	@GameTest(templateName = "crossed_nomad_gametest:large_empty",
			batchId = "named_canopy_pair_last_contact", required = true)
	public void outwardSameCellPushMustPreserveLastSupportWithoutDisablingSafeSeparation(TestContext c) {
		var leaf = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
		for (int x = 14; x <= 30; x++) {
			for (int z = 5; z <= 11; z++) {
				for (int y = 1; y <= 11; y++) {
					c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
				if ((x <= 22 || x >= 25) && z >= 6 && z <= 8) {
					c.setBlockState(new BlockPos(x, 7, z), leaf);
				}
			}
		}
		// Geometrically identical control except for one block below the
		// outer actor's center. Its separation must not be suppressed.
		c.setBlockState(new BlockPos(19, 7, 9), leaf);
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.4D, 8.0D, 7.5D)), 0F, 0F);
		NamedCrewCrossedEntity[] actors = new NamedCrewCrossedEntity[4];
		try {
			actors[0] = spawn(c, player, 19.5D, 9.29D);
			actors[1] = spawn(c, player, 19.5D, 8.79D);
			actors[2] = spawn(c, player, 16.5D, 9.29D);
			actors[3] = spawn(c, player, 16.5D, 8.79D);
			c.assertTrue(contact(c, player, 0) && contact(c, player, 0.65D),
					"INVALID_FIXTURE: both the live target and the farther reference cell must be supported");
			check(c, player, actors[0], actors[1], true);
			check(c, player, actors[2], actors[3], false);
		} finally {
			for (var a : actors) if (a != null) a.discard();
			player.discard();
		}
		c.complete();
	}

	private static NamedCrewCrossedEntity spawn(TestContext c, PlayerEntity player, double x, double z) {
		var a = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos((int)x, 8, 8));
		GameTestEntityAccess.restoreDefaultGoals(a);
		GameTestEntityAccess.clearTargetGoals(a);
		a.refreshPositionAndAngles(c.getAbsolute(new Vec3d(x, 8.0D, z)), -90F, 0F);
		a.setTarget(player);
		// Let vanilla gravity establish the grounded state and vertical velocity.
		a.travel(Vec3d.ZERO);
		a.travel(Vec3d.ZERO);
		return a;
	}

	private static void check(TestContext c, PlayerEntity player, NamedCrewCrossedEntity outer,
			NamedCrewCrossedEntity inner, boolean extended) {
		var playerId = player.getUuid();
		var outerId = outer.getUuid();
		var innerId = inner.getUuid();
		for (var a : new NamedCrewCrossedEntity[]{outer, inner}) {
			c.assertTrue(a.isAlive() && a.getTarget() == player && a.isValidLiveTarget(player)
							&& a.isOnGround() && a.isPushable() && contact(c, a, 0)
							&& a.getVelocity().horizontalLengthSquared() < 1.0E-12D
							&& a.getMaximumPlannedDrop() < 7
							&& !a.getTraversalGoal().isCommittedPhysicalEdgeTransition()
							&& !a.getTraversalGoal().isTerrainServiceSteering(),
					"INVALID_FIXTURE: each original actor needs stationary live grounded pursuit");
		}
		double start = outer.getZ();
		double innerStart = inner.getZ();
		c.assertTrue(outer.getBoundingBox().intersects(inner.getBoundingBox())
						&& !outerId.equals(innerId) && Math.abs(start - innerStart - 0.50D) < 1.0E-6D
						&& Math.floor(start) == Math.floor(start + 0.52D)
						&& Math.floor(innerStart) == Math.floor(innerStart - 0.52D)
						&& contact(c, outer, 0.035D) == extended,
				"INVALID_FIXTURE: the same-cell projections must conceal only the unsupported outward step");
		outer.pushAwayFrom(inner);
		double outward = outer.getVelocity().z;
		double inward = inner.getVelocity().z;
		int firstLoss = 0;
		Vec3d firstLossPosition = null;
		boolean firstLossGrounded = false;
		for (int step = 1; step <= 4; step++) {
			outer.travel(Vec3d.ZERO);
			inner.travel(Vec3d.ZERO);
			boolean outerSupport = contact(c, outer, 0);
			boolean innerSupport = contact(c, inner, 0);
			String frame = " extended=" + extended + " step=" + step + " impulses=" + outward + "," + inward
					+ " outer=" + c.getRelative(outer.getPos()) + " outerContact=" + outerSupport
					+ " outerGround=" + outer.isOnGround() + " inner=" + c.getRelative(inner.getPos())
					+ " innerContact=" + innerSupport + " innerGround=" + inner.isOnGround();
			LOGGER.info("CANOPY_PAIR_FRAME{}", frame);
			c.assertTrue(player.isAlive() && playerId.equals(player.getUuid()) && contact(c, player, 0)
							&& outer.isAlive() && inner.isAlive()
							&& outerId.equals(outer.getUuid()) && innerId.equals(inner.getUuid())
							&& outer.getTarget() == player && inner.getTarget() == player
							&& outer.isValidLiveTarget(player) && inner.isValidLiveTarget(player)
							&& !outer.getTraversalGoal().isCommittedPhysicalEdgeTransition()
							&& !inner.getTraversalGoal().isCommittedPhysicalEdgeTransition()
							&& !outer.getTraversalGoal().isTerrainServiceSteering()
							&& !inner.getTraversalGoal().isTerrainServiceSteering(),
					"INVALID_FIXTURE: original actor, target or uncommitted ownership changed;" + frame);
			c.assertTrue(innerSupport && inner.isOnGround(),
					"INVALID_FIXTURE: inner actor lost its support;" + frame);
			if (extended) {
				c.assertTrue(outerSupport && outer.isOnGround(),
						"INVALID_FIXTURE: positive-control separation lost support;" + frame);
			} else if (!outerSupport) {
				if (firstLoss == 0) {
					firstLoss = step;
					firstLossPosition = c.getRelative(outer.getPos());
					firstLossGrounded = outer.isOnGround();
				}
			} else {
				c.assertTrue(outer.isOnGround(),
						"INVALID_FIXTURE: exposed actor airborne despite retained contact;" + frame);
			}
		}
		if (extended) {
			c.assertTrue(outward > 0.03D && outward < 0.04D && inward < -0.03D && inward > -0.04D
							&& outer.getZ() > start + 0.03D && inner.getZ() < innerStart - 0.03D,
					"INVALID_FIXTURE: supported pair must keep vanilla separation; impulses=" + outward + "," + inward);
			LOGGER.info("CANOPY_PAIR_CONTROL_PASS outward={} inward={} supportedSteps=4", outward, inward);
		} else {
			c.assertTrue(firstLoss == 0, "CANOPY_PAIR_EXPOSED_CONTACT_RED firstLoss=" + firstLoss
					+ " firstLossPosition=" + firstLossPosition + " firstLossGrounded=" + firstLossGrounded
					+ " impulses=" + outward + "," + inward + " end=" + c.getRelative(outer.getPos())
					+ " endContact=" + contact(c, outer, 0) + " endGround=" + outer.isOnGround()
					+ " innerContact=" + contact(c, inner, 0) + " innerGround=" + inner.isOnGround());
			LOGGER.info("CANOPY_PAIR_EXPOSED_PASS outward={} inward={} supportedSteps=4", outward, inward);
		}
	}

	private static boolean contact(TestContext c, Entity a, double dz) {
		Box b = a.getBoundingBox();
		Box underside = new Box(b.minX, b.minY - 0.13D, b.minZ + dz,
				b.maxX, b.minY - 0.002D, b.maxZ + dz);
		return c.getWorld().getBlockCollisions(a, underside).iterator().hasNext();
	}
}
