package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.util.Identifier;

public class CrossedEntityRenderer<T extends Crossed> extends BipedEntityRenderer<T, CrossedEntityModel<T>> {
	private final Identifier texture;

	public CrossedEntityRenderer(EntityRendererFactory.Context context, String textureName) {
		super(context, new CrossedEntityModel<>(context.getPart(CrossedEntityModel.MAIN_LAYER)), 0.5F);
		this.texture = Identifier.of(CrossedNomad.MOD_ID, "textures/entity/" + textureName);
		this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
		this.addFeature(new ArmorFeatureRenderer<>(
					this,
					new BipedEntityModel<>(context.getPart(CrossedEntityModel.INNER_ARMOR_LAYER)),
					new BipedEntityModel<>(context.getPart(CrossedEntityModel.OUTER_ARMOR_LAYER)),
					context.getModelManager()));
	}

	@Override
	public Identifier getTexture(T entity) {
		return this.texture;
	}
}
