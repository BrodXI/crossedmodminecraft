package com.branrod.crossednomad.pressure;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;

public final class TraceResidueManager {
	private static final String STATE_KEY = "crossed_nomad_trace_residue";
	private static final int DECAY_CHECK_INTERVAL_TICKS = 200;
	private static final int ABANDONED_CHUNK_RADIUS = 3;
	private static boolean registered;

	private TraceResidueManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(TraceResidueManager::tickResidue);
	}

	public static ChunkTraceResidueData getResidueData(ServerWorld world, BlockPos pos) {
		return getState(world.getServer()).getOrCreate(TraceResidueChunkKey.from(world, pos));
	}

	public static double getResidue(ServerWorld world, ChunkPos chunkPos) {
		if (!PressureSettings.isTraceEnabled()) {
			return 0.0D;
		}

		ChunkTraceResidueData data = getState(world.getServer()).get(TraceResidueChunkKey.from(world, chunkPos));
		return data == null ? 0.0D : data.getResidue();
	}

	public static void addResidue(ServerWorld world, BlockPos pos, double amount) {
		if (!PressureSettings.isTraceEnabled() || amount <= 0.0D) {
			return;
		}

		TraceResidueState state = getState(world.getServer());
		ChunkPos center = new ChunkPos(pos);
		int radius = PressureSettings.getTraceResidueSpreadRadius();
		long worldTime = world.getTime();
		boolean changed = false;

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int distance = Math.max(Math.abs(dx), Math.abs(dz));
				double spreadAmount = amount * getTraceResidueMultiplier(distance);

				if (spreadAmount <= 0.01D) {
					continue;
				}

				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				changed |= state.addResidue(TraceResidueChunkKey.from(world, chunk), spreadAmount, worldTime);
			}
		}

		if (changed) {
			state.markDirty();
		}
	}

	private static double getTraceResidueMultiplier(int distance) {
		if (distance <= 0) {
			return 1.0D;
		}

		if (distance == 1) {
			return 0.35D;
		}

		return Math.max(0.05D, 0.15D / Math.pow(2.0D, distance - 2));
	}

	private static void tickResidue(MinecraftServer server) {
		if (!PressureSettings.isTraceEnabled() || server.getTicks() % DECAY_CHECK_INTERVAL_TICKS != 0) {
			return;
		}

		TraceResidueState state = getState(server);

		if (state.decay(server, server.getOverworld().getTime())) {
			state.markDirty();
		}
	}

	private static TraceResidueState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(TraceResidueState.TYPE, STATE_KEY);
	}

	private record TraceResidueChunkKey(String dimension, long chunkPos) {
		private static TraceResidueChunkKey from(ServerWorld world, BlockPos pos) {
			return new TraceResidueChunkKey(world.getRegistryKey().getValue().toString(), new ChunkPos(pos).toLong());
		}

		private static TraceResidueChunkKey from(ServerWorld world, ChunkPos chunkPos) {
			return new TraceResidueChunkKey(world.getRegistryKey().getValue().toString(), chunkPos.toLong());
		}

		private static TraceResidueChunkKey fromNbt(NbtCompound nbt) {
			return new TraceResidueChunkKey(nbt.getString("Dimension"), nbt.getLong("Chunk"));
		}

		private void writeNbt(NbtCompound nbt) {
			nbt.putString("Dimension", this.dimension);
			nbt.putLong("Chunk", this.chunkPos);
		}

		private boolean isNear(ServerPlayerEntity player, int chunkRadius) {
			Identifier playerDimension = player.getWorld().getRegistryKey().getValue();

			if (!this.dimension.equals(playerDimension.toString())) {
				return false;
			}

			ChunkPos residueChunk = new ChunkPos(this.chunkPos);
			ChunkPos playerChunk = player.getChunkPos();
			return Math.max(Math.abs(residueChunk.x - playerChunk.x), Math.abs(residueChunk.z - playerChunk.z)) <= chunkRadius;
		}
	}

	private static final class TraceResidueState extends PersistentState {
		private static final Type<TraceResidueState> TYPE = new Type<>(TraceResidueState::new, TraceResidueState::fromNbt, null);

		private final Map<TraceResidueChunkKey, ChunkTraceResidueData> chunks = new HashMap<>();

		private ChunkTraceResidueData get(TraceResidueChunkKey key) {
			return this.chunks.get(key);
		}

		private ChunkTraceResidueData getOrCreate(TraceResidueChunkKey key) {
			return this.chunks.computeIfAbsent(key, chunk -> new ChunkTraceResidueData());
		}

		private boolean addResidue(TraceResidueChunkKey key, double amount, long worldTime) {
			return getOrCreate(key).addResidue(amount, worldTime);
		}

		private boolean decay(MinecraftServer server, long worldTime) {
			boolean changed = false;
			Iterator<Map.Entry<TraceResidueChunkKey, ChunkTraceResidueData>> iterator = this.chunks.entrySet().iterator();

			while (iterator.hasNext()) {
				Map.Entry<TraceResidueChunkKey, ChunkTraceResidueData> entry = iterator.next();
				boolean abandoned = isAbandoned(server, entry.getKey());

				if (entry.getValue().decay(worldTime, abandoned)) {
					changed = true;
				}

				if (entry.getValue().isEmpty()) {
					iterator.remove();
					changed = true;
				}
			}

			return changed;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList chunkList = new NbtList();

			for (Map.Entry<TraceResidueChunkKey, ChunkTraceResidueData> entry : this.chunks.entrySet()) {
				NbtCompound chunkNbt = entry.getValue().writeNbt();
				entry.getKey().writeNbt(chunkNbt);
				chunkList.add(chunkNbt);
			}

			nbt.put("Chunks", chunkList);
			return nbt;
		}

		private static TraceResidueState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			TraceResidueState state = new TraceResidueState();
			NbtList chunkList = nbt.getList("Chunks", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < chunkList.size(); i++) {
				NbtCompound chunkNbt = chunkList.getCompound(i);

				if (chunkNbt.contains("Dimension") && chunkNbt.contains("Chunk")) {
					state.chunks.put(TraceResidueChunkKey.fromNbt(chunkNbt), ChunkTraceResidueData.fromNbt(chunkNbt));
				}
			}

			return state;
		}

		private static boolean isAbandoned(MinecraftServer server, TraceResidueChunkKey key) {
			for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
				if (!player.isSpectator() && key.isNear(player, ABANDONED_CHUNK_RADIUS)) {
					return false;
				}
			}

			return true;
		}
	}
}
