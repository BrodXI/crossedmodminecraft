package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.ZombieEntityModel;
import net.minecraft.util.Identifier;

public class CrossedEntityRenderer<T extends AbstractCrossedEntity> extends BipedEntityRenderer<T, ZombieEntityModel<T>> {
	private final Identifier texture;

	public CrossedEntityRenderer(EntityRendererFactory.Context context, String textureName) {
		super(context, new ZombieEntityModel<>(context.getPart(EntityModelLayers.ZOMBIE)), 0.5F);
		this.texture = Identifier.of(CrossedNomad.MOD_ID, "textures/entity/" + textureName);
		this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
		this.addFeature(new ArmorFeatureRenderer<>(
				this,
				new BipedEntityModel<>(context.getPart(EntityModelLayers.ZOMBIE_INNER_ARMOR)),
				new BipedEntityModel<>(context.getPart(EntityModelLayers.ZOMBIE_OUTER_ARMOR)),
				context.getModelManager()));
	}

	@Override
	public Identifier getTexture(T entity) {
		return this.texture;
	}
}
