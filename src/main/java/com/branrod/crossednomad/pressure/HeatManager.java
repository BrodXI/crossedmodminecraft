package com.branrod.crossednomad.pressure;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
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

public final class HeatManager {
	private static final String STATE_KEY = "crossed_nomad_heat";
	private static final int DECAY_CHECK_INTERVAL_TICKS = 600;
	private static final int ABANDONED_CHUNK_RADIUS = 4;
	private static boolean registered;

	private HeatManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;

		ServerTickEvents.END_SERVER_TICK.register(HeatManager::tickHeat);

		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClient()
					&& hand == Hand.MAIN_HAND
					&& player instanceof ServerPlayerEntity serverPlayer
					&& world instanceof ServerWorld serverWorld) {
				ItemStack stack = player.getStackInHand(hand);
				recordPotentialBlockUse(serverWorld, serverPlayer, stack, hitResult.getBlockPos().offset(hitResult.getSide()));
			}

			return ActionResult.PASS;
		});

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClient() && world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer) {
				recordBlockBreak(serverWorld, serverPlayer, pos, state);
			}
		});

		EntitySleepEvents.START_SLEEPING.register((entity, sleepingPos) -> {
			if (entity instanceof ServerPlayerEntity player && player.getWorld() instanceof ServerWorld world) {
				addHeat(world, sleepingPos, PressureSettings.getHeatBedGain() * 0.75D);
				ActivitySignManager.recordPlayerActivity(player, sleepingPos, ActivitySign.Type.BED, 10.0D);
			}
		});

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F || !(entity.getWorld() instanceof ServerWorld world)) {
				return;
			}

			if (entity instanceof IronGolemEntity) {
				addHeat(world, entity.getBlockPos(), PressureSettings.getHeatKillGain() * 0.38D);
			}

			Entity attacker = source.getAttacker();

			if (attacker instanceof IronGolemEntity) {
				addHeat(world, attacker.getBlockPos(), PressureSettings.getHeatKillGain() * 0.25D);
			}
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.getWorld() instanceof ServerWorld world)) {
				return;
			}

			if (entity instanceof VillagerEntity) {
				addHeat(world, entity.getBlockPos(), PressureSettings.getHeatKillGain() * 3.75D);
				ActivitySignManager.recordSign(world, entity.getBlockPos(), ActivitySign.Type.COMBAT, 12.0D);
			} else if (entity instanceof IronGolemEntity) {
				addHeat(world, entity.getBlockPos(), PressureSettings.getHeatKillGain() * 3.50D);
				ActivitySignManager.recordSign(world, entity.getBlockPos(), ActivitySign.Type.COMBAT, 14.0D);
			}
		});

		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, entity, killedEntity) -> {
			if (entity instanceof ServerPlayerEntity
					&& !(killedEntity instanceof VillagerEntity)
					&& !(killedEntity instanceof IronGolemEntity)) {
				addHeat(world, killedEntity.getBlockPos(), killedEntity instanceof LivingEntity ? PressureSettings.getHeatKillGain() : PressureSettings.getHeatKillGain() * 0.38D);
				ActivitySignManager.recordSign(world, killedEntity.getBlockPos(), ActivitySign.Type.MOB_KILL, killedEntity instanceof LivingEntity ? 7.0D : 3.0D);
			}
		});
	}

	public static ChunkHeatData getHeatData(ServerWorld world, BlockPos pos) {
		return getState(world.getServer()).getOrCreate(HeatChunkKey.from(world, pos));
	}

	public static double getHeat(ServerWorld world, ChunkPos chunkPos) {
		if (!PressureSettings.isHeatEnabled()) {
			return 0.0D;
		}

		ChunkHeatData data = getState(world.getServer()).get(HeatChunkKey.from(world, chunkPos));
		return data == null ? 0.0D : data.getHeat();
	}

	public static ChunkHeatData getHeatData(ServerPlayerEntity player) {
		return getHeatData(player.getServerWorld(), player.getBlockPos());
	}

	public static double getHeat(ServerPlayerEntity player) {
		return PressureSettings.isHeatEnabled() ? getHeatData(player).getHeat() : 0.0D;
	}

	public static HeatLevel getHeatLevel(ServerPlayerEntity player) {
		return HeatLevel.fromHeat(getHeat(player));
	}

	public static void addHeat(ServerPlayerEntity player, double amount) {
		addHeat(player.getServerWorld(), player.getBlockPos(), amount);
	}

	public static void recordVillageBellWarning(ServerWorld world, BlockPos pos) {
		addHeat(world, pos, PressureSettings.getHeatKillGain() * 0.75D);
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.DISTURBANCE, 3.5D);
	}

	public static void recordVillagerConversion(ServerWorld world, BlockPos pos) {
		addHeat(world, pos, PressureSettings.getHeatKillGain());
		ActivitySignManager.recordSign(world, pos, ActivitySign.Type.COMBAT, 4.0D);
	}

	public static void recordCrossedVillageBlockBreak(ServerWorld world, BlockPos pos) {
		addHeat(world, pos, PressureSettings.getHeatBlockBreakGain() * 14.0D);
	}

	public static void setHeat(ServerPlayerEntity player, double amount) {
		if (!PressureSettings.isHeatEnabled()) {
			return;
		}

		HeatState state = getState(player.getServer());
		HeatChunkKey key = HeatChunkKey.from(player.getServerWorld(), player.getBlockPos());

		if (state.getOrCreate(key).setHeat(amount, player.getWorld().getTime())) {
			state.markDirty();
		}
	}

	public static void clearHeat(ServerPlayerEntity player) {
		HeatState state = getState(player.getServer());

		if (state.clear(HeatChunkKey.from(player.getServerWorld(), player.getBlockPos()))) {
			state.markDirty();
		}
	}

	private static void recordPotentialBlockUse(ServerWorld world, ServerPlayerEntity player, ItemStack stack, BlockPos pos) {
		if (stack.isEmpty()) {
			return;
		}

		Item item = stack.getItem();

		if (item instanceof HoeItem) {
			addHeat(world, pos, PressureSettings.getHeatBlockPlaceGain() * 2.67D);
			ActivitySignManager.recordPlayerActivity(player, pos, ActivitySign.Type.FARM, 3.0D);
			return;
		}

		Block block = item instanceof BlockItem ? ((BlockItem) item).getBlock() : Block.getBlockFromItem(item);

		if (block == Blocks.AIR) {
			return;
		}

		BlockState blockState = block.getDefaultState();
		double heatAmount = getBlockPlacementHeat(blockState);
		addHeat(world, pos, heatAmount);
		ActivitySignManager.recordPlayerActivity(player, pos, getBlockActivityType(blockState), Math.max(1.5D, heatAmount * 0.65D));
	}

	private static void recordBlockBreak(ServerWorld world, ServerPlayerEntity player, BlockPos pos, BlockState state) {
		addHeat(world, pos, Math.max(1.2D, getBlockPlacementHeat(state) * PressureSettings.getHeatBlockBreakGain()));
		ActivitySignManager.recordPlayerActivity(player, pos, ActivitySign.Type.BLOCK_BREAK, Math.max(2.0D, getBlockPlacementHeat(state) * 0.45D));
	}

	private static void addHeat(ServerWorld world, BlockPos pos, double amount) {
		if (!PressureSettings.isHeatEnabled() || amount <= 0.0D) {
			return;
		}

		HeatState state = getState(world.getServer());
		ChunkPos center = new ChunkPos(pos);
		int radius = PressureSettings.getHeatSpreadRadius();
		long worldTime = world.getTime();
		boolean changed = false;

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int distance = Math.max(Math.abs(dx), Math.abs(dz));
				double spreadAmount = amount * getHeatSpreadMultiplier(distance);

				if (spreadAmount <= 0.01D) {
					continue;
				}

				ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
				changed |= state.addHeat(HeatChunkKey.from(world, chunk), spreadAmount, worldTime);
			}
		}

		if (changed) {
			state.markDirty();
		}
	}

	private static double getHeatSpreadMultiplier(int distance) {
		return distance <= 0 ? 1.0D : 1.0D / Math.pow(2.0D, distance);
	}

	private static double getBlockPlacementHeat(BlockState state) {
		Block block = state.getBlock();

		if (state.isIn(BlockTags.BEDS)) {
			return PressureSettings.getHeatBedGain();
		}

		if (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.ENDER_CHEST || block == Blocks.BARREL) {
			return PressureSettings.getHeatChestGain();
		}

		if (block == Blocks.FURNACE || block == Blocks.SMOKER || block == Blocks.BLAST_FURNACE) {
			return PressureSettings.getHeatFurnaceGain();
		}

		if (state.isIn(BlockTags.CAMPFIRES)
				|| block == Blocks.TORCH
				|| block == Blocks.WALL_TORCH
				|| block == Blocks.SOUL_TORCH
				|| block == Blocks.SOUL_WALL_TORCH
				|| block == Blocks.LANTERN
				|| block == Blocks.SOUL_LANTERN
				|| block == Blocks.JACK_O_LANTERN
				|| state.getLuminance() >= 8) {
			return PressureSettings.getHeatTorchGain();
		}

		if (state.isIn(BlockTags.CROPS)
				|| block == Blocks.FARMLAND
				|| block == Blocks.WHEAT
				|| block == Blocks.CARROTS
				|| block == Blocks.POTATOES
				|| block == Blocks.BEETROOTS
				|| block == Blocks.TORCHFLOWER_CROP
				|| block == Blocks.OAK_SAPLING
				|| block == Blocks.SPRUCE_SAPLING
				|| block == Blocks.BIRCH_SAPLING
				|| block == Blocks.JUNGLE_SAPLING
				|| block == Blocks.ACACIA_SAPLING
				|| block == Blocks.CHERRY_SAPLING
				|| block == Blocks.DARK_OAK_SAPLING) {
			return PressureSettings.getHeatBlockPlaceGain() * 4.0D;
		}

		return PressureSettings.getHeatBlockPlaceGain();
	}

	private static ActivitySign.Type getBlockActivityType(BlockState state) {
		Block block = state.getBlock();

		if (state.isIn(BlockTags.BEDS)) {
			return ActivitySign.Type.BED;
		}

		if (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.ENDER_CHEST || block == Blocks.BARREL) {
			return ActivitySign.Type.STORAGE;
		}

		if (block == Blocks.FURNACE || block == Blocks.SMOKER || block == Blocks.BLAST_FURNACE) {
			return ActivitySign.Type.FURNACE;
		}

		if (state.isIn(BlockTags.CAMPFIRES)
				|| block == Blocks.TORCH
				|| block == Blocks.WALL_TORCH
				|| block == Blocks.SOUL_TORCH
				|| block == Blocks.SOUL_WALL_TORCH
				|| block == Blocks.LANTERN
				|| block == Blocks.SOUL_LANTERN
				|| block == Blocks.JACK_O_LANTERN
				|| state.getLuminance() >= 8) {
			return ActivitySign.Type.LIGHT;
		}

		if (state.isIn(BlockTags.CROPS)
				|| block == Blocks.FARMLAND
				|| block == Blocks.WHEAT
				|| block == Blocks.CARROTS
				|| block == Blocks.POTATOES
				|| block == Blocks.BEETROOTS
				|| block == Blocks.TORCHFLOWER_CROP) {
			return ActivitySign.Type.FARM;
		}

		return ActivitySign.Type.BLOCK_PLACE;
	}

	private static void tickHeat(MinecraftServer server) {
		if (!PressureSettings.isHeatEnabled() || server.getTicks() % DECAY_CHECK_INTERVAL_TICKS != 0) {
			return;
		}

		HeatState state = getState(server);

		if (state.decay(server, server.getOverworld().getTime())) {
			state.markDirty();
		}
	}

	private static HeatState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(HeatState.TYPE, STATE_KEY);
	}

	private record HeatChunkKey(String dimension, long chunkPos) {
		private static HeatChunkKey from(ServerWorld world, BlockPos pos) {
			return new HeatChunkKey(world.getRegistryKey().getValue().toString(), new ChunkPos(pos).toLong());
		}

		private static HeatChunkKey from(ServerWorld world, ChunkPos chunkPos) {
			return new HeatChunkKey(world.getRegistryKey().getValue().toString(), chunkPos.toLong());
		}

		private static HeatChunkKey fromNbt(NbtCompound nbt) {
			return new HeatChunkKey(nbt.getString("Dimension"), nbt.getLong("Chunk"));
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

			ChunkPos heatChunk = new ChunkPos(this.chunkPos);
			ChunkPos playerChunk = player.getChunkPos();
			return Math.max(Math.abs(heatChunk.x - playerChunk.x), Math.abs(heatChunk.z - playerChunk.z)) <= chunkRadius;
		}
	}

	private static final class HeatState extends PersistentState {
		private static final Type<HeatState> TYPE = new Type<>(HeatState::new, HeatState::fromNbt, null);

		private final Map<HeatChunkKey, ChunkHeatData> chunks = new HashMap<>();

		private ChunkHeatData get(HeatChunkKey key) {
			return this.chunks.get(key);
		}

		private ChunkHeatData getOrCreate(HeatChunkKey key) {
			return this.chunks.computeIfAbsent(key, chunk -> new ChunkHeatData());
		}

		private boolean addHeat(HeatChunkKey key, double amount, long worldTime) {
			return getOrCreate(key).addHeat(amount, worldTime);
		}

		private boolean clear(HeatChunkKey key) {
			return this.chunks.remove(key) != null;
		}

		private boolean decay(MinecraftServer server, long worldTime) {
			boolean changed = false;
			Iterator<Map.Entry<HeatChunkKey, ChunkHeatData>> iterator = this.chunks.entrySet().iterator();

			while (iterator.hasNext()) {
				Map.Entry<HeatChunkKey, ChunkHeatData> entry = iterator.next();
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

			for (Map.Entry<HeatChunkKey, ChunkHeatData> entry : this.chunks.entrySet()) {
				NbtCompound chunkNbt = entry.getValue().writeNbt();
				entry.getKey().writeNbt(chunkNbt);
				chunkList.add(chunkNbt);
			}

			nbt.put("Chunks", chunkList);
			return nbt;
		}

		private static HeatState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			HeatState state = new HeatState();
			NbtList chunkList = nbt.getList("Chunks", NbtElement.COMPOUND_TYPE);

			for (int i = 0; i < chunkList.size(); i++) {
				NbtCompound chunkNbt = chunkList.getCompound(i);

				if (chunkNbt.contains("Dimension") && chunkNbt.contains("Chunk")) {
					state.chunks.put(HeatChunkKey.fromNbt(chunkNbt), ChunkHeatData.fromNbt(chunkNbt));
				}
			}

			return state;
		}

		private static boolean isAbandoned(MinecraftServer server, HeatChunkKey key) {
			for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
				if (!player.isSpectator() && key.isNear(player, ABANDONED_CHUNK_RADIUS)) {
					return false;
				}
			}

			return true;
		}
	}
}
