package com.branrod.crossednomad.entity;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/**
 * Keeps a finite investigation deadline from expiring in the middle of
 * legitimate terrain-access work.
 *
 * <p>The watchdog deliberately does not decide whether terrain access is
 * active. The owning entity supplies that fact from its terrain goal. This
 * class only provides the bounded timing policy: a newly-started terrain job
 * receives one no-progress window, meaningful active movement refreshes that window,
 * and an active job receives a persisted continuation window long enough to
 * survive its configured recovery/replan cycle. The natural persisted deadline
 * is not rewritten. A job that neither moves nor finishes still expires after
 * the no-progress window, while a separate non-refreshable hard deadline bounds
 * even continuously moving or oscillating work. Inactive work retains only a
 * short transition grace, without shortening the natural deadline.</p>
 */
final class TerrainObjectiveWatchdog {
	private static final double MOVEMENT_PROGRESS_SQUARED = 0.25D;
	private static final long INACTIVE_GRACE_TICKS = 40L;
	private static final String NATURAL_DEADLINE_KEY = "NaturalDeadline";
	private static final String PROTECTED_DEADLINE_KEY = "ProtectedDeadline";
	private static final String HARD_DEADLINE_KEY = "HardDeadline";
	private static final String LAST_PROGRESS_TICK_KEY = "LastProgressTick";
	private static final String LAST_ACTIVE_WORK_TICK_KEY = "LastActiveWorkTick";
	private static final String LAST_PROGRESS_X_KEY = "LastProgressX";
	private static final String LAST_PROGRESS_Y_KEY = "LastProgressY";
	private static final String LAST_PROGRESS_Z_KEY = "LastProgressZ";
	private static final String TERRAIN_WORK_OBSERVED_KEY = "TerrainWorkObserved";

	private long naturalDeadline = -1L;
	private long protectedDeadline = -1L;
	private long hardTerrainDeadline = -1L;
	private long lastProgressTick = -1L;
	private long lastActiveWorkTick = -1L;
	private boolean workActiveLastUpdate;
	private double lastProgressX;
	private double lastProgressY;
	private double lastProgressZ;
	private boolean terrainWorkObserved;

	void reset(long now, long naturalDeadline, double x, double y, double z) {
		this.naturalDeadline = naturalDeadline;
		this.protectedDeadline = naturalDeadline;
		this.hardTerrainDeadline = -1L;
		this.lastProgressTick = now;
		this.lastActiveWorkTick = -1L;
		this.workActiveLastUpdate = false;
		this.lastProgressX = x;
		this.lastProgressY = y;
		this.lastProgressZ = z;
		this.terrainWorkObserved = false;
	}

	void clear() {
		this.naturalDeadline = -1L;
		this.protectedDeadline = -1L;
		this.hardTerrainDeadline = -1L;
		this.lastProgressTick = -1L;
		this.lastActiveWorkTick = -1L;
		this.workActiveLastUpdate = false;
		this.lastProgressX = 0.0D;
		this.lastProgressY = 0.0D;
		this.lastProgressZ = 0.0D;
		this.terrainWorkObserved = false;
	}

	void writeNbt(NbtCompound root, String key) {
		if (root == null || key == null || key.isBlank() || this.lastProgressTick < 0L) {
			return;
		}

		NbtCompound state = new NbtCompound();
		state.putLong(NATURAL_DEADLINE_KEY, this.naturalDeadline);
		state.putLong(PROTECTED_DEADLINE_KEY, this.protectedDeadline);
		state.putLong(HARD_DEADLINE_KEY, this.hardTerrainDeadline);
		state.putLong(LAST_PROGRESS_TICK_KEY, this.lastProgressTick);
		state.putLong(LAST_ACTIVE_WORK_TICK_KEY, this.lastActiveWorkTick);
		state.putDouble(LAST_PROGRESS_X_KEY, this.lastProgressX);
		state.putDouble(LAST_PROGRESS_Y_KEY, this.lastProgressY);
		state.putDouble(LAST_PROGRESS_Z_KEY, this.lastProgressZ);
		state.putBoolean(TERRAIN_WORK_OBSERVED_KEY, this.terrainWorkObserved);
		root.put(key, state);
	}

