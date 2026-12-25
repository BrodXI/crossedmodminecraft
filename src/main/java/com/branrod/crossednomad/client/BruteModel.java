package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;

/**
 * The Brute. Keeps the vanilla biped joints, so every Crossed animation drives it; all bulk is in the cuboids.
 * Elbows, wrists, knees and the like hang below those joints and stay at rest unless {@link BruteAnimator} plays a clip.
 * The geometry is exported from {@code research/models/crossed_brute/crossed_brute.bbmodel}.
 */
public class BruteModel extends CrossedEntityModel<NamedCrewCrossedEntity> {
	public static final EntityModelLayer LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "brute"), "main");
	/** From the vanilla grip to the Brute's fist, in blocks. */
	private static final float GRIP_OUT = 3.6F / 16.0F;
	private static final float GRIP_DOWN = 2.9F / 16.0F;

	private final ModelPart club;
	private final BruteAnimator animator;
	private final ModelPart[] elbows;
	private final ModelPart[] knees;

	public BruteModel(ModelPart root) {
		super(root);
		this.club = this.rightArm.getChild("right_forearm").getChild("right_hand").getChild("club");
		this.animator = new BruteAnimator(root);
		this.elbows = new ModelPart[] {this.rightArm.getChild("right_forearm"), this.leftArm.getChild("left_forearm")};
		this.knees = new ModelPart[] {this.rightLeg.getChild("right_shin"), this.leftLeg.getChild("left_shin")};
	}

	/** The club stands in for any melee weapon; a bow or crossbow has to be seen. */
	static boolean showsClub(NamedCrewCrossedEntity entity) {
		return !(entity.getMainHandStack().getItem() instanceof RangedWeaponItem);
	}

	@Override
	public void setAngles(NamedCrewCrossedEntity entity, float limbAngle, float limbDistance, float animationProgress,
			float headYaw, float headPitch) {
		// Vanilla does not write every pivot, and this model is shared by all Brutes.
		this.animator.reset();
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);
		this.club.visible = showsClub(entity);
		boolean camping = CampPoser.posing(entity);
		this.animator.animate(entity, animationProgress, headYaw, headPitch, this.club.visible && this.leaningPitch <= 0.0F && !camping);
		if (camping && this.leaningPitch <= 0.0F) { CampPoser.bend(entity, this, animationProgress, limbDistance, this.elbows, this.knees); }
	}

	/** Only once its own animations have had their say. */
	@Override
	protected void poseForCamp(NamedCrewCrossedEntity entity, float animationProgress, float limbDistance) {
	}

	@Override
	public void setArmAngle(Arm arm, MatrixStack matrices) {
		super.setArmAngle(arm, matrices);
		String side = arm == Arm.RIGHT ? "right" : "left";
		ModelPart forearm = this.getArm(arm).getChild(side + "_forearm");
		ModelPart hand = forearm.getChild(side + "_hand");
		forearm.rotate(matrices);
		hand.rotate(matrices);
		ModelTransform elbow = forearm.getDefaultTransform();
		ModelTransform wrist = hand.getDefaultTransform();
		matrices.translate((arm == Arm.RIGHT ? -GRIP_OUT : GRIP_OUT) - (elbow.pivotX + wrist.pivotX) / 16.0F,
				GRIP_DOWN - (elbow.pivotY + wrist.pivotY) / 16.0F, -(elbow.pivotZ + wrist.pivotZ) / 16.0F);
	}

	public static TexturedModelData createTexturedModelData() {
		ModelData modelData = new ModelData();
		ModelPartData root = modelData.getRoot();
		// BipedEntityModel requires a hat; the Brute has none.
		root.addChild("hat", ModelPartBuilder.create(), ModelTransform.NONE);

		ModelPartData head = root.addChild("head", ModelPartBuilder.create().uv(39, 71).cuboid(-3.5F, -2.0F, -3.0F, 7.0F, 3.0F, 6.0F, Dilation.NONE)
				.uv(25, 100).cuboid(-4.0F, -0.9F, -3.8F, 8.0F, 1.0F, 6.0F, new Dilation(0.05F))
				.uv(34, 0).cuboid(-4.0F, -9.6F, -3.5F, 8.0F, 9.0F, 7.0F, Dilation.NONE)
				.uv(86, 108).cuboid(-4.0F, -9.6F, -4.5F, 8.0F, 5.0F, 1.0F, Dilation.NONE)
				.uv(104, 122).cuboid(-4.5F, -4.6F, -4.5F, 2.0F, 3.0F, 1.0F, Dilation.NONE)
				.uv(111, 122).cuboid(2.5F, -4.6F, -4.5F, 2.0F, 3.0F, 1.0F, Dilation.NONE)
				.uv(66, 71).cuboid(-4.4F, -4.4F, -3.6F, 1.0F, 4.0F, 5.0F, Dilation.NONE)
				.uv(81, 71).cuboid(3.4F, -4.4F, -3.6F, 1.0F, 4.0F, 5.0F, Dilation.NONE)
				.uv(54, 100).cuboid(-3.5F, -10.2F, -3.6F, 7.0F, 1.0F, 6.0F, Dilation.NONE)
				.uv(107, 128).cuboid(-1.0F, -7.0F, -5.4F, 2.0F, 2.0F, 1.0F, Dilation.NONE)
				.uv(18, 137).cuboid(-1.5F, -5.6F, -5.6F, 3.0F, 1.0F, 1.0F, new Dilation(-0.1F))
				.uv(9, 122).cuboid(-4.8F, -7.3F, -0.8F, 1.0F, 3.0F, 2.0F, Dilation.NONE)
				.uv(16, 122).cuboid(3.8F, -7.3F, -0.8F, 1.0F, 3.0F, 2.0F, Dilation.NONE)
				.uv(27, 137).cuboid(1.0F, -4.9F, -4.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.17F))
				.uv(32, 137).cuboid(-0.3F, -4.9F, -4.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.17F))
				.uv(37, 137).cuboid(-2.1F, -4.9F, -4.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.17F)), ModelTransform.pivot(0.0F, 0.0F, 0.0F));

		head.addChild("jaw", ModelPartBuilder.create().uv(104, 133).cuboid(-4.0F, 1.0F, -5.5F, 8.0F, 1.0F, 1.0F, Dilation.NONE)
				.uv(92, 128).cuboid(-3.0F, 1.4F, -6.1F, 6.0F, 2.0F, 1.0F, new Dilation(0.05F))
				.uv(42, 137).cuboid(0.6F, 0.2F, -5.45F, 1.0F, 1.0F, 1.0F, new Dilation(-0.2F))
				.uv(47, 137).cuboid(-1.2F, 0.2F, -5.45F, 1.0F, 1.0F, 1.0F, new Dilation(-0.2F))
				.uv(52, 137).cuboid(-2.2F, 0.2F, -5.45F, 1.0F, 1.0F, 1.0F, new Dilation(-0.2F))
				.uv(59, 137).cuboid(-1.5F, 0.5F, -5.3F, 3.0F, 1.0F, 1.0F, Dilation.NONE), ModelTransform.pivot(0.0F, -2.6F, 1.0F));

		head.addChild("brow_dark_left_r1", ModelPartBuilder.create().uv(9, 137).cuboid(-1.5F, -0.5F, -0.5F, 3.0F, 1.0F, 1.0F, new Dilation(-0.12F)), ModelTransform.of(2.2F, -7.5F, -4.5F, 0.0F, 0.0F, -0.384F));

		head.addChild("brow_dark_right_r1", ModelPartBuilder.create().uv(0, 137).cuboid(-1.5F, -0.5F, -0.5F, 3.0F, 1.0F, 1.0F, new Dilation(-0.12F)), ModelTransform.of(-2.2F, -7.5F, -4.5F, 0.0F, 0.0F, 0.384F));

		ModelPartData body = root.addChild("body", ModelPartBuilder.create().uv(0, 21).cuboid(-6.0F, 0.0F, -4.0F, 12.0F, 7.0F, 7.0F, new Dilation(0.05F))
				.uv(82, 122).cuboid(-4.1F, 1.5F, -4.7F, 4.0F, 3.0F, 1.0F, Dilation.NONE)
				.uv(93, 122).cuboid(0.1F, 1.5F, -4.7F, 4.0F, 3.0F, 1.0F, Dilation.NONE)
				.uv(0, 108).cuboid(-5.0F, -0.5F, -2.5F, 10.0F, 1.0F, 5.0F, Dilation.NONE)
				.uv(39, 21).cuboid(-7.0F, -0.5F, 2.6F, 14.0F, 13.0F, 1.0F, Dilation.NONE)
				.uv(0, 0).cuboid(-7.0F, -0.5F, -4.4F, 1.0F, 13.0F, 7.0F, Dilation.NONE)
				.uv(17, 0).cuboid(6.0F, -0.5F, -4.4F, 1.0F, 13.0F, 7.0F, Dilation.NONE)
				.uv(94, 81).cuboid(-7.0F, 0.0F, -5.2F, 4.0F, 7.0F, 1.0F, new Dilation(0.1F))
				.uv(105, 81).cuboid(3.0F, 0.0F, -5.2F, 4.0F, 7.0F, 1.0F, new Dilation(0.1F))
				.uv(56, 60).cuboid(-7.0F, -1.0F, -4.6F, 4.0F, 1.0F, 8.0F, new Dilation(0.05F))
				.uv(81, 60).cuboid(3.0F, -1.0F, -4.6F, 4.0F, 1.0F, 8.0F, new Dilation(0.05F))
				.uv(46, 133).cuboid(-4.1F, 1.4F, -5.85F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(51, 133).cuboid(3.1F, 1.4F, -5.85F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(56, 133).cuboid(-4.1F, 4.1F, -5.85F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(61, 133).cuboid(3.1F, 4.1F, -5.85F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(11, 91).cuboid(-6.6F, -0.6F, -5.9F, 2.0F, 7.0F, 1.0F, Dilation.NONE)
				.uv(18, 91).cuboid(4.6F, -0.6F, -5.9F, 2.0F, 7.0F, 1.0F, Dilation.NONE)
				.uv(73, 36).cuboid(-6.6F, -1.6F, -5.6F, 2.0F, 1.0F, 9.0F, Dilation.NONE)
				.uv(96, 36).cuboid(4.6F, -1.6F, -5.6F, 2.0F, 1.0F, 9.0F, Dilation.NONE)
				.uv(86, 133).cuboid(-7.1F, 3.8F, -6.3F, 3.0F, 1.0F, 1.0F, Dilation.NONE)
				.uv(95, 133).cuboid(4.1F, 3.8F, -6.3F, 3.0F, 1.0F, 1.0F, Dilation.NONE)
				.uv(0, 49).cuboid(-7.4F, 6.8F, -5.4F, 1.0F, 1.0F, 9.0F, new Dilation(0.05F))
				.uv(21, 49).cuboid(6.4F, 6.8F, -5.4F, 1.0F, 1.0F, 9.0F, new Dilation(0.05F)), ModelTransform.pivot(0.0F, 0.0F, 0.0F));

		body.addChild("waist", ModelPartBuilder.create().uv(0, 71).cuboid(-6.0F, -1.0F, -3.8F, 12.0F, 2.0F, 7.0F, new Dilation(0.05F)), ModelTransform.pivot(0.0F, 13.0F, 0.0F));

		body.addChild("belly", ModelPartBuilder.create().uv(65, 0).cuboid(-6.0F, -6.0F, -5.0F, 12.0F, 7.0F, 8.0F, Dilation.NONE), ModelTransform.pivot(0.0F, 12.0F, 0.0F));

		body.addChild("gut", ModelPartBuilder.create().uv(84, 91).cuboid(-4.0F, -1.5F, -3.2F, 8.0F, 5.0F, 2.0F, Dilation.NONE), ModelTransform.pivot(0.0F, 9.0F, -3.0F));

		body.addChild("right_vest", ModelPartBuilder.create().uv(116, 81).cuboid(-2.1F, 0.0F, -1.0F, 4.0F, 7.0F, 1.0F, Dilation.NONE)
				.uv(42, 60).cuboid(-2.1F, 0.0F, 0.0F, 1.0F, 7.0F, 2.0F, Dilation.NONE)
				.uv(111, 115).cuboid(-1.8F, 1.5F, -1.4F, 3.0F, 4.0F, 1.0F, new Dilation(-0.1F))
				.uv(26, 133).cuboid(-1.7F, 0.8F, -1.6F, 3.0F, 1.0F, 1.0F, new Dilation(0.05F))
				.uv(66, 133).cuboid(1.1F, 1.8F, -1.65F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(76, 133).cuboid(1.1F, 5.0F, -1.65F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F)), ModelTransform.pivot(-5.2F, 6.0F, -5.6F));

		body.addChild("left_vest", ModelPartBuilder.create().uv(0, 91).cuboid(-1.9F, 0.0F, -1.0F, 4.0F, 7.0F, 1.0F, Dilation.NONE)
				.uv(49, 60).cuboid(1.1F, 0.0F, 0.0F, 1.0F, 7.0F, 2.0F, Dilation.NONE)
				.uv(0, 122).cuboid(-1.2F, 1.5F, -1.4F, 3.0F, 4.0F, 1.0F, new Dilation(-0.1F))
				.uv(37, 133).cuboid(-1.3F, 0.8F, -1.6F, 3.0F, 1.0F, 1.0F, new Dilation(0.05F))
				.uv(71, 133).cuboid(-2.1F, 1.8F, -1.65F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F))
				.uv(81, 133).cuboid(-2.1F, 5.0F, -1.65F, 1.0F, 1.0F, 1.0F, new Dilation(-0.22F)), ModelTransform.pivot(5.2F, 6.0F, -5.6F));

		body.addChild("pack", ModelPartBuilder.create().uv(70, 21).cuboid(-4.0F, -1.0F, 0.0F, 8.0F, 10.0F, 4.0F, Dilation.NONE)
				.uv(0, 100).cuboid(-4.0F, -1.4F, 0.2F, 8.0F, 3.0F, 4.0F, new Dilation(0.3F))
				.uv(25, 91).cuboid(-3.0F, 3.4F, 3.5F, 6.0F, 5.0F, 2.0F, Dilation.NONE)
				.uv(31, 108).cuboid(-5.0F, 8.0F, 0.3F, 10.0F, 3.0F, 3.0F, Dilation.NONE)
				.uv(58, 108).cuboid(-2.6F, 0.4F, 4.1F, 1.0F, 5.0F, 1.0F, new Dilation(-0.1F))
				.uv(63, 108).cuboid(1.6F, 0.4F, 4.1F, 1.0F, 5.0F, 1.0F, new Dilation(-0.1F))
				.uv(68, 108).cuboid(-3.6F, 8.0F, 0.3F, 1.0F, 3.0F, 3.0F, new Dilation(0.2F))
				.uv(77, 108).cuboid(2.6F, 8.0F, 0.3F, 1.0F, 3.0F, 3.0F, new Dilation(0.2F)), ModelTransform.pivot(0.0F, 2.0F, 3.4F));

		body.addChild("vest_collar_left_r1", ModelPartBuilder.create().uv(106, 115).cuboid(-0.5F, -3.6F, -0.5F, 1.0F, 4.0F, 1.0F, Dilation.NONE), ModelTransform.of(2.7F, 3.0F, -5.0F, 0.0F, 0.0F, 0.2443F));

		body.addChild("vest_collar_right_r1", ModelPartBuilder.create().uv(101, 115).cuboid(-0.5F, -3.6F, -0.5F, 1.0F, 4.0F, 1.0F, Dilation.NONE), ModelTransform.of(-2.7F, 3.0F, -5.0F, 0.0F, 0.0F, -0.2443F));

		ModelPartData right_arm = root.addChild("right_arm", ModelPartBuilder.create().uv(25, 36).cuboid(-6.8F, -2.0F, -3.0F, 5.0F, 5.0F, 6.0F, new Dilation(0.15F))
				.uv(42, 49).cuboid(-7.2F, 2.4F, -2.6F, 5.0F, 4.0F, 5.0F, Dilation.NONE)
				.uv(105, 108).cuboid(-6.6F, 5.6F, -2.0F, 4.0F, 2.0F, 4.0F, Dilation.NONE), ModelTransform.pivot(-5.0F, 2.0F, 0.0F));

		ModelPartData right_forearm = right_arm.addChild("right_forearm", ModelPartBuilder.create().uv(84, 49).cuboid(-2.6F, 0.1F, -2.8F, 5.0F, 5.0F, 5.0F, new Dilation(0.1F))
				.uv(17, 115).cuboid(-2.6F, 4.1F, -2.8F, 5.0F, 1.0F, 5.0F, new Dilation(0.3F))
				.uv(38, 115).cuboid(-2.6F, 2.8F, -2.8F, 5.0F, 1.0F, 5.0F, new Dilation(0.45F)), ModelTransform.pivot(-4.6F, 6.7F, 0.0F));

		ModelPartData right_hand = right_forearm.addChild("right_hand", ModelPartBuilder.create().uv(81, 100).cuboid(-2.0F, -0.2F, -2.0F, 4.0F, 3.0F, 4.0F, Dilation.NONE)
				.uv(118, 122).cuboid(1.7F, 0.7F, -2.4F, 1.0F, 2.0F, 2.0F, Dilation.NONE)
				.uv(7, 128).cuboid(-2.4F, 0.15F, -2.1F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(17, 128).cuboid(-2.4F, 0.3F, -1.05F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(27, 128).cuboid(-2.4F, 0.3F, 0.0F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(37, 128).cuboid(-2.4F, 0.15F, 1.05F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F)), ModelTransform.pivot(0.0F, 4.9F, 0.0F));

		right_forearm.addChild("wrap_tail_r1", ModelPartBuilder.create().uv(23, 122).cuboid(-0.9F, -0.6F, -0.3F, 1.0F, 3.0F, 1.0F, new Dilation(-0.2F)), ModelTransform.of(-2.4F, 3.3F, 1.5F, 0.0F, 0.0F, 0.3491F));

		ModelPartData club = right_hand.addChild("club", ModelPartBuilder.create().uv(0, 60).cuboid(-1.0F, -1.0F, -3.5F, 2.0F, 2.0F, 8.0F, Dilation.NONE)
				.uv(64, 122).cuboid(-1.5F, -1.5F, 4.0F, 3.0F, 3.0F, 2.0F, new Dilation(-0.1F))
				.uv(114, 128).cuboid(-1.0F, -1.0F, -3.4F, 2.0F, 2.0F, 1.0F, new Dilation(0.25F))
				.uv(121, 128).cuboid(-1.0F, -1.0F, 2.6F, 2.0F, 2.0F, 1.0F, new Dilation(0.25F))
				.uv(75, 81).cuboid(-1.5F, -1.6F, -8.5F, 3.0F, 3.0F, 6.0F, Dilation.NONE)
				.uv(69, 128).cuboid(-1.8F, -2.0F, -6.8F, 1.0F, 2.0F, 2.0F, Dilation.NONE)
				.uv(75, 122).cuboid(1.2F, -0.4F, -8.0F, 1.0F, 2.0F, 2.0F, Dilation.NONE), ModelTransform.pivot(0.0F, 2.0F, 0.0F));

		ModelPartData club_head = club.addChild("club_head", ModelPartBuilder.create().uv(21, 60).cuboid(-2.0F, -2.2F, -5.5F, 4.0F, 4.0F, 6.0F, Dilation.NONE)
				.uv(0, 133).cuboid(0.8F, -1.2F, -7.0F, 1.0F, 1.0F, 2.0F, Dilation.NONE)
				.uv(85, 128).cuboid(-1.4F, -0.6F, -7.4F, 1.0F, 2.0F, 2.0F, Dilation.NONE)
				.uv(9, 133).cuboid(-0.2F, 0.4F, -6.6F, 1.0F, 1.0F, 2.0F, Dilation.NONE)
				.uv(68, 137).cuboid(-3.6F, -0.6F, -4.6F, 2.0F, 1.0F, 1.0F, new Dilation(-0.3F))
				.uv(75, 137).cuboid(1.4F, 0.0F, -3.0F, 2.0F, 1.0F, 1.0F, new Dilation(-0.3F))
				.uv(16, 133).cuboid(0.2F, -3.8F, -5.2F, 1.0F, 2.0F, 1.0F, new Dilation(-0.3F))
				.uv(21, 133).cuboid(-1.0F, 1.2F, -4.0F, 1.0F, 2.0F, 1.0F, new Dilation(-0.3F)), ModelTransform.of(0.0F, 0.0F, -8.0F, -0.2443F, 0.0F, 0.0F));

		club_head.addChild("club_stub_r1", ModelPartBuilder.create().uv(76, 128).cuboid(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F, Dilation.NONE), ModelTransform.of(-0.4F, -1.6F, -2.5F, -0.4363F, 0.0F, 0.0F));

		ModelPartData left_arm = root.addChild("left_arm", ModelPartBuilder.create().uv(50, 36).cuboid(1.8F, -2.0F, -3.0F, 5.0F, 5.0F, 6.0F, new Dilation(0.15F))
				.uv(63, 49).cuboid(2.2F, 2.4F, -2.6F, 5.0F, 4.0F, 5.0F, Dilation.NONE)
				.uv(0, 115).cuboid(2.6F, 5.6F, -2.0F, 4.0F, 2.0F, 4.0F, Dilation.NONE), ModelTransform.pivot(5.0F, 2.0F, 0.0F));

		ModelPartData left_forearm = left_arm.addChild("left_forearm", ModelPartBuilder.create().uv(105, 49).cuboid(-2.4F, 0.1F, -2.8F, 5.0F, 5.0F, 5.0F, new Dilation(0.1F)), ModelTransform.pivot(4.6F, 6.7F, 0.0F));

		left_forearm.addChild("left_hand", ModelPartBuilder.create().uv(98, 100).cuboid(-2.0F, -0.2F, -2.0F, 4.0F, 3.0F, 4.0F, Dilation.NONE)
				.uv(0, 128).cuboid(-2.7F, 0.7F, -2.4F, 1.0F, 2.0F, 2.0F, Dilation.NONE)
				.uv(12, 128).cuboid(1.4F, 0.15F, -2.1F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(22, 128).cuboid(1.4F, 0.3F, -1.05F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(32, 128).cuboid(1.4F, 0.3F, 0.0F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F))
				.uv(42, 128).cuboid(1.4F, 0.15F, 1.05F, 1.0F, 3.0F, 1.0F, new Dilation(-0.03F)), ModelTransform.pivot(0.0F, 4.9F, 0.0F));

		ModelPartData right_leg = root.addChild("right_leg", ModelPartBuilder.create().uv(95, 21).cuboid(-4.5F, 0.5F, -3.0F, 6.0F, 6.0F, 6.0F, new Dilation(0.05F))
				.uv(47, 128).cuboid(-3.5F, 4.0F, -3.4F, 4.0F, 3.0F, 1.0F, Dilation.NONE), ModelTransform.pivot(-1.9F, 12.0F, 0.0F));

		ModelPartData right_shin = right_leg.addChild("right_shin", ModelPartBuilder.create().uv(94, 71).cuboid(-2.5F, -0.6F, -2.2F, 5.0F, 4.0F, 5.0F, Dilation.NONE), ModelTransform.pivot(-1.5F, 6.2F, -0.2F));

		right_shin.addChild("right_foot", ModelPartBuilder.create().uv(59, 115).cuboid(-2.5F, -0.8F, -2.4F, 5.0F, 1.0F, 5.0F, new Dilation(0.3F))
				.uv(42, 91).cuboid(-2.6F, -1.0F, -2.4F, 5.0F, 3.0F, 5.0F, new Dilation(0.05F))
				.uv(30, 122).cuboid(-2.6F, 0.0F, -5.0F, 5.0F, 2.0F, 3.0F, Dilation.NONE)
				.uv(21, 81).cuboid(-2.6F, 1.2F, -5.1F, 5.0F, 1.0F, 8.0F, new Dilation(0.12F)), ModelTransform.pivot(0.0F, 3.6F, 0.2F));

		ModelPartData left_leg = root.addChild("left_leg", ModelPartBuilder.create().uv(0, 36).cuboid(-1.5F, 0.5F, -3.0F, 6.0F, 6.0F, 6.0F, new Dilation(0.05F))
				.uv(58, 128).cuboid(-0.5F, 4.0F, -3.4F, 4.0F, 3.0F, 1.0F, Dilation.NONE), ModelTransform.pivot(1.9F, 12.0F, 0.0F));

		ModelPartData left_shin = left_leg.addChild("left_shin", ModelPartBuilder.create().uv(0, 81).cuboid(-2.5F, -0.6F, -2.2F, 5.0F, 4.0F, 5.0F, Dilation.NONE), ModelTransform.pivot(1.5F, 6.2F, -0.2F));

		left_shin.addChild("left_foot", ModelPartBuilder.create().uv(80, 115).cuboid(-2.5F, -0.8F, -2.4F, 5.0F, 1.0F, 5.0F, new Dilation(0.3F))
				.uv(63, 91).cuboid(-2.4F, -1.0F, -2.4F, 5.0F, 3.0F, 5.0F, new Dilation(0.05F))
				.uv(47, 122).cuboid(-2.4F, 0.0F, -5.0F, 5.0F, 2.0F, 3.0F, Dilation.NONE)
				.uv(48, 81).cuboid(-2.4F, 1.2F, -5.1F, 5.0F, 1.0F, 8.0F, new Dilation(0.12F)), ModelTransform.pivot(0.0F, 3.6F, 0.2F));

		return TexturedModelData.of(modelData, 128, 256);
	}
}
