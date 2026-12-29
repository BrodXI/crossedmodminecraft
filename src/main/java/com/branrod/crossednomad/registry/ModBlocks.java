package com.branrod.crossednomad.registry;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampCrateBlockEntity;
import com.branrod.crossednomad.camp.CampPieceBlock;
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

	public static final CampPieceBlock.Part CAMP_PART = Registry.register(Registries.BLOCK, id("camp_part"), new CampPieceBlock.Part(camp()));
	public static final CampPieceBlock.Crate CAMP_CRATE = Registry.register(Registries.BLOCK, id("camp_crate"), new CampPieceBlock.Crate(camp()));
	public static final CampPieceBlock.Ladder CAMP_LADDER = Registry.register(Registries.BLOCK, id("camp_ladder"), new CampPieceBlock.Ladder(camp()));
	public static final CampPieceBlock.Fire CAMP_FIRE = Registry.register(Registries.BLOCK, id("camp_fire"), new CampPieceBlock.Fire(
			camp().luminance(state -> state.get(CampPieceBlock.Fire.LIT) ? 14 : 0)));
	public static final BlockEntityType<CampCrateBlockEntity> CAMP_CRATE_ENTITY = Registry.register(
			Registries.BLOCK_ENTITY_TYPE, id("camp_crate"),
			BlockEntityType.Builder.create(CampCrateBlockEntity::new, CAMP_CRATE, StructureBlocks.SUPPLY_CRATE).build(null));

	/** Set by raiders. Has no item and drops nothing. */
	public static final Block RAID_FIRE = Registry.register(Registries.BLOCK, id("raid_fire"), new com.branrod.crossednomad.raid.RaidFireBlock(
			AbstractBlock.Settings.create().mapColor(MapColor.BRIGHT_RED).replaceable().noCollision().breakInstantly().luminance(state -> 15)
					.sounds(BlockSoundGroup.WOOL).pistonBehavior(PistonBehavior.DESTROY).dropsNothing()));

	private ModBlocks() {
	}

	/** Loads the class, which registers the blocks. */
	public static void register() { StructureBlocks.register(); }

	private static AbstractBlock.Settings camp() {
		return AbstractBlock.Settings.create().mapColor(MapColor.BROWN).strength(1.8F, 3.0F).sounds(BlockSoundGroup.WOOD).nonOpaque()
				.pistonBehavior(PistonBehavior.BLOCK).dropsNothing().allowsSpawning((state, world, pos, type) -> false)
				.solidBlock((state, world, pos) -> false).suffocates((state, world, pos) -> false).blockVision((state, world, pos) -> false);
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
