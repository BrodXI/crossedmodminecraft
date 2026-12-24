package com.branrod.crossednomad.registry;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.HeadStakeBlockEntity;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

public final class ModBlocks {
	public static final Block HEAD_STAKE = Registry.register(Registries.BLOCK, id("head_stake"),
			new HeadStakeBlock(AbstractBlock.Settings.create().mapColor(MapColor.OAK_TAN).strength(1.0F)
					.sounds(BlockSoundGroup.WOOD).nonOpaque().solid().pistonBehavior(PistonBehavior.DESTROY)));
	public static final BlockEntityType<HeadStakeBlockEntity> HEAD_STAKE_ENTITY = Registry.register(
			Registries.BLOCK_ENTITY_TYPE, id("head_stake"),
			BlockEntityType.Builder.create(HeadStakeBlockEntity::new, HEAD_STAKE).build(null));

	private ModBlocks() {
	}

	/** Loads the class, which registers the blocks. */
	public static void register() {
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
