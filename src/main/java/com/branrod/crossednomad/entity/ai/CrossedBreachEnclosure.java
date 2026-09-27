package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;

import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

/**
 * Bounded, conservative evidence that an already selected BREAK crosses a confined ground-level
 * chamber wall. An open roof does not create a walkable exit by itself. This is only a proof of
 * body-sized ground connectivity, never a navigator or permission to modify terrain.
 */
final class CrossedBreachEnclosure {
	private static final int MAX_INTERIOR_CELLS = 1024;
	private static final int MAX_EXTERIOR_WITNESS_CELLS = 1024;
	private static final int MAX_HORIZONTAL_SPAN = 12;
	private static final int MAX_INTERIOR_DIAMETER = 12;
	private static final int MAX_EXTERIOR_WITNESS_SPAN = 96;
	private static final int INTERIOR_EXIT_RETRY_TICKS = 40;

	private final Set<BlockPos> interior;
	private final Map<BlockPos, BlockState> shell;
	private final Map<BlockPos, BlockState> interiorTerrain;
	private final BlockPos verifiedExterior;
	private Map<BlockPos, BlockState> failedInteriorExitTerrain;
	private BlockPos failedInteriorExitActorPos;
	private long lastFailedInteriorExitProbeAt = Long.MIN_VALUE;

	private CrossedBreachEnclosure(Set<BlockPos> interior, Map<BlockPos, BlockState> shell,
			Map<BlockPos, BlockState> interiorTerrain, BlockPos verifiedExterior) {
		this.interior = interior;
		this.shell = shell;
		this.interiorTerrain = interiorTerrain;
		this.verifiedExterior = verifiedExterior;
	}

	static CrossedBreachEnclosure prove(AbstractCrossedEntity mob, TerrainAction action, BlockPos target) {
		if (!(mob.getWorld() instanceof ServerWorld world) || action == null || action.type() != ActionType.BREAK
				|| target == null || !loaded(world, action.sourcePos()) || !loaded(world, action.blockPos())
					|| !loaded(world, action.standPos())) {
			return null;
		}
		BlockPos origin = action.sourcePos();
		if (!loadedBodyAndSupport(world, origin)
				|| !CrossedNavigationHelper.isValidGroundPos(world, origin)) { return null; }
		Set<BlockPos> interior = new HashSet<>();
		Map<BlockPos, BlockState> shell = new HashMap<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(origin);
		interior.add(origin.toImmutable());
		int minX = origin.getX();
		int maxX = minX;
		int minZ = origin.getZ();
		int maxZ = minZ;
		while (!queue.isEmpty()) {
			BlockPos cell = queue.removeFirst();
			if (interior.size() > MAX_INTERIOR_CELLS) { return null; }
			for (Direction direction : Direction.Type.HORIZONTAL) {
				BlockPos neighbor = cell.offset(direction);
				// Missing floor, unknown terrain and border cells cannot certify a wall.
				if (!loadedBodyAndSupport(world, neighbor)) { return null; }
				BlockPos head = neighbor.up();
				BlockState feetState = world.getBlockState(neighbor);
				BlockState headState = world.getBlockState(head);
				boolean feetClear = clear(world, neighbor, feetState);
				boolean headClear = clear(world, head, headState);
				if (feetClear && headClear) {
					// An open side with unsafe footing is not evidence of containment:
					// vanilla may still escape with a drop or through different terrain.
					if (!CrossedNavigationHelper.isValidGroundPos(world, neighbor)) { return null; }
					if (Math.abs(neighbor.getX() - origin.getX()) > MAX_HORIZONTAL_SPAN
							|| Math.abs(neighbor.getZ() - origin.getZ()) > MAX_HORIZONTAL_SPAN) {
						return null;
					}
					if (interior.add(neighbor.toImmutable())) {
						minX = Math.min(minX, neighbor.getX());
						maxX = Math.max(maxX, neighbor.getX());
						minZ = Math.min(minZ, neighbor.getZ());
						maxZ = Math.max(maxZ, neighbor.getZ());
						// A broad, otherwise open half-plane must not become a certified room
						// just because a GameTest template or nearby terrain bounds its floor.
						if (maxX - minX > MAX_INTERIOR_DIAMETER
								|| maxZ - minZ > MAX_INTERIOR_DIAMETER) { return null; }
						queue.addLast(neighbor);
					}
				} else {
					// Openable entrances cannot certify confinement: vanilla door navigation
					// remains authoritative. Track both body cells of each solid wall.
					if (feetState.getBlock() instanceof DoorBlock || feetState.getBlock() instanceof TrapdoorBlock
								|| headState.getBlock() instanceof DoorBlock || headState.getBlock() instanceof TrapdoorBlock) {
						return null;
					}
					// A one-block obstacle is jumpable only when both takeoff and landing
					// have overhead clearance. A roof over the interior actor can prevent
					// the jump even when the space above the obstacle is open.
					if (!feetClear && headClear) {
						BlockPos takeoffHead = cell.up(2);
						BlockPos landingHead = head.up();
						if (!loaded(world, takeoffHead) || !loaded(world, landingHead)) { return null; }
						if (clear(world, takeoffHead) && clear(world, landingHead)) { return null; }
					}
					if (!feetClear) { shell.put(neighbor.toImmutable(), feetState); }
					if (!headClear) { shell.put(head.toImmutable(), headState); }
				}
			}
		}
		BlockPos block = action.blockPos();
		BlockPos source = action.sourcePos();
		int dx = block.getX() - source.getX();
		int dz = block.getZ() - source.getZ();
		BlockPos exterior = source.add(dx * 2, 0, dz * 2);
		if (dx * dx + dz * dz != 1 || block.getY() < source.getY() || block.getY() > source.getY() + 1
				|| !interior.contains(source) || !shell.containsKey(block)
				|| interior.contains(target) || interior.contains(mob.getBlockPos()) == false
				|| interior.contains(exterior) || !loadedBodyAndSupport(world, exterior)
				|| !CrossedNavigationHelper.isValidGroundPos(world, exterior)
				|| !outsideConnectsToInitialTarget(world, exterior, target)) {
			return null;
		}
		Map<BlockPos, BlockState> interiorTerrain = new HashMap<>();
		for (BlockPos cell : interior) {
			// Include supports, body cells and the upper climb/ledge envelope. A
			// later stair can form without changing the certified shell itself.
			for (int height = -1; height <= 4; height++) {
				BlockPos position = cell.up(height);
				if (!loaded(world, position)) { return null; }
				BlockState state = world.getBlockState(position);
				// Existing ladders/vines already make an open-roof certificate suspect.
				if (height >= 0 && state.isIn(BlockTags.CLIMBABLE)) { return null; }
				interiorTerrain.put(position.toImmutable(), state);
			}
		}
		return new CrossedBreachEnclosure(interior, shell, interiorTerrain, exterior.toImmutable());
	}

