package com.branrod.crossednomad.pressure;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

public final class ActivitySign {
	private final String dimension;
	private BlockPos pos;
	private final Type type;
	private double strength;
	private final long createdTick;
	private long expiresAtTick;
	private final UUID playerUuid;

	public ActivitySign(String dimension, BlockPos pos, Type type, double strength, long createdTick, long expiresAtTick, UUID playerUuid) {
		this.dimension = dimension;
		this.pos = pos.toImmutable();
		this.type = type;
		this.strength = clampStrength(strength);
		this.createdTick = createdTick;
		this.expiresAtTick = Math.max(createdTick + 20L, expiresAtTick);
		this.playerUuid = playerUuid;
	}

	public String getDimension() {
		return this.dimension;
	}

	public BlockPos getPos() {
		return this.pos;
	}

	public Type getType() {
		return this.type;
	}

	public double getStrength() {
		return this.strength;
	}

	public long getCreatedTick() {
		return this.createdTick;
	}

	public long getExpiresAtTick() {
		return this.expiresAtTick;
	}

	public UUID getPlayerUuid() {
		return this.playerUuid;
	}

	public boolean isExpired(long worldTime) {
		return worldTime >= this.expiresAtTick || this.strength <= 0.05D;
	}

	public long getAgeTicks(long worldTime) {
		return Math.max(0L, worldTime - this.createdTick);
	}

	public double getEffectiveStrength(long worldTime) {
		if (isExpired(worldTime)) {
			return 0.0D;
		}

		long lifetime = Math.max(20L, this.expiresAtTick - this.createdTick);
		double ageFactor = Math.max(0.15D, 1.0D - (getAgeTicks(worldTime) / (double) lifetime));
		return this.strength * ageFactor;
	}

	public String getFormattedStrength(long worldTime) {
		return String.format(Locale.ROOT, "%.1f", getEffectiveStrength(worldTime));
	}

	public void reinforce(BlockPos pos, double addedStrength, long worldTime, long lifetimeTicks) {
		this.pos = pos.toImmutable();
		this.strength = clampStrength(Math.max(this.strength, this.strength + addedStrength * 0.55D));
		this.expiresAtTick = Math.max(this.expiresAtTick, worldTime + lifetimeTicks);
	}

	public NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putString("Dimension", this.dimension);
		nbt.putInt("X", this.pos.getX());
		nbt.putInt("Y", this.pos.getY());
		nbt.putInt("Z", this.pos.getZ());
		nbt.putString("Type", this.type.name());
		nbt.putDouble("Strength", this.strength);
		nbt.putLong("CreatedTick", this.createdTick);
		nbt.putLong("ExpiresAtTick", this.expiresAtTick);

		if (this.playerUuid != null) {
			nbt.putUuid("Player", this.playerUuid);
		}

		return nbt;
	}

	/** Returns null when the sign is of a kind that no longer exists. */
	public static ActivitySign fromNbt(NbtCompound nbt) {
		Type type = Type.fromName(nbt.getString("Type"));
		if (type == null) {
			return null;
		}
		UUID playerUuid = nbt.containsUuid("Player") ? nbt.getUuid("Player") : null;
		return new ActivitySign(
				nbt.getString("Dimension"),
				new BlockPos(nbt.getInt("X"), nbt.getInt("Y"), nbt.getInt("Z")),
				type,
				nbt.getDouble("Strength"),
				nbt.getLong("CreatedTick"),
				nbt.getLong("ExpiresAtTick"),
				playerUuid);
	}

	private static double clampStrength(double value) {
		if (!Double.isFinite(value)) {
			return 0.0D;
		}

		return Math.max(0.0D, Math.min(100.0D, value));
	}

	/** Only things that are loud or obvious where they happen. Quiet living leaves no sign. */
	/** Heard far and wide, and never just the traces of what Crossed do to each other or to a sheep. */
	public boolean isLoud() { return this.type == Type.EXPLOSION || this.type == Type.ALARM; }

	public enum Type {
		COMBAT("Fight"),
		MOB_KILL("Kill"),
		EXPLOSION("Explosion"),
		ALARM("Alarm bell"),
		CROSSED_BREAK("Crossed breach");

		private final String label;

		Type(String label) {
			this.label = label;
		}

		public String getLabel() {
			return this.label;
		}

		/** Null for the retired kinds found in older saves. */
		private static Type fromName(String name) {
			for (Type type : values()) {
				if (type.name().equals(name)) {
					return type;
				}
			}
			return null;
		}
	}
}
