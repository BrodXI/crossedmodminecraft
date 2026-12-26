package com.branrod.crossednomad.client;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ShieldItem;
import net.minecraft.util.Arm;

/** What somebody at work is seen with. Only the picture: what they own stays where it is, and they fight with it at once. */
final class CampTools {
	private static final ItemStack SHOVEL = new ItemStack(Items.IRON_SHOVEL);
	private static final ItemStack HAMMER = new ItemStack(Items.STONE_AXE);

	private CampTools() {
	}

	static ItemStack shown(LivingEntity entity, ItemStack stack, Arm arm) {
		if (!(entity instanceof Crossed crossed)) { return stack; }
		CampActivity activity = crossed.getCampActivity();
		boolean main = arm == entity.getMainArm();
		if (activity == CampActivity.DIG) { return main ? SHOVEL : ItemStack.EMPTY; }
		if (activity == CampActivity.BUILD) { return main ? HAMMER : stack.getItem() instanceof ShieldItem ? ItemStack.EMPTY : stack; }
		return stack;
	}
}
