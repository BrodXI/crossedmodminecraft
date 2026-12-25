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
import net.minecraft.util.math.MathHelper;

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

	/** Vanilla armor textures are half as tall as a skin. */
	public static TexturedModelData createArmorModelData(Dilation dilation) {
		return TexturedModelData.of(BipedEntityModel.getModelData(dilation, 0.0F), 64, 32);
	}

	@Override
	public void setAngles(T entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch) {
		this.sneaking = entity.isSneaking();
		// Vanilla does not write every pivot and every roll, and the poses of a camp use them all.
		for (ModelPart part : new ModelPart[] {this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg}) { part.resetTransform(); }
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
		CrossbowPosing.meleeAttack(
				this.leftArm,
				this.rightArm,
				entity.isAttacking(),
				this.handSwingProgress,
				animationProgress);
		if (this.leaningPitch > 0.0F) {
			poseSwimming(limbAngle, animationProgress);
		} else {
			poseForCamp(entity, animationProgress, limbDistance);
		}
	}

	protected void poseForCamp(T entity, float animationProgress, float limbDistance) {
		CampPoser.bend(entity, this, animationProgress, limbDistance, null, null);
	}

	/** The Drowned stroke, arms reaching ahead and legs kicking, but beating faster the faster they swim. */
	private void poseSwimming(float limbAngle, float animationProgress) {
		float lean = this.leaningPitch;
		float beat = MathHelper.sin(0.1F * animationProgress + 0.45F * limbAngle);
		float reach = (float) (-Math.PI * 4.0D / 5.0D);
		// A striking arm keeps its swing.
		float free = this.handSwingProgress > 0.0F ? 0.35F : 1.0F;
		this.rightArm.pitch = this.lerpAngle(lean * free, this.rightArm.pitch, reach) + lean * free * 0.35F * beat;
		this.leftArm.pitch = this.lerpAngle(lean, this.leftArm.pitch, reach) - lean * 0.35F * beat;
		this.rightArm.yaw = MathHelper.lerp(lean * free, this.rightArm.yaw, 0.0F);
		this.leftArm.yaw = MathHelper.lerp(lean, this.leftArm.yaw, 0.0F);
		this.rightArm.roll = this.lerpAngle(lean * free, this.rightArm.roll, -0.15F);
		this.leftArm.roll = this.lerpAngle(lean, this.leftArm.roll, 0.15F);
		// Legs trail and kick instead of running.
		float trail = 1.0F - 0.75F * lean;
		this.leftLeg.pitch = this.leftLeg.pitch * trail - lean * 0.55F * beat;
		this.rightLeg.pitch = this.rightLeg.pitch * trail + lean * 0.55F * beat;
		// Eyes forward, as a swimming player holds its head.
		this.head.pitch = this.lerpAngle(lean, this.head.pitch, (float) (-Math.PI / 4.0D));
		this.hat.copyTransform(this.head);
	}
}
