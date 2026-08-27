package com.branrod.crossednomad.client;

import com.branrod.crossednomad.network.PressureSyncPayload;

public final class ClientPressureData {
	private static boolean synced;
	private static double trace;
	private static String traceLevel = "Low";
	private static double heat;
	private static String heatLevel = "Cold";
	private static double disturbance;
	private static String disturbanceLevel = "Quiet";

	private ClientPressureData() {
	}

	public static void update(PressureSyncPayload payload) {
		synced = true;
		trace = payload.trace();
		traceLevel = payload.traceLevel();
		heat = payload.heat();
		heatLevel = payload.heatLevel();
		disturbance = payload.disturbance();
		disturbanceLevel = payload.disturbanceLevel();
	}

	public static void clear() {
		synced = false;
		trace = 0.0D;
		traceLevel = "Low";
		heat = 0.0D;
		heatLevel = "Cold";
		disturbance = 0.0D;
		disturbanceLevel = "Quiet";
	}

	public static boolean hasSynced() {
		return synced;
	}

	public static double getTrace() {
		return trace;
	}

	public static String getTraceLevel() {
		return traceLevel;
	}

	public static double getHeat() {
		return heat;
	}

	public static String getHeatLevel() {
		return heatLevel;
	}

	public static double getDisturbance() {
		return disturbance;
	}

	public static String getDisturbanceLevel() {
		return disturbanceLevel;
	}
}
