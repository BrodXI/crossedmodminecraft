package com.branrod.crossednomad.raid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.CrossedArchetype;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class CrossedRaidTest {
	@Test
	void namedRaidFactionSurvivesSaveAndOldMixedRaidsRemainLoadable() {
		CrossedRaid legacy = raidAt(1234L);
		assertEquals("LEGACY_MIXED", CrossedRaid.fromNbt(legacy.writeNbt()).getFactionLabel());
		CrossedRaid named = new CrossedRaid(legacy.getId(), legacy.getTarget(),
				CrossedRaid.Tier.LARGE, CrossedArchetype.NAMED_CREW,
				legacy.getMemberUuids(), legacy.getLeaderUuid(), legacy.getStartedTick());
		NbtCompound persisted = named.writeNbt();
		assertEquals("NAMED_CREW", persisted.getString("Faction"));
		assertEquals(CrossedArchetype.NAMED_CREW, CrossedRaid.fromNbt(persisted).getFaction());
	}

	@Test
	void configuredTerrainGraceCoversSlowBreaksButKeepsAnAbsoluteCap() {
		int grace = CrossedRaidManager.getRaidTerrainAccessGraceTicks();

		assertTrue(grace >= 4200);
		assertTrue(grace <= 4800);
	}

	@Test
	void repeatedTerrainPlansCannotRefreshOneProgressEpochForever() {
		CrossedRaid raid = raidAt(0L);
		raid.recordClosestDistance(10000.0D, 10L);

		raid.observeTerrainAccess(true, 100L, 500L);
		assertEquals(600L, raid.getTerrainAccessGraceUntil());

		raid.observeTerrainAccess(true, 400L, 500L);
		raid.observeTerrainAccess(false, 500L, 500L);
		raid.observeTerrainAccess(true, 590L, 500L);
		assertEquals(600L, raid.getTerrainAccessGraceUntil());
		assertTrue(raid.hasTerrainAccessGrace(600L));
		assertFalse(raid.hasTerrainAccessGrace(601L));
	}

	@Test
	void realApproachProgressAuthorizesOneNewGracePeriod() {
		CrossedRaid raid = raidAt(0L);
		raid.recordClosestDistance(10000.0D, 10L);
		raid.observeTerrainAccess(true, 100L, 500L);

		raid.recordClosestDistance(9900.0D, 550L);
		raid.observeTerrainAccess(true, 560L, 500L);

		assertEquals(1060L, raid.getTerrainAccessGraceUntil());
		assertTrue(raid.hasTerrainAccessGrace(1000L));
	}

	@Test
	void terrainGracePersistsAcrossRaidSaveAndReload() {
		CrossedRaid raid = raidAt(0L);
		raid.recordClosestDistance(10000.0D, 10L);
		raid.observeTerrainAccess(true, 100L, 500L);

		CrossedRaid restored = CrossedRaid.fromNbt(raid.writeNbt());

		assertNotNull(restored);
		assertEquals(600L, restored.getTerrainAccessGraceUntil());
		restored.observeTerrainAccess(true, 300L, 500L);
		assertEquals(600L, restored.getTerrainAccessGraceUntil());
	}

	@Test
	void unloadedMembersDoNotMasqueradeAsDeaths() {
		CrossedRaid raid = raidAt(0L);

		assertEquals(3, raid.getConfirmedAliveMemberCount());
		assertFalse(CrossedRaidManager.shouldEndForConfirmedDeaths(raid, 1000L));

		assertTrue(raid.markMemberDead(raid.getMemberUuids().get(0)));
		assertFalse(CrossedRaidManager.shouldEndForConfirmedDeaths(raid, 1000L));
		assertTrue(raid.markMemberDead(raid.getMemberUuids().get(1)));
		assertTrue(CrossedRaidManager.shouldEndForConfirmedDeaths(raid, 1000L));
	}

	@Test
	void confirmedDeathsPersistAndIgnoreForeignUuids() {
		CrossedRaid raid = raidAt(100L);
		UUID deadMember = raid.getMemberUuids().get(0);

		assertFalse(raid.markMemberDead(UUID.randomUUID()));
		assertTrue(raid.markMemberDead(deadMember));
		assertFalse(raid.markMemberDead(deadMember));

		CrossedRaid restored = CrossedRaid.fromNbt(raid.writeNbt());
		assertNotNull(restored);
		assertEquals(2, restored.getConfirmedAliveMemberCount());
		assertFalse(restored.markMemberDead(deadMember));
	}

	@Test
	void missingOlderGraceDataDefaultsToNoGrace() {
		NbtCompound oldNbt = raidAt(0L).writeNbt();
		oldNbt.remove("TerrainAccessGraceProgressTick");
		oldNbt.remove("TerrainAccessGraceUntil");

		CrossedRaid restored = CrossedRaid.fromNbt(oldNbt);

		assertNotNull(restored);
		assertFalse(restored.hasTerrainAccessGrace(0L));
	}

	@Test
	void missingOlderLifecycleDataDefaultsToRaidStartEpoch() {
		long startedTick = 125_000L;
		NbtCompound oldNbt = raidAt(startedTick).writeNbt();
		oldNbt.remove("StateStartedTick");
		oldNbt.remove("LastProgressTick");
		oldNbt.remove("LastTargetSeenTick");
		oldNbt.remove("LastNearbyPlayerTick");
		oldNbt.remove("LastLoadedMemberTick");
		oldNbt.remove("LastAliveMemberCount");

		CrossedRaid restored = CrossedRaid.fromNbt(oldNbt);

		assertNotNull(restored);
		assertEquals(startedTick, restored.getStateStartedTick());
		assertEquals(startedTick, restored.getLastProgressTick());
		assertEquals(startedTick, restored.getLastTargetSeenTick());
		assertEquals(startedTick, restored.getLastNearbyPlayerTick());
		assertEquals(startedTick, restored.getLastLoadedMemberTick());
		assertEquals(restored.getInitialMemberCount(), restored.getLastAliveMemberCount());
	}

	@Test
	void malformedLoadedAliveCountIsClampedToSavedMembership() {
		NbtCompound malformed = raidAt(500L).writeNbt();
		malformed.putInt("LastAliveMemberCount", Integer.MAX_VALUE);

		CrossedRaid restored = CrossedRaid.fromNbt(malformed);

		assertNotNull(restored);
		assertEquals(restored.getInitialMemberCount(), restored.getLastAliveMemberCount());
	}

	@Test
	void onlyNonTerminalRaidsWithSavedMembersAreRestoredAsActive() {
		CrossedRaid active = raidAt(100L);
		assertTrue(CrossedRaidManager.shouldRestoreActiveRaid(active));

		active.end("test complete", 200L);
		assertFalse(CrossedRaidManager.shouldRestoreActiveRaid(active));

		CrossedRaid empty = new CrossedRaid(
				UUID.randomUUID(),
				active.getTarget(),
				CrossedRaid.Tier.SMALL,
				List.of(),
				null,
				100L);
		assertFalse(CrossedRaidManager.shouldRestoreActiveRaid(empty));
		assertFalse(CrossedRaidManager.shouldRestoreActiveRaid(null));
	}

	@Test
	void graceAdditionSaturatesAtLongMaximum() {
		CrossedRaid raid = raidAt(Long.MAX_VALUE - 20L);
		raid.recordClosestDistance(10000.0D, Long.MAX_VALUE - 10L);

		raid.observeTerrainAccess(true, Long.MAX_VALUE - 2L, 500L);

		assertEquals(Long.MAX_VALUE, raid.getTerrainAccessGraceUntil());
	}

	private static CrossedRaid raidAt(long startedTick) {
		RegistryKey<World> world = RegistryKey.of(
				RegistryKeys.WORLD,
				Identifier.of("crossed_nomad", "watchdog_test"));
		CrossedRaidTarget target = new CrossedRaidTarget(
				world,
				new BlockPos(100, 64, 100),
				CrossedRaidTarget.Source.DEBUG,
				100.0D,
				100.0D);
		return new CrossedRaid(
				UUID.randomUUID(),
				target,
				CrossedRaid.Tier.MEDIUM,
				List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()),
				null,
				startedTick);
	}
}
