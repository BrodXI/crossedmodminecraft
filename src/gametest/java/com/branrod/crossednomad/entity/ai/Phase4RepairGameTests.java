package com.branrod.crossednomad.entity.ai;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.pressure.HuntingPartyManager;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import static com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.*;

public final class Phase4RepairGameTests implements FabricGameTest {
	private static Map<Object, Object> retryBudgetMap;
	private static Object retryBudgetServer;
	private static Object retryBudgetPrevious;
	private static boolean retryBudgetOverrideInstalled;

	private static Object field(Object owner, String name) {
		try { Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(owner); }
		catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}
	private static void set(Object owner, String name, Object value) {
		try { Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); f.set(owner, value); }
		catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}
	private static void invoke(Object owner, String name, Class<?>[] parameterTypes, Object... arguments) {
		try {
			var method = owner.getClass().getDeclaredMethod(name, parameterTypes);
			method.setAccessible(true); method.invoke(owner, arguments);
		} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}
	private static HunterCrossedEntity actor(TestContext c) {
		for (BlockPos p : BlockPos.iterate(0, 0, 0, 7, 7, 7)) {
			c.setBlockState(p, p.getY() == 1 || p.getY() == 7 || p.getX() == 0 || p.getX() == 7
					|| p.getZ() == 0 || p.getZ() == 7 ? Blocks.BEDROCK : Blocks.AIR);
		}
		HunterCrossedEntity h = c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		GameTestEntityAccess.clearTargetGoals(h);
		h.setAiDisabled(true); h.setOnGround(true); h.refreshBuildBlockBudget(); return h;
	}
	private static TraversalObjective objective(TestContext c, TraversalObjective.Kind kind, UUID token, BlockPos p) {
		return new TraversalObjective(kind, token, c.getWorld().getRegistryKey(), c.getAbsolutePos(p), null, 1, 0, false);
	}
	private static TerrainAction bridge(BlockPos p) { return new TerrainAction(ActionType.PLACE_BRIDGE, p.down().east(), p, p.east(), BreakTier.NONE); }
	@SuppressWarnings("unchecked")
	private static Map<UUID, Long> activeParties() {
		try {
			Field f = HuntingPartyManager.class.getDeclaredField("ACTIVE_PARTIES"); f.setAccessible(true);
			return (Map<UUID, Long>) f.get(null);
		} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}

	@SuppressWarnings("unchecked")
	private static void installRetryBudgetOverride(TestContext context, TraversalProbeBudget budget) {
		restoreRetryBudgetOverride();
		try {
			Field field = CrossedTraversalGoal.class.getDeclaredField("PROBE_BUDGETS");
			field.setAccessible(true);
			retryBudgetMap = (Map<Object, Object>) field.get(null);
			retryBudgetServer = context.getWorld().getServer();
			retryBudgetPrevious = retryBudgetMap.put(retryBudgetServer, budget);
			retryBudgetOverrideInstalled = true;
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}

	private static void restoreRetryBudgetOverride() {
		if (!retryBudgetOverrideInstalled || retryBudgetMap == null || retryBudgetServer == null) {
			return;
		}
		if (retryBudgetPrevious == null) {
			retryBudgetMap.remove(retryBudgetServer);
		} else {
			retryBudgetMap.put(retryBudgetServer, retryBudgetPrevious);
		}
		retryBudgetMap = null;
		retryBudgetServer = null;
		retryBudgetPrevious = null;
		retryBudgetOverrideInstalled = false;
	}

	@AfterBatch(batchId = "repair_retry")
	public static void restoreRetryBudgetAfterBatch(ServerWorld world) {
		restoreRetryBudgetOverride();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_open", tickLimit = 60)
	public void closedGateCannotSpendUpstreamConstruction(TestContext c) {
		HunterCrossedEntity h = actor(c);
		for (int x = 1; x <= 6; x++) {
			c.setBlockState(new BlockPos(x, 2, 2), Blocks.BEDROCK); c.setBlockState(new BlockPos(x, 2, 4), Blocks.BEDROCK);
			c.setBlockState(new BlockPos(x, 3, 2), Blocks.BEDROCK); c.setBlockState(new BlockPos(x, 3, 4), Blocks.BEDROCK);
			c.setBlockState(new BlockPos(x, 4, 3), Blocks.BEDROCK);
		}
		BlockPos gate = new BlockPos(3, 2, 3);
		BlockPos speculativeSupport = new BlockPos(5, 1, 3);
		c.setBlockState(speculativeSupport, Blocks.AIR);
		c.setBlockState(speculativeSupport.down(), Blocks.LAVA);
		c.setBlockState(gate, Blocks.OAK_FENCE_GATE);
		TraversalObjective o = objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(6, 2, 3));
		CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o));
		int budget = h.getBuildBlocksAvailable();
		boolean[] sawOpening = {false};
		g.start();
		c.runAtEveryTick(() -> {
			g.tick();
			sawOpening[0] |= g.hasPendingOpening() || g.isOpeningActive();
			c.assertTrue(c.getBlockState(speculativeSupport).isAir(),
					"exact opening must outrank speculative support beyond the closed gate");
			c.assertEquals(h.getBuildBlocksAvailable(), budget,
					"opening a gate must not spend construction budget");
			c.assertEquals(g.getConstructionStarts(), 0,
					"opening must begin before any construction executor is started");
			if (c.getBlockState(gate).get(FenceGateBlock.OPEN)) {
				c.assertTrue(sawOpening[0] && g.getOpeningStarts() > 0,
						"the gate must be opened by the bounded exact opening service");
				c.assertTrue(!g.hasPendingConstruction(),
						"the gate opening must retire without queuing speculative support");
				g.stop(); h.discard(); c.complete();
			}
			if (c.getTick() >= 50) {
				c.throwGameTestException("exact gate opening never completed: " + g.getDebugSummary());
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_retry", tickLimit = 20)
	public void deniedProbeRetriesBeforeNormalCooldown(TestContext c) {
		HunterCrossedEntity h = actor(c);
		TraversalObjective o = objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(6, 2, 3));
		CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o));
		TraversalProbeBudget budget = new TraversalProbeBudget(32);
		installRetryBudgetOverride(c, budget);
		budget.acquire(-1, c.getWorld().getTime(), 32);
		g.start(); g.tick(); c.assertEquals(g.getFreshProbeCount(), 0L, "capacity denied actual production probe");
		long retry = 1L + Math.floorMod(h.getId(), 3);
		c.runAtTick(retry, () -> {
			try { g.tick(); c.assertEquals(g.getFreshProbeCount(), 1L, "denial retries on short schedule"); }
			finally {
					restoreRetryBudgetOverride();
					g.stop(); h.discard();
				}
			c.complete();
		});
	}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_rejoin", tickLimit = 30)
			public void movingLeaderCancelsUncommittedExactWorkAndResetsAdmission(TestContext c) {
		HunterCrossedEntity h = actor(c);
		for (int z=1; z<=6; z++) for (int y=2; y<=6; y++) c.setBlockState(new BlockPos(4,y,z), Blocks.BEDROCK);
			BlockPos source = c.getAbsolutePos(new BlockPos(2, 2, 5));
			UUID leader = UUID.randomUUID();
			TraversalObjective[] o = {objective(c, TraversalObjective.Kind.GROUP_REJOIN, leader, new BlockPos(6,2,3))};
			h.getNavigation().setRangeMultiplier(0.0F);
			CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o[0])); g.start(); g.tick();
			c.runAtTick(10, () -> {
				g.tick(); c.assertTrue(g.isEscalationConfirmed(), "rejoin collected two failures");
				h.getNavigation().setRangeMultiplier(1.0F);
			set(g, "pendingAction", bridge(source));
			set(g, "taskExpiresAt", c.getWorld().getTime() + 100L);
			set(g, "sourceProbeReserved", true);
			invoke(g, "approachOrExecute", new Class<?>[]{ServerWorld.class, long.class},
					c.getWorld(), c.getWorld().getTime());
		});
		c.runAtTick(11, () -> {
			Path approach = h.getNavigation().getCurrentPath();
			c.assertTrue(approach != null && !approach.isFinished() && approach.reachesTarget()
					&& approach.getEnd() != null && approach.getEnd().getBlockPos().equals(source),
					"fixture must install the real owned approach to the exact task source");
			c.assertTrue((Boolean) field(g, "ownedTaskApproach"),
					"fixture must prove the installed route is owned specifically by the exact task approach");
				long probes = g.getFreshProbeCount();
				TraversalObjective old = o[0];
				o[0] = objective(c, TraversalObjective.Kind.GROUP_REJOIN, leader, new BlockPos(6,2,4));
				c.assertTrue(o[0].sameDestination(old), "same leader semantic identity survives block steps");
				set(g, "probeDeniedUntil", c.getWorld().getTime() + 1L);
				g.tick();
				c.assertTrue(!g.hasPendingConstruction(), "leader position drift cancels uncommitted exact construction immediately");
				c.assertTrue(h.getNavigation().isIdle(), "drift retires the stale owned source approach");
				c.assertTrue(!g.isEscalationConfirmed(), "drift clears prior terrain admission even when the fresh probe is denied");
				c.assertEquals(g.getFreshProbeCount(), probes, "denied same-tick probe cannot preserve stale admission evidence");
				g.stop(); h.discard();

			// Control: cancelling stale exact metadata must not kill an ordinary owned
			// rejoin route whose endpoint is unrelated to the task source.
			HunterCrossedEntity control = actor(c);
			UUID controlLeader = UUID.randomUUID();
			TraversalObjective[] controlObjective = {
					objective(c, TraversalObjective.Kind.GROUP_REJOIN, controlLeader, new BlockPos(5,2,3))
			};
			CrossedTraversalGoal controlGoal = new CrossedTraversalGoal(control, List.of(m -> controlObjective[0]));
			controlGoal.start(); controlGoal.tick();
			Path ordinary = control.getNavigation().getCurrentPath();
			BlockPos unrelatedSource = c.getAbsolutePos(new BlockPos(2,2,5));
			c.assertTrue(ordinary != null && !ordinary.isFinished() && ordinary.reachesTarget()
					&& ordinary.getEnd() != null && !ordinary.getEnd().getBlockPos().equals(unrelatedSource),
					"control fixture must install an ordinary rejoin route away from the exact task source");
			c.assertTrue(!(Boolean) field(controlGoal, "ownedTaskApproach"),
					"ordinary rejoin navigation must not be tagged as an exact-task approach");
			set(controlGoal, "pendingAction", bridge(unrelatedSource));
			set(controlGoal, "taskExpiresAt", c.getWorld().getTime() + 100L);
			long controlProbes = controlGoal.getFreshProbeCount();
			TraversalObjective controlOld = controlObjective[0];
				controlObjective[0] = objective(c, TraversalObjective.Kind.GROUP_REJOIN, controlLeader, new BlockPos(5,2,4));
				c.assertTrue(controlObjective[0].sameDestination(controlOld),
						"control leader drift must retain semantic rejoin identity");
				set(controlGoal, "probeDeniedUntil", c.getWorld().getTime() + 1L);
				controlGoal.tick();
				c.assertTrue(!controlGoal.hasPendingConstruction(), "control drift still cancels stale exact metadata");
				c.assertTrue(control.getNavigation().getCurrentPath() == ordinary && !control.getNavigation().isIdle(),
						"exact-task cancellation must preserve unrelated ordinary owned rejoin travel before retarget probing");
				c.assertEquals(controlGoal.getFreshProbeCount(), controlProbes,
						"denied cancellation tick must not hide route preservation behind an immediate retarget probe");
				c.runAtTick(12, () -> {
					controlGoal.tick();
					Path refreshed = control.getNavigation().getCurrentPath();
					c.assertEquals(controlGoal.getFreshProbeCount(), controlProbes + 1L,
							"rejoin drift reset must earn fresh natural evidence once probing is available");
					c.assertTrue(refreshed != null && !refreshed.isFinished() && refreshed.reachesTarget()
							&& refreshed.getEnd() != null
							&& refreshed.getEnd().getBlockPos().equals(controlObjective[0].position()),
							"fresh rejoin probe must keep navigation active toward the refreshed leader block");
					controlGoal.stop(); control.discard(); c.complete();
				});
			});
		}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_watchdog", tickLimit = 70)
	public void watchdogCreditIsOwnedAndManagerCountsEffectiveActivity(TestContext c) {
		HunterCrossedEntity first = actor(c);
		java.util.ArrayList<HunterCrossedEntity> actors = new java.util.ArrayList<>();
		for (TraversalObjective.Kind kind : List.of(TraversalObjective.Kind.HUNT, TraversalObjective.Kind.SEARCH,
				TraversalObjective.Kind.PURSUIT, TraversalObjective.Kind.INVESTIGATION)) {
			HunterCrossedEntity h = actors.isEmpty() ? first : c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
			h.setAiDisabled(true);
			UUID party = UUID.randomUUID(); h.setHuntingPartyId(party);
			BlockPos pos = new BlockPos(6,2,3); h.setHuntingPartyInvestigationTarget(c.getAbsolutePos(pos), 1);
			CrossedTraversalGoal g = h.getTraversalGoal();
			set(g, "objective", objective(c, kind, kind == TraversalObjective.Kind.HUNT ? party : null, pos));
			set(g, "pendingAction", bridge(h.getBlockPos()));
			c.assertTrue(h.hasActiveHuntingPartyInvestigation(), "assignment initially active");
			if (kind == TraversalObjective.Kind.PURSUIT) {
				for (int i=0; i<com.branrod.crossednomad.pressure.PressureSettings.getMaxConsecutiveBreachBlocks(); i++) h.recordTerrainBreak();
				c.assertTrue(h.isTerrainBreakRecoveryActive(), "unrelated pursuit recovery is active");
			}
			actors.add(h);
		}

			// One actor first earns legitimate hunt grace, then unrelated search work must not refresh it.
		HunterCrossedEntity switched = c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		switched.setAiDisabled(true);
		switched.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(6,2,3)), 1);
		set(switched.getTraversalGoal(), "objective", objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(6,2,3)));
		set(switched.getTraversalGoal(), "pendingAction", bridge(switched.getBlockPos()));
		c.assertTrue(switched.hasActiveHuntingPartyInvestigation(), "hunt earned initial work grace");
		set(switched.getTraversalGoal(), "objective", objective(c, TraversalObjective.Kind.SEARCH, null, new BlockPos(6,2,3)));
		actors.add(switched);
		HunterCrossedEntity recovered = c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		recovered.setAiDisabled(true);
		recovered.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(6,2,3)), 1);
		set(recovered.getTraversalGoal(), "objective", objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(6,2,3)));
		set(recovered.getTraversalGoal(), "pendingAction", bridge(recovered.getBlockPos()));
		c.assertTrue(recovered.hasActiveHuntingPartyInvestigation(), "same hunt observed before recovery");
		for (int i=0; i<com.branrod.crossednomad.pressure.PressureSettings.getMaxConsecutiveBreachBlocks(); i++) recovered.recordTerrainBreak();
		net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound(); recovered.writeCustomDataToNbt(saved);
		recovered.getTraversalGoal().stop(); recovered.readCustomDataFromNbt(saved);
		HunterCrossedEntity changedParty = c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		changedParty.setAiDisabled(true); changedParty.readCustomDataFromNbt(saved); changedParty.setHuntingPartyId(UUID.randomUUID());
		c.runAtTick(2, () -> {
			c.assertTrue(!changedParty.hasActiveHuntingPartyInvestigation(),
					"changed party token drops old-token watchdog grace as soon as the natural deadline expires");
			changedParty.discard();
		});
		c.runAtTick(50, () -> {
			c.assertTrue(recovered.isTerrainBreakRecoveryActive() && recovered.hasActiveHuntingPartyInvestigation(),
					"owned hunt recovery survives NBT reload without active terrain work");
			recovered.clearHuntingPartyInvestigation();
			recovered.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(6,2,3)), -1);
			c.assertTrue(!recovered.hasActiveHuntingPartyInvestigation(), "reassignment cannot inherit recovery credit");
			recovered.discard();
			c.assertTrue(!changedParty.hasActiveHuntingPartyInvestigation(), "changed party token cannot inherit recovery ownership");
			c.assertTrue(first.hasActiveHuntingPartyInvestigation(), "same hunt work retains bounded grace");
			for (int i=1;i<actors.size();i++) c.assertTrue(!actors.get(i).hasActiveHuntingPartyInvestigation(), "unrelated objective terrain cannot extend hunt");
			Map<UUID, Long> activeParties = activeParties();
			Map<UUID, Long> originalActiveParties = new HashMap<>(activeParties);
			java.util.HashSet<UUID> fixturePartyIds = new java.util.HashSet<>();
			actors.forEach(actor -> { if (actor.getHuntingPartyId() != null) fixturePartyIds.add(actor.getHuntingPartyId()); });
			if (switched.getHuntingPartyId() != null) fixturePartyIds.add(switched.getHuntingPartyId());
			if (recovered.getHuntingPartyId() != null) fixturePartyIds.add(recovered.getHuntingPartyId());
			if (changedParty.getHuntingPartyId() != null) fixturePartyIds.add(changedParty.getHuntingPartyId());
			try {
				var cleanup = HuntingPartyManager.class.getDeclaredMethod("cleanupActiveParties", net.minecraft.server.MinecraftServer.class);
				cleanup.setAccessible(true); cleanup.invoke(null, c.getWorld().getServer());
				c.assertTrue(activeParties.containsKey(first.getHuntingPartyId()), "cap accounting retains watchdog-active party");
			} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
			finally {
				activeParties.clear(); activeParties.putAll(originalActiveParties);
				fixturePartyIds.forEach(activeParties::remove);
			}
			actors.forEach(h -> { h.getTraversalGoal().stop(); h.discard(); }); c.complete();
			});
		}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_probe_cadence", tickLimit = 20)
		public void exactTaskApproachKeepsNormalProbeCadence(TestContext c) {
			HunterCrossedEntity h = actor(c);
			for (int z = 1; z <= 6; z++) for (int y = 2; y <= 6; y++) c.setBlockState(new BlockPos(4, y, z), Blocks.BEDROCK);
			BlockPos source = c.getAbsolutePos(new BlockPos(2, 2, 5));
				TraversalObjective o = objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(6, 2, 3));
				CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o));
				TerrainAction action = bridge(source);
				set(g, "objective", o);
				set(g, "objectiveAnchor", o);
				set(g, "pendingAction", action);
				set(g, "taskExpiresAt", c.getWorld().getTime() + 100L);
				set(g, "sourceProbeReserved", true);
				c.assertTrue(CrossedTerrainCoordinator.tryReservePlannedRoute(
						h, action.blockPos(), CrossedTraversalGoal.reservationStand(action),
						o.position(), o.token(), action.type()),
						"fixture must own the exact planned route before its source approach begins");
				set(g, "plannedRouteReserved", true);
				invoke(g, "approachOrExecute", new Class<?>[]{ServerWorld.class, long.class},
						c.getWorld(), c.getWorld().getTime());
			Path approach = h.getNavigation().getCurrentPath();
			c.assertTrue(approach != null && !approach.isFinished() && approach.reachesTarget()
					&& approach.getEnd() != null && approach.getEnd().getBlockPos().equals(source),
					"fixture must install a real exact-task source approach");
			set(g, "nextProbeAt", c.getWorld().getTime() + 10L);
			long baseline = g.getFreshProbeCount();
			c.runAtEveryTick(() -> {
				if (c.getTick() <= 0L || c.getTick() >= 10L) { return; }
				g.tick();
				c.assertEquals(g.getFreshProbeCount(), baseline,
						"owned source approach must not force a fresh objective A* every tick");
				c.assertTrue(h.getNavigation().getCurrentPath() == approach && !h.getNavigation().isIdle(),
						"probe throttling must preserve the installed source approach");
				if (c.getTick() == 9L) { g.stop(); h.discard(); c.complete(); }
			});
		}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_landing_loss", tickLimit = 100)
	public void committedPillarLandsAfterObjectiveLoss(TestContext c) { landing(c, false); }
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_landing_drift", tickLimit = 100)
	public void committedPillarLandsAfterObjectiveChange(TestContext c) { landing(c, true); }
	private static void landing(TestContext c, boolean drift) {
		HunterCrossedEntity h = actor(c);
		TraversalObjective[] o = {objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(2,4,3))};
		CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o[0]));
		CrossedConstructionService service = (CrossedConstructionService) field(g, "construction");
		BlockPos base = h.getBlockPos(); TerrainAction a = new TerrainAction(ActionType.PILLAR_UP, base, base, base.up(), BreakTier.NONE);
		g.start(); set(g, "objective", o[0]); set(g, "pendingAction", a);
		c.assertTrue(service.start(o[0], a, () -> true), "exact pillar reserves its work");
		int budget = h.getBuildBlocksAvailable(); boolean[] supportCommitted = {false};
		c.runAtEveryTick(() -> {
			if (!supportCommitted[0]) {
				service.tick();
				if (service.isCommittedJumping()) {
					// Takeoff is the explicit atomic commitment. Invalidate the objective before
					// the support exists, then let traversal's committed early path perform the
					// real placement/revalidation at the staged jump apex.
					o[0] = drift ? objective(c, TraversalObjective.Kind.HUNT, UUID.randomUUID(), new BlockPos(6,2,5)) : null;
					c.assertTrue(g.shouldContinue() && !g.canStop(), "committed pillar jump survives objective invalidation");
					c.assertEquals(h.getBuildBlocksAvailable(), budget, "takeoff commitment itself spends no support budget");
					c.assertTrue(c.getWorld().getBlockState(base).isAir(), "takeoff commitment precedes the one support mutation");
					h.refreshPositionAndAngles(Vec3d.ofBottomCenter(base).add(0,1.1,0), 0, 0); h.setOnGround(false);
					g.tick();
					c.assertTrue(service.isLanding(), "committed jump places at most one support then enters bounded landing");
					c.assertEquals(h.getBuildBlocksAvailable(), budget-1, "the committed support consumes exactly one budget unit");
					c.assertTrue(c.getWorld().getBlockState(base).isOf(Blocks.COBBLESTONE), "the committed support is placed beneath the jump");
					supportCommitted[0] = true; h.clearGoalsAndTasks(); h.setAiDisabled(false); com.branrod.crossednomad.util.CrossedTerrainCoordinator.release(h);
					c.assertTrue(g.shouldContinue() && !g.canStop(), "mandatory landing survives objective invalidation and claim release");
				}
			} else {
				g.tick(); c.assertEquals(h.getBuildBlocksAvailable(), budget-1, "landing never duplicates placement or begins new work");
				c.assertTrue(c.getWorld().getBlockState(base).isOf(Blocks.COBBLESTONE), "committed support remains");
				if (!service.isActive()) {
					c.assertTrue(h.isOnGround() && h.getY() >= base.getY()+0.99, "landing finishes on the committed support: " + h.getPos() + " ground=" + h.isOnGround() + " " + g.getDebugSummary());
					c.assertTrue(!g.hasPendingConstruction() && g.getBreachStarts()==0, "landing retires the exact task");
					g.stop(); h.discard(); c.complete();
				}
			}
		});
	}

	// Live jungle trace 2026-09-25 tick 2568-2649: a PILLAR_UP whose base, stand and head
	// cells were vines hopped in place for the whole 80-tick action window. Vanilla
	// LivingEntity#applyMovementInput replaces a climbing entity's upward velocity with
	// 0.2 only while it is still jumping, so a ground-only jump stalls at ~0.57 blocks.
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_vine_pillar", tickLimit = 120)
	public void committedPillarJumpClearsItsSupportFromInsideVines(TestContext c) { physicalPillar(c, true); }
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_open_pillar", tickLimit = 120)
	public void committedPillarJumpClearsItsSupportInOpenAir(TestContext c) { physicalPillar(c, false); }
	private static void physicalPillar(TestContext c, boolean vines) {
		HunterCrossedEntity h = actor(c);
		BlockPos base = new BlockPos(2, 2, 3);
		for (int y = 2; y <= 5; y++) { c.setBlockState(new BlockPos(1, y, 3), Blocks.STONE); }
		if (vines) {
			for (int y = 2; y <= 4; y++) {
				c.setBlockState(new BlockPos(2, y, 3),
						Blocks.VINE.getDefaultState().with(net.minecraft.block.VineBlock.WEST, true));
			}
		}
		BlockPos absoluteBase = c.getAbsolutePos(base);
		c.assertTrue(vines == c.getWorld().getBlockState(absoluteBase).isIn(net.minecraft.registry.tag.BlockTags.CLIMBABLE),
				"fixture climbable state at the pillar base");
		h.setAiDisabled(false); h.clearGoalsAndTasks();
		TraversalObjective o = objective(c, TraversalObjective.Kind.HUNT, null, new BlockPos(2, 5, 3));
		CrossedTraversalGoal g = new CrossedTraversalGoal(h, List.of(m -> o));
		CrossedConstructionService service = (CrossedConstructionService) field(g, "construction");
		TerrainAction a = new TerrainAction(ActionType.PILLAR_UP, absoluteBase, absoluteBase, absoluteBase.up(), BreakTier.NONE);
		c.assertTrue(service.start(o, a, () -> true), "exact pillar reserves its work");
		int budget = h.getBuildBlocksAvailable();
		double[] apex = {Double.NEGATIVE_INFINITY};
		boolean[] committed = {false};
		c.runAtEveryTick(() -> {
			apex[0] = Math.max(apex[0], h.getBoundingBox().minY);
			committed[0] |= service.isCommittedJumping();
			if (service.isActive()) {
				service.tick();
				c.assertTrue(h.getY() <= absoluteBase.getY() + 2.25D,
						"a committed pillar must not climb past its one-block support: y=" + h.getY());
				return;
			}
			boolean placed = c.getWorld().getBlockState(absoluteBase).isOf(Blocks.COBBLESTONE);
			c.assertTrue(committed[0], "the fixture must reach the committed jump; " + service.debug());
			c.assertTrue(placed && service.completedExactly(),
					"FIRST WRONG TRANSITION: committed PILLAR_UP jump from " + (vines ? "inside vines" : "open air")
							+ " never reached placement height before its bounded action ended; apex minY="
							+ apex[0] + " base=" + absoluteBase.getY() + " " + service.debug());
			c.assertEquals(h.getBuildBlocksAvailable(), budget - 1, "exactly one support is consumed");
			c.assertTrue(h.isOnGround() && h.getY() >= absoluteBase.getY() + 0.99D,
					"the actor lands on its committed support: " + h.getPos());
			g.stop(); h.discard(); c.complete();
		});
	}

	@GameTest(templateName = "crossed_nomad_gametest:large_empty",
			batchId = "repair_distant_completed_pillar", tickLimit = 120)
	public void distantLiveRunnerCannotDiscardAnExactlyLandedPillarForLowerPartial(TestContext c) {
		for (int x = 1; x <= 29; x++) {
			for (int z = 3; z <= 11; z++) {
				c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				if (x >= 15) {
					for (int y = 2; y <= 8; y++) {
						c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
					}
				}
			}
		}
		BlockPos base = c.getAbsolutePos(new BlockPos(5, 2, 7));
		NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 7));
		named.clearGoalsAndTasks();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(25.5, 9, 7.5)), 0, 0);
		player.setOnGround(true);
		player.setInvulnerable(true);
		named.setTarget(player);
		TraversalObjective objective = new TraversalObjective(TraversalObjective.Kind.PURSUIT,
				player.getUuid(), c.getWorld().getRegistryKey(), player.getBlockPos(), player, 1, 1, true);
		CrossedTraversalGoal g = named.getTraversalGoal();
		g.start();
		set(g, "objective", objective);
		TerrainAction a = new TerrainAction(ActionType.PILLAR_UP, base, base, base.up(), BreakTier.NONE);
		CrossedConstructionService service = (CrossedConstructionService) field(g, "construction");
		// Isolate the exact completed-action boundary. The real executor jumps,
		// spends one support and lands; no actor position or velocity is forced.
		set(g, "pendingAction", a);
		set(g, "pendingConstructionObjective", objective);
		c.assertTrue(service.start(objective, a, () -> true), "exact pillar claim must succeed");
		int budget = named.getBuildBlocksAvailable();
		Vec3d runnerStart = player.getPos();
		c.runAtEveryTick(() -> {
			player.move(MovementType.SELF, new Vec3d(0, -0.10, 0.035));
			if (service.isActive()) {
				invoke(g, "tickExactTask", new Class<?>[]{long.class}, c.getWorld().getTime());
				return;
			}
			c.assertTrue(named.isOnGround() && named.getBlockPos().equals(base.up())
							&& c.getWorld().getBlockState(base).isOf(Blocks.COBBLESTONE),
					"must actually land on the committed pillar: " + named.getPos());
			c.assertEquals(named.getBuildBlocksAvailable(), budget - 1, "one real support spent");
			c.assertTrue(player.getPos().distanceTo(runnerStart) > 0.1, "live Survival runner moved");
			c.assertEquals(field(g, "retainedPillarStand"), base.up(), "Goal owns completed pillar witness");
			Path lower = CrossedNaturalPathProbe.findFreshPathTo(named,
					c.getAbsolutePos(new BlockPos(14, 2, 7)), 0);
			c.assertTrue(lower != null && lower.reachesTarget(), "real vanilla route to lower wall frontier");
			ArrayList<PathNode> nodes = new ArrayList<>();
			for (int i = 0; i < lower.getLength(); i++) { nodes.add(lower.getNode(i)); }
			Path partial = new Path(nodes, player.getBlockPos(), false);
			TraversalObjective next = new TraversalObjective(TraversalObjective.Kind.PURSUIT,
					player.getUuid(), c.getWorld().getRegistryKey(), player.getBlockPos(), player, 1, 1, true);
			try {
				var useful = CrossedTraversalGoal.class.getDeclaredMethod("isUsefulPartial",
						Path.class, TraversalObjective.class);
				useful.setAccessible(true);
				var safe = CrossedTraversalGoal.class.getDeclaredMethod("isSafe", Path.class);
				safe.setAccessible(true);
				c.assertTrue((Boolean) safe.invoke(g, partial), "lower suffix is genuinely safe");
				c.assertTrue(!(Boolean) useful.invoke(g, partial),
						"FIRST WRONG TRANSITION: completed distant pillar must not adopt safe down-first lower-only partial");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			g.stop(); named.discard(); player.discard(); c.complete();
		});
	}

	// Live jungle trace 2026-09-25 19:39:18: the pursued player overhung a leaf edge, so its block
	// position sat above a vine that only survives through the vine column hanging from it. Every
	// exact planner pass returned no plan and the Named Crew stood, then wandered, for ~6 seconds.
	@GameTest(templateName = "crossed_nomad_gametest:large_empty", batchId = "repair_overhang_goal", tickLimit = 20)
	public void overhangingTargetAboveHangingVinesStillGetsARealClimbPlan(TestContext c) {
		for (int x = 1; x <= 9; x++) {
			for (int z = 1; z <= 9; z++) { c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE); }
		}
		c.setBlockState(new BlockPos(4, 10, 4), Blocks.JUNGLE_LEAVES.getDefaultState()
				.with(net.minecraft.block.LeavesBlock.PERSISTENT, true));
		for (int y = 10; y >= 5; y--) {
			// North faces only: the top vine clings to the leaves, the rest hang from the vine above.
			c.setBlockState(new BlockPos(4, y, 5),
					Blocks.VINE.getDefaultState().with(net.minecraft.block.VineBlock.NORTH, true));
		}
		for (int y = 10; y >= 5; y--) {
			c.assertTrue(c.getBlockState(new BlockPos(4, y, 5)).isOf(Blocks.VINE), "fixture vine column survives at y=" + y);
		}
		var crew = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 5));
		GameTestEntityAccess.clearTargetGoals(crew);
		crew.setAiDisabled(true); crew.setOnGround(true); crew.refreshBuildBlockBudget();
		BlockPos objective = c.getAbsolutePos(new BlockPos(4, 11, 5));
		var cobble = Blocks.COBBLESTONE.getDefaultState();
		c.assertTrue(!CrossedWorldModificationPolicy.canPlace(c.getWorld(), objective.down(), cobble, crew),
				"premise: the vine under the target cannot be replaced while the column hangs from it");
		c.assertTrue(CrossedWorldModificationPolicy.canPlace(c.getWorld(), c.getAbsolutePos(new BlockPos(4, 5, 5)), cobble, crew),
				"control: the lowest vine, with nothing hanging from it, remains replaceable");
		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				crew, objective, true, false, false, java.util.Set.of(), 0.0D, 1).orElse(null);
		c.assertTrue(plan != null, "FIRST WRONG TRANSITION: an overhanging target above hanging vines left the Named Crew with no terrain plan");
		TerrainAction first = plan.actions().stream().filter(TerrainAction::modifiesWorld).findFirst().orElse(null);
		c.assertTrue(first != null && CrossedConstructionService.isConstruction(first.type()),
				"the plan must start real construction: " + plan);
		c.assertTrue(!(first.blockPos().getX() == objective.getX() && first.blockPos().getZ() == objective.getZ()),
				"construction must not target the irreplaceable hanging-vine column: " + plan);
		crew.discard(); c.complete();
	}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "repair_state")
		public void meleeLifecycleAndPlacementEligibility(TestContext c) {
		HunterCrossedEntity h = actor(c); CrossedTraversalMeleeGoal melee = new CrossedTraversalMeleeGoal(h);
		melee.start(); c.assertTrue(h.isAttacking(), "start advertises attacking");
		c.assertTrue(!melee.getControls().contains(net.minecraft.entity.ai.goal.Goal.Control.MOVE), "melee owns no navigation");
		melee.stop(); c.assertTrue(!h.isAttacking(), "stop clears attacking");
		BlockPos p = c.getAbsolutePos(new BlockPos(5,2,3));
		for (var block : List.of(Blocks.STONE, Blocks.BEDROCK, Blocks.CHEST)) {
			c.getWorld().setBlockState(p, block.getDefaultState());
			c.assertTrue(!CrossedWorldModificationPolicy.canPlaceAfterActorMoves(c.getWorld(), p, Blocks.COBBLESTONE.getDefaultState(), h), "nonreplaceable cells stay rejected");
		}
		c.getWorld().setBlockState(p, Blocks.SHORT_GRASS.getDefaultState());
		c.assertTrue(CrossedWorldModificationPolicy.canPlaceAfterActorMoves(c.getWorld(), p, Blocks.COBBLESTONE.getDefaultState(), h), "legal ground cover remains replaceable");
			h.discard(); c.complete();
		}

	}
