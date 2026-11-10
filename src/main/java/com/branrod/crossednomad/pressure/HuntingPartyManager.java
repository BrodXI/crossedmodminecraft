package com.branrod.crossednomad.pressure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.CrossedTierGroups;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedSpawnHelper;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.PersistentState;

public final class HuntingPartyManager {
	private static final String STATE_KEY = "crossed_nomad_hunting_parties";
	private static final int EVALUATION_INTERVAL_TICKS = 200;
	private static final int AREA_COOLDOWN_RADIUS = 2;
	private static final Map<UUID, Long> ACTIVE_PARTIES = new HashMap<>();
	private static boolean registered;

	private HuntingPartyManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(HuntingPartyManager::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(HuntingPartyManager::rebuildActiveParties);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE_PARTIES.clear());
	}

	public static HuntingPartyCooldowns getCooldowns(ServerPlayerEntity player) {
		HuntingPartyState state = getState(player.getServer());
		long worldTime = player.getWorld().getTime();
		long areaRemaining = state.getAreaCooldownRemaining(HuntChunkKey.from(player.getServerWorld(), player.getChunkPos()), worldTime);
		long playerRemaining = state.getPlayerCooldownRemaining(player.getUuid(), worldTime);
		return new HuntingPartyCooldowns(areaRemaining, playerRemaining);
	}

	public static String getCooldownText(ServerPlayerEntity player) {
		return getCooldowns(player).getFormattedRemaining();
	}

	public static void clearCooldown(ServerPlayerEntity player) {
		HuntingPartyState state = getState(player.getServer());
		boolean changed = state.clearAreaCooldown(HuntChunkKey.from(player.getServerWorld(), player.getChunkPos()));
		changed |= state.clearPlayerCooldown(player.getUuid());

		if (changed) {
			state.markDirty();
		}
	}

	public static int spawnDebugParty(ServerPlayerEntity player) {
		cleanupActiveParties(player.getServer());
		return trySpawnForPlayer(player, true);
	}

	public static List<String> getNearestOverlayLines(ServerPlayerEntity player, int rangeBlocks) {
		ServerWorld world = player.getServerWorld();
		BlockPos playerPos = player.getBlockPos();
		double range = rangeBlocks;
		Box box = new Box(
				playerPos.getX() - range,
				playerPos.getY() - 64.0D,
				playerPos.getZ() - range,
				playerPos.getX() + range,
				playerPos.getY() + 64.0D,
				playerPos.getZ() + range);
		List<Crossed> candidates = world.getEntitiesByClass(
				Crossed.class,
				box,
				crossed -> crossed.isAlive() && (crossed.hasActiveHuntingPartyInvestigation() || crossed.isInHuntingParty()));
		Crossed nearest = null;
		double nearestDistance = Double.MAX_VALUE;

		for (Crossed candidate : candidates) {
			double distance = candidate.squaredDistanceTo(player);

			if (distance < nearestDistance) {
				nearestDistance = distance;
				nearest = candidate;
			}
		}

		if (nearest == null) {
			return List.of("Hunt: none in " + rangeBlocks + " | cd " + getCooldownText(player));
		}

		BlockPos target = nearest.getHuntingPartyInvestigationTarget();
		UUID leaderUuid = nearest.isHuntLeader() ? nearest.getUuid() : nearest.getHuntingPartyLeaderUuid();
		int members = 0;
		int traveling = 0;

		for (Crossed candidate : candidates) {
			boolean sameLeader = leaderUuid != null
					&& (leaderUuid.equals(candidate.getUuid()) || leaderUuid.equals(candidate.getHuntingPartyLeaderUuid()));
			boolean sameTarget = target != null
					&& candidate.getHuntingPartyInvestigationTarget() != null
					&& candidate.getHuntingPartyInvestigationTarget().getSquaredDistance(target) <= 16 * 16;

			if (sameLeader || sameTarget) {
				members++;

				if (candidate.isTravelingToHuntingGoal()) {
					traveling++;
				}
			}
		}

		if (target == null) {
			return List.of("Hunt: loaded group | members " + members + " | travel " + traveling + " | cd " + getCooldownText(player));
		}

		int objectiveDistance = (int) Math.sqrt(target.getSquaredDistance(playerPos));
		return List.of(
				"Hunt: objective " + target.toShortString() + " | d " + objectiveDistance,
				"Hunt group: members " + members + " | travel " + traveling + " | cd " + getCooldownText(player));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % EVALUATION_INTERVAL_TICKS != 0) {
			return;
		}

		HuntingPartyState state = getState(server);
		cleanupActiveParties(server);

		if (state.removeExpired(server.getOverworld().getTime())) {
			state.markDirty();
		}

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (!player.isSpectator() && PressureSettings.isHuntingPartyAutoTriggerEnabled()) {
				trySpawnForPlayer(player, false);
			}
		}
	}

	private static int trySpawnForPlayer(ServerPlayerEntity player, boolean forced) {
		ServerWorld world = player.getServerWorld();

		if (!canSpawnHuntingParties(world)
					|| ACTIVE_PARTIES.size() >= PressureSettings.getHuntingPartyMaxActive()
					|| (!forced && !PressureSettings.isHuntingPartyAutoTriggerEnabled())) {
			return 0;
		}

		HuntingPartyState state = getState(player.getServer());
		long worldTime = world.getTime();
		ChunkPos targetChunk = player.getChunkPos();
		HuntChunkKey targetKey = HuntChunkKey.from(world, targetChunk);

		if (!forced) {
			HuntingPartyCooldowns cooldowns = new HuntingPartyCooldowns(
					state.getAreaCooldownRemaining(targetKey, worldTime),
					state.getPlayerCooldownRemaining(player.getUuid(), worldTime));

			if (cooldowns.isActive()) {
				return 0;
			}
		}

		PressureProfile profile = PressureProfile.from(world, targetChunk);

		if (!forced && profile.band() == PressureBand.NONE) {
			return 0;
		}

		Random random = world.getRandom();
		double chance = profile.spawnChance();

		if (!forced && random.nextDouble() > chance) {
			return 0;
		}

			PlayerProgressionManager.Stage progression = forced
					? PlayerProgressionManager.Stage.ADVANCED : PlayerProgressionManager.getStage(player);
			PressureBand band = forced && profile.band() == PressureBand.NONE ? PressureBand.MEDIUM : profile.band();
			if (!forced) {
				band = capForProgression(band, progression);
			}
		BlockPos targetPos = getTargetAreaPos(world, targetChunk, player.getBlockY());
		Optional<BlockPos> spawnPos = CrossedSpawnHelper.findHuntingPartySpawn(world, player, targetPos, random);

		if (spawnPos.isEmpty()) {
			return 0;
		}

			int spawned = spawnGroup(world, spawnPos.get(), targetPos, band, progression, player, random);

		if (spawned > 0) {
			long cooldownUntil = worldTime + getCooldownTicks(profile, band, random);
			state.setAreaCooldown(targetKey, cooldownUntil);
			state.setPlayerCooldown(player.getUuid(), cooldownUntil);
			state.markDirty();
			ActivitySignManager.recordSign(world, targetPos, ActivitySign.Type.HUNT_GOAL, getHuntGoalSignStrength(band));
			CrossedDebugManager.announce(
					world,
					"Hunt spawned: "
							+ spawned
							+ " members "
							+ band
							+ " -> "
							+ targetPos.toShortString()
							+ " ("
							+ (forced ? "debug" : "pressure")
							+ ")");
		}

		return spawned;
	}

	private static boolean canSpawnHuntingParties(ServerWorld world) {
		return PressureSettings.areHuntingPartiesEnabled()
				&& world.getDifficulty() != Difficulty.PEACEFUL
				&& world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING);
	}

	private static int spawnGroup(
			ServerWorld world,
			BlockPos spawnOrigin,
			BlockPos targetPos,
			PressureBand band,
			PlayerProgressionManager.Stage progression,
			ServerPlayerEntity huntedPlayer,
			Random random) {
		UUID partyId = UUID.randomUUID();
		int targetSize = getGroupSize(band, random);
		int maxGroupSize = PressureSettings.getHuntingPartyMaxGroupSize();
			int progressionCap = switch (progression) {
				case EARLY -> 3;
				case STONE -> 4;
				case IRON -> 6;
				case ADVANCED -> maxGroupSize;
			};
			int count = Math.min(targetSize, Math.min(maxGroupSize, progressionCap));
		int spawned = 0;
		boolean namedSpawned = false;
		boolean leaderRequired = PressureSettings.isHuntingPartyLeaderEnabled() && (band == PressureBand.HIGH || band == PressureBand.EXTREME);
		boolean shouldSpawnLeader = shouldSpawnLeader(band, random);
		Crossed leader = null;
		List<Crossed> members = new ArrayList<>();

		if (shouldSpawnLeader) {
			EntityType<? extends Crossed> leaderType = chooseLeaderEntityType(band, random);

			if (leaderType == ModEntities.NAMED_CREW_CROSSED) {
				namedSpawned = true;
			}

			leader = spawnMember(world, leaderType, spawnOrigin, targetPos, random);

			if (leader != null) {
				leader.setHuntingPartyId(partyId);
				leader.makeHuntLeader(random, band == PressureBand.EXTREME);
				members.add(leader);
				spawned++;
			} else if (leaderRequired) {
				return 0;
			}
		}

		for (int i = spawned; i < count; i++) {
			EntityType<? extends Crossed> type = chooseEntityType(band, random, namedSpawned);

			if (type == ModEntities.NAMED_CREW_CROSSED) {
				namedSpawned = true;
			}

			Crossed member = spawnMember(world, type, spawnOrigin, targetPos, random);

			if (member != null) {
				member.setHuntingPartyId(partyId);
				if (leader != null) {
					member.setHuntingPartyLeader(leader);
				}

				members.add(member);
				spawned++;
			}
		}

			CrossedTierGroups.assignOrganizedGroup(members);
			NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(members, leader, random);
			if (progression == PlayerProgressionManager.Stage.IRON) {
				for (Crossed member : members) {
					if (member instanceof NamedCrewCrossedEntity named) {
						named.limitEquipmentToIron();
					}
				}
			}

		for (Crossed member : members) {
			member.assignHuntingPartyPlayerTarget(huntedPlayer);
		}

		if (spawned > 0) {
			long expiresAt = members.stream()
					.mapToLong(Crossed::getHuntingPartyInvestigationUntil)
					.max()
					.orElse(world.getTime() + 6000L);
			ACTIVE_PARTIES.put(partyId, expiresAt);
		}

		return spawned;
	}

	private static void rebuildActiveParties(MinecraftServer server) {
		ACTIVE_PARTIES.clear();

		for (ServerWorld world : server.getWorlds()) {
			for (net.minecraft.entity.Entity entity : world.iterateEntities()) {
				if (entity instanceof Crossed crossed
						&& crossed.isAlive()
						&& crossed.getHuntingPartyId() != null
						&& crossed.hasActiveHuntingPartyInvestigation()) {
					ACTIVE_PARTIES.merge(
							crossed.getHuntingPartyId(),
							crossed.getHuntingPartyInvestigationUntil(),
							Math::max);
				}
			}
		}
	}

	private static void cleanupActiveParties(MinecraftServer server) {
		long worldTime = server.getOverworld().getTime();
		Set<UUID> loadedParties = new HashSet<>();

		for (ServerWorld world : server.getWorlds()) {
			for (net.minecraft.entity.Entity entity : world.iterateEntities()) {
				if (entity instanceof Crossed crossed
						&& crossed.isAlive()
						&& crossed.getHuntingPartyId() != null
						&& crossed.hasActiveHuntingPartyInvestigation()) {
					loadedParties.add(crossed.getHuntingPartyId());
					ACTIVE_PARTIES.merge(
							crossed.getHuntingPartyId(),
							crossed.getHuntingPartyInvestigationUntil(),
							Math::max);
				}
			}
		}

		pruneActiveParties(ACTIVE_PARTIES, loadedParties, worldTime);
	}

	static void pruneActiveParties(Map<UUID, Long> activeParties, Set<UUID> loadedParties, long worldTime) {
		activeParties.entrySet().removeIf(
				// The set contains only loaded entities whose watchdog-aware active check passed.
				entry -> !loadedParties.contains(entry.getKey()));
	}

	private static Crossed spawnMember(
			ServerWorld world,
			EntityType<? extends Crossed> type,
			BlockPos spawnOrigin,
			BlockPos targetPos,
			Random random) {
		Optional<BlockPos> memberPos = CrossedSpawnHelper.findNearbyMemberSpawn(world, spawnOrigin, random);
		return memberPos.map(pos -> CrossedSpawnHelper.spawnCrossed(world, type, pos, targetPos, random)).orElse(null);
	}

	private static boolean shouldSpawnLeader(PressureBand band, Random random) {
		if (!PressureSettings.isHuntingPartyLeaderEnabled()) {
			return false;
		}

		return switch (band) {
			case LOW -> random.nextFloat() < 0.15F;
			case MEDIUM -> random.nextFloat() < 0.85F;
			case HIGH, EXTREME -> true;
			default -> false;
		};
	}

	private static EntityType<? extends Crossed> chooseLeaderEntityType(PressureBand band, Random random) {
		float roll = random.nextFloat();

		return switch (band) {
			case LOW -> ModEntities.SCATTERED_CROSSED;
			case MEDIUM -> roll < 0.35F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case HIGH -> roll < 0.55F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case EXTREME -> PressureSettings.isNamedCrewsEnabled() && roll < 0.08F ? ModEntities.NAMED_CREW_CROSSED : ModEntities.HUNTER_CROSSED;
			default -> ModEntities.SCATTERED_CROSSED;
		};
	}

	private static EntityType<? extends Crossed> chooseEntityType(PressureBand band, Random random, boolean namedAlreadySpawned) {
		float roll = random.nextFloat();

		return switch (band) {
			case LOW -> ModEntities.SCATTERED_CROSSED;
			case MEDIUM -> roll < 0.15F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case HIGH -> roll < 0.35F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			case EXTREME -> {
				if (PressureSettings.isNamedCrewsEnabled() && !namedAlreadySpawned && roll < 0.06F) {
					yield ModEntities.NAMED_CREW_CROSSED;
				}

				yield roll < 0.42F ? ModEntities.HUNTER_CROSSED : ModEntities.PACK_CROSSED;
			}
			default -> ModEntities.SCATTERED_CROSSED;
		};
	}

	private static int getGroupSize(PressureBand band, Random random) {
		return switch (band) {
			case LOW -> random.nextBetween(1, 3);
			case MEDIUM -> random.nextBetween(3, 5);
			case HIGH -> random.nextBetween(4, 8);
			case EXTREME -> random.nextBetween(8, 12);
			default -> 0;
		};
	}

	private static double getHuntGoalSignStrength(PressureBand band) {
		return switch (band) {
			case LOW -> 5.0D;
			case MEDIUM -> 9.0D;
			case HIGH -> 13.0D;
			case EXTREME -> 17.0D;
			default -> 0.0D;
		};
	}

	private static long getCooldownTicks(PressureProfile profile, PressureBand band, Random random) {
		int minCooldown = PressureSettings.getHuntingPartyMinCooldownTicks();
		int maxCooldown = PressureSettings.getHuntingPartyMaxCooldownTicks();
		double pressure = Math.max(profile.heat(), profile.disturbance()) / 1000.0D;
		double bandReduction = switch (band) {
			case EXTREME -> 0.35D;
			case HIGH -> 0.25D;
			case MEDIUM -> 0.12D;
			case LOW -> 0.05D;
			default -> 0.0D;
		};
		double reduction = Math.min(0.45D, pressure * 0.2D + bandReduction);
		int range = Math.max(1, maxCooldown - minCooldown);
		long cooldown = maxCooldown - Math.round(range * reduction);
		return Math.max(minCooldown, cooldown + random.nextBetween(-600, 600));
	}

	private static BlockPos getTargetAreaPos(ServerWorld world, ChunkPos chunk, int fallbackY) {
		int x = chunk.getStartX() + 8;
		int z = chunk.getStartZ() + 8;
		BlockPos surface = CrossedSpawnHelper.getSurfacePos(world, x, z);
		return surface.getY() > world.getBottomY() ? surface : new BlockPos(x, fallbackY, z);
	}

	private static HuntingPartyState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(HuntingPartyState.TYPE, STATE_KEY);
	}

	private enum PressureBand {
		NONE,
		LOW,
		MEDIUM,
		HIGH,
		EXTREME
	}

	private static PressureBand capForProgression(PressureBand band, PlayerProgressionManager.Stage stage) {
		return switch (stage) {
			case EARLY -> band.ordinal() > PressureBand.LOW.ordinal() ? PressureBand.LOW : band;
			case STONE -> band.ordinal() > PressureBand.MEDIUM.ordinal() ? PressureBand.MEDIUM : band;
			case IRON, ADVANCED -> band;
		};
	}

	private record PressureProfile(double heat, double disturbance, HeatLevel heatLevel, DisturbanceLevel disturbanceLevel, PressureBand band) {
		private static PressureProfile from(ServerWorld world, ChunkPos chunk) {
			double heat = HeatManager.getHeat(world, chunk);
			double disturbance = DisturbanceManager.getDisturbance(world, chunk);
			HeatLevel heatLevel = HeatLevel.fromHeat(heat);
			DisturbanceLevel disturbanceLevel = DisturbanceLevel.fromDisturbance(disturbance);
			int pressureScore = Math.max(scoreHeat(heatLevel), scoreDisturbance(disturbanceLevel));

			if (scoreHeat(heatLevel) >= 3 && scoreDisturbance(disturbanceLevel) >= 3) {
				pressureScore = Math.min(4, pressureScore + 1);
			}

			return new PressureProfile(heat, disturbance, heatLevel, disturbanceLevel, bandForScore(pressureScore));
		}

		private double spawnChance() {
			double heatChance = switch (this.heatLevel) {
				case COLD -> 0.0D;
				case NOTICED -> 0.006D;
				case WATCHED -> 0.025D;
				case HUNTED -> 0.070D;
				case MARKED -> 0.130D;
			};
			double disturbanceChance = switch (this.disturbanceLevel) {
				case QUIET -> 0.0D;
				case STIRRED -> 0.008D;
				case LOUD -> 0.035D;
				case CHAOTIC -> 0.090D;
				case FRENZIED -> 0.170D;
			};

			return Math.min(0.28D, Math.max(heatChance, disturbanceChance) + Math.min(heatChance, disturbanceChance) * 0.5D);
		}

		private static int scoreHeat(HeatLevel level) {
			return switch (level) {
				case COLD -> 0;
				case NOTICED -> 1;
				case WATCHED -> 2;
				case HUNTED -> 3;
				case MARKED -> 4;
			};
		}

		private static int scoreDisturbance(DisturbanceLevel level) {
			return switch (level) {
				case QUIET -> 0;
				case STIRRED -> 1;
				case LOUD -> 2;
				case CHAOTIC -> 3;
				case FRENZIED -> 4;
			};
		}

		private static PressureBand bandForScore(int score) {
			return switch (score) {
				case 1 -> PressureBand.LOW;
				case 2 -> PressureBand.MEDIUM;
				case 3 -> PressureBand.HIGH;
				case 4 -> PressureBand.EXTREME;
				default -> PressureBand.NONE;
			};
		}
	}

	private record HuntChunkKey(String dimension, long chunkPos) {
		private static HuntChunkKey from(ServerWorld world, ChunkPos chunkPos) {
			return new HuntChunkKey(world.getRegistryKey().getValue().toString(), chunkPos.toLong());
		}

		private static HuntChunkKey fromNbt(NbtCompound nbt) {
			return new HuntChunkKey(nbt.getString("Dimension"), nbt.getLong("Chunk"));
		}

		private void writeNbt(NbtCompound nbt) {
			nbt.putString("Dimension", this.dimension);
			nbt.putLong("Chunk", this.chunkPos);
		}

		private HuntChunkKey offset(int dx, int dz) {
			ChunkPos chunk = new ChunkPos(this.chunkPos);
			return new HuntChunkKey(this.dimension, new ChunkPos(chunk.x + dx, chunk.z + dz).toLong());
		}
	}

	private static final class HuntingPartyState extends PersistentState {
		private static final Type<HuntingPartyState> TYPE = new Type<>(HuntingPartyState::new, HuntingPartyState::fromNbt, null);

		private final Map<HuntChunkKey, Long> areaCooldowns = new HashMap<>();
		private final Map<UUID, Long> playerCooldowns = new HashMap<>();

		private long getAreaCooldownRemaining(HuntChunkKey center, long worldTime) {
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

		private void setAreaCooldown(HuntChunkKey center, long cooldownUntil) {
			for (int dx = -AREA_COOLDOWN_RADIUS; dx <= AREA_COOLDOWN_RADIUS; dx++) {
				for (int dz = -AREA_COOLDOWN_RADIUS; dz <= AREA_COOLDOWN_RADIUS; dz++) {
					this.areaCooldowns.put(center.offset(dx, dz), cooldownUntil);
				}
			}
		}

		private void setPlayerCooldown(UUID playerUuid, long cooldownUntil) {
			this.playerCooldowns.put(playerUuid, cooldownUntil);
		}

		private boolean clearAreaCooldown(HuntChunkKey center) {
			boolean changed = false;

			for (int dx = -AREA_COOLDOWN_RADIUS; dx <= AREA_COOLDOWN_RADIUS; dx++) {
				for (int dz = -AREA_COOLDOWN_RADIUS; dz <= AREA_COOLDOWN_RADIUS; dz++) {
					changed |= this.areaCooldowns.remove(center.offset(dx, dz)) != null;
				}
			}

			return changed;
		}

		private boolean clearPlayerCooldown(UUID playerUuid) {
			return this.playerCooldowns.remove(playerUuid) != null;
		}

		private boolean removeExpired(long worldTime) {
			boolean changed = false;
			Iterator<Map.Entry<HuntChunkKey, Long>> areaIterator = this.areaCooldowns.entrySet().iterator();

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

			for (Map.Entry<HuntChunkKey, Long> entry : this.areaCooldowns.entrySet()) {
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
			return nbt;
		}

		private static HuntingPartyState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			HuntingPartyState state = new HuntingPartyState();
			NbtList areaList = nbt.getList("AreaCooldowns", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < areaList.size(); i++) {
				NbtCompound areaNbt = areaList.getCompound(i);

				if (areaNbt.contains("Dimension") && areaNbt.contains("Chunk")) {
					state.areaCooldowns.put(HuntChunkKey.fromNbt(areaNbt), areaNbt.getLong("CooldownUntil"));
				}
			}

			NbtList playerList = nbt.getList("PlayerCooldowns", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < playerList.size(); i++) {
				NbtCompound playerNbt = playerList.getCompound(i);

				if (playerNbt.containsUuid("Player")) {
					state.playerCooldowns.put(playerNbt.getUuid("Player"), playerNbt.getLong("CooldownUntil"));
				}
			}

			return state;
		}
	}
}
