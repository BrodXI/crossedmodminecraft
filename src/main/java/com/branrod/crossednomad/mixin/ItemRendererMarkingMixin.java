package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.client.MarkingRenderer;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.BlockMarks;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererMarkingMixin {
	/** The last pop closes the item's own transform, so the marks are drawn in block space. */
	@Inject(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;ZLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IILnet/minecraft/client/render/model/BakedModel;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;pop()V"))
	private void crossedNomad$drawMarks(ItemStack stack, ModelTransformationMode mode, boolean leftHanded,
			MatrixStack matrices, VertexConsumerProvider consumers, int light, int overlay, BakedModel model,
			CallbackInfo ci) {
		BlockMarks marks = stack.get(BaseMarkings.ITEM_MARKS);
		if (marks != null) {
			MarkingRenderer.renderItem(marks, matrices, consumers, light, overlay);
		}
	}
}
