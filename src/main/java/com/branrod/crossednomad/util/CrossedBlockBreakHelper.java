package com.branrod.crossednomad.util;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class CrossedBlockBreakHelper {
	public static final TagKey<Block> WEAK_BREAKABLE = TagKey.of(RegistryKeys.BLOCK, id("crossed_breakable_weak"));
	public static final TagKey<Block> MEDIUM_BREAKABLE = TagKey.of(RegistryKeys.BLOCK, id("crossed_breakable_medium"));
	public static final TagKey<Block> UNBREAKABLE_BY_CROSSED = TagKey.of(RegistryKeys.BLOCK, id("unbreakable_by_crossed"));
	/** Dirt, sand, glass, and other blocks a bare hand removes quickly. */
	private static final float WEAK_MAX_HARDNESS = 1.0F;
	/** Stone-tier building blocks: stone and stone bricks 1.5, cobblestone 2.0, deepslate 3.0. */
	private static final float MEDIUM_MAX_HARDNESS = 3.0F;
	/** Obsidian's hardness. Nothing this hard or harder is breakable by any Crossed. */
	private static final float UNBREAKABLE_MIN_HARDNESS = 50.0F;

	private CrossedBlockBreakHelper() {
	}

	public static BreakTier getBreakTier(World world, BlockPos pos, BreakTier maxTier) {
		return getBreakTier(world, pos, maxTier, null);
	}

	public static BreakTier getBreakTier(World world, BlockPos pos, BreakTier maxTier, Entity actor) {
		if (!PressureSettings.isBlockBreakingEnabled()) {
			return BreakTier.NONE;
		}

		if (!CrossedWorldModificationPolicy.canModifyAt(world, pos, actor)) {
			return BreakTier.NONE;
		}

		BlockState state = world.getBlockState(pos);

		if (!isAllowedToBreak(world, pos, state, actor)) {
			return BreakTier.NONE;
		}

		return allows(classify(world, pos, state), maxTier);
	}

	/**
	 * Classifies a block's effort tier independently of who is breaking it.
	 *
	 * <p>The two datapack tags stay authoritative so a pack can retune a specific
	 * block, but an untagged block is ranked by its own hardness rather than by an
	 * enumerated block list. Anything softer than obsidian therefore has a tier:
	 * a structure built from an unlisted block cannot silently become an
	 * impenetrable shell.</p>
	 */
	public static BreakTier classify(World world, BlockPos pos, BlockState state) {
		if (state == null || isProtectedFromCrossed(world, pos, state)) {
			return BreakTier.NONE;
		}

		if (state.isIn(WEAK_BREAKABLE) || isFallbackWeak(state)) {
			return BreakTier.WEAK;
		}

		if (state.isIn(MEDIUM_BREAKABLE) || isFallbackMedium(state)) {
			return BreakTier.MEDIUM;
		}

		float hardness = state.getHardness(world, pos);

		if (hardness < 0.0F) {
			return BreakTier.NONE;
		}

		if (hardness <= WEAK_MAX_HARDNESS) {
			return BreakTier.WEAK;
		}

		if (hardness <= MEDIUM_MAX_HARDNESS) {
			return BreakTier.MEDIUM;
		}

		return hardness < UNBREAKABLE_MIN_HARDNESS ? BreakTier.STRONG : BreakTier.NONE;
	}

	/** Returns {@code tier} when an actor capped at {@code maxTier} may break it. */
	public static BreakTier allows(BreakTier tier, BreakTier maxTier) {
		return tier != BreakTier.NONE
				&& maxTier != null
				&& tier.ordinal() <= maxTier.ordinal()
				? tier
				: BreakTier.NONE;
	}

	/**
	 * True when this block is a door, fence gate, or trapdoor that currently stands open,
	 * i.e. an entrance that is already passable and must not be broken.
	 *
	 * <p>The {@code contains} guard matters: a modded block may extend one of these classes
	 * without carrying the OPEN property, and {@code state.get} on an absent property throws.
	 */
	public static boolean isOpenEntrance(BlockState state) {
		return (state.getBlock() instanceof DoorBlock
				|| state.getBlock() instanceof FenceGateBlock
				|| state.getBlock() instanceof TrapdoorBlock)
				&& state.contains(Properties.OPEN)
				&& state.get(Properties.OPEN);
	}

	public static boolean isGlassLike(BlockState state) {
		return Registries.BLOCK.getId(state.getBlock()).getPath().contains("glass");
	}

	public static boolean isFenceLike(BlockState state) {
		return state.isIn(BlockTags.WOODEN_FENCES) || state.isIn(BlockTags.FENCE_GATES);
	}

	public static boolean isDoorLike(BlockState state) {
		return state.isIn(BlockTags.WOODEN_DOORS) || state.isIn(BlockTags.WOODEN_TRAPDOORS);
	}

	public static boolean isDoorOrTrapdoorLike(BlockState state) {
		return isDoorLike(state) || isCopperOpenable(state) || isIronOpenable(state);
	}

	public static boolean canCrossedOpen(BlockState state, CrossedArchetype archetype, boolean isHuntLeader) {
		if (state == null || !PressureSettings.isBlockBreakingEnabled()) {
			return false;
		}

		if (isWoodenOpenable(state)) {
			return PressureSettings.canOpenWoodDoors()
					&& (isHuntLeader
					|| archetype == CrossedArchetype.PACK
					|| archetype == CrossedArchetype.HUNTER
					|| archetype == CrossedArchetype.NAMED_CREW);
		}

		if (isCopperOpenable(state)) {
			return PressureSettings.canOpenCopperDoors()
					&& (isHuntLeader
					|| archetype == CrossedArchetype.HUNTER
					|| archetype == CrossedArchetype.NAMED_CREW);
		}

		if (isIronOpenable(state)) {
			return PressureSettings.canOpenIronDoors()
					&& (isHuntLeader
					|| archetype == CrossedArchetype.HUNTER
					|| archetype == CrossedArchetype.NAMED_CREW);
		}

		return false;
	}

	public static boolean isWoodenOpenable(BlockState state) {
		return state.isIn(BlockTags.WOODEN_DOORS)
				|| state.isIn(BlockTags.WOODEN_TRAPDOORS)
				|| state.isIn(BlockTags.FENCE_GATES);
	}

	public static boolean isCopperOpenable(BlockState state) {
		return state.isOf(Blocks.COPPER_DOOR)
				|| state.isOf(Blocks.EXPOSED_COPPER_DOOR)
				|| state.isOf(Blocks.WEATHERED_COPPER_DOOR)
				|| state.isOf(Blocks.OXIDIZED_COPPER_DOOR)
				|| state.isOf(Blocks.WAXED_COPPER_DOOR)
				|| state.isOf(Blocks.WAXED_EXPOSED_COPPER_DOOR)
				|| state.isOf(Blocks.WAXED_WEATHERED_COPPER_DOOR)
				|| state.isOf(Blocks.WAXED_OXIDIZED_COPPER_DOOR)
				|| state.isOf(Blocks.COPPER_TRAPDOOR)
				|| state.isOf(Blocks.EXPOSED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.WEATHERED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.OXIDIZED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.WAXED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.WAXED_EXPOSED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.WAXED_WEATHERED_COPPER_TRAPDOOR)
				|| state.isOf(Blocks.WAXED_OXIDIZED_COPPER_TRAPDOOR);
	}

	public static boolean isIronOpenable(BlockState state) {
		return state.isOf(Blocks.IRON_DOOR) || state.isOf(Blocks.IRON_TRAPDOOR);
	}

	public static boolean isAllowedToBreak(World world, BlockPos pos, BlockState state) {
		return isAllowedToBreak(world, pos, state, null);
	}

	public static boolean isAllowedToBreak(World world, BlockPos pos, BlockState state, Entity actor) {
		return CrossedWorldModificationPolicy.canBreak(world, pos, state, actor);
	}

	public static boolean isProtectedFromCrossed(World world, BlockPos pos, BlockState state) {
		if (state.isAir() || state.isIn(UNBREAKABLE_BY_CROSSED) || state.getHardness(world, pos) < 0.0F) {
			return true;
		}

		return state.isOf(Blocks.BEDROCK)
				|| state.isOf(Blocks.OBSIDIAN)
				|| state.isOf(Blocks.CRYING_OBSIDIAN)
				|| state.isOf(Blocks.COMMAND_BLOCK)
				|| state.isOf(Blocks.CHAIN_COMMAND_BLOCK)
				|| state.isOf(Blocks.REPEATING_COMMAND_BLOCK)
				|| state.isOf(Blocks.BARRIER)
				|| state.isOf(Blocks.END_PORTAL_FRAME)
				|| state.isOf(Blocks.END_PORTAL)
				|| state.isOf(Blocks.NETHER_PORTAL)
				|| state.isOf(Blocks.STRUCTURE_BLOCK)
				|| state.isOf(Blocks.STRUCTURE_VOID)
				|| state.isOf(Blocks.JIGSAW)
				|| state.isOf(Blocks.REINFORCED_DEEPSLATE);
	}

	private static boolean isFallbackWeak(BlockState state) {
		return state.isOf(Blocks.DIRT)
				|| state.isOf(Blocks.GRASS_BLOCK)
				|| state.isOf(Blocks.COARSE_DIRT)
				|| state.isOf(Blocks.PODZOL)
				|| state.isOf(Blocks.ROOTED_DIRT)
				|| state.isOf(Blocks.MUD)
				|| state.isOf(Blocks.SAND)
				|| state.isOf(Blocks.RED_SAND)
				|| state.isOf(Blocks.GRAVEL)
				|| state.isOf(Blocks.GLASS)
				|| state.isOf(Blocks.TINTED_GLASS)
				|| state.isOf(Blocks.GLASS_PANE)
				|| state.isIn(BlockTags.LEAVES)
				|| state.isIn(BlockTags.WOOL)
				|| state.isIn(BlockTags.WOOL_CARPETS)
				|| state.isIn(BlockTags.WOODEN_DOORS)
				|| state.isIn(BlockTags.WOODEN_TRAPDOORS)
				|| state.isIn(BlockTags.FENCE_GATES);
	}

	private static boolean isFallbackMedium(BlockState state) {
		return state.isOf(Blocks.COBBLESTONE)
				|| state.isOf(Blocks.MOSSY_COBBLESTONE)
				|| state.isOf(Blocks.BRICKS)
				|| state.isIn(BlockTags.PLANKS)
				|| state.isIn(BlockTags.WOODEN_FENCES)
				|| state.isIn(BlockTags.LOGS)
				|| state.isIn(BlockTags.TERRACOTTA);
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}

	/** Ordered effort tiers. Ordinal order is the capability ladder. */
	public enum BreakTier {
		NONE,
		WEAK,
		MEDIUM,
		STRONG
	}
}
