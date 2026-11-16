package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class CrossedTerrainCoordinatorIndexTest {
	@Test
	void changedActualPlayerIdentityReleasesOnlyOldExactRouteAndHandoffs() {
		var state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID(), otherOwner = UUID.randomUUID();
		UUID oldPlayer = UUID.randomUUID(), newPlayer = UUID.randomUUID();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW, UUID.randomUUID());
		BlockPos paid = new BlockPos(4, 4, 5), pending = paid.east();
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, paid.up(5), oldPlayer, paid, paid.up(),
				"COMPLETED", 1.0D, List.of(paid), List.of(paid), 100L, state.nextRouteSequence()));
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, pending.up(5), oldPlayer, pending, pending.up(),
				"PLACE_STEP", 5.0D, List.of(pending), List.of(), 140L, state.nextRouteSequence()));
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD, pending, pending.up(), pending.up(5), oldPlayer,
				"PLACE_STEP", group, owner, 140L, state.nextClaimSequence()));
		BlockPos other = paid.add(20, 0, 0);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, otherOwner, other.up(5), newPlayer, other, other.up(),
				"COMPLETED", 1.0D, List.of(other), List.of(other), 100L, state.nextRouteSequence()));
		assertTrue(state.routesNearAny(UUID.randomUUID(), paid, paid.up(), 6).stream()
				.anyMatch(r -> r.owner().equals(owner) && r.actionType().equals("COMPLETED")));
		state.removeOwnerRoutesForTarget(owner, oldPlayer);
		assertTrue(state.routesNearAny(UUID.randomUUID(), paid, paid.up(), 6).stream()
				.noneMatch(r -> r.owner().equals(owner)),
				"all old-player route history and active claims must release on identity change");
		assertNull(state.claim(owner));
		assertNull(state.route(owner));
		assertNotNull(state.route(otherOwner), "another actor's physical corridor remains intact");
		state.removeOwnerRoutesForTarget(otherOwner, oldPlayer);
		assertNotNull(state.route(otherOwner), "unrelated player token never affects the new target");
	}
	@Test
	void paidCorridorSurvivesNextActiveActionAndOwnReleaseUntilOriginalExpiry() {
		var state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID(), follower = UUID.randomUUID(), player = UUID.randomUUID();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW, UUID.randomUUID());
		BlockPos objective = new BlockPos(12, 8, 0);
		BlockPos paid = new BlockPos(0, 3, 0);
		BlockPos next = new BlockPos(2, 3, 0);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, objective, player, paid, paid.up(),
				"COMPLETED", 6.0D, List.of(paid), List.of(paid), 100L, state.nextRouteSequence()));
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, objective, player, next, next.up(),
				"PILLAR_UP", 6.0D, List.of(next), List.of(), 150L, state.nextRouteSequence()));
		assertEquals("PILLAR_UP", state.route(owner).actionType(), "real next action remains current owner");
		var prior = state.routesNearAny(follower, paid, paid.up(), 6).stream()
				.filter(r -> r.owner().equals(owner) && r.actionType().equals("COMPLETED"))
				.findFirst().orElseThrow();
		assertEquals(0.5D, prior.corridorRadius(),
				"historical paid cell is exact, not a continued broad six-block active monopoly");
		assertFalse(CrossedTerrainCoordinator.routesShareCorridor(prior,
				paid.add(3, 0, 0), paid.add(3, 0, 1), 48.0D),
				"other actors may independently build three blocks away from old paid supports");
		assertTrue(CrossedTerrainCoordinator.routesShareCorridor(prior,
				paid, paid.up(), 48.0D),
				"the exact physically paid cell retains collision/claim protection");
		assertTrue(state.routesNearAny(follower, paid, paid.up(), 6).stream().anyMatch(
				r -> r.owner().equals(owner) && r.actionType().equals("COMPLETED")
						&& r.committedCells().equals(List.of(paid)) && r.expiresAt() == 100L),
				"real paid support must keep exact, unrenewed completed corridor while owner builds next tier");
		state.removeRoute(owner);
		assertTrue(state.routesNearAny(follower, paid, paid.up(), 6).stream().anyMatch(
				r -> r.owner().equals(owner) && r.actionType().equals("COMPLETED")),
				"release of next active task must not remove previously completed physical route");
		state.cleanup(99L);
		assertTrue(state.routesNearAny(follower, paid, paid.up(), 6).stream().anyMatch(
				r -> r.owner().equals(owner) && r.actionType().equals("COMPLETED")),
				"original fixed lease must be live on its last valid tick");
		state.cleanup(100L);
		assertTrue(state.routesNearAny(follower, paid, paid.up(), 6).isEmpty(),
				"fixed expiry must drop all indexes rather than create a permanent hold");
	}

	@Test
	void liveClaimIsolatedPerchEntryGuardKeepsSupportedExitsAndOtherPlayersFree() {
		UUID builder = new UUID(0L, 831L);
		UUID follower = new UUID(0L, 832L);
		UUID player = new UUID(0L, 833L);
		UUID unrelated = new UUID(0L, 834L);
		BlockPos base = new BlockPos(9, -57, 3);
		BlockPos upper = base.up();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW, new UUID(0L, 835L));
		var state = new CrossedTerrainCoordinator.DimensionState();
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD, base, upper, upper.up(5), player,
				"PILLAR_UP", group, builder, 140L, state.nextClaimSequence()));
		var claim = state.claim(builder);
		assertTrue(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, follower, player, base, 139L),
				"first paid perch is the next exact PILLAR_UP action cell");
		assertTrue(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, follower, player, upper, 139L),
				"the true upcoming landing is also protected");
		assertFalse(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, builder, player, base, 139L), "builder can complete own exact column");
		assertFalse(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, follower, unrelated, base, 139L), "a different player's pursuit is unaffected");
		assertFalse(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, follower, player, base, 140L), "expired claim is never an indefinite hold");
		assertFalse(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				claim, follower, player, base.east(), 139L), "adjacent ordinary supported paths remain free");
		assertFalse(CrossedTerrainCoordinator.hasSupportedCardinalPillarExit(base,
				feet -> false), "single paid support with no safe cardinal exit is isolated");
		assertTrue(CrossedTerrainCoordinator.hasSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.west())),
				"a real level support is an exit, so the ordinary step-up remains valid");
		assertTrue(CrossedTerrainCoordinator.hasSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.south().down())),
				"a real one-block descent is also a supported exit");
		assertFalse(CrossedTerrainCoordinator.hasSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.up()) || feet.equals(base.down())),
				"above/below same column never counts as a cardinal evacuation");
		assertFalse(CrossedTerrainCoordinator.hasVacantSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.south().down()), feet -> false),
				"a physically occupied but geometrically supported lower cardinal cell is no escape");
		assertTrue(CrossedTerrainCoordinator.hasVacantSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.south().down()),
				feet -> feet.equals(base.south().down())),
				"a genuine free supported one-block descent keeps ordinary followers moving");
		assertFalse(CrossedTerrainCoordinator.hasVacantSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.south().down()), feet -> feet.equals(base.east())),
				"occupied supported exit may not be replaced by a vacant unsupported cell");
		assertTrue(CrossedTerrainCoordinator.hasVacantSupportedCardinalPillarExit(base,
				feet -> feet.equals(base.west()), feet -> feet.equals(base.west())),
				"free same-level cardinal exit remains fully permitted");
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD, base, upper, upper.up(5), player,
				"MOVE", group, builder, 150L, state.nextClaimSequence()));
		assertFalse(CrossedTerrainCoordinator.isOtherActivePillarColumnClaim(
				state.claim(builder), follower, player, base, 140L),
				"unrelated navigation cannot inherit a construction block");
		state.removeClaim(builder);
		assertNull(state.claim(builder), "finished pillar releases exact claim");
	}

	@Test
	void physicallyRetiredPillarFailuresAreBoundedPerDimensionAndTarget() {
		var state = new CrossedTerrainCoordinator.DimensionState();
		UUID player = new UUID(0L, 101L);
		UUID otherPlayer = new UUID(0L, 102L);
		BlockPos blocked = new BlockPos(13, -57, 3);
		assertTrue(state.recentBlockedPillars(player, 100L).isEmpty());
		state.rememberBlockedPillar(player, blocked, 100L);
		assertEquals(Set.of(blocked), state.recentBlockedPillars(player, 101L));
		assertTrue(state.recentBlockedPillars(otherPlayer, 101L).isEmpty(),
				"different pursued players must not inherit another player's obstruction");
		state.rememberBlockedPillar(player, blocked, 120L);
		assertEquals(Set.of(blocked), state.recentBlockedPillars(player, 280L),
				"a fresh confirmed obstruction refreshes only the exact site");
		assertTrue(state.recentBlockedPillars(player, 300L).isEmpty(),
				"shared hints expire; they are never indefinite claims");
		for (int i = 0; i < CrossedTerrainCoordinator.MAX_SHARED_BLOCKED_PILLAR_SITES + 1; i++) {
			state.rememberBlockedPillar(player, blocked.east(i), 400L + i);
		}
		assertEquals(CrossedTerrainCoordinator.MAX_SHARED_BLOCKED_PILLAR_SITES,
				state.recentBlockedPillars(player, 414L).size());
		assertFalse(state.recentBlockedPillars(player, 414L).contains(blocked),
				"oldest blocked site is evicted rather than growing without bound");
		assertTrue(state.recentBlockedPillars(player, 900L).isEmpty());
	}

	@Test
	void onlyActualWorldMutationsElectAGroupRouteOwner() {
		for (String action : List.of(
				"OPEN",
				"OPEN_AND_DROP",
				"BREAK",
				"PLACE_BRIDGE",
				"PLACE_STEP",
				"PILLAR_UP")) {
			assertTrue(CrossedTerrainCoordinator.isRouteModification(action), action);
		}

		for (String action : List.of("MOVE", "DROP_DOWN", "WATER_EXIT", "COMPLETED", "unknown")) {
			assertFalse(CrossedTerrainCoordinator.isRouteModification(action), action);
		}
		assertFalse(CrossedTerrainCoordinator.isRouteModification(null));
	}

	@Test
	void cellIndexKeepsExactImmutableMembershipAndRemovesEmptyCells() {
		CrossedTerrainCoordinator.CellOwnerIndex index = new CrossedTerrainCoordinator.CellOwnerIndex();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		BlockPos original = new BlockPos(4, 70, -3);
		BlockPos.Mutable mutable = new BlockPos.Mutable(original.getX(), original.getY(), original.getZ());

		index.add(mutable, first);
		index.add(original, second);
		mutable.set(90, 80, 90);

		assertEquals(Set.of(first, second), index.ownersAt(original));
		assertTrue(index.ownersAt(mutable).isEmpty());

		index.remove(original, first);
		assertEquals(Set.of(second), index.ownersAt(original));
		index.remove(original, second);
		assertTrue(index.ownersAt(original).isEmpty());
	}

	@Test
	void routeIndexFindsNeighborsAcrossPositiveAndNegativeBucketBoundaries() {
		CrossedTerrainCoordinator.RouteOwnerIndex index = new CrossedTerrainCoordinator.RouteOwnerIndex();
		UUID positiveNeighbor = UUID.randomUUID();
		UUID negativeNeighbor = UUID.randomUUID();
		UUID distant = UUID.randomUUID();

		index.add(positiveNeighbor, new BlockPos(15, 64, 0), new BlockPos(15, 64, 1));
		index.add(negativeNeighbor, new BlockPos(-1, 120, 0), new BlockPos(-1, 120, 1));
		index.add(distant, new BlockPos(64, 64, 0), new BlockPos(64, 64, 1));

		Set<UUID> positive = index.nearbyOwners(
				new BlockPos(16, 64, 0),
				new BlockPos(16, 64, 1),
				1);
		assertTrue(positive.contains(positiveNeighbor));
		assertFalse(positive.contains(distant));

		Set<UUID> negative = index.nearbyOwners(
				new BlockPos(0, 64, 0),
				new BlockPos(0, 64, 1),
				1);
		assertTrue(negative.contains(negativeNeighbor));
		assertFalse(negative.contains(distant));
	}

	@Test
	void routeIndexDeduplicatesActionAndStandHitsAndCleansRemoval() {
		CrossedTerrainCoordinator.RouteOwnerIndex index = new CrossedTerrainCoordinator.RouteOwnerIndex();
		UUID owner = UUID.randomUUID();
		BlockPos action = new BlockPos(7, 64, 7);
		BlockPos stand = new BlockPos(8, 64, 7);

		index.add(owner, action, stand);
		assertEquals(Set.of(owner), index.nearbyOwners(action, stand, 6));
		assertFalse(index.isEmpty());

		index.remove(owner, action, stand);
		assertTrue(index.nearbyOwners(action, stand, 6).isEmpty());
		assertTrue(index.isEmpty());
	}

	@Test
	void routeIndexRetainsOwnerUntilEveryCellInTheSameBucketIsRemoved() {
		CrossedTerrainCoordinator.RouteOwnerIndex index = new CrossedTerrainCoordinator.RouteOwnerIndex();
		UUID owner = UUID.randomUUID();
		List<BlockPos> cells = List.of(
				new BlockPos(1, 64, 0),
				new BlockPos(2, 64, 0),
				new BlockPos(3, 64, 0));

		index.add(owner, cells);
		index.remove(owner, List.of(cells.get(0)));

		assertEquals(Set.of(owner), index.nearbyOwners(cells.get(1), cells.get(2), 1));
		index.remove(owner, cells.subList(1, cells.size()));
		assertTrue(index.isEmpty());
	}

	@Test
	void routeMetadataRefreshAvoidsReindexingButObjectiveChangesInvalidateProofEpoch() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos action = new BlockPos(5, 64, 0);
		CrossedTerrainCoordinator.RouteLease first = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				new BlockPos(20, 64, 0),
				null,
				action,
				action.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				state.nextRouteSequence());
		state.putRoute(first);
		long afterInitialPut = state.routeGeneration();
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				first.objective(),
				null,
				action,
				action.add(-1, 0, 0),
				"BREAK",
				6.0D,
				200L,
				first.sequence()));
		assertEquals(afterInitialPut, state.routeGeneration());

		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				new BlockPos(21, 64, 0),
				null,
				action,
				action.add(-1, 0, 0),
				"BREAK",
				6.0D,
				220L,
				first.sequence()));
		assertTrue(state.routeGeneration() > afterInitialPut);
	}

	@Test
	void modificationClaimAddAndRemovalInvalidateCachedArbitrationEpoch() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos action = new BlockPos(5, 64, 0);
		long before = state.routeGeneration();
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD,
				action,
				action.add(-1, 0, 0),
				new BlockPos(20, 64, 0),
				null,
				"BREAK",
				group,
				owner,
				100L,
				0L));
		long afterAdd = state.routeGeneration();
		assertTrue(afterAdd > before);

		state.removeClaim(owner);
		assertTrue(state.routeGeneration() > afterAdd);
	}

	@Test
	void completedLongRouteSuppressesParallelWorkNearItsFarAndNearEnds() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID completedOwner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos objective = new BlockPos(60, 64, 0);
		List<BlockPos> bridge = IntStream.rangeClosed(0, 32)
				.mapToObj(x -> new BlockPos(x, 63, 0))
				.toList();

		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				completedOwner,
				objective,
				null,
				bridge.get(bridge.size() - 1),
				bridge.get(0),
				"COMPLETED",
				6.0D,
				bridge,
				bridge,
				100L,
				state.nextRouteSequence()));

		assertFalse(acquireNearCompletedRoute(state, group, objective, 1));
		assertFalse(acquireNearCompletedRoute(state, group, objective, 31));
	}

	@Test
	void retainedRouteCellsAreImmutableDeduplicatedAndBounded() {
		List<BlockPos> manyCells = IntStream.range(0, 200)
				.mapToObj(x -> new BlockPos(x, 64, 0))
				.toList();
		CrossedTerrainCoordinator.RouteLease route = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				new CrossedTerrainCoordinator.GroupIdentity(
						CrossedTerrainCoordinator.GroupKind.CREW,
						UUID.randomUUID()),
				UUID.randomUUID(),
				new BlockPos(220, 64, 0),
				null,
				manyCells.get(199),
				manyCells.get(0),
				"COMPLETED",
				6.0D,
				manyCells,
				manyCells,
				100L,
				0L);

		assertEquals(128, route.corridorCells().size());
		assertEquals(128, route.committedCells().size());
		assertThrows(UnsupportedOperationException.class,
				() -> route.corridorCells().add(new BlockPos(999, 64, 0)));
	}

	@Test
	void newerExactBreakFinisherKeepsTheOlderHelpersCommittedPrefix() {
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		List<BlockPos> olderPrefix = IntStream.rangeClosed(0, 10)
				.mapToObj(x -> new BlockPos(x, 63, 0))
				.toList();
		BlockPos sharedBreak = new BlockPos(11, 64, 0);
		CrossedTerrainCoordinator.RouteLease olderHelper = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				UUID.randomUUID(),
				new BlockPos(30, 64, 0),
				null,
				sharedBreak,
				sharedBreak.add(-1, 0, 0),
				"BREAK",
				6.0D,
				olderPrefix,
				olderPrefix,
				100L,
				0L);

		List<BlockPos> merged = CrossedTerrainCoordinator.mergeCompletedCells(
				List.of(sharedBreak),
				List.of(olderHelper));

		assertTrue(merged.containsAll(olderPrefix));
		assertTrue(merged.contains(sharedBreak));
		assertEquals(olderPrefix.size() + 1, merged.size());
	}

	@Test
	void helperPrefixCannotTruncateAMaximumLengthFinishingRoute() {
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		List<BlockPos> ownerRoute = IntStream.range(0, 128)
				.mapToObj(x -> new BlockPos(100 + x, 63, 0))
				.toList();
		List<BlockPos> helperPrefix = IntStream.range(0, 32)
				.mapToObj(x -> new BlockPos(x, 63, 0))
				.toList();
		CrossedTerrainCoordinator.RouteLease olderHelper = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				UUID.randomUUID(),
				new BlockPos(240, 64, 0),
				null,
				ownerRoute.get(ownerRoute.size() - 1),
				ownerRoute.get(ownerRoute.size() - 1).up(),
				"BREAK",
				6.0D,
				helperPrefix,
				helperPrefix,
				100L,
				0L);

		List<BlockPos> merged = CrossedTerrainCoordinator.mergeCompletedCells(
				ownerRoute,
				List.of(olderHelper));

		assertEquals(128, merged.size());
		assertEquals(ownerRoute, merged);
		assertTrue(merged.contains(ownerRoute.get(0)));
		assertTrue(merged.contains(ownerRoute.get(ownerRoute.size() - 1)));
	}

	@Test
	void moveRefreshDoesNotExtendOrRetargetACompletedCorridor() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		UUID originalTarget = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos originalObjective = new BlockPos(30, 64, 0);
		List<BlockPos> cells = List.of(new BlockPos(1, 63, 0), new BlockPos(2, 63, 0));
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				originalObjective,
				originalTarget,
				cells.get(1),
				cells.get(0),
				"COMPLETED",
				6.0D,
				cells,
				cells,
				100L,
				state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.refreshRouteLease(
				state,
				owner,
				group,
				new BlockPos(200, 64, 0),
				UUID.randomUUID(),
				false,
				1000L));
		assertEquals(100L, state.route(owner).expiresAt());
		assertEquals(originalObjective, state.route(owner).objective());
		assertEquals(originalTarget, state.route(owner).objectiveToken());
	}

	@Test
	void committedCellsStayProtectedWhileTheOwnerAdvancesToItsNextAction() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		UUID target = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos objective = new BlockPos(80, 64, 0);
		BlockPos earlyCommittedCell = new BlockPos(0, 63, 0);
		BlockPos currentAction = new BlockPos(30, 63, 0);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				objective,
				target,
				currentAction,
				currentAction.up(),
				"PLACE_BRIDGE",
				6.0D,
				List.of(earlyCommittedCell, currentAction, currentAction.up()),
				List.of(earlyCommittedCell),
				100L,
				state.nextRouteSequence()));

		BlockPos nextAction = new BlockPos(31, 63, 0);
		assertTrue(CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				group,
				owner,
				nextAction,
				nextAction.up(),
				objective,
				target,
				"PLACE_BRIDGE",
				6.0D,
				36.0D,
				false,
				20L));
		assertTrue(state.route(owner).committedCells().contains(earlyCommittedCell));
		assertTrue(state.route(owner).corridorCells().contains(earlyCommittedCell));
		assertFalse(acquireNearCompletedRoute(state, group, objective, 1));
	}

	@Test
	void replacingACompletedLeaseStartsANewRouteSequence() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos objective = new BlockPos(100, 64, 0);
		List<BlockPos> completedCells = List.of(new BlockPos(0, 63, 0), new BlockPos(1, 63, 0));
		long completedSequence = state.nextRouteSequence();
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				objective,
				null,
				completedCells.get(1),
				completedCells.get(0),
				"COMPLETED",
				6.0D,
				completedCells,
				completedCells,
				100L,
				completedSequence));

		BlockPos newAction = new BlockPos(50, 63, 0);
		assertTrue(CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				group,
				owner,
				newAction,
				newAction.up(),
				objective,
				null,
				"PLACE_BRIDGE",
				6.0D,
				36.0D,
				false,
				20L));
		assertTrue(state.route(owner).sequence() > completedSequence);
		assertTrue(state.route(owner).committedCells().isEmpty());
	}

	@Test
	void committedClaimLifecycleKeepsOnlyTheCurrentCompatibleRoute() {
		CrossedTerrainCoordinator.ServerState state = new CrossedTerrainCoordinator.ServerState();
		CrossedTerrainCoordinator.DimensionState overworld = state.dimension(World.OVERWORLD);
		CrossedTerrainCoordinator.DimensionState nether = state.dimension(World.NETHER);
		UUID owner = UUID.randomUUID();
		UUID crewId = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity crew = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				crewId);

		overworld.putRoute(route(overworld, World.OVERWORLD, crew, owner, 0));
		nether.putRoute(route(nether, World.NETHER, crew, owner, 100));
		state.reconcileRoutes(owner, World.NETHER, crew);

		assertNull(overworld.route(owner));
		assertNotNull(nether.route(owner));

		CrossedTerrainCoordinator.GroupIdentity ungrouped = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.OWNER,
				owner);
		state.reconcileRoutes(owner, World.NETHER, ungrouped);
		assertNull(nether.route(owner));

		nether.putRoute(route(nether, World.NETHER, ungrouped, owner, 120));
		state.reconcileRoutes(owner, World.NETHER, ungrouped);
		assertNotNull(nether.route(owner));
	}

	@Test
	void committedRefreshPreservesTheCapturedGroupAndRouteSequence() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		UUID objectiveToken = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity capturedGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos action = new BlockPos(12, 64, 4);
		BlockPos stand = action.west();
		BlockPos objective = new BlockPos(40, 64, 4);
		long claimSequence = state.nextClaimSequence();
		long routeSequence = state.nextRouteSequence();
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD,
				action,
				stand,
				objective,
				objectiveToken,
				"BREAK",
				capturedGroup,
				owner,
				60L,
				claimSequence));
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				capturedGroup,
				owner,
				objective,
				objectiveToken,
				action,
				stand,
				"BREAK",
				6.0D,
				100L,
				routeSequence));

		assertTrue(CrossedTerrainCoordinator.refreshExactCommittedLease(
				state, owner, action, stand, "BREAK", 220L, 260L));
		assertEquals(capturedGroup, state.claim(owner).group());
		assertEquals(claimSequence, state.claim(owner).sequence());
		assertEquals(220L, state.claim(owner).expiresAt());
		assertEquals(capturedGroup, state.route(owner).group());
		assertEquals(routeSequence, state.route(owner).sequence());
		assertEquals(260L, state.route(owner).expiresAt());
		assertTrue(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, action, stand, "BREAK", 219L));
		assertFalse(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, action, stand, "BREAK", 220L));

		state.removeRoute(owner);
		assertFalse(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, action, stand, "BREAK", 100L),
				"a committed mutation needs both its exact claim and captured route");
	}

	@Test
	void committedRefreshRequiresTheExactCapturedActionButNeedsNoRouteForADrop() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity capturedGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.HUNTING_PARTY,
				UUID.randomUUID());
		BlockPos entry = new BlockPos(7, 70, 2);
		BlockPos landing = new BlockPos(7, 67, 2);
		CrossedTerrainCoordinator.TerrainClaim original = new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD,
				entry,
				landing,
				new BlockPos(30, 67, 2),
				null,
				"DROP_DOWN",
				capturedGroup,
				owner,
				60L,
				state.nextClaimSequence());
		state.putClaim(original);

		assertFalse(CrossedTerrainCoordinator.refreshExactCommittedLease(
				state, owner, entry.east(), landing, "DROP_DOWN", 200L, 220L));
		assertFalse(CrossedTerrainCoordinator.refreshExactCommittedLease(
				state, owner, entry, landing, "MOVE", 200L, 220L));
		assertEquals(original, state.claim(owner));
		assertTrue(CrossedTerrainCoordinator.refreshExactCommittedLease(
				state, owner, entry, landing, "DROP_DOWN", 200L, 220L));
		assertEquals(200L, state.claim(owner).expiresAt());
		assertEquals(capturedGroup, state.claim(owner).group());
		assertNull(state.route(owner));
		assertTrue(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, entry, landing, "DROP_DOWN", 199L));
		assertFalse(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, entry, landing, "DROP_DOWN", 200L));
		assertFalse(CrossedTerrainCoordinator.ownsExactCommittedLease(
				state, owner, entry, landing.up(), "DROP_DOWN", 199L));
	}

	@Test
	void activeRouteCleanupScansDimensionsButPreservesCompletedLeases() {
		CrossedTerrainCoordinator.ServerState state = new CrossedTerrainCoordinator.ServerState();
		CrossedTerrainCoordinator.DimensionState overworld = state.dimension(World.OVERWORLD);
		CrossedTerrainCoordinator.DimensionState nether = state.dimension(World.NETHER);
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos active = new BlockPos(4, 64, 0);
		overworld.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				owner,
				active.add(20, 0, 0),
				null,
				active,
				active.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				overworld.nextRouteSequence()));
		List<BlockPos> completedCells = List.of(new BlockPos(10, 63, 0), new BlockPos(11, 63, 0));
		nether.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.NETHER,
				group,
				owner,
				new BlockPos(30, 64, 0),
				null,
				completedCells.get(1),
				completedCells.get(0),
				"COMPLETED",
				6.0D,
				completedCells,
				completedCells,
				100L,
				nether.nextRouteSequence()));

		state.removeActiveRoutes(owner);

		assertNull(overworld.route(owner));
		assertNotNull(nether.route(owner));
	}

	@Test
	void reconciliationPreservesCompletedRoutesAcrossDimensionAndGroupChanges() {
		CrossedTerrainCoordinator.ServerState state = new CrossedTerrainCoordinator.ServerState();
		CrossedTerrainCoordinator.DimensionState overworld = state.dimension(World.OVERWORLD);
		CrossedTerrainCoordinator.DimensionState nether = state.dimension(World.NETHER);
		UUID owner = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity oldCrew = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.GroupIdentity newRaid = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.RAID,
				UUID.randomUUID());
		List<BlockPos> completedCells = List.of(new BlockPos(0, 63, 0), new BlockPos(1, 63, 0));
		overworld.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				oldCrew,
				owner,
				new BlockPos(20, 64, 0),
				null,
				completedCells.get(1),
				completedCells.get(0),
				"COMPLETED",
				6.0D,
				completedCells,
				completedCells,
				100L,
				overworld.nextRouteSequence()));
		BlockPos active = new BlockPos(40, 64, 0);
		nether.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.NETHER,
				newRaid,
				owner,
				active.add(20, 0, 0),
				null,
				active,
				active.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				nether.nextRouteSequence()));

		state.reconcileRoutes(owner, World.NETHER, newRaid);

		assertNotNull(overworld.route(owner));
		assertNotNull(nether.route(owner));
	}

	@Test
	void dimensionWideRouteIndexFindsDifferentGroupsAndUngroupedOwners() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		UUID far = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity crew = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.GroupIdentity owner = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.OWNER,
				second);

		state.putRoute(route(state, World.OVERWORLD, crew, first, 0));
		state.putRoute(route(state, World.OVERWORLD, owner, second, 3));
		state.putRoute(route(
				state,
				World.OVERWORLD,
				new CrossedTerrainCoordinator.GroupIdentity(
						CrossedTerrainCoordinator.GroupKind.OWNER,
						far),
				far,
				80));

		Set<UUID> nearby = state.routesNearAny(
				UUID.randomUUID(),
				new BlockPos(1, 64, 0),
				new BlockPos(0, 64, 0),
				8).stream().map(CrossedTerrainCoordinator.RouteLease::owner).collect(java.util.stream.Collectors.toSet());
		assertEquals(Set.of(first, second), nearby);
	}

	@Test
	void sameOrganizedScopeSuppressesPushWhileEitherMemberIsDoingTerrainWork() {
		UUID crew = UUID.randomUUID();

		assertTrue(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, null, crew, true,
				null, null, crew, false));
		assertTrue(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, null, crew, false,
				null, null, crew, true));
	}

	@Test
	void ordinaryMovementAndUnrelatedGroupsKeepVanillaPushes() {
		UUID crew = UUID.randomUUID();

		assertFalse(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, null, crew, false,
				null, null, crew, false));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, null, crew, true,
				null, null, UUID.randomUUID(), true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, null, null, true,
				null, null, null, true));
	}

	@Test
	void independentPartiesProtectTheBuilderForTheSameLiveObjectiveOnlyDuringModification() {
		UUID target = UUID.randomUUID();

		assertTrue(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
				target, true, target, false));
		assertTrue(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
				target, false, target, true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
				target, false, target, false));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
				target, true, UUID.randomUUID(), true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
				null, true, null, true));
	}

	@Test
	void broaderRaidOrPartyScopeTakesPrecedenceOverCrewIdentity() {
		UUID crew = UUID.randomUUID();
		UUID raid = UUID.randomUUID();
		UUID party = UUID.randomUUID();

		assertFalse(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				raid, null, crew, true,
				null, null, crew, true));
		assertTrue(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				raid, null, UUID.randomUUID(), true,
				raid, UUID.randomUUID(), crew, false));
		assertTrue(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				null, party, UUID.randomUUID(), false,
				null, party, crew, true));
	}

	@Test
	void existingOwnerRouteDoesNotBypassANewerSameGroupConflict() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());

		state.putRoute(route(state, World.OVERWORLD, group, owner, 0));
		state.putRoute(route(state, World.OVERWORLD, group, other, 12));

		assertFalse(CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				group,
				owner,
				new BlockPos(13, 64, 0),
				new BlockPos(14, 64, 0),
				new BlockPos(30, 64, 0),
				null,
				"PLACE_STEP",
				6.0D,
				36.0D,
				false,
				20L));
		assertEquals(new BlockPos(0, 64, 0), state.route(owner).actionBlock());
	}

	@Test
	void followersYieldAcrossACompletedConstructionStageButTheOwnerDoesNot() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID routeOwner = UUID.randomUUID();
		UUID follower = UUID.randomUUID();
		UUID target = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.HUNTING_PARTY,
				UUID.randomUUID());
		BlockPos action = new BlockPos(8, 64, 0);
		BlockPos originalObjective = new BlockPos(20, 64, 0);

		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				routeOwner,
				originalObjective,
				target,
				action,
				action.add(-1, 0, 0),
				"COMPLETED",
				6.0D,
				List.of(action.add(-2, 0, 0), action.add(-1, 0, 0), action),
				List.of(action.add(-2, 0, 0), action.add(-1, 0, 0), action),
				100L,
				state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state,
				follower,
				new BlockPos(5, 64, 0),
				new BlockPos(80, 64, 0),
				target));
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state,
				routeOwner,
				action,
				new BlockPos(80, 64, 0),
				target));
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state,
				UUID.randomUUID(),
				new BlockPos(5, 64, 0),
				new BlockPos(80, 64, 0),
				target),
				"a different party pursuing the same target must not enter the owned corridor");
	}

	@Test
	void completedSingleSupportDoesNotStarveRemoteIndependentBuilderForSameMovingPlayer() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID(), follower = UUID.randomUUID(), target = UUID.randomUUID();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.HUNTING_PARTY, UUID.randomUUID());
		BlockPos objective = new BlockPos(55, 84, 0);
		BlockPos support = new BlockPos(17, 77, -6);
		BlockPos adjacent = support.add(4, 0, 0);
		BlockPos remote = support.add(16, 0, 0);
		// The old active corridor radius may be retained in a completed lease;
		// one real committed support cannot own an unrelated wall 18 blocks away.
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, objective, target, support, support.up(),
				"COMPLETED", 22.0D, List.of(support), List.of(support),
				100L, state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, adjacent, objective, target),
				"the paid support footprint still protects nearby followers without a certified route");
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, adjacent, objective, target,
				List.of(support.add(-2, 0, 0), support.add(-1, 0, 0), support)),
				"an independently certified natural path may reuse real completed supports");
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, adjacent, objective, target, List.of()),
				"empty evidence never bypasses a completed construction footprint");
		state.putClaim(new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD, support, support.up(), objective, target,
				"PILLAR_UP", group, owner, 120L, state.nextClaimSequence()));
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, adjacent, objective, target,
				List.of(support.add(-1, 0, 0), support)),
				"a LIVE exact mutation claim must still protect its cells even during completed-route handoff");
		state.removeClaim(owner);
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, support.add(6, 0, 0), objective, target),
				"the last cell within a completed route's six-block footprint stays protected");
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, support.add(7, 0, 0), objective, target),
				"a cell beyond the completed six-block footprint may plan independently");
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, remote, objective, target),
				"a finished isolated support must not starve a separate cliff flank");
		assertFalse(CrossedTerrainCoordinator.acquireRouteLease(
				state, World.OVERWORLD, group, follower, adjacent, adjacent.up(),
				objective, target, "PILLAR_UP", 22.0D, 36.0D, false, 20L),
				"nearby new modification must still respect the existing paid footprint");
		assertTrue(CrossedTerrainCoordinator.acquireRouteLease(
				state, World.OVERWORLD, group, follower, remote, remote.up(),
				objective, target, "PILLAR_UP", 22.0D, 36.0D, false, 20L),
				"remote independent construction should be admitted after its own fresh failed probe");
		assertEquals(support, state.route(owner).actionBlock());
		assertEquals(remote, state.route(follower).actionBlock());
	}

	@Test
	void activeBuilderCorridorStillProtectsRemoteApproachFromParallelModification() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID(), follower = UUID.randomUUID(), target = UUID.randomUUID();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.HUNTING_PARTY, UUID.randomUUID());
		BlockPos objective = new BlockPos(55, 84, 0);
		BlockPos support = new BlockPos(17, 77, -6);
		BlockPos remote = support.add(16, 0, 0);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, owner, objective, target, support, support.up(),
				"PILLAR_UP", 22.0D, 100L, state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, remote, objective, target),
				"unfinished construction still needs its full approach corridor");
		assertFalse(CrossedTerrainCoordinator.acquireRouteLease(
				state, World.OVERWORLD, group, follower, remote, remote.up(),
				objective, target, "PILLAR_UP", 22.0D, 36.0D, false, 20L));
	}

	@Test
	void activeStairLeaseDoesNotBlockCertifiedIndependentSideRoute() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID builder = UUID.randomUUID(), follower = UUID.randomUUID(), target = UUID.randomUUID();
		var group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.HUNTING_PARTY, UUID.randomUUID());
		BlockPos action = new BlockPos(17, 77, -1);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD, group, builder, new BlockPos(55, 84, 0),
				target, action, action.up(), "PILLAR_UP", 16.0D,
				100L, state.nextRouteSequence()));
		List<BlockPos> side = List.of(
				new BlockPos(17, 77, -9), new BlockPos(17, 77, -10),
				new BlockPos(20, 77, -13), new BlockPos(33, 77, -16));
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target));
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target, side),
				"safe detour does not enter the active stair corridor");
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target,
				List.of(new BlockPos(17, 77, -9), new BlockPos(17, 77, -2))),
				"path entering builder footprint must yield");
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target,
				List.of(new BlockPos(17, 77, -9), new BlockPos(17, 77, -7),
						new BlockPos(17, 77, -5))),
				"active builder approach lane remains protected even before the first mutation");
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target,
				List.of(new BlockPos(17, 77, -9), new BlockPos(19, 77, -11),
						new BlockPos(22, 77, -13))),
				"moving away on a side route is independent of the reserved approach lane");
		assertTrue(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, follower, side.get(0), new BlockPos(55, 84, 0), target, List.of()),
				"empty route evidence fails closed");
		assertFalse(CrossedTerrainCoordinator.shouldYieldToSharedRoute(
				state, builder, action, new BlockPos(55, 84, 0), target, List.of(action)),
				"an owner cannot conflict with its own lease");
	}

	@Test
	void cooperativeBreakHelperReceivesARefreshableIndependentLease() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID original = UUID.randomUUID();
		UUID helper = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos action = new BlockPos(10, 64, 0);

		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				original,
				action.add(10, 0, 0),
				null,
				action,
				action.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				group,
				helper,
				action,
				action.add(1, 0, 0),
				action.add(10, 0, 0),
				null,
				"BREAK",
				6.0D,
				36.0D,
				true,
				20L));
		assertNotNull(state.route(helper));

		state.removeRoute(original);
		assertEquals(
				Set.of(helper),
				state.routesNearAny(UUID.randomUUID(), action, action.add(1, 0, 0), 6)
						.stream()
						.map(CrossedTerrainCoordinator.RouteLease::owner)
						.collect(java.util.stream.Collectors.toSet()));
	}

	@Test
	void routeRadiusConflictIsSymmetricAcrossAcquisitionOrder() {
		CrossedTerrainCoordinator.GroupIdentity firstGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.GroupIdentity secondGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos objective = new BlockPos(40, 64, 0);

		assertFalse(canAcquireSecondRoute(firstGroup, secondGroup, objective, 6.0D, 22.0D));
		assertFalse(canAcquireSecondRoute(firstGroup, secondGroup, objective, 22.0D, 6.0D));
	}

	@Test
	void crowdYieldSuppressesOnlySameObjectivePushesAtUnsafeConstrictedEdges() {
		UUID target = UUID.randomUUID();
		assertTrue(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, true, true, target, true, false, false));
		assertTrue(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, false, false, target, true, true, true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, false, true, target, true, false, true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, true, true, target, false, false, true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, true, true, UUID.randomUUID(), true, false, true));
		assertFalse(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
				target, true, true, false, target, true, false, false));
	}

	@Test
	void crowdPushPrecheckPreservesAllNecessaryConditionsBeforeTerrainQueries() {
		UUID first = UUID.randomUUID();
		UUID unrelated = UUID.randomUUID();
		UUID[] objectives = {null, first, unrelated};
		for (UUID firstObjective : objectives) {
			for (UUID secondObjective : objectives) {
				for (int flags = 0; flags < 16; flags++) {
					boolean firstYield = (flags & 1) != 0;
					boolean secondYield = (flags & 2) != 0;
					boolean firstTerrain = (flags & 4) != 0;
					boolean secondTerrain = (flags & 8) != 0;
					boolean wouldQueryTerrain = firstTerrain || secondTerrain
							|| CrossedTerrainCoordinator.couldSuppressCrowdPassagePush(
									firstObjective, firstYield, secondObjective, secondYield);
					if (!wouldQueryTerrain) {
						// For every possible real geometry, the old three suppressors
						// would be false; skipping their block queries is equivalent.
						for (boolean constricted : new boolean[] {false, true}) {
							for (boolean unsafe : new boolean[] {false, true}) {
								assertFalse(CrossedTerrainCoordinator.shouldSuppressCrowdPassagePush(
										firstObjective, constricted, firstYield, unsafe,
										secondObjective, constricted, secondYield, unsafe));
							}
						}
						assertFalse(CrossedTerrainCoordinator.shouldSuppressSharedObjectiveTerrainPush(
								firstObjective, firstTerrain, secondObjective, secondTerrain));
						assertFalse(CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
								first, first, first, firstTerrain,
								first, first, first, secondTerrain));
					}
				}
			}
		}
	}

	@Test
	void unfinishedRouteOwnerPreemptsOnlyStaleMoveClaimsForTheSameObjective() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID owner = UUID.randomUUID();
		UUID follower = UUID.randomUUID();
		UUID target = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity ownerGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.GroupIdentity followerGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos objective = new BlockPos(30, 64, 0);
		BlockPos action = new BlockPos(8, 63, 0);
		CrossedTerrainCoordinator.RouteLease route = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				ownerGroup,
				owner,
				objective,
				target,
				action,
				action.up(),
				"PLACE_BRIDGE",
				6.0D,
				100L,
				state.nextRouteSequence());
		CrossedTerrainCoordinator.TerrainClaim staleMove = new CrossedTerrainCoordinator.TerrainClaim(
				World.OVERWORLD,
				action.up(),
				action.up(),
				objective,
				target,
				"MOVE",
				followerGroup,
				follower,
				100L,
				0L);

		assertTrue(CrossedTerrainCoordinator.shouldActiveRoutePreemptMoveClaim(
				route, owner, objective, target, staleMove));
		assertFalse(CrossedTerrainCoordinator.shouldActiveRoutePreemptMoveClaim(
				route,
				owner,
				objective,
				target,
				new CrossedTerrainCoordinator.TerrainClaim(
						World.OVERWORLD,
						action.up(),
						action.up(),
						objective.add(1, 0, 0),
						UUID.randomUUID(),
						"MOVE",
						followerGroup,
						follower,
						100L,
						1L)));
		assertFalse(CrossedTerrainCoordinator.shouldActiveRoutePreemptMoveClaim(
				route,
				owner,
				objective,
				target,
				new CrossedTerrainCoordinator.TerrainClaim(
						World.OVERWORLD,
						action,
						action.up(),
						objective,
						target,
						"PLACE_BRIDGE",
						followerGroup,
						follower,
						100L,
						1L)));
		assertFalse(CrossedTerrainCoordinator.shouldActiveRoutePreemptMoveClaim(
				route, owner, new BlockPos(300, 64, 0), UUID.randomUUID(), staleMove));
	}

	@Test
	void stableObjectiveTokenSerializesAMovingObjectiveBeyondPositionFallback() {
		UUID token = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity firstGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.RouteLease route = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				firstGroup,
				UUID.randomUUID(),
				new BlockPos(0, 64, 0),
				token,
				new BlockPos(10, 64, 0),
				new BlockPos(9, 64, 0),
				"BREAK",
				6.0D,
				100L,
				0L);

		assertTrue(CrossedTerrainCoordinator.routesShareObjective(
				route,
				new BlockPos(100, 64, 0),
				token));
		assertFalse(CrossedTerrainCoordinator.routesShareObjective(
				route,
				new BlockPos(100, 64, 0),
				UUID.randomUUID()));
	}

	@Test
	void tokenedObjectivesNeverFallBackToNearbyPositionMatching() {
		UUID routeToken = UUID.randomUUID();
		UUID differentTarget = UUID.randomUUID();
		BlockPos objective = new BlockPos(0, 64, 0);
		CrossedTerrainCoordinator.GroupIdentity group = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.RouteLease tokenedRoute = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				UUID.randomUUID(),
				objective,
				routeToken,
				new BlockPos(10, 64, 0),
				new BlockPos(9, 64, 0),
				"BREAK",
				6.0D,
				100L,
				0L);
		CrossedTerrainCoordinator.RouteLease tokenlessRoute = new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				group,
				UUID.randomUUID(),
				objective,
				new BlockPos(10, 64, 0),
				new BlockPos(9, 64, 0),
				"BREAK",
				100L,
				1L);

		BlockPos nearby = objective.add(1, 0, 0);
		assertFalse(CrossedTerrainCoordinator.routesShareObjective(tokenedRoute, nearby, differentTarget));
		assertFalse(CrossedTerrainCoordinator.routesShareObjective(tokenedRoute, nearby, null));
		assertFalse(CrossedTerrainCoordinator.routesShareObjective(tokenlessRoute, nearby, differentTarget));
		assertTrue(CrossedTerrainCoordinator.routesShareObjective(tokenlessRoute, nearby, null));
	}

	@Test
	void refreshReleasesARouteWhenDifferentGroupTokenlessObjectivesConverge() {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		CrossedTerrainCoordinator.GroupIdentity firstGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		CrossedTerrainCoordinator.GroupIdentity secondGroup = new CrossedTerrainCoordinator.GroupIdentity(
				CrossedTerrainCoordinator.GroupKind.CREW,
				UUID.randomUUID());
		BlockPos firstObjective = new BlockPos(0, 64, 0);
		BlockPos secondObjective = new BlockPos(100, 64, 0);
		BlockPos firstAction = new BlockPos(20, 64, 0);
		BlockPos secondAction = new BlockPos(22, 64, 0);

		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
					firstGroup,
					first,
					firstObjective,
					null,
				firstAction,
				firstAction.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				state.nextRouteSequence()));
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
					secondGroup,
					second,
					secondObjective,
					null,
				secondAction,
				secondAction.add(-1, 0, 0),
				"BREAK",
				6.0D,
				100L,
				state.nextRouteSequence()));

		assertTrue(CrossedTerrainCoordinator.refreshRouteLease(
				state,
					first,
					firstGroup,
					firstObjective,
					null,
				true,
				140L));
		assertFalse(CrossedTerrainCoordinator.refreshRouteLease(
				state,
					first,
					firstGroup,
					secondObjective,
					null,
				true,
				160L));
		assertNull(state.route(first));
		assertNotNull(state.route(second));
	}

	private static boolean acquireNearCompletedRoute(
			CrossedTerrainCoordinator.DimensionState state,
			CrossedTerrainCoordinator.GroupIdentity group,
			BlockPos objective,
			int x) {
		BlockPos action = new BlockPos(x, 63, 1);
		return CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				group,
				UUID.randomUUID(),
				action,
				action.up(),
				objective,
				null,
				"PLACE_BRIDGE",
				6.0D,
				36.0D,
				false,
				20L);
	}

	private static boolean canAcquireSecondRoute(
			CrossedTerrainCoordinator.GroupIdentity firstGroup,
			CrossedTerrainCoordinator.GroupIdentity secondGroup,
			BlockPos objective,
			double firstRadius,
			double secondRadius) {
		CrossedTerrainCoordinator.DimensionState state = new CrossedTerrainCoordinator.DimensionState();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		BlockPos firstAction = new BlockPos(0, 64, 0);
		state.putRoute(new CrossedTerrainCoordinator.RouteLease(
				World.OVERWORLD,
				firstGroup,
				first,
				objective,
				null,
				firstAction,
				firstAction.add(-1, 0, 0),
				"BREAK",
				firstRadius,
				100L,
				state.nextRouteSequence()));
		BlockPos secondAction = new BlockPos(10, 64, 0);
		return CrossedTerrainCoordinator.acquireRouteLease(
				state,
				World.OVERWORLD,
				secondGroup,
				second,
				secondAction,
				secondAction.add(-1, 0, 0),
				objective,
				null,
				"PLACE_STEP",
				secondRadius,
				36.0D,
				false,
				20L);
	}

	private static CrossedTerrainCoordinator.RouteLease route(
			CrossedTerrainCoordinator.DimensionState dimensionState,
			RegistryKey<World> dimension,
			CrossedTerrainCoordinator.GroupIdentity group,
			UUID owner,
			int x) {
		BlockPos action = new BlockPos(x, 64, 0);
		return new CrossedTerrainCoordinator.RouteLease(
				dimension,
				group,
				owner,
				action.add(10, 0, 0),
				action,
				action.add(-1, 0, 0),
				"BREAK",
				100,
				dimensionState.nextRouteSequence());
	}
}
