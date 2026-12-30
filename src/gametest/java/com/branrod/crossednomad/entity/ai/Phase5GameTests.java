package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/** Production providers and traversal; fixture controls never replace a movement goal. */
public final class Phase5GameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_phase5",
				Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_sustained_same_height_crowd_cliff", tickLimit = 260, required = true)
	public void crowdedNamedMustNotWalkOffWhenPlayerIsBeyondUnsupportedCrown(TestContext c) {
		for (int x = 4; x <= 16; x++) {
			for (int z = 3; z <= 10; z++) {
				c.setBlockState(new BlockPos(x, 7, z),
						Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true));
			}
		}
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(8.5D, 8.0D, 13.5D)), 0, 0);
		player.setInvulnerable(true);
		player.setNoGravity(true);
		player.setOnGround(false);
		List<Crossed> pursuers = new java.util.ArrayList<>();
		for (int i = 0; i < 8; i++) {
			Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
					new BlockPos(7 + i % 4, 8, 5 + i / 4));
			GameTestEntityAccess.restoreDefaultGoals(named);
			GameTestEntityAccess.clearTargetGoals(named);
			named.setOnGround(true);
			named.setPersistent();
			named.setTarget(player);
			pursuers.add(named);
		}
		boolean[] approachedLip = {false};
		c.runAtEveryTick(() -> {
			for (Crossed named : pursuers) {
				Vec3d relative = c.getRelative(named.getPos());
				c.assertTrue(named.isAlive() && relative.y >= 7.7D
						&& named.fallDistance <= named.getMaximumPlannedDrop() + 0.75F,
						"FIRST WRONG TRANSITION: a crowded Named walked off the unsupported player-side rim: "
								+ relative + " tick=" + c.getTick() + " " + named.getTraversalGoal().getDebugSummary());
				approachedLip[0] |= relative.z >= 9.0D;
			}
			if (c.getTick() >= 210L) {
				c.assertTrue(approachedLip[0],
						"fixture must actually bring the crowd to the live unsupported-target rim");
				pursuers.forEach(Crossed::discard);
				player.discard();
				c.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_same_height_side_cliff_brake", required = true)
	public void sameHeightPlayerBeyondCanopyRimCannotCommandUncertifiedFall(TestContext c) {
		for (int x = 6; x <= 11; x++) {
			for (int z = 6; z <= 9; z++) {
				c.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_LEAVES);
			}
		}
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(8.5D, 8.0D, 13.5D)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 8, 9));
		GameTestEntityAccess.clearTargetGoals(named);
		BlockPos rim = c.getAbsolutePos(new BlockPos(8, 8, 9));
		named.refreshPositionAndAngles(rim.getX() + 0.5D, rim.getY(), rim.getZ() + 0.55D, 0, 0);
		named.setOnGround(true);
		named.setTarget(player);
		c.assertTrue(named.getY() == player.getY(),
				"regression requires a same-height player, not the previously handled low target");
		CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
		control.moveTo(named.getX(), named.getY(), named.getZ() + 3.0D, 1.2D);
		c.assertTrue(control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"FIRST WRONG TRANSITION: a same-height player outside the leaf edge is not a certified landing");
		named.setVelocity(0.0D, 0.0D, 0.18D);
		control.tick();
		c.assertTrue(named.getVelocity().horizontalLengthSquared() < 1.0E-12D,
				"an unsafe uncommitted MOVE_TO must remove its outward horizontal impulse");
		double rimZ = named.getZ();
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 1.1D));
		c.assertTrue(Math.abs(named.getZ() - rimZ) < 1.0E-6D,
				"FIRST WRONG TRANSITION: actual physics must reject accumulated outward travel");

		// The next stand is now genuinely supported: no blanket player-position ban.
		c.setBlockState(new BlockPos(8, 7, 10), Blocks.OAK_LEAVES);
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 0.2D));
		c.assertTrue(named.getZ() > rimZ + 0.15D,
				"supported physical movement must remain permitted after the edge changes");
		control.moveTo(named.getX(), named.getY(), named.getZ() + 3.0D, 1.2D);
		c.assertTrue(!control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"a real, loaded adjacent stand permits ordinary supported pursuit");
		named.discard();
		player.discard();
		c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_rim_approach_predictive_guard", required = true)
	public void playerApproachingCanopyLipCannotDrawNamedOverLastSupport(TestContext c) {
		for (int x = 6; x <= 11; x++) {
			for (int z = 6; z <= 9; z++) {
				c.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_LEAVES);
			}
		}
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(8.5D, 8.0D, 9.7D)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 8, 9));
		GameTestEntityAccess.clearTargetGoals(named);
		BlockPos rim = c.getAbsolutePos(new BlockPos(8, 8, 9));
		named.refreshPositionAndAngles(rim.getX() + 0.5D, rim.getY(), rim.getZ() + 0.55D, 0, 0);
		named.setOnGround(true);
		named.setTarget(player);
		c.assertTrue(CrossedMotionModel.isSafeParkourStand(c.getWorld(), player.getBlockPos(), named.getWidth()),
				"fixture requires player center still within the supported outer leaf block");
		CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
		control.moveTo(named.getX(), named.getY(), named.getZ() + 3.0D, 1.2D);
		c.assertTrue(control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"FIRST WRONG TRANSITION: near-lip target must not authorize next unsupported ground step");
		double rimZ = named.getZ();
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 0.8D));
		c.assertTrue(Math.abs(named.getZ() - rimZ) < 1.0E-6D,
				"final physics must reject outgoing travel before player center fully leaves leaf block");
		c.setBlockState(new BlockPos(8, 7, 10), Blocks.OAK_LEAVES);
		c.assertTrue(!control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"newly supported ground must immediately restore ordinary movement");
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 0.2D));
		c.assertTrue(named.getZ() > rimZ + 0.15D,
				"new support must allow actual physics movement");
		named.discard();
		player.discard();
		c.complete();
	}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
				batchId = "named_elevated_tree_step_edge_guard", required = true)
		public void solidOneBlockTreeApproachStepDoesNotLookLikeUnsupportedCliff(TestContext c) {
			// Reproduced on a real server: a Named on a newly placed pillar support
			// was unable to walk onto a single adjacent cobblestone step toward a
			// player up in an oak canopy. Its ground guard only probed y and below.
			BlockPos actorFeet = new BlockPos(7, 8, 7);
			BlockPos stepBlock = actorFeet.east();
			c.setBlockState(actorFeet.down(), Blocks.STONE);
			c.setBlockState(stepBlock, Blocks.COBBLESTONE);
			c.setBlockState(new BlockPos(11, 12, 7), Blocks.OAK_LEAVES);
			var player = c.createMockPlayer(GameMode.SURVIVAL);
			player.refreshPositionAndAngles(
					Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(11, 13, 7))), 0, 0);
			player.setInvulnerable(true);
			player.setOnGround(true);
			Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, actorFeet);
			GameTestEntityAccess.clearTargetGoals(named);
			named.setOnGround(true);
			named.setTarget(player);
			CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
			BlockPos highStand = stepBlock.up();
			c.assertTrue(CrossedMotionModel.isSafeParkourStand(c.getWorld(),
					c.getAbsolutePos(highStand), named.getWidth()),
					"fixture requires a real body-clear, one-block elevated step");
			control.moveTo(c.getAbsolutePos(highStand).getX() + 0.5D,
					c.getAbsolutePos(highStand).getY(),
					c.getAbsolutePos(highStand).getZ() + 0.5D, 1.2D);
			c.assertTrue(!control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
					"FIRST WRONG TRANSITION: a solid adjacent step with safe upper stand must not be treated as a canopy void");
			c.assertTrue(!control.mustBrakeUncertifiedPhysicalStep(new Vec3d(0.13D, 0, 0)),
					"the physical collision guard must also permit a real adjacent ascent");

			// The same elevated player must NOT license an unsupported sideways
			// run out over the adjacent leaf edge. One safe high block never proves
			// that a far gap or a diagonal skip can be walked.
			control.moveTo(named.getX(), named.getY(), named.getZ() + 3.0D, 1.2D);
			c.assertTrue(control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
					"high target must not weaken the adjacent unsupported-rim brake");
			c.assertTrue(control.mustBrakeUncertifiedPhysicalStep(new Vec3d(0.0D, 0.0D, 0.13D)),
					"final physics must still refuse unsupported lateral motion");
			named.discard();
			player.discard();
			c.complete();
		}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_targetless_crown_search_brake", required = true)
	public void namedWithoutLiveTargetCannotWalkOffWhileSearchingLastKnownCrown(TestContext c) {
		for (int x = 6; x <= 11; x++) {
			for (int z = 6; z <= 9; z++) {
				c.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_LEAVES);
			}
		}
		Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 8, 9));
		GameTestEntityAccess.clearTargetGoals(named);
		BlockPos rim = c.getAbsolutePos(new BlockPos(8, 8, 9));
		named.refreshPositionAndAngles(rim.getX() + 0.5D, rim.getY(), rim.getZ() + 0.55D, 0, 0);
		named.setOnGround(true);
		c.assertTrue(named.getTarget() == null,
				"fixture must reproduce target=null rather than an active player chase");
		named.startLastKnownTargetSearch(c.getAbsolutePos(new BlockPos(8, 8, 13)));
		c.assertTrue(named.hasActiveLastKnownTargetSearch(),
				"fixture must carry actual player-position search evidence after direct target loss");
		CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
		control.moveTo(named.getX(), named.getY(), named.getZ() + 3.0D, 1.2D);
		c.assertTrue(control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"FIRST WRONG TRANSITION: targetless search cannot disable physical edge safety");
		double rimZ = named.getZ();
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 1.1D));
		c.assertTrue(Math.abs(named.getZ() - rimZ) < 1.0E-6D,
				"targetless Named physical move must not cross unsupported canopy rim");
		c.setBlockState(new BlockPos(8, 7, 10), Blocks.OAK_LEAVES);
		c.assertTrue(!control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal()),
				"supported adjacent stand immediately restores movement without a live target");
		named.move(MovementType.SELF, new Vec3d(0.0D, 0.0D, 0.2D));
		c.assertTrue(named.getZ() > rimZ + 0.15D,
				"physical search movement stays functional after support is placed");
		named.discard();
		c.complete();
	}

	/** Seen after a chase through a stronghold: still searching, up on a bench, and every way along it was a void. */
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_search_from_a_bench", required = true)
	public void whoeverSearchesOnABenchWalksAlongItAndUpOntoIt(TestContext c) {
		for (int x = 5; x <= 9; x++) { c.setBlockState(new BlockPos(x, 7, 8), Blocks.STONE); }
		var bench = com.branrod.crossednomad.registry.StructureBlocks.LOG_BENCH.getDefaultState()
				.with(net.minecraft.state.property.Properties.HORIZONTAL_AXIS, net.minecraft.util.math.Direction.Axis.X);
		c.setBlockState(new BlockPos(7, 8, 8), bench);
		c.setBlockState(new BlockPos(8, 8, 8), bench);
		Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(7, 9, 8));
		GameTestEntityAccess.clearTargetGoals(named);
		named.startLastKnownTargetSearch(c.getAbsolutePos(new BlockPos(9, 8, 8)));
		BlockPos seat = c.getAbsolutePos(new BlockPos(7, 8, 8));
		double top = seat.getY() + com.branrod.crossednomad.structure.block.LogBenchBlock.SEAT;
		CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
		java.util.List<String> held = new java.util.ArrayList<>();
		// Along the bench, down from it, up onto it.
		double[][] walks = {{0.5D, top, 1.0D}, {0.5D, top, -1.0D}, {-0.4D, seat.getY(), 1.0D}};
		for (double[] walk : walks) {
			named.refreshPositionAndAngles(seat.getX() + walk[0], walk[1], seat.getZ() + 0.5D, 0, 0);
			named.setOnGround(true);
			control.moveTo(named.getX() + walk[2], named.getY(), named.getZ(), 1.0D);
			if (control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal())
					|| control.mustBrakeUncertifiedPhysicalStep(new Vec3d(0.13D * walk[2], 0, 0))) { held.add(java.util.Arrays.toString(walk)); }
		}
		// Beside it there is nothing at all, and that is still an edge.
		named.refreshPositionAndAngles(seat.getX() + 0.5D, top, seat.getZ() + 0.5D, 0, 0);
		named.setOnGround(true);
		control.moveTo(named.getX(), named.getY(), named.getZ() + 1.0D, 1.0D);
		boolean edge = control.mustBrakeUncertifiedGroundEdge(named.getTraversalGoal())
				&& control.mustBrakeUncertifiedPhysicalStep(new Vec3d(0, 0, 0.13D));
		named.discard();
		c.assertTrue(edge, "the side without any ground stays an edge");
		c.assertTrue(held.isEmpty(), "held back on or in front of a bench: " + held);
		c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "route_v3_wall_is_not_a_gap", required = true)
	public void solidTallWallCannotBePlannedAsAnAirborneJump(TestContext c) {
		BlockPos from = new BlockPos(5, 8, 8);
		BlockPos middle = from.east();
		BlockPos landing = middle.east();
		c.setBlockState(from.down(), Blocks.STONE);
		c.setBlockState(landing.down(), Blocks.STONE);
		c.setBlockState(middle.down(), Blocks.STONE);
		c.setBlockState(middle, Blocks.OAK_PLANKS);
		c.setBlockState(middle.up(), Blocks.OAK_PLANKS);
		c.setBlockState(middle.up(2), Blocks.OAK_PLANKS);
		Crossed mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
		mob.setOnGround(true);
		BlockPos start = c.getAbsolutePos(from);
		BlockPos destination = c.getAbsolutePos(landing);
		CrossedRouteWorldView blocked = new CrossedRouteWorldView(
				c.getWorld(), mob, destination, 1.27D, c.getWorld().getTime());
		c.assertTrue(!blocked.jumpIntermediateHeadroom(start, destination),
				"FIRST WRONG TRANSITION: full-height wall must never be treated as an open parkour gap");
		c.assertTrue(blocked.neighbors(start).stream().noneMatch(edge ->
				edge.to().equals(destination) && (edge.action() == CrossedRoutePlanner.Action.JUMP
						|| edge.action() == CrossedRoutePlanner.Action.SPRINT_JUMP)),
				"wall-to-wall V3 shortcuts must not repeatedly preempt a valid physical mining plan");
		// A freshly opened but UNSUPPORTED middle cell must remain eligible for
		// the existing collision-aware jump simulation; this filter is not a
		// blanket ban on jumps across real gaps.
		c.setBlockState(middle, Blocks.AIR);
		c.setBlockState(middle.up(), Blocks.AIR);
		c.setBlockState(middle.up(2), Blocks.AIR);
		c.setBlockState(middle.down(), Blocks.AIR);
		CrossedRouteWorldView open = new CrossedRouteWorldView(
				c.getWorld(), mob, destination, 1.27D, c.getWorld().getTime());
		c.assertTrue(open.jumpIntermediateHeadroom(start, destination),
				"one-block unsupported air gap must still admit real jump physics");
		mob.discard();
		c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "nearby_player_cage_exact_breach", required = true)
	public void nearbyPlayerBehindFourHighOakWallGetsCompleteTwoBlockBreach(TestContext c) {
		for (int x = 4; x <= 14; x++) {
			for (int z = 3; z <= 12; z++) {
				c.setBlockState(new BlockPos(x, 7, z), Blocks.STONE);
			}
		}
		for (int x = 6; x <= 11; x++) {
			for (int z = 5; z <= 11; z++) {
				for (int y = 8; y <= 11; y++) {
					boolean shell = x == 6 || x == 11 || z == 5 || z == 11 || y == 11;
					c.setBlockState(new BlockPos(x, y, z), shell ? Blocks.OAK_PLANKS : Blocks.AIR);
				}
			}
		}
		BlockPos actorLocal = new BlockPos(12, 8, 8);
		BlockPos playerLocal = new BlockPos(10, 8, 8);
		BlockPos entrance = new BlockPos(11, 8, 8);
		var player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(Vec3d.ofBottomCenter(playerLocal)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		Crossed named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, actorLocal);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setAiDisabled(true);
		named.setOnGround(true);
		named.setTarget(player);
		BlockPos entranceAbsolute = c.getAbsolutePos(entrance);
		c.assertTrue(!named.canSee(player)
				&& c.getBlockState(entrance).isOf(Blocks.OAK_PLANKS)
				&& c.getBlockState(entrance.up()).isOf(Blocks.OAK_PLANKS),
				"fixture must enclose the player behind a real two-high solid wall");
		var route = CrossedTerrainPlanner.findExactMutationPlan(named,
				c.getAbsolutePos(playerLocal), true, true, false,
				Set.of(), 1.0D, 1).orElse(null);
		c.assertTrue(route != null && route.reachesGoal(),
				"FIRST WRONG TRANSITION: a nearby player behind breakable oak needs a complete, bounded approach route");
		List<TerrainAction> breaks = route.actions().stream()
				.filter(action -> action.type() == ActionType.BREAK).toList();
		c.assertTrue(breaks.size() == 2
				&& breaks.get(0).blockPos().equals(entranceAbsolute.up())
				&& breaks.get(1).blockPos().equals(entranceAbsolute)
				&& breaks.stream().allMatch(action -> action.sourcePos().equals(c.getAbsolutePos(actorLocal)))
				&& route.endpoint().equals(entranceAbsolute),
				"bounded exact planner must certify only the actual two-block east-wall aperture: " + route);
		c.assertTrue(c.getBlockState(entrance).isOf(Blocks.OAK_PLANKS)
				&& c.getBlockState(entrance.up()).isOf(Blocks.OAK_PLANKS),
				"planning is read-only; real executor alone may change the wall");
		named.discard();
		player.discard();
		c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_reuse")
	public void followerReusesIndependentRouteAfterFreshFailure(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		Path original = leader.getNavigation().getCurrentPath();
		c.assertTrue(original != null && original.reachesTarget(), "leader must publish an actual complete route");
		CrossedTraversalGuidance leaderGuidance = leader.getTraversalGoal().guidance();
		c.assertEquals(leaderGuidance.routeSafetyScans(), 0,
				"publishing a traversal-certified complete safe route must not repeat the full-route safety scan");
		int capturedGeometry = leaderGuidance.publishedGeometryReads();
		c.assertTrue(capturedGeometry > 0, "initial publication must capture bounded route geometry");
		leaderGuidance.publish(leader.getTraversalGoal().rawObjective(), original, true);
		c.assertEquals(leaderGuidance.publishedGeometryReads(), capturedGeometry,
				"unchanged same-key unexpired publication must no-op before route geometry capture");
		c.assertEquals(leaderGuidance.routeSafetyScans(), 0,
				"unchanged publication must not add a hidden full-route safety scan");
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 1, "production failure branch must consume guidance");
		c.assertTrue(follower.getTraversalGoal().guidance().reuseGeometryReads() > 0,
				"eligible follower reuse must still validate the captured shared geometry");
		c.assertTrue(follower.getTraversalGoal().guidance().routeSafetyScans() > 0,
				"eligible follower reuse must still perform follower-specific suffix safety validation");
		Path reused = follower.getNavigation().getCurrentPath();
		c.assertTrue(reused != null && reused != original && reused.getNode(0) != original.getNode(0), "consumer owns independent mutable path and nodes");
		c.assertTrue(!follower.canPillarToReach() && follower.getTraversalGoal().getConstructionStarts() == 0
				&& follower.getTraversalGoal().getBreachStarts() == 0, "route never grants terrain capability");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_reuse_proximity")
	public void farFollowerRejectsSharedRouteBeforeGeometryValidation(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,2));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,6));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,2)); assign(c, follower, new BlockPos(6,2,2));
		leader.getTraversalGoal().tick();
		Path original = leader.getNavigation().getCurrentPath();
		c.assertTrue(original != null && original.reachesTarget(), "leader must publish a complete reusable route");
		CrossedTraversalGuidance guidance = follower.getTraversalGoal().guidance();
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		int geometryReads = guidance.reuseGeometryReads();
		int safetyScans = guidance.routeSafetyScans();
		c.assertTrue(guidance.reuse(raw) == null, "far follower must not join a non-adjacent shared suffix");
		c.assertEquals(guidance.reuseGeometryReads(), geometryReads,
				"far follower rejection must happen before shared geometry block-state validation");
		c.assertEquals(guidance.routeSafetyScans(), safetyScans,
				"far follower rejection must happen before follower suffix safety validation");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_isolation")
	public void groupLeaderGeometryAndCapabilityChangesRejectGuidance(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.assignCrewRole(UUID.randomUUID(), leader.getUuid(), CrewRole.NORMAL);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "different group cannot reuse");
		group(leader, follower);
		var interruption = c.spawnEntity(EntityType.VILLAGER, new BlockPos(6,2,5));
		interruption.setAiDisabled(true);
		leader.setTarget(interruption); leader.setTarget(null); interruption.discard();
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "returning to identical objective cannot revive a prior target generation");
		restart(leader);
		follower.assignCrewRole(leader.getCrewId(), UUID.randomUUID(), CrewRole.NORMAL);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "replaced leader UUID invalidates previous guidance");
		group(leader, follower);
		follower.setPathfindingPenalty(PathNodeType.WALKABLE, -1.0F);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "own node restrictions are authoritative");
		follower.setPathfindingPenalty(PathNodeType.WALKABLE, 0.0F);
		c.setBlockState(new BlockPos(4,2,3), Blocks.STONE);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "changed route geometry invalidates snapshot");
		c.setBlockState(new BlockPos(4,2,3), Blocks.AIR);
		restart(leader);
		leader.discard(); restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "removed leader cannot publish");
		follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_fresh")
	public void freshVanillaRouteWinsBeforeGroupReuse(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick(); follower.getTraversalGoal().tick();
		c.assertTrue(follower.getNavigation().getCurrentPath().reachesTarget(), "fresh natural route installed");
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "fresh route outranks guidance");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_fresh_partial")
	public void freshUsefulPartialWinsBeforeGroupReuse(TestContext c) {
		largeFlatArena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,9,4));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,9,5));
		group(leader, follower);
		BlockPos relativeGoal = new BlockPos(28,9,4);
		BlockPos goal = c.getAbsolutePos(relativeGoal);
		assign(c, leader, relativeGoal); assign(c, follower, relativeGoal);
		leader.getTraversalGoal().tick();
		c.assertTrue(leader.getNavigation().getCurrentPath() != null && leader.getNavigation().getCurrentPath().reachesTarget(),
				"leader must publish a complete reusable route");

		Path partial = null;
		for (float multiplier : new float[]{0.05F, 0.10F, 0.20F, 0.35F, 0.50F}) {
			follower.getNavigation().setRangeMultiplier(multiplier);
			Path candidate = CrossedNaturalPathProbe.findFreshPathTo(follower, goal, 0);
			if (candidate != null && candidate.getEnd() != null && !candidate.isFinished() && !candidate.reachesTarget()
					&& candidate.getEnd().getBlockPos().getSquaredDistance(goal) + 1.0D
							< follower.getBlockPos().getSquaredDistance(goal)) {
				partial = candidate;
				break;
			}
		}
		c.assertTrue(partial != null, "fixture must produce a safe progress-making vanilla partial route");
		BlockPos expectedEnd = partial.getEnd().getBlockPos();
		follower.getTraversalGoal().tick();
		Path installed = follower.getNavigation().getCurrentPath();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0,
				"usable fresh partial route must outrank shared guidance");
		c.assertTrue(installed != null && !installed.reachesTarget() && installed.getEnd().getBlockPos().equals(expectedEnd),
				"production traversal must install its own useful partial endpoint");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_diagonal_geometry")
	public void changedDiagonalCornerRejectsSharedRoute(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,2));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,3));
		group(leader, follower);
		BlockPos relativeGoal = new BlockPos(6,2,6);
		assign(c, leader, relativeGoal); assign(c, follower, relativeGoal);
		leader.getTraversalGoal().tick();
		Path route = leader.getNavigation().getCurrentPath();
		c.assertTrue(route != null && route.reachesTarget(), "leader must publish a complete diagonal-capable route");
		Set<BlockPos> routeNodes = new HashSet<>();
		for (int i = 0; i < route.getLength(); i++) { routeNodes.add(route.getNode(i).getBlockPos()); }
		BlockPos corner = null;
		for (int i = 1; i < route.getLength() && corner == null; i++) {
			BlockPos a = route.getNode(i - 1).getBlockPos();
			BlockPos b = route.getNode(i).getBlockPos();
			if (a.getX() == b.getX() || a.getZ() == b.getZ() || a.getSquaredDistance(follower.getBlockPos()) <= 2.0D) { continue; }
			for (BlockPos candidate : new BlockPos[]{
					new BlockPos(b.getX(), a.getY(), a.getZ()),
					new BlockPos(a.getX(), a.getY(), b.getZ())}) {
				if (!routeNodes.contains(candidate) && c.getWorld().getBlockState(candidate).isAir()) {
					corner = candidate;
					break;
				}
			}
		}
		c.assertTrue(corner != null, "fixture must expose an off-node diagonal collision corner");
		c.getWorld().setBlockState(corner, Blocks.STONE.getDefaultState());
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0,
				"changed off-node diagonal geometry must invalidate the shared snapshot");
		c.assertTrue(follower.getNavigation().isIdle(), "invalid stale shared route cannot install movement");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_search", tickLimit = 100)
	public void hunterInspectsRealAlternativeWithoutMutation(TestContext c) {
		arena(c); wall(c);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		Map<BlockPos, BlockState> terrain = snapshot(c);
		BlockPos start = hunter.getBlockPos();
		hunter.setAiDisabled(false);
		boolean[] selected = {false};
		c.runAtEveryTick(() -> {
			TraversalObjective objective = hunter.getTraversalGoal().getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
				selected[0] = true;
				c.assertTrue(!objective.destructiveEntryAllowed() && objective.target() == null, "inspection cannot grant GPS or destruction");
			}
		});
		c.runAtTick(70L, () -> {
			c.assertTrue(selected[0] && hunter.getTraversalGoal().getSearchCandidateProbeCount() > 0, "real selector must execute structure search: " + hunter.getTraversalGoal().getDebugSummary() + " pos=" + hunter.getPos() + " probes=" + hunter.getTraversalGoal().getSearchCandidateProbeCount());
			c.assertTrue(!hunter.getBlockPos().equals(start), "hunter must actually move toward an alternative");
			c.assertTrue(hunter.getTraversalGoal().getCompletedInspectionCount() > 0, "hunter must reach a body-clear inspection stand");
			terrain.forEach((pos, state) -> c.assertEquals(c.getBlockState(pos), state, "weak search cannot mutate " + pos));
			c.assertTrue(hunter.getTraversalGoal().getSearchCandidateProbeCount() <= 3, "Hunter candidate probes remain bounded");
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_sectors", tickLimit = 80)
	public void namedCrewUsesDistinctSectorsAndReleasesRemovedMember(TestContext c) {
		arena(c); wall(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(5,2,3)); assign(c, follower, new BlockPos(5,2,3));
		leader.getNavigation().setRangeMultiplier(0.0F);
		follower.getNavigation().setRangeMultiplier(0.0F);
		c.runAtEveryTick(() -> {
			if (leader.isAlive() && leader.getTraversalGoal().isEscalationConfirmed()) { leader.getNavigation().setRangeMultiplier(1.0F); }
			if (follower.isAlive() && follower.getTraversalGoal().isEscalationConfirmed()) { follower.getNavigation().setRangeMultiplier(1.0F); }
			if (leader.isAlive()) { leader.getTraversalGoal().tick(); }
			if (follower.isAlive()) { follower.getTraversalGoal().tick(); }
		});
		c.runAtTick(24L, () -> {
			TraversalObjective a = leader.getTraversalGoal().getObjective();
			TraversalObjective b = follower.getTraversalGoal().getObjective();
			c.assertTrue(a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH && b.kind() == a.kind(), "both use production search destinations");
			c.assertTrue(!a.position().equals(b.position()), "members must receive distinct sectors");
			c.assertTrue(leader.getNavigation().getCurrentPath() != null && follower.getNavigation().getCurrentPath() != null
					&& leader.getNavigation().getCurrentPath().reachesTarget() && follower.getNavigation().getCurrentPath().reachesTarget(), "both assigned stands must be reachable: " + leader.getTraversalGoal().getDebugSummary() + " / " + follower.getTraversalGoal().getDebugSummary());
			leader.discard();
		});
		c.runAtTick(26L, () -> {
			c.assertTrue(follower.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"leader removal cancels its sector immediately");
			follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_opening", tickLimit = 80)
	public void rawOpeningRetiresSearchAndEvidenceLossStopsIt(TestContext c) {
		arena(c); wall(c);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		hunter.getNavigation().setRangeMultiplier(0.0F);
		Path[] warningRoute = {null};
		int[] searchesAtOpening = {0};
		c.runAtEveryTick(() -> {
			if (hunter.getTraversalGoal().isEscalationConfirmed()) { hunter.getNavigation().setRangeMultiplier(1.0F); }
			hunter.getTraversalGoal().tick();
		});
		c.runAtTick(14L, () -> {
			c.assertEquals(hunter.getTraversalGoal().getObjective().kind(), TraversalObjective.Kind.STRUCTURE_SEARCH, "must enter search before opening");
			c.setBlockState(new BlockPos(4,2,3), Blocks.AIR); c.setBlockState(new BlockPos(4,3,3), Blocks.AIR);
			searchesAtOpening[0] = ((com.branrod.crossednomad.gametest.NavigationProbeCounter) hunter.getNavigation())
					.crossedNomad$getPathSearchCount();
		});
		c.runAtTick(26L, () -> {
			c.assertEquals(hunter.getTraversalGoal().getObjective().kind(), TraversalObjective.Kind.INVESTIGATION, "fresh raw route must retire selected search");
			c.assertTrue(((com.branrod.crossednomad.gametest.NavigationProbeCounter) hunter.getNavigation())
					.crossedNomad$getPathSearchCount() > searchesAtOpening[0],
					"non-arrival search must still probe the newly opened raw objective");
			c.assertTrue(hunter.getNavigation().getCurrentPath().getEnd().getBlockPos().equals(c.getAbsolutePos(new BlockPos(5,2,3))), "raw natural endpoint installed");
			c.assertTrue(hunter.getTraversalGoal().getConstructionStarts() == 0 && hunter.getTraversalGoal().getBreachStarts() == 0, "no mutation after opening");
			warningRoute[0] = hunter.getNavigation().getCurrentPath();
			hunter.clearVillageWarningInvestigation();
		});
		c.runAtTick(28L, () -> {
			TraversalObjective afterLoss = hunter.getTraversalGoal().getObjective();
			c.assertTrue(afterLoss == null || afterLoss.kind() != TraversalObjective.Kind.INVESTIGATION
					&& afterLoss.kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"lost warning evidence must retire its investigation/search even if another valid provider takes over");
			if (afterLoss == null) {
				c.assertTrue(hunter.getNavigation().isIdle(), "no replacement objective means the old warning route must be stopped");
			} else {
				c.assertTrue(hunter.getNavigation().getCurrentPath() != warningRoute[0],
						"a lower-priority replacement objective cannot retain the old warning-owned route");
			}
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_bounds", tickLimit = 260)
		public void newSamePositionWarningGenerationGetsFreshBoundedSearchAfterPreemption(TestContext c) {
		arena(c); wall(c);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(3,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		c.runAtEveryTick(() -> hunter.getTraversalGoal().tick());
			int[] exhausted = {-1};
			long[] previousWarningRevision = {Long.MIN_VALUE};
			long[] previousEvidenceRevision = {Long.MIN_VALUE};
		c.runAtTick(100L, () -> {
			var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(6,2,5));
			target.setAiDisabled(true); hunter.setTarget(target);
		});
		c.runAtTick(102L, () -> { hunter.getTarget().discard(); hunter.setTarget(null); });
		c.runAtTick(215L, () -> {
			exhausted[0] = hunter.getTraversalGoal().getSearchCandidateProbeCount();
				c.assertTrue(exhausted[0] > 0 && exhausted[0] <= 3,
						"the preempted warning generation must remain bounded to at most three candidate probes");
				previousWarningRevision[0] = hunter.getVillageWarningInvestigationRevision();
				previousEvidenceRevision[0] = hunter.getTraversalEvidenceRevision();
				assign(c, hunter, new BlockPos(5,2,3)); restart(hunter);
				c.assertTrue(hunter.getVillageWarningInvestigationRevision() != previousWarningRevision[0],
						"same-position reassignment must create a new warning generation");
				c.assertTrue(hunter.getTraversalEvidenceRevision() != previousEvidenceRevision[0],
						"the new warning generation must invalidate the old guidance search generation");
			});
			c.runAtTick(240L, () -> {
				int probes = hunter.getTraversalGoal().getSearchCandidateProbeCount();
				c.assertTrue(probes > exhausted[0] && probes <= exhausted[0] + 3,
						"a newly acquired same-position warning must receive a fresh but still bounded search generation");
				c.assertEquals(hunter.getTraversalGoal().rawObjective().kind(), TraversalObjective.Kind.INVESTIGATION,
						"the fresh warning generation remains the active raw evidence while bounded search may be selected");
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_gps", tickLimit = 60)
	public void unseenAssignedPlayerCannotManufactureSearchCoordinates(TestContext c) {
		arena(c); wall(c);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		BlockPos evidence = c.getAbsolutePos(new BlockPos(5,2,3));
		hunter.setHuntingPartyInvestigationTarget(evidence, 200L);
		var client = net.minecraft.server.network.ConnectedClientData.createDefault(
				new com.mojang.authlib.GameProfile(UUID.randomUUID(), "phase5-observation"), false);
		var player = new net.minecraft.server.network.ServerPlayerEntity(c.getWorld().getServer(), c.getWorld(), client.gameProfile(), client.syncedOptions());
		var connection = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
		var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
		c.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
		var hidden = net.minecraft.util.math.Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(6,2,5)));
		player.refreshPositionAndAngles(hidden.x, hidden.y, hidden.z, 0, 0);
		try {
			c.assertTrue(hunter.isValidLiveTarget(player) && !hunter.getVisibilityCache().canSee(player), "assigned survival player must actually be hidden, not rejected as creative");
			hunter.assignHuntingPartyPlayerTarget(player);
			c.assertTrue(hunter.getTarget() == null && hunter.getLastKnownTargetPos() == null, "assignment conveys intent, not observed coordinates");
		} catch (Throwable failure) {
			c.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			hunter.discard();
			throw failure;
		}
		hunter.setAiDisabled(false);
		c.runAtTick(30L, () -> {
			try {
				c.assertTrue(hunter.getTarget() == null && hunter.getLastKnownTargetPos() == null, "production assigned-player ticks cannot refresh unseen memory");
				c.assertEquals(hunter.getHuntingPartyInvestigationTarget(), evidence, "evidence location remains fixed");
				c.assertTrue(!hunter.hasMarkedHuntingPartyInvestigationReached(), "inspection cannot mark the blocked hunt destination reached");
			} finally {
				hunter.discard();
				c.getWorld().getServer().getPlayerManager().remove(player);
				channel.finishAndReleaseAll();
			}
			c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_route_expiry", tickLimit = 90)
	public void expiredLeaderSnapshotCannotBeRenewedByConsumption(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		follower.getNavigation().setRangeMultiplier(0.0F);
		c.runAtTick(61L, () -> {
			follower.getTraversalGoal().tick();
			c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "unrefreshed route expires after sixty ticks");
			c.assertTrue(follower.getNavigation().isIdle(), "expired guidance cannot install movement");
			leader.discard(); follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_unloaded")
	public void changedDimensionAndUnloadedEvidenceCancelGuidance(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick(); follower.getTraversalGoal().tick();
		BlockPos unloaded = new BlockPos(1000000, 64, 0);
		c.assertTrue(!c.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "unloaded fixture");
		// Leader-support parity is a separate valid provider. Remove the leader's
		// loaded warning evidence so this half isolates the follower's unloaded
		// destination rather than immediately falling back to another objective.
		leader.clearVillageWarningInvestigation();
		follower.setVillageWarningInvestigationTarget(unloaded, 200L); restart(follower);
		c.assertTrue(follower.getTraversalGoal().getObjective() == null && follower.getNavigation().isIdle(), "unloaded evidence cancels owned navigation");
		c.assertTrue(!c.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "candidate rejection cannot load chunks");
		assign(c, leader, new BlockPos(6,2,3)); restart(leader);
		assign(c, follower, new BlockPos(6,2,3));
		TraversalObjective overworldRaw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(overworldRaw != null && overworldRaw.dimension().equals(c.getWorld().getRegistryKey()),
				"same-dimension control objective must be valid");
		Path sameDimension = follower.getTraversalGoal().guidance().reuse(overworldRaw);
		c.assertTrue(sameDimension != null, "fixture must contain a reusable same-dimension leader snapshot");
		int reusedAfterControl = follower.getTraversalGoal().getReusedRouteCount();
		var nether = c.getWorld().getServer().getWorld(net.minecraft.world.World.NETHER);
		TraversalObjective netherRaw = new TraversalObjective(overworldRaw.kind(), overworldRaw.token(),
				nether.getRegistryKey(), overworldRaw.position(), overworldRaw.target(), overworldRaw.speed(),
				overworldRaw.arrivalDistanceSquared(), overworldRaw.destructiveEntryAllowed());
		c.assertTrue(follower.getTraversalGoal().guidance().reuse(netherRaw) == null,
				"otherwise-identical foreign-dimension objective must be rejected by production guidance reuse");
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), reusedAfterControl,
				"foreign-dimension rejection cannot count as reused guidance");
		try {
			setWorldForTesting(follower, nether);
			c.assertTrue(follower.getTraversalGoal().guidance().reuse(netherRaw) == null,
					"same group UUID cannot share an Overworld snapshot after the follower changes dimensions");
			c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), reusedAfterControl,
					"cross-world rejection cannot count as reused guidance");
		} finally {
			if (follower.getWorld() != c.getWorld()) { setWorldForTesting(follower, c.getWorld()); }
			leader.discard(); follower.discard();
		}
		c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_crew_movement", tickLimit = 100)
	public void namedMembersActuallyCompleteDistinctInspections(TestContext c) {
		arena(c); wall(c);
			Crossed leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3,2,2));
			Crossed follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3,2,5));
		group(leader, follower);
		assign(c, leader, new BlockPos(5,2,3)); assign(c, follower, new BlockPos(5,2,3));
		leader.setAiDisabled(false); follower.setAiDisabled(false);
		boolean[] distinct = {false};
		c.runAtEveryTick(() -> {
			var a = leader.getTraversalGoal().getObjective(); var b = follower.getTraversalGoal().getObjective();
			if (a != null && b != null && a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH && b.kind() == a.kind()) {
				c.assertTrue(!a.position().equals(b.position()), "active members cannot hold the same sector"); distinct[0] = true;
			}
		});
		c.runAtTick(85L, () -> {
			c.assertTrue(distinct[0] && leader.getTraversalGoal().getCompletedInspectionCount() > 0
					&& follower.getTraversalGoal().getCompletedInspectionCount() > 0, "real selectors must carry both members to assigned stands");
			leader.discard(); follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_entrance")
	public void accessibleOpeningWinsBeforeSearchOrTerrain(TestContext c) {
		arena(c); wall(c);
		c.setBlockState(new BlockPos(4,2,5), Blocks.AIR); c.setBlockState(new BlockPos(4,3,5), Blocks.AIR);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		Map<BlockPos, BlockState> terrain = snapshot(c);
		hunter.getTraversalGoal().tick();
		Path path = hunter.getNavigation().getCurrentPath();
		c.assertTrue(path != null && path.reachesTarget(), "accessible opening must produce a complete natural detour");
		boolean opening = false;
		for (int i = 0; i < path.getLength(); i++) { opening |= path.getNode(i).getBlockPos().equals(c.getAbsolutePos(new BlockPos(4,2,5))); }
		c.assertTrue(opening && hunter.getTraversalGoal().getSearchCandidateProbeCount() == 0, "natural entrance outranks candidate inspection");
		terrain.forEach((pos, state) -> c.assertEquals(c.getBlockState(pos), state, "natural detour edits nothing"));
		hunter.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_stale_rejoin")
	public void staleOperationLeaderCannotOutrankLiveHunt(TestContext c) {
		largeFlatArena(c);
		Crossed leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(30,9,4));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(4,9,4));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		follower.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(20,9,4)), 300L);
		c.assertTrue(follower.squaredDistanceTo(leader) > 576.0D, "fixture must place stale leader beyond rejoin threshold");
		leader.finishHuntingAssignment();
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.HUNT,
				"former live entity cannot become GROUP_REJOIN after losing the follower's operation identity");
		follower.getTraversalGoal().tick();
		c.assertTrue(follower.getTraversalGoal().getObjective() == null
				|| follower.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.GROUP_REJOIN,
				"stale leader cannot authorize rejoin navigation or terrain work");
		c.assertTrue(follower.getTraversalGoal().getConstructionStarts() == 0 && follower.getTraversalGoal().getBreachStarts() == 0,
				"stale rejoin cannot start mutation");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_hold")
	public void v2HunterHoldsValidRangedFiringPosition(TestContext c) {
		largeFlatArena(c);
		Crossed hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(6,9,4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(16,9,4));
		target.setAiDisabled(true);
		hunter.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		hunter.setRangedShotsRemaining(8);
		hunter.setTarget(target);
		c.assertTrue(hunter.shouldUseRangedAttack(target), "fixture must begin inside a clear valid ranged firing window");
		hunter.getTraversalGoal().tick();
		c.assertTrue(hunter.getNavigation().isIdle(), "V2 ranged Hunter must not keep closing toward melee while it can fire");
		c.assertTrue(hunter.getTraversalGoal().getConstructionStarts() == 0 && hunter.getTraversalGoal().getBreachStarts() == 0,
				"ranged hold does not escalate to terrain mutation");
		hunter.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_backoff")
	public void v2NamedRangedRoleBacksOffWhileTraversalKeepsMoveOwnership(TestContext c) {
		largeFlatArena(c);
		Crossed ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10,9,4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14,9,4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		double before = ranged.squaredDistanceTo(target);
		c.assertTrue(ranged.isDedicatedRangedRole() && ranged.canUseRangedAttack(), "fixture must exercise dedicated Named ranged behavior");
		ranged.getTraversalGoal().tick();
		Path retreat = ranged.getNavigation().getCurrentPath();
		c.assertTrue(retreat != null && retreat.getEnd() != null && retreat.reachesTarget(),
				"V2 traversal must own a bounded real retreat route when dedicated ranged is too close");
		c.assertTrue(retreat.getEnd().getBlockPos().getSquaredDistance(target.getBlockPos()) > before,
				"dedicated ranged retreat endpoint must increase spacing from the target");
		c.assertTrue(GameTestEntityAccess.configuredGoals(ranged).stream().anyMatch(CrossedTraversalGoal.class::isInstance),
				"ranged backoff remains inside the V2 traversal MOVE authority");
		ranged.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_generic_chaotic_rejoin")
	public void chaoticGenericFollowerKeepsLegacyRejoinThresholdAndSpeed(TestContext c) {
		largeFlatArena(c);
		// Keep the fixture in one loaded chunk while putting the follower just beyond
		// LEGACY's CHAOTIC hard-return threshold (400 follow sq * 4 = 1600 sq).
		Crossed leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(25, 50, 4));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(4, 9, 4));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		follower.setPersistedCohesionValue(30);
		c.assertTrue(follower.getCohesionState().name().equals("CHAOTIC"), "fixture must exercise CHAOTIC generic support");
		c.assertTrue(follower.squaredDistanceTo(leader) > 1600.0D && follower.squaredDistanceTo(leader) < 2304.0D,
				"fixture must sit just beyond LEGACY's CHAOTIC 1600-square hard-return boundary");
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.GROUP_REJOIN,
				"CHAOTIC generic follower must rejoin beyond LEGACY's 1600-square hard-return threshold");
		c.assertEquals(raw.arrivalDistanceSquared(), 1600.0D,
				"CHAOTIC generic hard return must release at LEGACY's 1600-square boundary");
		c.assertEquals(raw.speed(), follower.getEffectiveHuntingPartyInvestigateSpeed(),
				"generic rejoin speed must not inherit Named cohesion multipliers");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_generic_target_preservation")
	public void genericLeaderFocusNeverOverwritesExistingNonPlayerTarget(TestContext c) {
		arena(c);
		Crossed leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		Crossed follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 3));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		var leaderTarget = c.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 2));
		var followerTarget = c.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 4));
		leaderTarget.setAiDisabled(true); followerTarget.setAiDisabled(true);
		leader.setTarget(leaderTarget); follower.setTarget(followerTarget);
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(follower.getTarget() == followerTarget && raw != null && raw.target() == followerTarget,
				"generic hunt support cannot replace an already-valid non-player target with leader focus");
		leaderTarget.discard(); followerTarget.discard(); leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_chaotic_gate")
	public void chaoticNamedRangedRoleDoesNotOwnRetreatMovement(TestContext c) {
		largeFlatArena(c);
		Crossed ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14, 9, 4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.setPersistedCohesionValue(30);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		double before = ranged.squaredDistanceTo(target);
		ranged.getTraversalGoal().tick();
		Path path = ranged.getNavigation().getCurrentPath();
		c.assertTrue(path == null || path.getEnd() == null
				|| path.getEnd().getBlockPos().getSquaredDistance(target.getBlockPos()) <= before,
				"CHAOTIC dedicated ranged role must not run the organized retreat branch");
		ranged.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_failure_release", tickLimit = 180)
	public void failedNamedRangedRepositionsEventuallyReleaseTraversalToPursuit(TestContext c) {
		largeFlatArena(c);
		Crossed ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14, 9, 4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		for (int y = 9; y <= 11; y++) { c.setBlockState(new BlockPos(12, y, 4), Blocks.BEDROCK); }
		ranged.getNavigation().setRangeMultiplier(0.0F);
		CrossedTraversalGoal traversal = ranged.getTraversalGoal();
		c.runAtEveryTick(() -> {
			traversal.tick();
			if (traversal.getFreshProbeCount() > 0L) {
				ranged.discard(); target.discard(); c.complete();
			} else if (c.getTick() == 150L) {
				ranged.discard(); target.discard();
				c.throwGameTestException("failed dedicated-ranged retreats kept swallowing pursuit instead of entering bounded cooldown");
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_v2_selection_rules")
	public void v2PlannerFallbackBackoffOpeningAndProbeRetryRulesStayBounded(TestContext c) {
		BlockPos source = c.getAbsolutePos(new BlockPos(2, 2, 2));
		TerrainAction bridge = new TerrainAction(ActionType.PLACE_BRIDGE, source.east(), source, source.east(), BreakTier.NONE);
		TerrainAction breach = new TerrainAction(ActionType.BREAK, source.east(2), source.east(), source.east(), BreakTier.WEAK);
		TerrainPlan mixed = new TerrainPlan(source, source.east(3), source.east(2), List.of(bridge, breach), 2.0D, 3, 1, 1, true);
		TerrainPlan breachFirst = new TerrainPlan(source, source.east(3), source.east(2), List.of(breach), 1.0D, 2, 0, 1, true);
		c.assertTrue(!CrossedTraversalGoal.shouldUseBreakingAlternative(mixed),
				"breaking-enabled continuation cannot authorize an upstream construction mutation");
		c.assertTrue(CrossedTraversalGoal.shouldUseBreakingAlternative(breachFirst),
				"breaking fallback remains available when BREAK is the first mutation");

		TraversalObjective hunt = new TraversalObjective(TraversalObjective.Kind.HUNT, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, false);
		TraversalObjective rejoin = new TraversalObjective(TraversalObjective.Kind.GROUP_REJOIN, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, false);
		TraversalObjective pursuit = new TraversalObjective(TraversalObjective.Kind.PURSUIT, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, true);
		c.assertTrue(CrossedTraversalGoal.allowsOpeningContinuation(hunt)
				&& CrossedTraversalGoal.allowsOpeningContinuation(rejoin)
				&& !CrossedTraversalGoal.allowsOpeningContinuation(pursuit),
				"construction-only HUNT/GROUP_REJOIN may prove continuation through OPEN without authorizing BREAK");
		BlockPos door = source.east(2);
		c.getWorld().setBlockState(door, Blocks.OAK_DOOR.getDefaultState());
		TerrainAction openDoor = new TerrainAction(ActionType.OPEN, door, source.east(), source.east(), BreakTier.NONE);
		TerrainPlan bridgeThenDoor = new TerrainPlan(source, source.east(3), source.east(2),
				List.of(bridge, openDoor), 2.0D, 3, 1, 0, true);
		c.assertTrue(CrossedTraversalGoal.hasSupportedConstructionContinuation(bridgeThenDoor, c.getWorld()),
				"ordinary DoorBlock OPEN remains a valid continuation handled independently by the door goal");
		Crossed doorOwnerProbe = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		CrossedOpeningService exactOpening = new CrossedOpeningService(doorOwnerProbe);
		c.assertTrue(!exactOpening.start(hunt, openDoor, () -> true),
				"ordinary DoorBlock OPEN must stay owned by CrossedOpenDoorGoal, not the exact opening service");
		doorOwnerProbe.discard();

		c.getWorld().setBlockState(door, Blocks.OAK_FENCE_GATE.getDefaultState());
		TerrainAction openGate = new TerrainAction(ActionType.OPEN, door, source.east(), source.east(), BreakTier.NONE);
		TerrainPlan bridgeThenGate = new TerrainPlan(source, source.east(3), source.east(2),
				List.of(bridge, openGate), 2.0D, 3, 1, 0, true);
		c.assertTrue(CrossedOpeningService.isOpening(openGate.type())
				&& CrossedTraversalGoal.hasSupportedConstructionContinuation(bridgeThenGate, c.getWorld()),
				"non-Door OPEN is valid bounded exact opening continuation");

		c.getWorld().setBlockState(door, Blocks.OAK_TRAPDOOR.getDefaultState());
		TerrainAction openAndDrop = new TerrainAction(
				ActionType.OPEN_AND_DROP, door, door.up(), door.down(), BreakTier.NONE);
		TerrainPlan trapdoorDrop = new TerrainPlan(source, source.east(3), door.down(),
				List.of(openAndDrop), 1.0D, 1, 0, 0, true);
		c.assertTrue(CrossedOpeningService.isOpening(openAndDrop.type())
				&& CrossedTraversalGoal.hasSupportedConstructionContinuation(trapdoorDrop, c.getWorld()),
				"OPEN_AND_DROP remains a supported bounded exact trapdoor action");

		int cooldown = 10;
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(1, cooldown), 10, "first no-plan uses normal cooldown");
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(2, cooldown), 20, "repeated no-plan backs off exponentially");
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(4, cooldown), 80, "bounded no-plan backoff keeps growing before hard failure");

		TraversalProbeBudget budget = new TraversalProbeBudget(1);
		c.assertTrue(budget.acquire(1, 0L, 1), "fixture consumes tick-zero probe capacity");
		long retryAt = CrossedTraversalGoal.probeRetryAt(0L, 2);
		c.assertTrue(!budget.acquire(2, 0L, 1, false, retryAt), "denied caller enters FIFO wait state");
		c.assertTrue(budget.acquire(2, retryAt, 1, false, CrossedTraversalGoal.probeRetryAt(retryAt, 2)),
				"caller retry stagger must land on the same reservation tick advertised to the repaired budget");
		c.complete();
	}

	private static void restart(Crossed mob) { mob.getTraversalGoal().stop(); mob.getTraversalGoal().start(); mob.getTraversalGoal().tick(); }
	private static void setWorldForTesting(Crossed mob, net.minecraft.world.World world) {
		try {
			var method = net.minecraft.entity.Entity.class.getDeclaredMethod("setWorld", net.minecraft.world.World.class);
			method.setAccessible(true);
			method.invoke(mob, world);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
	private static void group(Crossed leader, Crossed follower) {
		UUID group = leader.getCrewId() == null ? UUID.randomUUID() : leader.getCrewId();
		leader.makeCrewLeader(group); follower.assignCrewRole(group, leader.getUuid(), CrewRole.NORMAL);
	}
	private static void assign(TestContext c, Crossed mob, BlockPos pos) {
		mob.setVillageWarningInvestigationTarget(c.getAbsolutePos(pos), 300L);
	}
	private static Crossed actor(TestContext c, EntityType<? extends Crossed> type, BlockPos pos) {
		Crossed mob = c.spawnEntity(type, pos);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.setPersistent(); mob.setAiDisabled(true); mob.setOnGround(true); mob.getTraversalGoal().start();
		return mob;
	}
	private static void wall(TestContext c) {
		for (int z = 1; z <= 6; z++) { for (int y = 2; y <= 6; y++) { c.setBlockState(new BlockPos(4,y,z), Blocks.BEDROCK); } }
	}
	private static void arena(TestContext c) {
		for (BlockPos pos : BlockPos.iterate(0,1,0,7,7,7)) {
			c.setBlockState(pos, pos.getY() == 1 || pos.getY() == 7 || pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7 ? Blocks.BEDROCK : Blocks.AIR);
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0,2,0),new BlockPos(7,2,0),new BlockPos(0,2,7),new BlockPos(7,2,7)}) {
			ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos)); c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
	private static void largeFlatArena(TestContext c) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				c.setBlockState(new BlockPos(x, 8, z), Blocks.BEDROCK);
				for (int y = 9; y < 15; y++) { c.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
			}
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0,9,0), new BlockPos(31,9,0), new BlockPos(0,9,15), new BlockPos(31,9,15)}) {
			ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos)); c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
	private static Map<BlockPos, BlockState> snapshot(TestContext c) {
		Map<BlockPos, BlockState> result = new HashMap<>();
		BlockPos.iterate(0,1,0,7,7,7).forEach(pos -> result.put(pos.toImmutable(), c.getBlockState(pos)));
		return result;
	}
}
