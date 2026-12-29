package com.branrod.crossednomad.client;

import java.util.List;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/** Draws every Crossed but the Brute, each as the person its UUID says it is. */
public class CrossedEntityRenderer<T extends Crossed> extends BipedEntityRenderer<T, CrossedEntityModel<T>> {
	static final float SWIM_LEAN = 78.0F;

	private final List<CrossedPeople.Person> people;
	private final List<? extends CrossedEntityModel<T>> models;

	public static <T extends Crossed> CrossedEntityRenderer<T> ordinary(EntityRendererFactory.Context context) {
		return new CrossedEntityRenderer<>(context, CrossedPeople.ORDINARY);
	}

	public static <T extends Crossed> CrossedEntityRenderer<T> hunter(EntityRendererFactory.Context context) {
		return new CrossedEntityRenderer<>(context, CrossedPeople.HUNTERS);
	}

	protected CrossedEntityRenderer(EntityRendererFactory.Context context, List<CrossedPeople.Person> people) {
		this(context, people, people.stream().map(person -> new CrossedPersonModel<T>(context.getPart(person.layer()))).toList());
	}

	private CrossedEntityRenderer(EntityRendererFactory.Context context, List<CrossedPeople.Person> people, List<CrossedPersonModel<T>> models) {
		super(context, models.getFirst(), 0.5F);
		this.people = people;
		this.models = models;
		// The one every biped comes with knows nothing of the tools of those who are building.
		this.features.removeIf(feature -> feature instanceof HeldItemFeatureRenderer);
		this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()) {
			@Override
			protected void renderItem(LivingEntity entity, ItemStack stack, ModelTransformationMode mode, Arm arm, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light) {
				super.renderItem(entity, CampTools.shown(entity, stack, arm), mode, arm, matrices, vertexConsumers, light);
			}
		});
		this.addFeature(new ArmorFeatureRenderer<>(
					this,
					new CrossedArmorModel<>(context.getPart(CrossedEntityModel.INNER_ARMOR_LAYER)),
					new CrossedArmorModel<>(context.getPart(CrossedEntityModel.OUTER_ARMOR_LAYER)),
					context.getModelManager()));
	}

	@Override
	public void render(T entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light) {
		// Armor and held items ask the renderer for its model too, so it has to be the right one before anything is drawn.
		this.model = this.models.get(CrossedPeople.of(entity.getUuid(), this.people.size()));
		super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
	}

	/** Lays a swimmer level and tilts it with its dive or climb, as vanilla does for Drowned, but fully stretched out like a swimming player. */
	@Override
	protected void setupTransforms(T entity, MatrixStack matrices, float animationProgress, float bodyYaw,
			float tickDelta, float scale) {
		super.setupTransforms(entity, matrices, animationProgress, bodyYaw, tickDelta, scale);
		this.model.motion = CrossedMotion.advance(entity, animationProgress, tickDelta, bodyYaw, scale);
		CrossedMotion.place(this.model.motion, matrices, 1.0F);
		leanSwimmer(entity, this.model.motion, matrices, tickDelta, scale, scale);
		CampPoser.place(entity, matrices, animationProgress, 1.0F);
	}

	/** They fall in their own way. */
	@Override
	protected float getLyingAngle(T entity) { return 0.0F; }

	static void leanSwimmer(Crossed entity, CrossedMotion.State motion, MatrixStack matrices, float tickDelta, float scale, float size) {
		float lean = entity.getLeaningPitch(tickDelta);
		if (lean > 0.0F) {
			float tilt = MathHelper.lerp(lean, 0.0F, -CrossedMotion.lying(motion, SWIM_LEAN + entity.getPitch(tickDelta), size));
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tilt), 0.0F, entity.getHeight() / 2.0F / scale, 0.0F);
		}
	}

	@Override
	public Identifier getTexture(T entity) {
		return this.people.get(CrossedPeople.of(entity.getUuid(), this.people.size())).texture();
	}
}
