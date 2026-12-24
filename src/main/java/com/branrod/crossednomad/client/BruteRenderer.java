package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;

/** Draws the Brute. Worn armor is not drawn: vanilla armor pieces are far too small for this body. */
class BruteRenderer extends MobEntityRenderer<NamedCrewCrossedEntity, BruteModel> {
	private static final Identifier TEXTURE = Identifier.of(CrossedNomad.MOD_ID, "textures/entity/crossed_brute.png");
	static final float SHADOW_RADIUS = 0.8F;

	BruteRenderer(EntityRendererFactory.Context context) {
		super(context, new BruteModel(context.getPart(BruteModel.LAYER)), SHADOW_RADIUS);
		this.addFeature(new HeldItems(this, context.getHeldItemRenderer()));
	}

	@Override
	protected void setupTransforms(NamedCrewCrossedEntity entity, MatrixStack matrices, float animationProgress,
			float bodyYaw, float tickDelta, float scale) {
		super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta, scale);
		CrossedEntityRenderer.leanSwimmer(entity, matrices, tickDelta, scale);
	}

	@Override
	public Identifier getTexture(NamedCrewCrossedEntity entity) {
		return TEXTURE;
	}

	private static final class HeldItems extends HeldItemFeatureRenderer<NamedCrewCrossedEntity, BruteModel> {
		private HeldItems(BruteRenderer renderer, HeldItemRenderer heldItemRenderer) {
			super(renderer, heldItemRenderer);
		}

		@Override
		protected void renderItem(LivingEntity entity, ItemStack stack, ModelTransformationMode mode, Arm arm,
				MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light) {
			if (arm == entity.getMainArm() && BruteModel.showsClub((NamedCrewCrossedEntity) entity)) {
				return;
			}
			super.renderItem(entity, stack, mode, arm, matrices, vertexConsumers, light);
		}
	}
}
