package com.branrod.crossednomad.util;

import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/**
 * Server-authoritative safety policy for every Crossed world modification.
 *
 * <p>The policy deliberately performs the cheap position checks before reading
 * block state. Callers can therefore use the position-only overloads while
 * scanning without accidentally loading a chunk.</p>
 */
public final class CrossedWorldModificationPolicy {
	private CrossedWorldModificationPolicy() {
	}

	public static boolean canBreak(World world, BlockPos pos, Entity actor) {
		if (!canModifyAt(world, pos, actor)) {
			return false;
		}

		return canBreak(world, pos, world.getBlockState(pos), actor);
	}

	public static boolean canBreak(World world, BlockPos pos, BlockState state, Entity actor) {
		return canModifyAt(world, pos, actor)
				&& state != null
				&& !state.isAir()
				&& state.getFluidState().isEmpty()
				&& !state.hasBlockEntity()
				&& hasLoadedFluidSafeNeighborhood(world, pos)
				&& hasNoSensitiveAttachmentNeighbor(world, pos)
				&& !CrossedBlockBreakHelper.isProtectedFromCrossed(world, pos, state);
	}

	/**
	 * Neighbor updates from a successful break can pop a wall sign, ladder, rail,
	 * torch, or another support-dependent block without that neighbor ever passing
	 * through {@link #canBreak}. Probe survival with the candidate replaced by air,
	 * without changing the world or loading chunks. Protect adjacent block entities outright and
	 * conservatively protect non-full-cube states covered by the Crossed protection
	 * rules. Full protected cubes are safe boundaries and do not prevent a useful
	 * opening beside bedrock or another protected wall.
	 */
	private static boolean hasNoSensitiveAttachmentNeighbor(World world, BlockPos pos) {
		RemovedSupportView withoutSupport = new RemovedSupportView(world, pos);
		for (Direction direction : Direction.values()) {
			BlockPos neighborPos = pos.offset(direction);
			BlockState neighbor = world.getBlockState(neighborPos);
			if (!neighbor.isAir() && (!neighbor.canPlaceAt(withoutSupport, neighborPos) || withoutSupport.hadUnloadedRead())) {
				return false;
			}
			if (isSensitiveAttachmentNeighbor(
					neighbor.hasBlockEntity(),
					neighbor.isAir(),
					neighbor.isFullCube(world, neighborPos),
					CrossedBlockBreakHelper.isProtectedFromCrossed(
							world,
							neighborPos,
							neighbor))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Checks only whether a projected block-state change would leave an adjacent
	 * block unable to survive. OPEN uses this narrower rule because it does not
	 * inherit BREAK's conservative protected-neighbor policy.
	 */
	private static boolean hasNoProjectedNeighborSurvivalLoss(
			World world,
			BlockPos pos,
			BlockState projectedState) {
		RemovedSupportView projectedWorld = new RemovedSupportView(world, pos, projectedState);
		for (Direction direction : Direction.values()) {
			BlockPos neighborPos = pos.offset(direction);
			BlockState neighbor = world.getBlockState(neighborPos);
			if (!neighbor.isAir()
					&& (!neighbor.canPlaceAt(projectedWorld, neighborPos) || projectedWorld.hadUnloadedRead())) {
				return false;
			}
		}
		return true;
	}

	static boolean isSensitiveAttachmentNeighbor(
			boolean hasBlockEntity,
			boolean air,
			boolean fullCube,
			boolean protectedFromCrossed) {
		return hasBlockEntity
				|| !air && !fullCube && protectedFromCrossed;
	}

	public static boolean canPlace(World world, BlockPos pos, BlockState placementState, Entity actor) {
		if (!canPlaceStateAt(world, pos, placementState, actor)) {
			return false;
		}

		ShapeContext shapeContext = actor == null ? ShapeContext.absent() : ShapeContext.of(actor);
		return world.canPlace(placementState, pos, shapeContext);
	}

	/**
	 * Planning-only placement check for a cell currently occupied by the actor.
	 * The actor must move clear before commit, where {@link #canPlace} is required
	 * again. Other-entity occupancy is deliberately left to the bounded terrain
	 * view so only the planning actor's temporary overlap is ignored.
	 */
	public static boolean canPlaceAfterActorMoves(World world, BlockPos pos, BlockState placementState, Entity actor) {
		return canPlaceStateAt(world, pos, placementState, actor);
	}

	/**
	 * The vanilla placement collision predicate, excluding only the actor that
	 * will jump clear. Unlike walking occupancy, this includes soft living
	 * bodies whose intersectionChecked flag prevents block placement.
	 */
	public static boolean isPlacementSpaceClearAfterActorMoves(
			World world, BlockPos pos, BlockState placementState, Entity actor) {
		ShapeContext context = actor == null ? ShapeContext.absent() : ShapeContext.of(actor);
		var shape = placementState.getCollisionShape(world, pos, context);
		return shape.isEmpty() || world.doesNotIntersectEntities(actor,
				shape.offset(pos.getX(), pos.getY(), pos.getZ()));
	}

	private static boolean canPlaceStateAt(World world, BlockPos pos, BlockState placementState, Entity actor) {
		if (!canModifyAt(world, pos, actor) || placementState == null || placementState.isAir()) {
			return false;
		}

		BlockState existingState = world.getBlockState(pos);
		if (!canReplaceExistingState(existingState.isAir(), existingState.isReplaceable(),
				existingState.isIn(BlockTags.SMALL_FLOWERS), existingState.getFluidState().isEmpty(),
				!existingState.hasBlockEntity(), true)) {
			return false;
		}
		boolean existingMutationSafe = existingState.isAir()
				|| canBreak(world, pos, existingState, actor);

		if (!canReplaceExistingState(
				existingState.isAir(),
				existingState.isReplaceable(),
				existingState.isIn(BlockTags.SMALL_FLOWERS),
				existingState.getFluidState().isEmpty(),
				!existingState.hasBlockEntity(),
				existingMutationSafe)
				|| !placementState.getFluidState().isEmpty()
				|| placementState.hasBlockEntity()
				|| placementState.isIn(CrossedBlockBreakHelper.UNBREAKABLE_BY_CROSSED)
				|| placementState.getHardness(world, pos) < 0.0F
				|| !placementState.canPlaceAt(world, pos)) {
			return false;
		}

		return true;
	}

	static boolean canReplaceExistingState(
			boolean air,
			boolean replaceable,
			boolean policyApprovedGroundCover,
			boolean fluidFree,
			boolean blockEntityFree,
			boolean mutationSafe) {
		return fluidFree
				&& blockEntityFree
				&& (air || (replaceable || policyApprovedGroundCover) && mutationSafe);
	}

	public static boolean canOpen(World world, BlockPos pos, Entity actor) {
		if (!canModifyAt(world, pos, actor)) {
			return false;
		}

		return canOpen(world, pos, world.getBlockState(pos), actor);
	}

	public static boolean canOpen(World world, BlockPos pos, BlockState state, Entity actor) {
		return canModifyAt(world, pos, actor)
				&& state != null
				&& !state.isAir()
				&& state.getFluidState().isEmpty()
				&& !state.hasBlockEntity()
				&& hasLoadedFluidSafeNeighborhood(world, pos)
				&& !CrossedBlockBreakHelper.isProtectedFromCrossed(world, pos, state)
				&& state.contains(Properties.OPEN)
				&& !state.get(Properties.OPEN)
				&& (!(state.getBlock() instanceof TrapdoorBlock)
						|| hasNoProjectedNeighborSurvivalLoss(world, pos, state.with(Properties.OPEN, true)));
	}

	/**
	 * Shared live-world gate for both planning and commit-time mutation checks.
	 * Persistent or command-created hostile entities must remain non-destructive
	 * in Peaceful even before vanilla despawn processing removes them.
	 */
	public static boolean isMobWorldModificationAllowed(World world) {
		if (world == null) {
			return false;
		}

		return isMobWorldModificationContextAllowed(
				world.isClient(),
				world instanceof ServerWorld,
				world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING),
				world.getDifficulty() == Difficulty.PEACEFUL);
	}

	static boolean isMobWorldModificationContextAllowed(
			boolean clientWorld,
			boolean serverWorld,
			boolean mobGriefing,
			boolean peaceful) {
		return !clientWorld && serverWorld && mobGriefing && !peaceful;
	}

	/**
	 * Returns whether removing or opening {@code pos} cannot immediately expose a
	 * fluid from one of its six neighboring cells. Every neighbor must be inside
	 * the same authoritative, loaded world view before its state is read. This is
	 * deliberately conservative at chunk, border, and build-limit boundaries: an
	 * unknown neighbor must never justify an irreversible terrain edit. A door
	 * mutation validates both loaded halves because opening or breaking either
	 * half can update the other atomically.
	 */
	public static boolean hasLoadedFluidSafeNeighborhood(World world, BlockPos pos) {
		if (world == null
				|| pos == null
				|| world.isClient()
				|| !(world instanceof ServerWorld serverWorld)) {
			return false;
		}
		if (!hasLoadedFluidSafeNeighborhoodAt(world, serverWorld, pos)) {
			return false;
		}

		BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof DoorBlock)
				|| !state.contains(Properties.DOUBLE_BLOCK_HALF)) {
			return true;
		}

		DoubleBlockHalf half = state.get(Properties.DOUBLE_BLOCK_HALF);
		BlockPos companionPos = half == DoubleBlockHalf.LOWER ? pos.up() : pos.down();
		if (!hasLoadedFluidSafeNeighborhoodAt(world, serverWorld, companionPos)) {
			return false;
		}

		BlockState companion = world.getBlockState(companionPos);
		return companion.getBlock() == state.getBlock()
				&& companion.contains(Properties.DOUBLE_BLOCK_HALF)
				&& companion.get(Properties.DOUBLE_BLOCK_HALF) != half;
	}

