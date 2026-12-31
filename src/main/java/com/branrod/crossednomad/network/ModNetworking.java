package com.branrod.crossednomad.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class ModNetworking {
	private static boolean commonRegistered;

	private ModNetworking() {
	}

	public static void registerCommon() {
		if (commonRegistered) {
			return;
		}

		commonRegistered = true;
		PayloadTypeRegistry.playS2C().register(DebugOverlayPayload.ID, DebugOverlayPayload.CODEC);
		SameBuild.register();
	}
}
