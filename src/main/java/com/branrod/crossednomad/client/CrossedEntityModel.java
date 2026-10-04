package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.CrossbowPosing;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;

public class CrossedEntityModel<T extends Crossed> extends BipedEntityModel<T> {
	public static final EntityModelLayer MAIN_LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "crossed"), "main");
	public static final EntityModelLayer INNER_ARMOR_LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "crossed"), "inner_armor");
	public static final EntityModelLayer OUTER_ARMOR_LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "crossed"), "outer_armor");

	public CrossedEntityModel(ModelPart root) {
		super(root);
	}

	public static TexturedModelData createTexturedModelData(Dilation dilation) {
		return TexturedModelData.of(BipedEntityModel.getModelData(dilation, 0.0F), 64, 64);
	}

	@Override
	public void setAngles(T entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch) {
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
		CrossbowPosing.meleeAttack(
				this.leftArm,
				this.rightArm,
				entity.isAttacking(),
				this.handSwingProgress,
				animationProgress);
	}
}
