package com.branrod.crossednomad.client;

import java.util.List;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Draws the ordinary Crossed, each as the person its UUID says it is. */
public class CrossedPersonRenderer<T extends Crossed> extends CrossedEntityRenderer<T> {
	private final List<CrossedPersonModel<T>> models;

	public CrossedPersonRenderer(EntityRendererFactory.Context context) {
		this(context, CrossedPeople.ALL.stream()
				.map(person -> new CrossedPersonModel<T>(context.getPart(person.layer()))).toList());
	}

	private CrossedPersonRenderer(EntityRendererFactory.Context context, List<CrossedPersonModel<T>> models) {
		super(context, models.getFirst(), CrossedPeople.ALL.getFirst().texture());
		this.models = models;
	}

	@Override
	public void render(T entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light) {
		// Armor and held items ask the renderer for its model too, so it has to be the right one before anything is drawn.
		this.model = this.models.get(CrossedPeople.of(entity.getUuid()));
		super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
	}

	@Override
	public Identifier getTexture(T entity) {
		return CrossedPeople.ALL.get(CrossedPeople.of(entity.getUuid())).texture();
	}
}
