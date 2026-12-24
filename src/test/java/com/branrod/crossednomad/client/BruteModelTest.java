package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.client.model.ModelPart;
import org.junit.jupiter.api.Test;

class BruteModelTest {
	/** Vanilla rewrites some of these pivots every frame, so different ones would make limbs jump. */
	@Test
	void keepsVanillaBipedJoints() {
		ModelPart root = BruteModel.createTexturedModelData().createModel();
		new BruteModel(root);
		assertPivot(root.getChild("head"), 0.0F, 0.0F);
		assertPivot(root.getChild("body"), 0.0F, 0.0F);
		assertPivot(root.getChild("right_arm"), -5.0F, 2.0F);
		assertPivot(root.getChild("left_arm"), 5.0F, 2.0F);
		assertPivot(root.getChild("right_leg"), -1.9F, 12.0F);
		assertPivot(root.getChild("left_leg"), 1.9F, 12.0F);
	}

	private static void assertPivot(ModelPart part, float x, float y) {
		assertEquals(x, part.pivotX, 0.001F);
		assertEquals(y, part.pivotY, 0.001F);
		assertEquals(0.0F, part.pivotZ, 0.001F);
	}
}
