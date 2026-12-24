package com.branrod.crossednomad.client;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;

/** Named Crossed share one entity type, so the rare Brute is handed to its own renderer here. */
public class NamedCrewRenderer extends CrossedEntityRenderer<NamedCrewCrossedEntity> {
	private final BruteRenderer brute;

	public NamedCrewRenderer(EntityRendererFactory.Context context) {
		super(context, "named_crew_crossed.png");
		this.brute = new BruteRenderer(context);
	}

	/** The dispatcher asks only the registered renderer, so the Brute's shadow has to be answered here. */
	@Override
	protected float getShadowRadius(NamedCrewCrossedEntity entity) {
		return entity.isBrute() ? BruteRenderer.SHADOW_RADIUS * entity.getScaleFactor() : super.getShadowRadius(entity);
	}

	@Override
	public void render(NamedCrewCrossedEntity entity, float yaw, float tickDelta, MatrixStack matrices,
			VertexConsumerProvider vertexConsumers, int light) {
		if (entity.isBrute()) {
			this.brute.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
		} else {
			super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
		}
	}
}
