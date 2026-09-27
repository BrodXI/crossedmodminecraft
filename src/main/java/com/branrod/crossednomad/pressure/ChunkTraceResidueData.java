package com.branrod.crossednomad.pressure;

import java.util.Locale;

import net.minecraft.nbt.NbtCompound;

public final class ChunkTraceResidueData {
	public static final double MIN_RESIDUE = 0.0D;
	public static final double MAX_RESIDUE = 100.0D;

	private static final int DECAY_INTERVAL_TICKS = 200;

	private double residue;
	private long lastActivityTick = -1L;
	private long lastDecayTick = -1L;

	public double getResidue() {
		return this.residue;
	}

	public String getFormattedResidue() {
		return String.format(Locale.ROOT, "%.1f", this.residue);
	}

	boolean addResidue(double amount, long worldTime) {
		double previous = this.residue;
		long previousActivityTick = this.lastActivityTick;
		long previousDecayTick = this.lastDecayTick;
		this.residue = clamp(this.residue + amount);

		if (amount > 0.0D) {
			this.lastActivityTick = worldTime;
		}

		if (this.lastDecayTick < 0L) {
			this.lastDecayTick = worldTime;
		}

		return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
	}

	boolean decay(long worldTime, boolean abandoned) {
		if (this.residue <= MIN_RESIDUE) {
			return false;
		}

		double previous = this.residue;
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
		double amount = intervals * (abandoned ? 8.0D : 4.0D);

		if (this.lastActivityTick < 0L || worldTime - this.lastActivityTick > 1200L) {
			amount += intervals * 2.0D;
		}

		this.lastDecayTick += intervals * DECAY_INTERVAL_TICKS;
		addResidue(-amount, worldTime);
		return hasSerializedChange(previous, previousActivityTick, previousDecayTick);
	}

	boolean isEmpty() {
		return this.residue <= MIN_RESIDUE;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble("Residue", this.residue);
		nbt.putLong("LastActivityTick", this.lastActivityTick);
		nbt.putLong("LastDecayTick", this.lastDecayTick);
		return nbt;
	}

	static ChunkTraceResidueData fromNbt(NbtCompound nbt) {
		ChunkTraceResidueData data = new ChunkTraceResidueData();
		data.residue = clamp(nbt.getDouble("Residue"));
		data.lastActivityTick = nbt.getLong("LastActivityTick");
		data.lastDecayTick = nbt.getLong("LastDecayTick");
		return data;
	}

	private static double clamp(double value) {
		if (!Double.isFinite(value)) {
			return MIN_RESIDUE;
		}

		return Math.max(MIN_RESIDUE, Math.min(MAX_RESIDUE, value));
	}

	private boolean hasSerializedChange(double previousResidue, long previousActivityTick, long previousDecayTick) {
		return Double.compare(previousResidue, this.residue) != 0
				|| previousActivityTick != this.lastActivityTick
				|| previousDecayTick != this.lastDecayTick;
	}
}
