package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.ChunkDisturbanceData;
import com.branrod.crossednomad.pressure.ChunkHeatData;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.pressure.VillagerConversionManager;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/** GameTest-only snapshot for the global evidence touched by villager bell warnings. */
public final class VillageWarningEvidenceIsolation {
	private VillageWarningEvidenceIsolation() {
	}

	public static Snapshot capture(ServerWorld world) {
		return new Snapshot(
				copyStaticMap(VillagePressureManager.class, "BELL_COOLDOWNS"),
				copyStaticMap(VillagePressureManager.class, "VILLAGER_WARNING_SEARCH_COOLDOWNS"),
				copyStaticList(VillagePressureManager.class, "RECENT_WARNINGS"),
				SharedTickBudgetSnapshot.capture("VILLAGER_FEAR_WORK_BUDGET"),
				SharedTickBudgetSnapshot.capture("VILLAGER_PATH_PROBE_BUDGET"),
				PressureChunkSnapshot.capture(HeatManager.class, ChunkHeatData.class, world.getServer()),
				PressureChunkSnapshot.capture(DisturbanceManager.class, ChunkDisturbanceData.class, world.getServer()),
				copyActivitySigns(world.getServer()));
	}

	public static ConversionSnapshot captureVillagerConversions(ServerWorld world) {
		return ConversionSnapshot.capture(world.getServer());
	}

	public static int currentVillagerFearWorkBudgetUsed(ServerWorld world) {
		return currentBudgetUsed(world, "VILLAGER_FEAR_WORK_BUDGET");
	}

	public static int currentVillagerPathProbeBudgetUsed(ServerWorld world) {
		return currentBudgetUsed(world, "VILLAGER_PATH_PROBE_BUDGET");
	}

	public static final class Snapshot {
		private final Map<Object, Object> bellCooldowns;
		private final Map<Object, Object> villagerWarningSearchCooldowns;
		private final List<Object> recentWarnings;
		private final SharedTickBudgetSnapshot fearWorkBudget;
		private final SharedTickBudgetSnapshot pathProbeBudget;
		private final PressureChunkSnapshot heat;
		private final PressureChunkSnapshot disturbance;
		private final List<ActivitySign> activitySigns;

		private Snapshot(
				Map<Object, Object> bellCooldowns,
				Map<Object, Object> villagerWarningSearchCooldowns,
				List<Object> recentWarnings,
				SharedTickBudgetSnapshot fearWorkBudget,
				SharedTickBudgetSnapshot pathProbeBudget,
				PressureChunkSnapshot heat,
				PressureChunkSnapshot disturbance,
				List<ActivitySign> activitySigns) {
			this.bellCooldowns = bellCooldowns;
			this.villagerWarningSearchCooldowns = villagerWarningSearchCooldowns;
			this.recentWarnings = recentWarnings;
			this.fearWorkBudget = fearWorkBudget;
			this.pathProbeBudget = pathProbeBudget;
			this.heat = heat;
			this.disturbance = disturbance;
			this.activitySigns = activitySigns;
		}

		public void restore(ServerWorld world) {
			restoreStaticMap(VillagePressureManager.class, "BELL_COOLDOWNS", this.bellCooldowns);
			restoreStaticMap(
					VillagePressureManager.class,
					"VILLAGER_WARNING_SEARCH_COOLDOWNS",
					this.villagerWarningSearchCooldowns);
			restoreStaticList(VillagePressureManager.class, "RECENT_WARNINGS", this.recentWarnings);
			this.fearWorkBudget.restore();
			this.pathProbeBudget.restore();
			this.heat.restore(world.getServer());
			this.disturbance.restore(world.getServer());
			restoreActivitySigns(world.getServer(), this.activitySigns);
		}
	}

	public static final class ConversionSnapshot {
		private final List<NbtCompound> pendingConversions;

		private ConversionSnapshot(List<NbtCompound> pendingConversions) {
			this.pendingConversions = pendingConversions;
		}

