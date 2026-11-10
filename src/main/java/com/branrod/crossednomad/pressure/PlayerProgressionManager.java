package com.branrod.crossednomad.pressure;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;

/** The strongest equipment milestone a player has reached, retained across deaths and reloads. */
public final class PlayerProgressionManager {
	private static final String STATE_KEY = "crossed_nomad_player_progression";
	private static final int OBSERVATION_INTERVAL_TICKS = 20;
	private static boolean registered;

	public enum Stage {
		EARLY, STONE, IRON, ADVANCED;

		public boolean atLeast(Stage other) {
			return ordinal() >= other.ordinal();
		}
	}

	private PlayerProgressionManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTicks() % OBSERVATION_INTERVAL_TICKS == 0) {
				for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
					if (!player.isSpectator() && !player.isCreative()) {
						getStage(player);
					}
				}
			}
		});
	}

	public static Stage getStage(ServerPlayerEntity player) {
		ProgressState state = getState(player.getServer());
		Stage observed = observe(player);
		Stage previous = state.get(player.getUuid());
		if (observed.ordinal() > previous.ordinal()) {
			state.levels.put(player.getUuid(), observed.ordinal());
			state.markDirty();
			return observed;
		}
		return previous;
	}

	private static Stage observe(ServerPlayerEntity player) {
		int ironArmor = 0;
		int diamondArmor = 0;
		boolean ironChestplate = false;
		boolean diamondChestplate = false;
		boolean ironTool = false;
		boolean stoneTool = false;
		boolean advancedTool = false;
		int ironIngots = 0;
		for (int i = 0; i < player.getInventory().size(); i++) {
			ItemStack stack = player.getInventory().getStack(i);
			Item item = stack.getItem();
			if (isIronArmor(item)) {
				ironArmor++;
				ironChestplate |= item == Items.IRON_CHESTPLATE;
			}
			if (isDiamondArmor(item) || isNetheriteArmor(item)) {
				diamondArmor++;
				diamondChestplate |= item == Items.DIAMOND_CHESTPLATE || item == Items.NETHERITE_CHESTPLATE;
			}
			ironTool |= isIronTool(item);
			stoneTool |= isStoneTool(item);
			advancedTool |= isDiamondTool(item) || isNetheriteTool(item);
			if (item == Items.IRON_INGOT) {
				ironIngots += stack.getCount();
			}
		}
		return stageFor(ironArmor, diamondArmor, ironChestplate, diamondChestplate,
				ironTool, stoneTool, advancedTool, ironIngots);
	}

	static Stage stageFor(int ironArmor, int diamondArmor, boolean ironChestplate,
			boolean diamondChestplate, boolean ironTool, boolean stoneTool,
			boolean advancedTool, int ironIngots) {
		if (diamondChestplate || diamondArmor >= 2 || (advancedTool && ironArmor >= 3)) {
			return Stage.ADVANCED;
		}
		if (ironChestplate || ironArmor >= 2 || diamondArmor > 0 || advancedTool || ironIngots >= 12) {
			return Stage.IRON;
		}
		if (stoneTool || ironTool || ironArmor > 0 || ironIngots > 0) {
			return Stage.STONE;
		}
		return Stage.EARLY;
	}

	private static boolean isStoneTool(Item item) {
		return item == Items.STONE_SWORD || item == Items.STONE_AXE || item == Items.STONE_PICKAXE
				|| item == Items.STONE_SHOVEL || item == Items.STONE_HOE;
	}

	private static boolean isIronTool(Item item) {
		return item == Items.IRON_SWORD || item == Items.IRON_AXE || item == Items.IRON_PICKAXE
				|| item == Items.IRON_SHOVEL || item == Items.IRON_HOE;
	}

	private static boolean isDiamondTool(Item item) {
		return item == Items.DIAMOND_SWORD || item == Items.DIAMOND_AXE || item == Items.DIAMOND_PICKAXE
				|| item == Items.DIAMOND_SHOVEL || item == Items.DIAMOND_HOE;
	}

	private static boolean isNetheriteTool(Item item) {
		return item == Items.NETHERITE_SWORD || item == Items.NETHERITE_AXE || item == Items.NETHERITE_PICKAXE
				|| item == Items.NETHERITE_SHOVEL || item == Items.NETHERITE_HOE;
	}

	private static boolean isIronArmor(Item item) {
		return item == Items.IRON_HELMET || item == Items.IRON_CHESTPLATE
				|| item == Items.IRON_LEGGINGS || item == Items.IRON_BOOTS;
	}

	private static boolean isDiamondArmor(Item item) {
		return item == Items.DIAMOND_HELMET || item == Items.DIAMOND_CHESTPLATE
				|| item == Items.DIAMOND_LEGGINGS || item == Items.DIAMOND_BOOTS;
	}

	private static boolean isNetheriteArmor(Item item) {
		return item == Items.NETHERITE_HELMET || item == Items.NETHERITE_CHESTPLATE
				|| item == Items.NETHERITE_LEGGINGS || item == Items.NETHERITE_BOOTS;
	}

	private static ProgressState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(ProgressState.TYPE, STATE_KEY);
	}

	private static final class ProgressState extends PersistentState {
		private static final Type<ProgressState> TYPE = new Type<>(ProgressState::new, ProgressState::fromNbt, null);
		private final Map<UUID, Integer> levels = new HashMap<>();

		private Stage get(UUID playerId) {
			return Stage.values()[Math.max(0, Math.min(Stage.values().length - 1, levels.getOrDefault(playerId, 0)))];
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList entries = new NbtList();
			for (Map.Entry<UUID, Integer> entry : levels.entrySet()) {
				NbtCompound record = new NbtCompound();
				record.putUuid("Player", entry.getKey());
				record.putInt("Stage", entry.getValue());
				entries.add(record);
			}
			nbt.put("Players", entries);
			return nbt;
		}

		private static ProgressState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			ProgressState state = new ProgressState();
			NbtList entries = nbt.getList("Players", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < entries.size(); i++) {
				NbtCompound record = entries.getCompound(i);
				if (record.containsUuid("Player")) {
					state.levels.put(record.getUuid("Player"), record.getInt("Stage"));
				}
			}
			return state;
		}
	}
}