	void readNbt(
			NbtCompound root,
			String key,
			long now,
			long expectedNaturalDeadline,
			double currentX,
			double currentY,
			double currentZ,
			long maximumTotalTerrainTicks) {
		if (root == null
				|| key == null
				|| !root.contains(key, NbtElement.COMPOUND_TYPE)) {
			reset(now, expectedNaturalDeadline, currentX, currentY, currentZ);
			return;
		}

		NbtCompound state = root.getCompound(key);
		if (!state.contains(NATURAL_DEADLINE_KEY, NbtElement.LONG_TYPE)
				|| !state.contains(PROTECTED_DEADLINE_KEY, NbtElement.LONG_TYPE)
				|| !state.contains(HARD_DEADLINE_KEY, NbtElement.LONG_TYPE)
				|| !state.contains(LAST_PROGRESS_TICK_KEY, NbtElement.LONG_TYPE)
				|| !state.contains(LAST_PROGRESS_X_KEY, NbtElement.DOUBLE_TYPE)
				|| !state.contains(LAST_PROGRESS_Y_KEY, NbtElement.DOUBLE_TYPE)
				|| !state.contains(LAST_PROGRESS_Z_KEY, NbtElement.DOUBLE_TYPE)
				|| !state.contains(TERRAIN_WORK_OBSERVED_KEY, NbtElement.BYTE_TYPE)) {
			reset(now, expectedNaturalDeadline, currentX, currentY, currentZ);
			return;
		}

		long storedNaturalDeadline = state.getLong(NATURAL_DEADLINE_KEY);
		double storedX = state.getDouble(LAST_PROGRESS_X_KEY);
		double storedY = state.getDouble(LAST_PROGRESS_Y_KEY);
		double storedZ = state.getDouble(LAST_PROGRESS_Z_KEY);
		if (storedNaturalDeadline != expectedNaturalDeadline
				|| !Double.isFinite(storedX)
				|| !Double.isFinite(storedY)
				|| !Double.isFinite(storedZ)) {
			reset(now, expectedNaturalDeadline, currentX, currentY, currentZ);
			return;
		}

		boolean observed = state.getBoolean(TERRAIN_WORK_OBSERVED_KEY);
		long storedHardDeadline = state.getLong(HARD_DEADLINE_KEY);
		if (observed && storedHardDeadline < 0L) {
			reset(now, expectedNaturalDeadline, currentX, currentY, currentZ);
			return;
		}

		long maximumAllowedHardDeadline = saturatedAdd(
				now,
				Math.max(1L, maximumTotalTerrainTicks));
		this.naturalDeadline = expectedNaturalDeadline;
		this.hardTerrainDeadline = observed
				? Math.min(storedHardDeadline, maximumAllowedHardDeadline)
				: -1L;
		long maximumEffectiveDeadline = Math.max(
				this.naturalDeadline,
				this.hardTerrainDeadline);
		this.protectedDeadline = Math.max(
				this.naturalDeadline,
				Math.min(state.getLong(PROTECTED_DEADLINE_KEY), maximumEffectiveDeadline));
		this.lastProgressTick = Math.max(0L, Math.min(now, state.getLong(LAST_PROGRESS_TICK_KEY)));
		// Older saves cannot earn a new grace period merely by being loaded.
		this.lastActiveWorkTick = observed
				? Math.max(-1L, Math.min(now, state.contains(LAST_ACTIVE_WORK_TICK_KEY, NbtElement.LONG_TYPE)
						? state.getLong(LAST_ACTIVE_WORK_TICK_KEY) : this.lastProgressTick))
				: -1L;
		this.workActiveLastUpdate = false;
		this.lastProgressX = storedX;
		this.lastProgressY = storedY;
		this.lastProgressZ = storedZ;
		this.terrainWorkObserved = observed;
	}

