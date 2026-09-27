package com.branrod.crossednomad.network;

import com.branrod.crossednomad.CrossedNomad;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record PressureSyncPayload(double trace, String traceLevel, double heat, String heatLevel, double disturbance, String disturbanceLevel) implements CustomPayload {
	public static final CustomPayload.Id<PressureSyncPayload> ID = new CustomPayload.Id<>(Identifier.of(CrossedNomad.MOD_ID, "pressure_sync"));
	public static final PacketCodec<RegistryByteBuf, PressureSyncPayload> CODEC = PacketCodec.of(PressureSyncPayload::write, PressureSyncPayload::read);

	private static final int MAX_LEVEL_LENGTH = 32;

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}

	private void write(RegistryByteBuf buf) {
		buf.writeDouble(this.trace);
		buf.writeString(this.traceLevel, MAX_LEVEL_LENGTH);
		buf.writeDouble(this.heat);
		buf.writeString(this.heatLevel, MAX_LEVEL_LENGTH);
		buf.writeDouble(this.disturbance);
		buf.writeString(this.disturbanceLevel, MAX_LEVEL_LENGTH);
	}

	private static PressureSyncPayload read(RegistryByteBuf buf) {
		return new PressureSyncPayload(
				buf.readDouble(),
				buf.readString(MAX_LEVEL_LENGTH),
				buf.readDouble(),
				buf.readString(MAX_LEVEL_LENGTH),
				buf.readDouble(),
				buf.readString(MAX_LEVEL_LENGTH));
	}
}