		private static ConversionSnapshot capture(MinecraftServer server) {
			Object state = managerState(VillagerConversionManager.class, server);
			List<?> pending = instanceList(state, "pendingConversions");
			List<NbtCompound> copy = new ArrayList<>(pending.size());
			for (Object conversion : pending) {
				copy.add(invokeNbtWriter(conversion));
			}
			return new ConversionSnapshot(copy);
		}

		@SuppressWarnings({"rawtypes", "unchecked"})
		public void restore(ServerWorld world) {
			Object state = managerState(VillagerConversionManager.class, world.getServer());
			List pending = instanceList(state, "pendingConversions");
			pending.clear();
			for (NbtCompound nbt : this.pendingConversions) {
				Object conversion = pendingConversionFromNbt(nbt);
				if (conversion != null) {
					pending.add(conversion);
				}
			}
			((PersistentState) state).markDirty();
		}
	}

	private static List<ActivitySign> copyActivitySigns(MinecraftServer server) {
		Object state = managerState(ActivitySignManager.class, server);
		List<?> signs = instanceList(state, "signs");
		List<ActivitySign> copy = new ArrayList<>(signs.size());
		for (Object sign : signs) {
			copy.add(ActivitySign.fromNbt(((ActivitySign) sign).writeNbt()));
		}
		return copy;
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void restoreActivitySigns(MinecraftServer server, List<ActivitySign> snapshot) {
		Object state = managerState(ActivitySignManager.class, server);
		List signs = instanceList(state, "signs");
		signs.clear();
		for (ActivitySign sign : snapshot) {
			signs.add(ActivitySign.fromNbt(sign.writeNbt()));
		}
		((PersistentState) state).markDirty();
	}

	@SuppressWarnings("unchecked")
	private static Map<Object, Object> copyStaticMap(Class<?> owner, String fieldName) {
		return new HashMap<>((Map<Object, Object>) staticField(owner, fieldName));
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void restoreStaticMap(Class<?> owner, String fieldName, Map<Object, Object> snapshot) {
		Map current = (Map) staticField(owner, fieldName);
		current.keySet().removeIf(key -> !snapshot.containsKey(key));
		current.putAll(snapshot);
	}

	private static List<Object> copyStaticList(Class<?> owner, String fieldName) {
		return new ArrayList<>(staticList(owner, fieldName));
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void restoreStaticList(Class<?> owner, String fieldName, List<Object> snapshot) {
		List current = staticList(owner, fieldName);
		current.clear();
		current.addAll(snapshot);
	}

	private static Object staticField(Class<?> owner, String fieldName) {
		try {
			Field field = owner.getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.get(null);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to snapshot GameTest field " + owner.getSimpleName() + '.' + fieldName, exception);
		}
	}

	private static int currentBudgetUsed(ServerWorld world, String fieldName) {
		Object budget = staticField(VillagePressureManager.class, fieldName);
		long serverTick = longField(budget, "serverTick");
		return serverTick == world.getServer().getTicks() ? intField(budget, "used") : 0;
	}

	private static long longField(Object owner, String fieldName) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.getLong(owner);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect GameTest long field " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
		}
	}

	private static int intField(Object owner, String fieldName) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.getInt(owner);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect GameTest int field " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
		}
	}

	private static void setLongField(Object owner, String fieldName, long value) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			field.setLong(owner, value);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to restore GameTest long field " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
		}
	}

	private static void setIntField(Object owner, String fieldName, int value) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			field.setInt(owner, value);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to restore GameTest int field " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Object> staticList(Class<?> owner, String fieldName) {
		return (List<Object>) staticField(owner, fieldName);
	}

	private static Object managerState(Class<?> manager, MinecraftServer server) {
		try {
			Method method = manager.getDeclaredMethod("getState", MinecraftServer.class);
			method.setAccessible(true);
			return method.invoke(null, server);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to access GameTest pressure state for " + manager.getSimpleName(), exception);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<?> instanceList(Object owner, String fieldName) {
		try {
			Field field = owner.getClass().getDeclaredField(fieldName);
			field.setAccessible(true);
			return (List<?>) field.get(owner);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to access GameTest list " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
		}
	}

	private static NbtCompound invokeNbtWriter(Object value) {
		try {
			Method method = value.getClass().getDeclaredMethod("writeNbt");
			method.setAccessible(true);
			return (NbtCompound) method.invoke(value);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to serialize GameTest value " + value.getClass().getSimpleName(), exception);
		}
	}

	private static Object pendingConversionFromNbt(NbtCompound nbt) {
		try {
			Class<?> type = Class.forName(VillagerConversionManager.class.getName() + "$PendingConversion");
			Method method = type.getDeclaredMethod("fromNbt", NbtCompound.class);
			method.setAccessible(true);
			return method.invoke(null, nbt);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to restore pending villager conversion for GameTest isolation", exception);
		}
	}

	private static final class SharedTickBudgetSnapshot {
		private final String fieldName;
		private final long serverTick;
		private final int used;

		private SharedTickBudgetSnapshot(String fieldName, long serverTick, int used) {
			this.fieldName = fieldName;
			this.serverTick = serverTick;
			this.used = used;
		}

		private static SharedTickBudgetSnapshot capture(String fieldName) {
			Object budget = staticField(VillagePressureManager.class, fieldName);
			return new SharedTickBudgetSnapshot(fieldName, longField(budget, "serverTick"), intField(budget, "used"));
		}

		private void restore() {
			Object budget = staticField(VillagePressureManager.class, this.fieldName);
			setLongField(budget, "serverTick", this.serverTick);
			setIntField(budget, "used", this.used);
		}
	}

	private static final class PressureChunkSnapshot {
		private final Class<?> managerClass;
		private final Class<?> dataClass;
		private final Map<Object, NbtCompound> chunks;

		private PressureChunkSnapshot(Class<?> managerClass, Class<?> dataClass, Map<Object, NbtCompound> chunks) {
			this.managerClass = managerClass;
			this.dataClass = dataClass;
			this.chunks = chunks;
		}

		private static PressureChunkSnapshot capture(Class<?> managerClass, Class<?> dataClass, MinecraftServer server) {
			Object state = managerState(managerClass, server);
			Map<?, ?> current = instanceMap(state, "chunks");
			Map<Object, NbtCompound> snapshot = new HashMap<>(current.size());
			for (Map.Entry<?, ?> entry : current.entrySet()) {
				snapshot.put(entry.getKey(), writeData(entry.getValue()));
			}
			return new PressureChunkSnapshot(managerClass, dataClass, snapshot);
		}

		@SuppressWarnings({"rawtypes", "unchecked"})
		private void restore(MinecraftServer server) {
			Object state = managerState(this.managerClass, server);
			Map current = instanceMap(state, "chunks");
			current.keySet().removeIf(key -> !this.chunks.containsKey(key));
			for (Map.Entry<Object, NbtCompound> entry : this.chunks.entrySet()) {
				current.put(entry.getKey(), readData(this.dataClass, entry.getValue()));
			}
			((PersistentState) state).markDirty();
		}

		@SuppressWarnings("unchecked")
		private static Map<?, ?> instanceMap(Object owner, String fieldName) {
			try {
				Field field = owner.getClass().getDeclaredField(fieldName);
				field.setAccessible(true);
				return (Map<?, ?>) field.get(owner);
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("Unable to access GameTest map " + owner.getClass().getSimpleName() + '.' + fieldName, exception);
			}
		}

		private static NbtCompound writeData(Object value) {
			try {
				Method method = value.getClass().getDeclaredMethod("writeNbt");
				method.setAccessible(true);
				return (NbtCompound) method.invoke(value);
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("Unable to serialize GameTest pressure chunk " + value.getClass().getSimpleName(), exception);
			}
		}

		private static Object readData(Class<?> dataClass, NbtCompound nbt) {
			try {
				Method method = dataClass.getDeclaredMethod("fromNbt", NbtCompound.class);
				method.setAccessible(true);
				return method.invoke(null, nbt);
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("Unable to restore GameTest pressure chunk " + dataClass.getSimpleName(), exception);
			}
		}
	}
}
