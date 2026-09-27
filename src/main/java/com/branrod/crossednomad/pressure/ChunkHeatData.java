package com.branrod.crossednomad.pressure;

import java.util.Locale;

import net.minecraft.nbt.NbtCompound;

public final class ChunkHeatData {
	public static final double MIN_HEAT = 0.0D;
	public static final double MAX_HEAT = 1000.0D;

	private static final int DECAY_INTERVAL_TICKS = 600;

	private double heat;
	private long lastActivityTick = -1L;
	private long lastDecayTick = -1L;

	public double getHeat() {
		return this.heat;
	}

	public String getFormattedHeat() {
		return String.format(Locale.ROOT, "%.1f", this.heat);
	}

	public HeatLevel getHeatLevel() {
		return HeatLevel.fromHeat(this.heat);
	}

	boolean addHeat(double amount, long worldTime) {
		double previous = this.heat;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		this.heat = clamp(this.heat + amount);

		if (amount > 0.0D) {
			this.lastActivityTick = worldTime;
		}

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
		}

		return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
	}

	boolean setHeat(double amount, long worldTime) {
		double previous = this.heat;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		this.heat = clamp(amount);
		this.lastActivityTick = worldTime;

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
		}

		return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
	}

	boolean decay(long worldTime, boolean abandoned) {
		if (this.heat <= MIN_HEAT) {
			return false;
		}

		double previous = this.heat;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
			return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
		}

		long elapsed = worldTime - this.lastDecayTick;

		if (elapsed < DECAY_INTERVAL_TICKS) {
			return false;
		}

		long intervals = Math.max(1L, elapsed / DECAY_INTERVAL_TICKS);
		double amount = intervals * (abandoned ? 3.0D : 1.0D) * PressureSettings.getHeatDecayRate();

		if (this.lastActivityTick < 0L || worldTime - this.lastActivityTick > 12000L) {
			amount += intervals * 1.5D * PressureSettings.getHeatDecayRate();
		}

		this.lastDecayTick += intervals * DECAY_INTERVAL_TICKS;
		addHeat(-amount, worldTime);
		return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
	}

	boolean isEmpty() {
		return this.heat <= MIN_HEAT;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble("Heat", this.heat);
		nbt.putLong("LastActivityTick", this.lastActivityTick);
		nbt.putLong("LastDecayTick", this.lastDecayTick);
		return nbt;
	}

	static ChunkHeatData fromNbt(NbtCompound nbt) {
		ChunkHeatData data = new ChunkHeatData();
		data.heat = clamp(nbt.getDouble("Heat"));
		data.lastActivityTick = nbt.getLong("LastActivityTick");
		data.lastDecayTick = nbt.getLong("LastDecayTick");
		return data;
	}

	private static double clamp(double value) {
		if (!Double.isFinite(value)) {
			return MIN_HEAT;
		}

		return Math.max(MIN_HEAT, Math.min(PressureSettings.getMaxHeat(), value));
	}

	private boolean hasSerializedChange(double previousHeat, long previousActivityTick, long previousDecayTick) {
		return Double.compare(previousHeat, this.heat) != 0
				|| previousActivityTick != this.lastActivityTick
				|| previousDecayTick != this.lastDecayTick;
	}
}
