package com.branrod.crossednomad.camp;

import com.branrod.crossednomad.registry.ModBlocks;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

/** What the camp has dragged together. Scavengers put their finds in here. */
public final class CampCrateBlockEntity extends LootableContainerBlockEntity {
	private DefaultedList<ItemStack> items = DefaultedList.ofSize(size(), ItemStack.EMPTY);

	public CampCrateBlockEntity(BlockPos pos, BlockState state) { super(ModBlocks.CAMP_CRATE_ENTITY, pos, state); }

	@Override
	public int size() { return 18; }

	/** Puts something in the first free place. Returns false when the crate is full. */
	public boolean store(ItemStack stack) {
		for (int slot = 0; slot < size(); slot++) {
			if (getStack(slot).isEmpty()) {
				setStack(slot, stack);
				return true;
			}
		}
		return false;
	}

	@Override
	protected Text getContainerName() { return Text.translatable("block.crossed_nomad.camp_crate"); }

	@Override
	protected DefaultedList<ItemStack> getHeldStacks() { return this.items; }

	@Override
	protected void setHeldStacks(DefaultedList<ItemStack> inventory) { this.items = inventory; }

	@Override
	protected ScreenHandler createScreenHandler(int syncId, PlayerInventory playerInventory) {
		return new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X2, syncId, playerInventory, this, 2);
	}

	@Override
	protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		super.writeNbt(nbt, registries);
		if (!this.writeLootTable(nbt)) { Inventories.writeNbt(nbt, this.items, registries); }
	}

	@Override
	protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		super.readNbt(nbt, registries);
		this.items = DefaultedList.ofSize(size(), ItemStack.EMPTY);
		if (!this.readLootTable(nbt)) { Inventories.readNbt(nbt, this.items, registries); }
	}
}
