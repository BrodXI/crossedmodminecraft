package com.branrod.crossednomad.pressure;

import java.util.Locale;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

public final class PlayerTraceData {
	public static final double MIN_TRACE = 0.0D;
	public static final double MAX_TRACE = 100.0D;

	private static final long NO_CHUNK = Long.MIN_VALUE;
	private static final int TICK_INTERVAL = 20;
	private static final int SAME_AREA_ACTIVE_TICKS = 200;
	private static final int QUIET_DECAY_START_TICKS = 300;

	private double trace;
	private String dimension;
	private long lastTickTime = -1L;
	private long lastChunk = NO_CHUNK;
	private long lastActivityChunk = NO_CHUNK;
	private long lastActivityTick = -1L;
	private long lastCombatTick = -1L;
	private long lastMiningTick = -1L;
	private int sameAreaTicks;
	private int repeatedActivityCount;

	public double getTrace() {
		return this.trace;
	}

	public String getDangerLevel() {
		double maxTrace = PressureSettings.getMaxTrace();

		if (this.trace >= maxTrace * 0.75D) {
			return "Very High";
		}

		if (this.trace >= maxTrace * 0.50D) {
			return "Risky";
		}

		if (this.trace >= maxTrace * 0.25D) {
			return "Noticeable";
		}

		return "Low";
	}

	public String getFormattedTrace() {
		return String.format(Locale.ROOT, "%.1f", this.trace);
	}

	long getLastTickTime() {
		return this.lastTickTime;
	}

	boolean tick(ServerPlayerEntity player, long worldTime) {
		boolean changed = ensureDimension(player.getWorld().getRegistryKey().getValue().toString());
		if (!changed && this.lastTickTime >= 0L && worldTime - this.lastTickTime < TICK_INTERVAL) {
			return false;
		}

		this.lastTickTime = worldTime;

		long currentChunk = player.getChunkPos().toLong();

		if (this.lastChunk == NO_CHUNK) {
			this.lastChunk = currentChunk;
		} else if (this.lastChunk != currentChunk) {
			this.lastChunk = currentChunk;
			this.sameAreaTicks = 0;
			this.repeatedActivityCount = Math.max(0, this.repeatedActivityCount - 3);
			changed |= addTrace(-PressureSettings.getTraceSprintGain());
		} else {
			this.sameAreaTicks += TICK_INTERVAL;
		}

		Vec3d velocity = player.getVelocity();
		double horizontalSpeedSquared = velocity.horizontalLengthSquared();
		boolean movingSlowly = horizontalSpeedSquared > 0.0004D && horizontalSpeedSquared < 0.018D;
		boolean standingStill = horizontalSpeedSquared <= 0.0004D;
		boolean inWater = player.isSwimming() || player.isTouchingWater() || player.isSubmergedInWater();
		boolean inRain = player.getWorld().isRaining() && player.getWorld().hasRain(player.getBlockPos());
		boolean recentlyActive = this.lastActivityTick >= 0L && worldTime - this.lastActivityTick <= 400L;

		if (player.isSprinting()) {
			changed |= recordActivity(player, worldTime, PressureSettings.getTraceSprintGain());
		}

		if (this.sameAreaTicks >= SAME_AREA_ACTIVE_TICKS && (recentlyActive || player.isSprinting() || horizontalSpeedSquared > 0.018D)) {
			changed |= addTrace(Math.min(0.25D, PressureSettings.getTraceSprintGain() * 0.23D));
		}

		double decay = PressureSettings.getTraceDecayRate();

		if (player.isSneaking()) {
			decay += 0.14D;
		}

		if (standingStill) {
			decay += 0.10D;
		} else if (movingSlowly) {
			decay += 0.06D;
		}

		if (inWater) {
			decay += PressureSettings.getTraceDecayRate() * Math.max(0.0D, PressureSettings.getTraceWaterDecayMultiplier() - 1.0D);
		}

		if (inRain) {
			decay += PressureSettings.getTraceDecayRate() * Math.max(0.0D, PressureSettings.getTraceRainDecayMultiplier() - 1.0D);
		}

		if (this.lastActivityTick < 0L || worldTime - this.lastActivityTick > QUIET_DECAY_START_TICKS) {
			decay += 0.08D;
		}

		changed |= addTrace(-decay);
		return changed;
	}

	boolean recordMining(ServerPlayerEntity player, long worldTime) {
		boolean changed = ensureDimension(player.getWorld().getRegistryKey().getValue().toString());
		this.lastMiningTick = worldTime;
		return recordActivity(player, worldTime, PressureSettings.getTraceBlockBreakGain()) || changed;
	}

