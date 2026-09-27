package com.branrod.crossednomad.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.pressure.TraceManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

public final class ModNetworking {
	private static final int SYNC_CHECK_INTERVAL_TICKS = 20;
	private static final int FORCE_REFRESH_TICKS = 100;
	private static final double MIN_TRACE_DELTA = 0.5D;
	private static final double MIN_HEAT_DELTA = 1.0D;
	private static final double MIN_DISTURBANCE_DELTA = 1.0D;

	private static final Map<UUID, LastPressureSync> LAST_SYNCS = new HashMap<>();
	private static boolean commonRegistered;
	private static boolean serverRegistered;

	private ModNetworking() {
	}

	public static void registerCommon() {
		if (commonRegistered) {
			return;
		}

		commonRegistered = true;
		PayloadTypeRegistry.playS2C().register(DebugOverlayPayload.ID, DebugOverlayPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(PressureSyncPayload.ID, PressureSyncPayload.CODEC);
	}

	public static void registerServer() {
		if (serverRegistered) {
			return;
		}

		serverRegistered = true;
		ServerTickEvents.END_SERVER_TICK.register(ModNetworking::syncPressure);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SYNCS.remove(handler.player.getUuid()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_SYNCS.clear());
	}

	private static void syncPressure(MinecraftServer server) {
		if (server.getTicks() % SYNC_CHECK_INTERVAL_TICKS != 0) {
			return;
		}

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			syncPressure(player, server.getTicks());
		}
	}

	private static void syncPressure(ServerPlayerEntity player, int serverTicks) {
		if (!ServerPlayNetworking.canSend(player, PressureSyncPayload.ID)) {
			return;
		}

		String traceLevel = TraceManager.getDangerLevel(player);
		String heatLevel = HeatManager.getHeatLevel(player).getLabel();
		String disturbanceLevel = DisturbanceManager.getDisturbanceLevel(player).getLabel();
		double trace = TraceManager.getTrace(player);
		double heat = HeatManager.getHeat(player);
		double disturbance = DisturbanceManager.getDisturbance(player);
		Identifier dimension = player.getWorld().getRegistryKey().getValue();
		long chunk = player.getChunkPos().toLong();
		UUID playerUuid = player.getUuid();
		LastPressureSync last = LAST_SYNCS.get(playerUuid);

		if (last != null && !last.shouldSend(serverTicks, trace, traceLevel, heat, heatLevel, disturbance, disturbanceLevel, dimension, chunk)) {
			return;
		}

		ServerPlayNetworking.send(player, new PressureSyncPayload(trace, traceLevel, heat, heatLevel, disturbance, disturbanceLevel));
		LAST_SYNCS.put(playerUuid, new LastPressureSync(serverTicks, trace, traceLevel, heat, heatLevel, disturbance, disturbanceLevel, dimension, chunk));
	}

	private record LastPressureSync(
			int tick,
			double trace,
			String traceLevel,
			double heat,
			String heatLevel,
			double disturbance,
			String disturbanceLevel,
			Identifier dimension,
			long chunk) {
		private boolean shouldSend(
				int currentTick,
				double currentTrace,
				String currentTraceLevel,
				double currentHeat,
				String currentHeatLevel,
				double currentDisturbance,
				String currentDisturbanceLevel,
				Identifier currentDimension,
				long currentChunk) {
			return currentTick - this.tick >= FORCE_REFRESH_TICKS
					|| Math.abs(currentTrace - this.trace) >= MIN_TRACE_DELTA
					|| Math.abs(currentHeat - this.heat) >= MIN_HEAT_DELTA
					|| Math.abs(currentDisturbance - this.disturbance) >= MIN_DISTURBANCE_DELTA
					|| !this.traceLevel.equals(currentTraceLevel)
					|| !this.heatLevel.equals(currentHeatLevel)
					|| !this.disturbanceLevel.equals(currentDisturbanceLevel)
					|| !this.dimension.equals(currentDimension)
					|| this.chunk != currentChunk;
		}
	}
}
