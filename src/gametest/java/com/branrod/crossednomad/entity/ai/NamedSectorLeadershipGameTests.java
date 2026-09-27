package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import static com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.*;

/** Regression coverage for Named shared sectors when their elected leader disappears. */
public final class NamedSectorLeadershipGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_named_sector_leadership",
			Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_named_leader_loss", tickLimit = 80)
	public void leaderLossSuppressesUnresolvedNamedSectorSearch(TestContext c) {
		arena(c); wall(c);
			AbstractCrossedEntity leader = actor(c, new BlockPos(3, 2, 2));
			AbstractCrossedEntity first = actor(c, new BlockPos(3, 2, 4));
			AbstractCrossedEntity second = actor(c, new BlockPos(3, 2, 6));
		UUID crew = UUID.randomUUID();
				leader.makeCrewLeader(crew);
				first.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
				second.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
				assign(c, leader); assign(c, first); assign(c, second);
				leader.getNavigation().setRangeMultiplier(0.0F);
				first.getNavigation().setRangeMultiplier(0.0F);
					second.getNavigation().setRangeMultiplier(0.0F);
					boolean[] established = {false};
					c.runAtEveryTick(() -> {
						if (leader.isAlive() && leader.getTraversalGoal().isEscalationConfirmed()) { leader.getNavigation().setRangeMultiplier(1.0F); }
						if (first.isAlive() && first.getTraversalGoal().isEscalationConfirmed()) { first.getNavigation().setRangeMultiplier(1.0F); }
						if (second.isAlive() && second.getTraversalGoal().isEscalationConfirmed()) { second.getNavigation().setRangeMultiplier(1.0F); }
						if (leader.isAlive()) { leader.getTraversalGoal().tick(); }
						if (first.isAlive()) { first.getTraversalGoal().tick(); }
						if (second.isAlive()) { second.getTraversalGoal().tick(); }
				if (!established[0] && leader.isAlive()) {
					TraversalObjective a = leader.getTraversalGoal().getObjective();
					TraversalObjective b = first.getTraversalGoal().getObjective();
					TraversalObjective d = second.getTraversalGoal().getObjective();
					if (a != null && b != null && d != null
							&& a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH
							&& b.kind() == a.kind() && d.kind() == a.kind()) {
						c.assertTrue(!a.position().equals(b.position()) && !a.position().equals(d.position())
								&& !b.position().equals(d.position()), "shared Named sectors must be distinct before leader loss");
						established[0] = true;
						leader.discard();
					}
				}
			});
			c.runAtTick(60L, () -> {
				c.assertTrue(established[0], "leader and both members must establish shared sectors before the loss check");
				c.assertTrue(first.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"first survivor cannot begin an independent sector search without an elected leader");
			c.assertTrue(second.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"second survivor cannot begin an independent sector search without an elected leader");
			first.discard(); second.discard(); c.complete();
			});
		}

			@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_named_mixed_leader", tickLimit = 80)
				public void nonNamedOperationLeaderDoesNotSuppressNamedBoundedSearch(TestContext c) {
				arena(c); wall(c);
				AbstractCrossedEntity leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(1, 2, 2));
				AbstractCrossedEntity first = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 2));
				AbstractCrossedEntity second = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
				UUID party = UUID.randomUUID();
				leader.setHuntingPartyId(party);
				leader.makeHuntLeader(leader.getRandom(), false);
				for (AbstractCrossedEntity follower : new AbstractCrossedEntity[]{first, second}) {
					follower.setHuntingPartyId(party);
					follower.setHuntingPartyLeader(leader);
				}
				BlockPos destination = c.getAbsolutePos(new BlockPos(5, 2, 3));
				leader.setHuntingPartyInvestigationTarget(destination, 300L);
				first.setHuntingPartyInvestigationTarget(destination, 300L);
				second.setHuntingPartyInvestigationTarget(destination, 300L);
				first.getNavigation().setRangeMultiplier(0.0F);
				second.getNavigation().setRangeMultiplier(0.0F);
				boolean[] sawDistinctSharedSearch = {false};
				c.runAtEveryTick(() -> {
					if (first.getTraversalGoal().isEscalationConfirmed()) { first.getNavigation().setRangeMultiplier(1.0F); }
					if (second.getTraversalGoal().isEscalationConfirmed()) { second.getNavigation().setRangeMultiplier(1.0F); }
					first.getTraversalGoal().tick();
					second.getTraversalGoal().tick();
					TraversalObjective a = first.getTraversalGoal().getObjective();
					TraversalObjective b = second.getTraversalGoal().getObjective();
					if (a != null && b != null && a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH && b.kind() == a.kind()) {
						c.assertTrue(!a.position().equals(b.position()),
								"Pack-led Named followers must share one leader-owned sector pool instead of duplicating independent stands");
						sawDistinctSharedSearch[0] = true;
					}
				});
				c.runAtTick(35L, () -> {
					c.assertTrue(sawDistinctSharedSearch[0],
							"valid Pack-led operation must assign distinct shared sectors to multiple Named followers");
					c.assertTrue(first.getTraversalGoal().getSearchCandidateProbeCount() <= TraversalSectors.LIMIT
							&& second.getTraversalGoal().getSearchCandidateProbeCount() <= TraversalSectors.LIMIT,
							"mixed-leader Named search remains bounded");
					leader.discard(); first.discard(); second.discard(); c.complete();
					});
				}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_group_evidence")
	public void formerGroupLeadersCannotPropagateTargetOrSearchEvidence(TestContext c) {
		arena(c);
		AbstractCrossedEntity crewLeader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity crewFollower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		UUID crew = UUID.randomUUID();
		crewLeader.makeCrewLeader(crew);
		crewFollower.assignCrewRole(crew, crewLeader.getUuid(), CrewRole.NORMAL);
		crewLeader.startLastKnownTargetSearch(c.getAbsolutePos(new BlockPos(5, 2, 3)));
		c.assertTrue(crewFollower.getCrewLeader() == crewLeader, "control crew leader must resolve while identities match");
		crewLeader.makeCrewLeader(UUID.randomUUID());
		c.assertTrue(crewFollower.getCrewLeader() == null, "alive former crew leader must fail same-crew validation");
		c.assertTrue(CrossedTraversalGuidance.leader(crewFollower) == null,
				"V2 guidance must reject an alive former crew leader after group identity changes");
		crewFollower.getTraversalGoal().tick();
		c.assertTrue(crewFollower.getLastKnownTargetPos() == null, "former crew cannot copy unrelated search coordinates");

		AbstractCrossedEntity huntLeader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 5));
		AbstractCrossedEntity huntFollower = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 6));
		UUID party = UUID.randomUUID();
		huntLeader.setHuntingPartyId(party);
		huntLeader.makeHuntLeader(huntLeader.getRandom(), false);
		huntFollower.setHuntingPartyId(party);
		huntFollower.setHuntingPartyLeader(huntLeader);
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 5));
		target.setAiDisabled(true);
		huntLeader.setTarget(target);
		c.assertTrue(huntFollower.getHuntingPartyLeader() == huntLeader, "control hunt leader must resolve while party matches");
		huntLeader.setHuntingPartyId(UUID.randomUUID());
		c.assertTrue(huntFollower.getHuntingPartyLeader() == null, "alive former hunt leader must fail same-operation validation");
		c.assertTrue(CrossedTraversalGuidance.leader(huntFollower) == null,
				"V2 guidance must reject an alive former hunt leader after operation identity changes");
		huntFollower.getTraversalGoal().tick();
		c.assertTrue(huntFollower.getTarget() == null, "former hunt leader cannot propagate unrelated live target evidence");
		target.discard(); crewLeader.discard(); crewFollower.discard(); huntLeader.discard(); huntFollower.discard(); c.complete();
	}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_copy_ttl", tickLimit = 20)
		public void copiedSearchDeadlineNeverOutlivesSource(TestContext c) {
			arena(c);
			AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
			AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		UUID crew = UUID.randomUUID();
			leader.makeCrewLeader(crew);
			follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
			BlockPos evidence = c.getAbsolutePos(new BlockPos(5, 2, 3));
			leader.startLastKnownTargetSearch(evidence);
			long sourceUntil = c.getWorld().getTime() + 3L;
			setField(leader, "lastKnownTargetSearchUntil", sourceUntil);
			follower.copyLastKnownTargetSearchFrom(leader);
			c.assertEquals(field(follower, "lastKnownTargetSearchUntil"), sourceUntil,
					"first copy inherits the source deadline instead of minting local TTL");
			follower.startLastKnownTargetSearch(evidence);
			for (int i = 0; i < 20; i++) { follower.copyLastKnownTargetSearchFrom(leader); }
			c.assertTrue((long) field(follower, "lastKnownTargetSearchUntil") <= sourceUntil,
					"repeated explicit follower copies cannot roll evidence beyond its source");
			c.assertEquals(field(follower, "lastKnownTargetSearchCopiedExpiryCap"), sourceUntil,
					"copied evidence retains an absolute source-expiry cap");

			BlockPos followerMutation = c.getAbsolutePos(new BlockPos(3, 2, 4));
			installPendingSearchWork(c, follower, evidence, followerMutation);
			c.assertTrue(follower.hasActiveLastKnownTargetSearch(),
					"copied search remains active while source evidence is still live");
			c.assertTrue((long) field(field(follower, "lastKnownObjectiveWatchdog"), "protectedDeadline") > sourceUntil,
					"fixture must exercise terrain-watchdog grace beyond the copied source deadline");

			net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound();
			follower.writeCustomDataToNbt(saved);
			AbstractCrossedEntity restored = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 5));
			restored.readCustomDataFromNbt(saved);
			restored.getTraversalGoal().start();
			restored.copyLastKnownTargetSearchFrom(leader);
			c.assertEquals(field(restored, "lastKnownTargetSearchCopiedExpiryCap"), sourceUntil,
					"reload and another leader copy cannot discard or roll the absolute cap");
			BlockPos restoredMutation = c.getAbsolutePos(new BlockPos(3, 2, 5));
			installPendingSearchWork(c, restored, evidence, restoredMutation);
			c.assertTrue(restored.hasActiveLastKnownTargetSearch(),
					"restored copied search must exercise the persisted terrain-watchdog state before expiry");

			int followerBudget = follower.getBuildBlocksAvailable();
			int restoredBudget = restored.getBuildBlocksAvailable();
			c.runAtTick(5L, () -> {
				c.assertTrue(!leader.hasActiveLastKnownTargetSearch(), "idle source search must expire at its original deadline");
				c.assertTrue(!follower.hasActiveLastKnownTargetSearch(),
						"terrain-watchdog grace cannot extend copied evidence beyond its source");
				c.assertTrue(!restored.hasActiveLastKnownTargetSearch(),
						"persisted terrain-watchdog grace cannot bypass the copied-evidence cap after reload");
					follower.getTraversalGoal().tick();
				restored.getTraversalGoal().tick();
				c.assertTrue(!follower.getTraversalGoal().hasPendingConstruction()
						&& !restored.getTraversalGoal().hasPendingConstruction(),
						"expired copied evidence cancels uncommitted terrain work");
				c.assertTrue(c.getWorld().getBlockState(followerMutation).isAir()
						&& c.getWorld().getBlockState(restoredMutation).isAir(),
						"no uncommitted mutation may occur after copied evidence expires");
				c.assertEquals(follower.getBuildBlocksAvailable(), followerBudget,
						"expired copied search spends no follower construction budget");
				c.assertEquals(restored.getBuildBlocksAvailable(), restoredBudget,
						"expired restored search spends no construction budget");
				leader.discard(); follower.discard(); restored.discard(); c.complete();
			});
		}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_named_fallback")
	public void operationWithoutHuntLeaderFallsBackToElectedNamedCrewLeader(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		leader.finishHuntingAssignment();
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		follower.setHuntingPartyId(party);
		BlockPos destination = c.getAbsolutePos(new BlockPos(5, 2, 3));
		leader.setHuntingPartyInvestigationTarget(destination, 300L);
		follower.setHuntingPartyInvestigationTarget(destination, 300L);
		c.assertTrue(leader.getHuntingPartyLeader() == null && follower.getHuntingPartyLeader() == null,
				"fixture must have no valid hunt leader");
		c.assertTrue(CrossedTraversalGuidance.leader(follower) == leader,
				"same-operation elected Named crew leader is the bounded-search fallback");
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		CrossedTraversalGuidance guidance = follower.getTraversalGoal().guidance();
		guidance.refresh(raw);
		c.assertTrue(guidance.selectAlternative(raw),
				"fallback leader must keep Named bounded sector search available");
		guidance.finishCandidate(false);
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_sector_revisit")
	public void temporaryLeaseCollisionDoesNotConsumeReleasedSector(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 2));
		AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 5));
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		assign(c, leader); assign(c, follower);
		TraversalObjective leaderRaw = leader.getTraversalGoal().rawObjective();
		TraversalObjective followerRaw = follower.getTraversalGoal().rawObjective();
		CrossedTraversalGuidance a = leader.getTraversalGoal().guidance();
		CrossedTraversalGuidance b = follower.getTraversalGoal().guidance();
		a.refresh(leaderRaw); b.refresh(followerRaw);
		c.assertTrue(a.selectAlternative(leaderRaw), "leader must lease the first shared sector");
		int released = searchSector(a);
		c.assertTrue(b.selectAlternative(followerRaw), "follower must scan past the temporary collision");
		c.assertTrue(searchSector(b) != released, "active members cannot share a live sector lease");
		a.finishCandidate(false); b.finishCandidate(false);
		boolean revisited = false;
		for (int i = 0; i < TraversalSectors.LIMIT; i++) {
			if (!b.selectAlternative(followerRaw)) { break; }
			int sector = searchSector(b);
			b.finishCandidate(false);
			if (sector == released) { revisited = true; break; }
		}
		c.assertTrue(revisited, "released incomplete sector remains revisit-able after a prior lease collision");
		c.assertEquals(b.candidateProbes(), 0, "lease-only cycling cannot consume the bounded probe budget");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_arrival_sector_exhaustion")
	public void followerArrivalSearchDoesNotExhaustWhileSharedSectorLeaseIsLive(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 8));
		AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(9, 9, 8));
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		BlockPos warning = c.getAbsolutePos(new BlockPos(12, 9, 8));
		leader.setVillageWarningInvestigationTarget(warning, 300L);
		follower.setVillageWarningInvestigationTarget(warning, 300L);
		TraversalObjective leaderRaw = leader.getTraversalGoal().rawObjective();
		TraversalObjective followerRaw = follower.getTraversalGoal().rawObjective();
		CrossedTraversalGuidance a = leader.getTraversalGoal().guidance();
		CrossedTraversalGuidance b = follower.getTraversalGoal().guidance();
		a.refresh(leaderRaw); b.refresh(followerRaw);
		c.assertTrue(a.selectArrivalAlternative(leaderRaw), "leader must hold one shared arrival-search sector lease");
		int leaderSector = searchSector(a);
		c.assertTrue(b.selectArrivalAlternative(followerRaw), "follower must scan past the leader's live arrival-sector lease");
		c.assertTrue(searchSector(b) != leaderSector, "follower cannot share the leader's live sector lease");
		c.assertTrue(b.reserveCandidateProbe(), "follower candidate must enter bounded probe accounting");
		b.finishCandidate(false);
		c.assertTrue(!b.isArrivalSearchExhausted(followerRaw),
				"a live shared-sector lease or other unattempted shared sector must prevent follower false exhaustion");
		a.finishCandidate(false);
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_search_generation")
	public void temporaryRawUnavailabilityPreservesSearchGeneration(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 3));
		assign(c, hunter);
		TraversalObjective raw = hunter.getTraversalGoal().rawObjective();
		CrossedTraversalGuidance guidance = hunter.getTraversalGoal().guidance();
		guidance.refresh(raw);
		c.assertTrue(guidance.selectAlternative(raw), "fixture must establish a bounded search generation");
		c.assertTrue(guidance.reserveCandidateProbe(), "fixture must consume one real candidate probe");
		Object generation = field(guidance, "search");
		long deadline = (long) field(generation, "until");
		int cursor = (int) field(generation, "cursor");
		int attempted = (int) field(generation, "attempted");
		int probes = guidance.candidateProbes();
		guidance.refresh(null);
		c.assertTrue(field(guidance, "search") == generation,
				"temporary provider unavailability cannot erase unchanged search state");
		c.assertTrue(field(generation, "selected") == null
				&& (int) field(generation, "cursor") == cursor && (int) field(generation, "attempted") == attempted,
				"unavailability cancels active work without resetting cursor/probe history");
		guidance.refresh(raw);
		c.assertTrue(field(guidance, "search") == generation && (long) field(generation, "until") == deadline,
				"same evidence returns with the original cursor/completion/deadline generation");
		c.assertEquals(guidance.candidateProbes(), probes, "unavailability cannot renew or consume probe budget");
		hunter.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_leader_search_generation")
	public void freshLeaderSearchAtSameCoordinateResetsFollowerGeneration(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		BlockPos evidence = c.getAbsolutePos(new BlockPos(5, 2, 3));
		leader.startLastKnownTargetSearch(evidence);
		TraversalObjective firstRaw = follower.getTraversalGoal().rawObjective();
		CrossedTraversalGuidance guidance = follower.getTraversalGoal().guidance();
		guidance.refresh(firstRaw);
		c.assertTrue(guidance.selectAlternative(firstRaw), "fixture must establish follower search state from leader evidence");
		c.assertTrue(guidance.reserveCandidateProbe(), "fixture must consume one candidate from the first leader generation");
		Object firstGeneration = field(guidance, "search");
		int firstAttempted = (int) field(firstGeneration, "attempted");

		leader.clearLastKnownTargetSearch();
		leader.startLastKnownTargetSearch(evidence);
		TraversalObjective secondRaw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(firstRaw != null && secondRaw != null && firstRaw.position().equals(secondRaw.position()),
				"fixture deliberately reuses the same search coordinate across source generations");
		guidance.refresh(secondRaw);
		c.assertTrue(field(guidance, "search") != firstGeneration,
				"fresh leader evidence at the same coordinate must retire the follower's old attempt mask/deadline");
		c.assertTrue(guidance.selectAlternative(secondRaw), "fresh source generation must be independently searchable");
		Object secondGeneration = field(guidance, "search");
		c.assertTrue(secondGeneration != firstGeneration && (int) field(secondGeneration, "attempted") == 0,
				"new leader generation starts with a fresh bounded candidate budget instead of inheriting " + firstAttempted);
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_pack_search_tuning")
	public void packLastKnownSearchUsesV2ArchetypeTuning(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity pack = actor(c, ModEntities.PACK_CROSSED, new BlockPos(3, 2, 3));
		pack.startLastKnownTargetSearch(c.getAbsolutePos(new BlockPos(5, 2, 3)));
		TraversalObjective raw = pack.getTraversalGoal().rawObjective();
		c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.SEARCH,
				"fixture must exercise Pack last-known SEARCH");
		CrossedTraversalGuidance guidance = pack.getTraversalGoal().guidance();
		guidance.refresh(raw);
		c.assertTrue(guidance.selectAlternative(raw),
				"Pack last-known SEARCH must participate in bounded V2 archetype search");
		c.assertTrue(guidance.reserveCandidateProbe(), "Pack candidate must use the shared bounded probe accounting");
		c.assertTrue(guidance.candidateProbes() <= pack.getEffectiveMaxLastKnownSearchPathFailures(),
				"Pack V2 search cannot exceed its effective legacy failure tuning");
		guidance.finishCandidate(false);
		pack.discard(); c.complete();
	}

		private static void assign(TestContext c, AbstractCrossedEntity mob) {
		mob.setVillageWarningInvestigationTarget(c.getAbsolutePos(new BlockPos(5, 2, 3)), 300L);
	}

		private static AbstractCrossedEntity actor(TestContext c, BlockPos pos) {
			return actor(c, ModEntities.NAMED_CREW_CROSSED, pos);
		}

	private static int searchSector(CrossedTraversalGuidance guidance) {
		return (int) field(field(guidance, "search"), "sector");
	}

		private static Object field(Object target, String name) {
		if (target == null) { throw new AssertionError("missing target for field " + name); }
		Class<?> type = target.getClass();
		while (type != null) {
			try {
				var field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(target);
			} catch (NoSuchFieldException ignored) {
				type = type.getSuperclass();
			} catch (IllegalAccessException e) {
				throw new AssertionError(e);
			}
		}
			throw new AssertionError("missing field " + name);
		}

		private static void setField(Object target, String name, Object value) {
			if (target == null) { throw new AssertionError("missing target for field " + name); }
			Class<?> type = target.getClass();
			while (type != null) {
				try {
					var field = type.getDeclaredField(name);
					field.setAccessible(true);
					field.set(target, value);
					return;
				} catch (NoSuchFieldException ignored) {
					type = type.getSuperclass();
				} catch (IllegalAccessException e) {
					throw new AssertionError(e);
				}
			}
			throw new AssertionError("missing field " + name);
		}

		private static void installPendingSearchWork(
				TestContext c,
				AbstractCrossedEntity mob,
				BlockPos evidence,
				BlockPos mutation) {
			TraversalObjective objective = new TraversalObjective(
					TraversalObjective.Kind.SEARCH,
					null,
					c.getWorld().getRegistryKey(),
					evidence,
					null,
					1,
					0,
					false);
			setField(mob.getTraversalGoal(), "objective", objective);
			setField(mob.getTraversalGoal(), "pendingAction", new TerrainAction(
					ActionType.PLACE_BRIDGE,
					mutation,
					mob.getBlockPos(),
					mutation,
					BreakTier.NONE));
		}

			private static AbstractCrossedEntity actor(TestContext c, EntityType<? extends AbstractCrossedEntity> type, BlockPos pos) {
			AbstractCrossedEntity mob = c.spawnEntity(type, pos);
				GameTestEntityAccess.clearTargetGoals(mob);
			mob.setPersistent(); mob.setAiDisabled(true); mob.setOnGround(true); mob.getTraversalGoal().start();
			return mob;
	}

	private static void wall(TestContext c) {
		for (int z = 1; z <= 6; z++) { for (int y = 2; y <= 6; y++) { c.setBlockState(new BlockPos(4, y, z), Blocks.BEDROCK); } }
	}

	private static void arena(TestContext c) {
		for (BlockPos pos : BlockPos.iterate(0, 1, 0, 7, 7, 7)) {
			c.setBlockState(pos, pos.getY() == 1 || pos.getY() == 7 || pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7 ? Blocks.BEDROCK : Blocks.AIR);
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 2, 0), new BlockPos(7, 2, 0), new BlockPos(0, 2, 7), new BlockPos(7, 2, 7)}) {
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
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos));
			c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
}
