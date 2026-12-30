package com.branrod.crossednomad.client;

import java.util.stream.Stream;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.ModelPart;
import net.minecraft.entity.EquipmentSlot;

/** One of the {@link CrossedPeople}. Whatever would stick out of a piece of armor is left off while it is worn. */
class CrossedPersonModel<T extends Crossed> extends CrossedEntityModel<T> {
	private final ModelPart hair;
	private final ModelPart[] coat;
	private final ModelPart[] boots;

	CrossedPersonModel(ModelPart root) {
		super(root);
		this.hair = this.head.getChild(CrossedPeople.HAIR);
		this.coat = Stream.of(this.body.getChild(CrossedPeople.COAT), this.body.getChild("belly").getChild(CrossedPeople.COAT),
				this.body.getChild("pelvis").getChild(CrossedPeople.COAT), this.rightArm.getChild(CrossedPeople.SHOULDER),
				this.leftArm.getChild(CrossedPeople.SHOULDER)).toArray(ModelPart[]::new);
		this.boots = Stream.concat(Stream.of(this.rig.knees), Stream.of(this.rig.ankles)).map(shin -> shin.getChild(CrossedPeople.BOOT)).toArray(ModelPart[]::new);
	}

	@Override
	public void setAngles(T entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch) {
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
		this.hair.visible = entity.getEquippedStack(EquipmentSlot.HEAD).isEmpty();
		for (ModelPart part : this.coat) { part.visible = entity.getEquippedStack(EquipmentSlot.CHEST).isEmpty(); }
		for (ModelPart part : this.boots) { part.visible = entity.getEquippedStack(EquipmentSlot.FEET).isEmpty(); }
	}
}
