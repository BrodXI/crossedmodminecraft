package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;

/** A body on the vanilla joints with elbows and knees of its own. {@link CrossedMotion} moves it, {@link CampPoser} settles it down. */
public class CrossedEntityModel<T extends Crossed> extends BipedEntityModel<T> {
	public static final EntityModelLayer INNER_ARMOR_LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "crossed"), "inner_armor");
	public static final EntityModelLayer OUTER_ARMOR_LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "crossed"), "outer_armor");

	final CrossedMotion.Rig rig;
	CrossedMotion.State motion;

	public CrossedEntityModel(ModelPart root) {
		super(root);
		this.rig = new CrossedMotion.Rig(root);
	}

	/** Nothing of the vanilla pose is kept, so it is not even worked out. */
	@Override
	public void setAngles(T entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch) {
		this.sneaking = entity.isSneaking();
		move(headYaw, headPitch);
		if (this.leaningPitch <= 0.0F) { CampPoser.bend(entity, this, animationProgress, limbDistance, this.rig.elbows, this.rig.knees, this.rig.ankles); }
		this.rig.bendMiddles();
	}

	/** The renderer has already worked out the motion for this body and this frame. */
	protected final void move(float headYaw, float headPitch) {
		if (this.motion != null) { this.rig.apply(this.motion.now, headYaw, headPitch, this.motion.standing); }
		this.rig.blink(this.motion != null && this.motion.blink);
		this.hat.copyTransform(this.head);
	}

	/** What a hand holds goes with the forearm. */
	@Override
	public void setArmAngle(Arm arm, MatrixStack matrices) {
		super.setArmAngle(arm, matrices);
		ModelPart elbow = this.rig.elbows[arm == Arm.RIGHT ? 0 : 1];
		elbow.rotate(matrices);
		matrices.translate(-elbow.pivotX / 16.0F, -elbow.pivotY / 16.0F, -elbow.pivotZ / 16.0F);
	}

	@Override
	public void copyBipedStateTo(BipedEntityModel<T> model) {
		super.copyBipedStateTo(model);
		if (model instanceof CrossedArmorModel<T> armor) { armor.bendLike(this.rig); }
	}
}
