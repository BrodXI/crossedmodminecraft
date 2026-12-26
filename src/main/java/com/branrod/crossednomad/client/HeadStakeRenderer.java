package com.branrod.crossednomad.client;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.HeadStakeBlockEntity;

import net.minecraft.block.BlockState;
import net.minecraft.block.SkullBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.block.entity.SkullBlockEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/** Draws the owner's real head where the approved stake models had a placeholder face. */
public final class HeadStakeRenderer implements BlockEntityRenderer<HeadStakeBlockEntity> {
	public static final EntityModelLayer LAYER = new EntityModelLayer(
			Identifier.of(CrossedNomad.MOD_ID, "head_stake"), "main");
	private static final Identifier FRESH_WOUNDS = MarkingRenderer.texture("entity/head_stake/wound_fresh");
	private static final Identifier OLD_WOUNDS = MarkingRenderer.texture("entity/head_stake/wound_old");
	private final ModelPart head;
	private final ModelPart wounds;

	public HeadStakeRenderer(BlockEntityRendererFactory.Context context) {
		ModelPart root = context.getLayerModelPart(LAYER);
		this.head = root.getChild("head");
		this.wounds = root.getChild("wounds");
	}

	/** The wound layer sits just outside the skin's hat layer, so hair cannot cover it. */
	public static TexturedModelData model() {
		ModelData data = new ModelData();
		data.getRoot().addChild("head", ModelPartBuilder.create()
				.uv(0, 0).cuboid(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
				.uv(32, 0).cuboid(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new Dilation(0.25F)), ModelTransform.NONE);
		data.getRoot().addChild("wounds", ModelPartBuilder.create()
				.uv(0, 0).cuboid(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new Dilation(0.3F)), ModelTransform.NONE);
		return TexturedModelData.of(data, 64, 64);
	}

	@Override
	public void render(HeadStakeBlockEntity stake, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers,
			int light, int overlay) {
		BlockState state = stake.getCachedState();
		if (!state.contains(HeadStakeBlock.HALF) || state.get(HeadStakeBlock.HALF) != DoubleBlockHalf.LOWER) {
			return;
		}
		boolean fresh = state.get(HeadStakeBlock.STYLE) == HeadStakeBlock.Style.FRESH;
		matrices.push();
		matrices.translate(0.5F, 0.0F, 0.5F);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-state.get(HeadStakeBlock.FACING).asRotation()));
		matrices.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
		// Pivot, tilt and position of the "head" element in the approved stake_survivor and stake_old models.
		if (fresh) {
			matrices.translate(0.5F, 19.0F, -0.5F);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-22.5F));
			matrices.translate(0.0F, -1.0F, 0.0F);
		} else {
			matrices.translate(0.0F, 14.0F, 0.0F);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-22.5F));
		}
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F));
		// Model parts measure in sixteenths already, so undo the scale and flip them upright.
		matrices.scale(-16.0F, -16.0F, 16.0F);
		this.head.render(matrices, consumers.getBuffer(
				SkullBlockEntityRenderer.getRenderLayer(SkullBlock.Type.PLAYER, stake.getOwner())), light, overlay);
		this.wounds.render(matrices, consumers.getBuffer(
				RenderLayer.getEntityCutoutNoCull(fresh ? FRESH_WOUNDS : OLD_WOUNDS)), light, overlay);
		matrices.pop();
	}
}