	boolean remainsRelevant(AbstractCrossedEntity mob, BlockPos target) {
		if (!(mob.getWorld() instanceof ServerWorld world) || target == null
				|| !interior.contains(mob.getBlockPos())
				|| interior.contains(new BlockPos(target.getX(), verifiedExterior.getY(), target.getZ()))
				|| !loadedBodyAndSupport(world, verifiedExterior)) {
			return false;
		}
		for (BlockPos boundary : shell.keySet()) {
			if (!loaded(world, boundary)) { return false; }
		}
		for (BlockPos cell : interior) {
			if (!loadedBodyAndSupport(world, cell)) { return false; }
		}
		return true;
	}

	/**
	 * Any new interior geometry is checked immediately. After an admitted local
	 * vanilla probe has proved the same geometry unusable, suppress only identical
	 * geometry at the same actor cell for a bounded interval. Never cache shell
	 * openings, denied probes or a usable route.
	 */
	boolean hasPotentialInteriorEscapeChange(AbstractCrossedEntity mob, long now) {
		if (!(mob.getWorld() instanceof ServerWorld world)) { return true; }
		boolean changed = false;
		boolean matchesFailedProbe = this.failedInteriorExitTerrain != null
				&& this.failedInteriorExitActorPos != null
				&& this.failedInteriorExitActorPos.equals(mob.getBlockPos());
		for (Map.Entry<BlockPos, BlockState> entry : interiorTerrain.entrySet()) {
			BlockPos pos = entry.getKey();
			if (!loaded(world, pos)) { return true; }
			BlockState current = world.getBlockState(pos);
			if (!current.equals(entry.getValue())) { changed = true; }
			if (matchesFailedProbe && !current.equals(this.failedInteriorExitTerrain.get(pos))) {
				matchesFailedProbe = false;
			}
		}
		return changed && (!matchesFailedProbe || now < this.lastFailedInteriorExitProbeAt
				|| now - this.lastFailedInteriorExitProbeAt >= INTERIOR_EXIT_RETRY_TICKS);
	}

