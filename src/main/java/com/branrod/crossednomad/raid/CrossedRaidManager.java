package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedSpawnHelper;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

public final class CrossedRaidManager {
	private static final String STATE_KEY = "crossed_nomad_raids";
	private static final int RAID_UPDATE_INTERVAL_TICKS = 100;
	private static final int RAID_EVALUATION_INTERVAL_TICKS = 1200;
	private static final int AREA_COOLDOWN_RADIUS = 4;
	private static final int ACTIVE_RAID_EXCLUSION_RADIUS = 192;
	private static final int RAID_TARGET_REACHED_DISTANCE_SQUARED = 18 * 18;
	private static final int RAID_PLAYER_KEEPALIVE_DISTANCE_SQUARED = 192 * 192;
	private static final int RAID_UNREACHABLE_TICKS = 2400;
	private static final int RAID_PLAYER_ABSENT_TICKS = 2400;
	private static final int RAID_SEARCH_WITHOUT_TARGET_TICKS = 1200;
	private static final int RAID_DEATH_GRACE_TICKS = 400;
	private static final int RAID_TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS = 400;
	private static final int RAID_TERRAIN_TRANSITION_ALLOWANCE_TICKS = 40;
	private static final int RAID_TERRAIN_BREAK_ACTION_ALLOWANCE_TICKS = 4200;
	private static final int RAID_TERRAIN_GRACE_ABSOLUTE_CAP_TICKS = 4800;
	private static final Map<UUID, CrossedRaid> ACTIVE_RAIDS = new HashMap<>();
	private static boolean registered;

