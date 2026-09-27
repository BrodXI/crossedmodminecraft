package com.branrod.crossednomad.client;

import java.util.List;

import com.branrod.crossednomad.network.DebugOverlayPayload;

public final class ClientDebugData {
	private static boolean synced;
	private static boolean enabled;
	private static List<String> lines = List.of();
	private static List<String> events = List.of();

	private ClientDebugData() {
	}

	public static void update(DebugOverlayPayload payload) {
		synced = true;
		enabled = payload.enabled();
		lines = List.copyOf(payload.lines());
		events = List.copyOf(payload.events());

		if (!enabled) {
			clear();
		}
	}

	public static void clear() {
		synced = false;
		enabled = false;
		lines = List.of();
		events = List.of();
	}

	public static boolean isEnabled() {
		return synced && enabled;
	}

	public static List<String> getLines() {
		return lines;
	}

	public static List<String> getEvents() {
		return events;
	}
}