	Decision update(
			long now,
			long naturalDeadline,
			boolean terrainWorkActive,
			double x,
			double y,
			double z,
			long maximumNoProgressTicks,
			long continuationTicks,
			long maximumTotalTerrainTicks) {
		long noProgressLimit = Math.max(1L, maximumNoProgressTicks);
		long continuation = Math.max(1L, continuationTicks);
		long totalTerrainLimit = Math.max(continuation, maximumTotalTerrainTicks);

		if (this.lastProgressTick < 0L || now < this.lastProgressTick) {
			reset(now, naturalDeadline, x, y, z);
		} else if (naturalDeadline != this.naturalDeadline) {
			// Intentional objective renewal goes through the entity setter and normally
			// resets this watchdog. Keep this guard for partial/older state and tests.
			reset(now, naturalDeadline, x, y, z);
		}

		if (terrainWorkActive && this.workActiveLastUpdate) {
			observeMovement(now, x, y, z);
		} else {
			// Idle travel, including movement before the first resumed update, is not
			// progress on terrain work. Rebase coordinates without refreshing time.
			this.lastProgressX = x;
			this.lastProgressY = y;
			this.lastProgressZ = z;
		}
		this.workActiveLastUpdate = terrainWorkActive;
		if (terrainWorkActive) {
			this.lastActiveWorkTick = now;
		}

		if (terrainWorkActive && !this.terrainWorkObserved) {
			// Time spent on ordinary navigation before the obstruction was found must
			// not consume the terrain job's no-progress allowance.
			this.terrainWorkObserved = true;
			this.lastProgressTick = now;
			this.lastProgressX = x;
			this.lastProgressY = y;
			this.lastProgressZ = z;
			this.hardTerrainDeadline = saturatedAdd(now, totalTerrainLimit);
		}

		boolean terrainStalled = this.terrainWorkObserved
				&& elapsed(now, this.lastProgressTick) > noProgressLimit;
		boolean terrainHardExpired = this.terrainWorkObserved
				&& this.hardTerrainDeadline >= 0L
				&& now > this.hardTerrainDeadline;
		if ((terrainStalled || terrainHardExpired) && now > this.naturalDeadline) {
			return new Decision(effectiveDeadline(terrainWorkActive), true, false);
		}

		boolean extended = false;
		if (terrainWorkActive && !terrainStalled) {
			long requestedDeadline = Math.min(
					saturatedAdd(now, continuation),
					this.hardTerrainDeadline);
			if (requestedDeadline > this.protectedDeadline) {
				this.protectedDeadline = requestedDeadline;
				extended = true;
			}
		}

		long effectiveDeadline = effectiveDeadline(terrainWorkActive);
		return new Decision(effectiveDeadline, now > effectiveDeadline, extended);
	}

	private long effectiveDeadline(boolean terrainWorkActive) {
		if (terrainWorkActive) {
			return this.protectedDeadline;
		}
		return this.lastActiveWorkTick < 0L ? this.naturalDeadline : Math.max(
				this.naturalDeadline,
				Math.min(this.protectedDeadline, saturatedAdd(this.lastActiveWorkTick, INACTIVE_GRACE_TICKS)));
	}

	private void observeMovement(long now, double x, double y, double z) {
		double dx = x - this.lastProgressX;
		double dy = y - this.lastProgressY;
		double dz = z - this.lastProgressZ;
		if (dx * dx + dy * dy + dz * dz < MOVEMENT_PROGRESS_SQUARED) {
			return;
		}

		this.lastProgressTick = now;
		this.lastProgressX = x;
		this.lastProgressY = y;
		this.lastProgressZ = z;
	}

	private static long elapsed(long now, long then) {
		return now >= then ? now - then : 0L;
	}

	private static long saturatedAdd(long value, long amount) {
		return value > Long.MAX_VALUE - amount ? Long.MAX_VALUE : value + amount;
	}

	record Decision(long deadline, boolean expired, boolean extended) {
	}
}
