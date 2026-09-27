package com.branrod.crossednomad;

import com.branrod.crossednomad.client.CrossedEntityRenderer;
import com.branrod.crossednomad.client.CrossedNomadHud;
import com.branrod.crossednomad.network.ClientNetworking;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class CrossedNomadClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CrossedNomad.LOGGER.info("Initializing Crossed Nomad client");
		ClientNetworking.register();
		CrossedNomadHud.register();
		EntityRendererRegistry.register(ModEntities.SCATTERED_CROSSED, context -> new CrossedEntityRenderer<>(context, "scattered_crossed.png"));
		EntityRendererRegistry.register(ModEntities.PACK_CROSSED, context -> new CrossedEntityRenderer<>(context, "pack_crossed.png"));
		EntityRendererRegistry.register(ModEntities.HUNTER_CROSSED, context -> new CrossedEntityRenderer<>(context, "hunter_crossed.png"));
		EntityRendererRegistry.register(ModEntities.NAMED_CREW_CROSSED, context -> new CrossedEntityRenderer<>(context, "named_crew_crossed.png"));
	}
}
