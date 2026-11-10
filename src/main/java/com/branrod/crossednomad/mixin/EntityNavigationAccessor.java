package com.branrod.crossednomad.mixin;

import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeMaker;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Field access for the exact vanilla navigator state that
 * {@code EntityNavigation#findPathToAny} reads and writes.
 *
 * <p>This mixin injects no behaviour. It exists only so
 * {@link com.branrod.crossednomad.util.CrossedNaturalPathProbe} can ask vanilla for a
 * genuinely fresh route and then leave the live navigator byte-for-byte as it was.
 * {@code findPathToAny} short-circuits and returns {@code currentPath} unchanged whenever
 * {@code currentPath != null && !currentPath.isFinished() && positions.contains(currentTarget)},
 * and on the computing branch it overwrites {@code currentTarget}/{@code currentDistance}
 * and calls {@code resetNode()}, which clears vanilla's own stuck-detection anchors
 * ({@code lastNodePosition}, {@code currentNodeMs}, {@code currentNodeTimeout},
 * {@code nearPathStartPos}).</p>
 */
@Mixin(EntityNavigation.class)
public interface EntityNavigationAccessor {
	@Accessor("nodeMaker")
	PathNodeMaker crossedNomad$getNodeMaker();

	@Accessor("currentPath")
	Path crossedNomad$getCurrentPath();

	@Accessor("currentPath")
	void crossedNomad$setCurrentPath(Path path);

	@Accessor("currentTarget")
	BlockPos crossedNomad$getCurrentTarget();

	@Accessor("currentTarget")
	void crossedNomad$setCurrentTarget(BlockPos pos);

	@Accessor("currentDistance")
	int crossedNomad$getCurrentDistance();

	@Accessor("currentDistance")
	void crossedNomad$setCurrentDistance(int distance);

	@Accessor("lastNodePosition")
	Vec3i crossedNomad$getLastNodePosition();

	@Accessor("lastNodePosition")
	void crossedNomad$setLastNodePosition(Vec3i pos);

	@Accessor("currentNodeMs")
	long crossedNomad$getCurrentNodeMs();

	@Accessor("currentNodeMs")
	void crossedNomad$setCurrentNodeMs(long ms);

	@Accessor("currentNodeTimeout")
	double crossedNomad$getCurrentNodeTimeout();

	@Accessor("currentNodeTimeout")
	void crossedNomad$setCurrentNodeTimeout(double timeout);

	@Accessor("nearPathStartPos")
	boolean crossedNomad$isNearPathStartPos();

	@Accessor("nearPathStartPos")
	void crossedNomad$setNearPathStartPos(boolean nearPathStartPos);
}