	boolean recordAttack(ServerPlayerEntity player, long worldTime) {
		boolean changed = ensureDimension(player.getWorld().getRegistryKey().getValue().toString());
		this.lastCombatTick = worldTime;
		return recordActivity(player, worldTime, PressureSettings.getTraceCombatGain()) || changed;
	}

	boolean recordDamageTaken(ServerPlayerEntity player, long worldTime, float damageTaken) {
		boolean changed = ensureDimension(player.getWorld().getRegistryKey().getValue().toString());
		this.lastCombatTick = worldTime;
		return recordActivity(player, worldTime, PressureSettings.getTraceDamageGain() + Math.min(4.0D, damageTaken * 0.35D)) || changed;
	}

	boolean recordKill(ServerPlayerEntity player, long worldTime) {
		boolean changed = ensureDimension(player.getWorld().getRegistryKey().getValue().toString());
		this.lastCombatTick = worldTime;
		return recordActivity(player, worldTime, PressureSettings.getTraceCombatGain() * 3.60D) || changed;
	}

	boolean ensureDimension(String currentDimension) {
		if (currentDimension == null || currentDimension.isBlank() || currentDimension.equals(this.dimension)) {
			return false;
		}

		this.dimension = currentDimension;
		this.lastChunk = NO_CHUNK;
		this.lastActivityChunk = NO_CHUNK;
		this.lastActivityTick = -1L;
		this.lastCombatTick = -1L;
		this.lastMiningTick = -1L;
		this.sameAreaTicks = 0;
		this.repeatedActivityCount = 0;
		return true;
	}

	private boolean recordActivity(ServerPlayerEntity player, long worldTime, double baseAmount) {
		long currentChunk = player.getChunkPos().toLong();
		double repeatBonus = getRepeatBonus(currentChunk);

		this.lastActivityTick = worldTime;
		this.lastActivityChunk = currentChunk;
		this.repeatedActivityCount = Math.min(40, this.repeatedActivityCount + 1);

		return addTrace(baseAmount + repeatBonus);
	}

	private double getRepeatBonus(long currentChunk) {
		if (this.lastActivityChunk == NO_CHUNK) {
			return 0.0D;
		}

		ChunkPos current = new ChunkPos(currentChunk);
		ChunkPos previous = new ChunkPos(this.lastActivityChunk);
		int distance = Math.max(Math.abs(current.x - previous.x), Math.abs(current.z - previous.z));

		if (distance <= 1) {
			return Math.min(1.75D, this.repeatedActivityCount * 0.06D);
		}

		this.repeatedActivityCount = Math.max(0, this.repeatedActivityCount - 4);
		return -0.20D;
	}

	private boolean addTrace(double amount) {
		double previous = this.trace;
		this.trace = clamp(this.trace + amount);
		return Math.abs(previous - this.trace) > 0.0001D;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble("Trace", this.trace);
		if (this.dimension != null && !this.dimension.isBlank()) {
			nbt.putString("Dimension", this.dimension);
		}
		nbt.putLong("LastTickTime", this.lastTickTime);
		nbt.putLong("LastChunk", this.lastChunk);
		nbt.putLong("LastActivityChunk", this.lastActivityChunk);
		nbt.putLong("LastActivityTick", this.lastActivityTick);
		nbt.putLong("LastCombatTick", this.lastCombatTick);
		nbt.putLong("LastMiningTick", this.lastMiningTick);
		nbt.putInt("SameAreaTicks", this.sameAreaTicks);
		nbt.putInt("RepeatedActivityCount", this.repeatedActivityCount);
		return nbt;
	}

	static PlayerTraceData fromNbt(NbtCompound nbt) {
		PlayerTraceData data = new PlayerTraceData();
		data.trace = clamp(nbt.getDouble("Trace"));
		data.dimension = nbt.contains("Dimension") && !nbt.getString("Dimension").isBlank()
				? nbt.getString("Dimension")
				: null;
		data.lastTickTime = nbt.getLong("LastTickTime");
		data.lastChunk = nbt.contains("LastChunk") ? nbt.getLong("LastChunk") : NO_CHUNK;
		data.lastActivityChunk = nbt.contains("LastActivityChunk") ? nbt.getLong("LastActivityChunk") : NO_CHUNK;
		data.lastActivityTick = nbt.getLong("LastActivityTick");
		data.lastCombatTick = nbt.getLong("LastCombatTick");
		data.lastMiningTick = nbt.getLong("LastMiningTick");
		data.sameAreaTicks = nbt.getInt("SameAreaTicks");
		data.repeatedActivityCount = nbt.getInt("RepeatedActivityCount");
		return data;
	}

	private static double clamp(double value) {
		if (!Double.isFinite(value)) {
			return MIN_TRACE;
		}

		return Math.max(MIN_TRACE, Math.min(PressureSettings.getMaxTrace(), value));
	}
}
