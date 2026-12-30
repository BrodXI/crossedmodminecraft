package com.branrod.crossednomad.registry;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.structure.block.CotBlock;
import com.branrod.crossednomad.structure.block.LogBenchBlock;
import com.branrod.crossednomad.structure.block.RaiderBannerBlock;
import com.branrod.crossednomad.structure.block.RaiderLogBlock;
import com.branrod.crossednomad.structure.block.ShapedBlock;
import com.branrod.crossednomad.structure.block.SupplyCrateBlock;
import com.branrod.crossednomad.structure.block.SupportedBlock;
import com.branrod.crossednomad.structure.block.TallyBoardBlock;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockSetType;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.item.BedItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.TallBlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;

/** What raider structures are built from: ordinary blocks that anybody can take down, carry off and build with. */
public final class StructureBlocks {
	private static final List<Item> ITEMS = new ArrayList<>();

	public static final Block RAIDER_LOG = log(add("raider_log", new RaiderLogBlock(wood(MapColor.BROWN, 2.0F))));
	public static final Block CHARRED_LOG = log(add("charred_log", new PillarBlock(wood(MapColor.BLACK, 1.6F))));
	public static final Block PALISADE_POINT = log(add("palisade_point", new ShapedBlock(VoxelShapes.union(
			Block.createCuboidShape(0.0D, 0.0D, 0.0D, 16.0D, 4.0D, 16.0D), Block.createCuboidShape(2.0D, 4.0D, 2.0D, 14.0D, 8.0D, 14.0D),
			Block.createCuboidShape(4.0D, 8.0D, 4.0D, 12.0D, 12.0D, 12.0D), Block.createCuboidShape(6.0D, 12.0D, 6.0D, 10.0D, 16.0D, 10.0D)),
			wood(MapColor.OAK_TAN, 2.0F).nonOpaque())));

	public static final Block WEATHERED_BOARDS = boards("weathered", MapColor.SPRUCE_BROWN);
	public static final Block GREY_BOARDS = boards("grey", MapColor.STONE_GRAY);
	public static final Block RED_BOARDS = boards("red", MapColor.TERRACOTTA_RED);
	public static final Block BLUE_BOARDS = boards("blue", MapColor.TERRACOTTA_CYAN);

	public static final Block RAIDER_FENCE = plank(add("raider_fence", new FenceBlock(wood(MapColor.SPRUCE_BROWN, 2.0F))));
	public static final Block RAIDER_DOOR = add("raider_door", new DoorBlock(BlockSetType.OAK, wood(MapColor.BROWN, 3.0F).nonOpaque().pistonBehavior(PistonBehavior.DESTROY)),
			block -> new TallBlockItem(block, new Item.Settings()));
	public static final Block LOG_BENCH = log(add("log_bench", new LogBenchBlock(wood(MapColor.BROWN, 1.5F).nonOpaque())));
	public static final Block BURLAP_COT = cot("burlap_cot", DyeColor.BROWN);
	public static final Block CANVAS_COT = cot("canvas_cot", DyeColor.GRAY);
	public static final Block RAIDER_BANNER = add("raider_banner", new RaiderBannerBlock(AbstractBlock.Settings.create().mapColor(MapColor.RED).strength(0.6F)
			.sounds(BlockSoundGroup.WOOL).noCollision().nonOpaque().burnable().pistonBehavior(PistonBehavior.DESTROY)));
	public static final Block TALLY_BOARD = add("tally_board", new TallyBoardBlock(wood(MapColor.SPRUCE_BROWN, 1.5F).nonOpaque().pistonBehavior(PistonBehavior.DESTROY)));
	public static final Block SUPPLY_CRATE = add("supply_crate", new SupplyCrateBlock(wood(MapColor.SPRUCE_BROWN, 2.0F)));
	public static final Block COOKING_POT = add("cooking_pot", new SupportedBlock(Direction.UP, true, VoxelShapes.union(
			Block.createCuboidShape(3.0D, 1.0D, 3.0D, 13.0D, 9.0D, 13.0D), Block.createCuboidShape(7.0D, 9.0D, 7.0D, 9.0D, 16.0D, 9.0D)),
			AbstractBlock.Settings.create().mapColor(MapColor.IRON_GRAY).strength(1.5F, 6.0F).sounds(BlockSoundGroup.LANTERN).nonOpaque().pistonBehavior(PistonBehavior.DESTROY)));
	public static final Block DISCARDED_BOOTS = add("discarded_boots", new SupportedBlock(Direction.DOWN, false, Block.createCuboidShape(1.0D, 0.0D, 1.0D, 15.0D, 6.0D, 15.0D),
			AbstractBlock.Settings.create().mapColor(MapColor.BROWN).strength(0.2F).sounds(BlockSoundGroup.WOOL).noCollision().nonOpaque().pistonBehavior(PistonBehavior.DESTROY)));

	private StructureBlocks() {
	}

	/** Loads the class, which registers the blocks, and lets the creative inventory know. */
	public static void register() {
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.BUILDING_BLOCKS).register(entries -> ITEMS.forEach(entries::add));
	}

	private static Block add(String name, Block block) { return add(name, block, it -> new BlockItem(it, new Item.Settings())); }

	private static Block add(String name, Block block, Function<Block, Item> item) {
		Identifier id = Identifier.of(CrossedNomad.MOD_ID, name);
		Registry.register(Registries.BLOCK, id, block);
		ITEMS.add(Registry.register(Registries.ITEM, id, item.apply(block)));
		return block;
	}

	private static Block boards(String colour, MapColor map) {
		Block full = plank(add(colour + "_boards", new Block(wood(map, 2.0F))));
		plank(add(colour + "_board_slab", new SlabBlock(wood(map, 2.0F))));
		plank(add(colour + "_board_stairs", new StairsBlock(full.getDefaultState(), wood(map, 2.0F))));
		return full;
	}

	private static Block cot(String name, DyeColor colour) {
		return add(name, new CotBlock(colour, AbstractBlock.Settings.create().mapColor(MapColor.OAK_TAN).strength(0.4F).sounds(BlockSoundGroup.WOOD)
				.nonOpaque().burnable().pistonBehavior(PistonBehavior.DESTROY)), block -> new BedItem(block, new Item.Settings().maxCount(1)));
	}

	private static AbstractBlock.Settings wood(MapColor colour, float strength) {
		return AbstractBlock.Settings.create().mapColor(colour).strength(strength, 3.0F).sounds(BlockSoundGroup.WOOD).burnable();
	}

	private static Block log(Block block) {
		FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
		return block;
	}

	private static Block plank(Block block) {
		FlammableBlockRegistry.getDefaultInstance().add(block, 5, 20);
		return block;
	}
}
