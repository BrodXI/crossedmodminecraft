package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

/** Exercises naturally acquired pursuit across a tall ledge and tier-specific fall safety. */
public final class CrossedTierDropGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_tier_drop_test", Comparator.comparingLong(ChunkPos::toLong), 400);
	private static final BlockPos SOURCE = new BlockPos(4, 12, 7);
	private static final BlockPos INITIAL_TARGET = new BlockPos(3, 12, 7);
	private static final BlockPos LANDING = new BlockPos(5, 4, 7);
	private static final BlockPos TARGET = new BlockPos(9, 4, 7);

	@GameTest(templateName = LARGE_EMPTY, batchId = "tier_reckless_scattered_drop", tickLimit = 300)
	public void scatteredNaturallyChasesAcrossEightBlockFall(TestContext context) {
		assertNaturalRecklessPursuit(context, ModEntities.SCATTERED_CROSSED);
	}

	@GameTest(templateName = LARGE_EMPTY, batchId = "tier_reckless_pack_drop", tickLimit = 300)
	public void packNaturallyChasesAcrossEightBlockFall(TestContext context) {
		assertNaturalRecklessPursuit(context, ModEntities.PACK_CROSSED);
	}

	@GameTest(templateName = LARGE_EMPTY, batchId = "tier_named_safe_drop", tickLimit = 180)
	public void namedCrewRefusesTheSameDamagingFall(TestContext context) {
		Map<BlockPos, BlockState> initial = prepareArena(context);
		VillagerEntity target = villager(context);
		AbstractCrossedEntity named = actor(context, ModEntities.NAMED_CREW_CROSSED);
		named.refreshBuildBlockBudget();
		context.assertTrue(named.getSafeFallDistance() < 8, "Named Crew retains cautious vanilla fall-distance admission");
		Path path = CrossedNaturalPathProbe.findFreshPathTo(named, context.getAbsolutePos(LANDING), 0);
		context.assertTrue(path == null || !path.reachesTarget()
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(named, path, named.getMaximumPlannedDrop()),
				"Named Crew cannot certify a complete damaging fall through vanilla");
		Path targetPath = CrossedNaturalPathProbe.findFreshPathTo(named, context.getAbsolutePos(TARGET), 0);
		context.assertTrue(targetPath == null || !targetPath.reachesTarget()
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(named, targetPath, named.getMaximumPlannedDrop()),
				"the actual pursuit target must have no complete safe natural route before construction");
		int initialBudget = named.getBuildBlocksAvailable();
		context.assertTrue(initialBudget > 0, "Named Crew must have construction capacity in this fixture");
		boolean[] moved = {false};
		boolean[] supportPlaced = {false};
		boolean[] budgetDebited = {false};
		BlockPos initialSupport = supportingFloor(named);
		context.assertTrue(initialSupport != null, "Named Crew must start grounded on real upper-platform support");
		double[] lastGroundedY = {named.getY()};
		Vec3d[] lastGroundedPosition = {named.getPos()};
		BlockPos[] lastGroundedSupport = {initialSupport};
		int[] unsupportedGroundedObservations = {0};
		String[] motionTrace = new String[5];
		int[] motionTraceIndex = {0};
		String[] lastSupportLoss = {"none"};
		String[] lastServiceExit = {"none"};
		String[] lastActiveAction = {"none"};
		boolean[] wasConstructing = {false};
		boolean[] wasSupported = {true};
		context.runAtEveryTick(() -> {
			context.assertTrue(named.isAlive(), "Named Crew must remain alive");
			moveTargetAfterNaturalAcquisition(context, named, target, moved);
			if (moved[0]) {
				context.assertTrue(named.getTarget() == target && named.isValidLiveTarget(target),
						"Named Crew must retain the same live target after it moves down the ledge: "
								+ dropDiagnostic(context, named, target));
				context.assertTrue(named.getSafeFallDistance() <= named.getMaximumPlannedDrop(),
						"Named Crew must cap vanilla fall admission during pursuit to its cautious planned drop");
			}
			budgetDebited[0] |= named.getBuildBlocksAvailable() < initialBudget;
			if (budgetDebited[0]) {
				supportPlaced[0] |= hasPlacedSupport(context, initial);
			}
			BlockPos floorNow = supportingFloor(named);
			String phase = named.getTerrainDebugSummary();
			boolean constructing = named.getTraversalGoal().isConstructionActive();
			String exact = constructionSnapshot(context, named);
			if (constructing) { lastActiveAction[0] = exact; }
			if (wasSupported[0] && floorNow == null) {
				lastSupportLoss[0] = "t" + context.getTick() + " p=" + shortMotion(context, named)
						+ " phase=" + shortPhase(phase) + " nav=" + named.getNavigation().isIdle();
				CrossedNomad.LOGGER.info("[NamedFallTrace] support-lost tick={} position={} velocity={} previousSupport={} action={} traversal={}",
						context.getTick(), context.getRelative(named.getPos()), named.getVelocity(),
						context.getRelative(Vec3d.ofBottomCenter(lastGroundedSupport[0])), exact, phase);
			}
			if (wasConstructing[0] && !constructing) {
				lastServiceExit[0] = "t" + context.getTick() + " p=" + shortMotion(context, named)
						+ " phase=" + shortPhase(phase);
				CrossedNomad.LOGGER.info("[NamedFallTrace] service-exit tick={} position={} velocity={} priorAction={} after={} traversal={}",
						context.getTick(), context.getRelative(named.getPos()), named.getVelocity(),
						lastActiveAction[0], exact, phase);
			}
			wasSupported[0] = floorNow != null;
			wasConstructing[0] = constructing;
			motionTrace[motionTraceIndex[0]++ % motionTrace.length] = "t" + context.getTick()
					+ " " + shortMotion(context, named) + " s=" + (floorNow == null ? "-" : floorNow.getZ())
					+ " " + shortPhase(phase) + " n=" + named.getNavigation().isIdle();
			if (lastGroundedY[0] - named.getY() > named.getMaximumPlannedDrop() + 0.25D) {
				CrossedNomad.LOGGER.error("[NamedFallTrace] unsafe-fall tick={} position={} velocity={} support={} activeAction={} exact={} history={}",
						context.getTick(), context.getRelative(named.getPos()), named.getVelocity(),
						context.getRelative(Vec3d.ofBottomCenter(lastGroundedSupport[0])),
						lastActiveAction[0], exact, recentMotion(motionTrace, motionTraceIndex[0]));
				context.throwGameTestException("Named unsafe fall from supported takeoff: "
						+ namedFallDiagnostic(context, named, target, lastGroundedY[0],
									lastGroundedPosition[0], lastGroundedSupport[0], initialBudget,
									budgetDebited[0], supportPlaced[0], moved[0], unsupportedGroundedObservations[0])
						+ " loss=" + lastSupportLoss[0] + " exit=" + lastServiceExit[0]
						+ " recent=" + recentMotion(motionTrace, motionTraceIndex[0]));
			}
			if (named.isOnGround()) {
				// The center block can be air at a ledge while the body still overlaps a
				// support next door. Conversely, a stale onGround flag is not a takeoff
				// certificate. Advance the fall anchor only on an actual collision footprint.
				BlockPos support = floorNow;
				if (support != null) {
					lastGroundedY[0] = named.getY();
					lastGroundedPosition[0] = named.getPos();
					lastGroundedSupport[0] = support;
				} else {
					unsupportedGroundedObservations[0]++;
				}
			}
			if (named.getY() < context.getAbsolutePos(SOURCE).getY() - 3.0D) {
				context.assertTrue(moved[0], "Named Crew must naturally acquire its target and observe relocation before descending");
				context.assertTrue(supportPlaced[0] && budgetDebited[0],
							"descending beyond the safe drop requires observed cobblestone support and a debited build budget");
			}
			if (context.getTick() < 115) { return; }
			context.assertTrue(moved[0], "natural target acquisition must trigger lower-floor pursuit: "
					+ dropDiagnostic(context, named, target));
			if (budgetDebited[0]) {
				context.assertTrue(supportPlaced[0], "a spent construction budget must correspond to actual placed support");
			} else {
				assertUnmodified(context, initial);
			}
			named.discard(); target.discard(); context.complete();
		});
	}

	private static void assertNaturalRecklessPursuit(TestContext context,
			EntityType<? extends AbstractCrossedEntity> type) {
		Map<BlockPos, BlockState> initial = prepareArena(context);
		VillagerEntity target = villager(context);
		AbstractCrossedEntity mob = actor(context, type);
		context.assertTrue(mob.getSafeFallDistance() >= 8,
				"reckless tier must admit the eight-block fall in vanilla's node maker");
		Path path = CrossedNaturalPathProbe.findFreshPathTo(mob, context.getAbsolutePos(LANDING), 0);
		context.assertTrue(path != null && path.reachesTarget()
				&& CrossedNavigationHelper.isEntireTerrainSafePath(mob, path, mob.getMaximumPlannedDrop()),
				"a complete vanilla route must exist across the eight-block fall");
		boolean[] moved = {false};
		boolean[] descended = {false};
		context.runAtEveryTick(() -> {
			context.assertTrue(mob.isAlive(), "reckless fall must remain physically survivable");
			if (!moved[0]) {
				context.assertTrue(mob.getY() >= context.getAbsolutePos(SOURCE).getY() - 1.0D,
						"reckless tier must not descend before naturally acquiring the staged target");
			}
			moveTargetAfterNaturalAcquisition(context, mob, target, moved);
			if (moved[0]) {
				context.assertTrue(mob.getTarget() == target && mob.isValidLiveTarget(target),
						"reckless tier must retain the same live target after relocation: "
								+ dropDiagnostic(context, mob, target));
			}
			descended[0] |= mob.getY() < context.getAbsolutePos(SOURCE).getY() - 1.0D;
			if (context.getTick() == 120L) {
				context.assertTrue(moved[0], "staged villager was not naturally acquired and relocated by tick 120: "
							+ dropDiagnostic(context, mob, target));
			}
			if (!mob.isOnGround() || mob.getY() > context.getAbsolutePos(LANDING).getY() + 0.5D) {
				if (context.getTick() == 280L) {
					context.throwGameTestException("natural eight-block descent stalled after target relocation="
							+ moved[0] + ": " + dropDiagnostic(context, mob, target));
				}
				return;
			}
			context.assertTrue(moved[0], "tier must naturally select the visible villager and observe its relocation before descent");
			context.assertTrue(descended[0], "mob must descend in real physics, not spawn on the landing");
			context.assertTrue(mob.getX() >= context.getAbsolutePos(LANDING).getX() - 1.0D,
				"mob must reach the lower route through the adjacent shaft");
			assertUnmodified(context, initial);
			mob.discard(); target.discard(); context.complete();
		});
	}

	private static Map<BlockPos, BlockState> prepareArena(TestContext context) {
		for (int x = 2; x <= 11; x++) {
			for (int z = 5; z <= 9; z++) {
				for (int y = 2; y <= 14; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		// The only useful lower floor is exactly eight blocks beneath the upper stand.
		for (int x = 5; x <= 10; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 3, z), Blocks.BEDROCK);
			}
		}
		for (int x = 2; x <= 4; x++) {
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 11, z), Blocks.BEDROCK);
			}
		}
		for (int x : new int[]{2, 11}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 4, 7)));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
		Map<BlockPos, BlockState> initial = new HashMap<>();
		for (int x = 2; x <= 11; x++) {
			for (int y = 2; y <= 14; y++) {
				for (int z = 5; z <= 9; z++) {
					BlockPos pos = new BlockPos(x, y, z);
					initial.put(pos, context.getBlockState(pos));
				}
			}
		}
		return initial;
	}

	private static VillagerEntity villager(TestContext context) {
		// The lower target is eight blocks below the mob and outside the production
		// six-block vertical acquisition window. First prove natural acquisition on
		// the supported upper floor, then relocate this same entity to the landing.
		VillagerEntity target = context.spawnEntity(EntityType.VILLAGER, INITIAL_TARGET);
		target.setAiDisabled(true);
		target.setInvulnerable(true);
		target.setPersistent();
		return target;
	}

	private static void moveTargetAfterNaturalAcquisition(TestContext context,
			AbstractCrossedEntity mob, VillagerEntity target, boolean[] moved) {
		if (moved[0] || mob.getTarget() != target) {
			return;
		}
		// Relocate only on a real selector result, not setTarget or plan injection.
		target.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(TARGET)), 0.0F, 0.0F);
		moved[0] = true;
		context.assertTrue(target.isAlive() && mob.isValidLiveTarget(target)
				&& target.getBlockPos().equals(context.getAbsolutePos(TARGET)),
				"the acquired live villager must arrive at the supported lower objective");
	}

	private static AbstractCrossedEntity actor(TestContext context,
			EntityType<? extends AbstractCrossedEntity> type) {
		AbstractCrossedEntity mob = context.spawnEntity(type, SOURCE);
		GameTestEntityAccess.restoreDefaultGoals(mob);
		mob.setPersistent();
		mob.setOnGround(true);
		return mob;
	}

	private static void assertUnmodified(TestContext context, Map<BlockPos, BlockState> initial) {
		initial.forEach((pos, state) -> context.assertEquals(context.getBlockState(pos), state,
				"natural tier traversal must not modify terrain at " + pos));
	}

	private static boolean hasPlacedSupport(TestContext context, Map<BlockPos, BlockState> initial) {
		return initial.entrySet().stream().anyMatch(entry -> !entry.getValue().isOf(Blocks.COBBLESTONE)
					&& context.getBlockState(entry.getKey()).isOf(Blocks.COBBLESTONE));
	}

	private static String shortMotion(TestContext context, AbstractCrossedEntity mob) {
		Vec3d position = context.getRelative(mob.getPos());
		return String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f/vz%.2f",
				position.x, position.y, position.z, mob.getVelocity().z);
	}

	/** Test-only reflection: observe the exact service without changing its public production API. */
	private static String constructionSnapshot(TestContext context, AbstractCrossedEntity mob) {
		Object service = privateField(mob.getTraversalGoal(), "construction");
		Object executor = privateField(service, "executor");
		Object plan = privateField(executor, "plan");
		String actionDescription = "none";
		if (plan != null) {
			List<?> actions = (List<?>) recordValue(plan, "actions");
			if (!actions.isEmpty()) {
				Object action = actions.get(0);
				actionDescription = recordValue(action, "type") + " block="
						+ relativeBlock(context, (BlockPos) recordValue(action, "blockPos"))
						+ " base=" + relativeBlock(context, (BlockPos) recordValue(action, "sourcePos"))
						+ " stand=" + relativeBlock(context, (BlockPos) recordValue(action, "standPos"));
			}
		}
		return actionDescription + " exactCompleted=" + privateField(executor, "exactCompleted")
				+ " invalidation=" + privateField(executor, "lastInvalidation")
				+ " invalidAt=" + privateField(executor, "lastInvalidationAt")
				+ " why=" + privateField(executor, "lastDecision")
				+ " pillar=" + privateField(executor, "pillarPhase");
	}

	private static String relativeBlock(TestContext context, BlockPos absolute) {
		return absolute.subtract(context.getAbsolutePos(BlockPos.ORIGIN)).toShortString();
	}

	private static Object privateField(Object owner, String fieldName) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.get(owner);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect exact construction field " + fieldName, exception);
		}
	}

	private static Object recordValue(Object record, String name) {
		try {
			Method method = record.getClass().getDeclaredMethod(name);
			method.setAccessible(true);
			return method.invoke(record);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect exact construction action " + name, exception);
		}
	}

	private static String shortPhase(String debug) {
		if (!debug.startsWith("terrain ")) { return "idle"; }
		int end = debug.indexOf(' ', 8);
		return end < 0 ? debug.substring(8) : debug.substring(8, end);
	}

	private static String recentMotion(String[] trace, int count) {
		StringBuilder result = new StringBuilder();
		for (int i = Math.max(0, count - trace.length); i < count; i++) {
			if (i > Math.max(0, count - trace.length)) { result.append(';'); }
			result.append(trace[i % trace.length]);
		}
		return result.toString();
	}

	/** Returns a floor actually underneath the entity's 0.6-wide collision footprint. */
	private static BlockPos supportingFloor(AbstractCrossedEntity mob) {
		var bounds = mob.getBoundingBox();
		int floorY = (int) Math.floor(mob.getY() - 0.01D);
		if (Math.abs(mob.getY() - (floorY + 1.0D)) > 0.10D) {
			return null;
		}
		for (int x = (int) Math.floor(bounds.minX + 0.001D); x <= (int) Math.floor(bounds.maxX - 0.001D); x++) {
			for (int z = (int) Math.floor(bounds.minZ + 0.001D); z <= (int) Math.floor(bounds.maxZ - 0.001D); z++) {
				BlockPos floor = new BlockPos(x, floorY, z);
				BlockState state = mob.getWorld().getBlockState(floor);
				if ((state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.COBBLESTONE))
						&& !state.getCollisionShape(mob.getWorld(), floor).isEmpty()) {
					return floor;
				}
			}
		}
		return null;
	}

	private static String namedFallDiagnostic(TestContext context, AbstractCrossedEntity named,
			VillagerEntity target, double lastGroundedY, Vec3d lastGroundedPosition,
			BlockPos lastGroundedSupport, int initialBudget, boolean budgetDebited,
			boolean supportPlaced, boolean moved, int unsupportedGroundedObservations) {
		Path live = named.getNavigation().getCurrentPath();
		Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, target, 1);
		return "tick=" + context.getTick()
				+ " takeoff=" + context.getRelative(lastGroundedPosition)
					+ " support=" + context.getRelative(Vec3d.ofBottomCenter(lastGroundedSupport))
				+ " current=" + context.getRelative(named.getPos())
				+ " drop=" + (lastGroundedY - named.getY())
				+ " onGround=" + named.isOnGround()
				+ " supportNow=" + supportingFloor(named)
				+ " vy=" + named.getVelocity().y
				+ " unsupportedGroundFlags=" + unsupportedGroundedObservations
				+ " moved=" + moved
				+ " budget=" + initialBudget + "->" + named.getBuildBlocksAvailable()
				+ " debited=" + budgetDebited + " placed=" + supportPlaced
				+ " targetHeld=" + (named.getTarget() == target)
				+ " targetValid=" + named.isValidLiveTarget(target)
				+ " live=" + describePath(live)
				+ " fresh=" + describePath(fresh)
				+ " idle=" + named.getNavigation().isIdle()
				+ " vanillaDrop=" + named.getSafeFallDistance()
				+ " plannedDrop=" + named.getMaximumPlannedDrop()
				+ " terrain=" + named.getTerrainDebugSummary();
	}

	private static String dropDiagnostic(TestContext context, AbstractCrossedEntity mob, VillagerEntity target) {
		Path live = mob.getNavigation().getCurrentPath();
		Path freshTarget = CrossedNaturalPathProbe.findFreshPathTo(mob, target, 1);
		return "pos=" + context.getRelative(mob.getPos())
				+ " y=" + mob.getY()
				+ " target=" + mob.getTarget()
				+ " targetPos=" + context.getRelative(target.getPos())
				+ " expectedTarget=" + (mob.getTarget() == target)
				+ " targetValid=" + mob.isValidLiveTarget(target)
				+ " canSeeTarget=" + mob.canSee(target)
				+ " livePath=" + describePath(live)
				+ " freshTargetPath=" + describePath(freshTarget)
				+ " freshTargetSafe=" + (freshTarget != null && CrossedNavigationHelper.isEntireTerrainSafePath(
						mob, freshTarget, mob.getMaximumPlannedDrop()))
				+ " freshTargetEndpointUsable=" + CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(
						mob, freshTarget, target)
				+ " navIdle=" + mob.getNavigation().isIdle()
				+ " safeFallDistance=" + mob.getSafeFallDistance()
				+ " maximumPlannedDrop=" + mob.getMaximumPlannedDrop()
				+ " terrain=" + mob.getTerrainDebugSummary();
	}

	private static String describePath(Path path) {
		return path == null ? "null"
				: "reaches=" + path.reachesTarget()
					+ ",finished=" + path.isFinished()
					+ ",node=" + path.getCurrentNodeIndex() + "/" + path.getLength()
					+ ",end=" + (path.getEnd() == null ? "null" : path.getEnd().getBlockPos());
	}
}
