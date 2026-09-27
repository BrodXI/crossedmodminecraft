package com.branrod.crossednomad.pressure;

import java.util.Locale;

import net.minecraft.nbt.NbtCompound;

public final class ChunkDisturbanceData {
	public static final double MIN_DISTURBANCE = 0.0D;
	public static final double MAX_DISTURBANCE = 1000.0D;

	private static final int DECAY_INTERVAL_TICKS = 200;
	private static final int RECENT_DEATH_WINDOW_TICKS = 200;

	private double disturbance;
	private long lastActivityTick = -1L;
	private long lastDecayTick = -1L;
	private long lastDeathTick = -1L;
	private int recentDeathCount;

	public double getDisturbance() {
		return this.disturbance;
	}

	public String getFormattedDisturbance() {
		return String.format(Locale.ROOT, "%.1f", this.disturbance);
	}

	public DisturbanceLevel getDisturbanceLevel() {
		return DisturbanceLevel.fromDisturbance(this.disturbance);
	}

	boolean addDisturbance(double amount, long worldTime) {
		double previous = this.disturbance;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		long previousDeathTick = this.lastDeathTick;
		int previousRecentDeathCount = this.recentDeathCount;
		this.disturbance = clamp(this.disturbance + amount);

		if (amount > 0.0D) {
			this.lastActivityTick = worldTime;
		}

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
		}

		return hasSerializedChange(previous, previousActivityTick, previousDecayTick, previousDeathTick, previousRecentDeathCount);
	}

	boolean addDeathDisturbance(double amount, long worldTime) {
		return addDeathDisturbance(amount, worldTime, 1.0D);
	}

	boolean addDeathDisturbance(double amount, long worldTime, double bonusScale) {
		if (amount <= 0.0D) {
			return false;
		}

		double previous = this.disturbance;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		long previousDeathTick = this.lastDeathTick;
		int previousRecentDeathCount = this.recentDeathCount;

		if (this.lastDeathTick >= 0L && worldTime - this.lastDeathTick <= RECENT_DEATH_WINDOW_TICKS) {
			this.recentDeathCount++;
		} else {
			this.recentDeathCount = 1;
		}

		this.lastDeathTick = worldTime;
		double manyDeathsBonus = Math.min(80.0D, Math.max(0, this.recentDeathCount - 1) * 8.0D) * Math.max(0.0D, Math.min(1.0D, bonusScale));
		addDisturbance(amount + manyDeathsBonus, worldTime);
		return hasSerializedChange(previous, previousActivityTick, previousDecayTick, previousDeathTick, previousRecentDeathCount);
	}

	boolean setDisturbance(double amount, long worldTime) {
		double previous = this.disturbance;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		long previousDeathTick = this.lastDeathTick;
		int previousRecentDeathCount = this.recentDeathCount;
		this.disturbance = clamp(amount);
		this.lastActivityTick = worldTime;

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
		}

		return hasSerializedChange(previous, previousActivityTick, previousDecayTick, previousDeathTick, previousRecentDeathCount);
	}

	boolean decay(long worldTime, boolean abandoned) {
		if (this.disturbance <= MIN_DISTURBANCE) {
			return false;
		}

		double previous = this.disturbance;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		long previousDeathTick = this.lastDeathTick;
		int previousRecentDeathCount = this.recentDeathCount;

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
			return hasSerializedChange(previous, previousActivityTick, previousDecayTick, previousDeathTick, previousRecentDeathCount);
		}

		long elapsed = worldTime - this.lastDecayTick;

		if (elapsed < DECAY_INTERVAL_TICKS) {
			return false;
		}

		long intervals = Math.max(1L, elapsed / DECAY_INTERVAL_TICKS);
		double amount = intervals * (abandoned ? 18.0D : 10.0D) * PressureSettings.getDisturbanceDecayRate();

		if (this.lastActivityTick < 0L || worldTime - this.lastActivityTick > 2400L) {
			amount += intervals * 6.0D * PressureSettings.getDisturbanceDecayRate();
		}

		this.lastDecayTick += intervals * DECAY_INTERVAL_TICKS;
		addDisturbance(-amount, worldTime);
		return hasSerializedChange(previous, previousActivityTick, previousDecayTick, previousDeathTick, previousRecentDeathCount);
	}

	boolean isEmpty() {
		return this.disturbance <= MIN_DISTURBANCE;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble("Disturbance", this.disturbance);
		nbt.putLong("LastActivityTick", this.lastActivityTick);
		nbt.putLong("LastDecayTick", this.lastDecayTick);
		nbt.putLong("LastDeathTick", this.lastDeathTick);
		nbt.putInt("RecentDeathCount", this.recentDeathCount);
		return nbt;
	}

	static ChunkDisturbanceData fromNbt(NbtCompound nbt) {
		ChunkDisturbanceData data = new ChunkDisturbanceData();
		data.disturbance = clamp(nbt.getDouble("Disturbance"));
		data.lastActivityTick = nbt.getLong("LastActivityTick");
		data.lastDecayTick = nbt.getLong("LastDecayTick");
		data.lastDeathTick = nbt.getLong("LastDeathTick");
		data.recentDeathCount = nbt.getInt("RecentDeathCount");
		return data;
	}

	private static double clamp(double value) {
		if (!Double.isFinite(value)) {
			return MIN_DISTURBANCE;
		}

		return Math.max(MIN_DISTURBANCE, Math.min(PressureSettings.getMaxDisturbance(), value));
	}

	private boolean hasSerializedChange(double previousDisturbance, long previousActivityTick, long previousDecayTick,
			long previousDeathTick, int previousRecentDeathCount) {
		return Double.compare(previousDisturbance, this.disturbance) != 0
				|| previousActivityTick != this.lastActivityTick
				|| previousDecayTick != this.lastDecayTick
				|| previousDeathTick != this.lastDeathTick
				|| previousRecentDeathCount != this.recentDeathCount;
	}
}
