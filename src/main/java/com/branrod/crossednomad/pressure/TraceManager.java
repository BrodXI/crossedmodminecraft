package com.branrod.crossednomad.pressure;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.world.PersistentState;

public final class TraceManager {
	private static final String STATE_KEY = "crossed_nomad_trace";
	private static final int TRACE_RESIDUE_TICK_INTERVAL = 20;
	private static final int TRACE_PRUNE_INTERVAL_TICKS = 1200;
	private static final long OFFLINE_TRACE_RETENTION_TICKS = 30L * 24_000L;
	private static final int MAX_RETAINED_OFFLINE_TRACE_RECORDS = 4096;
	private static boolean registered;

	private TraceManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;

		ServerTickEvents.END_SERVER_TICK.register(TraceManager::tickPlayers);

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClient() && player instanceof ServerPlayerEntity serverPlayer) {
				recordMining(serverPlayer);
			}
		});

		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (!world.isClient() && player instanceof ServerPlayerEntity serverPlayer && entity.isAlive()) {
				recordAttack(serverPlayer);
			}

			return ActionResult.PASS;
		});

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayerEntity player && damageTaken > 0.0F) {
				recordDamageTaken(player, damageTaken);
			}

			Entity attacker = source.getAttacker();

			if (attacker instanceof ServerPlayerEntity player && attacker != entity && damageTaken > 0.0F) {
				recordAttack(player);
			}
		});

		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, entity, killedEntity) -> {
			if (entity instanceof ServerPlayerEntity player) {
				recordKill(player);
			}
		});
	}

	public static PlayerTraceData getTraceData(ServerPlayerEntity player) {
		return getState(player.getServer()).getOrCreate(player.getUuid());
	}

	public static double getTrace(ServerPlayerEntity player) {
		return PressureSettings.isTraceEnabled() ? getTraceData(player).getTrace() : 0.0D;
	}

	public static String getDangerLevel(ServerPlayerEntity player) {
		return PressureSettings.isTraceEnabled() ? getTraceData(player).getDangerLevel() : "Low";
	}

	private static void tickPlayers(MinecraftServer server) {
		TraceState state = getState(server);
		boolean dirty = false;
		boolean pruneTick = server.getTicks() % TRACE_PRUNE_INTERVAL_TICKS == 0;
		Set<UUID> onlinePlayers = pruneTick ? new HashSet<>() : null;

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (onlinePlayers != null) {
				onlinePlayers.add(player.getUuid());
			}
			if (PressureSettings.isTraceEnabled() && !player.isSpectator() && state.getOrCreate(player.getUuid()).tick(player, player.getWorld().getTime())) {
				dirty = true;
			}

			if (PressureSettings.isTraceEnabled() && !player.isSpectator() && server.getTicks() % TRACE_RESIDUE_TICK_INTERVAL == 0 && player.isSprinting()) {
				TraceResidueManager.addResidue(player.getServerWorld(), player.getBlockPos(), PressureSettings.getTraceSprintGain());
				ActivitySignManager.recordPlayerActivity(player, ActivitySign.Type.TRACE_RESIDUE, 0.45D);
			}
		}

		if (pruneTick
				&& pruneOfflineTraceRecords(state.players, onlinePlayers,
						server.getOverworld().getTime(), MAX_RETAINED_OFFLINE_TRACE_RECORDS) > 0) {
			dirty = true;
		}

		if (dirty) {
			state.markDirty();
		}
	}

	static int pruneOfflineTraceRecords(Map<UUID, PlayerTraceData> players, Set<UUID> onlinePlayers,
			long now, int maxOfflineRecords) {
		int before = players.size();
		players.entrySet().removeIf(entry -> !onlinePlayers.contains(entry.getKey())
				&& entry.getValue().getLastTickTime() >= 0L
				&& now - entry.getValue().getLastTickTime() > OFFLINE_TRACE_RETENTION_TICKS);

		int offline = 0;
		for (UUID playerId : players.keySet()) {
			if (!onlinePlayers.contains(playerId)) { offline++; }
		}
		int overflow = offline - Math.max(0, maxOfflineRecords);
		if (overflow > 0) {
			var oldest = players.entrySet().stream()
					.filter(entry -> !onlinePlayers.contains(entry.getKey()))
					.sorted(Comparator.comparingLong(entry -> entry.getValue().getLastTickTime()))
					.limit(overflow)
					.map(Map.Entry::getKey)
					.toList();
			oldest.forEach(players::remove);
		}
		return before - players.size();
	}

	private static void recordMining(ServerPlayerEntity player) {
		if (PressureSettings.isTraceEnabled()) {
			TraceState state = getState(player.getServer());

			if (state.getOrCreate(player.getUuid()).recordMining(player, player.getWorld().getTime())) {
				state.markDirty();
			}

			TraceResidueManager.addResidue(player.getServerWorld(), player.getBlockPos(), PressureSettings.getTraceBlockBreakGain() * 0.90D);
		}

		ActivitySignManager.recordPlayerActivity(player, ActivitySign.Type.BLOCK_BREAK, 4.0D);
	}

	private static void recordAttack(ServerPlayerEntity player) {
		if (PressureSettings.isTraceEnabled()) {
			TraceState state = getState(player.getServer());

			if (state.getOrCreate(player.getUuid()).recordAttack(player, player.getWorld().getTime())) {
				state.markDirty();
			}

			TraceResidueManager.addResidue(player.getServerWorld(), player.getBlockPos(), PressureSettings.getTraceCombatGain() * 0.88D);
		}

		ActivitySignManager.recordPlayerActivity(player, ActivitySign.Type.COMBAT, 4.5D);
	}

	private static void recordDamageTaken(ServerPlayerEntity player, float damageTaken) {
		if (PressureSettings.isTraceEnabled()) {
			TraceState state = getState(player.getServer());

			if (state.getOrCreate(player.getUuid()).recordDamageTaken(player, player.getWorld().getTime(), damageTaken)) {
				state.markDirty();
			}

			TraceResidueManager.addResidue(player.getServerWorld(), player.getBlockPos(), 2.0D + Math.min(3.0D, damageTaken * 0.25D));
		}

		ActivitySignManager.recordPlayerActivity(player, ActivitySign.Type.COMBAT, 5.5D + Math.min(4.0D, damageTaken * 0.35D));
	}

	private static void recordKill(ServerPlayerEntity player) {
		if (PressureSettings.isTraceEnabled()) {
			TraceState state = getState(player.getServer());

			if (state.getOrCreate(player.getUuid()).recordKill(player, player.getWorld().getTime())) {
				state.markDirty();
			}

			TraceResidueManager.addResidue(player.getServerWorld(), player.getBlockPos(), PressureSettings.getTraceCombatGain() * 2.80D);
		}

		ActivitySignManager.recordPlayerActivity(player, ActivitySign.Type.MOB_KILL, 8.5D);
	}

	private static TraceState getState(MinecraftServer server) {
		ServerWorld overworld = server.getOverworld();
		return overworld.getPersistentStateManager().getOrCreate(TraceState.TYPE, STATE_KEY);
	}

	private static final class TraceState extends PersistentState {
		private static final Type<TraceState> TYPE = new Type<>(TraceState::new, TraceState::fromNbt, null);

		private final Map<UUID, PlayerTraceData> players = new HashMap<>();

		private PlayerTraceData getOrCreate(UUID playerUuid) {
			return this.players.computeIfAbsent(playerUuid, uuid -> new PlayerTraceData());
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList playerList = new NbtList();

			for (Map.Entry<UUID, PlayerTraceData> entry : this.players.entrySet()) {
				NbtCompound playerNbt = new NbtCompound();
				playerNbt.putUuid("Player", entry.getKey());
				playerNbt.put("Trace", entry.getValue().writeNbt());
				playerList.add(playerNbt);
			}

			nbt.put("Players", playerList);
			return nbt;
		}

		private static TraceState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			TraceState state = new TraceState();
			NbtList playerList = nbt.getList("Players", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < playerList.size(); i++) {
				NbtCompound playerNbt = playerList.getCompound(i);

				if (playerNbt.containsUuid("Player") && playerNbt.contains("Trace", NbtElement.COMPOUND_TYPE)) {
					state.players.put(playerNbt.getUuid("Player"), PlayerTraceData.fromNbt(playerNbt.getCompound("Trace")));
				}
			}

			return state;
		}
	}
}
