package com.branrod.crossednomad.network;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.CrossedNomad;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record DebugOverlayPayload(boolean enabled, List<String> lines, List<String> events) implements CustomPayload {
	public static final CustomPayload.Id<DebugOverlayPayload> ID = new CustomPayload.Id<>(Identifier.of(CrossedNomad.MOD_ID, "debug_overlay"));
	public static final PacketCodec<RegistryByteBuf, DebugOverlayPayload> CODEC = PacketCodec.of(DebugOverlayPayload::write, DebugOverlayPayload::read);

	private static final int MAX_LINES = 18;
	private static final int MAX_EVENTS = 6;
	private static final int MAX_STRING_LENGTH = 160;

	public DebugOverlayPayload {
		lines = List.copyOf(lines);
		events = List.copyOf(events);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}

	private void write(RegistryByteBuf buf) {
		buf.writeBoolean(this.enabled);
		writeStrings(buf, this.lines, MAX_LINES);
		writeStrings(buf, this.events, MAX_EVENTS);
	}

	private static DebugOverlayPayload read(RegistryByteBuf buf) {
		return new DebugOverlayPayload(buf.readBoolean(), readStrings(buf, MAX_LINES), readStrings(buf, MAX_EVENTS));
	}

	private static void writeStrings(RegistryByteBuf buf, List<String> strings, int maxCount) {
		int count = Math.min(strings.size(), maxCount);
		buf.writeVarInt(count);

		for (int i = 0; i < count; i++) {
			buf.writeString(truncate(strings.get(i), MAX_STRING_LENGTH), MAX_STRING_LENGTH);
		}
	}

	private static List<String> readStrings(RegistryByteBuf buf, int maxCount) {
		int count = validateStringCount(buf.readVarInt(), maxCount);
		List<String> strings = new ArrayList<>(count);

		for (int i = 0; i < count; i++) {
			strings.add(buf.readString(MAX_STRING_LENGTH));
		}

		return strings;
	}

	static int validateStringCount(int count, int maxCount) {
		if (count < 0 || count > maxCount) {
			throw new IllegalArgumentException("Invalid debug overlay list size " + count + " (max " + maxCount + ")");
		}
		return count;
	}

	private static String truncate(String value, int maxLength) {
		if (value == null) {
			return "";
		}

		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}
}
