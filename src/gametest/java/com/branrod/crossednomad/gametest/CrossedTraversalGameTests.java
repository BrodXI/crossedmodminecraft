package com.branrod.crossednomad.gametest;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedMotionModel;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.CrossedTraversalMeleeGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.entity.ai.TraversalEscalation;
import com.branrod.crossednomad.mixin.MoveControlAccessor;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.world.GameMode;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Ordinary fixtures use 8x8x8; confined-breach range tests use the existing 32x16x16 template. */
public final class CrossedTraversalGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final float DISTANT_BREACH_NAV_MULTIPLIER = 0.25F;
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_v2_test", Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_canopy_edge_collision_safety", required = true)
	public void namedCrowdOnlyBlocksOutwardSeparationAtUnsupportedCanopyEdge(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 4; x <= 6; x++) {
			for (int z = 6; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 14; x <= 16; x++) {
			for (int z = 7; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		NamedCrewCrossedEntity edge = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(5, 8, 6));
		NamedCrewCrossedEntity edgeNeighbor = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(5, 8, 6));
		BlockPos edgeWorld = context.getAbsolutePos(new BlockPos(5, 8, 6));
		edge.refreshPositionAndAngles(edgeWorld.getX() + 0.5D, edgeWorld.getY(),
				edgeWorld.getZ() + 0.2D, 0.0F, 0.0F);
		edgeNeighbor.refreshPositionAndAngles(edgeWorld.getX() + 0.5D, edgeWorld.getY(),
				edgeWorld.getZ() + 0.5D, 0.0F, 0.0F);
		edge.setOnGround(true);
		edgeNeighbor.setOnGround(true);
		edge.setVelocity(Vec3d.ZERO);
		edgeNeighbor.setVelocity(Vec3d.ZERO);
		edge.pushAwayFrom(edgeNeighbor);
		context.assertTrue(edge.getVelocity().horizontalLengthSquared() < 1.0E-12D
						&& edgeNeighbor.getVelocity().horizontalLengthSquared() < 1.0E-12D,
				"FIRST WRONG TRANSITION: the outgoing Named crowd push must not shove a supported"
						+ " canopy pursuer into a missing neighboring support cell");

		NamedCrewCrossedEntity safe = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(15, 8, 8));
		NamedCrewCrossedEntity safeNeighbor = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(15, 8, 8));
		BlockPos safeWorld = context.getAbsolutePos(new BlockPos(15, 8, 8));
		safe.refreshPositionAndAngles(safeWorld.getX() + 0.5D, safeWorld.getY(),
				safeWorld.getZ() + 0.2D, 0.0F, 0.0F);
		safeNeighbor.refreshPositionAndAngles(safeWorld.getX() + 0.5D, safeWorld.getY(),
				safeWorld.getZ() + 0.5D, 0.0F, 0.0F);
		safe.setOnGround(true);
		safeNeighbor.setOnGround(true);
		safe.setVelocity(Vec3d.ZERO);
		safeNeighbor.setVelocity(Vec3d.ZERO);
		safe.pushAwayFrom(safeNeighbor);
		context.assertTrue(safe.getVelocity().horizontalLengthSquared() > 1.0E-12D
						|| safeNeighbor.getVelocity().horizontalLengthSquared() > 1.0E-12D,
				"open supported ground must retain ordinary Named crowd separation;"
						+ " globally disabling collisions is not an acceptable parkour fix");

		edge.discard();
		edgeNeighbor.discard();
		safe.discard();
		safeNeighbor.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_exclusivity")
	public void defaultTraversalIsTheSolePurposefulMoveOwner(TestContext context) {
		arena(context);
		for (EntityType<? extends Crossed> type : List.of(ModEntities.HUNTER_CROSSED,
				ModEntities.NAMED_CREW_CROSSED, ModEntities.PACK_CROSSED, ModEntities.SCATTERED_CROSSED)) {
			Crossed mob = context.spawnMob(type, new BlockPos(2, 2, 3));
			GameTestEntityAccess.restoreDefaultGoals(mob);
			assertTraversalOwnership(context, mob);
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_fractional_runup_step", required = true)
	public void reachableSlabToBlockRunUpStepIsNotAFalseCollision(TestContext context) {
		BlockPos from = new BlockPos(3, 8, 7);
		BlockPos mid = new BlockPos(4, 8, 7);
		BlockPos to = new BlockPos(5, 8, 7);
		context.setBlockState(from.down(), Blocks.STONE_SLAB.getDefaultState());
		context.setBlockState(mid.down(), Blocks.STONE.getDefaultState());
		context.setBlockState(to.down(), Blocks.STONE.getDefaultState());

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		try {
			java.lang.reflect.Method method = CrossedTraversalGoal.class.getDeclaredMethod(
					"isParkourRunUpCorridorClear", net.minecraft.server.world.ServerWorld.class,
					BlockPos.class, BlockPos.class);
			method.setAccessible(true);
			boolean clear = (boolean) method.invoke(traversal, context.getWorld(),
					context.getAbsolutePos(from), context.getAbsolutePos(to));
			context.assertTrue(clear,
					"FIRST WRONG TRANSITION: a reachable 0.5 slab-to-block run-up step must not treat the next support riser as a body obstruction");
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("could not inspect run-up corridor", exception);
		} finally {
			named.discard();
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_rising_runup_local_height", required = true)
	public void risingRunUpUsesLocalBodyHeightNearLowerStart(TestContext context) {
		BlockPos from = new BlockPos(3, 8, 7);
		BlockPos to = new BlockPos(6, 8, 9);
		for (BlockPos feet : List.of(
				from,
				new BlockPos(4, 8, 7),
				new BlockPos(4, 8, 8))) {
			context.setBlockState(feet.down(), Blocks.STONE_SLAB.getDefaultState());
		}
		for (BlockPos feet : List.of(
				new BlockPos(5, 8, 8),
				new BlockPos(5, 8, 9),
				to)) {
			context.setBlockState(feet.down(), Blocks.STONE.getDefaultState());
		}
		context.setBlockState(new BlockPos(3, 9, 8), Blocks.STONE_SLAB.getDefaultState()
				.with(net.minecraft.block.SlabBlock.TYPE, net.minecraft.block.enums.SlabType.TOP));

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		try {
			java.lang.reflect.Method method = CrossedTraversalGoal.class.getDeclaredMethod(
					"isParkourRunUpCorridorClear", net.minecraft.server.world.ServerWorld.class,
					BlockPos.class, BlockPos.class);
			method.setAccessible(true);
			boolean clear = (boolean) method.invoke(traversal, context.getWorld(),
					context.getAbsolutePos(from), context.getAbsolutePos(to));
			context.assertTrue(clear,
					"FIRST WRONG TRANSITION: an overhead top slab that the body clears before the reachable 0.5 step must not inherit the later support height");
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("could not inspect rising run-up corridor", exception);
		} finally {
			named.discard();
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_descending_runup_straddle", required = true)
	public void descendingDiagonalRunUpKeepsHigherSupportUntilCleared(TestContext context) {
		BlockPos from = new BlockPos(3, 8, 7);
		BlockPos to = new BlockPos(4, 8, 8);
		context.setBlockState(from.down(), Blocks.STONE.getDefaultState());
		context.setBlockState(to.down(), Blocks.STONE_SLAB.getDefaultState());
		context.setBlockState(new BlockPos(4, 7, 7), Blocks.STONE_SLAB.getDefaultState()
				.with(net.minecraft.block.SlabBlock.TYPE, net.minecraft.block.enums.SlabType.TOP));

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		try {
			java.lang.reflect.Method method = CrossedTraversalGoal.class.getDeclaredMethod(
					"isParkourRunUpCorridorClear", net.minecraft.server.world.ServerWorld.class,
					BlockPos.class, BlockPos.class);
				method.setAccessible(true);
				boolean clear = (boolean) method.invoke(traversal, context.getWorld(),
						context.getAbsolutePos(from), context.getAbsolutePos(to));
				String diagnostic = clear ? "" : describeRunUpCorridorFailure(
						traversal, context.getWorld(), context.getAbsolutePos(from), context.getAbsolutePos(to), named);
				context.assertTrue(clear,
						"FIRST WRONG TRANSITION: while the footprint still overlaps the full-height source support,"
								+ " the lower diagonal slab must not make a flush side top slab become a body collision; "
								+ diagnostic);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("could not inspect descending run-up corridor", exception);
		} finally {
			named.discard();
		}
		context.complete();
	}

	@SuppressWarnings("unchecked")
	private static String describeRunUpCorridorFailure(
			CrossedTraversalGoal traversal,
			net.minecraft.server.world.ServerWorld world,
			BlockPos from,
			BlockPos to,
			Crossed mob) {
		try {
			Class<?> planner = Class.forName("com.branrod.crossednomad.entity.ai.AutonomousParkourPlanner");
			java.lang.reflect.Method runUpCells = planner.getDeclaredMethod("runUpCells", BlockPos.class, BlockPos.class);
			runUpCells.setAccessible(true);
			List<BlockPos> cells = (List<BlockPos>) runUpCells.invoke(null, from, to);
			java.lang.reflect.Method safeStand = CrossedTraversalGoal.class.getDeclaredMethod(
					"isSafeParkourStand", net.minecraft.server.world.ServerWorld.class, BlockPos.class);
			safeStand.setAccessible(true);
			java.lang.reflect.Method intersects = CrossedTraversalGoal.class.getDeclaredMethod(
					"runUpSweepIntersectsAtLocalHeight",
					net.minecraft.server.world.ServerWorld.class,
					double.class, double.class, double.class, double.class,
					double.class, double.class, Box.class, Map.class);
			intersects.setAccessible(true);

			Map<BlockPos, Double> supports = new HashMap<>();
			double minStandY = Double.POSITIVE_INFINITY;
			double maxStandY = Double.NEGATIVE_INFINITY;
			StringBuilder samples = new StringBuilder("[");
			for (BlockPos cell : cells) {
				boolean safe = (boolean) safeStand.invoke(traversal, world, cell);
				double standY = CrossedTerrainGeometry.findStandY(world, cell, mob.getWidth());
				if (samples.length() > 1) {
					samples.append(", ");
				}
				samples.append(cell).append(" state=").append(world.getBlockState(cell.down()))
						.append(" standY=").append(standY).append(" safe=").append(safe);
				if (safe && Double.isFinite(standY)) {
					supports.put(cell, standY);
					minStandY = Math.min(minStandY, standY);
					maxStandY = Math.max(maxStandY, standY);
				}
			}
			samples.append(']');
			if (supports.size() != cells.size() || !Double.isFinite(minStandY) || !Double.isFinite(maxStandY)) {
				return "supportSamples=" + samples;
			}

			double fromX = from.getX() + 0.5D;
			double fromZ = from.getZ() + 0.5D;
			double toX = to.getX() + 0.5D;
			double toZ = to.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, mob.getWidth() * 0.5D - 0.01D);
			double height = Math.max(1.0D, mob.getHeight() - 0.02D);
			int minX = (int) Math.floor(Math.min(fromX, toX) - halfWidth);
			int maxX = (int) Math.floor(Math.max(fromX, toX) + halfWidth);
			int minZ = (int) Math.floor(Math.min(fromZ, toZ) - halfWidth);
			int maxZ = (int) Math.floor(Math.max(fromZ, toZ) + halfWidth);
			int minY = (int) Math.floor(minStandY + 0.01D);
			int maxY = (int) Math.floor(maxStandY + height);
			for (int x = minX; x <= maxX; x++) {
				for (int y = minY; y <= maxY; y++) {
					for (int z = minZ; z <= maxZ; z++) {
						BlockPos pos = new BlockPos(x, y, z);
						BlockState state = world.getBlockState(pos);
						for (Box local : state.getCollisionShape(world, pos).getBoundingBoxes()) {
							Box collision = local.offset(x, y, z);
							Double supportTop = supports.get(pos.up());
							if (supportTop != null && collision.maxY <= supportTop + 1.0E-6D) {
								continue;
							}
							if (collision.maxY <= minStandY + 1.0E-6D || collision.minY >= maxStandY + height) {
								continue;
							}
							boolean hit = (boolean) intersects.invoke(
									null, world, fromX, fromZ, toX, toZ, halfWidth, height, collision, supports);
							if (hit) {
								return "supportSamples=" + samples
										+ " collisionPos=" + pos
										+ " collisionState=" + state
										+ " collisionBox=" + collision
										+ " supportTop=" + supportTop
										+ " minStandY=" + minStandY
										+ " maxStandY=" + maxStandY;
							}
						}
					}
				}
			}
			return "supportSamples=" + samples + " collision=not-reproduced-by-diagnostic-pass";
		} catch (ReflectiveOperationException exception) {
			return "diagnostic-error=" + exception;
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_partial_support_footprint", required = true)
	public void stairRunUpRaisesBodyOnlyOverItsRealTopFootprint(TestContext context) {
		BlockPos from = new BlockPos(3, 8, 7);
		BlockPos to = new BlockPos(4, 8, 8);
		context.setBlockState(from.down(), Blocks.STONE_SLAB.getDefaultState());
		context.setBlockState(to.down(), Blocks.STONE_STAIRS.getDefaultState()
				.with(net.minecraft.block.StairsBlock.FACING, net.minecraft.util.math.Direction.SOUTH));
		context.setBlockState(new BlockPos(4, 7, 7), Blocks.STONE_SLAB.getDefaultState()
				.with(net.minecraft.block.SlabBlock.TYPE, net.minecraft.block.enums.SlabType.TOP));

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		try {
			java.lang.reflect.Method method = CrossedTraversalGoal.class.getDeclaredMethod(
					"isParkourRunUpCorridorClear", net.minecraft.server.world.ServerWorld.class,
					BlockPos.class, BlockPos.class);
			method.setAccessible(true);
			boolean clear = (boolean) method.invoke(traversal, context.getWorld(),
					context.getAbsolutePos(from), context.getAbsolutePos(to));
			context.assertTrue(!clear,
					"FIRST WRONG TRANSITION: entering a stair's logical cell must not raise body Y before"
							+ " the footprint actually overlaps that stair's higher collision tread");
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("could not inspect partial-support run-up corridor", exception);
		} finally {
			named.discard();
		}
		context.complete();
	}

	private static void assertTraversalOwnership(TestContext context, Crossed mob) {
		List<Goal> configured = GameTestEntityAccess.configuredGoals(mob);
		context.assertTrue(configured.stream().anyMatch(CrossedTraversalGoal.class::isInstance),
				"production registration must install traversal for " + mob.getType());
		context.assertEquals(configured.stream().filter(goal -> goal.getControls().contains(Goal.Control.MOVE)
				&& !(goal instanceof net.minecraft.entity.ai.goal.WanderAroundFarGoal)
				&& !(goal instanceof net.minecraft.entity.ai.goal.LookAroundGoal)).count(), 1L,
				"traversal must be the sole purposeful MOVE owner for " + mob.getType());
		context.assertTrue(configured.stream().noneMatch(goal -> goal.getClass().getName().contains("NavigationEngine")
					|| goal.getClass().getName().contains("TerrainAccessGoal")),
				"removed migration authorities must not be registered for " + mob.getType());
		mob.discard();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_provider_fallback")
	public void invalidProvidersFallThroughWithoutChangingPriority(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null);
		hunter.setAiDisabled(true);
		BlockPos valid = context.getAbsolutePos(new BlockPos(5, 2, 3));
		TraversalObjective lower = new TraversalObjective(TraversalObjective.Kind.INVESTIGATION,
				null, context.getWorld().getRegistryKey(), valid, null, 1.0D, 4.0D, false);
		TraversalObjective[] higher = {lower};
		CrossedTraversalGoal traversal = new CrossedTraversalGoal(hunter, List.of(mob -> higher[0], mob -> lower));
		List<TraversalObjective> invalid = List.of(
				new TraversalObjective(TraversalObjective.Kind.SEARCH, null, World.NETHER, valid, null, 1.0D, 4.0D, false),
				new TraversalObjective(TraversalObjective.Kind.SEARCH, null, lower.dimension(), valid.withY(context.getWorld().getTopY()), null, 1.0D, 4.0D, false),
				new TraversalObjective(TraversalObjective.Kind.SEARCH, null, lower.dimension(), new BlockPos(30_000_000, valid.getY(), 0), null, 1.0D, 4.0D, false),
				new TraversalObjective(TraversalObjective.Kind.SEARCH, null, lower.dimension(), new BlockPos(1_000_000, valid.getY(), 0), null, 1.0D, 4.0D, false));
		context.assertTrue(!context.getWorld().isChunkLoaded(new ChunkPos(invalid.getLast().position()).toLong()),
				"unloaded candidate must really be unloaded");
		try {
			for (TraversalObjective candidate : invalid) {
				higher[0] = candidate;
				context.assertTrue(traversal.canStart(), "invalid higher provider must not prevent starting");
				traversal.start(); traversal.tick();
				context.assertTrue(traversal.getObjective() == lower, "invalid higher provider must fall through: " + candidate);
				traversal.stop();
			}
			higher[0] = new TraversalObjective(TraversalObjective.Kind.SEARCH, null, lower.dimension(),
					valid, null, 1.0D, 4.0D, false);
			traversal.start(); traversal.tick();
			context.assertTrue(traversal.getObjective() == higher[0], "usable higher provider must retain priority");
		} finally {
			traversal.stop(); hunter.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_diagonal_arrival")
	public void diagonalCoordinateArrivalIgnoresCornersButRejectsObstructions(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null);
		hunter.setAiDisabled(true);
		TraversalObjective destination = new TraversalObjective(TraversalObjective.Kind.INVESTIGATION,
				null, context.getWorld().getRegistryKey(), context.getAbsolutePos(new BlockPos(4, 2, 5)),
				null, 1.0D, 16.0D, false);
		CrossedTraversalGoal traversal = new CrossedTraversalGoal(hunter, List.of(mob -> destination));
		context.setBlockState(new BlockPos(2, 2, 5), Blocks.STONE);
		try {
			context.assertTrue(context.getWorld().getBlockCollisions(hunter, hunter.getBoundingBox()
					.stretch(Vec3d.ofBottomCenter(destination.position()).subtract(hunter.getPos()))
					.contract(0.01D)).iterator().hasNext(), "fixture must intersect the old enclosing prism");
			traversal.start(); traversal.tick();
			context.assertTrue(traversal.hasArrived(), "unrelated diagonal corner must not block coordinate arrival");
			context.setBlockState(new BlockPos(3, 2, 4), Blocks.STONE);
			traversal.tick();
			context.assertTrue(!traversal.hasArrived(), "real body obstruction must immediately revoke arrival");
			context.setBlockState(new BlockPos(3, 2, 4), Blocks.AIR);
			traversal.stop(); traversal.start(); traversal.tick();
			context.assertTrue(traversal.hasArrived(), "cleared corridor must allow arrival again");
		} finally {
			traversal.stop(); hunter.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_hunt_arrival", required = true)
	public void huntArrivalRetiresUnfinishedCompletePath(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null);
		hunter.setAiDisabled(true);
		BlockPos destination = context.getAbsolutePos(new BlockPos(5, 2, 3));
		hunter.setHuntingPartyInvestigationTarget(destination, 200L);
		context.assertTrue(hunter.isTravelingToHuntingGoal(),
				"V2 must not inherit legacy's wider ten-block hunt-arrival radius");
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		Map<BlockPos, BlockState> terrain = snapshot(context);
		int budget = hunter.getBuildBlocksAvailable();
		long[] retiredProbes = {-1L};
		traversal.start(); traversal.tick();
		TraversalObjective objective = traversal.getObjective();
		context.assertTrue(objective.kind() == TraversalObjective.Kind.HUNT && objective.target() == null,
				"fixture must use the real coordinate HUNT provider");
		context.assertEquals(objective.arrivalDistanceSquared(), 4.0D, "hunt has a two-block arrival radius");
		context.assertTrue(!traversal.hasArrived(), "initial position must be outside the arrival radius");
		Path live = hunter.getNavigation().getCurrentPath();
		context.assertTrue(live != null && live.reachesTarget() && !live.isFinished()
				&& live.getEnd().getBlockPos().equals(destination), "traversal must install a complete unfinished route");
		long probes = traversal.getFreshProbeCount();
		context.runAtTick(10L, () -> {
			// Stage entry between probes while retaining the exact live vanilla path.
			Vec3d inside = Vec3d.ofBottomCenter(destination).add(-1.75D, 0.0D, 0.0D);
			hunter.refreshPositionAndAngles(inside.x, inside.y, inside.z, 0.0F, 0.0F);
			hunter.setOnGround(true);
			// Reset the same assignment so only this traversal arrival tick can set the observed flag.
			hunter.setHuntingPartyInvestigationTarget(destination, 200L);
			context.assertTrue(hunter.getNavigation().getCurrentPath() == live && !live.isFinished()
					&& CrossedNavigationHelper.isEntireTerrainSafePath(hunter, live, 3),
					"arrival must compete with a still-safe unfinished complete route");
			NbtCompound before = new NbtCompound();
			hunter.writeCustomDataToNbt(before);
			context.assertTrue(!before.getBoolean("HuntingPartyInvestigationReached"), "fixture must not mark arrival itself");
			traversal.tick();
			context.assertEquals(traversal.getFreshProbeCount(), probes + 1L, "arrival must follow a fresh probe");
			context.assertTrue(traversal.hasArrived(), "clear approach within the radius must count as arrival");
			// Do not use hasReachedHuntingPartyInvestigation(): it mutates the flag under test.
			NbtCompound after = new NbtCompound();
			hunter.writeCustomDataToNbt(after);
			context.assertTrue(after.getBoolean("HuntingPartyInvestigationReached"), "traversal must mark HUNT reached immediately");
			context.assertTrue(hunter.hasActiveHuntingPartyInvestigation(),
					"arrival must preserve the active hunt assignment for post-arrival behavior");
			context.assertTrue(traversal.canStop() && !traversal.shouldContinue() && !traversal.canStart(),
					"reached HUNT must retire V2 MOVE ownership on the next selector pass");
			context.assertTrue(!hunter.isTravelingToHuntingGoal(), "reached HUNT must no longer report travel in progress");
			context.assertTrue(hunter.getNavigation().isIdle() && !live.isFinished(),
					"arrival must stop owned travel before reaching the exact coordinate");
			retiredProbes[0] = traversal.getFreshProbeCount();
			traversal.tick();
			context.assertTrue(traversal.getObjective() == null && hunter.getNavigation().isIdle(),
					"retired HUNT cannot remain the traversal objective");
			context.assertEquals(traversal.getFreshProbeCount(), retiredProbes[0],
					"retired HUNT cannot consume another fresh path probe");
			context.assertTrue(!traversal.hasPendingConstruction() && traversal.getConstructionStarts() == 0
					&& !traversal.hasPendingBreach() && traversal.getBreachStarts() == 0,
					"arrival must leave no construction work");
			assertTerrain(context, terrain, hunter, budget);
		});
		context.runAtTick(22L, () -> {
			try {
				context.assertTrue(hunter.hasActiveHuntingPartyInvestigation(),
						"completed HUNT assignment remains active during post-arrival retirement observation");
				context.assertTrue(!traversal.canStart(), "reached HUNT must not reacquire MOVE after twelve ticks");
				traversal.tick();
				context.assertEquals(traversal.getFreshProbeCount(), retiredProbes[0],
						"reached HUNT must not re-probe after twelve ticks");
				context.assertTrue(hunter.getNavigation().isIdle(), "reached HUNT must stay navigation-idle");
			} finally {
				traversal.stop(); hunter.discard();
			}
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_detour", tickLimit = 240)
	public void naturalDetourChasesWithoutBreakingOrBuilding(TestContext context) {
		arena(context);
		wall(context, 4);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		Map<BlockPos, BlockState> terrain = snapshot(context);
		int budget = hunter.getBuildBlocksAvailable();
		boolean[] usedOpening = {false};
		context.runAtEveryTick(() -> {
			assertTerrain(context, terrain, hunter, budget);
			context.assertTrue(!hunter.getTraversalGoal().isEscalationConfirmed(), "a complete detour must suppress terrain escalation");
			Vec3d local = context.getRelative(hunter.getPos());
			usedOpening[0] |= local.z >= 5.0D;
			if (usedOpening[0] && CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
				context.assertTrue(hunter.getTraversalGoal().getFreshProbeCount() > 0L, "chase must start with a fresh vanilla search");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_1a_shortcut",
			tickLimit = 220, required = true)
	public void namedPhase1APrefersPhysicalGapShortcutOverLongCompleteWalkingDetour(TestContext context) {
		phase1AGapWithCompleteWalkaround(context);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(8, 8, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 8, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		Path complete = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
		context.assertTrue(complete != null && complete.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(named, complete, 3)
				&& complete.getLength() >= 10,
				"fixture must provide a long, complete, safe vanilla walking detour before shortcut selection: "
						+ (complete == null ? "null" : complete.getLength()));
		boolean[] airborne = {false};
		boolean[] startedShortcut = {false};
		context.runAtEveryTick(() -> {
			Vec3d position = context.getRelative(named.getPos());
			airborne[0] |= !named.isOnGround() && position.y > 8.15D;
			if (!startedShortcut[0] && traversal.getAutonomousParkourStarts() > 0) {
				startedShortcut[0] = true;
				context.assertTrue(position.z < 10.0D && context.getTick() < 70L,
						"FIRST WRONG TRANSITION: Named walked around the complete detour before choosing a jump: "
								+ position + " " + traversal.getDebugSummary());
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
						"a physically safe complete shortcut and walkaround must never mutate the world");
			if (startedShortcut[0] && airborne[0] && named.isOnGround()
					&& position.x >= 8.0D && Math.abs(position.y - 8.0D) < 0.75D) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() == 200L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: complete vanilla walking detour hid a safe, faster jump: "
						+ traversal.getDebugSummary() + " pos=" + position
						+ " airborne=" + airborne[0] + " shortcut=" + startedShortcut[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_3a_ground_locomotion",
			tickLimit = 180, required = true)
	public void namedPhase3AGroundControllerAcceleratesOnCertifiedPursuit(TestContext context) {
		groundPursuitRunway(context, 7, false);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(25.5D, 2.0D, 7.5D)), 0, 0);
		player.setOnGround(true);
		NamedCrewCrossedEntity named = groundPursuitNamed(context, 3.5D, 7, false, player);
		context.assertTrue(named.getMoveControl() instanceof com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl,
				"Named must use the one integrated Phase 3A ground MoveControl, not a competing MOVE goal");
		int budget = named.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && pos.y > 1.70D && pos.y < 3.10D,
					"Phase 3A may not fall off a supported full-width runway: " + pos);
			context.assertTrue(named.getBuildBlocksAvailable() == budget
						&& named.getTraversalGoal().getConstructionStarts() == 0
						&& named.getTraversalGoal().getBreachStarts() == 0,
						"safe grounded pursuit must not build or breach");
			int controlled = ((com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl)
					named.getMoveControl()).getPhase3AGroundTicks();
			if (controlled >= 8 && pos.x >= 9.0D) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 155L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: Phase 3A controller did not own real"
						+ " supported pursuit motion: ticks=" + controlled + " pos=" + pos
						+ " traversal=" + named.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Carpet AFK regression: the player runs off a tall crown; following the live target is not
	 * permission for Named to step off the same unsafe edge. Normal safe routes remain legal. */
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_live_carpet_high_edge_safety",
			tickLimit = 180, required = true)
	public void namedCrewDoesNotFollowFallingPlayerOffUnsupportedCrown(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 25; x++) {
			for (int z = 5; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(23.5D, 8.0D, 7.5D)), -90.0F, 0.0F);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 8, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] reachedLip = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick >= 30L) {
				player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(30.5D, 2.0D, 7.5D)),
						-90.0F, 0.0F);
				player.setOnGround(true);
			}
			Vec3d pos = context.getRelative(named.getPos());
			reachedLip[0] |= pos.x >= 20.0D;
			// A deliberately built one-block stair down IS safe and remains permitted.
			// The failure is the uncommitted, multi-block freefall seen in Carpet.
			context.assertTrue(named.isAlive() && named.fallDistance <= named.getMaximumPlannedDrop() + 0.75F,
					"FIRST WRONG TRANSITION: unsafe live-player drop caused uncontrolled fall:"
						+ " pos=" + pos + " fall=" + named.fallDistance + " tick=" + tick
						+ " " + traversal.getDebugSummary());
			if (tick == 155L) {
				context.assertTrue(reachedLip[0], "fixture must actually chase to the unsupported edge: " + pos);
				named.discard(); player.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_2a_ground_corners",
			tickLimit = 280, required = true)
	public void namedPhase2AFollowsGroundRouteThroughTwoOpposingCorners(TestContext context) {
		elevatedVoidArena(context);
		// A single connected floor and two high, opposite-facing walls require a real S-turn.
		// Neither a straight chase, a jump over the walls nor a lower-level bypass reaches the player.
		for (int x = 2; x <= 19; x++) {
			for (int z = 4; z <= 12; z++) {
				context.setBlockState(new BlockPos(x, 7, z), Blocks.STONE);
			}
		}
		for (int y = 8; y <= 11; y++) {
			for (int z = 4; z <= 9; z++) {
				context.setBlockState(new BlockPos(7, y, z), Blocks.BEDROCK);
			}
			for (int z = 8; z <= 12; z++) {
				context.setBlockState(new BlockPos(11, y, z), Blocks.BEDROCK);
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(17, 8, 6))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 6), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		boolean[] passedSouthOpening = {false};
		boolean[] passedNorthOpening = {false};
		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && pos.y >= 7.5D && pos.y < 9.5D,
					"ground route must stay physically supported rather than falling under the obstacle: " + pos);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
						"the open S-turn requires no breaking or building: " + traversal.getDebugSummary());
			passedSouthOpening[0] |= pos.x >= 8.0D && pos.z >= 9.6D;
			if (passedSouthOpening[0]) {
				passedNorthOpening[0] |= pos.x >= 12.0D && pos.z <= 7.5D;
			}
			if (passedSouthOpening[0] && passedNorthOpening[0] && named.isOnGround()
					&& pos.x >= 15.0D && CrossedNavigationHelper.isReadyForMelee(named, player)) {
				context.assertTrue(traversal.getV3Searches() > 0,
						"Phase 2A must evaluate the bounded custom ground A* graph; an already safe faster walking route may remain the executor");
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 260L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: Named did not follow both ground corners to the player: "
						+ traversal.getDebugSummary() + " pos=" + pos
						+ " south=" + passedSouthOpening[0] + " north=" + passedNorthOpening[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_2b_connected_jumps",
			tickLimit = 350, required = true)
	public void namedPhase2BWalksAndPhysicallyLandsTwoJumpsOnOneCourse(TestContext context) {
		elevatedVoidArena(context);
		// Grounded run-up, unsupported two-cell gap, a real intermediate runway,
		// another two-cell gap and the target platform. No route exists below the crowns.
		for (int x = 2; x <= 19; x++) {
			if (x == 6 || x == 7 || x == 12 || x == 13) { continue; }
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(18, 8, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		boolean[] walkedRunUp = {false};
		boolean[] liftedOverFirstGap = {false};
		boolean[] landedMiddle = {false};
		boolean[] liftedOverSecondGap = {false};
		boolean[] landedFinal = {false};
		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && pos.y >= 7.45D,
					"FIRST WRONG TRANSITION: Named fell below the physical elevated route: " + pos);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
						"two feasible jumps must not trigger construction or breach: " + traversal.getDebugSummary());
			walkedRunUp[0] |= named.isOnGround() && pos.x >= 4.0D && pos.x < 6.0D;
			if (!landedMiddle[0]) {
				liftedOverFirstGap[0] |= walkedRunUp[0] && !named.isOnGround()
						&& pos.y > 8.15D && pos.x >= 4.0D && pos.x <= 8.5D;
				landedMiddle[0] |= liftedOverFirstGap[0] && named.isOnGround()
						&& pos.x >= 8.0D && pos.x < 12.0D && Math.abs(pos.y - 8.0D) < 0.25D;
			} else if (!landedFinal[0]) {
				liftedOverSecondGap[0] |= !named.isOnGround() && pos.y > 8.15D
						&& pos.x >= 10.0D && pos.x <= 14.5D;
				landedFinal[0] |= liftedOverSecondGap[0] && named.isOnGround()
						&& pos.x >= 14.0D && pos.x <= 19.0D && Math.abs(pos.y - 8.0D) < 0.25D;
			}
			if (landedFinal[0] && named.isOnGround() && pos.x >= 16.0D
					&& CrossedNavigationHelper.isReadyForMelee(named, player)) {
				context.assertTrue(traversal.getV3RouteStarts() > 0,
						"Phase 2B must actually select a Crossed-owned multi-action A* route; searches="
								+ traversal.getV3Searches());
				context.assertTrue(traversal.getV3TwoJumpRouteStarts() > 0,
						"Phase 2B must plan both jumps as one complete mixed A* route");
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 330L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: walk and both actual jumps must continue toward player: "
						+ traversal.getDebugSummary() + " pos=" + pos + " walked=" + walkedRunUp[0]
						+ " firstLift=" + liftedOverFirstGap[0] + " middle=" + landedMiddle[0]
						+ " secondLift=" + liftedOverSecondGap[0] + " final=" + landedFinal[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_4a_five_canopy_hops",
			tickLimit = 660, required = true)
	public void namedPhase4ACrossesFivePhysicalCanopyGapsWithoutBuilding(TestContext context) {
		elevatedVoidArena(context);
		// Five actually unsupported two-cell gaps and six separate broad crowns.
		// The new five-hop lookahead must never add teleport or synthetic jump reach.
		for (int[] crown : new int[][] {{2, 4}, {7, 9}, {12, 14}, {17, 19}, {22, 24}, {27, 30}}) {
			for (int x = crown[0]; x <= crown[1]; x++) {
				for (int z = 6; z <= 8; z++) {
					context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
				}
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(29, 8, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		int[] completedJumps = {0};
		boolean[] airborneSinceLastLanding = {false};
		final int[] landingMin = {7, 12, 17, 22, 27};
		context.runAtEveryTick(() -> {
			Vec3d position = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && position.y >= 7.45D,
					"FIRST WRONG TRANSITION: five-crown pursuit must preserve physical supported height: " + position);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& named.getBuildBlocksAvailable() == budget,
					"five safe natural hops should not perform world mutation");
			if (completedJumps[0] < landingMin.length && !named.isOnGround()
					&& position.y >= 8.12D) {
				airborneSinceLastLanding[0] = true;
			}
			if (completedJumps[0] < landingMin.length && airborneSinceLastLanding[0]
					&& named.isOnGround() && position.x >= landingMin[completedJumps[0]]
					&& position.x < landingMin[completedJumps[0]] + 3
					&& Math.abs(position.y - 8.0D) < 0.25D) {
				completedJumps[0]++;
				airborneSinceLastLanding[0] = false;
			}
			if (completedJumps[0] == landingMin.length && named.isOnGround() && position.x >= 27.0D) {
				context.assertTrue(traversal.getAutonomousParkourStarts() > 0 || traversal.getV3RouteStarts() > 0,
						"each natural jump must be chosen by an actual bounded Crossed route");
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 630) {
				context.throwGameTestException("FIRST WRONG TRANSITION: five physical canopy crossings stalled: "
						+ traversal.getDebugSummary() + " pos=" + position
						+ " sequentialPhysicalJumpLandings=" + completedJumps[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_4b_predictive_interception",
			tickLimit = 270, required = true)
	public void namedPhase4BPredictsVisibleRunningPlayerOnSupportedGround(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 30; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		Vec3d start = Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(16, 8, 7)));
		player.refreshPositionAndAngles(start, 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			// Real target entity, continuous bounded displacement (not an 8-block
			// teleport). The predictor consumes the actual observed locations.
			if (tick <= 55) {
				double travel = 0.18D * tick;
				player.refreshPositionAndAngles(start.add(travel, 0, 0), 0, 0);
			}
			Vec3d position = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && position.y >= 7.45D,
					"interception must remain on supported ground without taking shortcuts through the void");
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& named.getBuildBlocksAvailable() == budget,
					"complete supported pursuit must not use blocks or breaking");
			// Either planner may lead the runner: a V3 grid route or a certified straight intercept.
			if (traversal.getV3InterceptRouteStarts() + traversal.getDirectInterceptStarts() > 0
					&& position.x > 4.0D && tick <= 130) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (tick >= 240) {
				context.throwGameTestException("FIRST WRONG TRANSITION: visibly running player never produced "
						+ "a complete, physically safe ahead-of-player A* intercept: "
						+ traversal.getDebugSummary() + " pos=" + position
						+ " interceptStarts=" + traversal.getV3InterceptRouteStarts());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_4c_recovery_revised_terrain",
			tickLimit = 260, required = true)
	public void namedPhase4CReconsidersFailedJumpAfterLandingTerrainRepair(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 12; x++) {
			if (x == 6 || x == 7) { continue; }
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(11, 8, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		BlockPos departure = context.getAbsolutePos(new BlockPos(5, 8, 7));
		BlockPos landing = context.getAbsolutePos(new BlockPos(8, 8, 7));
		boolean[] markedFailure = {false};
		boolean[] confirmedRejected = {false};
		boolean[] terrainChanged = {false};
		boolean[] rejectionRetired = {false};
		boolean[] airborne = {false};
		try {
			java.lang.reflect.Method linkFactory = CrossedTraversalGoal.class.getDeclaredMethod(
					"syntheticParkourLink", BlockPos.class, BlockPos.class, long.class);
			linkFactory.setAccessible(true);
			Object link = linkFactory.invoke(null, departure, landing, context.getWorld().getTime());
			java.lang.reflect.Method note = CrossedTraversalGoal.class.getDeclaredMethod(
					"noteAutonomousParkourFailure", link.getClass(), long.class);
			note.setAccessible(true);
			java.lang.reflect.Method rejected = CrossedTraversalGoal.class.getDeclaredMethod(
					"isRejectedAutonomousParkour", link.getClass(), long.class);
			rejected.setAccessible(true);
			context.runAtEveryTick(() -> {
				long tick = context.getTick();
				Vec3d position = context.getRelative(named.getPos());
				context.assertTrue(named.isAlive() && position.y >= 7.45D,
						"physical route recovery must not fall through the void: " + position);
				try {
					if (!markedFailure[0]) {
						note.invoke(traversal, link, context.getWorld().getTime());
						markedFailure[0] = true;
					}
					boolean blocked = (boolean) rejected.invoke(traversal, link, context.getWorld().getTime());
					if (!terrainChanged[0]) {
						context.assertTrue(blocked,
								"FIRST WRONG TRANSITION: recently failed real corridor should be rejected");
						confirmedRejected[0] = true;
						if (tick >= 3L) {
							BlockPos support = new BlockPos(8, 7, 7);
							context.setBlockState(support, Blocks.AIR);
							context.setBlockState(support, persistentLeaves());
							terrainChanged[0] = true;
						}
					} else if (!rejectionRetired[0]) {
						context.assertTrue(!blocked,
								"FIRST WRONG TRANSITION: new real server terrain revision must immediately unblacklist the repaired corridor");
						rejectionRetired[0] = true;
					}
				} catch (ReflectiveOperationException exception) {
					throw new IllegalStateException("cannot validate live failed-route recovery", exception);
				}
				airborne[0] |= !named.isOnGround() && position.y > 8.12D;
				if (rejectionRetired[0] && airborne[0] && named.isOnGround() && position.x >= 8.0D
						&& Math.abs(position.y - 8.0D) < 0.25D) {
					context.assertTrue(confirmedRejected[0] && terrainChanged[0],
							"test must prove first rejection, then a real terrain change, then a physical landing");
					named.discard(); player.discard(); context.complete();
					return;
				}
				if (tick >= 230L) {
					context.throwGameTestException("FIRST WRONG TRANSITION: repaired failed jump never became a "
							+ "physically landed traversal: " + traversal.getDebugSummary()
							+ " pos=" + position + " revised=" + terrainChanged[0]
							+ " retired=" + rejectionRetired[0] + " airborne=" + airborne[0]);
				}
			});
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("cannot seed live corridor failure evidence", exception);
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_3c_air_landing_chain",
			tickLimit = 370, required = true)
	public void namedPhase3CAirSteersAfterDisturbanceAndContinuesACommittedTwoJumpRoute(TestContext context) {
		elevatedVoidArena(context);
		// Identical physical two-gap geometry to the proven Phase 2B course. The
		// additional contract is uninterrupted landing-to-run-up ownership and real
		// midair correction when the body's heading changes during the second jump.
		for (int x = 2; x <= 19; x++) {
			if (x == 6 || x == 7 || x == 12 || x == 13) { continue; }
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		BlockPos farLanding = new BlockPos(15, 8, 7);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(18, 8, 7))), 0.0F, 0.0F);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int initialBudget = named.getBuildBlocksAvailable();
		boolean[] firstLift = {false};
		boolean[] firstLanding = {false};
		boolean[] secondLift = {false};
		boolean[] disturbedAirYaw = {false};
		boolean[] correctedAirYaw = {false};
		boolean[] secondLanding = {false};
		long[] firstLandingTick = {-1L};
		long[] disturbedTick = {-1L};
		int[] committedRouteStarts = {-1};
		float[] lastAirYaw = {Float.NaN};

		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && named.getTarget() == player && pos.y >= 7.45D,
					"FIRST WRONG TRANSITION: air-control test lost the target or fell below its supported canopy: "
							+ pos + " debug=" + traversal.getDebugSummary());
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == initialBudget,
						"both natural jumps must keep the world and build budget unchanged: "
							+ traversal.getDebugSummary());

			if (!firstLanding[0]) {
				firstLift[0] |= !named.isOnGround() && pos.y > 8.15D
						&& pos.x >= 4.0D && pos.x <= 8.5D;
				if (firstLift[0] && named.isOnGround()
						&& pos.x >= 8.0D && pos.x < 12.0D && Math.abs(pos.y - 8.0D) < 0.25D) {
					firstLanding[0] = true;
					firstLandingTick[0] = context.getTick();
					committedRouteStarts[0] = traversal.getV3RouteStarts();
					context.assertTrue(committedRouteStarts[0] > 0 && traversal.getV3TwoJumpRouteStarts() > 0,
							"the first physical landing must belong to one planned two-jump V3 route");
				}
			} else if (!secondLanding[0]) {
				context.assertEquals(traversal.getV3RouteStarts(), committedRouteStarts[0],
						"FIRST WRONG TRANSITION: a safe first touchdown discarded the committed next-jump route");
				if (!secondLift[0] && !named.isOnGround() && pos.y > 8.15D
						&& pos.x >= 10.0D && pos.x <= 14.5D) {
					secondLift[0] = true;
					context.assertTrue(context.getTick() - firstLandingTick[0] <= 65L,
							"FIRST WRONG TRANSITION: grounded continuation stalled before the second jump");
				}
				if (secondLift[0] && !disturbedAirYaw[0] && !named.isOnGround()) {
					Vec3d destination = Vec3d.ofBottomCenter(farLanding);
					float landingYaw = (float) (net.minecraft.util.math.MathHelper.atan2(
							destination.z - pos.z, destination.x - pos.x) * 180.0D / Math.PI) - 90.0F;
					// Changing facing in flight does not teleport the body or inject velocity.
					// The owned air controller must correct using Minecraft's bounded turns.
					named.setYaw(net.minecraft.util.math.MathHelper.wrapDegrees(landingYaw + 145.0F));
					lastAirYaw[0] = named.getYaw();
					disturbedAirYaw[0] = true;
					disturbedTick[0] = context.getTick();
				} else if (disturbedAirYaw[0] && !named.isOnGround()
						&& context.getTick() > disturbedTick[0]) {
					float turn = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(named.getYaw() - lastAirYaw[0]));
					context.assertTrue(turn <= 90.5F,
							"FIRST WRONG TRANSITION: airborne body yaw snapped beyond vanilla's bounded turn: " + turn);
					lastAirYaw[0] = named.getYaw();
					Vec3d destination = Vec3d.ofBottomCenter(farLanding);
					float desiredYaw = (float) (net.minecraft.util.math.MathHelper.atan2(
							destination.z - pos.z, destination.x - pos.x) * 180.0D / Math.PI) - 90.0F;
					correctedAirYaw[0] |= Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(
							desiredYaw - named.getYaw())) < 70.0F;
				}
				if (secondLift[0] && named.isOnGround() && pos.x >= 14.0D
						&& pos.x <= 19.0D && Math.abs(pos.y - 8.0D) < 0.25D) {
					secondLanding[0] = true;
					context.assertTrue(disturbedAirYaw[0] && correctedAirYaw[0],
							"FIRST WRONG TRANSITION: Named did not physically correct disturbed yaw before touchdown");
				}
			}

			if (secondLanding[0] && named.isOnGround() && pos.x >= 16.0D
					&& CrossedNavigationHelper.isReadyForMelee(named, player)) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 350L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: physical air steering and chained landings never completed: "
						+ traversal.getDebugSummary() + " pos=" + pos + " firstLift=" + firstLift[0]
						+ " firstLanding=" + firstLanding[0] + " secondLift=" + secondLift[0]
						+ " disturbed=" + disturbedAirYaw[0] + " corrected=" + correctedAirYaw[0]
						+ " secondLanding=" + secondLanding[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_2c_jump_climb_continuation",
			tickLimit = 380, required = true)
	public void namedPhase2CWalksJumpsClimbsTopsOutAndContinuesOnCanopy(TestContext context) {
		elevatedVoidArena(context);
		// Low runway -> real unsupported gap -> lower landing -> tagged trunk ->
		// supported high walkway. The player is several cells beyond the climb top.
		for (int x = 2; x <= 10; x++) {
			if (x == 6 || x == 7) { continue; }
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int y = 8; y <= 11; y++) {
			context.setBlockState(new BlockPos(11, y, 7), Blocks.OAK_LOG);
		}
		for (int x = 11; x <= 18; x++) {
			context.setBlockState(new BlockPos(x, 11, 7), persistentLeaves());
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(17, 12, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		boolean[] walkedLower = {false};
		boolean[] jumpedGap = {false};
		boolean[] landedLower = {false};
		boolean[] climbedTrunk = {false};
		boolean[] toppedOut = {false};
		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && pos.y >= 7.45D,
					"FIRST WRONG TRANSITION: mixed route fell to the lower floor: " + pos);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
						"natural jump, tagged climb and canopy route must not modify terrain: " + traversal.getDebugSummary());
			walkedLower[0] |= named.isOnGround() && pos.x >= 4.0D && pos.x < 6.0D;
			if (!landedLower[0]) {
				jumpedGap[0] |= walkedLower[0] && !named.isOnGround() && pos.y > 8.15D
						&& pos.x >= 4.0D && pos.x <= 8.5D;
				landedLower[0] |= jumpedGap[0] && named.isOnGround()
						&& pos.x >= 8.0D && pos.x <= 10.9D && Math.abs(pos.y - 8.0D) < 0.25D;
			} else {
				climbedTrunk[0] |= !named.isOnGround() && pos.y >= 9.3D
						&& pos.x >= 9.5D && pos.x <= 12.5D;
				toppedOut[0] |= climbedTrunk[0] && named.isOnGround()
						&& pos.y >= 11.85D && pos.x >= 10.5D && pos.x <= 12.5D;
			}
			if (toppedOut[0] && named.isOnGround() && pos.y >= 11.85D
					&& pos.x >= 15.0D && CrossedNavigationHelper.isReadyForMelee(named, player)) {
				context.assertTrue(traversal.getV3RouteStarts() > 0,
						"Phase 2C must actually select a Crossed-owned climb-capable A* route; searches="
								+ traversal.getV3Searches());
				context.assertTrue(traversal.getV3JumpClimbRouteStarts() > 0,
						"Phase 2C must plan a jump and climb in one complete A* route; starts="
								+ traversal.getV3RouteStarts() + " searches=" + traversal.getV3Searches());
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 360L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: walk, physical jump, tagged climb, top-out and high walk must connect: "
						+ traversal.getDebugSummary() + " pos=" + pos + " walk=" + walkedLower[0]
						+ " jump=" + jumpedGap[0] + " landing=" + landedLower[0]
						+ " climb=" + climbedTrunk[0] + " top=" + toppedOut[0]);
			}
		});
	}

	private static NamedCrewCrossedEntity navigationV3TestPursuer(
			TestContext context, BlockPos spawn, net.minecraft.entity.player.PlayerEntity player) {
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		return named;
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_1b_walk_commitment",
			tickLimit = 85, required = true)
	public void namedPhase1BKeepsSafeGroundPathThroughSmallPlayerZigzags(TestContext context) {
		groundPursuitRunway(context, 7, false);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(20.5D, 2.0D, 7.5D)), 0.0F, 0.0F);
		player.setOnGround(true);
		NamedCrewCrossedEntity named = groundPursuitNamed(context, 3.5D, 7, false, player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		long[] initialProbes = {-1L};
		long[] stableProbes = {-1L};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			int targetZ = tick % 2L == 0L ? 7 : 8;
			player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(20.5D, 2.0D, targetZ + 0.5D)),
					0.0F, 0.0F);
			player.setOnGround(true);
			if (tick == 6L) {
				initialProbes[0] = traversal.getFreshProbeCount();
			}
			if (tick == 30L) {
				stableProbes[0] = traversal.getFreshProbeCount() - initialProbes[0];
				context.assertTrue(initialProbes[0] > 0L && stableProbes[0] <= 5L,
						"FIRST WRONG TRANSITION: harmless one-block zigzag restarted fresh path search "
								+ stableProbes[0] + " times in 24 ticks: " + traversal.getDebugSummary());
				context.assertTrue(context.getRelative(named.getPos()).x > 6.0D,
						"retained walking route still needs to advance toward the player");
				context.assertTrue(traversal.getAutonomousParkourStarts() == 0
							&& traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
						"safe ground pursuit must not jump or mutate terrain");
				named.discard(); player.discard(); context.complete();
			}
		});
	}

	private static void phase1AGapWithCompleteWalkaround(TestContext context) {
		// Phase 1C retains this safe detour as the required fallback for an obstructed jump.
		// Two missing support cells face a genuine connected U-shaped ground walk via z=13.
		for (int x = 2; x <= 11; x++) {
			for (int z = 4; z <= 13; z++) {
				if ((x == 6 || x == 7) && z < 13) {
					continue;
				}
				context.setBlockState(new BlockPos(x, 7, z), Blocks.BEDROCK);
			}
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_1c_climb_detour",
			tickLimit = 250, required = true)
	public void namedPhase1CClimbsDirectlyInsteadOfFollowingVeryLongCompleteWalk(TestContext context) {
		// At x=5 a tagged trunk offers a real three-block climb to the player's stand.
		// A physically connected long ground/ramp/roof detour makes vanilla *complete*,
		// but taking it rather than climbing locally is needless route-cost blindness.
		for (int x = 3; x <= 13; x++) {
			for (int z = 6; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 7, z), Blocks.BEDROCK);
			}
		}
		for (int y = 8; y <= 10; y++) {
			context.setBlockState(new BlockPos(5, y, 7), Blocks.OAK_LOG);
		}
		context.setBlockState(new BlockPos(11, 8, 7), Blocks.BEDROCK);
		context.setBlockState(new BlockPos(12, 9, 7), Blocks.BEDROCK);
		context.setBlockState(new BlockPos(13, 10, 7), Blocks.BEDROCK);
		for (int x = 5; x <= 13; x++) {
			context.setBlockState(new BlockPos(x, 10, 6), Blocks.BEDROCK);
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(5, 11, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 8, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		Path walk = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
		context.assertTrue(walk != null && walk.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(named, walk, named.getMaximumPlannedDrop())
				&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(named, walk, player)
				&& walk.getLength() >= 12,
				"fixture requires a long, safe, physically connected vanilla detour; got "
						+ (walk == null ? "null" : walk.getLength() + " reaches=" + walk.reachesTarget()
								+ " end=" + walk.getEnd().getBlockPos()));
		int startingBudget = named.getBuildBlocksAvailable();
		boolean[] climbed = {false};
		context.runAtEveryTick(() -> {
			Vec3d pos = context.getRelative(named.getPos());
			climbed[0] |= pos.y > 9.0D && pos.x < 7.0D;
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& named.getBuildBlocksAvailable() == startingBudget,
					"certified natural climb and connected safe walk must not mutate blocks");
			if (climbed[0] && named.isOnGround() && pos.y >= 10.8D && pos.x >= 4.65D && pos.x <= 6.0D) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() >= 225L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: long safe walk overrode the certified local climb: "
						+ traversal.getDebugSummary() + " pos=" + pos + " climbed=" + climbed[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_1a_blocked_jump",
			tickLimit = 240, required = true)
	public void namedPhase1AUsesSafeDetourWhenShortcutHasBlockedArc(TestContext context) {
		phase1AGapWithCompleteWalkaround(context);
		// Roof every jumpable lane, not just the central three cells: Phase 2
		// A* can discover side takeoffs that the older direct-jump probe ignored.
		// The exterior U-shaped ground detour at z=13 stays physically open.
		for (int x = 6; x <= 7; x++) {
			for (int z = 4; z <= 12; z++) {
				context.setBlockState(new BlockPos(x, 10, z), Blocks.BEDROCK);
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(8, 8, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 8, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		Path complete = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
		context.assertTrue(complete != null && complete.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(named, complete, 3),
				"blocked shortcut fixture must still have a safe complete walking route");
		int budget = named.getBuildBlocksAvailable();
		boolean[] usedDetour = {false};
		context.runAtEveryTick(() -> {
			Vec3d position = context.getRelative(named.getPos());
			usedDetour[0] |= position.z >= 12.0D;
			context.assertTrue(traversal.getAutonomousParkourStarts() == 0,
					"a blocked real jump arc must never be committed: " + position);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
						"walking around a blocked shortcut must not consume terrain budget");
			if (usedDetour[0] && CrossedNavigationHelper.isReadyForMelee(named, player)) {
				named.discard(); player.discard(); context.complete();
				return;
			}
			if (context.getTick() == 225L) {
				context.throwGameTestException("the obstructed shortcut should lead to a complete physical detour: "
						+ traversal.getDebugSummary() + " pos=" + position + " detour=" + usedDetour[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_open_quartz_trough_detour", tickLimit = 140)
	public void openEndedQuartzTroughUsesCompleteVanillaDetourForMovingSurvivalPlayer(TestContext context) {
		// Three quartz walls make the direct route look obstructed. The open east end
		// remains body-clear, flat and connected to both positions of the live player.
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
			}
		}
		Map<BlockPos, BlockState> quartz = new HashMap<>();
		for (int x = 4; x <= 11; x++) {
			for (int y = 2; y <= 5; y++) {
				for (int z : List.of(5, 9)) {
					BlockPos wall = new BlockPos(x, y, z);
					context.setBlockState(wall, Blocks.QUARTZ_BLOCK);
					quartz.put(wall, Blocks.QUARTZ_BLOCK.getDefaultState());
				}
			}
		}
		for (int z = 6; z <= 8; z++) {
			for (int y = 2; y <= 5; y++) {
				BlockPos wall = new BlockPos(4, y, z);
				context.setBlockState(wall, Blocks.QUARTZ_BLOCK);
				quartz.put(wall, Blocks.QUARTZ_BLOCK.getDefaultState());
			}
		}
		for (int x : List.of(0, 15, 31)) {
			for (int z : List.of(0, 15)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(7, 2, 11))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(7, 2, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		context.assertTrue(named.isValidLiveTarget(player) && named.getTarget() == player
				&& !named.canSee(player), "fixture requires a valid survival target hidden behind breakable quartz");
		BlockPos directWall = context.getAbsolutePos(new BlockPos(7, 2, 9));
		context.assertTrue(com.branrod.crossednomad.util.CrossedWorldModificationPolicy.canBreak(
				context.getWorld(), directWall, named), "the direct quartz wall must be legally breakable");
		Path initial = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
		context.assertTrue(initial != null && initial.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(named, initial, 3)
				&& passesQuartzTroughMouth(context, initial),
				"fresh vanilla must prove a safe complete exterior route around the open end before any movement");
		boolean[] installedCompleteDetour = {false};
		boolean[] physicallyUsedMouth = {false};
		int[] playerMoves = {0};
		context.runAtEveryTick(() -> {
			// Two genuine survival-player position changes exercise pursuit drift without
			// teleporting every tick and repeatedly restarting the normal navigator.
			if (context.getTick() == 12L || context.getTick() == 24L) {
				BlockPos destination = new BlockPos(playerMoves[0]++ == 0 ? 8 : 7, 2, 11);
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(destination)), 0, 0);
				Path moved = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
				context.assertTrue(moved != null && moved.reachesTarget()
						&& CrossedNavigationHelper.isEntireTerrainSafePath(named, moved, 3)
						&& passesQuartzTroughMouth(context, moved),
						"the moving player's new position must still admit a safe complete vanilla exterior detour");
			}
			context.assertTrue(named.isValidLiveTarget(player), "moving survival player stays a valid live target");
			context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive()
					&& traversal.getBreachStarts() == 0 && !traversal.hasPendingConstruction()
					&& !traversal.isConstructionActive() && traversal.getConstructionStarts() == 0,
					"safe complete quartz-trough detour must never queue or start any world mutation: "
							+ traversal.getDebugSummary());
			context.assertEquals(named.getBuildBlocksAvailable(), budget,
					"using the open end must preserve the construction budget");
			quartz.forEach((pos, expected) -> context.assertEquals(context.getBlockState(pos), expected,
					"vanilla detour must leave every quartz obstruction untouched: " + pos));
			Path installed = named.getNavigation().getCurrentPath();
			installedCompleteDetour[0] |= installed != null && installed.reachesTarget()
					&& passesQuartzTroughMouth(context, installed)
					&& CrossedNavigationHelper.isEntireTerrainSafePath(named, installed, 3);
			BlockPos actor = named.getBlockPos();
			physicallyUsedMouth[0] |= actor.getX() >= context.getAbsolutePos(new BlockPos(12, 2, 7)).getX()
					&& actor.getZ() >= context.getAbsolutePos(new BlockPos(12, 2, 6)).getZ()
					&& actor.getZ() <= context.getAbsolutePos(new BlockPos(12, 2, 10)).getZ();
			if (context.getTick() == 90L) {
				context.assertTrue(playerMoves[0] == 2 && installedCompleteDetour[0] && physicallyUsedMouth[0]
						&& traversal.getFreshProbeCount() > 0L,
						"natural scheduling must install a complete vanilla route and physically traverse the open mouth "
								+ "while the survival player moves: " + traversal.getDebugSummary()
								+ " position=" + named.getBlockPos());
				named.discard(); player.discard(); context.complete();
			}
		});
	}

	private static boolean passesQuartzTroughMouth(TestContext context, Path path) {
		if (path == null) { return false; }
		BlockPos opening = context.getAbsolutePos(new BlockPos(12, 2, 7));
		for (int i = 0; i < path.getLength(); i++) {
			BlockPos node = path.getNode(i).getBlockPos();
			if (node.getX() >= opening.getX() && node.getZ() >= opening.getZ() - 1
					&& node.getZ() <= opening.getZ() + 3 && node.getY() == opening.getY()) {
				return true;
			}
		}
		return false;
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_reopen", tickLimit = 200)
	public void confirmedObstructionRetiresWhenAnOpeningAppears(TestContext context) {
		arena(context);
		wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		boolean[] confirmed = {false};
		boolean[] retired = {false};
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (context.getTick() < 50L) {
				confirmed[0] |= traversal.isEscalationConfirmed();
				context.assertTrue(!traversal.hasArrived(), "close solid wall must not count as arrival");
			}
			if (context.getTick() == 50L) {
				context.assertTrue(confirmed[0], "sealed obstruction must produce confirmed need");
				context.setBlockState(new BlockPos(4, 2, 3), Blocks.AIR);
				context.setBlockState(new BlockPos(4, 3, 3), Blocks.AIR);
			}
			if (context.getTick() > 60L) {
				context.assertTrue(!traversal.isEscalationConfirmed(), "fresh natural path must retire pending terrain need");
				if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
					context.assertTrue(retired[0], "retirement must leave natural navigation running");
					hunter.discard(); target.discard(); context.complete();
				}
			}
			if (context.getTick() > 50L) {
				retired[0] |= !hunter.getNavigation().isIdle();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_transient", tickLimit = 100)
	public void temporaryFailureDoesNotConfirmTerrainNeed(TestContext context) {
		arena(context);
		wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		hunter.setAiDisabled(true);
		traversal.start(); traversal.tick();
		context.assertEquals(traversal.getFreshProbeCount(), 1L, "first failure must be an actual fresh probe");
		context.assertTrue(!traversal.isEscalationConfirmed(), "one failure never authorizes escalation");
		context.assertTrue(!traversal.hasPendingConstruction() && traversal.getConstructionStarts() == 0
				&& !traversal.hasPendingBreach() && traversal.getBreachStarts() == 0,
				"one failure must not plan or start construction");
		context.setBlockState(new BlockPos(4, 2, 3), Blocks.AIR);
		context.setBlockState(new BlockPos(4, 3, 3), Blocks.AIR);
		context.runAtEveryTick(() -> {
			traversal.tick();
			context.assertTrue(!traversal.isEscalationConfirmed(), "temporary closure must never confirm terrain need: " + traversal.getDebugSummary()
					+ " ground=" + hunter.isOnGround() + " pos=" + hunter.getPos());
			context.assertTrue(!traversal.hasPendingConstruction() && traversal.getConstructionStarts() == 0
				&& !traversal.hasPendingBreach() && traversal.getBreachStarts() == 0,
					"temporary failures must never start construction");
			if (traversal.getFreshProbeCount() >= 2L) {
				context.assertTrue(!hunter.getNavigation().isIdle(), "freshly open route must start immediately");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_exact", tickLimit = 240)
	public void sealedObstructionReceivesOnlyBodySizedBreach(TestContext context) {
		arena(context);
		wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		Map<BlockPos, BlockState> before = snapshot(context);
		int budget = hunter.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (traversal.hasPendingBreach()) {
				context.assertTrue(hunter.isTerrainAccessActive(), "queued V2 breach must report active terrain access");
				context.assertTrue(hunter.isTerrainAccessActiveFor(target), "queued V2 breach must retain its live target");
			}
			if (traversal.isBreachActive()) {
				context.assertTrue(hunter.isTerrainModificationActive(), "active V2 breach must report active terrain modification");
			}
			int removed = 0;
			for (var entry : before.entrySet()) {
				BlockState current = context.getBlockState(entry.getKey());
				if (!current.equals(entry.getValue())) {
					BlockPos pos = entry.getKey();
					context.assertTrue(pos.getX() == 4 && pos.getZ() == 3
							&& (pos.getY() == 2 || pos.getY() == 3) && current.isAir(),
							"breach must remove only the exact two-cell aperture: " + pos);
					removed++;
				}
			}
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "breach cannot spend placement budget");
			if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
				context.assertEquals(removed, 2, "sealed wall needs both body cells removed");
				context.assertTrue(traversal.getBreachStarts() >= 2, "each block requires a new exact task");
				context.assertTrue(!traversal.hasPendingBreach(), "natural route retires exact work");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_future", tickLimit = 100)
	public void futureBreakRetiresWithoutTakingApproachOwnership(TestContext context) {
		arena(context); wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
			HunterCrossedEntity hunter = hunter(context, target);
			hunter.setAiDisabled(true);
			hunter.getNavigation().setRangeMultiplier(0.0F);
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start();
		boolean[] opened = {false};
		context.runAtEveryTick(() -> {
			traversal.tick();
				if (!opened[0] && traversal.hasPendingBreach()) {
					context.assertTrue(!traversal.isBreachActive() && traversal.getBreachStarts() == 0,
							"future break cannot own movement or begin away from its exact source");
					hunter.getNavigation().setRangeMultiplier(1.0F);
				context.setBlockState(new BlockPos(4, 2, 5), Blocks.AIR);
				context.setBlockState(new BlockPos(4, 3, 5), Blocks.AIR);
				opened[0] = true;
			} else if (opened[0] && !traversal.hasPendingBreach()) {
				context.assertTrue(!hunter.getNavigation().isIdle(), "retirement must install the fresh natural detour");
				context.assertEquals(traversal.getBreachStarts(), 0, "queued break never starts");
				context.assertTrue(context.getBlockState(new BlockPos(4, 2, 3)).isOf(Blocks.DIRT)
						&& context.getBlockState(new BlockPos(4, 3, 3)).isOf(Blocks.DIRT), "queued obstruction remains intact");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_cancel", tickLimit = 240)
	public void lostClaimAndIllegalStateCancelBreachBeforeMutation(TestContext context) {
		arena(context); wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int[] stage = {0};
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (activeExactClaim(traversal, hunter, true) == null) { return; }
			if (stage[0] == 0) {
				com.branrod.crossednomad.util.CrossedTerrainCoordinator.release(hunter);
			} else {
				context.setBlockState(new BlockPos(4, 2, 3), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(4, 3, 3), Blocks.BEDROCK);
			}
			hunter.setOnGround(false);
			traversal.tick();
			context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive(), "stale work cancels before probe admission");
			context.assertTrue(!context.getBlockState(new BlockPos(4, 2, 3)).isAir()
					&& !context.getBlockState(new BlockPos(4, 3, 3)).isAir(), "cancelled windup cannot remove either aperture cell");
			hunter.setOnGround(true);
			if (++stage[0] == 2) { hunter.discard(); target.discard(); context.complete(); }
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_resume", tickLimit = 150)
	public void activeBreachRetiresOnFreshNaturalDetour(TestContext context) {
		arena(context); wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		boolean[] opened = {false};
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (!opened[0] && traversal.isBreachActive()) {
				context.setBlockState(new BlockPos(4, 2, 5), Blocks.AIR);
				context.setBlockState(new BlockPos(4, 3, 5), Blocks.AIR);
				opened[0] = true;
			} else if (opened[0] && !traversal.hasPendingBreach()) {
				context.assertTrue(!hunter.getNavigation().isIdle(), "fresh detour must remain active after windup cancellation");
				context.assertTrue(context.getBlockState(new BlockPos(4, 2, 3)).isOf(Blocks.DIRT)
						&& context.getBlockState(new BlockPos(4, 3, 3)).isOf(Blocks.DIRT), "interrupted break never commits");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_breach_continuity", tickLimit = 240)
	public void nearbyEditAndSameTargetMotionPreserveBreachUntilExitOpens(TestContext context) {
		arena(context); wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos originalFeet = new BlockPos(4, 2, 3);
		BlockPos originalHead = originalFeet.up();
		BlockPos decoration = new BlockPos(3, 4, 4);
		context.assertTrue(context.getBlockState(decoration).isAir(), "nearby test cell must start empty");
		int[] stage = {0};
		long[] activeSince = {-1L};
		int[] starts = {-1};
		int[] windup = {-1};
		BlockPos[] claimedBlock = {null};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				if (claim == null) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(originalFeet))
						|| claim.actionBlock().equals(context.getAbsolutePos(originalHead)),
						"continuity fixture requires the exact obstruction to be one of the two sealed aperture cells");
				if (activeSince[0] < 0L) { activeSince[0] = context.getTick(); return; }
				if (context.getTick() - activeSince[0] < 8L) { return; }
				starts[0] = traversal.getBreachStarts();
				claimedBlock[0] = claim.actionBlock();
				windup[0] = traversal.getActiveBreakWindupTicks();
				context.assertTrue(windup[0] > 0, "continuity requires a real break windup before disturbances");
				hunter.setAiDisabled(true);
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(5, 2, 4))), 0, 0);
				traversal.tick();
				context.assertTrue(traversal.isBreachActive() && traversal.hasPendingBreach(),
						"a one-cell move on the same blocked side must not restart the active exact break");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "target motion must not restart the executor");
				ExactClaim movedClaim = activeExactClaim(traversal, hunter, true);
				context.assertTrue(movedClaim != null, "original exact claim must survive bounded target motion");
				context.assertEquals(movedClaim.actionBlock(), claimedBlock[0],
						"target motion must retain the original exact obstruction");
				context.assertTrue(traversal.getActiveBreakWindupTicks() >= windup[0],
						"target motion must not reset accumulated break windup");
				windup[0] = traversal.getActiveBreakWindupTicks();
				stage[0] = 1;
				return;
			}
			traversal.tick();
			if (stage[0] == 1) {
				context.setBlockState(decoration, Blocks.DIRT);
				traversal.tick();
				context.assertTrue(traversal.isBreachActive() && traversal.hasPendingBreach(),
						"irrelevant nearby placement must preserve active break progress");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "nearby placement must not restart executor");
				ExactClaim editedClaim = activeExactClaim(traversal, hunter, true);
				context.assertTrue(editedClaim != null, "original exact claim must survive irrelevant nearby placement");
				context.assertEquals(editedClaim.actionBlock(), claimedBlock[0],
						"nearby placement must retain the original exact obstruction");
				context.assertTrue(traversal.getActiveBreakWindupTicks() >= windup[0],
						"nearby placement must not reset accumulated break windup");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalHead).isOf(Blocks.DIRT), "no premature wall mutation");
				stage[0] = 2;
				return;
			}
			if (stage[0] == 2) {
				context.setBlockState(new BlockPos(4, 2, 5), Blocks.AIR);
				context.setBlockState(new BlockPos(4, 3, 5), Blocks.AIR);
				stage[0] = 3;
				traversal.tick();
			}
			if (stage[0] == 3 && !traversal.hasPendingBreach()) {
				context.assertTrue(!traversal.isBreachActive(), "the newly opened exit must retire break windup");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "opening an exit must not restart the obsolete break");
				context.assertTrue(!hunter.getNavigation().isIdle(), "fresh vanilla navigation must take the open exit");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalHead).isOf(Blocks.DIRT), "open exit must prevent obsolete wall damage");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_distant_breach_continuity", tickLimit = 280)
	public void trappedBreacherKeepsStartedEntranceAcrossDistantMotionButUsesOpenedExit(TestContext context) {
		verifyDistantBreachContinuity(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_open_roof_distant_breach", tickLimit = 280)
	public void openRoofTrappedBreacherKeepsBreakingWhenTargetMovesAway(TestContext context) {
		verifyDistantBreachContinuity(context, true);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_open_roof_new_climb_exit", tickLimit = 280)
	public void aNewClimbableExitMustRetireAnOpenRoofBreach(TestContext context) {
		prepareDistantBreachArena(context, true);
		for (int x = 3; x <= 7; x++) {
			for (int z = 5; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 5, z), Blocks.AIR);
			}
		}
		VillagerEntity target = target(context, new BlockPos(12, 2, 7));
		HunterCrossedEntity hunter = distantBreachHunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos entrance = new BlockPos(8, 2, 7);
		BlockPos farTarget = new BlockPos(30, 2, 7);
		BlockPos exterior = new BlockPos(9, 2, 7);
		long[] admittedAt = {-1L};
		long[] stepPlacedAt = {-1L};
		int[] starts = {-1};
		int[] windup = {-1};
		BlockPos[] originalClaim = {null};
		context.runAtEveryTick(() -> {
			if (admittedAt[0] < 0L) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(entrance))
						|| claim.actionBlock().equals(context.getAbsolutePos(entrance.up())),
						"climb fixture must start an exact break of the intended entrance");
				admittedAt[0] = context.getTick();
				starts[0] = traversal.getBreachStarts();
				windup[0] = traversal.getActiveBreakWindupTicks();
				originalClaim[0] = claim.actionBlock();
				return;
			}
			if (stepPlacedAt[0] < 0L) {
				if (context.getTick() - admittedAt[0] < 8L) {
					assertSameDistantBreach(context, traversal, hunter, target, originalClaim[0], starts[0], windup[0],
							"baseline before a climbing exit exists");
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				assertBeyondDistantBreachRange(context, hunter, farTarget);
				hunter.setAiDisabled(true);
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(farTarget)), 0, 0);
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target, originalClaim[0], starts[0], windup[0],
						"far movement before constructing a climbable exit");
				windup[0] = traversal.getActiveBreakWindupTicks();
				// Three one-block ascents reach the unchanged four-high shell. An
				// outside landing makes the descent safe (three blocks, not four).
				// No original wall or claimed obstruction cell is modified.
				context.setBlockState(new BlockPos(5, 2, 9), Blocks.BEDROCK);
				for (int y = 2; y <= 3; y++) {
					context.setBlockState(new BlockPos(6, y, 9), Blocks.BEDROCK);
				}
				for (int y = 2; y <= 4; y++) {
					context.setBlockState(new BlockPos(7, y, 9), Blocks.BEDROCK);
				}
				context.setBlockState(new BlockPos(9, 2, 9), Blocks.BEDROCK);
				// Vanilla may descend diagonally from the z=9 wall top toward z=8;
				// that neighbor needs the same landing to avoid a four-block fall.
				context.setBlockState(new BlockPos(9, 2, 8), Blocks.BEDROCK);
				Path available = CrossedNaturalPathProbe.findFreshPathTo(hunter, context.getAbsolutePos(exterior), 0);
				boolean safe = available != null && CrossedNavigationHelper.isEntireTerrainSafePath(
						hunter, available, PressureSettings.getTerrainMaxSafeDrop());
				context.assertTrue(available != null && available.reachesTarget()
						&& safe,
						"constructed climb must provide a genuinely safe vanilla route to the original exterior stand; path="
								+ (available == null ? "null" : "end=" + available.getEnd().getBlockPos()
										+ ", reached=" + available.reachesTarget() + ", safe=" + safe
										+ ", nodes=" + java.util.stream.IntStream.range(0, available.getLength())
												.mapToObj(i -> available.getNode(i).getBlockPos().toString()).toList()));
				stepPlacedAt[0] = context.getTick();
				return;
			}
			long beforeProbe = traversal.getFreshProbeCount();
			traversal.tick();
			if (traversal.hasPendingBreach()) {
				assertSameDistantBreach(context, traversal, hunter, target, originalClaim[0], starts[0], windup[0],
						"climbing exit awaiting budgeted fresh probe");
				context.assertTrue(traversal.getFreshProbeCount() == beforeProbe
						&& context.getTick() - stepPlacedAt[0] < 8L,
						"a newly walkable climb cannot preserve an obsolete break after an admitted probe");
				windup[0] = traversal.getActiveBreakWindupTicks();
				return;
			}
			context.assertTrue(!traversal.isBreachActive() && traversal.getBreachStarts() == starts[0]
						&& !com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
							hunter, originalClaim[0], context.getAbsolutePos(new BlockPos(7, 2, 7)))
						&& context.getWorld().getBlockState(originalClaim[0]).isOf(Blocks.DIRT)
						&& !hunter.getNavigation().isIdle(),
						"new safe climb releases old claim and uses vanilla without damaging the original entrance");
			hunter.discard(); target.discard(); context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_low_lip_roof_break_continuity", tickLimit = 240, required = true)
	public void lowLipWithTakeoffRoofKeepsExactBreakOnlyWhileVanillaActuallyFails(TestContext context) {
		// The filmed cage has one interior stand, a one-high front lip and an
		// overhead block directly above takeoff. The front head/roof cells are air.
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
			}
		}
		for (int y = 2; y <= 3; y++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(4, y, z), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(5, y, 6), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(5, y, 8), Blocks.BEDROCK);
		}
		BlockPos source = new BlockPos(5, 2, 7);
		BlockPos lip = new BlockPos(6, 2, 7);
		BlockPos sideExit = new BlockPos(5, 2, 6);
		context.setBlockState(source, Blocks.AIR);
		context.setBlockState(source.up(), Blocks.AIR);
		context.setBlockState(source.up(2), Blocks.BEDROCK);
		context.setBlockState(lip, Blocks.DIRT);
		context.setBlockState(lip.up(), Blocks.AIR);
		context.setBlockState(lip.up(2), Blocks.AIR);
		for (int x : List.of(0, 15, 31)) {
			for (int z : List.of(0, 15)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(10, 2, 7))), 0, 0);
		player.setInvulnerable(true);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, source);
		GameTestEntityAccess.restoreDefaultGoals(hunter);
		hunter.setPersistent();
		hunter.setOnGround(true);
		hunter.refreshBuildBlockBudget();
		hunter.setTarget(player);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos absoluteSource = context.getAbsolutePos(source);
		BlockPos absoluteLip = context.getAbsolutePos(lip);
		context.assertTrue(hunter.getTarget() == player && hunter.isValidLiveTarget(player)
				&& !player.isCreative() && !player.isSpectator(),
				"the original pursuit must have a valid live survival player");
		context.assertTrue(context.getBlockState(lip).isOf(Blocks.DIRT)
				&& context.getBlockState(lip.up()).isAir() && context.getBlockState(lip.up(2)).isAir()
				&& context.getBlockState(source.up(2)).isOf(Blocks.BEDROCK),
				"fixture must preserve the exact one-high lip and actor takeoff roof");
		Path initial = CrossedNaturalPathProbe.findFreshPathTo(hunter, player, 1);
		boolean initialUsable = initial != null && initial.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(hunter, initial, PressureSettings.getTerrainMaxSafeDrop())
				&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(hunter, initial, player);
		context.assertTrue(!initialUsable,
				"baseline MUST have a genuinely FAILED fresh vanilla route before expecting any lip break; path="
						+ (initial == null ? "null" : "reached=" + initial.reachesTarget()
								+ " end=" + (initial.getEnd() == null ? "null" : initial.getEnd().getBlockPos())));
		int[] stage = {0};
		long[] activeSince = {-1L};
		long[] admittedAfterMove = {-1L};
		long[] admittedAfterExit = {-1L};
		long[] observedProbeCount = {traversal.getFreshProbeCount()};
		int[] starts = {-1};
		int[] previousWindup = {-1};
		context.runAtEveryTick(() -> {
			long freshCount = traversal.getFreshProbeCount();
			if (freshCount > observedProbeCount[0] && !traversal.isBreachActive() && stage[0] == 0) {
				context.assertTrue(traversal.getDebugSummary().contains("probe=FAILED"),
						"admitted goal probe must actually FAIL before terrain work: " + traversal.getDebugSummary());
			}
			observedProbeCount[0] = freshCount;
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				if (activeSince[0] < 0L
						&& (claim == null || traversal.getActiveBreakWindupTicks() <= 0)) { return; }
				context.assertTrue(claim != null && claim.actionBlock().equals(absoluteLip)
						&& claim.reservationCell().equals(absoluteSource)
						&& hunter.getBlockPos().equals(absoluteSource)
						&& Math.pow(hunter.getX() - absoluteSource.getX() - 0.5D, 2)
								+ Math.pow(hunter.getZ() - absoluteSource.getZ() - 0.5D, 2) <= 0.25D,
						"natural traversal must own the exact lip from its actual centered source");
				context.assertTrue(hunter.getTarget() == player && hunter.isValidLiveTarget(player)
						&& traversal.getFreshProbeCount() >= 2L && traversal.isEscalationConfirmed(),
						"exact BREAK requires the same live pursuit and confirmed fresh FAILED probes");
				if (activeSince[0] < 0L) {
					activeSince[0] = context.getTick();
					starts[0] = traversal.getBreachStarts();
					previousWindup[0] = traversal.getActiveBreakWindupTicks();
					context.assertTrue(starts[0] == 1 && previousWindup[0] > 0,
							"first genuine exact break must begin once and accumulate windup");
					return;
				}
				context.assertTrue(traversal.getBreachStarts() == starts[0]
						&& traversal.getActiveBreakWindupTicks() >= previousWindup[0],
						"eight baseline ticks must retain original breaker and increasing windup");
				previousWindup[0] = traversal.getActiveBreakWindupTicks();
				if (context.getTick() - activeSince[0] < 8L) { return; }
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(30, 2, 7))), 0, 0);
				context.assertTrue(hunter.getTarget() == player && hunter.isValidLiveTarget(player),
						"far movement must retain the identical valid live player identity");
				Path moved = CrossedNaturalPathProbe.findFreshPathTo(hunter, player, 1);
				boolean movedUsable = moved != null && moved.reachesTarget()
						&& CrossedNavigationHelper.isEntireTerrainSafePath(hunter, moved, PressureSettings.getTerrainMaxSafeDrop())
						&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(hunter, moved, player);
				context.assertTrue(!movedUsable,
						"far target must ALSO produce a genuine fresh FAILED route before claiming illegal reset");
				admittedAfterMove[0] = freshCount;
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				context.assertTrue(hunter.getTarget() == player && hunter.isValidLiveTarget(player)
						&& claim != null && claim.actionBlock().equals(absoluteLip)
						&& claim.reservationCell().equals(absoluteSource)
						&& traversal.getBreachStarts() == starts[0]
						&& traversal.getActiveBreakWindupTicks() >= previousWindup[0],
						"same-target far drift with FAILED vanilla path must preserve exact lip claim and windup: "
								+ traversal.getDebugSummary());
				previousWindup[0] = traversal.getActiveBreakWindupTicks();
				if (freshCount <= admittedAfterMove[0]) { return; }
				// Opening a separate two-high side exit leaves the original cracked lip intact.
				context.setBlockState(sideExit, Blocks.AIR);
				context.setBlockState(sideExit.up(), Blocks.AIR);
				Path exit = CrossedNaturalPathProbe.findFreshPathTo(hunter, player, 1);
				context.assertTrue(exit != null && exit.reachesTarget()
						&& CrossedNavigationHelper.isEntireTerrainSafePath(hunter, exit, PressureSettings.getTerrainMaxSafeDrop())
						&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(hunter, exit, player),
						"opened two-high side exit must prove a genuinely safe complete vanilla route");
				admittedAfterExit[0] = freshCount;
				stage[0] = 2;
				return;
			}
			if (stage[0] == 2 && freshCount > admittedAfterExit[0]) {
				context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive()
						&& traversal.getBreachStarts() == starts[0]
						&& !com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
								hunter, absoluteLip, absoluteSource)
						&& context.getBlockState(lip).isOf(Blocks.DIRT)
						&& !hunter.getNavigation().isIdle(),
						"first admitted usable side-exit probe must retire obsolete lip break and preserve natural navigation");
				hunter.discard(); player.discard(); context.complete();
			}
		});
		context.runAtTick(190L, () -> context.assertTrue(stage[0] == 2,
				"natural Hunter never established and sustained legitimate cage lip breach: "
						+ traversal.getDebugSummary() + " stage=" + stage[0]));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_open_roof_real_player", tickLimit = 280)
	public void openRoofNamedCrewKeepsActualPlayerPursuitBreakAcrossMovement(TestContext context) {
		prepareDistantBreachArena(context, true);
		for (int x = 3; x <= 7; x++) {
			for (int z = 5; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 5, z), Blocks.AIR);
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(12, 2, 7))), 0, 0);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 7));
		named.setPersistent();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		BlockPos originalFeet = new BlockPos(8, 2, 7);
		BlockPos alternateFeet = new BlockPos(8, 2, 9);
		BlockPos farTarget = new BlockPos(30, 2, 7);
		int[] stage = {0};
		int[] starts = {-1};
		int[] windup = {-1};
		BlockPos[] claimed = {null};
		long[] since = {-1L};
		long[] exitOpened = {-1L};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, named, true);
				if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(originalFeet))
						|| claim.actionBlock().equals(context.getAbsolutePos(originalFeet.up())),
						"real Named Crew must claim the intended wall entrance");
				if (since[0] < 0L) {
					since[0] = context.getTick();
					starts[0] = traversal.getBreachStarts();
					claimed[0] = claim.actionBlock();
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				context.assertTrue(named.getTarget() == player && traversal.isBreachActive()
						&& traversal.getBreachStarts() == starts[0]
						&& claimed[0].equals(claim.actionBlock())
						&& traversal.getActiveBreakWindupTicks() >= windup[0],
						"real AI must preserve the original break throughout baseline windup");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (context.getTick() - since[0] < 8L) { return; }
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(14, 2, 9))), 0, 0);
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1 || stage[0] == 2) {
				ExactClaim claim = activeExactClaim(traversal, named, true);
				context.assertTrue(named.getTarget() == player && claim != null
						&& claimed[0].equals(claim.actionBlock())
						&& traversal.getBreachStarts() == starts[0]
						&& traversal.getActiveBreakWindupTicks() >= windup[0],
						"moving around and away must not reset a live Named Crew's exact breaking progress");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (stage[0] == 1) {
					player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(farTarget)), 0, 0);
					stage[0] = 2;
					return;
				}
				context.setBlockState(alternateFeet, Blocks.AIR);
				context.setBlockState(alternateFeet.up(), Blocks.AIR);
				exitOpened[0] = context.getTick();
				stage[0] = 3;
				return;
			}
			if (stage[0] == 3) {
				if (traversal.hasPendingBreach()) {
					context.assertTrue(traversal.getBreachStarts() == starts[0]
							&& traversal.getActiveBreakWindupTicks() >= windup[0]
							&& context.getTick() - exitOpened[0] < 8L,
							"until probe admission, opening an exit cannot restart or damage the old breach");
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				context.assertTrue(!traversal.isBreachActive() && traversal.getBreachStarts() == starts[0]
						&& context.getWorld().getBlockState(claimed[0]).isOf(Blocks.DIRT)
						&& !named.getNavigation().isIdle(),
						"real opened exit retires obsolete break without old wall damage and enables vanilla navigation");
				named.discard(); player.discard(); context.complete();
			}
		});
	}

	private static void verifyDistantBreachContinuity(TestContext context, boolean openRoof) {
		prepareDistantBreachArena(context, true);
		if (openRoof) {
			// The reported spruce trap has walls too tall to walk through but an open
			// roof. Empty sky is not a body-sized vanilla path out of the enclosure.
			for (int x = 3; x <= 7; x++) {
				for (int z = 5; z <= 9; z++) {
					context.setBlockState(new BlockPos(x, 5, z), Blocks.AIR);
				}
			}
		}
		VillagerEntity target = target(context, new BlockPos(12, 2, 7));
		HunterCrossedEntity hunter = distantBreachHunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos farSide = new BlockPos(30, 2, 7);
		BlockPos originalFeet = new BlockPos(8, 2, 7);
		BlockPos openedFeet = new BlockPos(8, 2, 9);
		BlockPos irrelevantEdit = new BlockPos(6, 4, 8);
		context.assertTrue(context.getBlockState(irrelevantEdit).isAir(), "irrelevant nearby cell starts empty inside the sealed chamber");
		context.assertTrue(context.getBlockState(openedFeet).isOf(Blocks.BEDROCK)
				&& context.getBlockState(openedFeet.up()).isOf(Blocks.BEDROCK), "alternate exit starts sealed at both body cells");
		int[] stage = {0};
		long[] activeSince = {-1L};
		int[] starts = {-1};
		int[] windup = {-1};
		int[] continuedTicks = {0};
		BlockPos[] claimedBlock = {null};
		long[] exitOpenedAt = {-1L};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				context.assertTrue(activeSince[0] < 0 || claim != null && traversal.getActiveBreakWindupTicks() > 0,
						"once observed, exact claim and initialized windup must survive all eight baseline ticks");
				if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(originalFeet))
						|| claim.actionBlock().equals(context.getAbsolutePos(originalFeet.up())),
						"sealed chamber offers exactly one legal two-high entrance");
				if (activeSince[0] < 0) {
					activeSince[0] = context.getTick();
					claimedBlock[0] = claim.actionBlock();
					starts[0] = traversal.getBreachStarts();
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				assertSameDistantBreach(context, traversal, hunter, target, claimedBlock[0], starts[0], windup[0],
						"eight-tick baseline windup");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (context.getTick() - activeSince[0] < 8) { return; }
				assertBeyondDistantBreachRange(context, hunter, farSide);
				hunter.setAiDisabled(true);
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(farSide)), 0, 0);
				traversal.tick();
				context.assertTrue(traversal.isBreachActive() && traversal.hasPendingBreach(),
						"same live target beyond vanilla navigation range must not reset a confined escape breach");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "distant motion must not restart the exact service");
				ExactClaim retained = activeExactClaim(traversal, hunter, true);
				context.assertTrue(retained != null, "distant movement must preserve the original claim");
				context.assertEquals(retained.actionBlock(), claimedBlock[0], "distant movement must preserve the exact obstruction");
				context.assertTrue(traversal.getActiveBreakWindupTicks() >= windup[0],
						"distant movement must preserve accumulated break progress");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT), "far movement cannot prematurely damage the entrance");
				windup[0] = traversal.getActiveBreakWindupTicks();
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1) {
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target, claimedBlock[0], starts[0], windup[0],
						"continuing beyond vanilla range");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (++continuedTicks[0] >= 3) { stage[0] = 2; }
				return;
			}
			if (stage[0] == 2) {
				context.setBlockState(irrelevantEdit, Blocks.DIRT);
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target, claimedBlock[0], starts[0], windup[0],
						"irrelevant chamber edit");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT), "irrelevant edit cannot damage the entrance");
				stage[0] = 3;
				return;
			}
			if (stage[0] == 3) {
					// The target is far beyond the original drift limit. A complete fresh
					// vanilla route to it outranks a local exit probe; otherwise the local
					// probe must find the now-opened escape. Either route must use that exit.
				assertBeyondDistantBreachRange(context, hunter, farSide);
					context.setBlockState(openedFeet, Blocks.AIR);
					context.setBlockState(openedFeet.up(), Blocks.AIR);
					exitOpenedAt[0] = context.getTick();
					stage[0] = 4;
			}
			if (stage[0] == 4) {
					long probes = traversal.getFreshProbeCount();
					traversal.tick();
					if (traversal.getFreshProbeCount() == probes) {
						assertSameDistantBreach(context, traversal, hunter, target, claimedBlock[0], starts[0], windup[0],
								"opened exit awaiting shared vanilla probe admission");
						context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
								&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT),
								"denied probe cannot damage the old entrance");
						context.assertTrue(context.getTick() - exitOpenedAt[0] < 8L,
								"opened exit must receive a fresh probe after bounded budget retry");
						windup[0] = traversal.getActiveBreakWindupTicks();
						return;
					}
					context.assertTrue(traversal.getFreshProbeCount() > probes,
						"opened exit must retire obsolete work on its first admitted fresh probe");
				context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive(),
						"a real opened exit must retire the old break despite retained distant target motion");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "obsolete breach must not restart");
				context.assertTrue(!com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
						hunter, claimedBlock[0], context.getAbsolutePos(new BlockPos(7, 2, 7))),
						"new safe exit releases the obsolete exact claim");
					Path exitPath = hunter.getNavigation().getCurrentPath();
					boolean crossesNewExit = false;
					if (exitPath != null) {
						for (int i = 0; i < exitPath.getLength(); i++) {
							crossesNewExit |= exitPath.getNode(i).getBlockPos().equals(context.getAbsolutePos(openedFeet));
						}
					}
					context.assertTrue(exitPath != null && !hunter.getNavigation().isIdle()
						&& exitPath.reachesTarget() && exitPath.getEnd() != null
						&& (exitPath.getEnd().getBlockPos().equals(context.getAbsolutePos(new BlockPos(9, 2, 9)))
								|| exitPath.getEnd().getBlockPos().isWithinDistance(target.getBlockPos(), 1.5D))
						&& crossesNewExit,
						"vanilla must immediately take the new exit, prioritizing a complete live-target route if one exists; actual end="
								+ (exitPath == null || exitPath.getEnd() == null ? "none" : exitPath.getEnd().getBlockPos()));
				context.assertTrue(context.getWorld().getBlockState(claimedBlock[0]).isOf(Blocks.DIRT),
						"opened natural exit prevents damage to the obsolete obstruction");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT), "both original aperture cells remain intact");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_cavity_is_not_exit", tickLimit = 280)
	public void openingASealedOuterWallPocketCannotRetireTheUsefulEntrance(TestContext context) {
		prepareDistantBreachArena(context, true);
		// At x=8,z=9 the inner wall has a one-block-deep two-high cavity behind it.
		// Its exterior side is separately sealed, while x=9,z=7 remains connected
		// to the target outside. Opening the inner wall is NOT a usable escape.
		for (int y = 2; y <= 4; y++) {
			context.setBlockState(new BlockPos(9, y, 8), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(9, y, 10), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(10, y, 9), Blocks.BEDROCK);
		}
		context.setBlockState(new BlockPos(9, 4, 9), Blocks.BEDROCK);
		VillagerEntity target = target(context, new BlockPos(12, 2, 7));
		HunterCrossedEntity hunter = distantBreachHunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos original = new BlockPos(8, 2, 7);
		BlockPos pocket = new BlockPos(8, 2, 9);
		BlockPos usableExit = new BlockPos(8, 2, 5);
		BlockPos farSide = new BlockPos(30, 2, 7);
		int[] stage = {0};
		long[] activeSince = {-1L};
		int[] starts = {-1};
		int[] windup = {-1};
		BlockPos[] claimed = {null};
		long[] exitOpenedAt = {-1L};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(original))
						|| claim.actionBlock().equals(context.getAbsolutePos(original.up())),
						"double-wall fixture must first claim the real original entrance");
				if (activeSince[0] < 0) { activeSince[0] = context.getTick(); return; }
				if (context.getTick() - activeSince[0] < 8) { return; }
				starts[0] = traversal.getBreachStarts();
				windup[0] = traversal.getActiveBreakWindupTicks();
				claimed[0] = claim.actionBlock();
				assertBeyondDistantBreachRange(context, hunter, farSide);
				hunter.setAiDisabled(true);
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(farSide)), 0, 0);
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target, claimed[0], starts[0], windup[0],
						"far target with a separate sealed cavity");
				windup[0] = traversal.getActiveBreakWindupTicks();
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1) {
				context.setBlockState(pocket, Blocks.AIR);
				context.setBlockState(pocket.up(), Blocks.AIR);
				context.assertTrue(context.getBlockState(new BlockPos(10, 2, 9)).isOf(Blocks.BEDROCK)
						&& context.getBlockState(new BlockPos(10, 3, 9)).isOf(Blocks.BEDROCK),
						"the opened cavity is still sealed away from exterior space");
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target, claimed[0], starts[0], windup[0],
						"body-sized opening into a dead-end cavity");
				context.assertTrue(context.getBlockState(original).isOf(Blocks.DIRT)
						&& context.getBlockState(original.up()).isOf(Blocks.DIRT),
						"dead-end pocket cannot prematurely damage the true entrance");
				stage[0] = 2;
				return;
			}
			if (stage[0] == 2) {
				context.setBlockState(usableExit, Blocks.AIR);
				context.setBlockState(usableExit.up(), Blocks.AIR);
				exitOpenedAt[0] = context.getTick();
				stage[0] = 3;
			}
			if (stage[0] == 3) {
				long probes = traversal.getFreshProbeCount();
				traversal.tick();
				if (traversal.getFreshProbeCount() == probes) {
					// A denied shared probe must retain the exact claim and leave blocks intact.
					assertSameDistantBreach(context, traversal, hunter, target, claimed[0], starts[0], windup[0],
							"opened exit awaiting vanilla probe budget");
					context.assertTrue(context.getBlockState(original).isOf(Blocks.DIRT)
							&& context.getBlockState(original.up()).isOf(Blocks.DIRT),
							"denied probe cannot damage the obsolete entrance");
					context.assertTrue(context.getTick() - exitOpenedAt[0] < 8L,
							"opened exterior exit must receive a fresh probe after bounded budget retry");
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				context.assertTrue(traversal.getFreshProbeCount() > probes,
						"a genuinely opened exterior exit retires the break on its first admitted fresh probe");
				context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive(),
						"a safe exterior exit immediately retires the original exact break");
				context.assertEquals(traversal.getBreachStarts(), starts[0], "no restarted break after finding exterior exit");
				context.assertTrue(!com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
						hunter, claimed[0], context.getAbsolutePos(new BlockPos(7, 2, 7))),
						"genuinely opened exterior releases the stale claim");
				Path route = hunter.getNavigation().getCurrentPath();
				boolean throughExit = false;
				if (route != null) {
					for (int i = 0; i < route.getLength(); i++) {
						throughExit |= route.getNode(i).getBlockPos().equals(context.getAbsolutePos(usableExit));
					}
				}
				context.assertTrue(route != null && route.reachesTarget() && throughExit,
						"vanilla must leave through the actual exterior exit, never the sealed pocket");
				context.assertTrue(context.getWorld().getBlockState(claimed[0]).isOf(Blocks.DIRT)
						&& context.getBlockState(original).isOf(Blocks.DIRT)
						&& context.getBlockState(original.up()).isOf(Blocks.DIRT),
						"both original entrance cells remain untouched after using exterior exit");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_dead_end_pocket_not_exit", tickLimit = 280)
	public void twoLayerWallPocketCannotRetireConfinedBreachUntilRealExitOpens(TestContext context) {
		prepareDistantBreachArena(context, true);
		BlockPos originalFeet = new BlockPos(8, 2, 7);
		BlockPos pocketOpening = new BlockPos(8, 2, 5);
		BlockPos pocket = new BlockPos(9, 2, 5);
		BlockPos realExit = new BlockPos(8, 2, 9);
		BlockPos farTarget = new BlockPos(30, 2, 7);
		// x=8 is the original chamber shell, x=9 is exactly one empty pocket cell,
		// and x=10 plus z=4/6 and the roof form the second, unbreakable wall.
		// The certified original exterior at x=9,z=7 still reaches the initial target.
		for (int y = 2; y <= 5; y++) {
			context.setBlockState(new BlockPos(10, y, 5), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(9, y, 4), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(9, y, 6), Blocks.BEDROCK);
		}
		context.setBlockState(pocket.up(3), Blocks.BEDROCK);
		context.assertTrue(context.getBlockState(pocket).isAir() && context.getBlockState(pocket.up()).isAir()
				&& context.getBlockState(pocketOpening).isOf(Blocks.BEDROCK)
				&& context.getBlockState(pocketOpening.up()).isOf(Blocks.BEDROCK)
				&& context.getBlockState(new BlockPos(10, 2, 5)).isOf(Blocks.BEDROCK),
				"the shell hole initially leads only into a one-cell-deep, roofed, two-layer dead-end pocket");
		VillagerEntity target = target(context, new BlockPos(12, 2, 7));
		HunterCrossedEntity hunter = distantBreachHunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		long[] activeSince = {-1L};
		int[] starts = {-1};
		int[] windup = {-1};
		int[] pocketTicks = {0};
		long[] pocketProbe = {-1L};
		long[] realExitOpenedAt = {-1L};
		BlockPos[] originalClaim = {null};
		int[] stage = {0};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				ExactClaim claim = activeExactClaim(traversal, hunter, true);
				context.assertTrue(activeSince[0] < 0L || claim != null && traversal.getActiveBreakWindupTicks() > 0,
						"the eight-tick baseline must keep its actual claimed break alive");
				if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
				context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(originalFeet))
						|| claim.actionBlock().equals(context.getAbsolutePos(originalFeet.up())),
						"dead-end fixture must start breaking the one legitimate entrance, not the pocket");
				if (activeSince[0] < 0L) {
					activeSince[0] = context.getTick();
					originalClaim[0] = claim.actionBlock();
					starts[0] = traversal.getBreachStarts();
					windup[0] = traversal.getActiveBreakWindupTicks();
					return;
				}
				assertSameDistantBreach(context, traversal, hunter, target,
						originalClaim[0], starts[0], windup[0], "sealed pocket baseline");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (context.getTick() - activeSince[0] < 8L) { return; }
				assertBeyondDistantBreachRange(context, hunter, farTarget);
				hunter.setAiDisabled(true);
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(farTarget)), 0, 0);
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target,
						originalClaim[0], starts[0], windup[0], "far target before false opening");
				windup[0] = traversal.getActiveBreakWindupTicks();
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1) {
				pocketProbe[0] = traversal.getFreshProbeCount();
				context.setBlockState(pocketOpening, Blocks.AIR);
				context.setBlockState(pocketOpening.up(), Blocks.AIR);
				context.assertTrue(context.getBlockState(pocket).isAir()
						&& context.getBlockState(new BlockPos(10, 2, 5)).isOf(Blocks.BEDROCK)
						&& context.getBlockState(new BlockPos(9, 2, 6)).isOf(Blocks.BEDROCK),
						"two-high opening reaches an isolated pocket, never the certified original exterior");
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target,
						originalClaim[0], starts[0], windup[0], "two-high dead-end pocket opening");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT),
						"a false exit must not prematurely mutate the original entrance");
				windup[0] = traversal.getActiveBreakWindupTicks();
				stage[0] = 2;
				return;
			}
			if (stage[0] == 2) {
				traversal.tick();
				assertSameDistantBreach(context, traversal, hunter, target,
						originalClaim[0], starts[0], windup[0], "dead-end pocket after repeated fresh probes");
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (++pocketTicks[0] < 3 || traversal.getFreshProbeCount() <= pocketProbe[0]) {
					context.assertTrue(pocketTicks[0] < 8,
							"false pocket must receive a fresh objective probe after bounded shared-budget retry");
					return;
				}
				context.assertTrue(traversal.getFreshProbeCount() > pocketProbe[0],
						"false exit must be rejected after a real fresh objective probe, not hidden by denied probing");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT),
						"false exit cannot spend the original breach during the observation window");
				stage[0] = 3;
				return;
			}
			if (stage[0] == 3) {
				// The useful opening reaches x=9,z=9 and then the *original* exterior root
				// at x=9,z=7. Keep the far target and reduced navigation range unchanged.
				assertBeyondDistantBreachRange(context, hunter, farTarget);
				context.assertTrue(context.getBlockState(realExit).isOf(Blocks.BEDROCK)
						&& context.getBlockState(realExit.up()).isOf(Blocks.BEDROCK),
						"the genuine exit must remain sealed until this final stage");
				context.setBlockState(realExit, Blocks.AIR);
				context.setBlockState(realExit.up(), Blocks.AIR);
			realExitOpenedAt[0] = context.getTick();
			stage[0] = 4;
			}
			if (stage[0] == 4) {
			long probes = traversal.getFreshProbeCount();
			traversal.tick();
			if (traversal.getFreshProbeCount() == probes) {
				assertSameDistantBreach(context, traversal, hunter, target,
						originalClaim[0], starts[0], windup[0], "real exit awaiting shared vanilla probe admission");
				context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
						&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT),
						"denied probe cannot damage the original entrance");
				context.assertTrue(context.getTick() - realExitOpenedAt[0] < 8L,
						"connected exit must receive a fresh probe after bounded budget retry");
				windup[0] = traversal.getActiveBreakWindupTicks();
				return;
			}
			context.assertTrue(traversal.getFreshProbeCount() > probes,
						"genuine exit must retire old work on its first admitted fresh probe");
			context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive(),
					"only the connected two-high opening may retire the claimed breach");
			context.assertEquals(traversal.getBreachStarts(), starts[0], "opening the real exit cannot restart the old break");
			context.assertTrue(!com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
						hunter, originalClaim[0], context.getAbsolutePos(new BlockPos(7, 2, 7))),
					"the actual exact claim must release after a usable exit opens");
			Path path = hunter.getNavigation().getCurrentPath();
			boolean crossesRealExit = false;
			if (path != null) {
				for (int i = 0; i < path.getLength(); i++) {
					crossesRealExit |= path.getNode(i).getBlockPos().equals(context.getAbsolutePos(realExit));
				}
			}
			context.assertTrue(path != null && !hunter.getNavigation().isIdle() && path.reachesTarget()
					&& path.getEnd() != null && crossesRealExit
					&& (path.getEnd().getBlockPos().equals(context.getAbsolutePos(new BlockPos(9, 2, 7)))
							|| path.getEnd().getBlockPos().isWithinDistance(target.getBlockPos(), 1.5D)),
					"fresh vanilla route must cross the genuinely connected exit, never the false pocket");
			context.assertTrue(context.getBlockState(originalFeet).isOf(Blocks.DIRT)
					&& context.getBlockState(originalFeet.up()).isOf(Blocks.DIRT),
					"usable exit prevents damage to both obsolete entrance blocks");
			hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_unconfined_far_breach_cancel", tickLimit = 280)
	public void unconfinedWallMustCancelExactBreachAfterSameTargetMovesFar(TestContext context) {
		assertDistantBreachInvalidation(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_target_enters_chamber_cancel", tickLimit = 280)
	public void targetEnteringSealedChamberMustCancelObsoleteEntrance(TestContext context) {
		assertDistantBreachInvalidation(context, true);
	}

	private static void assertDistantBreachInvalidation(TestContext context, boolean targetEntersChamber) {
		prepareDistantBreachArena(context, targetEntersChamber);
		VillagerEntity target = target(context, new BlockPos(12, 2, 7));
		HunterCrossedEntity hunter = distantBreachHunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos entrance = new BlockPos(8, 2, 7);
		BlockPos destination = targetEntersChamber ? new BlockPos(5, 2, 8) : new BlockPos(30, 2, 7);
		long[] activeSince = {-1L};
		context.runAtEveryTick(() -> {
			ExactClaim claim = activeExactClaim(traversal, hunter, true);
			if (claim == null || traversal.getActiveBreakWindupTicks() <= 0) { return; }
			context.assertTrue(claim.actionBlock().equals(context.getAbsolutePos(entrance))
					|| claim.actionBlock().equals(context.getAbsolutePos(entrance.up())),
					"negative fixture must first own the exact unmodified entrance");
			if (activeSince[0] < 0L) { activeSince[0] = context.getTick(); return; }
			if (context.getTick() - activeSince[0] < 8L) { return; }
			if (!targetEntersChamber) { assertBeyondDistantBreachRange(context, hunter, destination); }
			int starts = traversal.getBreachStarts();
			int windup = traversal.getActiveBreakWindupTicks();
			context.assertTrue(windup > 0, "negative fixture must interrupt genuine break windup");
			hunter.setAiDisabled(true);
			target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(destination)), 0, 0);
			traversal.tick();
			context.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive(),
					targetEntersChamber ? "target inside the sealed room makes the entrance obsolete"
							: "a non-confined obstruction must not retain distant same-target break windup");
			context.assertEquals(traversal.getBreachStarts(), starts, "invalidation cannot restart the exact breaker");
			context.assertTrue(!com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
					hunter, claim.actionBlock(), claim.reservationCell()), "invalidated break releases its exact claim");
			context.assertTrue(context.getBlockState(entrance).isOf(Blocks.DIRT)
					&& context.getBlockState(entrance.up()).isOf(Blocks.DIRT), "invalidated windup must not damage either entrance cell");
			if (targetEntersChamber) {
				context.assertTrue(!hunter.getNavigation().isIdle(), "a safe in-room route takes precedence over the obsolete entrance");
			}
			hunter.discard(); target.discard(); context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v4_unloaded", tickLimit = 100)
	public void unloadedBreachContextCancelsWithoutLoadingChunks(TestContext context) {
		arena(context); wall(context, 6);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
			HunterCrossedEntity hunter = hunter(context, target);
			hunter.setAiDisabled(true);
			hunter.getNavigation().setRangeMultiplier(0.0F);
			CrossedTraversalGoal traversal = hunter.getTraversalGoal(); traversal.start();
		BlockPos unloaded = new BlockPos(20000000, 64, 20000000);
		context.assertTrue(!context.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "fixture chunk starts unloaded");
		context.runAtEveryTick(() -> {
			traversal.tick();
			if (!traversal.hasPendingBreach()) { return; }
			// Simulate a captured route cell crossing the loaded boundary. No world read is allowed there.
			try {
				java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField("taskTerrain");
				field.setAccessible(true);
				Object terrain = field.get(traversal);
				java.util.Map.class.getMethod("put", Object.class, Object.class).invoke(terrain, unloaded, Blocks.DIRT.getDefaultState());
			} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
			hunter.setOnGround(false); traversal.tick();
			context.assertTrue(!traversal.hasPendingBreach(), "unloaded work cancels even when probing is denied");
			context.assertEquals(traversal.getBreachStarts(), 0, "unloaded work never reaches executor");
			context.assertTrue(!context.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "validation never loads the missing chunk");
			context.assertTrue(context.getBlockState(new BlockPos(4, 2, 3)).isOf(Blocks.DIRT)
					&& context.getBlockState(new BlockPos(4, 3, 3)).isOf(Blocks.DIRT), "unloaded work cannot mutate");
			hunter.discard(); target.discard(); context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_invalidation", tickLimit = 60)
	public void objectiveReplacementLossExpiryAndForeignDimensionCancelOldWork(TestContext context) {
		arena(context);
		VillagerEntity first = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, first);
		hunter.setAiDisabled(true);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start(); traversal.tick();
		context.assertTrue(!hunter.getNavigation().isIdle(), "initial target receives a route");
		VillagerEntity second = target(context, new BlockPos(5, 2, 5));
		long replacementProbes = traversal.getFreshProbeCount();
		hunter.setTarget(second); traversal.tick();
		context.assertEquals(traversal.getFreshProbeCount(), replacementProbes + 1L, "same-tick replacement receives exactly one fresh probe");
			context.assertTrue(hunter.getNavigation().getCurrentPath() != null
					&& hunter.getNavigation().getCurrentPath().getEnd().getBlockPos().isWithinDistance(second.getBlockPos(), 1.5D),
					"replacement probe installs a route to the new target");
			context.assertTrue(traversal.getObjective().target() == second, "replacement invalidates exact target identity immediately");
			Path replacementRoute = hunter.getNavigation().getCurrentPath();
			first.discard();
			second.discard(); traversal.tick();
			TraversalObjective afterTargetLoss = traversal.getObjective();
			context.assertTrue(hunter.getTarget() == null
					&& (afterTargetLoss == null || afterTargetLoss.kind() != TraversalObjective.Kind.PURSUIT),
					"target loss retires the old pursuit even if another provider takes over");
			if (afterTargetLoss == null) {
				context.assertTrue(hunter.getNavigation().isIdle(), "no replacement objective means the old pursuit route must stop");
			} else {
				context.assertTrue(hunter.getNavigation().getCurrentPath() != replacementRoute,
						"a replacement objective cannot retain the lost target's owned route");
			}
			VillagerEntity foreign = EntityType.VILLAGER.create(context.getWorld().getServer().getWorld(World.NETHER));
			hunter.setTarget(foreign); traversal.tick();
			TraversalObjective afterForeignTarget = traversal.getObjective();
			context.assertTrue(hunter.getTarget() == null
					&& (afterForeignTarget == null || afterForeignTarget.kind() != TraversalObjective.Kind.PURSUIT),
					"foreign-dimension reference cannot create a pursuit objective");
			hunter.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(5, 2, 3)), 1L);
			traversal.tick();
			context.assertTrue(traversal.getObjective() != null && traversal.getObjective().kind() == TraversalObjective.Kind.HUNT,
					"live coordinate assignment is offered as the active hunt");
			Path huntRoute = hunter.getNavigation().getCurrentPath();
			context.runAtTick(5L, () -> {
				traversal.tick();
				TraversalObjective afterExpiry = traversal.getObjective();
				context.assertTrue(afterExpiry == null || afterExpiry.kind() != TraversalObjective.Kind.HUNT,
						"expired assignment retires its hunt objective: " + traversal.getDebugSummary() + " target=" + hunter.getTarget());
				if (afterExpiry == null) {
					context.assertTrue(hunter.getNavigation().isIdle(), "no replacement objective means the expired hunt route must stop");
				} else {
					context.assertTrue(hunter.getNavigation().getCurrentPath() != huntRoute,
							"a replacement objective cannot retain the expired hunt-owned route");
				}
				hunter.discard(); first.discard(); foreign.discard(); context.complete();
			});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_close_wall")
	public void closeSolidWallCannotProduceCombatReadinessOrAttack(TestContext context) {
		arena(context);
		wall(context, 6);
			VillagerEntity target = target(context, new BlockPos(5, 2, 3));
			target.setInvulnerable(false);
			ArrivalCountingHunter hunter = arrivalCountingHunter(context, target);
		hunter.setAiDisabled(true);
		// Exercise the former distance <= BODY_APPROACH_STEP fast path with an embedded near-column target.
		Vec3d mobPos = context.getAbsolute(new Vec3d(3.9D, 2.0D, 3.5D));
		Vec3d targetPos = context.getAbsolute(new Vec3d(4.3D, 2.0D, 3.5D));
		hunter.refreshPositionAndAngles(mobPos.x, mobPos.y, mobPos.z, 0.0F, 0.0F);
		target.refreshPositionAndAngles(targetPos.x, targetPos.y, targetPos.z, 0.0F, 0.0F);
		context.assertTrue(!CrossedNavigationHelper.hasBodySizedApproach(hunter, target), "near-column shortcut must still check collision");
		CrossedTraversalMeleeGoal melee = new CrossedTraversalMeleeGoal(hunter);
		float health = target.getHealth();
		melee.tick();
		context.assertEquals(target.getHealth(), health, "attack-only melee must not attack through solid terrain");
		context.setBlockState(new BlockPos(4, 2, 3), Blocks.AIR);
		context.setBlockState(new BlockPos(4, 3, 3), Blocks.AIR);
		context.setBlockState(new BlockPos(4, 4, 3), Blocks.AIR);
		context.assertTrue(CrossedNavigationHelper.isReadyForMelee(hunter, target), "same close geometry is ready when opened");
		melee.tick();
		context.assertTrue(target.getHealth() < health, "attack-only melee retains actual damage");
		hunter.discard(); target.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_short_wall")
	public void oneBlockWallRequiresPhysicalClearanceBeforeMelee(TestContext context) {
		arena(context);
		for (int z = 1; z <= 3; z++) {
			context.setBlockState(new BlockPos(4, 2, z), Blocks.STONE);
		}
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		target.setInvulnerable(false);
		ArrivalCountingHunter hunter = arrivalCountingHunter(context, target);
		hunter.setAiDisabled(true);
		// Close around the wall's end: neither body intersects it, but the direct sweep cuts its corner.
		Vec3d pos = context.getAbsolute(new Vec3d(3.65D, 2.0D, 3.5D));
		hunter.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		Vec3d targetPos = context.getAbsolute(new Vec3d(4.5D, 2.0D, 4.35D));
		target.refreshPositionAndAngles(targetPos.x, targetPos.y, targetPos.z, 0.0F, 0.0F);
		context.assertTrue(hunter.isInAttackRange(target), "fixture must be within ordinary attack range");
		context.assertTrue(hunter.canSee(target), "eye visibility must not be what rejects the short wall");
		context.assertTrue(CrossedNavigationHelper.hasBodySizedApproach(hunter, target),
				"navigation must retain hypothetical one-block step feasibility");
		context.assertTrue(!CrossedNavigationHelper.isReadyForMelee(hunter, target),
				"an unperformed step over a full block cannot certify immediate melee");
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		hunter.resetArrivalLosChecks();
		traversal.start(); traversal.tick();
		context.assertEquals(hunter.arrivalLosChecks, 1,
				"one traversal tick must reuse one close-pursuit LOS/body-readiness evaluation");
		context.assertTrue(traversal.getFreshProbeCount() > 0, "arrival assertion must follow an actual probe");
		context.assertTrue(!traversal.hasArrived(), "short wall must not produce traversal arrival");
		CrossedTraversalMeleeGoal melee = new CrossedTraversalMeleeGoal(hunter);
		float health = target.getHealth();
		for (int attempt = 0; attempt < 3; attempt++) { melee.tick(); }
		context.assertEquals(target.getHealth(), health, "no damage may pass through the short wall");
		context.setBlockState(new BlockPos(4, 2, 3), Blocks.AIR);
		context.assertTrue(CrossedNavigationHelper.isReadyForMelee(hunter, target), "opening restores melee readiness");
		melee.tick();
		context.assertTrue(target.getHealth() < health, "opening restores actual melee damage");
		hunter.discard(); target.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_melee_elevation")
	public void physicalSlabStairAndBlockElevationRetainsMelee(TestContext context) {
		arena(context);
		BlockState[] supports = {Blocks.STONE_SLAB.getDefaultState(),
				Blocks.STONE_STAIRS.getDefaultState(), Blocks.STONE.getDefaultState()};
		double[] heights = {2.5D, 3.0D, 3.0D};
		for (int i = 0; i < supports.length; i++) {
			context.setBlockState(new BlockPos(3, 2, 3), supports[i]);
			VillagerEntity target = target(context, new BlockPos(4, 2, 3));
			target.setInvulnerable(false);
			HunterCrossedEntity hunter = hunter(context, target);
			hunter.setAiDisabled(true);
			Vec3d pos = context.getAbsolute(new Vec3d(3.5D, heights[i], 3.65D));
			hunter.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			context.assertTrue(CrossedNavigationHelper.isReadyForMelee(hunter, target),
					"actual supported elevation must retain melee: " + supports[i]);
			float health = target.getHealth();
			new CrossedTraversalMeleeGoal(hunter).tick();
			context.assertTrue(target.getHealth() < health, "elevated melee must deal damage: " + supports[i]);
			hunter.discard(); target.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_fresh_probe")
	public void freshProbeAndRetirementPreserveNewNavigation(TestContext context) {
		arena(context);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		hunter.setAiDisabled(true);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start(); traversal.tick();
		Path live = hunter.getNavigation().getCurrentPath();
		context.assertTrue(live != null, "initial fresh route installed");
		Path fresh = CrossedNaturalPathProbe.findFreshPathTo(hunter, target, 1);
		context.assertTrue(fresh != null && fresh != live, "probe must recompute instead of returning cached live path");
		context.assertTrue(hunter.getNavigation().getCurrentPath() == live, "probe must preserve active navigator");
		Path replacement = CrossedNaturalPathProbe.findFreshPathTo(hunter, context.getAbsolutePos(new BlockPos(2, 2, 5)), 0);
		context.assertTrue(replacement != null && hunter.getNavigation().startMovingAlong(replacement, 1.0D), "independent replacement route installed");
		Path installed = hunter.getNavigation().getCurrentPath();
		traversal.stop();
		context.assertTrue(hunter.getNavigation().getCurrentPath() == installed, "retirement must not stop another owner's new path");
		hunter.discard(); target.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_elevated", tickLimit = 80)
	public void groundBelowTreeTargetIsNotACompletedChase(TestContext context) {
		arena(context);
		for (int y = 2; y <= 4; y++) { context.setBlockState(new BlockPos(5, y, 3), Blocks.OAK_LOG); }
		VillagerEntity target = target(context, new BlockPos(5, 5, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		Map<BlockPos, BlockState> terrain = snapshot(context);
		int budget = hunter.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			int placed = assertOnlyConstruction(context, terrain);
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget - placed, "tree access pays for every support");
			context.assertTrue(!hunter.getTraversalGoal().hasArrived() || CrossedNavigationHelper.isReadyForMelee(hunter, target),
					"ground near trunk cannot satisfy elevated objective");
			for (int y = 2; y <= 4; y++) {
				context.assertTrue(context.getBlockState(new BlockPos(5, y, 3)).isOf(Blocks.OAK_LOG), "construction must not breach the tree");
			}
			if (context.getTick() == 60L) {
				context.assertTrue(hunter.getTraversalGoal().getObjective().position().equals(target.getBlockPos()), "exact elevated objective must survive partial approach");
				context.assertTrue(placed > 0 && hunter.getTraversalGoal().getConstructionStarts() > 0, "confirmed height obstruction must produce bounded construction");
				context.assertTrue(context.getRelative(hunter.getPos()).y > 2.5D, "construction must provide actual vertical progress: " + hunter.getTerrainDebugSummary());
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_air_and_unloaded")
	public void airAndUnloadedDestinationsNeverCountAsFailedProbes(TestContext context) {
		arena(context);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		hunter.setAiDisabled(true);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		hunter.setOnGround(false);
		traversal.start(); traversal.tick();
		context.assertEquals(traversal.getFreshProbeCount(), 0L, "airborne vanilla unavailability must be UNKNOWN");
		context.assertTrue(!traversal.isEscalationConfirmed(), "airborne state must not authorize terrain");
		hunter.setOnGround(true);
		BlockPos unloaded = context.getAbsolutePos(new BlockPos(1000000, 2, 1000000));
		context.assertTrue(!context.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "fixture destination must already be unloaded");
		TraversalObjective[] offered = {new TraversalObjective(TraversalObjective.Kind.STRUCTURE_SEARCH, null,
				context.getWorld().getRegistryKey(), context.getAbsolutePos(new BlockPos(5, 2, 3)), null, 1.0D, 0.0D, false)};
		CrossedTraversalGoal providerDriven = new CrossedTraversalGoal(hunter, List.of(mob -> offered[0]));
		providerDriven.start(); providerDriven.tick();
		context.assertTrue(!hunter.getNavigation().isIdle(), "loaded provider destination must receive a natural route");
		offered[0] = new TraversalObjective(TraversalObjective.Kind.STRUCTURE_SEARCH, null,
				context.getWorld().getRegistryKey(), unloaded, null, 1.0D, 0.0D, false);
		long probes = providerDriven.getFreshProbeCount();
		providerDriven.tick();
		context.assertTrue(providerDriven.getObjective() == null && hunter.getNavigation().isIdle(), "unloading invalidates previous travel immediately");
		context.assertEquals(providerDriven.getFreshProbeCount(), probes, "unloaded objective must never reach the pathfinder");
		context.assertTrue(!context.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "traversal must not load destination chunks");
		hunter.discard(); target.discard(); context.complete();
	}

	/** A chunk's saved entities finish loading ticks after its blocks; that must not end a chase into it. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_fresh_chunk_target")
	public void keepsAPlayerWhoseChunkIsStillLoadingItsEntities(TestContext context) {
		arena(context);
		var world = context.getWorld();
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		named.setAiDisabled(true);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		BlockPos fresh = context.getAbsolutePos(new BlockPos(800, 2, 800));
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(fresh), 0, 0);
		ChunkPos chunk = new ChunkPos(fresh);
		named.setTarget(player);
		context.assertTrue(world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null, "fixture chunk must start absent");
		context.assertTrue(!named.getTraversalGoal().canStart(), "a player over absent terrain is no destination");
		context.assertTrue(world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null, "asking must not load the chunk");
		world.getChunk(chunk.x, chunk.z);
		context.assertTrue(world.getChunkManager().getWorldChunk(chunk.x, chunk.z) != null
				&& !world.isChunkLoaded(chunk.toLong()), "fixture needs blocks present and entities still loading");
		context.assertTrue(named.getTraversalGoal().canStart(), "the blocks are there, so the chase must continue");
		named.discard(); player.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_swimming", tickLimit = 180)
	public void vanillaShallowWaterChaseDoesNotRequestTerrainWork(TestContext context) {
		arena(context);
		for (int x = 1; x <= 6; x++) {
			for (int z = 1; z <= 6; z++) { context.setBlockState(new BlockPos(x, 2, z), Blocks.WATER); }
		}
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			context.assertTrue(!hunter.getTraversalGoal().isEscalationConfirmed(), "usable water chase must not request mining/building: " + hunter.getTraversalGoal().getDebugSummary());
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "swimming preserves the build budget");
			if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
				context.assertTrue(hunter.getTraversalGoal().getFreshProbeCount() > 0L, "water chase must use fresh vanilla navigation");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_bridge", tickLimit = 300)
	public void v2BuildsExactBridgeAndReturnsToVanilla(TestContext context) {
		arena(context);
		gap(context);
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		Map<BlockPos, BlockState> before = snapshot(context);
		int[] previousPlaced = {0};
		context.runAtEveryTick(() -> {
			int placed = assertOnlyConstruction(context, before);
			if (placed > previousPlaced[0]) {
				context.assertTrue(hunter.handSwinging, "every V2 support commit publishes a server hand swing");
			}
			previousPlaced[0] = placed;
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget - placed, "each bridge support consumes exactly one block");
			if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
				context.assertTrue(placed >= 1 && placed <= 2, "bounded bridge must actually be constructed");
				context.assertTrue(hunter.getTraversalGoal().getConstructionStarts() >= placed, "exact tasks replan after placement");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction(), "usable natural route must retire construction");
				hunter.discard(); target.discard(); context.complete();
			}
			if (context.getTick() == 290L) {
				context.throwGameTestException("bridge stalled: " + hunter.getTerrainDebugSummary() + " pos=" + context.getRelative(hunter.getPos()));
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "autonomous_parkour_gap", tickLimit = 140, required = true)
	public void namedCrewSelfPlansAndPhysicallyJumpsGapWithoutPlayerDemonstration(TestContext context) {
		arena(context);
		gap(context);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(6, 2, 3))), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		BlockPos absoluteLanding = context.getAbsolutePos(new BlockPos(5, 2, 3));
		BlockState gapOne = context.getBlockState(new BlockPos(3, 1, 3));
		BlockState gapTwo = context.getBlockState(new BlockPos(4, 1, 3));
		BlockState lavaOne = context.getBlockState(new BlockPos(3, 0, 3));
		BlockState lavaTwo = context.getBlockState(new BlockPos(4, 0, 3));
		boolean[] airborne = {false};

		context.assertTrue(named.isValidLiveTarget(player) && named.getTarget() == player,
				"fixture requires a real Survival player pursuit target");
		context.assertTrue(gapOne.isAir() && gapTwo.isAir() && lavaOne.isOf(Blocks.LAVA) && lavaTwo.isOf(Blocks.LAVA),
				"fixture requires a real unsupported two-cell gap before the far platform");

		context.runAtEveryTick(() -> {
			airborne[0] |= !named.isOnGround() && named.getY() > context.getAbsolutePos(new BlockPos(2, 2, 3)).getY() + 0.15D;
			context.assertEquals(context.getBlockState(new BlockPos(3, 1, 3)), gapOne,
					"autonomous parkour must not bridge the first gap cell");
			context.assertEquals(context.getBlockState(new BlockPos(4, 1, 3)), gapTwo,
					"autonomous parkour must not bridge the second gap cell");
			context.assertEquals(context.getBlockState(new BlockPos(3, 0, 3)), lavaOne,
					"autonomous parkour must leave the first gap floor untouched");
			context.assertEquals(context.getBlockState(new BlockPos(4, 0, 3)), lavaTwo,
					"autonomous parkour must leave the second gap floor untouched");
			context.assertEquals(named.getBuildBlocksAvailable(), budget,
					"autonomous parkour must consume no construction budget");
			context.assertEquals(traversal.getConstructionStarts(), 0,
					"autonomous parkour must beat terrain construction at a jumpable gap");

			boolean landedFarSide = named.isOnGround()
					&& named.getBlockPos().getX() >= absoluteLanding.getX()
					&& Math.abs(named.getY() - absoluteLanding.getY()) < 0.75D;
			if (landedFarSide) {
				context.assertTrue(airborne[0],
						"Named must physically become airborne before landing; crossing may not be teleport recovery");
				named.discard();
				player.discard();
				context.complete();
				return;
			}

			if (context.getTick() == 130L) {
				context.throwGameTestException("autonomous parkour never landed across the gap: "
						+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos())
						+ " airborne=" + airborne[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_four_cell_gap",
			tickLimit = 190, required = true)
	public void namedCrewPhysicallyClearsProvenFourCellLevelGap(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(3, 8, 7);
		BlockPos takeoff = new BlockPos(5, 8, 7);
		BlockPos landing = new BlockPos(9, 8, 7);
		BlockPos targetFeet = new BlockPos(11, 8, 7);
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 9; x <= 12; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		double canopyFeetY = context.getAbsolutePos(spawn).getY();
		boolean[] airborne = {false};

		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertEquals(named.getBuildBlocksAvailable(), budget,
					"the proven four-cell jump must not spend construction budget");
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"the four-cell parkour route must beat terrain mutation: " + traversal.getDebugSummary());
			if (named.isOnGround()) {
				context.assertTrue(relative.y >= 7.9D,
						"FIRST WRONG TRANSITION: Named fell from the four-cell jump instead of reaching the landing: "
								+ relative + " debug=" + traversal.getDebugSummary());
			}

			boolean landedFarSide = named.isOnGround()
					&& named.getBlockPos().getX() >= context.getAbsolutePos(landing).getX()
					&& Math.abs(named.getY() - context.getAbsolutePos(landing).getY()) < 0.75D;
			if (landedFarSide) {
				context.assertTrue(airborne[0], "the four-cell crossing must be a real jump, never a teleport");
				context.assertTrue(traversal.getAutonomousParkourStarts() > 0,
						"the far-side landing must come from autonomous parkour");
				context.assertTrue(traversal.getAutonomousParkourRunUps() > 0,
						"a four-cell jump requires the supported edge run-up proven by the live player test");
				named.discard();
				player.discard();
				context.complete();
				return;
			}

			if (context.getTick() == 180L) {
				context.throwGameTestException("Named never cleared the proven four-cell level gap "
						+ takeoff + " -> " + landing + ": " + traversal.getDebugSummary() + " pos=" + relative
						+ " airborne=" + airborne[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_deliberate_descent",
			tickLimit = 140, required = true)
	public void namedCrewCommitsToDeliberateDescentUnderLevelTargetWithoutRunUpThrash(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(2, 8, 7);
		BlockPos targetFeet = new BlockPos(20, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x = 2; x <= 4; x++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
			// The only progress is a lower crown two blocks down; the player's level crown is unreachable.
			for (int x = 7; x <= 9; x++) {
				context.setBlockState(new BlockPos(x, 5, z), persistentLeaves());
			}
			for (int x = 20; x <= 21; x++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		double crownFeetY = context.getAbsolutePos(spawn).getY();
		boolean[] airborne = {false};

		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > crownFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"a jumpable descent must beat terrain mutation: " + traversal.getDebugSummary());
			context.assertTrue(traversal.getAutonomousParkourRoutePlans() <= 3,
					"FIRST WRONG TRANSITION: a descent chosen while the target was already level was replanned on unchanged"
							+ " elevation evidence during its own run-up; plans=" + traversal.getAutonomousParkourRoutePlans()
							+ " pos=" + relative + " debug=" + traversal.getDebugSummary());
			if (named.isOnGround() && relative.y < 7.5D) {
				context.assertTrue(airborne[0] && relative.x >= 6.7D && relative.y >= 5.9D,
						"Named must physically jump onto the lower crown, not fall: " + relative);
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 130L) {
				context.throwGameTestException("Named never jumped to the only progressing lower crown: "
						+ traversal.getDebugSummary() + " pos=" + relative + " plans="
						+ traversal.getAutonomousParkourRoutePlans() + " airborne=" + airborne[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_step_down_run_up",
			tickLimit = 120, required = true)
	public void namedCrewRunUpSurvivesReachableHalfBlockStepDown(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(2, 8, 7);
		BlockPos targetFeet = new BlockPos(20, 8, 7);
		BlockState bottomSlab = Blocks.STONE_SLAB.getDefaultState();
		for (int z = 6; z <= 8; z++) {
			context.setBlockState(new BlockPos(2, 7, z), Blocks.STONE);
			// The crown's far half is half a block lower: a reachable step down inside one run-up.
			context.setBlockState(new BlockPos(3, 7, z), bottomSlab);
			context.setBlockState(new BlockPos(4, 7, z), bottomSlab);
			for (int x = 7; x <= 9; x++) {
				context.setBlockState(new BlockPos(x, 7, z), bottomSlab);
			}
			for (int x = 20; x <= 21; x++) {
				context.setBlockState(new BlockPos(x, 7, z), bottomSlab);
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(new Vec3d(
				context.getAbsolutePos(targetFeet).getX() + 0.5D, context.getAbsolutePos(targetFeet).getY() - 0.5D,
				context.getAbsolutePos(targetFeet).getZ() + 0.5D), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		double slabFeetY = context.getAbsolutePos(spawn).getY() - 0.5D;
		boolean[] airborne = {false};

		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > slabFeetY + 0.15D && relative.x > 4.6D) {
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"a supported run-up and jump must beat terrain mutation: " + traversal.getDebugSummary());
			context.assertTrue(traversal.getAutonomousParkourStarts() <= 1,
					"FIRST WRONG TRANSITION: the run-up was abandoned while Named stepped down a reachable half block,"
							+ " so parkour had to restart; starts=" + traversal.getAutonomousParkourStarts()
							+ " pos=" + relative + " debug=" + traversal.getDebugSummary());
			if (named.isOnGround() && airborne[0] && relative.x >= 6.7D) {
				context.assertTrue(relative.y >= 7.4D, "Named must land on the far slab crown: " + relative);
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 110L) {
				context.throwGameTestException("Named never jumped across from the stepped crown: "
						+ traversal.getDebugSummary() + " pos=" + relative + " starts="
						+ traversal.getAutonomousParkourStarts() + " airborne=" + airborne[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_thin_support_run_up",
			tickLimit = 120, required = true)
	public void namedCrewRunUpOnThinSupportDoesNotTriggerPrematureVanillaJump(TestContext context) {
		elevatedVoidArena(context);
		// Carpet over leaves: the logical stand cell is y=9 while the real surface is 8.0625.
		BlockPos spawn = new BlockPos(2, 9, 7);
		BlockPos targetFeet = new BlockPos(20, 9, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 8, 9, 10, 20, 21)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
				context.setBlockState(new BlockPos(x, 8, z), Blocks.WHITE_CARPET);
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(new Vec3d(
				context.getAbsolutePos(targetFeet).getX() + 0.5D, context.getAbsolutePos(targetFeet).getY() - 0.9375D,
				context.getAbsolutePos(targetFeet).getZ() + 0.5D), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 8, 7));
		BlockPos absoluteCarpet = context.getAbsolutePos(new BlockPos(2, 8, 7));
		named.refreshPositionAndAngles(absoluteCarpet.getX() + 0.5D, absoluteCarpet.getY() + 0.0625D,
				absoluteCarpet.getZ() + 0.5D, 0.0F, 0.0F);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		double carpetFeetY = context.getAbsolutePos(spawn).getY() - 0.9375D;
		boolean[] airborne = {false};

		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > carpetFeetY + 0.15D) {
				context.assertTrue(relative.x > 4.6D || traversal.getAutonomousParkourStarts() == 0,
						"FIRST WRONG TRANSITION: Named left the carpet crown before its takeoff edge: pos=" + relative
								+ " debug=" + traversal.getDebugSummary());
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"a supported thin-surface run-up must beat terrain mutation: " + traversal.getDebugSummary());
			context.assertTrue(traversal.getAutonomousParkourStarts() <= 1,
					"the thin-surface run-up must reach its own takeoff; starts=" + traversal.getAutonomousParkourStarts()
							+ " pos=" + relative + " debug=" + traversal.getDebugSummary());
			if (named.isOnGround() && airborne[0] && relative.x >= 7.7D) {
				context.assertTrue(relative.y >= 7.9D, "Named must land on the far carpet crown: " + relative);
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 110L) {
				context.throwGameTestException("Named never jumped across from the carpet crown: "
						+ traversal.getDebugSummary() + " pos=" + relative + " starts="
						+ traversal.getAutonomousParkourStarts() + " airborne=" + airborne[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "demonstrated_descent_vs_elevated_route",
			tickLimit = 140, required = true)
	public void demonstratedDescentDoesNotPreemptElevatedContinuationUnderLevelTarget(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(4, 8, 9);
		BlockPos demonstratedLanding = new BlockPos(6, 6, 11);
		BlockPos targetFeet = new BlockPos(13, 8, 7);
		for (int x = 2; x <= 4; x++) {
			for (int z = 6; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int z = 6; z <= 8; z++) {
			for (int x = 7; x <= 9; x++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
			for (int x = 12; x <= 14; x++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// The player earlier dropped onto this lower crown before climbing back to canopy height.
		for (int x = 6; x <= 8; x++) {
			for (int z = 11; z <= 13; z++) {
				context.setBlockState(new BlockPos(x, 5, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);
		player.setOnGround(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		recordDemonstratedJump(context, traversal, player.getUuid(), spawn, demonstratedLanding);

		double canopyFeetY = context.getAbsolutePos(spawn).getY();
		boolean[] airborne = {false};
		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"canopy parkour must beat terrain mutation: " + traversal.getDebugSummary());
			if (named.isOnGround() && airborne[0]) {
				context.assertTrue(relative.y >= 7.9D,
						"FIRST WRONG TRANSITION: a demonstrated descent preempted the bounded elevated continuation while"
								+ " the player is level: pos=" + relative + " debug=" + traversal.getDebugSummary());
				context.assertTrue(traversal.getAutonomousParkourStarts() > 0,
						"the elevated hop must be Named's own planned parkour");
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 130L) {
				context.throwGameTestException("Named never jumped: " + traversal.getDebugSummary() + " pos=" + relative);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "retained_route_vs_demonstrated_link",
			tickLimit = 200, required = true)
	public void retainedAutonomousRouteContinuesBeforeUnrelatedDemonstratedLink(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(4, 8, 7);
		BlockPos targetFeet = new BlockPos(23, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 12, 13, 14, 22, 23, 24)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// The first crown is a one-wide strip so Named's first landing is always one of its three cells.
		for (int x = 7; x <= 9; x++) {
			context.setBlockState(new BlockPos(x, 7, 7), persistentLeaves());
		}
		for (int x = 7; x <= 11; x++) {
			for (int z = 10; z <= 12; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);
		player.setOnGround(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		// Side jumps the player made off the first crown; the committed route continues straight on.
		for (int x = 7; x <= 9; x++) {
			recordDemonstratedJump(context, traversal, player.getUuid(),
					new BlockPos(x, 8, 7), new BlockPos(x + 1, 8, 10), 7L * (9 - x));
		}

		double canopyFeetY = context.getAbsolutePos(spawn).getY();
		boolean[] airborne = {false};
		int[] landings = {0};
		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"canopy parkour must beat terrain mutation: " + traversal.getDebugSummary());
			if (named.isOnGround() && airborne[0]) {
				airborne[0] = false;
				landings[0]++;
				context.assertTrue(relative.z < 9.3D,
						"FIRST WRONG TRANSITION: a demonstrated side jump discarded the still-valid retained route: pos="
								+ relative + " landings=" + landings[0] + " debug=" + traversal.getDebugSummary());
				if (relative.x >= 11.7D) {
					context.assertTrue(traversal.getAutonomousParkourRetainedHops() > 0,
							"the second crown must be reached by the retained route hop");
					named.discard();
					player.discard();
					context.complete();
					return;
				}
			}
			if (context.getTick() == 190L) {
				context.throwGameTestException("Named did not finish the committed two-hop route: "
						+ traversal.getDebugSummary() + " pos=" + relative + " landings=" + landings[0]);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_search_cost_during_construction",
			tickLimit = 260, required = true)
	public void unchangedGeometryDoesNotRepeatParkourSearchEveryConstructionTick(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(3, 8, 7);
		BlockPos targetFeet = new BlockPos(13, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 12, 13, 14)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		long window = 60L;
		long[] startedAt = {Long.MIN_VALUE};
		int[] plansAtStart = {0};
		int[] budgetAtStart = {0};

		context.runAtEveryTick(() -> {
			if (startedAt[0] == Long.MIN_VALUE) {
				if (traversal.hasPendingConstruction()) {
					startedAt[0] = context.getTick();
					plansAtStart[0] = traversal.getAutonomousParkourRoutePlans();
					budgetAtStart[0] = named.getBuildBlocksAvailable();
				} else if (context.getTick() == 200L) {
					context.throwGameTestException("fixture never reached bridge construction at the unjumpable gap: "
							+ traversal.getDebugSummary());
				}
				return;
			}
			if (context.getTick() - startedAt[0] < window) {
				return;
			}
			int plans = traversal.getAutonomousParkourRoutePlans() - plansAtStart[0];
			int placed = budgetAtStart[0] - named.getBuildBlocksAvailable();
			// One fresh search per cache window, one per real terrain change near Named, plus slack.
			int allowed = (int) (window / 10L) + placed + 3;
			context.assertTrue(plans <= allowed,
					"FIRST WRONG TRANSITION: an unchanged failed parkour search was repeated on construction ticks;"
							+ " plans=" + plans + " allowed=" + allowed + " placed=" + placed + " window=" + window
							+ " debug=" + traversal.getDebugSummary());
			named.discard();
			player.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_overhang_past_crown_edge",
			tickLimit = 120, required = true)
	public void jumpSimulationMatchesRealJumpUnderOverhangPastCrownEdge(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(3, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// A branch three blocks above the canopy, directly over the first gap cell past the crown edge.
		for (int z = 3; z <= 11; z++) {
			context.setBlockState(new BlockPos(5, 11, z), persistentLeaves());
		}
		// Validation must agree with the real body arc here: in-world this jump clears the branch.
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, spawn, new BlockPos(8, 8, 7)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p2_motion_model_overhang", required = true)
	public void motionModelAcceptsClearArcAndRejectsCollisionBlockedTwin(TestContext context) {
		elevatedVoidArena(context);
		BlockPos launch = new BlockPos(4, 8, 7);
		BlockPos landing = new BlockPos(7, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int z = 3; z <= 11; z++) {
			context.setBlockState(new BlockPos(5, 11, z), persistentLeaves());
		}

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		named.setOnGround(true);
		BlockPos absoluteLaunch = context.getAbsolutePos(launch);
		BlockPos absoluteLanding = context.getAbsolutePos(landing);
		Vec3d origin = Vec3d.ofBottomCenter(absoluteLaunch);
		CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
				named, context.getWorld(), absoluteLaunch, absoluteLanding,
				origin.x, origin.y, origin.z, 1.25D);
		CrossedMotionModel.JumpPrediction clear = CrossedMotionModel.predictParkourJump(input);
		context.assertTrue(clear.completes(),
				"the extracted model must accept the currently valid branch-clear jump: " + clear);
		CrossedMotionModel.TakeoffSelection flowing = CrossedMotionModel.selectTakeoff(
				input, new Vec3d(0.44D, 0.0D, 0.0D));
		context.assertTrue(flowing.preservesMomentum(),
				"a player-like eastbound run-up that the exact simulator lands should keep its real momentum: "
						+ flowing.prediction());
		context.assertTrue(flowing.prediction().headBump() && !flowing.prediction().takeoffHeadBump(),
				"a later overhang brush may still preserve a proven trajectory; only an immediate takeoff head-bump is unsafe: "
						+ flowing.prediction());
		context.assertTrue(flowing.prediction().completes(),
				"preserved momentum must still prove the committed landing");

		CrossedMotionModel.TakeoffSelection backwards = CrossedMotionModel.selectTakeoff(
				input, new Vec3d(-0.44D, 0.0D, 0.0D));
		context.assertTrue(!backwards.preservesMomentum(),
				"unsafe backwards momentum must not be kept merely to make motion look continuous");
		context.assertTrue(backwards.prediction().completes(),
				"when real momentum is unsafe, the existing proven takeoff seed remains the fallback");

		// Mirror the mixed-roof bridge handoff: launch at x=4, one open floor cell at x=5,
		// supported landing at x=6, and a feet+2 ceiling over the approach. The live regression
		// reaches this edge with roughly 0.16 X velocity. That low-ceiling head-bump must stay on
		// the established assisted seed until the predictor can prove the real head-bump faithfully.
		context.setBlockState(new BlockPos(6, 7, 7), persistentLeaves());
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 10, z), Blocks.BEDROCK);
			}
		}
		BlockPos absoluteLowLanding = context.getAbsolutePos(new BlockPos(6, 8, 7));
		CrossedMotionModel.JumpInput lowCeilingInput = CrossedMotionModel.captureParkourJump(
				named, context.getWorld(), absoluteLaunch, absoluteLowLanding,
				origin.x, origin.y, origin.z, 1.25D);
		CrossedMotionModel.TakeoffSelection lowCeiling = CrossedMotionModel.selectTakeoff(
				lowCeilingInput, new Vec3d(0.163D, 0.0D, 0.0D));
		context.assertTrue(!lowCeiling.preservesMomentum(),
				"FIRST WRONG TRANSITION: a low-ceiling head-bump prediction must not certify live momentum: "
						+ lowCeiling.prediction());
		context.assertTrue(lowCeiling.prediction().takeoffHeadBump(),
				"the mixed-roof regression is specifically an immediate takeoff head-bump: " + lowCeiling.prediction());
		CrossedMotionModel.Takeoff expectedFallback = CrossedMotionModel.takeoff(
				lowCeilingInput.kind(), lowCeilingInput.landing(),
				lowCeilingInput.launchX(), lowCeilingInput.launchZ(), 0.0D);
		context.assertTrue(lowCeiling.takeoff().preJumpVelocity().equals(expectedFallback.preJumpVelocity()),
				"an immediate head-bump must select the established assisted seed instead of preserving weak live momentum");

		for (int z = 3; z <= 11; z++) {
			context.setBlockState(new BlockPos(6, 9, z), Blocks.BEDROCK);
		}
		CrossedMotionModel.JumpPrediction blocked = CrossedMotionModel.predictParkourJump(
				CrossedMotionModel.captureParkourJump(
						named, context.getWorld(), absoluteLaunch, absoluteLanding,
						origin.x, origin.y, origin.z, 1.25D));
		context.assertTrue(!blocked.completes(),
				"the same direct model must reject the collision-blocked twin: " + blocked);
		// Rejected by the airborne collision sweep at the wall, not by a takeoff-tick contact.
		context.assertTrue(!"takeoff-side-collision".equals(blocked.outcome()) && blocked.ticks() > 1,
				"the blocked twin must leave the ground before the wall stops it: " + blocked);
		context.assertTrue(blocked.x() < context.getAbsolutePos(new BlockPos(6, 9, 7)).getX(),
				"the predicted body must never pass through the wall: " + blocked);
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p2_motion_model_prediction_purity", required = true)
	public void motionModelPredictionDoesNotMutateNamedOrWorld(TestContext context) {
		elevatedVoidArena(context);
		BlockPos launch = new BlockPos(4, 8, 7);
		BlockPos landing = new BlockPos(7, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		BlockPos sentinel = new BlockPos(6, 4, 7);
		context.setBlockState(sentinel, Blocks.GOLD_BLOCK);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		BlockPos navigationTarget = context.getAbsolutePos(new BlockPos(2, 8, 7));
		context.assertTrue(named.getNavigation().startMovingTo(
				navigationTarget.getX() + 0.5D, navigationTarget.getY(), navigationTarget.getZ() + 0.5D, 0.73D),
				"purity fixture must begin with a live navigation command");
		named.getMoveControl().moveTo(named.getX() + 0.37D, named.getY() + 0.11D, named.getZ() - 0.23D, 0.73D);
		// Non-zero so a prediction that resets velocity cannot pass as "unchanged".
		named.setVelocity(0.07D, 0.0D, -0.05D);
		Vec3d beforePos = named.getPos();
		Vec3d beforeVelocity = named.getVelocity();
		boolean beforeSprinting = named.isSprinting();
		boolean beforeOnGround = named.isOnGround();
		float beforeYaw = named.getYaw();
		float beforePitch = named.getPitch();
		float beforeMovementSpeed = named.getMovementSpeed();
		int beforeBudget = named.getBuildBlocksAvailable();
		context.assertTrue(beforeBudget > 0, "purity fixture must begin with spendable build budget");
		Path beforePath = named.getNavigation().getCurrentPath();
		boolean beforeNavigationIdle = named.getNavigation().isIdle();
		BlockPos beforeNavigationTarget = named.getNavigation().getTargetPos();
		long beforeNavigationRevision = ((CrossedNavigationRequest) named.getNavigation())
				.crossedNomad$getRequestRevision();
		MoveControlAccessor beforeMove = (MoveControlAccessor) named.getMoveControl();
		double beforeMoveX = beforeMove.crossedNomad$getTargetX();
		double beforeMoveY = beforeMove.crossedNomad$getTargetY();
		double beforeMoveZ = beforeMove.crossedNomad$getTargetZ();
		double beforeMoveSpeed = beforeMove.crossedNomad$getSpeed();
		Map<BlockPos, BlockState> beforeFixture = new HashMap<>();
		for (int x = 2; x <= 9; x++) {
			for (int y = 7; y <= 11; y++) {
				for (int z = 6; z <= 8; z++) {
					BlockPos sample = new BlockPos(x, y, z);
					beforeFixture.put(sample, context.getBlockState(sample));
				}
			}
		}
		BlockState beforeSentinel = context.getBlockState(sentinel);
		BlockPos absoluteLaunch = context.getAbsolutePos(launch);
		BlockPos absoluteLanding = context.getAbsolutePos(landing);
		CrossedMotionModel.JumpPrediction prediction = CrossedMotionModel.predictParkourJump(
				CrossedMotionModel.captureParkourJump(
						named, context.getWorld(), absoluteLaunch, absoluteLanding,
						beforePos.x, beforePos.y, beforePos.z, 1.25D));

		context.assertTrue(prediction.completes(),
				"purity must be proven on a full simulated flight, not an early rejection: " + prediction);
		context.assertEquals(named.getPos(), beforePos, "prediction must not move Named");
		context.assertEquals(named.getVelocity(), beforeVelocity, "prediction must not alter Named velocity");
		context.assertEquals(named.isSprinting(), beforeSprinting, "prediction must not toggle sprint state");
		context.assertEquals(named.isOnGround(), beforeOnGround, "prediction must not alter grounded state");
		context.assertEquals(named.getYaw(), beforeYaw, "prediction must not alter yaw");
		context.assertEquals(named.getPitch(), beforePitch, "prediction must not alter pitch");
		context.assertEquals(named.getMovementSpeed(), beforeMovementSpeed, "prediction must not alter movement speed");
		context.assertEquals(named.getBuildBlocksAvailable(), beforeBudget, "prediction must not spend build budget");
		context.assertTrue(named.getNavigation().getCurrentPath() == beforePath
				&& named.getNavigation().isIdle() == beforeNavigationIdle,
				"prediction must not alter navigation state");
		context.assertEquals(named.getNavigation().getTargetPos(), beforeNavigationTarget,
				"prediction must not alter navigation target");
		context.assertEquals(((CrossedNavigationRequest) named.getNavigation()).crossedNomad$getRequestRevision(),
				beforeNavigationRevision, "prediction must not issue or stop a navigation request");
		MoveControlAccessor afterMove = (MoveControlAccessor) named.getMoveControl();
		context.assertEquals(afterMove.crossedNomad$getTargetX(), beforeMoveX, "prediction must not alter move-control X");
		context.assertEquals(afterMove.crossedNomad$getTargetY(), beforeMoveY, "prediction must not alter move-control Y");
		context.assertEquals(afterMove.crossedNomad$getTargetZ(), beforeMoveZ, "prediction must not alter move-control Z");
		context.assertEquals(afterMove.crossedNomad$getSpeed(), beforeMoveSpeed, "prediction must not alter move-control speed");
		for (Map.Entry<BlockPos, BlockState> sample : beforeFixture.entrySet()) {
			context.assertEquals(context.getBlockState(sample.getKey()), sample.getValue(),
					"prediction must not mutate motion fixture block " + sample.getKey());
		}
		context.assertEquals(context.getBlockState(sentinel), beforeSentinel, "prediction must not mutate world blocks");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_branch_above_landing_edge",
			tickLimit = 190, required = true)
	public void namedCrewTakesFourCellJumpUnderBranchAboveLandingEdge(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(3, 8, 7);
		BlockPos landing = new BlockPos(9, 8, 7);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 5, 9, 10, 11, 12)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// A branch three blocks above the landing crown's near edge. Named's real arc arrives there low and
		// descending; only a constant-speed arc that reaches the landing early and high would touch it.
		for (int z = 5; z <= 9; z++) {
			context.setBlockState(new BlockPos(9, 11, z), persistentLeaves());
		}
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, spawn, new BlockPos(11, 8, 7));
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		double canopyFeetY = context.getAbsolutePos(spawn).getY();
		boolean[] airborne = {false};
		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
							&& named.getBuildBlocksAvailable() == budget,
					"FIRST WRONG TRANSITION: physical validation rejected a four-cell jump whose real arc clears the branch,"
							+ " so Named fell back to terrain work: pos=" + relative + " debug=" + traversal.getDebugSummary());
			if (named.isOnGround()) {
				context.assertTrue(relative.y >= 7.9D, "Named must not fall into the gap: " + relative);
			}
			if (named.isOnGround() && airborne[0] && relative.x >= landing.getX() - 0.3D) {
				context.assertTrue(traversal.getAutonomousParkourStarts() > 0, "the crossing must be Named's own parkour");
				named.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 180L) {
				context.throwGameTestException("Named never crossed under the branch: " + traversal.getDebugSummary()
						+ " pos=" + relative + " starts=" + traversal.getAutonomousParkourStarts());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_sim_fidelity_level_three",
			tickLimit = 140, required = true)
	public void jumpSimulationMatchesRealLevelThreeCellJump(TestContext context) {
		elevatedVoidArena(context);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, new BlockPos(4, 8, 7), new BlockPos(9, 8, 7)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_sim_fidelity_level_four_run_up",
			tickLimit = 160, required = true)
	public void jumpSimulationMatchesRealFourCellRunUpJump(TestContext context) {
		elevatedVoidArena(context);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4, 5, 9, 10, 11, 12)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, new BlockPos(3, 8, 7), new BlockPos(11, 8, 7)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_sim_fidelity_drop",
			tickLimit = 140, required = true)
	public void jumpSimulationMatchesRealTwoBlockDrop(TestContext context) {
		elevatedVoidArena(context);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
			for (int x : List.of(7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 5, z), persistentLeaves());
			}
		}
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, new BlockPos(4, 8, 7), new BlockPos(9, 6, 7)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_sim_fidelity_rise",
			tickLimit = 140, required = true)
	public void jumpSimulationMatchesRealOneBlockRise(TestContext context) {
		elevatedVoidArena(context);
		for (int z = 6; z <= 8; z++) {
			for (int x : List.of(2, 3, 4)) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
			for (int x : List.of(7, 8, 9)) {
				context.setBlockState(new BlockPos(x, 8, z), persistentLeaves());
			}
		}
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, new BlockPos(4, 8, 7), new BlockPos(9, 9, 7)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_sim_fidelity_diagonal",
			tickLimit = 140, required = true)
	public void jumpSimulationMatchesRealDiagonalJump(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 4; x++) {
			for (int z = 4; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 6; x <= 8; x++) {
			for (int z = 8; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		assertJumpSimulationMatchesReality(context, jumpFixtureNamed(context, new BlockPos(4, 8, 6), new BlockPos(8, 8, 10)));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p4_gap_fidelity_off_angle",
			tickLimit = 160, required = true)
	public void jumpSimulationMatchesRealOffAngleTakeoff(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 4; x++) {
			for (int z = 4; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 6; x <= 8; x++) {
			for (int z = 8; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		NamedCrewCrossedEntity named = jumpFixtureNamed(context, new BlockPos(4, 8, 6), new BlockPos(8, 8, 10));
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] injected = {false};
		long[] injectedTick = {Long.MIN_VALUE};
		float[] forcedLandingYaw = {Float.NaN};
		float[] takeoffError = {Float.NaN};
		long[] observedTakeoffTick = {Long.MIN_VALUE};
		assertJumpSimulationMatchesReality(context, named, () -> {
			if (injected[0] || !named.isOnGround()) {
				return;
			}
			try {
				Object link = invokeReplay(traversal, "activeLink");
				if (link == null || !isRunningUp(traversal)) {
					return;
				}
				BlockPos launch = (BlockPos) recordComponent(link, "launch");
				BlockPos landing = (BlockPos) recordComponent(link, "landing");
				double jumpX = landing.getX() - launch.getX();
				double jumpZ = landing.getZ() - launch.getZ();
				double length = Math.max(0.0001D, Math.hypot(jumpX, jumpZ));
				double edgeX = launch.getX() + 0.5D + jumpX / length * 0.35D;
				double edgeZ = launch.getZ() + 0.5D + jumpZ / length * 0.35D;
			if (Math.hypot(named.getX() - edgeX, named.getZ() - edgeZ) > 0.32D) {
					return;
				}
				forcedLandingYaw[0] = yawToward(landing.getX() + 0.5D, landing.getZ() + 0.5D,
						named.getX(), named.getZ());
				named.setYaw(net.minecraft.util.math.MathHelper.wrapDegrees(forcedLandingYaw[0] + 180.0F));
				injected[0] = true;
				injectedTick[0] = context.getTick();
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not inject off-angle takeoff heading", exception);
			}
		}, yaw -> {
			if (injected[0]) {
				takeoffError[0] = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(yaw - forcedLandingYaw[0]));
				observedTakeoffTick[0] = context.getTick() - 1L;
			}
		}, () -> {
			context.assertTrue(injected[0], "fixture must inject a final-edge heading error before takeoff");
			context.assertTrue(observedTakeoffTick[0] > injectedTick[0],
					"a 180-degree disturbed heading must spend at least one grounded alignment tick before takeoff");
			context.assertTrue(takeoffError[0] <= 90.0F,
					"takeoff must wait until vanilla can finish facing the landing in one bounded yaw step; error=" + takeoffError[0]);
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_v3_phase_3b_sprint_takeoff_alignment",
			tickLimit = 180, required = true)
	public void namedPhase3BSprintJumpTurnsBeforeTheTakeoffImpulse(TestContext context) {
		sprintGapCanopy(context);
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] disturbed = {false};
		boolean[] tookOff = {false};
		long[] disturbanceTick = {Long.MIN_VALUE};
		float[] landingYaw = {Float.NaN};
		assertSprintJumpMatchesReality(context, named, () -> {
			try {
				if (!disturbed[0] && named.isOnGround() && isRunningUp(traversal)) {
					Object link = invokeReplay(traversal, "activeLink");
					if (link != null) {
						BlockPos launch = (BlockPos) recordComponent(link, "launch");
						BlockPos landing = (BlockPos) recordComponent(link, "landing");
						if (CrossedMotionModel.jumpKind(launch, landing) == CrossedMotionModel.JumpKind.SPRINT) {
							double jumpX = landing.getX() - launch.getX();
							double jumpZ = landing.getZ() - launch.getZ();
							double length = Math.hypot(jumpX, jumpZ);
							double edgeX = launch.getX() + 0.5D + jumpX / length * 0.35D;
							double edgeZ = launch.getZ() + 0.5D + jumpZ / length * 0.35D;
							if (Math.hypot(named.getX() - edgeX, named.getZ() - edgeZ) <= 0.32D) {
								landingYaw[0] = yawToward(landing.getX() + 0.5D, landing.getZ() + 0.5D,
										named.getX(), named.getZ());
								named.setYaw(net.minecraft.util.math.MathHelper.wrapDegrees(landingYaw[0] + 180.0F));
								disturbed[0] = true;
								disturbanceTick[0] = context.getTick();
							}
						}
					}
				}
				if (disturbed[0] && !tookOff[0] && !named.isOnGround()) {
					tookOff[0] = true;
					context.assertTrue(context.getTick() > disturbanceTick[0] + 1L,
							"FIRST WRONG TRANSITION: sprint jump snapped through a 180-degree turn"
									+ " without a grounded alignment tick; inject=" + disturbanceTick[0]
									+ " airborne=" + context.getTick() + " yaw=" + named.getYaw());
					}
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not inspect the Phase 3B sprint takeoff", exception);
			}
		}, () -> context.assertTrue(disturbed[0] && tookOff[0],
				"fixture must exercise a disturbed sprint takeoff and a real airborne landing"));
	}

	private static final BlockPos SPRINT_SPAWN = new BlockPos(3, 8, 7);
	private static final BlockPos SPRINT_LAUNCH = new BlockPos(5, 8, 8);
	private static final BlockPos SPRINT_LANDING = new BlockPos(9, 8, 10);
	private static final BlockPos SPRINT_TARGET = new BlockPos(12, 8, 10);

	/**
	 * Launch crown x2-5/z6-8 and a one-wide landing strip x9-13 at z10. The only natural progress is the
	 * 4x2 level link (5,8)->(9,10): 4.47 blocks, beyond the four-block ordinary envelope.
	 */
	private static void sprintGapCanopy(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 9; x <= 13; x++) {
			context.setBlockState(new BlockPos(x, 7, 10), persistentLeaves());
		}
	}

	private static boolean hasSprintSpeedModifier(NamedCrewCrossedEntity named) {
		return named.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED)
				.hasModifier(net.minecraft.util.Identifier.ofVanilla("sprinting"));
	}

	private static Object activeParkourReplay(CrossedTraversalGoal traversal) throws ReflectiveOperationException {
		java.lang.reflect.Field replayField = CrossedTraversalGoal.class.getDeclaredField("parkourReplay");
		replayField.setAccessible(true);
		return replayField.get(traversal);
	}

	private static Object invokeReplay(CrossedTraversalGoal traversal, String method) throws ReflectiveOperationException {
		Object replay = activeParkourReplay(traversal);
		java.lang.reflect.Method accessor = replay.getClass().getDeclaredMethod(method);
		accessor.setAccessible(true);
		return accessor.invoke(replay);
	}

	/** A replay is committed (run-up, takeoff or airborne) on a link whose geometry is a sprint jump. */
	private static boolean hasCommittedSprintReplay(CrossedTraversalGoal traversal) throws ReflectiveOperationException {
		Object link = invokeReplay(traversal, "activeLink");
		return link != null && CrossedMotionModel.jumpKind((BlockPos) recordComponent(link, "launch"),
				(BlockPos) recordComponent(link, "landing")) == CrossedMotionModel.JumpKind.SPRINT;
	}

	private static boolean isRunningUp(CrossedTraversalGoal traversal) throws ReflectiveOperationException {
		return (Boolean) invokeReplay(traversal, "isRunningUp");
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_motion_model_sprint_reach", required = true)
	public void motionModelSprintJumpCompletesLevelLinkThatOrdinaryJumpMisses(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// A single landing cell: nothing farther along the line can rescue a short jump.
		context.setBlockState(SPRINT_LANDING.down(), persistentLeaves());
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, SPRINT_LAUNCH);
		named.setOnGround(true);
		BlockPos absoluteLaunch = context.getAbsolutePos(SPRINT_LAUNCH);
		BlockPos absoluteLanding = context.getAbsolutePos(SPRINT_LANDING);
		context.assertEquals(CrossedMotionModel.jumpKind(absoluteLaunch, absoluteLanding), CrossedMotionModel.JumpKind.SPRINT,
				"the 4x2 level link is a sprint-jump edge");
		// The run-up takeoff edge: 0.35 past the launch center toward the landing.
		double length = Math.hypot(4.0D, 2.0D);
		double edgeX = absoluteLaunch.getX() + 0.5D + 4.0D / length * 0.35D;
		double edgeZ = absoluteLaunch.getZ() + 0.5D + 2.0D / length * 0.35D;
		double standY = absoluteLaunch.getY();
		boolean sprintingBefore = named.isSprinting();
		double speedBefore = named.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED);

		CrossedMotionModel.JumpPrediction ordinary = CrossedMotionModel.predictParkourJump(CrossedMotionModel.captureParkourJump(
				named, context.getWorld(), absoluteLaunch, absoluteLanding, edgeX, standY, edgeZ, 1.25D,
				CrossedMotionModel.JumpKind.NORMAL));
		CrossedMotionModel.JumpInput sprintInput = CrossedMotionModel.captureParkourJump(
				named, context.getWorld(), absoluteLaunch, absoluteLanding, edgeX, standY, edgeZ, 1.25D);
		CrossedMotionModel.JumpPrediction sprint = CrossedMotionModel.predictParkourJump(sprintInput);

		context.assertTrue(!ordinary.completes()
						&& ("missed-landing".equals(ordinary.outcome()) || "timeout".equals(ordinary.outcome())),
				"an ordinary jump from the same takeoff edge must fall short of the 4x2 landing: " + ordinary);
		context.assertEquals(sprintInput.kind(), CrossedMotionModel.JumpKind.SPRINT,
				"capture classifies the link geometry as a sprint jump");
		context.assertTrue(sprint.completes() && "landed".equals(sprint.outcome()),
				"the sprint jump must physically reach the 4x2 landing: " + sprint);
		context.assertTrue(sprintInput.profile().movementSpeed() > ordinaryMovementSpeed(named, 1.25D) * 1.29D,
				"the sprint profile carries vanilla's +30% movement-speed modifier: " + sprintInput.profile());
		context.assertEquals(named.isSprinting(), sprintingBefore, "sprint prediction must not toggle sprint state");
		context.assertEquals(named.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED),
				speedBefore, "sprint prediction must not leave a speed modifier on Named");
		context.assertTrue(!hasSprintSpeedModifier(named), "sprint prediction must not add the vanilla sprint modifier");
		named.discard();
		context.complete();
	}

	private static double ordinaryMovementSpeed(NamedCrewCrossedEntity named, double commandedSpeed) {
		return (float) (commandedSpeed
				* named.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_fidelity", tickLimit = 160, required = true)
	public void jumpSimulationMatchesRealSprintJumpWithoutConstruction(TestContext context) {
		sprintGapCanopy(context);
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		assertSprintJumpMatchesReality(context, named, () -> {
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
							&& named.getBuildBlocksAvailable() == budget,
					"FIRST WRONG TRANSITION: a physically proven sprint jump lost to terrain work: pos="
							+ context.getRelative(named.getPos()) + " debug=" + traversal.getDebugSummary());
		}, () -> context.assertTrue(traversal.getAutonomousParkourRunUps() > 0,
					"the sprint jump must come from Named's own run-up"));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_canopy_height", tickLimit = 240, required = true)
	public void sprintContinuationBeatsOrdinaryDropUnderLevelTarget(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// A physically valid ordinary fallback one block below the crown.
		for (int x = 7; x <= 9; x++) {
			for (int z = 7; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 6, z), persistentLeaves());
			}
		}
		// The higher route requires the 4x2 sprint edge, then one ordinary hop across a second gap.
		context.setBlockState(SPRINT_LANDING.down(), persistentLeaves());
		for (int x = 12; x <= 15; x++) {
			context.setBlockState(new BlockPos(x, 7, 10), persistentLeaves());
		}

		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, new BlockPos(15, 8, 10));
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		boolean[] sawSprintFirstHop = {false};
		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			try {
				if (!sawSprintFirstHop[0] && traversal.getAutonomousParkourStarts() > 0) {
					Object link = invokeReplay(traversal, "activeLink");
					if (link != null) {
						BlockPos landing = (BlockPos) recordComponent(link, "landing");
						context.assertEquals(landing, context.getAbsolutePos(SPRINT_LANDING),
								"FIRST WRONG TRANSITION: the ordinary lower fallback won before sprint reach checked the bounded canopy continuation");
						context.assertEquals(CrossedMotionModel.jumpKind(
								(BlockPos) recordComponent(link, "launch"), landing), CrossedMotionModel.JumpKind.SPRINT,
								"the first retained elevated hop must be the 4x2 sprint edge");
						sawSprintFirstHop[0] = true;
					}
				}
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not inspect sprint canopy route", exception);
			}
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
						&& named.getBuildBlocksAvailable() == budget,
					"the bounded elevated sprint continuation must beat terrain work: " + traversal.getDebugSummary());
			if (named.isOnGround()) {
				context.assertTrue(relative.y >= 7.9D,
						"FIRST WRONG TRANSITION: Named dropped below the crown despite a bounded elevated sprint continuation: "
								+ relative + " debug=" + traversal.getDebugSummary());
			}
			if (sawSprintFirstHop[0] && named.isOnGround() && relative.x >= 12.0D && relative.y >= 7.9D) {
				context.assertTrue(traversal.getAutonomousParkourStarts() >= 2,
						"the route must retain or reselect the second elevated hop after the sprint landing");
				named.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 220L) {
				context.throwGameTestException("Named never completed the elevated sprint continuation: "
						+ traversal.getDebugSummary() + " pos=" + relative);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_look_only", tickLimit = 160, required = true)
	public void lookOnlyGoalCannotRotateSprintTakeoffHeading(TestContext context) {
		sprintGapCanopy(context);
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		boolean[] headTurnedAway = {false};
		// A concurrent LOOK-only goal that keeps staring sideways, ticking after traversal every tick.
		Goal staring = new Goal() {
			{
				setControls(java.util.EnumSet.of(Goal.Control.LOOK));
			}

			@Override
			public boolean canStart() {
				return true;
			}

			@Override
			public boolean shouldRunEveryTick() {
				return true;
			}

			@Override
			public void tick() {
				named.getLookControl().lookAt(named.getX(), named.getEyeY(), named.getZ() - 20.0D, 30.0F, 30.0F);
				if (Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(named.getHeadYaw() - named.getYaw())) > 30.0F) {
					headTurnedAway[0] = true;
				}
			}
		};
		GameTestEntityAccess.addGoal(named, 0, staring);
		assertSprintJumpMatchesReality(context, named, () -> { },
				() -> context.assertTrue(headTurnedAway[0],
						"the fixture must actually turn Named's head away from its sprint heading"));
	}

	/**
	 * Sprint counterpart of {@link #assertJumpSimulationMatchesReality}: same takeoff detection and the same
	 * XZ/Y/tick tolerances, plus the sprint lifecycle (off during the ordinary approach, on for the committed
	 * final run-up, at takeoff and in the air, cleared after touchdown and absent from the following pursuit).
	 */
	private static void assertSprintJumpMatchesReality(
			TestContext context, NamedCrewCrossedEntity named, Runnable perTick, Runnable beforeComplete) {
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		Vec3d[] previous = {named.getPos()};
		Vec3d[] previousVelocity = {named.getVelocity()};
		boolean[] previousOnGround = {true};
		boolean[] sawSprintRunUp = {false};
		long[] takeoffTick = {Long.MIN_VALUE};
		long[] touchdownTick = {Long.MIN_VALUE};
		CrossedMotionModel.JumpPrediction[] predicted = {null};
		context.runAtEveryTick(() -> {
			perTick.run();
			Vec3d now = named.getPos();
			try {
				if (touchdownTick[0] != Long.MIN_VALUE) {
					long since = context.getTick() - touchdownTick[0];
					if (since >= 2L) {
						context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
								"FIRST WRONG TRANSITION: sprint leaked past the sprint jump's touchdown into pursuit: since="
										+ since + " debug=" + traversal.getDebugSummary());
					}
					if (since >= 22L) {
						beforeComplete.run();
						named.discard();
						context.complete();
					}
					return;
				}
				if (takeoffTick[0] == Long.MIN_VALUE) {
					boolean tookOff = previousOnGround[0] && !named.isOnGround() && now.y > previous[0].y + 0.2D;
					if (!tookOff) {
						if (hasCommittedSprintReplay(traversal)) {
							context.assertTrue(named.isSprinting() && hasSprintSpeedModifier(named),
									"FIRST WRONG TRANSITION: the committed sprint-jump run-up is not sprinting: pos="
											+ context.getRelative(now) + " debug=" + traversal.getDebugSummary());
							sawSprintRunUp[0] |= isRunningUp(traversal);
						} else {
							context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
									"FIRST WRONG TRANSITION: Named sprinted before committing a sprint-jump run-up: pos="
											+ context.getRelative(now) + " debug=" + traversal.getDebugSummary());
						}
					}
					if (tookOff) {
						context.assertTrue(sawSprintRunUp[0], "Named must sprint through the committed final run-up");
						java.lang.reflect.Field replayField = CrossedTraversalGoal.class.getDeclaredField("parkourReplay");
						replayField.setAccessible(true);
						Object replay = replayField.get(traversal);
						java.lang.reflect.Method activeLink = replay.getClass().getDeclaredMethod("activeLink");
						activeLink.setAccessible(true);
						Object link = activeLink.invoke(replay);
						context.assertTrue(link != null, "takeoff must belong to an active parkour replay");
						BlockPos launch = (BlockPos) recordComponent(link, "launch");
						BlockPos landing = (BlockPos) recordComponent(link, "landing");
						context.assertEquals(landing, context.getAbsolutePos(SPRINT_LANDING),
								"the fixture's only natural progress is the 4x2 sprint landing");
						context.assertEquals(CrossedMotionModel.jumpKind(launch, landing), CrossedMotionModel.JumpKind.SPRINT,
								"the observed jump must be a sprint-jump edge");
						context.assertTrue(named.isSprinting() && hasSprintSpeedModifier(named),
								"Named must take off sprinting with vanilla's sprint speed modifier");
						float takeoffYaw = CrossedMotionModel.takeoff(CrossedMotionModel.JumpKind.SPRINT, landing,
								previous[0].x, previous[0].z, 0.42D).yaw();
						context.assertTrue(Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(named.getYaw() - takeoffYaw))
										< 0.5F,
								"FIRST WRONG TRANSITION: the sprint impulse heading is not the explicit landing heading: yaw="
										+ named.getYaw() + " expected=" + takeoffYaw);
						java.lang.reflect.Field objectiveField = CrossedTraversalGoal.class.getDeclaredField("objective");
						objectiveField.setAccessible(true);
						TraversalObjective objective = (TraversalObjective) objectiveField.get(traversal);
						CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
								named, context.getWorld(), launch, landing,
								previous[0].x, previous[0].y, previous[0].z,
								objective == null ? 0.0D : objective.speed());
						context.assertEquals(input.kind(), CrossedMotionModel.JumpKind.SPRINT,
								"the simulation must model the sprint takeoff");
						// Predict the EXACT takeoff selection the executor uses at this live pose.
						// A fallback-only oracle can silently misjudge valid sprint momentum.
						predicted[0] = CrossedMotionModel.selectTakeoff(input, previousVelocity[0]).prediction();
						takeoffTick[0] = context.getTick() - 1L;
					}
				} else if (named.isOnGround()) {
					CrossedMotionModel.JumpPrediction simulation = predicted[0];
					long realTicks = context.getTick() - takeoffTick[0];
					String detail = "real=" + context.getRelative(now) + " t=" + realTicks
							+ " sim=" + context.getRelative(new Vec3d(simulation.x(), simulation.y(), simulation.z()))
							+ " t=" + simulation.ticks() + " outcome=" + simulation.outcome()
							+ " completes=" + simulation.completes();
					context.assertTrue(Math.hypot(now.x - simulation.x(), now.z - simulation.z()) <= 0.25D
									&& Math.abs(now.y - simulation.y()) <= 0.05D
									&& Math.abs(realTicks - simulation.ticks()) <= 1L,
							"FIRST WRONG TRANSITION: the sprint-jump simulation disagrees with Named's real vanilla touchdown: "
									+ detail);
					context.assertTrue(simulation.completes(),
							"a real successful sprint touchdown must be accepted by the simulation: " + detail);
					context.assertTrue(context.getRelative(now).y >= 7.9D, "Named must land on the strip: " + detail);
					touchdownTick[0] = context.getTick();
				} else {
					context.assertTrue(named.isSprinting() && hasSprintSpeedModifier(named),
							"the committed airborne sprint jump keeps sprint until touchdown: " + context.getRelative(now));
				}
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not compare sprint jump simulation", exception);
			}
			previous[0] = now;
			previousVelocity[0] = named.getVelocity();
			previousOnGround[0] = named.isOnGround();
			if (context.getTick() == 150L) {
				context.throwGameTestException("Named never completed a sprint jump to compare: " + traversal.getDebugSummary()
						+ " pos=" + context.getRelative(named.getPos()));
			}
		});
	}

	/** Runs the sprint fixture until the first airborne sprint tick, then applies one interruption. */
	private static void interruptAirborneSprintJump(
			TestContext context, String batchReason, java.util.function.Consumer<NamedCrewCrossedEntity> interrupt) {
		sprintGapCanopy(context);
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		double feetY = context.getAbsolutePos(SPRINT_SPAWN).getY();
		long[] interruptedAt = {Long.MIN_VALUE};
		context.runAtEveryTick(() -> {
			if (interruptedAt[0] == Long.MIN_VALUE) {
				boolean airborneOverGap = !named.isOnGround() && named.getY() > feetY + 0.15D
						&& context.getRelative(named.getPos()).x > 5.6D;
				if (!airborneOverGap) {
					context.assertTrue(traversal.getAutonomousParkourRunUps() > 0 || !named.isSprinting(),
							"Named must not sprint before committing its sprint-jump run-up");
					if (context.getTick() == 140L) {
						context.throwGameTestException("Named never took off on the sprint jump: " + traversal.getDebugSummary());
					}
					return;
				}
				context.assertTrue(named.isSprinting() && hasSprintSpeedModifier(named),
						"the interrupted jump must be a real sprint jump");
				interrupt.accept(named);
				interruptedAt[0] = context.getTick();
				return;
			}
			long since = context.getTick() - interruptedAt[0];
			if (since >= 1L) {
				context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
						"FIRST WRONG TRANSITION: sprint survived " + batchReason + ": since=" + since
								+ " debug=" + traversal.getDebugSummary());
			}
			if (since >= 30L) {
				named.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_cleanup_abort", tickLimit = 200, required = true)
	public void sprintIsClearedWhenTheLandingVanishesMidAir(TestContext context) {
		interruptAirborneSprintJump(context, "a geometry ABORT", named -> {
			for (int x = 9; x <= 13; x++) {
				context.setBlockState(new BlockPos(x, 7, 10), Blocks.AIR);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_cleanup_target", tickLimit = 200, required = true)
	public void sprintIsClearedWhenTheTargetIsLostMidAir(TestContext context) {
		interruptAirborneSprintJump(context, "target loss", named -> named.setTarget(null));
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_cleanup_stop", tickLimit = 200, required = true)
	public void sprintIsClearedWhenTheTraversalGoalStops(TestContext context) {
		interruptAirborneSprintJump(context, "traversal goal stop", named -> {
			named.getTraversalGoal().stop();
			context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
					"goal stop must clear sprint immediately");
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_run_up_cancel", tickLimit = 200, required = true)
	public void cancelledSprintRunUpClearsSprintBeforeTakeoff(TestContext context) {
		sprintGapCanopy(context);
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		double feetY = context.getAbsolutePos(SPRINT_SPAWN).getY();
		long[] blockedAt = {Long.MIN_VALUE};
		context.runAtEveryTick(() -> {
			if (blockedAt[0] == Long.MIN_VALUE) {
				context.assertTrue(named.isOnGround() || named.getY() <= feetY + 0.15D,
						"the run-up must be cancelled before it ever takes off");
				if (traversal.getAutonomousParkourRunUps() == 0) {
					context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
							"FIRST WRONG TRANSITION: Named sprinted before committing a sprint-jump run-up: pos="
									+ context.getRelative(named.getPos()) + " debug=" + traversal.getDebugSummary());
				}
				if (traversal.getAutonomousParkourRunUps() > 0) {
					try {
						context.assertTrue(hasCommittedSprintReplay(traversal) && isRunningUp(traversal),
								"the committed run-up must be the reversible sprint-jump run-up: " + traversal.getDebugSummary());
					} catch (ReflectiveOperationException exception) {
						throw new IllegalStateException("could not inspect the sprint run-up", exception);
					}
					context.assertTrue(named.isSprinting() && hasSprintSpeedModifier(named),
							"FIRST WRONG TRANSITION: the committed sprint-jump run-up is not sprinting: pos="
									+ context.getRelative(named.getPos()) + " debug=" + traversal.getDebugSummary());
					// A ceiling over the sprint arc appears while Named is still running up on the crown.
					for (int x = 6; x <= 8; x++) {
						for (int z = 4; z <= 12; z++) {
							context.setBlockState(new BlockPos(x, 11, z), Blocks.BEDROCK);
						}
					}
					blockedAt[0] = context.getTick();
				} else if (context.getTick() == 120L) {
					context.throwGameTestException("Named never started the sprint run-up: " + traversal.getDebugSummary());
				}
				return;
			}
			Vec3d relative = context.getRelative(named.getPos());
			context.assertTrue(named.isOnGround() || relative.x < 5.9D,
					"FIRST WRONG TRANSITION: Named took off under the new ceiling: pos=" + relative
							+ " debug=" + traversal.getDebugSummary());
			if (context.getTick() - blockedAt[0] >= 1L) {
				context.assertTrue(!named.isSprinting() && !hasSprintSpeedModifier(named),
						"FIRST WRONG TRANSITION: the cancelled sprint run-up kept sprinting: pos=" + relative
								+ " debug=" + traversal.getDebugSummary());
			}
			if (context.getTick() - blockedAt[0] >= 40L) {
				named.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_vanilla_detour", tickLimit = 260, required = true)
	public void completeVanillaDetourBeatsSprintJump(TestContext context) {
		sprintGapCanopy(context);
		// A complete walkable U-shaped detour from the launch crown around to the landing strip.
		for (int x = 2; x <= 4; x++) {
			for (int z = 9; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 2; x <= 13; x++) {
			for (int z = 11; z <= 13; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			context.assertTrue(traversal.getAutonomousParkourStarts() == 0 && !named.isSprinting(),
					"FIRST WRONG TRANSITION: a sprint jump preempted the complete vanilla detour: pos=" + relative
							+ " debug=" + traversal.getDebugSummary());
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& named.getBuildBlocksAvailable() == budget, "the complete detour must beat terrain work");
			if (named.isOnGround()) {
				context.assertTrue(relative.y >= 7.9D, "Named must stay on the canopy detour: " + relative);
			}
			if (named.isOnGround() && relative.x >= 9.0D && relative.z <= 11.0D) {
				named.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 250L) {
				context.throwGameTestException("Named never walked the complete detour: " + traversal.getDebugSummary()
						+ " pos=" + relative);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p3_sprint_blocked_builds", tickLimit = 320, required = true)
	public void namedCrewBuildsWhenTheSprintArcIsBlocked(TestContext context) {
		sprintGapCanopy(context);
		// Same 4x2 sprint gap, but a ceiling over the arc: no ordinary or sprint jump is physically valid.
		for (int x = 6; x <= 8; x++) {
			for (int z = 4; z <= 12; z++) {
				context.setBlockState(new BlockPos(x, 11, z), Blocks.BEDROCK);
			}
		}
		NamedCrewCrossedEntity named = jumpFixtureNamed(context, SPRINT_SPAWN, SPRINT_TARGET);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		BlockPos absoluteLaunch = context.getAbsolutePos(SPRINT_LAUNCH);
		double length = Math.hypot(4.0D, 2.0D);
		CrossedMotionModel.JumpPrediction bumped = CrossedMotionModel.predictParkourJump(CrossedMotionModel.captureParkourJump(
				named, context.getWorld(), absoluteLaunch, context.getAbsolutePos(SPRINT_LANDING),
				absoluteLaunch.getX() + 0.5D + 4.0D / length * 0.35D, absoluteLaunch.getY(),
				absoluteLaunch.getZ() + 0.5D + 2.0D / length * 0.35D, 1.25D));
		context.assertEquals(bumped.outcome(), "sprint-head-bump",
				"the sprint arc must be rejected by its ceiling contact, not by an incidental miss: " + bumped);
		context.runAtEveryTick(() -> {
			context.assertTrue(traversal.getAutonomousParkourStarts() == 0 && !named.isSprinting(),
					"FIRST WRONG TRANSITION: a sprint jump whose real arc hits the ceiling was approved: "
							+ traversal.getDebugSummary());
			if (traversal.getConstructionStarts() > 0 || traversal.hasPendingConstruction()) {
				named.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 300L) {
				context.throwGameTestException("with no valid natural move the construction fallback must engage: "
						+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos()));
			}
		});
	}

	private static NamedCrewCrossedEntity jumpFixtureNamed(TestContext context, BlockPos spawn, BlockPos targetFeet) {
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		return named;
	}

	/**
	 * Detects Named's real parkour takeoff, simulates that exact link from Named's exact pre-takeoff
	 * position, then compares the predicted touchdown with the real one.
	 */
	private static void assertJumpSimulationMatchesReality(TestContext context, NamedCrewCrossedEntity named) {
		assertJumpSimulationMatchesReality(context, named, () -> { }, yaw -> { }, () -> { });
	}

	private static void assertJumpSimulationMatchesReality(
			TestContext context,
			NamedCrewCrossedEntity named,
			Runnable perTick,
			java.util.function.Consumer<Float> takeoffYawObserver,
			Runnable beforeComplete) {
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		Vec3d[] previous = {named.getPos()};
		Vec3d[] previousVelocity = {named.getVelocity()};
		float[] previousYaw = {named.getYaw()};
		boolean[] previousOnGround = {true};
		long[] takeoffTick = {Long.MIN_VALUE};
			CrossedMotionModel.JumpPrediction[] predicted = {null};
		context.runAtEveryTick(() -> {
			perTick.run();
			Vec3d now = named.getPos();
			try {
				if (takeoffTick[0] == Long.MIN_VALUE) {
					if (previousOnGround[0] && !named.isOnGround() && now.y > previous[0].y + 0.2D) {
						java.lang.reflect.Field replayField = CrossedTraversalGoal.class.getDeclaredField("parkourReplay");
						replayField.setAccessible(true);
						Object replay = replayField.get(traversal);
						java.lang.reflect.Method activeLink = replay.getClass().getDeclaredMethod("activeLink");
						activeLink.setAccessible(true);
						Object link = activeLink.invoke(replay);
						context.assertTrue(link != null, "takeoff must belong to an active parkour replay");
							BlockPos launch = (BlockPos) recordComponent(link, "launch");
							BlockPos landing = (BlockPos) recordComponent(link, "landing");
							java.lang.reflect.Field objectiveField = CrossedTraversalGoal.class.getDeclaredField("objective");
							objectiveField.setAccessible(true);
							TraversalObjective objective = (TraversalObjective) objectiveField.get(traversal);
										CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
												named, context.getWorld(), launch, landing,
												previous[0].x, previous[0].y, previous[0].z,
												objective == null ? 0.0D : objective.speed(), previousYaw[0]);
										predicted[0] = CrossedMotionModel.selectTakeoff(input, previousVelocity[0]).prediction();
							takeoffYawObserver.accept(named.getYaw());
							takeoffTick[0] = context.getTick() - 1L;
					}
				} else if (named.isOnGround()) {
						CrossedMotionModel.JumpPrediction simulation = predicted[0];
						double px = simulation.x();
						double py = simulation.y();
						double pz = simulation.z();
						int pticks = simulation.ticks();
						boolean completes = simulation.completes();
						long realTicks = context.getTick() - takeoffTick[0];
						String detail = "real=" + context.getRelative(now) + " t=" + realTicks
								+ " sim=" + context.getRelative(new Vec3d(px, py, pz)) + " t=" + pticks
								+ " outcome=" + simulation.outcome() + " completes=" + completes;
					context.assertTrue(Math.hypot(now.x - px, now.z - pz) <= 0.25D && Math.abs(now.y - py) <= 0.05D
							&& Math.abs(realTicks - pticks) <= 1L,
							"FIRST WRONG TRANSITION: the jump simulation disagrees with Named's real vanilla touchdown: " + detail);
						context.assertTrue(completes, "a real successful touchdown must be accepted by the simulation: " + detail);
						beforeComplete.run();
						named.discard();
					context.complete();
					return;
				}
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not compare jump simulation", exception);
			}
					previous[0] = now;
					previousVelocity[0] = named.getVelocity();
					previousYaw[0] = named.getYaw();
				previousOnGround[0] = named.isOnGround();
			if (context.getTick() == 130L) {
				context.throwGameTestException("Named never made a parkour jump to compare: " + traversal.getDebugSummary());
			}
		});
	}

	private static float yawToward(double targetX, double targetZ, double actorX, double actorZ) {
		return (float) (net.minecraft.util.math.MathHelper.atan2(targetZ - actorZ, targetX - actorX)
				* 180.0F / (float) Math.PI) - 90.0F;
	}

	private static Object recordComponent(Object record, String name) throws ReflectiveOperationException {
		java.lang.reflect.Method accessor = record.getClass().getDeclaredMethod(name);
		accessor.setAccessible(true);
		return accessor.invoke(record);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "parkour_terrain_revision_hook", required = true)
	public void serverBlockChangesAdvanceParkourTerrainRevisionOnlyWhereTheyHappen(TestContext context) {
		BlockPos regionMin = context.getAbsolutePos(new BlockPos(2, 4, 2));
		BlockPos regionMax = context.getAbsolutePos(new BlockPos(6, 8, 6));
		long before = com.branrod.crossednomad.util.ParkourTerrainRevision.revision(
				context.getWorld(), regionMin, regionMax);
		context.setBlockState(new BlockPos(4, 6, 4), persistentLeaves());
		long afterInside = com.branrod.crossednomad.util.ParkourTerrainRevision.revision(
				context.getWorld(), regionMin, regionMax);
		context.assertTrue(afterInside != before,
				"FIRST WRONG TRANSITION: a real server block change inside the probed region must advance its revision");
		BlockPos farAbove = context.getAbsolutePos(new BlockPos(4, 6, 4)).up(48);
		context.getWorld().setBlockState(farAbove, Blocks.STONE.getDefaultState());
		context.getWorld().setBlockState(farAbove, Blocks.AIR.getDefaultState());
		context.assertEquals(com.branrod.crossednomad.util.ParkourTerrainRevision.revision(
				context.getWorld(), regionMin, regionMax), afterInside,
				"a change in another chunk section must not invalidate this region");
		context.complete();
	}

	/** Feeds the goal's own player trail one real ground -> airborne -> ground jump, landing just before now. */
	private static void recordDemonstratedJump(
			TestContext context, CrossedTraversalGoal traversal, UUID playerId, BlockPos launch, BlockPos landing) {
		recordDemonstratedJump(context, traversal, playerId, launch, landing, 0L);
	}

	private static void recordDemonstratedJump(
			TestContext context, CrossedTraversalGoal traversal, UUID playerId, BlockPos launch, BlockPos landing,
			long ticksAgo) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField("parkourTrail");
			field.setAccessible(true);
			Object trail = field.get(traversal);
			java.lang.reflect.Method observe = trail.getClass().getDeclaredMethod(
					"observe", UUID.class, BlockPos.class, Vec3d.class, boolean.class, long.class);
			observe.setAccessible(true);
			BlockPos absoluteLaunch = context.getAbsolutePos(launch);
			BlockPos absoluteLanding = context.getAbsolutePos(landing);
			Vec3d launchPos = Vec3d.ofBottomCenter(absoluteLaunch);
			Vec3d landingPos = Vec3d.ofBottomCenter(absoluteLanding);
			long now = context.getWorld().getTime() - ticksAgo;
			observe.invoke(trail, playerId, absoluteLaunch, launchPos, true, now - 6L);
			Vec3d rising = launchPos.lerp(landingPos, 0.3D);
			observe.invoke(trail, playerId, absoluteLaunch, new Vec3d(rising.x, launchPos.y + 0.6D, rising.z), false, now - 4L);
			observe.invoke(trail, playerId, absoluteLanding, landingPos.add(0.0D, 0.3D, 0.0D), false, now - 2L);
			Object recorded = observe.invoke(trail, playerId, absoluteLanding, landingPos, true, now - 1L);
			context.assertTrue(recorded != null, "fixture must record a real demonstrated player jump");
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("could not record demonstrated jump", exception);
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_real_arc_clearance",
			tickLimit = 100, required = true)
	public void namedCrewRejectsFourCellJumpWhoseRealArcHitsLowCeiling(TestContext context) {
		elevatedVoidArena(context);
		BlockPos spawn = new BlockPos(3, 8, 7);
		BlockPos targetFeet = new BlockPos(11, 8, 7);
		for (int x = 2; x <= 5; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		for (int x = 9; x <= 12; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		// Old validation peaks the feet at only +0.85 and starts from the cell center. Named's
		// real 1.21.1 jump rises about 1.25 blocks, so this band intersects the real body arc.
		for (int x = 7; x <= 8; x++) {
			for (int z = 4; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 11, z), Blocks.BEDROCK);
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		context.runAtEveryTick(() -> {
			context.assertEquals(traversal.getAutonomousParkourStarts(), 0,
					"FIRST WRONG TRANSITION: physical validation approved a jump whose real vanilla arc hits the ceiling");
			if (context.getTick() == 80L || traversal.getConstructionStarts() > 0 || traversal.getBreachStarts() > 0) {
				named.discard();
				player.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "autonomous_parkour_canopy_continuity", tickLimit = 220, required = true)
	public void namedCrewKeepsCanopyHeightAcrossConsecutiveAutonomousJumps(TestContext context) {
		arena(context);
		for (int x = 1; x <= 6; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.AIR);
				context.setBlockState(new BlockPos(x, 0, z), Blocks.LAVA);
				context.setBlockState(new BlockPos(x, 7, z), Blocks.AIR);
			}
		}

		BlockPos launch = new BlockPos(2, 4, 2);
		BlockPos staging = new BlockPos(2, 4, 5);
		BlockPos continuation = new BlockPos(5, 4, 5);
		BlockPos targetFeet = new BlockPos(6, 4, 2);
		BlockPos lowerShortcut = new BlockPos(5, 2, 2);
		for (BlockPos feet : List.of(launch, staging, continuation, targetFeet)) {
			context.setBlockState(feet.down(), Blocks.OAK_LOG);
		}
		context.setBlockState(lowerShortcut.down(), Blocks.BEDROCK);

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		double canopyFeetY = context.getAbsolutePos(launch).getY();
		boolean[] wasAirborne = {false};
		int[] landings = {0};

		context.runAtEveryTick(() -> {
			context.assertEquals(named.getBuildBlocksAvailable(), budget,
					"canopy parkour must not spend construction budget");
			context.assertEquals(traversal.getConstructionStarts(), 0,
					"safe canopy continuation must beat construction");

			// A run-up can briefly flicker off-ground while still at crown height. Count only
			// genuine jump lift, matching the single-gap physical parkour acceptance contract.
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				wasAirborne[0] = true;
			}
			if (named.isOnGround() && wasAirborne[0]) {
				landings[0]++;
				wasAirborne[0] = false;
				Vec3d relative = context.getRelative(named.getPos());
				BlockPos expected = landings[0] == 1 ? staging : continuation;
				Vec3d expectedCenter = Vec3d.ofBottomCenter(expected);
				context.assertTrue(relative.squaredDistanceTo(expectedCenter) <= 1.6D,
						"FIRST WRONG TRANSITION: landing " + landings[0]
								+ " must stay on the elevated canopy route, expected=" + expected
								+ " actual=" + relative + " debug=" + traversal.getDebugSummary());
				if (landings[0] >= 2) {
					named.discard();
					player.discard();
					context.complete();
					return;
				}
			}
			if (context.getTick() == 210L) {
				context.throwGameTestException("Named did not complete two elevated autonomous jumps: "
						+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos())
						+ " landings=" + landings[0]);
			}
			});
		}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_irregular_crown_takeoff",
			tickLimit = 190, required = true)
	public void namedCrewRunsToUsefulSideEdgeOnIrregularCrown(TestContext context) {
		elevatedVoidArena(context);
		BlockPos launch = new BlockPos(5, 8, 5);
		BlockPos usefulTakeoff = new BlockPos(6, 8, 8);
		BlockPos landing = new BlockPos(8, 8, 10);
		BlockPos targetFeet = new BlockPos(14, 8, 5);
		for (BlockPos feet : List.of(
				launch,
				new BlockPos(5, 8, 6), new BlockPos(5, 8, 7), new BlockPos(5, 8, 8),
				new BlockPos(6, 8, 5), new BlockPos(6, 8, 6), new BlockPos(6, 8, 7), usefulTakeoff,
				new BlockPos(7, 8, 5), new BlockPos(7, 8, 6),
				new BlockPos(8, 8, 5), new BlockPos(8, 8, 6),
				landing, targetFeet)) {
			context.setBlockState(feet.down(), persistentLeaves());
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(targetFeet)), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		double canopyFeetY = context.getAbsolutePos(launch).getY();
		boolean[] airborne = {false};

		context.runAtEveryTick(() -> {
			Vec3d relative = context.getRelative(named.getPos());
			if (!named.isOnGround() && named.getY() > canopyFeetY + 0.15D) {
				airborne[0] = true;
			}
			context.assertEquals(named.getBuildBlocksAvailable(), budget,
					"the useful crown-edge jump must not spend construction budget");
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"the physically reachable side-edge jump must beat terrain mutation: " + traversal.getDebugSummary());
			if (named.isOnGround()) {
				context.assertTrue(relative.y >= 7.9D,
						"FIRST WRONG TRANSITION: Named fell off the crown instead of using the reachable side takeoff: "
								+ relative + " debug=" + traversal.getDebugSummary());
			}

			if (named.isOnGround() && relative.squaredDistanceTo(Vec3d.ofBottomCenter(landing)) <= 1.6D) {
				context.assertTrue(airborne[0],
						"the side-edge crossing must be a physical jump, never a path/teleport shortcut");
				context.assertTrue(traversal.getAutonomousParkourStarts() > 0,
						"the irregular-crown landing must come from autonomous parkour");
				named.discard();
				player.discard();
				context.complete();
				return;
			}

			if (context.getTick() == 180L) {
				context.throwGameTestException("Named never used the useful side takeoff " + usefulTakeoff
						+ " -> " + landing + ": " + traversal.getDebugSummary() + " pos=" + relative);
			}
		});
	}

	private record Crown(int minX, int maxX, int minZ, int maxZ, int topY) {
		boolean contains(double x, double z) {
			return x >= this.minX && x < this.maxX + 1 && z >= this.minZ && z < this.maxZ + 1;
		}

		int feetY() {
			return this.topY + 1;
		}
	}

		private static final String GROUND_PURSUIT_DEBUG_TAG = "crossed_nomad.ground_pursuit_debug";
		private static final double GROUND_PURSUIT_PLAYER_SPRINT_PACE = 0.28D;
		private static final long GROUND_PURSUIT_SAMPLE_START = 10L;
		private static final long GROUND_PURSUIT_SAMPLE_END = 50L;

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "broad_canopy_sprint_pace",
				tickLimit = 45, required = true)
		public void namedPacesSprintingPlayerOnBroadSafeCanopyButNotNarrowLedge(TestContext context) {
			int broadZ = 4;
			int narrowZ = 11;
			for (int x = 1; x < 31; x++) {
				for (int z = broadZ - 2; z <= broadZ + 2; z++) {
					context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
				}
				context.setBlockState(new BlockPos(x, 7, narrowZ), persistentLeaves());
			}
			var broadPlayer = context.createMockPlayer(GameMode.SURVIVAL);
			var narrowPlayer = context.createMockPlayer(GameMode.SURVIVAL);
			broadPlayer.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(
					new BlockPos(25, 8, broadZ))), -90.0F, 0.0F);
			narrowPlayer.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(
					new BlockPos(25, 8, narrowZ))), -90.0F, 0.0F);
			broadPlayer.setSprinting(true);
			narrowPlayer.setSprinting(true);
			NamedCrewCrossedEntity broad = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
					new BlockPos(5, 8, broadZ));
			NamedCrewCrossedEntity narrow = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
					new BlockPos(5, 8, narrowZ));
			broad.setOnGround(true);
			narrow.setOnGround(true);
			context.runAtTick(2, () -> {
				context.assertTrue(broad.getTraversalPursuitSpeed(broadPlayer) >= 1.25D,
						"FIRST WRONG TRANSITION: a broad, fully supported leaf crown unnecessarily disables fast pursuit");
				context.assertEquals(narrow.getTraversalPursuitSpeed(narrowPlayer),
						narrow.getTraversalPursuitSpeed(),
						"unsafe one-wide canopy edges must keep ordinary conservative pursuit speed");
				broad.discard();
				narrow.discard();
				broadPlayer.discard();
				narrowPlayer.discard();
				context.complete();
			});
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "broad_canopy_live_chase_pace",
				tickLimit = 85, required = true)
		public void namedPhysicallyKeepsPaceWithSprintingPlayerOnSafeLeafRunway(TestContext context) {
			int centerZ = 7;
			for (int x = 0; x < 32; x++) {
				for (int z = centerZ - 2; z <= centerZ + 2; z++) {
					context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
				}
			}
			for (int x : List.of(0, 15, 31)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 8, centerZ)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
			var player = context.createMockPlayer(GameMode.SURVIVAL);
			player.setInvulnerable(true);
			player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(14.5D, 8.0D, centerZ + 0.5D)),
					-90.0F, 0.0F);
			player.setSprinting(true);
			player.setOnGround(true);
			NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
					new BlockPos(3, 8, centerZ));
			GameTestEntityAccess.restoreDefaultGoals(named);
			GameTestEntityAccess.clearTargetGoals(named);
			named.refreshPositionAndAngles(
					context.getAbsolute(new Vec3d(3.5D, 8.0D, centerZ + 0.5D)), -90.0F, 0.0F);
			named.setOnGround(true);
			named.setPersistent();
			named.refreshBuildBlockBudget();
			named.setTarget(player);
			CrossedTraversalGoal traversal = named.getTraversalGoal();
			double[] startX = {Double.NaN};
			double[] startGap = {Double.NaN};
			context.runAtEveryTick(() -> {
				long tick = context.getTick();
				double playerX = 14.5D + Math.min(tick, GROUND_PURSUIT_SAMPLE_END)
						* GROUND_PURSUIT_PLAYER_SPRINT_PACE;
				player.refreshPositionAndAngles(context.getAbsolute(
						new Vec3d(playerX, 8.0D, centerZ + 0.5D)), -90.0F, 0.0F);
				player.setSprinting(true);
				player.setOnGround(true);
				context.assertTrue(traversal.getConstructionStarts() == 0,
						"fully supported leaf runway must not require construction");
				if (tick == GROUND_PURSUIT_SAMPLE_START) {
					startX[0] = named.getX();
					startGap[0] = player.getX() - named.getX();
				}
				if (tick == GROUND_PURSUIT_SAMPLE_END) {
					double pace = (named.getX() - startX[0])
							/ (GROUND_PURSUIT_SAMPLE_END - GROUND_PURSUIT_SAMPLE_START);
					double gap = player.getX() - named.getX();
					context.assertTrue(pace >= GROUND_PURSUIT_PLAYER_SPRINT_PACE - 0.02D,
							"FIRST WRONG TRANSITION: real leaf-canopy chase is slower than a sprinting player: pace="
									+ pace + " gap=" + startGap[0] + " -> " + gap + " " + traversal.getDebugSummary());
					context.assertTrue(gap <= startGap[0] + 0.25D,
							"safe canopy pursuit must not lose ground to a sprinting player: gap="
									+ startGap[0] + " -> " + gap + " pace=" + pace);
					named.discard();
					player.discard();
					context.complete();
				}
			});
		}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "ground_pursuit_unneeded_jumps",
			tickLimit = 80, required = true)
	public void namedGroundPursuitDoesNotWastePaceOnUnneededJumps(TestContext context) {
		int stoneZ = 4;
		int partialZ = 11;
		groundPursuitRunway(context, stoneZ, false);
		groundPursuitRunway(context, partialZ, true);

		var stonePlayer = context.createMockPlayer(GameMode.SURVIVAL);
		var partialPlayer = context.createMockPlayer(GameMode.SURVIVAL);
		stonePlayer.setInvulnerable(true);
		partialPlayer.setInvulnerable(true);
		placeGroundPursuitPlayer(context, stonePlayer, 0L, stoneZ, false);
		placeGroundPursuitPlayer(context, partialPlayer, 0L, partialZ, true);

		NamedCrewCrossedEntity stoneNamed = groundPursuitNamed(context, 3.5D, stoneZ, false, stonePlayer);
		NamedCrewCrossedEntity partialNamed = groundPursuitNamed(context, 3.5D, partialZ, true, partialPlayer);
		NamedCrewCrossedEntity[] actors = {stoneNamed, partialNamed};
		net.minecraft.entity.player.PlayerEntity[] players = {stonePlayer, partialPlayer};
		String[] lanes = {"stone", "partial"};

		boolean[] wasGrounded = {stoneNamed.isOnGround(), partialNamed.isOnGround()};
		int[] poweredTakeoffs = {0, 0};
		int[] completePathSamples = {0, 0};
		double[] sampleStartX = {Double.NaN, Double.NaN};
		double[] sampleStartGap = {Double.NaN, Double.NaN};

		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			placeGroundPursuitPlayer(context, stonePlayer, tick, stoneZ, false);
			placeGroundPursuitPlayer(context, partialPlayer, tick, partialZ, true);

			for (int i = 0; i < actors.length; i++) {
				NamedCrewCrossedEntity named = actors[i];
				CrossedTraversalGoal traversal = named.getTraversalGoal();
				Path path = named.getNavigation().getCurrentPath();
				if (path != null && path.reachesTarget()) {
					completePathSamples[i]++;
				}
				boolean grounded = named.isOnGround();
				if (wasGrounded[i] && !grounded && named.getVelocity().y > 0.08D) {
					poweredTakeoffs[i]++;
				}
				wasGrounded[i] = grounded;

				context.assertEquals(traversal.getAutonomousParkourStarts(), 0,
						"FIRST WRONG TRANSITION: open-ground " + lanes[i] + " pursuit invented parkour: "
								+ traversal.getDebugSummary());
				context.assertEquals(traversal.getConstructionStarts(), 0,
						"FIRST WRONG TRANSITION: open-ground " + lanes[i] + " pursuit attempted construction: "
								+ traversal.getDebugSummary());
				context.assertTrue(Math.abs(context.getRelative(named.getPos()).z - (lanes[i].equals("stone") ? stoneZ + 0.5D : partialZ + 0.5D)) < 1.25D,
						"FIRST WRONG TRANSITION: open-ground " + lanes[i] + " pursuit wandered laterally: pos="
								+ context.getRelative(named.getPos()) + " debug=" + traversal.getDebugSummary());

				if (tick == GROUND_PURSUIT_SAMPLE_START) {
					sampleStartX[i] = named.getX();
					sampleStartGap[i] = players[i].getX() - named.getX();
				}
				if (tick == GROUND_PURSUIT_SAMPLE_END) {
					double pace = (named.getX() - sampleStartX[i])
							/ (GROUND_PURSUIT_SAMPLE_END - GROUND_PURSUIT_SAMPLE_START);
					double gap = players[i].getX() - named.getX();
					context.assertEquals(poweredTakeoffs[i], 0,
							"FIRST WRONG TRANSITION: " + lanes[i] + " chase used unnecessary powered jumps; count="
									+ poweredTakeoffs[i] + " pace=" + pace + " debug=" + traversal.getDebugSummary());
					context.assertTrue(pace >= GROUND_PURSUIT_PLAYER_SPRINT_PACE - 0.02D,
							"FIRST WRONG TRANSITION: " + lanes[i] + " chase fell below sprinting-player pace: pace="
									+ pace + " targetPace=" + GROUND_PURSUIT_PLAYER_SPRINT_PACE
									+ " jumps=" + poweredTakeoffs[i] + " debug=" + traversal.getDebugSummary());
					context.assertTrue(gap <= sampleStartGap[i] + 0.25D,
							"FIRST WRONG TRANSITION: " + lanes[i] + " chase lost ground despite its higher movement budget: gap "
									+ sampleStartGap[i] + " -> " + gap + " pace=" + pace + " debug=" + traversal.getDebugSummary());
					context.assertTrue(completePathSamples[i] >= 12,
							"fixture requires repeated complete vanilla routes on " + lanes[i] + " lane; samples="
									+ completePathSamples[i] + " debug=" + traversal.getDebugSummary());
				}
			}

			if (tick == GROUND_PURSUIT_SAMPLE_END) {
				stoneNamed.discard();
				partialNamed.discard();
				stonePlayer.discard();
				partialPlayer.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "hunter_ground_pursuit_sprint_pace",
			tickLimit = 80, required = true)
	public void hunterGroundPursuitMatchesSprintingPlayerPace(TestContext context) {
		int centerZ = 7;
		groundPursuitRunway(context, centerZ, false);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		placeGroundPursuitPlayer(context, player, 0L, centerZ, false);

		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, centerZ));
		GameTestEntityAccess.restoreDefaultGoals(hunter);
		GameTestEntityAccess.clearTargetGoals(hunter);
		hunter.refreshPositionAndAngles(
				context.getAbsolute(new Vec3d(3.5D, groundPursuitFeetY(3.5D, false), centerZ + 0.5D)),
				-90.0F,
				0.0F);
		hunter.setOnGround(true);
		hunter.setPersistent();
		hunter.refreshBuildBlockBudget();
		hunter.setTarget(player);
		hunter.addCommandTag(GROUND_PURSUIT_DEBUG_TAG);

		boolean[] wasGrounded = {hunter.isOnGround()};
		int[] poweredTakeoffs = {0};
		int[] completePathSamples = {0};
		double[] sampleStartX = {Double.NaN};
		double[] sampleStartGap = {Double.NaN};

		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			placeGroundPursuitPlayer(context, player, tick, centerZ, false);
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			Path path = hunter.getNavigation().getCurrentPath();
			if (path != null && path.reachesTarget()) {
				completePathSamples[0]++;
			}
			boolean grounded = hunter.isOnGround();
			if (wasGrounded[0] && !grounded && hunter.getVelocity().y > 0.08D) {
				poweredTakeoffs[0]++;
			}
			wasGrounded[0] = grounded;

			context.assertEquals(traversal.getAutonomousParkourStarts(), 0,
					"FIRST WRONG TRANSITION: open-ground Hunter pursuit invented parkour: " + traversal.getDebugSummary());
			context.assertEquals(traversal.getConstructionStarts(), 0,
					"FIRST WRONG TRANSITION: open-ground Hunter pursuit attempted construction: " + traversal.getDebugSummary());
			context.assertTrue(Math.abs(context.getRelative(hunter.getPos()).z - (centerZ + 0.5D)) < 1.25D,
					"FIRST WRONG TRANSITION: open-ground Hunter pursuit wandered laterally: pos="
							+ context.getRelative(hunter.getPos()) + " debug=" + traversal.getDebugSummary());

			if (tick == GROUND_PURSUIT_SAMPLE_START) {
				sampleStartX[0] = hunter.getX();
				sampleStartGap[0] = player.getX() - hunter.getX();
			}
			if (tick == GROUND_PURSUIT_SAMPLE_END) {
				double pace = (hunter.getX() - sampleStartX[0])
						/ (GROUND_PURSUIT_SAMPLE_END - GROUND_PURSUIT_SAMPLE_START);
				double gap = player.getX() - hunter.getX();
				context.assertEquals(poweredTakeoffs[0], 0,
						"FIRST WRONG TRANSITION: Hunter chase used unnecessary powered jumps; count="
								+ poweredTakeoffs[0] + " pace=" + pace + " debug=" + traversal.getDebugSummary());
				context.assertTrue(pace >= GROUND_PURSUIT_PLAYER_SPRINT_PACE - 0.005D,
						"FIRST WRONG TRANSITION: Hunter chase fell below sprinting-player pace: pace=" + pace
								+ " targetPace=" + GROUND_PURSUIT_PLAYER_SPRINT_PACE + " debug=" + traversal.getDebugSummary());
				context.assertTrue(gap <= sampleStartGap[0] + 0.25D,
						"FIRST WRONG TRANSITION: Hunter chase lost ground: gap " + sampleStartGap[0] + " -> " + gap
								+ " pace=" + pace + " debug=" + traversal.getDebugSummary());
				context.assertTrue(completePathSamples[0] >= 12,
						"fixture requires repeated complete vanilla routes for Hunter; samples=" + completePathSamples[0]
								+ " debug=" + traversal.getDebugSummary());
				hunter.discard();
				player.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "ground_pursuit_one_block_step_down",
			tickLimit = 100, required = true)
	public void namedPursuitDoesNotCircleAfterOneBlockTargetStepDown(TestContext context) {
		int centerZ = 7;
		groundPursuitStepDownRunway(context, centerZ);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		placeStepDownPlayer(context, player, 0L, centerZ);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 6, centerZ));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.refreshPositionAndAngles(context.getAbsolute(new Vec3d(2.5D, 6.0D, centerZ + 0.5D)), -90.0F, 0.0F);
		named.setOnGround(true);
		named.setPersistent();
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag(GROUND_PURSUIT_DEBUG_TAG);
		CrossedTraversalGoal traversal = named.getTraversalGoal();

		Vec3d[] previous = {context.getRelative(named.getPos())};
		boolean[] targetSteppedDown = {false};
		boolean[] wasGrounded = {true};
		int[] poweredTakeoffs = {0};
		int[] completePathSamples = {0};

		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			placeStepDownPlayer(context, player, tick, centerZ);
			targetSteppedDown[0] |= context.getRelative(player.getPos()).y < 5.5D;
			Path path = named.getNavigation().getCurrentPath();
			if (path != null && path.reachesTarget()) {
				completePathSamples[0]++;
			}

			Vec3d relative = context.getRelative(named.getPos());
			Vec3d delta = relative.subtract(previous[0]);
			boolean grounded = named.isOnGround();
			if (wasGrounded[0] && !grounded && named.getVelocity().y > 0.08D) {
				poweredTakeoffs[0]++;
			}
			wasGrounded[0] = grounded;

			context.assertEquals(traversal.getAutonomousParkourStarts(), 0,
					"FIRST WRONG TRANSITION: one-block ground descent invented parkour: " + traversal.getDebugSummary());
			context.assertEquals(traversal.getConstructionStarts(), 0,
					"FIRST WRONG TRANSITION: one-block ground descent attempted construction: " + traversal.getDebugSummary());

			if (targetSteppedDown[0] && delta.horizontalLengthSquared() >= 0.0025D) {
				Vec3d targetRelative = context.getRelative(player.getPos());
				Vec3d toward = targetRelative.subtract(previous[0]).multiply(1.0D, 0.0D, 1.0D);
				double dot = toward.horizontalLengthSquared() < 1.0E-6D
						? 1.0D
						: (delta.x * toward.x + delta.z * toward.z)
								/ Math.sqrt(delta.horizontalLengthSquared() * toward.horizontalLengthSquared());
				context.assertTrue(delta.x >= -0.08D && dot >= -0.20D,
						"FIRST WRONG TRANSITION: Named reversed into a quick circle after the player's one-block step-down: delta="
								+ delta + " dot=" + dot + " pos=" + relative + " target=" + targetRelative
								+ " debug=" + traversal.getDebugSummary());
				context.assertTrue(Math.abs(relative.z - (centerZ + 0.5D)) < 1.0D,
						"FIRST WRONG TRANSITION: Named circled sideways after the player's one-block step-down: pos="
								+ relative + " debug=" + traversal.getDebugSummary());
			}
			previous[0] = relative;

			boolean crossedLowerEdge = targetSteppedDown[0] && grounded && relative.x >= 15.25D && relative.y < 5.5D;
			if (crossedLowerEdge) {
				context.assertEquals(poweredTakeoffs[0], 0,
						"one-block descent must not require a powered jump; count=" + poweredTakeoffs[0]
								+ " debug=" + traversal.getDebugSummary());
				context.assertTrue(completePathSamples[0] >= 8,
						"fixture requires repeated complete vanilla paths before the descent; samples="
								+ completePathSamples[0] + " debug=" + traversal.getDebugSummary());
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (tick == 90L) {
				context.throwGameTestException("Named never completed the ordinary one-block descent: pos=" + relative
						+ " target=" + context.getRelative(player.getPos()) + " jumps=" + poweredTakeoffs[0]
						+ " debug=" + traversal.getDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "complete_pursuit_stall_recovery",
			tickLimit = 150, required = true)
	public void completeWalkingPathRecoversAfterPhysicalMotionStops(TestContext context) {
		groundPursuitRunway(context, 7, false);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(25.5D, 2.0D, 7.5D)), 0, 0);
		player.setOnGround(true);

		NamedCrewCrossedEntity named = groundPursuitNamed(context, 3.5D, 7, false, player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		Vec3d pinned = context.getAbsolute(new Vec3d(3.5D, 2.0D, 7.5D));
		boolean[] sawCompletePath = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			// A controllable physical stall with unchanged, walkable terrain:
			// the test holds the actor at its starting stand, then releases it.
			if (tick <= 54L) {
				named.refreshPositionAndAngles(pinned, -90.0F, 0.0F);
				named.setOnGround(true);
			}
			Path live = named.getNavigation().getCurrentPath();
			sawCompletePath[0] |= live != null && live.reachesTarget() && !live.isFinished();
			context.assertTrue(named.isAlive() && named.getTarget() == player,
					"a physically stalled chase must retain its original valid player target");
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"a safe, fully traversable runway never justifies terrain modifications");
			if (tick == 54L) {
				context.assertTrue(sawCompletePath[0] && traversal.getStalledPursuitRecoveries() >= 1,
						"FIRST WRONG TRANSITION: a complete safe path must not suppress physical stall recovery: "
								+ traversal.getDebugSummary());
			}
			if (tick == 130L) {
				context.assertTrue(context.getRelative(named.getPos()).x >= 8.0D,
						"after the blocking condition clears, pursuit must resume real ground movement: "
								+ context.getRelative(named.getPos()) + " " + traversal.getDebugSummary());
				context.assertTrue(traversal.getStalledPursuitRecoveries() <= 2,
						"stall recovery must remain throttled without a path-search storm");
				named.discard();
				player.discard();
				context.complete();
			}
		});
	}

	private static void groundPursuitRunway(TestContext context, int centerZ, boolean partial) {
		for (int x = 0; x < 32; x++) {
			for (int z = centerZ - 2; z <= centerZ + 2; z++) {
				context.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, 1, z), partial && groundPursuitUsesSlab(x)
						? Blocks.STONE_SLAB.getDefaultState()
						: Blocks.STONE.getDefaultState());
				for (int y = 2; y < 8; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x : List.of(0, 15, 31)) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, centerZ)));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

	private static boolean groundPursuitUsesSlab(int x) {
		int phase = Math.floorMod(x, 8);
		return phase == 4 || phase == 5;
	}

	private static double groundPursuitFeetY(double x, boolean partial) {
		return partial && groundPursuitUsesSlab((int) Math.floor(x)) ? 1.5D : 2.0D;
	}

	private static void placeGroundPursuitPlayer(
			TestContext context,
			net.minecraft.entity.player.PlayerEntity player,
			long tick,
			int centerZ,
		boolean partial) {
		double x = 13.5D + Math.min(tick, GROUND_PURSUIT_SAMPLE_END) * GROUND_PURSUIT_PLAYER_SPRINT_PACE;
		double y = groundPursuitFeetY(x, partial);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, y, centerZ + 0.5D)), -90.0F, 0.0F);
		player.setSprinting(true);
		player.setOnGround(true);
	}

	private static NamedCrewCrossedEntity groundPursuitNamed(
			TestContext context,
			double x,
			int centerZ,
			boolean partial,
			net.minecraft.entity.player.PlayerEntity player) {
		NamedCrewCrossedEntity named = context.spawnEntity(
				ModEntities.NAMED_CREW_CROSSED,
				new BlockPos((int) Math.floor(x), 2, centerZ));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.refreshPositionAndAngles(
				context.getAbsolute(new Vec3d(x, groundPursuitFeetY(x, partial), centerZ + 0.5D)),
				-90.0F,
				0.0F);
		named.setOnGround(true);
		named.setPersistent();
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag(GROUND_PURSUIT_DEBUG_TAG);
		return named;
	}

	private static void groundPursuitStepDownRunway(TestContext context, int centerZ) {
		for (int x = 0; x < 32; x++) {
			for (int z = centerZ - 2; z <= centerZ + 2; z++) {
				for (int y = 2; y < 10; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
				context.setBlockState(new BlockPos(x, x < 15 ? 5 : 4, z), Blocks.STONE);
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
			}
		}
		for (int x : List.of(0, 15, 31)) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 6, centerZ)));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

	private static void placeStepDownPlayer(
			TestContext context,
			net.minecraft.entity.player.PlayerEntity player,
			long tick,
			int centerZ) {
		double x = 13.5D + Math.min(tick, 20L) * 0.22D;
		double y = x < 15.0D ? 6.0D : 5.0D;
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, y, centerZ + 0.5D)), -90.0F, 0.0F);
		player.setOnGround(true);
	}

	private static final List<Crown> CHASE_CANOPY = List.of(
			new Crown(1, 3, 6, 8, 7),
			new Crown(6, 7, 6, 8, 7),
			new Crown(9, 10, 9, 11, 7),
			new Crown(13, 14, 9, 10, 8),
			new Crown(16, 17, 6, 8, 8),
			new Crown(20, 21, 6, 8, 8),
			new Crown(24, 26, 5, 8, 8));
	private static final List<Vec3d> CHASE_PLAYER_ROUTE = List.of(
			new Vec3d(10.0D, 8.0D, 10.5D),
			new Vec3d(14.0D, 9.0D, 10.0D),
			new Vec3d(17.0D, 9.0D, 7.5D),
			new Vec3d(21.0D, 9.0D, 7.5D),
			new Vec3d(25.5D, 9.0D, 7.0D));
	private static final long CHASE_PLAYER_START_TICK = 30L;
	private static final double CHASE_PLAYER_SPEED = 0.12D;

	// A live player keeps running across separated crowns. Named must follow on the canopy with
	// real jumps, never falling to the floor or building, and must carry route intent across at
	// least one landing instead of searching from scratch at every stand.
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_moving_canopy_pursuit",
			tickLimit = 420, required = true)
	public void namedCrewPursuesMovingPlayerAcrossCanopyWithRetainedRouteIntent(TestContext context) {
		elevatedVoidArena(context);
		for (Crown crown : CHASE_CANOPY) {
			for (int x = crown.minX(); x <= crown.maxX(); x++) {
				for (int z = crown.minZ(); z <= crown.maxZ(); z++) {
					context.setBlockState(new BlockPos(x, crown.topY(), z), persistentLeaves());
				}
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		placeChasePlayer(context, player, 0L);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 8, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		Map<BlockPos, BlockState> canopy = snapshotCanopy(context);
		Vec3d[] previous = {null};
		boolean[] wasAirborne = {false};
		int[] crownLandings = {0};
		int[] lastCrown = {0};

		context.runAtEveryTick(() -> {
			placeChasePlayer(context, player, context.getTick());
			context.assertEquals(named.getBuildBlocksAvailable(), budget, "canopy pursuit must not spend construction budget");
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"a jumpable canopy route must beat terrain mutation: " + traversal.getDebugSummary());
			canopy.forEach((pos, state) -> context.assertEquals(context.getBlockState(pos), state,
					"canopy pursuit must not alter the canopy: " + pos));

			Vec3d relative = context.getRelative(named.getPos());
			if (previous[0] != null) {
				double dx = relative.x - previous[0].x;
				double dz = relative.z - previous[0].z;
				context.assertTrue(dx * dx + dz * dz <= 1.0D,
						"parkour must be physical movement, never a teleport: " + previous[0] + " -> " + relative);
			}
			previous[0] = relative;

			boolean airborne = !named.isOnGround();
			if (!airborne) {
				context.assertTrue(relative.y >= 7.9D,
						"FIRST WRONG TRANSITION: Named left the canopy while a jumpable crown route continued: "
								+ relative + " debug=" + traversal.getDebugSummary());
				int crown = chaseCrownIndex(relative);
				if (wasAirborne[0] && crown > lastCrown[0]) {
					crownLandings[0]++;
					lastCrown[0] = crown;
				}
				if (crown >= 5) {
					// Phase 2 may safely skip an intermediate crown when its complete
					// world-certified mixed route proves a longer physical jump. Still
					// require four distinct landed crowns and real airborne progress.
					context.assertTrue(crownLandings[0] >= 4
							&& (crownLandings[0] >= 5 || traversal.getV3TwoJumpRouteStarts() > 0),
							"Named must reach far crowns through physical jumps, not skip geometry without a certified mixed route: "
									+ crownLandings[0]);
					String counts = " plans=" + traversal.getAutonomousParkourRoutePlans()
							+ " starts=" + traversal.getAutonomousParkourStarts()
							+ " retained=" + traversal.getAutonomousParkourRetainedHops()
							+ " runUps=" + traversal.getAutonomousParkourRunUps();
					context.assertTrue(traversal.getAutonomousParkourRetainedHops() > 0
							|| traversal.getV3TwoJumpRouteStarts() > 0,
							"old retained hops or one complete multi-hop A* route must keep intent across landings:" + counts);
					context.assertTrue(traversal.getAutonomousParkourRunUps() > 0
							|| traversal.getV3TwoJumpRouteStarts() > 0,
							"wide crowns require a supported physical approach or a validated mixed-route continuation:" + counts);
					// Probes fire almost every tick while the player runs; searches must not.
					context.assertTrue(traversal.getAutonomousParkourRoutePlans()
									<= 2 * traversal.getAutonomousParkourStarts() + 4,
							"route searches must stay bounded while the target moves:" + counts);
					named.discard();
					player.discard();
					context.complete();
					return;
				}
			}
			wasAirborne[0] = airborne;

			if (context.getTick() == 400L) {
				context.throwGameTestException("Named did not follow the moving player across the canopy: pos=" + relative
						+ " crown=" + lastCrown[0] + " landings=" + crownLandings[0]
						+ " starts=" + traversal.getAutonomousParkourStarts()
						+ " plans=" + traversal.getAutonomousParkourRoutePlans()
						+ " debug=" + traversal.getDebugSummary());
			}
		});
	}

	// Live latest.log 2026-09-28 20:18 tick 2389, mirrored: the player escaped across a gap Named cannot
	// jump. The only "routes" hop back to a lower stand and then return beside the launch. Those hops are
	// not pursuit; Named must not oscillate and must leave the decision to the ordinary fallback path.
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_no_fake_progress_loop",
			tickLimit = 200, required = true)
	public void namedCrewDoesNotFakeProgressWithLoopingHopsBeyondJumpRange(TestContext context) {
		elevatedVoidArena(context);
		BlockPos lowerBack = new BlockPos(3, 7, 7);
		BlockPos launch = new BlockPos(5, 8, 7);
		context.setBlockState(lowerBack.down(), persistentLeaves());
		for (int x = 5; x <= 7; x++) {
			context.setBlockState(new BlockPos(x, 7, 7), persistentLeaves());
		}
		for (int x = 12; x <= 14; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(13, 8, 7))), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();

		context.runAtEveryTick(() -> {
			context.assertEquals(traversal.getAutonomousParkourStarts(), 0,
					"FIRST WRONG TRANSITION: Named hopped back toward " + lowerBack
							+ " only to return beside its launch; that loop is not pursuit progress: "
							+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos()));
			if (traversal.isEscalationConfirmed() || traversal.hasPendingConstruction()
					|| traversal.getConstructionStarts() > 0) {
				named.discard();
				player.discard();
				context.complete();
				return;
			}
			if (context.getTick() == 190L) {
				context.throwGameTestException("without fake parkour, the ordinary fallback must still engage: "
						+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos()));
			}
			});
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p4_custom_climb", tickLimit = 260, required = true)
		public void namedCrewClimbsTaggedTrunkBeforeBuilding(TestContext context) {
			elevatedVoidArena(context);
			int trunkX = 6;
			int laneZ = 7;
			int trunkTopY = 6;
			for (int y = 2; y <= trunkTopY; y++) {
				context.setBlockState(new BlockPos(trunkX, y, laneZ), Blocks.OAK_LOG);
			}
			for (int x = trunkX; x <= 10; x++) {
				context.setBlockState(new BlockPos(x, trunkTopY, laneZ), persistentLeaves());
			}

			var player = context.createMockPlayer(GameMode.SURVIVAL);
			player.refreshPositionAndAngles(
					Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(10, trunkTopY + 1, laneZ))), 0.0F, 0.0F);
			player.setInvulnerable(true);

			NamedCrewCrossedEntity named = context.spawnEntity(
					ModEntities.NAMED_CREW_CROSSED, new BlockPos(trunkX - 1, 2, laneZ));
			GameTestEntityAccess.restoreDefaultGoals(named);
			GameTestEntityAccess.clearTargetGoals(named);
			named.setPersistent();
			named.setOnGround(true);
			named.refreshBuildBlockBudget();
			named.setTarget(player);
			CrossedTraversalGoal traversal = named.getTraversalGoal();
			int initialBudget = named.getBuildBlocksAvailable();

			Path initial = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
			boolean initialUsable = initial != null && initial.reachesTarget()
					&& CrossedNavigationHelper.isEntireTerrainSafePath(
							named, initial, named.getMaximumPlannedDrop())
					&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(named, initial, player);
			context.assertTrue(!initialUsable,
					"five-block trunk fixture must not already have a complete vanilla route");

			context.runAtEveryTick(() -> {
				Vec3d relative = context.getRelative(named.getPos());
				context.assertTrue(named.isAlive(), "custom-climb Named must remain alive");
				context.assertTrue(named.getTarget() == player && named.isValidLiveTarget(player),
						"custom climb must retain the same live target");
				context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
						"FIRST WRONG TRANSITION: a physically climbable tagged trunk lost to terrain work: "
								+ traversal.getDebugSummary() + " pos=" + relative);
				context.assertEquals(named.getBuildBlocksAvailable(), initialBudget,
						"natural climb must not spend construction budget");

				if (named.isOnGround() && relative.y >= trunkTopY + 0.85D && relative.x >= trunkX - 0.35D) {
					named.discard();
					player.discard();
					context.complete();
					return;
				}
				if (context.getTick() == 240L) {
					context.throwGameTestException(
							"FIRST WRONG TRANSITION: Named never physically climbed and topped out onto the tagged trunk: "
									+ traversal.getDebugSummary() + " pos=" + relative);
				}
			});
		}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_pillar_moving_source_approach",
			tickLimit = 620, required = true)
	public void namedOwnedPillarSourceApproachSurvivesTwoBlockCanopyTargetMovement(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 3; x <= 14; x++) {
			for (int z = 5; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
				// A solid overhead roof makes pillars at the initial position
				// impossible. The single x8 shaft requires a REAL lateral
				// approach before the first exact PILLAR_UP can start.
				if (x != 8 || z != 7) {
					context.setBlockState(new BlockPos(x, 5, z), Blocks.BEDROCK);
				}
			}
			for (int y = 2; y <= 8; y++) {
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
			}
		}
		for (int x = 7; x <= 14; x++) {
			for (int z = 5; z <= 11; z++) {
				context.setBlockState(new BlockPos(x, 8, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
				context.getAbsolutePos(new BlockPos(11, 9, 7))), 0.0F, 0.0F);
		player.setOnGround(true);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(
				ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 3, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] movedDuringApproach = {false};
		BlockPos[] pillar = {null};
		int[] budgetAtDrift = {-1};
		context.runAtEveryTick(() -> {
			context.assertTrue(named.isAlive() && named.getTarget() == player,
					"target must remain the same live Survival player");
			Object action = getTraversalObject(traversal, "pendingAction");
			boolean ownsSourceApproach = Boolean.TRUE.equals(
					getTraversalObject(traversal, "ownedTaskApproach"));
			if (!movedDuringApproach[0] && action != null && action.toString().contains("PILLAR_UP")
					&& !traversal.isConstructionActive() && ownsSourceApproach) {
				try {
					java.lang.reflect.Method sourceMethod = action.getClass().getDeclaredMethod("sourcePos");
					java.lang.reflect.Method blockMethod = action.getClass().getDeclaredMethod("blockPos");
					sourceMethod.setAccessible(true);
					blockMethod.setAccessible(true);
					pillar[0] = (BlockPos) blockMethod.invoke(action);
					context.assertEquals(pillar[0], (BlockPos) sourceMethod.invoke(action),
							"a real pillar's source and support must match");
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError("Cannot inspect real source-approach pillar", exception);
				}
				Path livePath = named.getNavigation().getCurrentPath();
				context.assertTrue(livePath != null && !livePath.isFinished()
						&& livePath.reachesTarget() && livePath.getEnd() != null
						&& livePath.getEnd().getBlockPos().equals(pillar[0]),
						"the pending exact pillar must have a genuine source-reaching path");
				context.assertTrue(context.getWorld().getBlockState(pillar[0]).isAir(),
						"no construction may predate source arrival");
				budgetAtDrift[0] = named.getBuildBlocksAvailable();
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
						context.getAbsolutePos(new BlockPos(11, 9, 9))), 0.0F, 0.0F);
				player.setOnGround(true);
				traversal.tick();
				context.assertTrue(getTraversalObject(traversal, "pendingAction") == action
						&& !traversal.isConstructionActive(),
						"two-block live drift must not cancel a verified owned approach before source arrival");
				context.assertTrue(context.getWorld().getBlockState(pillar[0]).isAir()
						&& named.getBuildBlocksAvailable() == budgetAtDrift[0],
						"retained approach must not grant a terrain mutation or consume budget");
				movedDuringApproach[0] = true;
			}
			if (movedDuringApproach[0] && context.getWorld().getBlockState(pillar[0]).isOf(Blocks.COBBLESTONE)) {
				if (named.isOnGround() && named.getY() >= pillar[0].getY() + 0.9D
						&& named.getBlockPos().down().equals(pillar[0])) {
					player.discard();
					named.discard();
					context.complete();
					return;
				}
			}
			if (context.getTick() == 600L) {
				context.throwGameTestException(
						"FIRST WRONG TRANSITION: owned source approach did not survive and produce a real pillar ascent; "
						+ "observed=" + movedDuringApproach[0] + " pillar=" + pillar[0]
						+ " pos=" + context.getRelative(named.getPos()) + " " + traversal.getDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_supported_first_pillar_crowd",
			tickLimit = 300, required = true)
	public void namedSupportedFirstPillarClearsOriginalCrowd(TestContext context) {
		elevatedVoidArena(context);
		// Same exterior face as the real front-wall regression, but with a
		// broad lower floor. Three exits at the first pillar's height are
		// supported before any actor or claim exists.
		for (int x = 1; x <= 30; x++) {
			for (int z = 1; z <= 14; z++) {
				context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
			}
		}
		for (int x = 6; x <= 30; x++) {
			for (int z = 6; z <= 13; z++) {
				for (int y = 3; y <= 9; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
				}
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
				context.getAbsolutePos(new BlockPos(20, 10, 10))), 0.0F, 0.0F);
		player.setOnGround(true);
		player.setInvulnerable(true);
		var builder = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 3, 6));
		GameTestEntityAccess.restoreDefaultGoals(builder);
		GameTestEntityAccess.clearTargetGoals(builder);
		builder.setPersistent();
		builder.setOnGround(true);
		builder.refreshBuildBlockBudget();
		builder.setTarget(player);
		var goal = builder.getTraversalGoal();
		int initialBudget = builder.getBuildBlocksAvailable();
		BlockPos[] base = {null};
		long[] started = {-1L};
		Object[] originalAction = {null};
		var blockers = new NamedCrewCrossedEntity[3];
		var starts = new Vec3d[3];
		boolean[] moved = new boolean[3];
		boolean[] cleared = new boolean[3];
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			Object action = getTraversalObject(goal, "pendingAction");
			if (base[0] == null && goal.isConstructionActive() && action != null
					&& action.toString().contains("PILLAR_UP")) {
				BlockPos cell;
				try {
					var block = action.getClass().getDeclaredMethod("blockPos");
					block.setAccessible(true);
					cell = (BlockPos) block.invoke(action);
				} catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
				if (com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(builder, cell, cell.up())) {
					var world = context.getWorld();
					context.assertTrue(cell.getY() == context.getAbsolutePos(new BlockPos(5, 3, 6)).getY()
									&& world.getBlockState(cell).isAir()
									&& builder.getBuildBlocksAvailable() == initialBudget,
							"fixture must intercept the actual first unplaced pillar on original lower floor");
					for (var d : List.of(net.minecraft.util.math.Direction.NORTH,
							net.minecraft.util.math.Direction.SOUTH, net.minecraft.util.math.Direction.WEST)) {
						BlockPos exit = cell.offset(d);
						context.assertTrue(world.getBlockState(exit.down()).isFullCube(world, exit.down())
										&& world.getBlockState(exit).isAir() && world.getBlockState(exit.up()).isAir(),
								"fixture requires a full supported same-height exit: " + exit);
					}
					base[0] = cell;
					started[0] = tick;
					originalAction[0] = action;
					System.out.println("[SupportedPillarCrowd] ACQUIRE tick=" + tick + " builder=" + builder.getId()
							+ " base=" + cell + " budget=" + initialBudget + " pos=" + builder.getPos()
							+ " goal=" + goal.getDebugSummary());
					double[][] offsets = {{-0.18D, -0.18D}, {-0.18D, 0.18D}, {0.16D, 0.0D}};
					for (int i = 0; i < blockers.length; i++) {
						BlockPos local = BlockPos.ofFloored(context.getRelative(Vec3d.ofBottomCenter(cell)));
						var b = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, local);
						GameTestEntityAccess.restoreDefaultGoals(b);
						GameTestEntityAccess.clearTargetGoals(b);
						b.setPersistent();
						b.refreshPositionAndAngles(cell.getX() + 0.5D + offsets[i][0], cell.getY(),
								cell.getZ() + 0.5D + offsets[i][1], 0.0F, 0.0F);
						b.setVelocity(Vec3d.ZERO);
						b.setOnGround(true);
						b.setTarget(player);
						blockers[i] = b;
						starts[i] = b.getPos();
						context.assertTrue(b.getBoundingBox().intersects(new Box(cell).contract(0.001D))
										&& !world.getBlockCollisions(b, b.getBoundingBox().contract(0.001D)).iterator().hasNext(),
								"original follower must physically overlap the exact claim on clear supported ground");
					}
				}
			}
			if (base[0] == null) {
				if (tick == 150L) context.throwGameTestException("SETUP: no actual first claimed pillar: " + goal.getDebugSummary());
				return;
			}
			var world = context.getWorld();
			boolean anyOverlap = false;
			boolean allClear = true;
			boolean allMoved = true;
			StringBuilder witness = new StringBuilder();
			for (int i = 0; i < blockers.length; i++) {
				var b = blockers[i];
				context.assertTrue(b.isAlive() && b.getTarget() == player, "original blocker and target must remain live");
				boolean overlap = b.getBoundingBox().intersects(new Box(base[0]).contract(0.001D));
				moved[i] |= b.getPos().squaredDistanceTo(starts[i]) > 0.04D;
				cleared[i] |= !overlap;
				anyOverlap |= overlap;
				allClear &= !overlap;
				allMoved &= moved[i];
				witness.append(" id=").append(b.getId()).append(" pos=").append(b.getPos())
						.append(" overlap=").append(overlap).append(" ground=").append(b.isOnGround())
						.append(" everClear=").append(cleared[i]).append(" goal=").append(b.getTraversalGoal().getDebugSummary());
			}
			boolean placed = world.getBlockState(base[0]).isOf(Blocks.COBBLESTONE);
			boolean claim = com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(builder, base[0], base[0].up());
			System.out.println("[SupportedPillarCrowd] tick=" + tick + " dt=" + (tick - started[0])
					+ " claim=" + claim + " originalAction=" + (action == originalAction[0])
					+ " placed=" + placed + " budget=" + builder.getBuildBlocksAvailable()
					+ " builder=" + builder.getPos() + " ground=" + builder.isOnGround()
					+ " goal=" + goal.getDebugSummary() + witness);
			context.assertTrue(!placed || !anyOverlap, "paid support may never intersect original follower bodies");
			if (placed && allClear && allMoved && builder.isOnGround()
					&& builder.getBlockPos().down().equals(base[0])) {
				context.assertEquals(initialBudget - 1, builder.getBuildBlocksAvailable(),
						"original builder must pay exactly one block and land on its first claimed pillar");
				for (var b : blockers) b.discard();
				builder.discard();
				player.discard();
				context.complete();
				return;
			}
			if (tick - started[0] >= 120L) {
				context.throwGameTestException("SUPPORTED CROWD: original builder never landed on its first paid pillar"
						+ " base=" + base[0] + " claim=" + claim + " placed=" + placed
						+ " " + goal.getDebugSummary() + witness);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_isolated_pillar_crowd_no_exit",
			tickLimit = 300, required = true)
	public void namedIsolatedPillarCrowdYieldsWithoutUnsupportedClearance(TestContext context) {
		// Preserve the original isolated-column geometry as an independent
		// negative safety case, never as a successful flat-floor clearance test.
		elevatedVoidArena(context);
		for (int x = 5; x <= 8; x++) {
			for (int z = 5; z <= 9; z++) context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
		}
		for (int x = 7; x <= 13; x++) {
			for (int z = 5; z <= 11; z++) context.setBlockState(new BlockPos(x, 8, z), persistentLeaves());
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
				context.getAbsolutePos(new BlockPos(8, 9, 7))), 0.0F, 0.0F);
		player.setOnGround(true);
		player.setInvulnerable(true);
		var builder = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(6, 3, 7));
		GameTestEntityAccess.restoreDefaultGoals(builder);
		GameTestEntityAccess.clearTargetGoals(builder);
		builder.setPersistent();
		builder.setOnGround(true);
		builder.refreshBuildBlockBudget();
		builder.setTarget(player);
		var goal = builder.getTraversalGoal();
		BlockPos[] base = {null};
		long[] started = {-1L};
		int[] budget = {-1};
		var blockers = new NamedCrewCrossedEntity[3];
		context.runAtEveryTick(() -> {
			var world = context.getWorld();
			long tick = context.getTick();
			Object action = getTraversalObject(goal, "pendingAction");
			if (base[0] == null && goal.isConstructionActive() && action != null
					&& action.toString().contains("PILLAR_UP")) {
				BlockPos cell;
				try {
					var method = action.getClass().getDeclaredMethod("blockPos");
					method.setAccessible(true);
					cell = (BlockPos) method.invoke(action);
				} catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
				if (world.getBlockState(cell.down()).isOf(Blocks.COBBLESTONE)
						&& world.getBlockState(cell).isAir()
						&& com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(builder, cell, cell.up())) {
					for (var direction : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
						BlockPos floor = cell.offset(direction).down();
						context.assertTrue(world.getBlockState(floor).isAir(),
								"negative fixture must have no same-height supported exit: " + floor);
					}
					base[0] = cell;
					started[0] = tick;
					budget[0] = builder.getBuildBlocksAvailable();
					for (int i = 0; i < blockers.length; i++) {
						BlockPos local = BlockPos.ofFloored(context.getRelative(Vec3d.ofBottomCenter(cell)));
						var blocker = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, local);
						GameTestEntityAccess.restoreDefaultGoals(blocker);
						GameTestEntityAccess.clearTargetGoals(blocker);
						blocker.setPersistent();
						blocker.setOnGround(true);
						blocker.setTarget(player);
						blockers[i] = blocker;
						context.assertTrue(blocker.getBoundingBox().intersects(new Box(cell)),
								"original follower must obstruct the isolated column");
					}
					System.out.println("[IsolatedPillarCrowd] ACQUIRE tick=" + tick + " base=" + cell
							+ " support=" + world.getBlockState(cell.down()) + " goal=" + goal.getDebugSummary());
				}
			}
			if (base[0] == null) {
				if (tick == 180L) context.throwGameTestException("SETUP: no isolated paid-pillar successor claim");
				return;
			}
			boolean occupied = false;
			for (var blocker : blockers) {
				context.assertTrue(blocker.isAlive() && blocker.getTarget() == player,
						"original isolated-column followers must remain live");
				occupied |= blocker.getBoundingBox().intersects(new Box(base[0]));
				context.assertTrue(getTraversalObject(blocker.getTraversalGoal(), "pillarClearanceDestination") == null,
						"no unsupported same-height clearance may be commanded");
			}
			boolean claim = com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
					builder, base[0], base[0].up());
			context.assertTrue(!occupied || world.getBlockState(base[0]).isAir(),
					"no support placement may intersect an original follower");
			if (!claim && occupied) {
				context.assertEquals(budget[0], builder.getBuildBlocksAvailable(), "blocked column spends no material");
				context.assertTrue(builder.isOnGround(), "yield must follow a real safe landing");
				System.out.println("[IsolatedPillarCrowd] YIELD tick=" + tick + " dt=" + (tick - started[0])
						+ " base=" + base[0] + " occupied=" + occupied + " goal=" + goal.getDebugSummary());
				for (var blocker : blockers) blocker.discard();
				builder.discard();
				player.discard();
				context.complete();
				return;
			}
			if (tick - started[0] > 65L) context.throwGameTestException(
					"unsupported crowd must yield the original claim within bounded contention: " + goal.getDebugSummary());
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_pillar_moving_canopy_target",
			tickLimit = 520, required = true)
	public void namedActivePillarRetainsTwoBlockCanopyDriftThroughRealAscent(TestContext context) {
		elevatedVoidArena(context);
		for (int x = 5; x <= 8; x++) {
			for (int z = 5; z <= 9; z++) {
				context.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
			}
		}
		for (int x = 7; x <= 13; x++) {
			for (int z = 5; z <= 11; z++) {
				context.setBlockState(new BlockPos(x, 8, z), persistentLeaves());
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
				context.getAbsolutePos(new BlockPos(8, 9, 7))), 0.0F, 0.0F);
		player.setOnGround(true);
		player.setInvulnerable(true);
		NamedCrewCrossedEntity named = context.spawnEntity(
				ModEntities.NAMED_CREW_CROSSED, new BlockPos(6, 3, 7));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] moved = {false};
		BlockPos[] pillar = {null};
		int[] budgetAtCenter = {-1};
		context.runAtEveryTick(() -> {
			context.assertTrue(named.isAlive() && named.getTarget() == player,
					"the same live player must own the vertical pursuit");
			if (!moved[0] && traversal.getDebugSummary().startsWith("terrain PILLAR_UP/CENTERING")) {
				Object action = getTraversalObject(traversal, "pendingAction");
				context.assertTrue(action != null, "active pillar must have an exact action");
				try {
					java.lang.reflect.Method blockPos = action.getClass().getDeclaredMethod("blockPos");
					java.lang.reflect.Method sourcePos = action.getClass().getDeclaredMethod("sourcePos");
					java.lang.reflect.Method standPos = action.getClass().getDeclaredMethod("standPos");
					blockPos.setAccessible(true);
					sourcePos.setAccessible(true);
					standPos.setAccessible(true);
					pillar[0] = (BlockPos) blockPos.invoke(action);
					context.assertEquals(pillar[0], (BlockPos) sourcePos.invoke(action),
							"the real pillar support must be the original feet cell");
					context.assertEquals(pillar[0].up(), (BlockPos) standPos.invoke(action),
							"the real pillar stand must be exactly one block higher");
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError("Unable to inspect real pillar action", exception);
				}
				context.assertTrue(context.getWorld().getBlockState(pillar[0]).isAir(),
						"centering must not have placed a support yet");
				budgetAtCenter[0] = named.getBuildBlocksAvailable();
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
						context.getAbsolutePos(new BlockPos(8, 9, 9))), 0.0F, 0.0F);
				player.setOnGround(true);
				traversal.tick();
				context.assertTrue(traversal.isConstructionActive()
						&& getTraversalObject(traversal, "pendingAction") == action,
						"two-block canopy drift must retain the existing initialized pillar");
				context.assertTrue(context.getWorld().getBlockState(pillar[0]).isAir(),
						"retention alone must never mutate terrain");
				moved[0] = true;
			}
			if (moved[0] && context.getWorld().getBlockState(pillar[0]).isOf(Blocks.COBBLESTONE)) {
				context.assertEquals(named.getBuildBlocksAvailable(), budgetAtCenter[0] - 1,
						"exactly one real construction block must be consumed for this pillar");
				if (named.isOnGround() && named.getY() >= pillar[0].getY() + 0.90D
						&& named.getBlockPos().down().equals(pillar[0])) {
					player.discard();
					named.discard();
					context.complete();
					return;
				}
			}
			if (context.getTick() == 500L) {
				context.throwGameTestException("FIRST WRONG TRANSITION: no real active moving-target pillar ascent; "
						+ "observedCenter=" + moved[0] + " pillar=" + pillar[0] + " pos="
						+ context.getRelative(named.getPos()) + " " + traversal.getDebugSummary());
			}
		});
	}

				@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_moving_canopy_step_windup",
						tickLimit = 520, required = true)
				public void namedCrewKeepsExactAscendingStepDuringBoundedCanopyRunnerDrift(TestContext context) {
					elevatedVoidArena(context);
					for (int y = 6; y <= 8; y++) {
						for (int x = 10; x <= 14; x++) {
							for (int z = 5; z <= 9; z++) {
								context.setBlockState(new BlockPos(x, y, z), persistentLeaves());
							}
						}
					}
					// Support a bounded three-block runner shift along any cardinal
					// step direction without creating midair mock-player poses.
					for (int x = 8; x <= 19; x++) {
						for (int z = 2; z <= 12; z++) {
							context.setBlockState(new BlockPos(x, 8, z), persistentLeaves());
						}
					}
					for (int x = 11; x <= 13; x++) {
						for (int z = 6; z <= 8; z++) {
							context.setBlockState(new BlockPos(x, 9, z), persistentLeaves());
						}
					}
					for (int y = 2; y <= 8; y++) {
						context.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
					}
					var player = context.createMockPlayer(GameMode.SURVIVAL);
					player.refreshPositionAndAngles(Vec3d.ofBottomCenter(
							context.getAbsolutePos(new BlockPos(14, 9, 7))), 0.0F, 0.0F);
					player.setOnGround(true);
					player.setInvulnerable(true);
					NamedCrewCrossedEntity named = context.spawnEntity(
							ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
					GameTestEntityAccess.restoreDefaultGoals(named);
					GameTestEntityAccess.clearTargetGoals(named);
					named.setOnGround(true);
					named.setPersistent();
					named.refreshBuildBlockBudget();
					named.setTarget(player);
					CrossedTraversalGoal traversal = named.getTraversalGoal();
					boolean[] moved = {false};
					boolean[] placed = {false};
					BlockPos[] support = {null};
					BlockPos[] completedStand = {null};
					long[] placedAt = {-1L};
					long[] completedAt = {-1L};
					int[] budgetBeforeStep = {-1};
					context.runAtEveryTick(() -> {
						context.assertTrue(named.isAlive() && named.getTarget() == player,
								"the exact step must retain its live Survival player");
						if (!moved[0] && traversal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
							Object action = getTraversalObject(traversal, "pendingAction");
							context.assertTrue(action != null, "a started step requires its exact action");
							BlockPos source;
							BlockPos stand;
							BlockPos plannedTarget;
							try {
								var sourceMethod = action.getClass().getDeclaredMethod("sourcePos");
								var standMethod = action.getClass().getDeclaredMethod("standPos");
								var blockMethod = action.getClass().getDeclaredMethod("blockPos");
								sourceMethod.setAccessible(true);
								standMethod.setAccessible(true);
								blockMethod.setAccessible(true);
								source = (BlockPos) sourceMethod.invoke(action);
								stand = (BlockPos) standMethod.invoke(action);
								Object plannedObjective = getTraversalObject(traversal, "pendingConstructionObjective");
								context.assertTrue(plannedObjective != null, "exact step requires its original live pursuit");
								var positionMethod = plannedObjective.getClass().getDeclaredMethod("position");
								positionMethod.setAccessible(true);
								plannedTarget = (BlockPos) positionMethod.invoke(plannedObjective);
							completedStand[0] = stand;
								support[0] = (BlockPos) blockMethod.invoke(action);
							} catch (ReflectiveOperationException exception) {
								throw new AssertionError("Cannot inspect real ascending step", exception);
							}
						// Test a real same-player shift three cardinal cells in the
						// direction the chosen step ascends. A fixed east/north target
						// could make a valid original step face away from the runner,
						// where cancellation is required rather than a failure.
						BlockPos shifted = plannedTarget.add(
								3 * Integer.signum(support[0].getX() - source.getX()), 0,
								3 * Integer.signum(support[0].getZ() - source.getZ()));
						if (shifted.getY() < stand.getY() + 2
								|| plannedTarget.getY() < stand.getY() + 2
								|| shifted.getX() < context.getAbsolutePos(new BlockPos(8, 9, 2)).getX()
								|| shifted.getX() > context.getAbsolutePos(new BlockPos(19, 9, 12)).getX()
								|| shifted.getZ() < context.getAbsolutePos(new BlockPos(8, 9, 2)).getZ()
								|| shifted.getZ() > context.getAbsolutePos(new BlockPos(19, 9, 12)).getZ()
								|| Math.abs(plannedTarget.getY() - shifted.getY()) > 2
								|| Math.pow(plannedTarget.getX() - shifted.getX(), 2)
										+ Math.pow(plannedTarget.getZ() - shifted.getZ(), 2) > 16.0D
								|| ((long) shifted.getX() - source.getX())
										* (support[0].getX() - source.getX())
										+ ((long) shifted.getZ() - source.getZ())
											* (support[0].getZ() - source.getZ()) <= 0L
								|| stand.getSquaredDistance(shifted) >= source.getSquaredDistance(shifted)
								|| source.getSquaredDistance(shifted) > 140.0D) {
							return; // Wait for a genuinely relevant ascending step, not a top-out.
						}
						context.assertEquals(stand, support[0].up(), "the real action must be a one-block step");
						context.assertTrue(context.getWorld().getBlockState(support[0]).isAir(),
								"the step must still be in windup before player movement");
						budgetBeforeStep[0] = named.getBuildBlocksAvailable();
						player.refreshPositionAndAngles(Vec3d.ofBottomCenter(shifted), 0.0F, 0.0F);
						player.setOnGround(true);
						traversal.tick();
						context.assertTrue(traversal.isConstructionActive()
								&& getTraversalObject(traversal, "pendingAction") == action,
								"FIRST WRONG TRANSITION: bounded same-player canopy drift canceled active exact step");
						context.assertTrue(context.getWorld().getBlockState(support[0]).isAir()
								&& named.getBuildBlocksAvailable() == budgetBeforeStep[0],
								"retention alone cannot place blocks or consume inventory");
						moved[0] = true;
						}
						if (moved[0] && !placed[0]
								&& context.getWorld().getBlockState(support[0]).isOf(Blocks.COBBLESTONE)) {
							context.assertEquals(named.getBuildBlocksAvailable(), budgetBeforeStep[0] - 1,
									"exact windup must place one real cobblestone support and debit once");
							placed[0] = true;
							placedAt[0] = context.getTick();
						}
						if (placed[0]) {
							if (completedAt[0] < 0L && !traversal.isConstructionActive()
									&& getTraversalObject(traversal, "pendingAction") == null) {
								completedAt[0] = context.getTick();
							}
							// The player keeps changing position in the same nearby canopy.
							// The newly built step must be physically followed before the
							// chase returns to a low vanilla partial or starts another edit.
							if (completedAt[0] >= 0L && context.getTick() > completedAt[0] + 3L
									&& (context.getTick() - completedAt[0]) % 5L == 0L) {
								BlockPos playerStand = context.getAbsolutePos(new BlockPos(14, 9,
										((context.getTick() - completedAt[0]) / 5L) % 2L == 0L ? 9 : 7));
								player.refreshPositionAndAngles(Vec3d.ofBottomCenter(playerStand), 0.0F, 0.0F);
								player.setOnGround(true);
							}
							if (completedAt[0] >= 0L && named.isOnGround()
									&& named.getBlockPos().equals(completedStand[0])
									&& context.getWorld().getBlockState(named.getBlockPos().down()).isOf(Blocks.COBBLESTONE)) {
								player.discard();
								named.discard();
								context.complete();
								return;
							}
							if (completedAt[0] >= 0L && context.getTick() >= completedAt[0] + 50L
									|| completedAt[0] < 0L && context.getTick() >= placedAt[0] + 80L) {
								context.throwGameTestException("FIRST WRONG TRANSITION: completed higher step was abandoned "
										+ "instead of physically climbing onto the verified new support: stand="
										+ completedStand[0] + " mob=" + named.getPos() + " " + traversal.getDebugSummary());
							}
							return;
						}
						if (context.getTick() == 500L) {
							context.throwGameTestException("FIRST WRONG TRANSITION: no completed relevant moving-player step: "
									+ "sawWindup=" + moved[0] + " support=" + support[0] + " "
									+ traversal.getDebugSummary());
						}
					});
				}

				@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "named_natural_oak_tree_pursuit",
					tickLimit = 460, required = true)
			public void namedCrewClimbsToRealOakCanopyFromGroundWithoutFreezingAtSteps(TestContext context) {
				elevatedVoidArena(context);
				// A real trunk embedded in a multi-layer crown. This previously froze after
				// one pillar and one PLACE_STEP: the final ground edge guard mistook the
				// newly raised cobblestone step for an unsupported canopy cliff.
				for (int y = 6; y <= 8; y++) {
					for (int x = 10; x <= 14; x++) {
						for (int z = 5; z <= 9; z++) {
							context.setBlockState(new BlockPos(x, y, z), persistentLeaves());
						}
					}
				}
				for (int x = 11; x <= 13; x++) {
					for (int z = 6; z <= 8; z++) {
						context.setBlockState(new BlockPos(x, 9, z), persistentLeaves());
					}
				}
				for (int y = 2; y <= 8; y++) {
					context.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
				}
				var player = context.createMockPlayer(GameMode.SURVIVAL);
				player.refreshPositionAndAngles(
						Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(14, 9, 7))),
						0.0F, 0.0F);
				player.setInvulnerable(true);
				player.setOnGround(true);
				NamedCrewCrossedEntity named = context.spawnEntity(
						ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
				GameTestEntityAccess.restoreDefaultGoals(named);
				GameTestEntityAccess.clearTargetGoals(named);
				named.setOnGround(true);
				named.setPersistent();
				named.refreshBuildBlockBudget();
				named.setTarget(player);
				int startingBudget = named.getBuildBlocksAvailable();
				Vec3d[] previous = {null};
				double[] highPoint = {2.0D};
				context.runAtEveryTick(() -> {
					Vec3d relative = context.getRelative(named.getPos());
					context.assertTrue(named.isAlive(), "tree pursuer must stay alive");
					if (previous[0] != null) {
						Vec3d change = relative.subtract(previous[0]);
						context.assertTrue(change.horizontalLengthSquared() <= 1.0D
								&& Math.abs(change.y) <= 1.0D,
								"tree pursuit must use vanilla collision movement, never teleport: "
										+ previous[0] + " -> " + relative);
					}
					previous[0] = relative;
					highPoint[0] = Math.max(highPoint[0], relative.y);
					context.assertTrue(named.getBuildBlocksAvailable() <= startingBudget,
							"pursuit must not manufacture build supplies");
					if (named.isOnGround() && relative.y >= 8.8D
							&& Math.abs(relative.x - 14.5D) <= 1.6D
							&& Math.abs(relative.z - 7.5D) <= 1.6D) {
						player.discard();
						named.discard();
						context.complete();
						return;
					}
					if (context.getTick() == 420L) {
						context.throwGameTestException("FIRST WRONG TRANSITION: Named never reached the oak crown "
								+ "and player, maxY=" + highPoint[0] + " current=" + relative
								+ " supplies=" + named.getBuildBlocksAvailable() + "/" + startingBudget
								+ " " + named.getTraversalGoal().getDebugSummary());
					}
				});
			}

			@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "natural_movement_terrain_fallback",
				tickLimit = 420, required = true)
		public void namedCrewBuildsWhenNoNaturalMovementOptionExists(TestContext context) {
			elevatedVoidArena(context);
			int supportY = 7;
			int feetY = supportY + 1;
			int laneZ = 7;
			int gapStartX = 5;
			int gapEndX = 10;
			for (int x = 1; x <= 16; x++) {
				for (int y = 2; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, laneZ - 1), Blocks.BEDROCK);
					context.setBlockState(new BlockPos(x, y, laneZ + 1), Blocks.BEDROCK);
				}
			}
			for (int y = 2; y < 16; y++) {
				context.setBlockState(new BlockPos(1, y, laneZ), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(16, y, laneZ), Blocks.BEDROCK);
			}
			for (int x = 2; x < gapStartX; x++) {
				context.setBlockState(new BlockPos(x, supportY, laneZ), Blocks.STONE);
			}
			for (int x = gapEndX + 1; x < 16; x++) {
				context.setBlockState(new BlockPos(x, supportY, laneZ), Blocks.STONE);
			}

			var player = context.createMockPlayer(GameMode.SURVIVAL);
			player.refreshPositionAndAngles(
					Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(14, feetY, laneZ))), 0.0F, 0.0F);
			player.setInvulnerable(true);

			NamedCrewCrossedEntity named = context.spawnEntity(
					ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, feetY, laneZ));
			GameTestEntityAccess.restoreDefaultGoals(named);
			GameTestEntityAccess.clearTargetGoals(named);
			named.setPersistent();
			named.setOnGround(true);
			named.refreshBuildBlockBudget();
			named.setTarget(player);
			named.addCommandTag("crossed_nomad.terrain_debug");
			CrossedTraversalGoal traversal = named.getTraversalGoal();
			int initialBudget = named.getBuildBlocksAvailable();
			context.assertTrue(initialBudget >= gapEndX - gapStartX + 1,
					"fixture requires enough build budget to begin the six-cell fallback bridge");

			Path initial = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
			boolean initialUsable = initial != null && initial.reachesTarget()
					&& CrossedNavigationHelper.isEntireTerrainSafePath(
							named, initial, named.getMaximumPlannedDrop())
					&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(named, initial, player);
			context.assertTrue(!initialUsable,
					"six-cell bedrock-walled gap must have no complete safe natural route before terrain fallback");

			Map<BlockPos, BlockState> before = new HashMap<>();
			BlockPos.iterate(1, 1, laneZ - 1, 16, 15, laneZ + 1)
					.forEach(pos -> before.put(pos.toImmutable(), context.getBlockState(pos)));
			context.runAtEveryTick(() -> {
				context.assertTrue(named.isAlive(), "terrain-fallback Named must remain alive");
				context.assertTrue(named.getTarget() == player && named.isValidLiveTarget(player),
						"terrain fallback must retain the same live Survival target");

				int changed = 0;
				for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
					BlockPos pos = entry.getKey();
					BlockState original = entry.getValue();
					BlockState current = context.getBlockState(pos);
					if (current.equals(original)) { continue; }
					boolean legalSupport = original.isAir() && current.isOf(Blocks.COBBLESTONE)
							&& pos.getY() == supportY && pos.getZ() == laneZ
							&& pos.getX() >= gapStartX && pos.getX() <= gapEndX;
					context.assertTrue(legalSupport,
							"terrain fallback may only place cobblestone in the six legal bridge cells: " + pos
									+ " " + original + " -> " + current);
					changed++;
				}
				int supports = 0;
				for (int x = gapStartX; x <= gapEndX; x++) {
					if (context.getBlockState(new BlockPos(x, supportY, laneZ)).isOf(Blocks.COBBLESTONE)) {
						supports++;
					}
				}
				context.assertEquals(changed, supports,
						"every observed terrain mutation must be one currently present legal bridge support");
				context.assertEquals(named.getBuildBlocksAvailable(), initialBudget - supports,
						"construction budget must debit exactly once for every real cobblestone support");
				if (supports > 0) {
					context.assertTrue(traversal.getConstructionStarts() > 0,
							"actual bridge mutation must come from the construction fallback executor");
				}

				BlockState supportBelow = context.getWorld().getBlockState(named.getBlockPos().down());
				Vec3d relative = context.getRelative(named.getPos());
				if (supports > 0 && named.isOnGround() && supportBelow.isOf(Blocks.COBBLESTONE)
						&& relative.x >= gapStartX + 0.1D) {
					context.assertTrue(relative.x > 3.5D,
							"Named must make real forward progress from its original platform onto the constructed route");
					named.discard();
					player.discard();
					context.complete();
					return;
				}
				if (context.getTick() == 400L) {
					context.throwGameTestException("no-natural-movement fixture never produced and used a real support: "
							+ traversal.getDebugSummary() + " pos=" + relative + " supports=" + supports
							+ " budget=" + named.getBuildBlocksAvailable() + "/" + initialBudget);
				}
			});
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "recent_player_search_construction",
				tickLimit = 300, required = true)
		public void namedCrewContinuesBuildingTowardRecentlyObservedPlayerAfterLosingTarget(TestContext context) {
			elevatedVoidArena(context);
			int laneZ = 7;
			int supportY = 7;
			for (int x = 1; x <= 16; x++) {
				for (int y = 2; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, laneZ - 1), Blocks.BEDROCK);
					context.setBlockState(new BlockPos(x, y, laneZ + 1), Blocks.BEDROCK);
				}
			}
			for (int y = 2; y < 16; y++) {
				context.setBlockState(new BlockPos(1, y, laneZ), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(16, y, laneZ), Blocks.BEDROCK);
			}
			for (int x = 2; x <= 4; x++) { context.setBlockState(new BlockPos(x, supportY, laneZ), Blocks.STONE); }
			for (int x = 11; x <= 15; x++) { context.setBlockState(new BlockPos(x, supportY, laneZ), Blocks.STONE); }
			NamedCrewCrossedEntity named = context.spawnEntity(
					ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, supportY + 1, laneZ));
			GameTestEntityAccess.restoreDefaultGoals(named);
			GameTestEntityAccess.clearTargetGoals(named);
			named.setPersistent();
			named.setOnGround(true);
			named.refreshBuildBlockBudget();
			BlockPos lastSeen = context.getAbsolutePos(new BlockPos(14, supportY + 1, laneZ));
			named.startLastKnownTargetSearch(lastSeen);
			try {
				java.lang.reflect.Field playerId = Crossed.class.getDeclaredField("lastKnownTargetPlayerUuid");
				java.lang.reflect.Field revision = Crossed.class.getDeclaredField("lastKnownTargetPlayerRevision");
				java.lang.reflect.Field seenAt = Crossed.class.getDeclaredField("lastKnownTargetSeenAt");
				playerId.setAccessible(true); revision.setAccessible(true); seenAt.setAccessible(true);
				playerId.set(named, UUID.randomUUID());
				revision.setLong(named, 1L);
				seenAt.setLong(named, context.getWorld().getTime());
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("could not seed fresh directly observed player evidence", exception);
			}
			context.assertTrue(named.hasRecentDirectPlayerSearchEvidence(240L),
					"fixture must enter search with recent direct player evidence");
			int initialBudget = named.getBuildBlocksAvailable();
			CrossedTraversalGoal traversal = named.getTraversalGoal();
			context.runAtEveryTick(() -> {
				int supports = 0;
				for (int x = 5; x <= 10; x++) {
					if (context.getBlockState(new BlockPos(x, supportY, laneZ)).isOf(Blocks.COBBLESTONE)) { supports++; }
				}
				context.assertTrue(named.getTarget() == null,
					"last-known search must stay distinct from live player pursuit");
				if (supports > 0 && traversal.getConstructionStarts() > 0) {
					context.assertEquals(named.getBuildBlocksAvailable(), initialBudget - supports,
							"each physically placed recovery bridge support spends exactly one block");
					named.discard();
					context.complete();
					return;
				}
				if (context.getTick() == 260L) {
					context.throwGameTestException("FIRST WRONG TRANSITION: recent observed-player SEARCH stalled without building"
							+ " while no natural route existed: " + traversal.getDebugSummary());
				}
			});
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "autonomous_parkour_preempts_pending_construction",
				tickLimit = 240, required = true)
	public void newlyViableParkourRetiresPendingConstructionBeforeMutation(TestContext context) {
		elevatedVoidArena(context);
		BlockPos launch = new BlockPos(5, 8, 7);
		for (int x = 5; x <= 7; x++) {
			context.setBlockState(new BlockPos(x, 7, 7), persistentLeaves());
		}
		for (int x = 12; x <= 14; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}

		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(
				Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(13, 8, 7))), 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, launch);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		named.addCommandTag("crossed_nomad.terrain_debug");
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		boolean[] opened = {false};
		long[] probesAtOpen = {Long.MIN_VALUE};
		int[] parkourStartsAtOpen = {-1};
		long[] openedAt = {Long.MIN_VALUE};

		context.runAtEveryTick(() -> {
			String debug = traversal.getDebugSummary();
				boolean reversiblePlacement = traversal.isConstructionActive() && debug.contains("/WINDUP(");
			if (!opened[0] && reversiblePlacement) {
				context.assertEquals(named.getBuildBlocksAvailable(), budget,
						"fixture must intercept construction windup before any support is committed");
				for (int z = 6; z <= 8; z++) {
					context.setBlockState(new BlockPos(10, 7, z), persistentLeaves());
				}
				probesAtOpen[0] = traversal.getFreshProbeCount();
				parkourStartsAtOpen[0] = traversal.getAutonomousParkourStarts();
				openedAt[0] = context.getTick();
				opened[0] = true;
				return;
			}
				if (opened[0]) {
					context.assertEquals(named.getBuildBlocksAvailable(), budget,
							"FIRST WRONG TRANSITION: reversible construction spent build budget before the newly viable natural parkour route took over");
					if (traversal.getFreshProbeCount() > probesAtOpen[0]) {
						context.assertTrue(debug.contains("probe=FAILED"),
								"FIRST WRONG TRANSITION: the first fresh probe after opening parkour geometry must still reject vanilla traversal before parkour arbitration: " + debug);
						context.assertTrue(traversal.getAutonomousParkourStarts() > parkourStartsAtOpen[0],
								"FIRST WRONG TRANSITION: newly viable natural parkour must preempt reversible construction on that same admitted fresh probe: " + debug);
						context.assertTrue(!traversal.hasPendingConstruction(),
								"successful parkour takeover must retire the pending construction task");
						context.assertTrue(!traversal.isConstructionActive(),
								"successful parkour takeover must retire the active reversible construction service");
						named.discard();
					player.discard();
					context.complete();
					return;
				}
				if (context.getTick() - openedAt[0] > 20L) {
					context.throwGameTestException(
							"newly viable parkour never preempted reversible construction: " + debug);
				}
				return;
			}
			if (context.getTick() == 230L) {
				context.throwGameTestException("fixture never reached reversible construction windup: "
						+ traversal.getDebugSummary() + " pos=" + context.getRelative(named.getPos()));
			}
		});
	}

	/** Bedrock floor six blocks below the stands, so a drop off the canopy cannot pass as pursuit. */
	private static void elevatedVoidArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				for (int y = 2; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x : List.of(0, 15, 31)) {
			for (int z : List.of(0, 15)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static BlockState persistentLeaves() {
		return Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
	}

	private static Map<BlockPos, BlockState> snapshotCanopy(TestContext context) {
		Map<BlockPos, BlockState> canopy = new HashMap<>();
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = 2; y < 12; y++) {
					BlockPos pos = new BlockPos(x, y, z);
					canopy.put(pos, context.getBlockState(pos));
				}
			}
		}
		return canopy;
	}

	private static int chaseCrownIndex(Vec3d relative) {
		for (int i = 0; i < CHASE_CANOPY.size(); i++) {
			Crown crown = CHASE_CANOPY.get(i);
			if (crown.contains(relative.x, relative.z) && Math.abs(relative.y - crown.feetY()) < 0.6D) {
				return i;
			}
		}
		return -1;
	}

	/** Moves the mock player along the crown route at a steady running pace, airborne between crowns. */
	private static void placeChasePlayer(TestContext context, net.minecraft.entity.player.PlayerEntity player, long tick) {
		double travelled = Math.max(0L, tick - CHASE_PLAYER_START_TICK) * CHASE_PLAYER_SPEED;
		Vec3d position = CHASE_PLAYER_ROUTE.get(CHASE_PLAYER_ROUTE.size() - 1);
		for (int i = 1; i < CHASE_PLAYER_ROUTE.size(); i++) {
			Vec3d from = CHASE_PLAYER_ROUTE.get(i - 1);
			Vec3d to = CHASE_PLAYER_ROUTE.get(i);
			double length = Math.sqrt(from.squaredDistanceTo(to.x, from.y, to.z));
			if (travelled <= length) {
				position = from.lerp(to, travelled / length);
				break;
			}
			travelled -= length;
		}
		Crown under = null;
		for (Crown crown : CHASE_CANOPY) {
			if (crown.contains(position.x, position.z)) {
				under = crown;
			}
		}
		boolean grounded = under != null;
		double y = grounded ? under.feetY() : position.y + 0.6D;
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(position.x, y, position.z)), 0.0F, 0.0F);
		player.setOnGround(grounded);
	}

	// Live jungle trace 2026-09-25 (ticks 2491-2522, 2537-2568, 2704-2722, 2723-2744): after each
	// completed support the next fresh probe adopted vanilla's partial path onto that same support,
	// which discarded the confirmed escalation, so every further block waited for two new failed
	// probes ten ticks apart while the actor stood still on its own bridge.
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_bridge_continuity", tickLimit = 300)
	public void consecutiveBridgeSupportsDoNotReEscalateAfterStandingOnTheirOwnSupport(TestContext context) {
		arena(context);
		// Contain the lava inside the template: spreading lava would legitimately invalidate the
		// planned supports' terrain snapshots and hide the escalation behaviour under test.
		for (int x = 2; x <= 6; x++) {
			for (int z = 0; z <= 7; z++) { context.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK); }
		}
		for (int x = 3; x <= 5; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.AIR);
				context.setBlockState(new BlockPos(x, 0, z), Blocks.LAVA);
			}
		}
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		Map<BlockPos, BlockState> lava = new HashMap<>();
		BlockPos.iterate(2, 0, 0, 6, 0, 7).forEach(pos -> lava.put(pos.toImmutable(), context.getBlockState(pos)));
		int budget = hunter.getBuildBlocksAvailable();
		Map<BlockPos, BlockState> before = snapshot(context);
		int[] previousPlaced = {0};
		long[] placedAt = {-1L};
		long[] probesAtPlacement = {-1L};
		long[] placedWorldTime = {Long.MIN_VALUE};
		context.runAtEveryTick(() -> {
			lava.forEach((pos, state) -> context.assertTrue(context.getBlockState(pos).equals(state), "fixture lava must stay contained at " + pos));
			int placed = assertOnlyConstruction(context, before);
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget - placed, "each bridge support consumes exactly one block");
			if (placed > previousPlaced[0]) {
				placedAt[0] = context.getTick();
				placedWorldTime[0] = context.getWorld().getTime();
				probesAtPlacement[0] = traversal.getFreshProbeCount();
			}
			previousPlaced[0] = placed;
			if (placed >= 1 && placed < 3 && !traversal.hasPendingConstruction()) {
				long idle = context.getTick() - placedAt[0];
				long probes = traversal.getFreshProbeCount() - probesAtPlacement[0];
				long failedAt = getTraversalLong(traversal, "lastFreshProbeAt");
				// Only this actor's own supports changed since escalation was confirmed, so the first
				// fresh failure after a completed support must plan the next one at once.
				context.assertTrue(!(failedAt > placedWorldTime[0] && context.getWorld().getTime() > failedAt
								&& getTraversalObject(traversal, "lastProbe") == TraversalEscalation.Probe.FAILED),
						"FIRST WRONG TRANSITION: stepping onto its own support discarded confirmed escalation; the fresh FAILED probe "
								+ (context.getWorld().getTime() - failedAt) + " ticks ago after support " + placed
								+ " did not plan the next support: " + traversal.getDebugSummary());
				// One probe adopts the walk onto the new support and one normal-cadence probe then
				// fails from it; a third would be a second, confirming failure (re-escalation).
				context.assertTrue(idle < 15L && probes <= 2L,
						"FIRST WRONG TRANSITION: the partial path onto support " + placed + " discarded confirmed escalation; "
								+ idle + " ticks and " + probes + " fresh probes later the next support is still unplanned: "
								+ traversal.getDebugSummary());
			}
			if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
				context.assertTrue(placed == 3, "the three-block gap needs exactly three supports: " + placed);
				context.assertTrue(!traversal.hasPendingConstruction(), "usable natural route must retire construction");
				hunter.discard(); target.discard(); context.complete();
			}
			if (context.getTick() == 290L) {
				context.throwGameTestException("bridge stalled: " + hunter.getTerrainDebugSummary() + " pos=" + context.getRelative(hunter.getPos()));
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_construction_reopen", tickLimit = 180)
	public void naturalRouteRetiresConstructionBeforeFirstPlacement(TestContext context) {
		arena(context);
		gap(context);
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		boolean[] opened = {false};
		Map<BlockPos, BlockState> after = new HashMap<>(snapshot(context));
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (!opened[0] && traversal.isConstructionActive()) {
				context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "fixture must intercept uncommitted construction");
				for (int x = 3; x <= 4; x++) { context.setBlockState(new BlockPos(x, 1, 3), Blocks.STONE); }
				after.clear(); after.putAll(snapshot(context));
				opened[0] = true;
				long probes = traversal.getFreshProbeCount();
				traversal.tick();
				context.assertTrue(traversal.getFreshProbeCount() > probes, "takeover must use an immediate fresh vanilla probe");
				context.assertTrue(!traversal.hasPendingConstruction(), "immediate fresh path must retire the pending task");
				context.assertTrue(!hunter.getNavigation().isIdle(), "retirement preserves the new vanilla route");
			}
			if (opened[0]) {
				assertTerrain(context, after, hunter, budget);
				if (CrossedNavigationHelper.isReadyForMelee(hunter, target)) {
					hunter.discard(); target.discard(); context.complete();
				}
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_construction_cancel", tickLimit = 100)
	public void changedTerrainAndLostObjectiveCancelConstruction(TestContext context) {
		arena(context);
		gap(context);
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		boolean[] changed = {false};
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (traversal.isConstructionActive()) {
				context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "cancel before the placement commits");
				if (!changed[0]) {
					context.setBlockState(new BlockPos(3, 3, 3), Blocks.STONE);
					traversal.tick();
					context.assertTrue(!traversal.isConstructionActive(), "changed task envelope cancels windup immediately");
					context.setBlockState(new BlockPos(3, 3, 3), Blocks.AIR);
					changed[0] = true;
				} else {
					target.discard();
					traversal.tick();
					context.assertTrue(!traversal.hasPendingConstruction(), "objective loss cancels task and claim");
					context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "cancelled work consumes no budget");
					hunter.discard(); context.complete();
				}
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_construction_lease", tickLimit = 220)
	public void lostClaimTargetDriftAndTraversalRemovalCancelWindup(TestContext context) {
		arena(context);
		gap(context);
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		int[] stage = {0};
		context.runAtEveryTick(() -> {
			context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "every interrupted windup must preserve budget");
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			if (activeExactClaim(traversal, hunter, false) != null) {
				if (stage[0] == 0) {
					com.branrod.crossednomad.util.CrossedTerrainCoordinator.release(hunter);
					hunter.setOnGround(false);
					traversal.tick();
					context.assertTrue(!traversal.isConstructionActive(), "lost claim cancels even when a fresh probe is UNKNOWN");
					hunter.setOnGround(true);
				} else if (stage[0] == 1) {
					target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(6, 2, 5))), 0.0F, 0.0F);
					traversal.tick();
					context.assertTrue(!traversal.hasPendingConstruction(), "objective drift cancels exact work immediately");
					context.assertTrue(!traversal.isEscalationConfirmed(), "new destination must collect fresh evidence");
				} else {
					traversal.stop();
					GameTestEntityAccess.removeGoal(hunter, traversal);
					context.assertTrue(!traversal.hasPendingConstruction(), "traversal removal must stop service and release claims");
					hunter.discard(); target.discard(); context.complete();
				}
				stage[0]++;
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v35_recalculation", tickLimit = 60)
	public void ownedRecalculationRetiresButEquivalentExternalCommandSurvives(TestContext context) {
		arena(context);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		hunter.setAiDisabled(true);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start(); traversal.tick();
		Path original = hunter.getNavigation().getCurrentPath();
		context.assertTrue(original != null, "owned path installed");
		context.runAtTick(25, () -> {
			hunter.setOnGround(true);
			hunter.getNavigation().recalculatePath();
			Path recalculated = hunter.getNavigation().getCurrentPath();
			context.assertTrue(recalculated != null && recalculated != original, "vanilla must replace the owned Path");
			traversal.stop();
			context.assertTrue(hunter.getNavigation().isIdle(), "cancellation stops recalculated owned request");
			traversal.start(); traversal.tick();
			Path owned = hunter.getNavigation().getCurrentPath();
			context.assertTrue(owned != null && hunter.getNavigation().startMovingAlong(owned, 0.8D), "another command can reuse the identical Path");
			traversal.stop();
			context.assertTrue(hunter.getNavigation().getCurrentPath() == owned, "external command survives even with identical path identity");
			hunter.discard(); target.discard(); context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v35_drift", tickLimit = 100)
	public void adjacentLiveDriftRetainsRelevantConstructionAndClaim(TestContext context) {
		arena(context); gap(context);
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		int budget = hunter.getBuildBlocksAvailable();
		context.runAtEveryTick(() -> {
			CrossedTraversalGoal traversal = hunter.getTraversalGoal();
			ExactClaim claim = activeExactClaim(traversal, hunter, false);
			if (claim != null) {
				int starts = traversal.getConstructionStarts();
				BlockPos actionBlock = claim.actionBlock();
				BlockPos standCell = claim.reservationCell();
				context.assertTrue(com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(hunter,
						actionBlock, standCell), "windup owns an exact claim before drift");
				var before = context.getWorld().getBlockState(actionBlock);
				hunter.setAiDisabled(true);
				long driftTick = context.getWorld().getTime();
				long probes = traversal.getFreshProbeCount();
				target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(6, 2, 4))), 0, 0);
				// Stage denial through this world tick; let the guard expire naturally.
				setTraversalLong(traversal, "probeDeniedUntil", driftTick + 1);
				traversal.tick();
				context.assertTrue(traversal.isConstructionActive() && traversal.hasPendingConstruction(),
						"one block same-target drift must retain still-relevant exact construction");
				context.assertTrue(com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(hunter,
						actionBlock, standCell), "adjacent drift must retain the exact construction claim");
				context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "drift consumes no construction budget");
				context.assertEquals(context.getWorld().getBlockState(actionBlock), before, "drift commits no placement");
				context.assertEquals(traversal.getConstructionStarts(), starts, "one block drift must not restart construction");
				context.assertEquals(traversal.getFreshProbeCount(), probes, "retained construction honors probe denial");
				context.assertEquals(traversal.getObjective().position(), target.getBlockPos(),
						"live objective must follow the moved target while the exact task stays committed");
				hunter.discard(); target.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v3_drift_pursuit", tickLimit = 60)
	public void adjacentLiveDriftPreservesValidVanillaPursuit(TestContext context) {
		arena(context);
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		HunterCrossedEntity hunter = hunter(context, target);
		hunter.setAiDisabled(true);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start(); traversal.tick();
		Path path = hunter.getNavigation().getCurrentPath();
		context.assertTrue(path != null && path.reachesTarget() && !path.isFinished(), "complete pursuit path installed");
		target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(5, 2, 4))), 0, 0);
		traversal.tick();
		context.assertTrue(hunter.getNavigation().getCurrentPath() == path && !hunter.getNavigation().isIdle(), "adjacent drift retains usable vanilla pursuit");
		context.assertTrue(!traversal.hasPendingConstruction() && !traversal.isEscalationConfirmed(), "moving pursuit has no stale terrain evidence");
		hunter.discard(); target.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v35_dimensions")
	public void coordinateObjectivesPersistOnlyInTheirOriginalDimension(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null);
		hunter.setAiDisabled(true);
		BlockPos pos = context.getAbsolutePos(new BlockPos(6, 2, 3));
		hunter.setHuntingPartyInvestigationTarget(pos, 1000);
		hunter.startLastKnownTargetSearch(pos);
		hunter.setVillageWarningInvestigationTarget(pos, 1000);
		net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound();
		hunter.writeCustomDataToNbt(saved);
		HunterCrossedEntity restored = hunter(context, null);
		restored.setAiDisabled(true);
		restored.readCustomDataFromNbt(saved);
		context.assertTrue(pos.equals(restored.getHuntingPartyInvestigationTarget()) && pos.equals(restored.getLastKnownTargetPos())
				&& pos.equals(restored.getVillageWarningInvestigationTarget()), "same-world persistence retains all objectives");
		net.minecraft.server.world.ServerWorld foreign = context.getWorld().getServer().getWorld(net.minecraft.world.World.NETHER);
		HunterCrossedEntity moved = new HunterCrossedEntity(ModEntities.HUNTER_CROSSED, foreign);
		moved.readCustomDataFromNbt(saved);
		assertNoCoordinates(context, moved);
		// A live entity dimension change must invalidate before either an AI tick or a save.
		setFixtureWorld(restored, foreign);
		assertNoCoordinates(context, restored);
		setFixtureWorld(restored, context.getWorld());
		assertNoCoordinates(context, restored);
		NbtCompound legacy = saved.copy();
		legacy.remove("CoordinateObjectiveDimension");
		hunter.readCustomDataFromNbt(legacy);
		context.assertTrue(pos.equals(hunter.getHuntingPartyInvestigationTarget()) && pos.equals(hunter.getLastKnownTargetPos())
				&& pos.equals(hunter.getVillageWarningInvestigationTarget()), "legacy NBT inherits the loaded dimension");
		for (String stamp : List.of("", "invalid dimension!", "minecraft:the_end")) {
			net.minecraft.nbt.NbtCompound old = saved.copy();
			old.putString("CoordinateObjectiveDimension", stamp);
			hunter.readCustomDataFromNbt(old);
			assertNoCoordinates(context, hunter);
		}
		hunter.discard(); restored.discard(); moved.discard(); context.complete();
	}

	private static void assertNoCoordinates(TestContext context, HunterCrossedEntity hunter) {
		context.assertTrue(hunter.getHuntingPartyInvestigationTarget() == null && hunter.getLastKnownTargetPos() == null
				&& hunter.getVillageWarningInvestigationTarget() == null && hunter.getActiveBreachGoalPos() == null,
				"foreign or unknown-dimension coordinates must be discarded");
		context.assertTrue(!hunter.hasActiveHuntingPartyInvestigation() && !hunter.hasActiveLastKnownTargetSearch()
				&& !hunter.hasActiveVillageWarningInvestigation(), "discarded objectives cannot reactivate");
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v35_targets")
		public void bothEnginesRejectForeignLiveTargetsAndLeaderPropagation(TestContext context) {
			arena(context);
			HunterCrossedEntity leader = hunter(context, null);
			HunterCrossedEntity follower = hunter(context, null);
			leader.setAiDisabled(true); follower.setAiDisabled(true);
			UUID partyId = UUID.randomUUID();
			leader.setHuntingPartyId(partyId);
			leader.makeHuntLeader(leader.getRandom(), false);
			follower.setHuntingPartyId(partyId);
			follower.setHuntingPartyLeader(leader);
			net.minecraft.server.world.ServerWorld foreign = context.getWorld().getServer().getWorld(net.minecraft.world.World.NETHER);
		List<net.minecraft.entity.LivingEntity> targets = List.of(
				new VillagerEntity(EntityType.VILLAGER, context.getWorld()),
				new net.minecraft.entity.passive.WanderingTraderEntity(EntityType.WANDERING_TRADER, context.getWorld()),
				new net.minecraft.entity.passive.IronGolemEntity(EntityType.IRON_GOLEM, context.getWorld()),
				context.createMockPlayer(net.minecraft.world.GameMode.SURVIVAL));
		for (net.minecraft.entity.LivingEntity live : targets) {
				setFixtureWorld(live, context.getWorld());
				leader.setTarget(live); follower.setTarget(null);
				follower.getTraversalGoal().tick();
				context.assertTrue(leader.getTarget() == live && follower.getTarget() == live, "same-world live target propagates");
				setFixtureWorld(live, foreign);
				context.assertTrue(!leader.isValidLiveTarget(live) && leader.getTarget() == null && follower.getTarget() == null,
						"traversal loses moved live targets immediately: " + live.getType());
				context.assertTrue(leader.getActiveBreachGoalPos() == null, "traversal cannot retain foreign target coordinates");
				follower.setTarget(live);
				context.assertTrue(follower.getTarget() == null, "foreign references cannot be propagated");
				follower.getTraversalGoal().tick();
				context.assertTrue(follower.getTarget() == null, "leader support must not propagate moved targets");
				setFixtureWorld(live, context.getWorld());
		}
		leader.discard(); follower.discard(); targets.forEach(net.minecraft.entity.Entity::discard); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v35_support")
	public void survivalSemanticsProtectAttachmentsWithoutBlockingLegalBreach(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null); hunter.setAiDisabled(true);
		BlockPos support = new BlockPos(3, 3, 3);
		BlockPos absolute = context.getAbsolutePos(support);
		context.setBlockState(support, Blocks.DIRT);
		List<BlockState> attachments = List.of(
				Blocks.WALL_TORCH.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, net.minecraft.util.math.Direction.EAST),
				Blocks.LADDER.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, net.minecraft.util.math.Direction.EAST),
				Blocks.STONE_BUTTON.getDefaultState().with(net.minecraft.state.property.Properties.BLOCK_FACE, net.minecraft.block.enums.BlockFace.WALL)
						.with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, net.minecraft.util.math.Direction.EAST));
		for (BlockState attachment : attachments) {
			context.setBlockState(support.east(), attachment);
			context.assertTrue(attachment.canPlaceAt(context.getWorld(), absolute.east()), "fixture attachment survives before removal");
			context.assertTrue(!com.branrod.crossednomad.util.CrossedWorldModificationPolicy.canBreak(context.getWorld(), absolute, hunter),
					"support must protect " + attachment);
			context.setBlockState(support.east(), Blocks.AIR);
		}
		for (BlockState attachment : List.of(Blocks.TORCH.getDefaultState(), Blocks.RAIL.getDefaultState(), Blocks.REDSTONE_WIRE.getDefaultState())) {
			context.setBlockState(support.up(), attachment);
			context.assertTrue(!com.branrod.crossednomad.util.CrossedWorldModificationPolicy.canBreak(context.getWorld(), absolute, hunter),
					"floor support must protect " + attachment);
			context.setBlockState(support.up(), Blocks.AIR);
		}
		context.setBlockState(support.east(), Blocks.CHEST);
		context.assertTrue(!com.branrod.crossednomad.util.CrossedWorldModificationPolicy.canBreak(context.getWorld(), absolute, hunter), "block entity neighbor remains protected");
		context.setBlockState(support.east(), Blocks.BEDROCK);
		context.assertTrue(com.branrod.crossednomad.util.CrossedWorldModificationPolicy.canBreak(context.getWorld(), absolute, hunter), "independent protected full cube permits legal dirt breach");
		hunter.discard(); context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_plan_backoff_natural_reset", tickLimit = 80)
	public void usableNaturalRouteClearsStaleFailedPlanBackoff(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = hunter(context, null);
		hunter.setAiDisabled(true);
		BlockPos target = context.getAbsolutePos(new BlockPos(5, 2, 3));
		TraversalObjective objective = new TraversalObjective(TraversalObjective.Kind.INVESTIGATION,
				null, context.getWorld().getRegistryKey(), target, null, 1.0D, 1.0D, false);
		CrossedTraversalGoal traversal = new CrossedTraversalGoal(hunter, List.of(mob -> objective));
		traversal.start();
		boolean[] injected = {false};
		context.runAtEveryTick(() -> {
			traversal.tick();
			if (!injected[0] && traversal.getFreshProbeCount() > 0L
					&& hunter.getNavigation().getCurrentPath() != null) {
				long now = context.getWorld().getTime();
				setTraversalInt(traversal, "failedTerrainPlanAttempts", 5);
				setTraversalLong(traversal, "nextTerrainPlanAt", now + 600L);
				injected[0] = true;
				return;
			}
			if (injected[0] && getTraversalInt(traversal, "failedTerrainPlanAttempts") == 0
					&& getTraversalLong(traversal, "nextTerrainPlanAt") <= context.getWorld().getTime()) {
				hunter.discard();
				context.complete();
			} else if (context.getTick() == 70L) {
				hunter.discard();
				context.throwGameTestException("a usable vanilla route left stale hard terrain-plan backoff active");
			}
		});
	}

	private static void setFixtureWorld(net.minecraft.entity.Entity entity, net.minecraft.world.World world) {
		try {
			java.lang.reflect.Method method = net.minecraft.entity.Entity.class.getDeclaredMethod("setWorld", net.minecraft.world.World.class);
			method.setAccessible(true); method.invoke(entity, world);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static void setTraversalLong(CrossedTraversalGoal traversal, String name, long value) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); field.setLong(traversal, value);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static long getTraversalLong(CrossedTraversalGoal traversal, String name) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); return field.getLong(traversal);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static void setTraversalInt(CrossedTraversalGoal traversal, String name, int value) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); field.setInt(traversal, value);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static Object getTraversalObject(CrossedTraversalGoal traversal, String name) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); return field.get(traversal);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static int getTraversalInt(CrossedTraversalGoal traversal, String name) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); return field.getInt(traversal);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static void prepareDistantBreachArena(TestContext context, boolean sealed) {
		// The existing large_empty template is 32x16x16. A full-height floor ensures
		// the outside target and the alternate exit are genuinely reachable by vanilla.
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
			}
		}
		if (sealed) {
			// A roofed, otherwise unbreakable room: no flank, climb, vertical escape,
			// or pre-existing body-height opening. Only the exact x=8,z=7 entrance
			// can be mined; a different x=8,z=9 aperture opens later in the test.
			for (int x = 2; x <= 8; x++) {
				for (int z = 4; z <= 10; z++) {
					for (int y = 2; y <= 5; y++) {
						if (x == 2 || x == 8 || z == 4 || z == 10 || y == 5) {
							context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
						}
					}
				}
			}
		} else {
			// The same single breakable obstruction without side walls or a roof.
			// The full template-width barrier blocks a natural detour inside the
			// loaded arena, but the hunter is not trapped in a chamber.
			for (int z = 0; z < 16; z++) {
				for (int y = 2; y <= 5; y++) {
					context.setBlockState(new BlockPos(8, y, z), Blocks.BEDROCK);
				}
			}
		}
		context.setBlockState(new BlockPos(8, 2, 7), Blocks.DIRT);
		context.setBlockState(new BlockPos(8, 3, 7), Blocks.DIRT);
		for (int x : List.of(0, 15, 31)) {
			for (int z : List.of(0, 15)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static HunterCrossedEntity distantBreachHunter(TestContext context, VillagerEntity target) {
		HunterCrossedEntity hunter = hunter(context, target);
		hunter.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(4, 2, 7))), 0, 0);
		hunter.setOnGround(true);
		hunter.getNavigation().setRangeMultiplier(DISTANT_BREACH_NAV_MULTIPLIER);
		return hunter;
	}

	private static void assertBeyondDistantBreachRange(TestContext context, HunterCrossedEntity hunter, BlockPos farSide) {
		double vanillaRange = hunter.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE)
				* DISTANT_BREACH_NAV_MULTIPLIER;
		double distanceSquared = hunter.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(context.getAbsolutePos(farSide)));
		context.assertTrue(distanceSquared > vanillaRange * vanillaRange,
				"far target must be outside the actual configured vanilla navigation search range");
		context.assertTrue(distanceSquared < Math.pow(hunter.getAttributeValue(
				net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE), 2),
				"far target must remain inside Hunter target follow range, avoiding unrelated target-memory loss");
		context.assertTrue(context.getAbsolutePos(new BlockPos(12, 2, 7)).getSquaredDistance(
				context.getAbsolutePos(farSide)) > 16.0D, "same target must move farther than the old four-block drift threshold");
	}

	private static void assertSameDistantBreach(TestContext context, CrossedTraversalGoal traversal,
			HunterCrossedEntity hunter, VillagerEntity target, BlockPos actionBlock, int starts, int priorWindup,
			String circumstance) {
		context.assertTrue(hunter.getTarget() == target, circumstance + " retains the same valid live target");
		context.assertTrue(traversal.isBreachActive() && traversal.hasPendingBreach(),
				circumstance + " preserves the active exact break");
		context.assertEquals(traversal.getBreachStarts(), starts, circumstance + " does not restart breaking");
		ExactClaim claim = activeExactClaim(traversal, hunter, true);
		context.assertTrue(claim != null, circumstance + " retains the actual exact claim");
		context.assertEquals(claim.actionBlock(), actionBlock, circumstance + " retains the original obstruction");
		context.assertEquals(claim.reservationCell(), context.getAbsolutePos(new BlockPos(7, 2, 7)),
				circumstance + " retains the original exact work source");
		context.assertTrue(traversal.getActiveBreakWindupTicks() >= priorWindup,
				circumstance + " must not reset accumulated break windup");
	}

	private static void gap(TestContext context) {
		for (int x = 3; x <= 4; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.AIR);
				context.setBlockState(new BlockPos(x, 0, z), Blocks.LAVA);
			}
		}
	}

	private static int assertOnlyConstruction(TestContext context, Map<BlockPos, BlockState> before) {
		int placed = 0;
		for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
			BlockState current = context.getBlockState(entry.getKey());
			if (!current.equals(entry.getValue())) {
				context.assertTrue(entry.getValue().isAir() && current.isOf(Blocks.COBBLESTONE),
						"V2 construction may only place support; must never breach: " + entry.getKey());
				placed++;
			}
		}
		return placed;
	}

	private static void arena(TestContext context) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 1; y < 8; y++) {
					context.setBlockState(new BlockPos(x, y, z), y == 1 || y == 7 || x == 0 || x == 7 || z == 0 || z == 7 ? Blocks.BEDROCK : Blocks.AIR);
				}
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static void wall(TestContext context, int maxZ) {
		for (int z = 1; z <= maxZ; z++) {
			for (int y = 2; y < 7; y++) { context.setBlockState(new BlockPos(4, y, z), Blocks.DIRT); }
		}
	}

	private static VillagerEntity target(TestContext context, BlockPos pos) {
		VillagerEntity target = context.spawnEntity(EntityType.VILLAGER, pos);
		target.setAiDisabled(true); target.setInvulnerable(true); target.setPersistent();
		return target;
	}

	private static HunterCrossedEntity hunter(TestContext context, VillagerEntity target) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		GameTestEntityAccess.clearTargetGoals(hunter); hunter.setPersistent(); hunter.refreshBuildBlockBudget();
		// These fixture spawns are exactly on the known flat floor. Immediate manual probes
		// need the ground state vanilla normally establishes during the first physics tick.
		hunter.setOnGround(true);
		hunter.setTarget(target);
		return hunter;
	}

	private static ExactClaim activeExactClaim(
			CrossedTraversalGoal traversal,
			Crossed hunter,
			boolean breach) {
		if (breach ? !traversal.isBreachActive() : !traversal.isConstructionActive()) {
			return null;
		}
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField("pendingAction");
			field.setAccessible(true);
			Object action = field.get(traversal);
			if (action == null) { return null; }
			var block = action.getClass().getDeclaredMethod("blockPos");
			var stand = action.getClass().getDeclaredMethod("standPos");
			var source = action.getClass().getDeclaredMethod("sourcePos");
			block.setAccessible(true);
			stand.setAccessible(true);
			source.setAccessible(true);
			BlockPos actionBlock = (BlockPos) block.invoke(action);
			BlockPos standCell = (BlockPos) stand.invoke(action);
			BlockPos sourceCell = (BlockPos) source.invoke(action);
			BlockPos reservationCell = breach ? sourceCell : standCell;
			return com.branrod.crossednomad.util.CrossedTerrainCoordinator.ownsClaim(
					hunter, actionBlock, reservationCell)
						? new ExactClaim(actionBlock, reservationCell)
						: null;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private record ExactClaim(BlockPos actionBlock, BlockPos reservationCell) {}

	private static ArrivalCountingHunter arrivalCountingHunter(TestContext context, VillagerEntity target) {
		ArrivalCountingHunter hunter = new ArrivalCountingHunter(context.getWorld(), target.getUuid());
		Vec3d spawn = context.getAbsolute(new Vec3d(2.5D, 2.0D, 3.5D));
		hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
		context.getWorld().spawnEntity(hunter);
		GameTestEntityAccess.clearTargetGoals(hunter);
		hunter.setPersistent();
		hunter.refreshBuildBlockBudget();
		hunter.setOnGround(true);
		hunter.setTarget(target);
		return hunter;
	}

	private static final class ArrivalCountingHunter extends HunterCrossedEntity {
		private final UUID watchedTarget;
		private int arrivalLosChecks;

		private ArrivalCountingHunter(World world, UUID watchedTarget) {
			super(ModEntities.HUNTER_CROSSED, world);
			this.watchedTarget = watchedTarget;
		}

		@Override
		public boolean canUseRangedAttack() {
			return false;
		}

		@Override
		public boolean canSee(Entity entity) {
			if (this.watchedTarget.equals(entity.getUuid())) {
				this.arrivalLosChecks++;
			}
			return super.canSee(entity);
		}

		private void resetArrivalLosChecks() {
			this.arrivalLosChecks = 0;
		}
	}

	private static Map<BlockPos, BlockState> snapshot(TestContext context) {
		Map<BlockPos, BlockState> states = new HashMap<>();
		BlockPos.iterate(0, 1, 0, 7, 7, 7).forEach(pos -> states.put(pos.toImmutable(), context.getBlockState(pos)));
		return states;
	}

	private static void assertTerrain(TestContext context, Map<BlockPos, BlockState> states, HunterCrossedEntity hunter, int budget) {
		states.forEach((pos, state) -> context.assertEquals(context.getBlockState(pos), state, "V2 foundation must not edit terrain at " + pos));
		context.assertEquals(hunter.getBuildBlocksAvailable(), budget, "natural travel must preserve construction budget");
	}
}
