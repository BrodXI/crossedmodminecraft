package com.branrod.crossednomad.entity.ai;

import java.util.Set;
import java.util.function.BooleanSupplier;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;

/** Single exact world action; traversal alone selects destinations and owns approaches. */
interface CrossedExactTerrainService {
	boolean start(TraversalObjective objective, TerrainAction action, BooleanSupplier permit);
	boolean atSource(TerrainAction action);
	boolean isActive();
	boolean completedExactly();
	boolean isValid(long now);
	void tick();
	void cancel();
	long nextAttemptAt();
	Set<TerrainActionKey> failedActions(long now);
	void resetFailures();
	String debug();
}