	private static boolean hasLoadedFluidSafeNeighborhoodAt(
			World world,
			ServerWorld serverWorld,
			BlockPos pos) {
		if (!isKnownLoadedCell(world, serverWorld, pos)
				|| !world.getBlockState(pos).getFluidState().isEmpty()) {
			return false;
		}

		for (Direction direction : Direction.values()) {
			BlockPos neighbor = pos.offset(direction);
			if (!isKnownLoadedCell(world, serverWorld, neighbor)
					|| !world.getBlockState(neighbor).getFluidState().isEmpty()) {
				return false;
			}
		}

		return true;
	}

	private static boolean isKnownLoadedCell(World world, ServerWorld serverWorld, BlockPos pos) {
		return world.isInBuildLimit(pos)
				&& world.getWorldBorder().contains(pos)
				&& serverWorld.isChunkLoaded(new ChunkPos(pos).toLong());
	}

	/**
	 * Checks only mutation context and position. It never reads block state and
	 * is safe to call while evaluating a bounded set of candidate positions.
	 */
	public static boolean canModifyAt(World world, BlockPos pos, Entity actor) {
		if (world == null
				|| pos == null
				|| !isMobWorldModificationAllowed(world)
				|| !(world instanceof ServerWorld serverWorld)
				|| !world.isInBuildLimit(pos)
				|| !world.getWorldBorder().contains(pos)
				|| !serverWorld.isChunkLoaded(new ChunkPos(pos).toLong())) {
			return false;
		}

		return actor == null || actor.getWorld() == world;
	}
}