	/** Call only after an admitted fresh path to verifiedExterior was actually tried and failed. */
	void noteInteriorExitProbeFailed(AbstractCrossedEntity mob, long now) {
		if (!(mob.getWorld() instanceof ServerWorld world)) { return; }
		Map<BlockPos, BlockState> snapshot = new HashMap<>(this.interiorTerrain.size());
		boolean changed = false;
		for (Map.Entry<BlockPos, BlockState> entry : this.interiorTerrain.entrySet()) {
			BlockPos pos = entry.getKey();
			if (!loaded(world, pos)) {
				this.failedInteriorExitTerrain = null;
				this.failedInteriorExitActorPos = null;
				return;
			}
			BlockState current = world.getBlockState(pos);
			snapshot.put(pos, current);
			if (!current.equals(entry.getValue())) { changed = true; }
		}
		this.failedInteriorExitTerrain = changed ? snapshot : null;
		this.failedInteriorExitActorPos = changed ? mob.getBlockPos().toImmutable() : null;
		this.lastFailedInteriorExitProbeAt = now;
	}

	/** Cheap change check; the caller admits the one additional vanilla A* via shared budget. */
	boolean hasOpenedShell(AbstractCrossedEntity mob) {
		if (!(mob.getWorld() instanceof ServerWorld world)) { return false; }
		for (Map.Entry<BlockPos, BlockState> entry : shell.entrySet()) {
			BlockPos pos = entry.getKey();
			if (!loaded(world, pos)) { return false; }
			if (!clear(world, pos, entry.getValue()) && clear(world, pos)) { return true; }
		}
		return false;
	}

	/** Exactly one budgeted fresh vanilla path to an exterior stand proven relevant at admission. */
	Path freshOpenedExit(AbstractCrossedEntity mob) {
		if (!(mob.getWorld() instanceof ServerWorld world)
				|| !loadedBodyAndSupport(world, verifiedExterior)
				|| !CrossedNavigationHelper.isValidGroundPos(world, verifiedExterior)) { return null; }
		Path path = CrossedNaturalPathProbe.findFreshPathTo(mob, verifiedExterior, 0);
		return path != null && path.reachesTarget() && path.getEnd() != null
				&& verifiedExterior.equals(path.getEnd().getBlockPos())
				&& CrossedNavigationHelper.isEntireTerrainSafePath(
						mob, path, mob.getMaximumPlannedDrop()) ? path : null;
	}

	/** Proof only, never routing: reject a two-thick wall's isolated exterior-looking cavity. */
	private static boolean outsideConnectsToInitialTarget(ServerWorld world, BlockPos start, BlockPos target) {
		if (start.getY() != target.getY() || !loadedBodyAndSupport(world, target)
				|| Math.abs(target.getX() - start.getX()) > MAX_EXTERIOR_WITNESS_SPAN
				|| Math.abs(target.getZ() - start.getZ()) > MAX_EXTERIOR_WITNESS_SPAN
				|| !CrossedNavigationHelper.isValidGroundPos(world, target)) { return false; }
		// A target-directed proof avoids exhausting a breadth-first search on empty
		// superflat ground before reaching an ordinary target several dozen blocks away.
		PriorityQueue<BlockPos> queue = new PriorityQueue<>(Comparator.comparingInt(
				(BlockPos cell) -> Math.abs(cell.getX() - target.getX()) + Math.abs(cell.getZ() - target.getZ())));
		Set<BlockPos> visited = new HashSet<>();
		queue.add(start);
		visited.add(start.toImmutable());
		while (!queue.isEmpty()) {
			BlockPos cell = queue.remove();
			if (cell.equals(target)) { return true; }
			for (Direction direction : Direction.Type.HORIZONTAL) {
				BlockPos neighbor = cell.offset(direction);
				if (Math.abs(neighbor.getX() - start.getX()) > MAX_EXTERIOR_WITNESS_SPAN
						|| Math.abs(neighbor.getZ() - start.getZ()) > MAX_EXTERIOR_WITNESS_SPAN
						|| visited.contains(neighbor) || !loadedBodyAndSupport(world, neighbor)
						|| !CrossedNavigationHelper.isValidGroundPos(world, neighbor)) { continue; }
				if (visited.size() >= MAX_EXTERIOR_WITNESS_CELLS) { return false; }
				visited.add(neighbor.toImmutable());
				queue.add(neighbor);
			}
		}
		return false;
	}

	private static boolean loadedBodyAndSupport(ServerWorld world, BlockPos feet) {
		return loaded(world, feet.down()) && loaded(world, feet) && loaded(world, feet.up());
	}

	private static boolean clear(ServerWorld world, BlockPos pos) {
		return clear(world, pos, world.getBlockState(pos));
	}

	private static boolean clear(ServerWorld world, BlockPos pos, BlockState state) {
		return state.getCollisionShape(world, pos).isEmpty();
	}

	private static boolean loaded(ServerWorld world, BlockPos pos) {
		return world.isInBuildLimit(pos) && world.getWorldBorder().contains(pos)
				&& world.isChunkLoaded(new ChunkPos(pos).toLong());
	}
}
