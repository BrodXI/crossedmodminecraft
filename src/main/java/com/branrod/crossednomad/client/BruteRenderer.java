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
import net.minecraft.text.Text;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;

/** Draws the Brute. Worn armor is not drawn: vanilla armor pieces are far too small for this body. */
class BruteRenderer extends MobEntityRenderer<NamedCrewCrossedEntity, BruteModel> {
	private static final Identifier TEXTURE = Identifier.of(CrossedNomad.MOD_ID, "textures/entity/crossed_brute.png");
	/** About 2.6 blocks tall, against a player's 1.9. Only drawn larger: the body must still fit two-block doorways. */
	static final float SIZE = 1.2F;
	private static final float LABEL_LIFT = 0.45F;
	static final float SHADOW_RADIUS = 0.8F * SIZE;

	BruteRenderer(EntityRendererFactory.Context context) {
		super(context, new BruteModel(context.getPart(BruteModel.LAYER)), SHADOW_RADIUS);
		this.addFeature(new HeldItems(this, context.getHeldItemRenderer()));
	}

	@Override
	protected void setupTransforms(NamedCrewCrossedEntity entity, MatrixStack matrices, float animationProgress,
			float bodyYaw, float tickDelta, float scale) {
		super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta, scale);
		this.model.motion = CrossedMotion.advance(entity, animationProgress, tickDelta, bodyYaw, scale * SIZE);
		CrossedMotion.place(this.model.motion, matrices, SIZE);
		CrossedEntityRenderer.leanSwimmer(entity, this.model.motion, matrices, tickDelta, scale, scale * SIZE);
		CampPoser.place(entity, matrices, animationProgress, SIZE);
	}

	@Override
	protected float getLyingAngle(NamedCrewCrossedEntity entity) { return 0.0F; }

	@Override
	protected void scale(NamedCrewCrossedEntity entity, MatrixStack matrices, float tickDelta) {
		super.scale(entity, matrices, tickDelta);
		matrices.scale(SIZE, SIZE, SIZE);
	}

	/** The nameplate hangs from the ordinary body height, which is inside this head. */
	@Override
	protected void renderLabelIfPresent(NamedCrewCrossedEntity entity, Text text, MatrixStack matrices,
			VertexConsumerProvider vertexConsumers, int light, float tickDelta) {
		matrices.push();
		matrices.translate(0.0F, LABEL_LIFT, 0.0F);
		super.renderLabelIfPresent(entity, text, matrices, vertexConsumers, light, tickDelta);
		matrices.pop();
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
