package com.branrod.crossednomad.population;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** The live side of marking a base. It only says where to stand; the ordinary traversal goal does the walking. */
final class MarkingVisits {
	static final double WORK_RANGE = 40.0D;
	private static final double ARM = 2.75D;
	private static final int SPOT_TICKS = 700;
	/** How long somebody who came to watch stands there and looks at the house. */
	private static final int STARE_TICKS = 160;
	private static final int IDEAS = 6;
	private static final int UNSEEN_ATTEMPTS = 30;

	private static final class Visit {
		final Deque<MarkingPlan.Spot> left;
		long since;
		int made;

		Visit(List<MarkingPlan.Spot> spots, long now) {
			this.left = new ArrayDeque<>(spots);
			this.since = now;
		}
	}

	private final ServerWorld world;
	private final PopulationState state;
	private final PopulationEngine engine;
	private final Supplier<CrossedNomadConfig> config;
	private final Sneaking sneaking;
	private final Map<UUID, Visit> visits = new HashMap<>();
	private final Map<PendingMarks, Integer> attempts = new HashMap<>();

	MarkingVisits(ServerWorld world, PopulationState state, PopulationEngine engine, Supplier<CrossedNomadConfig> config, Sneaking sneaking) {
		this.sneaking = sneaking;
		this.world = world;
		this.state = state;
		this.engine = engine;
		this.config = config;
	}

	/** Returns true while this group is busy at the base and needs no waypoint. */
	boolean work(PopulationGroup group, List<Crossed> here, long now) {
		if (!group.objective().visits()
				|| group.distanceSquared(group.targetX(), group.targetZ()) > WORK_RANGE * WORK_RANGE) { return false; }
		Visit visit = this.visits.get(group.id());
		if (visit == null) {
			boolean watching = group.objective() == GroupObjective.STALK;
			PopulationGroup parent = group.parent() == null ? group : this.state.group(group.parent());
			if (parent == null || (watching ? parent.watch() == null : parent.warning() == null)
					|| !MarkingPlan.loaded(this.world, (int) group.targetX(), (int) group.targetZ())) { return false; }
			PopulationMemory base = watching ? parent.watch().base() : parent.warning().target();
			visit = new Visit(leastExposed(new PendingMarks(base.x(), base.y(), base.z(), group.markStage(),
					parent.highestTier() == com.branrod.crossednomad.entity.CrossedArchetype.NAMED_CREW, parent.ledByBrute(),
					base.subject(), this.state.clock(), watching, parent.signature())), now);
			this.visits.put(group.id(), visit);
		}
		MarkingPlan.Spot spot = visit.left.peek();
		if (spot != null) {
			Vec3d stand = Vec3d.ofBottomCenter(spot.stand());
			for (Crossed body : here) {
				// Whoever is being hit defends themselves first.
				if (body.getTarget() == null && body.getPos().isInRange(stand, ARM)) {
					body.getLookControl().lookAt(Vec3d.ofCenter(spot.corner()));
					body.swingHand(Hand.MAIN_HAND);
					if (spot.make(this.world)) { visit.made++; }
					next(visit, now);
					break;
				}
			}
			if (visit.left.peek() == spot && now - visit.since > SPOT_TICKS) { next(visit, now); }
			spot = visit.left.peek();
		}
		boolean watching = group.objective() == GroupObjective.STALK;
		if (watching && here.stream().anyMatch(this.sneaking::discovered)) {
			visit.left.clear();
			spot = null;
		} else if (watching && spot == null && now - visit.since <= STARE_TICKS) {
			Vec3d house = new Vec3d(group.targetX() + 0.5D, here.get(0).getEyeY(), group.targetZ() + 0.5D);
			for (Crossed body : here) {
				body.setRoamDestination(null, 1.0D);
				body.getLookControl().lookAt(house);
			}
			return true;
		}
		if (spot == null) {
			this.visits.remove(group.id());
			this.engine.visitOver(group, visit.made);
			return false;
		}
		BlockPos step = this.sneaking.toward(group.id(), here.get(0), spot.stand(), now);
		for (Crossed body : here) { body.setRoamDestination(step, Sneaking.PACE); }
		return true;
	}

	/** Of a few ideas, the one on the side of the house nobody is looking at. */
	private List<MarkingPlan.Spot> leastExposed(PendingMarks marks) {
		List<MarkingPlan.Spot> best = List.of();
		int least = Integer.MAX_VALUE;
		for (int idea = 0; idea < IDEAS && least > 0; idea++) {
			List<MarkingPlan.Spot> spots = MarkingPlan.choose(this.world, marks, false, this.config.get().warnings);
			int exposed = spots.isEmpty() ? Integer.MAX_VALUE - 1 : 0;
			for (MarkingPlan.Spot spot : spots) { exposed += this.sneaking.exposure(spot.stand()); }
			if (exposed < least) {
				least = exposed;
				best = spots;
			}
		}
		return best;
	}

	/** Lying low does not use up their time, but nobody waits all night for a player to look away. */
	void hold(PopulationGroup group, long now, boolean giveUp) {
		Visit visit = this.visits.get(group.id());
		if (visit != null) { visit.since = now; }
		if (giveUp) {
			this.visits.remove(group.id());
			this.sneaking.calmDown(group.id());
			this.engine.visitOver(group, visit == null ? 0 : visit.made);
		}
	}

	private static void next(Visit visit, long now) {
		visit.left.poll();
		visit.since = now;
	}

	/** Paints what was left while nobody was there or everybody slept, never in front of somebody. */
	void settle() {
		this.visits.keySet().removeIf(id -> this.state.group(id) == null || !this.state.group(id).objective().visits());
		if (this.state.pendingMarks.isEmpty()) { return; }
		for (PendingMarks marks : List.copyOf(this.state.pendingMarks)) {
			if (!MarkingPlan.loaded(this.world, marks.x(), marks.z())) { continue; }
			boolean old = this.state.clock() - marks.at() > PopulationEngine.DAY;
			List<MarkingPlan.Spot> spots = MarkingPlan.choose(this.world, marks, old, this.config.get().warnings);
			boolean hidden = spots.stream().allMatch(this::unseen);
			// Somebody keeps watch. Whatever is out of their sight will have to do.
			if (!hidden && this.attempts.merge(marks, 1, Integer::sum) < UNSEEN_ATTEMPTS) { continue; }
			for (MarkingPlan.Spot spot : spots) {
				if (unseen(spot)) { spot.make(this.world); }
			}
			this.attempts.remove(marks);
			this.state.pendingMarks.remove(marks);
			this.state.markDirty();
		}
	}

	private boolean unseen(MarkingPlan.Spot spot) { return HiddenGround.unseen(this.world, spot.stand(), 3.0D); }
}
