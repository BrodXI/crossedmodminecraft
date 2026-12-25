package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

public class CrossedEntityRenderer<T extends Crossed> extends BipedEntityRenderer<T, CrossedEntityModel<T>> {
	private final Identifier texture;

	public CrossedEntityRenderer(EntityRendererFactory.Context context, String textureName) {
		this(context, new CrossedEntityModel<>(context.getPart(CrossedEntityModel.MAIN_LAYER)),
				Identifier.of(CrossedNomad.MOD_ID, "textures/entity/" + textureName));
	}

	protected CrossedEntityRenderer(EntityRendererFactory.Context context, CrossedEntityModel<T> model, Identifier texture) {
		super(context, model, 0.5F);
		this.texture = texture;
		this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
		this.addFeature(new ArmorFeatureRenderer<>(
					this,
					new BipedEntityModel<>(context.getPart(CrossedEntityModel.INNER_ARMOR_LAYER)),
					new BipedEntityModel<>(context.getPart(CrossedEntityModel.OUTER_ARMOR_LAYER)),
					context.getModelManager()));
	}

	private static final float SWIM_LEAN = 78.0F;

	/** Lays a swimmer level and tilts it with its dive or climb, as vanilla does for Drowned, but fully stretched out like a swimming player. */
	@Override
	protected void setupTransforms(T entity, MatrixStack matrices, float animationProgress, float bodyYaw,
			float tickDelta, float scale) {
		super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta, scale);
		leanSwimmer(entity, matrices, tickDelta, scale);
		CampPoser.place(entity, matrices, animationProgress, 1.0F);
	}

	static void leanSwimmer(Crossed entity, MatrixStack matrices, float tickDelta, float scale) {
		float lean = entity.getLeaningPitch(tickDelta);
		if (lean > 0.0F) {
			float tilt = MathHelper.lerp(lean, 0.0F, -SWIM_LEAN - entity.getPitch(tickDelta));
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt), 0.0F, entity.getHeight() / 2.0F / scale, 0.0F);
		}
	}

	@Override
	public Identifier getTexture(T entity) {
		return this.texture;
	}
}