	private CrossedRaidManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof AbstractCrossedEntity crossed) {
				recordConfirmedRaiderDeath(crossed);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(CrossedRaidManager::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(CrossedRaidManager::loadActiveRaids);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	private static void recordConfirmedRaiderDeath(AbstractCrossedEntity crossed) {
		UUID raidId = crossed.getActiveRaidId();
		CrossedRaid raid = raidId == null ? null : ACTIVE_RAIDS.get(raidId);
		if (raid == null || !raid.markMemberDead(crossed.getUuid())) {
			return;
		}

		if (crossed.getWorld() instanceof ServerWorld world) {
			RaidCooldownState state = getState(world.getServer());
			state.putActiveRaid(raid);
			state.markDirty();
		}
	}

	public static void clear() {
		ACTIVE_RAIDS.clear();
	}

	public static boolean isRaidActive(UUID raidId) {
		return raidId != null && ACTIVE_RAIDS.containsKey(raidId);
	}

	public static boolean isRaidAssignmentActive(UUID raidId, UUID memberUuid, RegistryKey<World> dimension) {
		CrossedRaid raid = raidId == null ? null : ACTIVE_RAIDS.get(raidId);
		return raid != null
				&& raid.getState() != CrossedRaidState.ENDING
				&& memberUuid != null
				&& raid.getMemberUuids().contains(memberUuid)
				&& dimension != null
				&& dimension.equals(raid.getTarget().dimension());
	}

	static boolean shouldRestoreActiveRaid(CrossedRaid raid) {
		return raid != null
				&& raid.getState() != CrossedRaidState.ENDING
				&& !raid.getMemberUuids().isEmpty();
	}

	public static int spawnDebugRaid(ServerPlayerEntity player) {
		return trySpawnForPlayer(player, true);
	}

	public static int stopNearestRaid(ServerPlayerEntity player) {
		Optional<CrossedRaid> raid = findNearestRaid(player, 256);

		if (raid.isEmpty()) {
			return 0;
		}

		ServerWorld world = player.getServerWorld();
		finishRaid(world, raid.get(), "stopped by command", world.getTime());
		ACTIVE_RAIDS.remove(raid.get().getId());
		RaidCooldownState state = getState(player.getServer());
		state.removeActiveRaid(raid.get().getId());
		state.markDirty();
		return 1;
	}

	public static String getCooldownText(ServerPlayerEntity player) {
		RaidCooldownState state = getState(player.getServer());
		long worldTime = player.getWorld().getTime();
		RaidChunkKey key = RaidChunkKey.from(player.getServerWorld(), player.getBlockPos());
		long areaRemaining = state.getAreaCooldownRemaining(key, worldTime);
		long playerRemaining = state.getPlayerCooldownRemaining(player.getUuid(), worldTime);

		if (areaRemaining <= 0L && playerRemaining <= 0L) {
			return "ready";
		}

		return "area " + formatTicks(areaRemaining) + ", player " + formatTicks(playerRemaining);
	}

	public static Optional<String> getNearbyRaidPressureLine(ServerPlayerEntity player) {
		return findNearestRaid(player, 192).map(raid -> "Nearby raid: "
				+ raid.getState()
				+ " "
				+ raid.getTier()
				+ " at "
				+ raid.getTarget().center().toShortString()
				+ " | alive "
				+ raid.getLastAliveMemberCount()
				+ "/"
				+ raid.getInitialMemberCount());
	}

	public static List<String> getNearestOverlayLines(ServerPlayerEntity player, int rangeBlocks) {
		Optional<CrossedRaid> nearest = findNearestRaid(player, rangeBlocks);

		if (nearest.isEmpty()) {
			return List.of("Raid: none in " + rangeBlocks + " | cd " + getCooldownText(player));
		}

		CrossedRaid raid = nearest.get();
		BlockPos center = raid.getTarget().center();
		int distance = (int) Math.sqrt(center.getSquaredDistance(player.getBlockPos()));
		return List.of(
				"Raid: " + raid.getTier() + " " + raid.getState() + " | alive " + raid.getLastAliveMemberCount() + "/" + raid.getInitialMemberCount() + " | d " + distance,
				"Raid target: " + center.toShortString() + " | " + raid.getTarget().source().getLabel());
	}

	public static List<String> getNearestDebugLines(ServerPlayerEntity player, int rangeBlocks) {
		Optional<CrossedRaid> nearest = findNearestRaid(player, rangeBlocks);
		List<String> lines = new ArrayList<>();
		lines.add("Crossed raid status");

		if (nearest.isEmpty()) {
			lines.add("No active raid within " + rangeBlocks + " blocks.");
			lines.add("Raid cooldown: " + getCooldownText(player));
			return lines;
		}

		CrossedRaid raid = nearest.get();
		BlockPos center = raid.getTarget().center();
		int distance = (int) Math.sqrt(center.getSquaredDistance(player.getBlockPos()));
		lines.add("Raid: " + shortUuid(raid.getId()) + " | State: " + raid.getState() + " | Tier: " + raid.getTier());
		lines.add("Target: " + center.toShortString() + " | Source: " + raid.getTarget().source().getLabel() + " | Distance: " + distance);
		lines.add("Pressure: Heat " + format(raid.getTarget().heat()) + " | Disturbance " + format(raid.getTarget().disturbance()));
		lines.add("Raiders loaded: " + raid.getLastAliveMemberCount() + "/" + raid.getInitialMemberCount() + " | Leader: " + (raid.hasLeader() ? shortUuid(raid.getLeaderUuid()) : "none"));
		lines.add("Age: " + formatTicks(player.getWorld().getTime() - raid.getStartedTick()) + " | Cooldown: " + getCooldownText(player));
		lines.add("Last end reason: " + raid.getEndReason());
		return lines;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % RAID_UPDATE_INTERVAL_TICKS == 0) {
			updateActiveRaids(server);
		}

		if (server.getTicks() % RAID_EVALUATION_INTERVAL_TICKS != 0) {
			return;
		}

		RaidCooldownState state = getState(server);

		if (state.removeExpired(server.getOverworld().getTime())) {
			state.markDirty();
		}

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (!player.isSpectator() && PressureSettings.areRaidsEnabled()) {
				trySpawnForPlayer(player, false);
			}
		}
	}

	private static int trySpawnForPlayer(ServerPlayerEntity player, boolean forced) {
		ServerWorld world = player.getServerWorld();

		if (!canSpawnRaids(world) || ACTIVE_RAIDS.size() >= PressureSettings.getRaidMaxActive()) {
			return 0;
		}

		RaidCooldownState state = getState(player.getServer());
		long worldTime = world.getTime();
		Optional<TargetCandidate> candidate = forced ? getDebugTarget(player) : findRaidTarget(player);

		if (candidate.isEmpty()) {
			return 0;
		}

		CrossedRaidTarget target = candidate.get().target();
		CrossedRaid.Tier tier = forced && candidate.get().tier() == null ? CrossedRaid.Tier.MEDIUM : candidate.get().tier();

		if (tier == null) {
			return 0;
		}

		RaidChunkKey targetKey = RaidChunkKey.from(world, target.center());

		if (!forced) {
			long areaCooldown = state.getAreaCooldownRemaining(targetKey, worldTime);
			long playerCooldown = state.getPlayerCooldownRemaining(player.getUuid(), worldTime);

			if (areaCooldown > 0L || playerCooldown > 0L || hasActiveRaidNear(world, target.center(), ACTIVE_RAID_EXCLUSION_RADIUS)) {
				return 0;
			}

			if (world.getRandom().nextDouble() > getSpawnChance(tier, target.heat(), target.disturbance())) {
				return 0;
			}
		}

		Optional<BlockPos> spawnPos = CrossedSpawnHelper.findRaidSpawn(world, player, target.center(), world.getRandom());

		if (spawnPos.isEmpty()) {
			return 0;
		}

		SpawnedRaidGroup group = spawnGroup(world, spawnPos.get(), target.center(), tier, world.getRandom());

		if (group.members().isEmpty()) {
			return 0;
		}

		UUID raidId = UUID.randomUUID();

		for (AbstractCrossedEntity member : group.members()) {
			member.setActiveRaidId(raidId);
		}

		CrossedRaid raid = new CrossedRaid(
				raidId,
				target,
				tier,
				group.members().stream().map(Entity::getUuid).toList(),
				group.leaderUuid(),
				worldTime);
		transitionRaid(world, raid, CrossedRaidState.APPROACHING, worldTime);
		ACTIVE_RAIDS.put(raidId, raid);
		state.putActiveRaid(raid);

		long cooldownUntil = worldTime + getCooldownTicks(tier, target.heat(), target.disturbance(), world.getRandom());
		state.setAreaCooldown(targetKey, cooldownUntil);
		state.setPlayerCooldown(player.getUuid(), cooldownUntil);
		state.markDirty();
		ActivitySignManager.recordSign(world, target.center(), ActivitySign.Type.HUNT_GOAL, getRaidSignStrength(tier));
		CrossedDebugManager.announce(
				world,
				"Raid spawned: "
						+ tier
						+ " "
						+ group.members().size()
						+ " raiders -> "
						+ target.center().toShortString()
						+ " ("
						+ target.source().getLabel()
						+ ")");
		return group.members().size();
	}

	private static Optional<TargetCandidate> getDebugTarget(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		ChunkPos chunk = player.getChunkPos();
		BlockPos targetPos = getTargetAreaPos(world, chunk, player.getBlockY());
		double heat = HeatManager.getHeat(world, chunk);
		double disturbance = DisturbanceManager.getDisturbance(world, chunk);
		CrossedRaid.Tier tier = tierFor(heat, disturbance).orElse(CrossedRaid.Tier.MEDIUM);
		CrossedRaidTarget target = new CrossedRaidTarget(world.getRegistryKey(), targetPos, CrossedRaidTarget.Source.DEBUG, heat, disturbance);
		return Optional.of(new TargetCandidate(target, tier, heat + disturbance));
	}

	private static Optional<TargetCandidate> findRaidTarget(ServerPlayerEntity player) {
		boolean baseTargeting = PressureSettings.isRaidBaseTargetingEnabled();
		boolean villageTargeting = PressureSettings.isRaidVillageTargetingEnabled();
		if (!baseTargeting && !villageTargeting) {
			return Optional.empty();
		}

		ServerWorld world = player.getServerWorld();
		ChunkPos center = player.getChunkPos();
		int radius = PressureSettings.getRaidTargetScanChunkRadius();
		TargetCandidate best = null;

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);

				if (!world.isChunkLoaded(chunk.toLong())) {
					continue;
				}

				double heat = HeatManager.getHeat(world, chunk);
				double disturbance = DisturbanceManager.getDisturbance(world, chunk);
				Optional<CrossedRaid.Tier> tier = tierFor(heat, disturbance);

				if (tier.isEmpty()) {
					continue;
				}

				BlockPos targetPos = getTargetAreaPos(world, chunk, player.getBlockY());
					// When base targeting is enabled, village presence does not participate in
					// candidate eligibility or ranking. Defer that expensive block-volume scan
					// until after the best pressure candidate is known. Village-only mode still
					// has to qualify each candidate here.
					boolean villageTarget = !baseTargeting && villageTargeting
							&& VillagePressureManager.hasNearbyVillageSign(world, targetPos, PressureSettings.getRaidVillageScanRadius());

					if (!baseTargeting && !villageTarget) {
						continue;
					}

				double score = heat + disturbance * 1.05D - Math.sqrt(targetPos.getSquaredDistance(player.getBlockPos())) * 0.35D;

				if (best == null || score > best.score()) {
					CrossedRaidTarget.Source source = villageTarget
							? CrossedRaidTarget.Source.VILLAGE
							: heat >= disturbance ? CrossedRaidTarget.Source.HIGH_HEAT : CrossedRaidTarget.Source.HIGH_DISTURBANCE;
					CrossedRaidTarget target = new CrossedRaidTarget(world.getRegistryKey(), targetPos, source, heat, disturbance);
					best = new TargetCandidate(target, tier.get(), score);
				}
			}
		}

		if (best == null) {
			return Optional.empty();
		}

		CrossedRaidTarget target = best.target();

		if (baseTargeting && villageTargeting
				&& VillagePressureManager.hasNearbyVillageSign(world, target.center(), PressureSettings.getRaidVillageScanRadius())) {
			target = new CrossedRaidTarget(target.dimension(), target.center(), CrossedRaidTarget.Source.VILLAGE, target.heat(), target.disturbance());
			best = new TargetCandidate(target, best.tier(), best.score());
		}

		return Optional.of(best);
	}

	private static void updateActiveRaids(MinecraftServer server) {
		RaidCooldownState state = getState(server);
		boolean changed = false;
		Iterator<CrossedRaid> iterator = ACTIVE_RAIDS.values().iterator();

		while (iterator.hasNext()) {
			CrossedRaid raid = iterator.next();
			ServerWorld world = server.getWorld(raid.getTarget().dimension());

			if (world == null) {
				state.removeActiveRaid(raid.getId());
				iterator.remove();
				changed = true;
				continue;
			}

			Optional<String> endReason = updateRaid(world, raid);

			if (endReason.isPresent()) {
				finishRaid(world, raid, endReason.get(), world.getTime());
				state.removeActiveRaid(raid.getId());
				iterator.remove();
				changed = true;
			}
		}

		if (changed || !ACTIVE_RAIDS.isEmpty()) {
			state.markDirty();
		}
	}

	private static Optional<String> updateRaid(ServerWorld world, CrossedRaid raid) {
		long worldTime = world.getTime();
		List<AbstractCrossedEntity> aliveMembers = getAliveMembers(world, raid);
		raid.setLastAliveMemberCount(aliveMembers.size());

		if (aliveMembers.isEmpty()) {
			if (hasNearbyPlayer(world, raid.getTarget().center())) {
				raid.markNearbyPlayer(worldTime);
			}

			if (worldTime - raid.getLastLoadedMemberTick() > 1200L) {
				return Optional.of("no loaded raiders");
			}

			return Optional.empty();
		}

		raid.markLoadedMember(worldTime);

		if (worldTime - raid.getStartedTick() > getRaidDurationLimitTicks(raid.getTier())) {
			return Optional.of("timer expired");
		}

		if (shouldEndForConfirmedDeaths(raid, worldTime)) {
			return Optional.of("most raiders dead");
		}

		boolean anyTarget = false;
		boolean reachedArea = false;
		boolean nearbyPlayer = hasNearbyPlayer(world, raid.getTarget().center());
		int brokenMembers = 0;
		int organizedMembers = 0;
		boolean anyRaidTerrainWork = false;
		double closestDistance = Double.MAX_VALUE;

		for (AbstractCrossedEntity member : aliveMembers) {
			LivingEntity target = member.getTarget();

			if (target != null && target.isAlive() && !(target instanceof AbstractCrossedEntity)) {
				anyTarget = true;
			}

			if (member.hasBrokenCohesion()) {
				brokenMembers++;
			}

			if (isOrganizedRaidMember(raid, member)) {
				organizedMembers++;
			}

			if (!member.hasBrokenCohesion()
					&& raid.getId().equals(member.getActiveRaidId())
					&& member.isTravelingToRaidGoal()
					&& member.isTerrainAccessActive()) {
				anyRaidTerrainWork = true;
			}

			double distance = member.squaredDistanceTo(
					raid.getTarget().center().getX() + 0.5D,
					raid.getTarget().center().getY(),
					raid.getTarget().center().getZ() + 0.5D);
			closestDistance = Math.min(closestDistance, distance);

			if (distance <= RAID_TARGET_REACHED_DISTANCE_SQUARED || member.hasReachedHuntingPartyInvestigation()) {
				reachedArea = true;
			}
		}

		raid.recordClosestDistance(closestDistance, worldTime);
		raid.observeTerrainAccess(anyRaidTerrainWork, worldTime, getRaidTerrainAccessGraceTicks());

		if (nearbyPlayer) {
			raid.markNearbyPlayer(worldTime);
		} else if (worldTime - raid.getLastNearbyPlayerTick() > RAID_PLAYER_ABSENT_TICKS) {
			return Optional.of("players left area");
		}

		if (reachedArea) {
			raid.markReachedTargetArea(worldTime);
		}

		if (anyTarget) {
			raid.markTargetSeen(worldTime);
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		if (raid.hasLeader()
				&& (brokenMembers >= Math.max(1, aliveMembers.size() / 2)
						|| (organizedMembers == 0 && worldTime - raid.getStartedTick() > RAID_DEATH_GRACE_TICKS))) {
			return Optional.of("cohesion collapsed");
		}

		if (!raid.hasReachedTargetArea()
				&& worldTime - raid.getLastProgressTick() > RAID_UNREACHABLE_TICKS
				&& !raid.hasTerrainAccessGrace(worldTime)) {
			CrewCohesionManager.reportSearchFailed(aliveMembers.get(0));
			return Optional.of("target unreachable");
		}

		if (raid.getState() == CrossedRaidState.CREATED) {
			transitionRaid(world, raid, CrossedRaidState.APPROACHING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.APPROACHING && raid.hasReachedTargetArea()) {
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.ATTACKING
				&& raid.hasReachedTargetArea()
				&& !anyTarget
				&& worldTime - raid.getLastTargetSeenTick() > RAID_SEARCH_WITHOUT_TARGET_TICKS) {
			transitionRaid(world, raid, CrossedRaidState.SEARCHING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.SEARCHING && anyTarget) {
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		refreshRaidObjectives(raid, aliveMembers);
		return Optional.empty();
	}

	static boolean shouldEndForConfirmedDeaths(CrossedRaid raid, long worldTime) {
		return raid != null
				&& worldTime - raid.getStartedTick() > RAID_DEATH_GRACE_TICKS
				&& raid.getConfirmedAliveMemberCount() <= Math.max(1, raid.getInitialMemberCount() / 3);
	}

	static boolean isOrganizedRaidMember(CrossedRaid raid, AbstractCrossedEntity member) {
		if (raid == null || member == null || !member.isOrganizedForCohesion()) {
			return false;
		}

		UUID leaderUuid = member.getHuntingPartyLeaderUuid();
		return member.getCrewId() != null
				|| member.isHuntLeader()
				|| !raid.isMemberConfirmedDead(leaderUuid);
	}

	private static List<AbstractCrossedEntity> getAliveMembers(ServerWorld world, CrossedRaid raid) {
		List<AbstractCrossedEntity> members = new ArrayList<>();

		for (UUID uuid : raid.getMemberUuids()) {
			Entity entity = world.getEntity(uuid);

			if (entity instanceof AbstractCrossedEntity crossed
					&& crossed.isAlive()
					&& raid.getId().equals(crossed.getActiveRaidId())
					&& world.getRegistryKey().equals(raid.getTarget().dimension())) {
				members.add(crossed);
			}
		}

		return members;
	}

	private static void refreshRaidObjectives(CrossedRaid raid, List<AbstractCrossedEntity> aliveMembers) {
		long durationTicks = PressureSettings.getRaidInvestigationDurationTicks();

		for (AbstractCrossedEntity member : aliveMembers) {
			if (member.hasBrokenCohesion()) {
				continue;
			}

			BlockPos currentTarget = member.getHuntingPartyInvestigationTarget();

			if (!member.hasActiveHuntingPartyInvestigation()
					|| currentTarget == null
					|| currentTarget.getSquaredDistance(raid.getTarget().center()) > 16 * 16) {
				member.setHuntingPartyInvestigationTarget(raid.getTarget().center(), durationTicks);
			}
		}
	}

	private static void finishRaid(ServerWorld world, CrossedRaid raid, String reason, long worldTime) {
		boolean wasEnding = raid.getState() == CrossedRaidState.ENDING;
		raid.end(reason, worldTime);

		if (!wasEnding) {
			CrossedDebugManager.announce(world, "Raid " + shortUuid(raid.getId()) + " -> ENDING (" + reason + ")");
		}

		CrossedDebugManager.announce(
				world,
				"Raid ended: "
						+ raid.getTier()
						+ " at "
						+ raid.getTarget().center().toShortString()
						+ " | "
						+ reason);

		for (AbstractCrossedEntity member : getAliveMembers(world, raid)) {
			BlockPos currentTarget = member.getHuntingPartyInvestigationTarget();

			if (raid.getId().equals(member.getActiveRaidId())) {
				member.finishRaidAssignment();
			} else if (currentTarget != null && currentTarget.getSquaredDistance(raid.getTarget().center()) <= 16 * 16) {
				member.clearHuntingPartyInvestigation();
			}
		}
	}

	private static void transitionRaid(ServerWorld world, CrossedRaid raid, CrossedRaidState state, long worldTime) {
		CrossedRaidState previous = raid.getState();
		raid.transitionTo(state, worldTime);

		if (previous != state) {
			CrossedDebugManager.announce(world, "Raid " + shortUuid(raid.getId()) + " -> " + state);
		}
	}

	private static boolean hasNearbyPlayer(ServerWorld world, BlockPos center) {
		for (ServerPlayerEntity player : world.getPlayers()) {
			if (!player.isSpectator() && player.squaredDistanceTo(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D) <= RAID_PLAYER_KEEPALIVE_DISTANCE_SQUARED) {
				return true;
			}
		}

		return false;
	}

	private static boolean hasActiveRaidNear(ServerWorld world, BlockPos pos, int radiusBlocks) {
		double radiusSquared = radiusBlocks * radiusBlocks;

		for (CrossedRaid raid : ACTIVE_RAIDS.values()) {
			if (raid.getState() != CrossedRaidState.ENDING
					&& world.getRegistryKey().equals(raid.getTarget().dimension())
					&& raid.getTarget().center().getSquaredDistance(pos) <= radiusSquared) {
				return true;
			}
		}

		return false;
	}

	private static Optional<CrossedRaid> findNearestRaid(ServerPlayerEntity player, int rangeBlocks) {
		double rangeSquared = rangeBlocks * rangeBlocks;
		BlockPos playerPos = player.getBlockPos();

		return ACTIVE_RAIDS.values().stream()
				.filter(raid -> player.getWorld().getRegistryKey().equals(raid.getTarget().dimension()))
				.filter(raid -> raid.getTarget().center().getSquaredDistance(playerPos) <= rangeSquared)
				.min(Comparator.comparingDouble(raid -> raid.getTarget().center().getSquaredDistance(playerPos)));
	}

	private static boolean canSpawnRaids(ServerWorld world) {
		return PressureSettings.areRaidsEnabled()
				&& world.getDifficulty() != Difficulty.PEACEFUL
				&& world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING);
	}

	private static SpawnedRaidGroup spawnGroup(ServerWorld world, BlockPos spawnOrigin, BlockPos targetPos, CrossedRaid.Tier tier, Random random) {
		int count = Math.min(getGroupSize(tier, random), PressureSettings.getRaidMaxGroupSize());
		List<AbstractCrossedEntity> members = new ArrayList<>();
		AbstractCrossedEntity leader = null;
		boolean namedSpawned = false;
		boolean leaderRequired = PressureSettings.isHuntingPartyLeaderEnabled() && tier == CrossedRaid.Tier.LARGE;

		if (shouldSpawnLeader(tier, random)) {
			EntityType<? extends AbstractCrossedEntity> leaderType = chooseLeaderEntityType(tier, random);

			if (leaderType == ModEntities.NAMED_CREW_CROSSED) {
				namedSpawned = true;
			}

			leader = spawnMember(world, leaderType, spawnOrigin, targetPos, random);

			if (leader != null) {
				leader.makeHuntLeader(random, tier == CrossedRaid.Tier.LARGE);
				members.add(leader);
			} else if (leaderRequired) {
				return new SpawnedRaidGroup(List.of(), null);
			}
		}

		for (int i = members.size(); i < count; i++) {
			EntityType<? extends AbstractCrossedEntity> type = chooseEntityType(tier, random, namedSpawned);

			if (type == ModEntities.NAMED_CREW_CROSSED) {
				namedSpawned = true;
			}

			AbstractCrossedEntity member = spawnMember(world, type, spawnOrigin, targetPos, random);

			if (member == null) {
				continue;
			}

			if (leader != null) {
				member.setHuntingPartyLeader(leader);
			}

			members.add(member);
		}

		NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(members, leader, random);
		return new SpawnedRaidGroup(members, leader == null ? null : leader.getUuid());
	}

	private static AbstractCrossedEntity spawnMember(
			ServerWorld world,
			EntityType<? extends AbstractCrossedEntity> type,
			BlockPos spawnOrigin,
			BlockPos targetPos,
			Random random) {
		Optional<BlockPos> memberPos = CrossedSpawnHelper.findNearbyMemberSpawn(world, spawnOrigin, random);
		long durationTicks = PressureSettings.getRaidInvestigationDurationTicks() + random.nextBetween(-600, 1200);
		return memberPos.map(pos -> CrossedSpawnHelper.spawnCrossed(world, type, pos, targetPos, random, durationTicks)).orElse(null);
	}

	private static boolean shouldSpawnLeader(CrossedRaid.Tier tier, Random random) {
		if (!PressureSettings.isHuntingPartyLeaderEnabled()) {
			return false;
		}

		return switch (tier) {
			case SMALL -> random.nextFloat() < 0.18F;
			case MEDIUM -> random.nextFloat() < 0.55F;
			case LARGE -> true;
		};
	}

	private static EntityType<? extends AbstractCrossedEntity> chooseLeaderEntityType(CrossedRaid.Tier tier, Random random) {
		float roll = random.nextFloat();

		return switch (tier) {
			case SMALL -> ModEntities.PACK_CROSSED;
			case MEDIUM -> roll < 0.55F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case LARGE -> PressureSettings.isNamedCrewsEnabled() && roll < 0.22F ? ModEntities.NAMED_CREW_CROSSED : ModEntities.HUNTER_CROSSED;
		};
	}

	private static EntityType<? extends AbstractCrossedEntity> chooseEntityType(CrossedRaid.Tier tier, Random random, boolean namedAlreadySpawned) {
		float roll = random.nextFloat();

		return switch (tier) {
			case SMALL -> roll < 0.70F ? ModEntities.SCATTERED_CROSSED : ModEntities.PACK_CROSSED;
			case MEDIUM -> roll < 0.28F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case LARGE -> {
				if (PressureSettings.isNamedCrewsEnabled() && !namedAlreadySpawned && roll < 0.14F) {
					yield ModEntities.NAMED_CREW_CROSSED;
				}

				yield roll < 0.55F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			}
		};
	}

	private static int getGroupSize(CrossedRaid.Tier tier, Random random) {
		return switch (tier) {
			case SMALL -> random.nextBetween(3, 6);
			case MEDIUM -> random.nextBetween(6, 10);
			case LARGE -> random.nextBetween(10, 16);
		};
	}

	private static Optional<CrossedRaid.Tier> tierFor(double heat, double disturbance) {
		int minHeat = PressureSettings.getRaidMinHeat();
		int minDisturbance = PressureSettings.getRaidMinDisturbance();

		if (heat >= Math.max(800.0D, minHeat) && disturbance >= Math.max(600.0D, minDisturbance)) {
			return Optional.of(CrossedRaid.Tier.LARGE);
		}

		if (heat >= Math.max(600.0D, minHeat) || disturbance >= Math.max(600.0D, minDisturbance)) {
			return Optional.of(CrossedRaid.Tier.MEDIUM);
		}

		if (heat >= minHeat || disturbance >= minDisturbance) {
			return Optional.of(CrossedRaid.Tier.SMALL);
		}

		return Optional.empty();
	}

	private static double getSpawnChance(CrossedRaid.Tier tier, double heat, double disturbance) {
		double baseChance = switch (tier) {
			case SMALL -> 0.010D;
			case MEDIUM -> 0.030D;
			case LARGE -> 0.060D;
		};
		double pressureBonus = Math.min(0.025D, Math.max(heat, disturbance) / 1000.0D * 0.015D);
		return baseChance + pressureBonus;
	}

	private static long getCooldownTicks(CrossedRaid.Tier tier, double heat, double disturbance, Random random) {
		int minCooldown = PressureSettings.getRaidMinCooldownTicks();
		int maxCooldown = PressureSettings.getRaidMaxCooldownTicks();
		double pressure = Math.max(heat, disturbance) / 1000.0D;
		double tierReduction = switch (tier) {
			case LARGE -> 0.22D;
			case MEDIUM -> 0.14D;
			case SMALL -> 0.06D;
		};
		double reduction = Math.min(0.35D, pressure * 0.12D + tierReduction);
		int range = Math.max(1, maxCooldown - minCooldown);
		long cooldown = maxCooldown - Math.round(range * reduction);
		return Math.max(minCooldown, cooldown + random.nextBetween(-1200, 1200));
	}

	private static int getRaidDurationLimitTicks(CrossedRaid.Tier tier) {
		int max = PressureSettings.getRaidMaxDurationTicks();

		return switch (tier) {
			case SMALL -> Math.max(2400, max * 2 / 3);
			case MEDIUM -> Math.max(3600, max * 5 / 6);
			case LARGE -> max;
		};
	}

	static int getRaidTerrainAccessGraceTicks() {
		long maximumRecovery = Math.max(
				RAID_TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS,
				Math.max(
						PressureSettings.getTerrainBuildBudgetRecoveryTicks(),
						PressureSettings.getBreachRecoveryTicks()));
		long configuredGrace = Math.max(
				RAID_TERRAIN_BREAK_ACTION_ALLOWANCE_TICKS,
				maximumRecovery
				+ PressureSettings.getTerrainPlanTimeoutTicks()
				+ (long) PressureSettings.getTerrainReplanCooldownTicks() * 2L
				+ RAID_TERRAIN_TRANSITION_ALLOWANCE_TICKS);
		return (int) Math.max(
				RAID_UPDATE_INTERVAL_TICKS * 2L,
				Math.min(RAID_TERRAIN_GRACE_ABSOLUTE_CAP_TICKS, configuredGrace));
	}

	private static double getRaidSignStrength(CrossedRaid.Tier tier) {
		return switch (tier) {
			case SMALL -> 12.0D;
			case MEDIUM -> 18.0D;
			case LARGE -> 24.0D;
		};
	}

	private static BlockPos getTargetAreaPos(ServerWorld world, ChunkPos chunk, int fallbackY) {
		int x = chunk.getStartX() + 8;
		int z = chunk.getStartZ() + 8;
		BlockPos surface = CrossedSpawnHelper.getSurfacePos(world, x, z);
		return surface.getY() > world.getBottomY() ? surface : new BlockPos(x, fallbackY, z);
	}

	private static RaidCooldownState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(RaidCooldownState.TYPE, STATE_KEY);
	}

	private static void loadActiveRaids(MinecraftServer server) {
		ACTIVE_RAIDS.clear();
		ACTIVE_RAIDS.putAll(getState(server).getActiveRaids());
	}

	private static String formatTicks(long ticks) {
		if (ticks <= 0L) {
			return "ready";
		}

		long seconds = (ticks + 19L) / 20L;
		return (seconds / 60L) + "m " + (seconds % 60L) + "s";
	}

	private static String format(double value) {
		return String.format(java.util.Locale.ROOT, "%.1f", value);
	}

	private static String shortUuid(UUID uuid) {
		if (uuid == null) {
			return "none";
		}

		String value = uuid.toString();
		return value.substring(0, Math.min(8, value.length()));
	}

	private record TargetCandidate(CrossedRaidTarget target, CrossedRaid.Tier tier, double score) {
	}

	private record SpawnedRaidGroup(List<AbstractCrossedEntity> members, UUID leaderUuid) {
	}

	private record RaidChunkKey(String dimension, long chunkPos) {
		private static RaidChunkKey from(ServerWorld world, BlockPos pos) {
			return new RaidChunkKey(world.getRegistryKey().getValue().toString(), new ChunkPos(pos).toLong());
		}

		private static RaidChunkKey fromNbt(NbtCompound nbt) {
			return new RaidChunkKey(nbt.getString("Dimension"), nbt.getLong("Chunk"));
		}

		private void writeNbt(NbtCompound nbt) {
			nbt.putString("Dimension", this.dimension);
			nbt.putLong("Chunk", this.chunkPos);
		}

		private RaidChunkKey offset(int dx, int dz) {
			ChunkPos chunk = new ChunkPos(this.chunkPos);
			return new RaidChunkKey(this.dimension, new ChunkPos(chunk.x + dx, chunk.z + dz).toLong());
		}
	}

	private static final class RaidCooldownState extends PersistentState {
		private static final Type<RaidCooldownState> TYPE = new Type<>(RaidCooldownState::new, RaidCooldownState::fromNbt, null);

		private final Map<RaidChunkKey, Long> areaCooldowns = new HashMap<>();
		private final Map<UUID, Long> playerCooldowns = new HashMap<>();
		private final Map<UUID, CrossedRaid> activeRaids = new HashMap<>();

		private Map<UUID, CrossedRaid> getActiveRaids() {
			return new HashMap<>(this.activeRaids);
		}

		private void putActiveRaid(CrossedRaid raid) {
			this.activeRaids.put(raid.getId(), raid);
		}

		private void removeActiveRaid(UUID raidId) {
			this.activeRaids.remove(raidId);
		}

		private long getAreaCooldownRemaining(RaidChunkKey center, long worldTime) {
			long cooldownUntil = 0L;

			for (int dx = -AREA_COOLDOWN_RADIUS; dx <= AREA_COOLDOWN_RADIUS; dx++) {
				for (int dz = -AREA_COOLDOWN_RADIUS; dz <= AREA_COOLDOWN_RADIUS; dz++) {
					cooldownUntil = Math.max(cooldownUntil, this.areaCooldowns.getOrDefault(center.offset(dx, dz), 0L));
				}
			}

			return Math.max(0L, cooldownUntil - worldTime);
		}

		private long getPlayerCooldownRemaining(UUID playerUuid, long worldTime) {
			return Math.max(0L, this.playerCooldowns.getOrDefault(playerUuid, 0L) - worldTime);
		}

		private void setAreaCooldown(RaidChunkKey center, long cooldownUntil) {
			for (int dx = -AREA_COOLDOWN_RADIUS; dx <= AREA_COOLDOWN_RADIUS; dx++) {
				for (int dz = -AREA_COOLDOWN_RADIUS; dz <= AREA_COOLDOWN_RADIUS; dz++) {
					this.areaCooldowns.put(center.offset(dx, dz), cooldownUntil);
				}
			}
		}

		private void setPlayerCooldown(UUID playerUuid, long cooldownUntil) {
			this.playerCooldowns.put(playerUuid, cooldownUntil);
		}

		private boolean removeExpired(long worldTime) {
			boolean changed = false;
			Iterator<Map.Entry<RaidChunkKey, Long>> areaIterator = this.areaCooldowns.entrySet().iterator();

			while (areaIterator.hasNext()) {
				if (areaIterator.next().getValue() <= worldTime) {
					areaIterator.remove();
					changed = true;
				}
			}

			Iterator<Map.Entry<UUID, Long>> playerIterator = this.playerCooldowns.entrySet().iterator();

			while (playerIterator.hasNext()) {
				if (playerIterator.next().getValue() <= worldTime) {
					playerIterator.remove();
					changed = true;
				}
			}

			return changed;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList areaList = new NbtList();

			for (Map.Entry<RaidChunkKey, Long> entry : this.areaCooldowns.entrySet()) {
				NbtCompound areaNbt = new NbtCompound();
				entry.getKey().writeNbt(areaNbt);
				areaNbt.putLong("CooldownUntil", entry.getValue());
				areaList.add(areaNbt);
			}

			NbtList playerList = new NbtList();

			for (Map.Entry<UUID, Long> entry : this.playerCooldowns.entrySet()) {
				NbtCompound playerNbt = new NbtCompound();
				playerNbt.putUuid("Player", entry.getKey());
				playerNbt.putLong("CooldownUntil", entry.getValue());
				playerList.add(playerNbt);
			}

			nbt.put("AreaCooldowns", areaList);
			nbt.put("PlayerCooldowns", playerList);
			NbtList activeRaidList = new NbtList();
			for (CrossedRaid raid : this.activeRaids.values()) {
				activeRaidList.add(raid.writeNbt());
			}
			nbt.put("ActiveRaids", activeRaidList);
			return nbt;
		}

		private static RaidCooldownState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			RaidCooldownState state = new RaidCooldownState();
			NbtList areaList = nbt.getList("AreaCooldowns", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < areaList.size(); i++) {
				NbtCompound areaNbt = areaList.getCompound(i);

				if (areaNbt.contains("Dimension") && areaNbt.contains("Chunk")) {
					state.areaCooldowns.put(RaidChunkKey.fromNbt(areaNbt), areaNbt.getLong("CooldownUntil"));
				}
			}

			NbtList playerList = nbt.getList("PlayerCooldowns", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < playerList.size(); i++) {
				NbtCompound playerNbt = playerList.getCompound(i);

				if (playerNbt.containsUuid("Player")) {
					state.playerCooldowns.put(playerNbt.getUuid("Player"), playerNbt.getLong("CooldownUntil"));
				}
			}

			NbtList activeRaidList = nbt.getList("ActiveRaids", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < activeRaidList.size(); i++) {
				CrossedRaid raid = CrossedRaid.fromNbt(activeRaidList.getCompound(i));
				if (shouldRestoreActiveRaid(raid)) {
					state.activeRaids.put(raid.getId(), raid);
				}
			}

			return state;
		}
	}
}
