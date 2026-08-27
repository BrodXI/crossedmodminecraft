package com.branrod.crossednomad.pressure;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

public final class DisturbanceManager {
	private static final String STATE_KEY = "crossed_nomad_disturbance";
	private static final int DECAY_CHECK_INTERVAL_TICKS = 200;
	private static final int ABANDONED_CHUNK_RADIUS = 3;
	private static boolean registered;

	private DisturbanceManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;

		ServerTickEvents.END_SERVER_TICK.register(DisturbanceManager::tickDisturbance);

		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClient()
					&& hand == Hand.MAIN_HAND
					&& player instanceof ServerPlayerEntity
					&& world instanceof ServerWorld serverWorld) {
				BlockPos pos = hitResult.getBlockPos();
				BlockState state = world.getBlockState(pos);
				ItemStack stack = player.getStackInHand(hand);

				if (state.isOf(Blocks.BELL)) {
					addDisturbance(serverWorld, pos, PressureSettings.getDisturbanceBellGain());
					ActivitySignManager.recordSign(serverWorld, pos, ActivitySign.Type.DISTURBANCE, 8.0D);
				}

				if (state.isOf(Blocks.TNT) && (stack.isOf(Items.FLINT_AND_STEEL) || stack.isOf(Items.FIRE_CHARGE))) {
					addDisturbance(serverWorld, pos, PressureSettings.getDisturbanceExplosionGain());
					ActivitySignManager.recordSign(serverWorld, pos, ActivitySign.Type.EXPLOSION, 18.0D);
				}
			}

			return ActionResult.PASS;
		});

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F || !(entity.getWorld() instanceof ServerWorld world)) {
				return;
			}

			Entity attacker = source.getAttacker();

			if (attacker == null || attacker == entity) {
				return;
			}

			double fightNoise = Math.min(10.0D, 1.0D + damageTaken * 0.4D);

			if (entity instanceof IronGolemEntity || attacker instanceof IronGolemEntity) {
				fightNoise += 5.0D;
			}

			addDisturbance(world, entity.getBlockPos(), fightNoise);
			ActivitySignManager.recordSign(world, entity.getBlockPos(), ActivitySign.Type.COMBAT, Math.max(3.0D, fightNoise * 0.75D));
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.getWorld() instanceof ServerWorld world) {
				addDeathDisturbance(world, entity.getBlockPos(), getDeathDisturbance(entity));
				ActivitySignManager.recordSign(world, entity.getBlockPos(), ActivitySign.Type.MOB_KILL, Math.max(4.0D, getDeathDisturbance(entity) * 0.22D));
			}
		});
	}

	public static ChunkDisturbanceData getDisturbanceData(ServerWorld world, BlockPos pos) {
		return getState(world.getServer()).getOrCreate(DisturbanceChunkKey.from(world, pos));
	}

	public static double getDisturbance(ServerWorld world, ChunkPos chunkPos) {
		if (!PressureSettings.isDisturbanceEnabled()) {
			return 0.0D;
		}

		ChunkDisturbanceData data = getState(world.getServer()).get(DisturbanceChunkKey.from(world, chunkPos));
		return data == null ? 0.0D : data.getDisturbance();
	}

	public static ChunkDisturbanceData getDisturbanceData(ServerPlayerEntity player) {
		return getDisturbanceData(player.getServerWorld(), player.getBlockPos());
	}

	public static double getDisturbance(ServerPlayerEntity player) {
		return PressureSettings.isDisturbanceEnabled() ? getDisturbanceData(player).getDisturbance() : 0.0D;
	}

	public static DisturbanceLevel getDisturbanceLevel(ServerPlayerEntity player) {
		return DisturbanceLevel.fromDisturbance(getDisturbance(player));
	}

	public static void addDisturbance(ServerPlayerEntity player, double amount) {
		addDisturbance(player.getServerWorld(), player.getBlockPos(), amount);
	}

	public static void setDisturbance(ServerPlayerEntity player, double amount) {
		if (!PressureSettings.isDisturbanceEnabled()) {
			return;
		}

		DisturbanceState state = getState(player.getServer());
		DisturbanceChunkKey key = DisturbanceChunkKey.from(player.getServerWorld(), player.getBlockPos());

		if (state.getOrCreate(key).setDisturbance(amount, player.getWorld().getTime())) {
			state.markDirty();
		}
	}

	public static void clearDisturbance(ServerPlayerEntity player) {
		DisturbanceState state = getState(player.getServer());

		if (state.clear(DisturbanceChunkKey.from(player.getServerWorld(), player.getBlockPos()))) {
			state.markDirty();
		}
	}

	public static void recordCrossedBlockBreak(ServerWorld world, BlockPos pos) {
		recordCrossedBlockBreak(world, pos, world.getBlockState(pos));
	}

	public static void recordCrossedBlockBreak(ServerWorld world, BlockPos pos, BlockState state) {
		if (VillagePressureManager.isVillageSignBlock(state)) {
			recordCrossedVillageBlockBreak(world, pos);
			return;
		}

		addDisturbance(world, pos, PressureSettings.getDisturbanceCrossedBreakingGain());
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.CROSSED_BREAK, 7.0D);
	}

	public static void recordVillageBellWarning(ServerWorld world, BlockPos pos) {
		addDisturbance(world, pos, PressureSettings.getDisturbanceBellGain() * 1.27D);
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.DISTURBANCE, 10.0D);
	}

	public static void recordCrossedVillageBlockBreak(ServerWorld world, BlockPos pos) {
		addDisturbance(world, pos, PressureSettings.getDisturbanceCrossedBreakingGain() * 1.72D);
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.CROSSED_BREAK, 11.0D);
		HeatManager.recordCrossedVillageBlockBreak(world, pos);
	}

	public static void recordVillagerConversion(ServerWorld world, BlockPos pos) {
		addDisturbance(world, pos, PressureSettings.getDisturbanceDeathGain() * 1.33D);
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.DISTURBANCE, 6.0D);
		HeatManager.recordVillagerConversion(world, pos);
	}

	private static double getDeathDisturbance(LivingEntity entity) {
		double base = PressureSettings.getDisturbanceDeathGain();

		if (entity instanceof IronGolemEntity) {
			return base * 4.58D;
		}

		if (entity instanceof VillagerEntity) {
			return base * 3.75D;
		}

		if (entity instanceof ServerPlayerEntity) {
			return base * 2.92D;
		}

		if (entity instanceof PassiveEntity) {
			return base * 1.67D;
		}

		if (entity instanceof HostileEntity) {
			return base * 1.17D;
		}

		return base;
	}

	private static void addDisturbance(ServerWorld world, BlockPos pos, double amount) {
		if (!PressureSettings.isDisturbanceEnabled() || amount <= 0.0D) {
			return;
		}

		DisturbanceState state = getState(world.getServer());
		ChunkPos center = new ChunkPos(pos);
		int radius = PressureSettings.getDisturbanceSpreadRadius();
		long worldTime = world.getTime();
		boolean changed = false;

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int distance = Math.max(Math.abs(dx), Math.abs(dz));
				double multiplier = getDisturbanceSpreadMultiplier(distance);
				double spreadAmount = amount * multiplier;

				if (spreadAmount <= 0.01D) {
					continue;
				}

				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				changed |= state.addDisturbance(DisturbanceChunkKey.from(world, chunk), spreadAmount, worldTime);
			}
		}

		if (changed) {
			state.markDirty();
		}
	}

	private static void addDeathDisturbance(ServerWorld world, BlockPos pos, double amount) {
		if (!PressureSettings.isDisturbanceEnabled() || amount <= 0.0D) {
			return;
		}

		DisturbanceState state = getState(world.getServer());
		ChunkPos center = new ChunkPos(pos);
		int radius = PressureSettings.getDisturbanceSpreadRadius();
		long worldTime = world.getTime();
		boolean changed = false;

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int distance = Math.max(Math.abs(dx), Math.abs(dz));
				double multiplier = getDisturbanceSpreadMultiplier(distance);
				double spreadAmount = amount * multiplier;

				if (spreadAmount <= 0.01D) {
					continue;
				}

				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				changed |= state.addDeathDisturbance(DisturbanceChunkKey.from(world, chunk), spreadAmount, worldTime, multiplier);
			}
		}

		if (changed) {
			state.markDirty();
		}
	}

	private static double getDisturbanceSpreadMultiplier(int distance) {
		return switch (distance) {
			case 0 -> 1.0D;
			case 1 -> 0.60D;
			case 2 -> 0.30D;
			case 3 -> 0.10D;
			default -> Math.max(0.02D, 0.10D / Math.pow(2.0D, distance - 3));
		};
	}

	private static void tickDisturbance(MinecraftServer server) {
		if (!PressureSettings.isDisturbanceEnabled() || server.getTicks() % DECAY_CHECK_INTERVAL_TICKS != 0) {
			return;
		}

		DisturbanceState state = getState(server);

		if (state.decay(server, server.getOverworld().getTime())) {
			state.markDirty();
		}
	}

	private static DisturbanceState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(DisturbanceState.TYPE, STATE_KEY);
	}

	private record DisturbanceChunkKey(String dimension, long chunkPos) {
		private static DisturbanceChunkKey from(ServerWorld world, BlockPos pos) {
			return new DisturbanceChunkKey(world.getRegistryKey().getValue().toString(), new ChunkPos(pos).toLong());
		}

		private static DisturbanceChunkKey from(ServerWorld world, ChunkPos chunkPos) {
			return new DisturbanceChunkKey(world.getRegistryKey().getValue().toString(), chunkPos.toLong());
		}

		private static DisturbanceChunkKey fromNbt(NbtCompound nbt) {
			return new DisturbanceChunkKey(nbt.getString("Dimension"), nbt.getLong("Chunk"));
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

			ChunkPos disturbanceChunk = new ChunkPos(this.chunkPos);
			ChunkPos playerChunk = player.getChunkPos();
			return Math.max(Math.abs(disturbanceChunk.x - playerChunk.x), Math.abs(disturbanceChunk.z - playerChunk.z)) <= chunkRadius;
		}
	}

	private static final class DisturbanceState extends PersistentState {
		private static final Type<DisturbanceState> TYPE = new Type<>(DisturbanceState::new, DisturbanceState::fromNbt, null);

		private final Map<DisturbanceChunkKey, ChunkDisturbanceData> chunks = new HashMap<>();

		private ChunkDisturbanceData get(DisturbanceChunkKey key) {
			return this.chunks.get(key);
		}

		private ChunkDisturbanceData getOrCreate(DisturbanceChunkKey key) {
			return this.chunks.computeIfAbsent(key, chunk -> new ChunkDisturbanceData());
		}

		private boolean addDisturbance(DisturbanceChunkKey key, double amount, long worldTime) {
			return getOrCreate(key).addDisturbance(amount, worldTime);
		}

		private boolean addDeathDisturbance(DisturbanceChunkKey key, double amount, long worldTime, double bonusScale) {
			return getOrCreate(key).addDeathDisturbance(amount, worldTime, bonusScale);
		}

		private boolean clear(DisturbanceChunkKey key) {
			return this.chunks.remove(key) != null;
		}

		private boolean decay(MinecraftServer server, long worldTime) {
			boolean changed = false;
			Iterator<Map.Entry<DisturbanceChunkKey, ChunkDisturbanceData>> iterator = this.chunks.entrySet().iterator();

			while (iterator.hasNext()) {
				Map.Entry<DisturbanceChunkKey, ChunkDisturbanceData> entry = iterator.next();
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

			for (Map.Entry<DisturbanceChunkKey, ChunkDisturbanceData> entry : this.chunks.entrySet()) {
				NbtCompound chunkNbt = entry.getValue().writeNbt();
				entry.getKey().writeNbt(chunkNbt);
				chunkList.add(chunkNbt);
			}

			nbt.put("Chunks", chunkList);
			return nbt;
		}

		private static DisturbanceState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			DisturbanceState state = new DisturbanceState();
			NbtList chunkList = nbt.getList("Chunks", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < chunkList.size(); i++) {
				NbtCompound chunkNbt = chunkList.getCompound(i);

				if (chunkNbt.contains("Dimension") && chunkNbt.contains("Chunk")) {
					state.chunks.put(DisturbanceChunkKey.fromNbt(chunkNbt), ChunkDisturbanceData.fromNbt(chunkNbt));
				}
			}

			return state;
		}

		private static boolean isAbandoned(MinecraftServer server, DisturbanceChunkKey key) {
			for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
				if (!player.isSpectator() && key.isNear(player, ABANDONED_CHUNK_RADIUS)) {
					return false;
				}
			}

			return true;
		}
	}
}
