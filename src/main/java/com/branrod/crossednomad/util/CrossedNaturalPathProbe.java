package com.branrod.crossednomad.util;

import com.branrod.crossednomad.mixin.EntityNavigationAccessor;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;

/**
 * Asks vanilla {@link EntityNavigation} for a genuinely fresh route without disturbing the
 * live navigator.
 *
 * <p>This is not a pathfinder and holds no routing logic of its own. Every answer is produced
 * by vanilla's own {@code findPathTo}; the class exists solely to remove two side effects that
 * made "probe vanilla first" unsound:</p>
 *
 * <ol>
 *   <li><b>The probe was not fresh.</b> {@code findPathToAny} returns {@code currentPath}
 *       unchanged when {@code currentPath != null && !currentPath.isFinished() &&
 *       positions.contains(currentTarget)}. During a stalled pursuit that is exactly the
 *       stuck path the caller is trying to get a second opinion about, so the "recompute"
 *       returned the stalled route and the caller concluded ordinary navigation had failed.</li>
 *   <li><b>The probe damaged live navigation.</b> On the computing branch {@code findPathToAny}
 *       overwrites {@code currentTarget}/{@code currentDistance} and calls {@code resetNode()},
 *       clearing the anchors vanilla uses in {@code checkTimeouts} to notice it is stuck.</li>
 * </ol>
 *
 * <p>The probe therefore hides {@code currentPath} for the duration of the call so vanilla must
 * compute, then restores every field the call can touch. Observing a route never changes one.</p>
 */
public final class CrossedNaturalPathProbe {
	private CrossedNaturalPathProbe() {
	}

	/**
	 * Freshly computed vanilla route to a live entity, or {@code null} when vanilla finds none.
	 */
	public static Path findFreshPathTo(MobEntity mob, LivingEntity target, int distance) {
		if (mob == null || target == null) {
			return null;
		}

		return probe(mob, navigation -> navigation.findPathTo(target, distance));
	}

	/**
	 * Freshly computed vanilla route to a coordinate, or {@code null} when vanilla finds none.
	 */
	public static Path findFreshPathTo(MobEntity mob, BlockPos pos, int distance) {
		if (mob == null || pos == null) {
			return null;
		}

		return probe(mob, navigation -> navigation.findPathTo(pos, distance));
	}

	private static Path probe(MobEntity mob, PathRequest request) {
		EntityNavigation navigation = mob.getNavigation();
		EntityNavigationAccessor accessor = (EntityNavigationAccessor) navigation;

		Path livePath = accessor.crossedNomad$getCurrentPath();
		BlockPos liveTarget = accessor.crossedNomad$getCurrentTarget();
		int liveDistance = accessor.crossedNomad$getCurrentDistance();
		Vec3i liveNodePosition = accessor.crossedNomad$getLastNodePosition();
		long liveNodeMs = accessor.crossedNomad$getCurrentNodeMs();
		double liveNodeTimeout = accessor.crossedNomad$getCurrentNodeTimeout();
		boolean liveNearPathStart = accessor.crossedNomad$isNearPathStartPos();
		CrossedNativePathScratch scratch = mob instanceof Crossed
				&& accessor.crossedNomad$getNodeMaker() instanceof CrossedNativePathScratch scoped
				? scoped : null;
		boolean scratchEntered = scratch != null && scratch.crossedNomad$beginProbeScratch();

		try {
			// Hiding the active route is what forces vanilla past its short-circuit and
			// into a real search. Nothing else observes the navigator during the call.
			accessor.crossedNomad$setCurrentPath(null);
			return request.find(navigation);
		} finally {
			try {
				accessor.crossedNomad$setCurrentPath(livePath);
				accessor.crossedNomad$setCurrentTarget(liveTarget);
				accessor.crossedNomad$setCurrentDistance(liveDistance);
				accessor.crossedNomad$setLastNodePosition(liveNodePosition);
				accessor.crossedNomad$setCurrentNodeMs(liveNodeMs);
				accessor.crossedNomad$setCurrentNodeTimeout(liveNodeTimeout);
				accessor.crossedNomad$setNearPathStartPos(liveNearPathStart);
			} finally {
				if (scratchEntered) { scratch.crossedNomad$endProbeScratch(); }
			}
		}
	}

	@FunctionalInterface
	private interface PathRequest {
		Path find(EntityNavigation navigation);
	}
}
