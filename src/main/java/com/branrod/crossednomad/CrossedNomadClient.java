package com.branrod.crossednomad;

import com.branrod.crossednomad.client.BruteModel;
import com.branrod.crossednomad.client.CampModels;
import com.branrod.crossednomad.client.CrossedEntityModel;
import com.branrod.crossednomad.client.CrossedEntityRenderer;
import com.branrod.crossednomad.client.CrossedNomadHud;
import com.branrod.crossednomad.client.CrossedPeople;
import com.branrod.crossednomad.client.CrossedPersonRenderer;
import com.branrod.crossednomad.client.HeadStakeRenderer;
import com.branrod.crossednomad.client.MarkingRenderer;
import com.branrod.crossednomad.client.NamedCrewRenderer;
import com.branrod.crossednomad.network.ClientNetworking;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;

public final class CrossedNomadClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		CrossedNomad.LOGGER.info("Initializing Crossed Nomad client");
		ClientNetworking.register();
		CrossedNomadHud.register();
		MarkingRenderer.register();
		CampModels.register();
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderLayer.getCutout(), ModBlocks.CAMP_PART, ModBlocks.CAMP_CRATE, ModBlocks.CAMP_LADDER, ModBlocks.CAMP_FIRE);
		EntityModelLayerRegistry.registerModelLayer(HeadStakeRenderer.LAYER, HeadStakeRenderer::model);
		BlockEntityRendererFactories.register(ModBlocks.HEAD_STAKE_ENTITY, HeadStakeRenderer::new);
		BlockRenderLayerMap.INSTANCE.putBlock(ModBlocks.HEAD_STAKE, RenderLayer.getCutout());
		EntityModelLayerRegistry.registerModelLayer(
				CrossedEntityModel.MAIN_LAYER,
				() -> CrossedEntityModel.createTexturedModelData(Dilation.NONE));
		EntityModelLayerRegistry.registerModelLayer(
				CrossedEntityModel.INNER_ARMOR_LAYER,
				() -> CrossedEntityModel.createArmorModelData(new Dilation(0.5F)));
		EntityModelLayerRegistry.registerModelLayer(
				CrossedEntityModel.OUTER_ARMOR_LAYER,
				() -> CrossedEntityModel.createArmorModelData(new Dilation(1.0F)));
		EntityModelLayerRegistry.registerModelLayer(BruteModel.LAYER, BruteModel::createTexturedModelData);
		CrossedPeople.registerLayers();
		EntityRendererRegistry.register(ModEntities.SCATTERED_CROSSED, CrossedPersonRenderer::new);
		EntityRendererRegistry.register(ModEntities.PACK_CROSSED, CrossedPersonRenderer::new);
		EntityRendererRegistry.register(ModEntities.HUNTER_CROSSED, context -> new CrossedEntityRenderer<>(context, "hunter_crossed.png"));
		EntityRendererRegistry.register(ModEntities.NAMED_CREW_CROSSED, NamedCrewRenderer::new);
	}
}
