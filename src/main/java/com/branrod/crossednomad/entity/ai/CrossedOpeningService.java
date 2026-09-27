package com.branrod.crossednomad.entity.ai;

import java.util.Set;
import java.util.function.BooleanSupplier;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;

import net.minecraft.block.DoorBlock;

/**
 * Bounded exact opening/drop service. Ordinary doors remain owned by
 * {@link CrossedOpenDoorGoal}; this service is for planner-proven non-door OPEN
 * work and atomic trapdoor OPEN_AND_DROP only.
 */
final class CrossedOpeningService implements CrossedExactTerrainService {
	private final AbstractCrossedEntity mob;
	private final CrossedTerrainActionExecutor executor;

	CrossedOpeningService(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.executor = CrossedTerrainActionExecutor.opening(mob);
	}

	static boolean isOpening(ActionType type) {
		return type == ActionType.OPEN || type == ActionType.OPEN_AND_DROP;
	}

	public boolean start(TraversalObjective objective, TerrainAction action, BooleanSupplier permit) {
		if (action.type() == ActionType.OPEN
				&& this.mob.getWorld().getBlockState(action.blockPos()).getBlock() instanceof DoorBlock) {
			return false;
		}
		return this.executor.beginTask(objective, action, permit);
	}

	public boolean atSource(TerrainAction action) { return this.executor.atSource(action); }
	public boolean isActive() { return this.executor.isActive(); }
	public boolean completedExactly() { return this.executor.completedExactly(); }
	public boolean isValid(long now) { return this.executor.isValid(now); }
	boolean isCommittedFall() { return this.executor.isOpeningCommittedFall(); }
	public void tick() { this.executor.tick(); }
	public void cancel() { this.executor.cancel(); }
	public long nextAttemptAt() { return this.executor.nextAttemptAt(); }
	public Set<TerrainActionKey> failedActions(long now) { return this.executor.failedActions(now); }
	public void resetFailures() { this.executor.resetFailures(); }
	public String debug() { return this.executor.debug(); }
}
