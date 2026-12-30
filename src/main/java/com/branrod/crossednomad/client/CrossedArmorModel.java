package com.branrod.crossednomad.client;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.BipedEntityModel;

/** Vanilla armor cut at the waist, the elbows and the knees. It reads the vanilla textures, so armor of other mods fits as well. */
public final class CrossedArmorModel<T extends Crossed> extends BipedEntityModel<T> {
	private final CrossedMotion.Rig rig;

	CrossedArmorModel(ModelPart root) {
		super(root);
		this.rig = new CrossedMotion.Rig(root);
	}

	void bendLike(CrossedMotion.Rig body) {
		for (int side = 0; side < 2; side++) {
			this.rig.elbows[side].copyTransform(body.elbows[side]);
			this.rig.knees[side].copyTransform(body.knees[side]);
			this.rig.ankles[side].copyTransform(body.ankles[side]);
		}
		this.rig.pelvis.copyTransform(body.pelvis);
		this.rig.belly.copyTransform(body.belly);
		this.rig.bendMiddles();
	}

	public static TexturedModelData create(float thickness) {
		ModelData data = BipedEntityModel.getModelData(new Dilation(thickness), 0.0F);
		ModelPartData root = data.getRoot();
		ModelPartData body = root.addChild("body", trunk(16, 0.0F, 7, thickness, thickness, 0.0F), ModelTransform.NONE);
		body.addChild("belly", trunk(16 + 5, -2.0F, 4, thickness - 0.08F, -0.3F, -0.3F), ModelTransform.pivot(0.0F, 7.0F, 0.0F));
		body.addChild("pelvis", trunk(16 + 7, 0.0F, 5, thickness, 0.0F, thickness), ModelTransform.pivot(0.0F, 7.0F, 0.0F));
		for (boolean left : new boolean[] {false, true}) {
			float side = left ? 1.0F : -1.0F;
			String name = left ? "left_" : "right_";
			limb(root, name + "arm", name + "elbow", name + "forearm", null, 40, left, 5.0F * side, 2.0F, side, -2.0F, 4.0F, thickness, thickness);
			// The legs stand side by side, and neither may grow into the other.
			limb(root, name + "leg", name + "knee", name + "shin", name + "foot", 0, left, 2.0F * side, 12.0F, 0.0F, 0.0F, 6.0F, thickness - 0.1F, -0.02F);
		}
		return TexturedModelData.of(data, 64, 32);
	}

	/** Both halves keep their place in the texture; the ends inside the limb are never seen. */
	private static void limb(ModelPartData root, String upper, String middle, String lower, String end, int u, boolean left,
			float x, float y, float centre, float top, float joint, float thickness, float inner) {
		int above = (int) (joint - top);
		ModelPartData limb = root.addChild(upper, box(u, 16, left, centre - 2.0F, top, above, thickness, inner, thickness, 0.0F),
				ModelTransform.pivot(x, y, 0.0F));
		limb.addChild(middle, box(u, 16 + above - 2, left, -2.0F, -2.0F, 4, thickness - 0.08F, inner - 0.08F, -0.3F, -0.3F),
				ModelTransform.pivot(centre, joint, 0.0F));
		int below = end == null ? 12 - above : 4;
		ModelPartData low = limb.addChild(lower, box(u, 16 + above, left, -2.0F, 0.0F, below, thickness, inner, 0.0F, end == null ? thickness : 0.0F),
				ModelTransform.pivot(centre, joint, 0.0F));
		if (end != null) {
			low.addChild(end, box(u, 16 + 9, left, -2.0F, -1.0F, 3, thickness + 0.07F, inner - 0.07F, 0.0F, 0.3F), ModelTransform.pivot(0.0F, 4.0F, 0.0F));
		}
	}

	private static ModelPartBuilder trunk(int v, float y, int height, float wide, float up, float down) {
		return ModelPartBuilder.create().uv(16, v).cuboid(-4.0F, y + 0.5F * (down - up), -2.0F, 8.0F, height, 4.0F,
				new Dilation(wide, 0.5F * (up + down), wide));
	}

	private static ModelPartBuilder box(int u, int v, boolean left, float x, float y, int height, float out, float in, float up, float down) {
		float width = 0.5F * (out + in);
		float shift = 0.5F * (out - in) * (left ? 1.0F : -1.0F);
		return ModelPartBuilder.create().uv(u, v).mirrored(left).cuboid(x + shift, y + 0.5F * (down - up), -2.0F, 4.0F, height, 4.0F,
				new Dilation(width, 0.5F * (up + down), out));
	}
}
