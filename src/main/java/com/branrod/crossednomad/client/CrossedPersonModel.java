package com.branrod.crossednomad.client;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.ModelPart;
import net.minecraft.entity.EquipmentSlot;

/** One of the {@link CrossedPeople}. Whatever would stick out of a piece of armor is left off while it is worn. */
class CrossedPersonModel<T extends Crossed> extends CrossedEntityModel<T> {
	private final ModelPart hair;
	private final ModelPart coat;
	private final ModelPart rightBoot;
	private final ModelPart leftBoot;

	CrossedPersonModel(ModelPart root) {
		super(root);
		this.hair = this.head.getChild(CrossedPeople.HAIR);
		this.coat = this.body.getChild(CrossedPeople.COAT);
		this.rightBoot = this.rightLeg.getChild(CrossedPeople.BOOT);
		this.leftBoot = this.leftLeg.getChild(CrossedPeople.BOOT);
	}

	@Override
	public void setAngles(T entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch) {
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
		this.hair.visible = entity.getEquippedStack(EquipmentSlot.HEAD).isEmpty();
		this.coat.visible = entity.getEquippedStack(EquipmentSlot.CHEST).isEmpty();
		this.rightBoot.visible = this.leftBoot.visible = entity.getEquippedStack(EquipmentSlot.FEET).isEmpty();
	}
}
