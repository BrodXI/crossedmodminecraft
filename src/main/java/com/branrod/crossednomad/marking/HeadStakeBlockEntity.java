package com.branrod.crossednomad.marking;

import com.branrod.crossednomad.registry.ModBlocks;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.ComponentMap;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Remembers whose head is on the stake. No owner means the default player head. */
public final class HeadStakeBlockEntity extends BlockEntity {
	private ProfileComponent owner;

	public HeadStakeBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.HEAD_STAKE_ENTITY, pos, state);
	}

	public ProfileComponent getOwner() {
		return this.owner;
	}

	public void setOwner(ProfileComponent owner) {
		this.owner = owner;
		this.markDirty();
		if (this.world instanceof ServerWorld serverWorld) {
			serverWorld.getChunkManager().markForUpdate(this.pos);
		}
	}

	@Override
	protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		super.writeNbt(nbt, registries);
		if (this.owner != null) {
			nbt.put("profile", ProfileComponent.CODEC.encodeStart(NbtOps.INSTANCE, this.owner).getOrThrow());
		}
	}

	@Override
	protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		super.readNbt(nbt, registries);
		this.owner = nbt.contains("profile")
				? ProfileComponent.CODEC.parse(NbtOps.INSTANCE, nbt.get("profile")).result().orElse(null) : null;
	}

	/** Lets the loot table copy the owner onto the dropped head. */
	@Override
	protected void addComponents(ComponentMap.Builder builder) {
		super.addComponents(builder);
		builder.add(DataComponentTypes.PROFILE, this.owner);
	}

	@Override
	public BlockEntityUpdateS2CPacket toUpdatePacket() {
		return BlockEntityUpdateS2CPacket.create(this);
	}

	@Override
	public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registries) {
		return this.createNbt(registries);
	}
}
