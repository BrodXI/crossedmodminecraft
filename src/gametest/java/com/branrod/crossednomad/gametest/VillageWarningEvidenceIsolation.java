package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.VillagerConversionManager;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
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
				copyActivitySigns(world.getServer()));
	}

	public static ConversionSnapshot captureVillagerConversions(ServerWorld world) {
		return ConversionSnapshot.capture(world.getServer());
	}

	/** How loud the bell alarms remembered around this spot are, all together. */
	public static double alarmStrengthAt(ServerWorld world, BlockPos pos) {
		return ActivitySignManager.getNearbySigns(world, pos, 0, 16).stream()
				.filter(sign -> sign.getType() == ActivitySign.Type.ALARM)
				.mapToDouble(ActivitySign::getStrength)
				.sum();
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
		private final List<ActivitySign> activitySigns;

		private Snapshot(
				Map<Object, Object> bellCooldowns,
				Map<Object, Object> villagerWarningSearchCooldowns,
				List<Object> recentWarnings,
				SharedTickBudgetSnapshot fearWorkBudget,
				SharedTickBudgetSnapshot pathProbeBudget,
				List<ActivitySign> activitySigns) {
			this.bellCooldowns = bellCooldowns;
			this.villagerWarningSearchCooldowns = villagerWarningSearchCooldowns;
			this.recentWarnings = recentWarnings;
			this.fearWorkBudget = fearWorkBudget;
			this.pathProbeBudget = pathProbeBudget;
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
}
