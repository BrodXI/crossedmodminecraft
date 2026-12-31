package com.branrod.crossednomad.network;

import com.branrod.crossednomad.client.ClientDebugData;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class ClientNetworking {
	private static boolean registered;

	private ClientNetworking() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ClientPlayNetworking.registerGlobalReceiver(DebugOverlayPayload.ID, (payload, context) -> context.client().execute(() -> ClientDebugData.update(payload)));
		ClientConfigurationNetworking.registerGlobalReceiver(SameBuild.ID, (payload, context) -> { });
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientDebugData.clear();
		});
	}
}
