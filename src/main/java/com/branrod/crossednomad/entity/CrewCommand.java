package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;

/**
 * What a living, organized Named leader does for its crew: shares sightings, picks who to focus,
 * spreads the crew around the quarry and calls for help when hit.
 *
 * <p>Orders are advice with a short lifetime, never movement. Each member keeps its own goals and may
 * only bend its already certified straight approach, so the traversal goal stays the sole MOVE owner and
 * a crew whose leader falls silent simply reverts to individual behaviour.</p>
 */
final class CrewCommand {
	static final int ORDER_INTERVAL_TICKS = 10;
	private static final int ORDER_LIFETIME_TICKS = 25;
	private static final double COMMAND_RANGE = 32.0D;
	private static final double RALLY_RANGE_SQUARED = 20.0D * 20.0D;
	private static final double FOCUS_RANGE_SQUARED = 18.0D * 18.0D;
	/** A member already this close to its own opponent finishes that fight. */
	private static final double ENGAGED_DISTANCE_SQUARED = 5.0D * 5.0D;
	private static final double FOCUS_SWITCH_MARGIN = 6.0D;
	private static final int FOCUS_INTERVAL_TICKS = 60;

	/** Longest the front of the crew waits for its flankers, and how rarely it may do so. */
	private static final int HOLD_TICKS = 50;
	private static final int HOLD_COOLDOWN_TICKS = 240;
	private static final double HOLD_BREAK_DISTANCE_SQUARED = 3.6D * 3.6D;
	static final double HOLD_DISTANCE = 5.0D;
	private static final double IN_POSITION = Math.toRadians(45.0D);

	record Order(UUID targetUuid, double approachBearing, boolean hold, long until) { }

	private CrewCommand() {
	}

	static void issue(NamedCrewCrossedEntity leader, ServerWorld world) {
		long now = world.getTime();
		List<NamedCrewCrossedEntity> crew = crew(leader, world);
		if (crew.isEmpty()) {
			return;
		}
		if (leader.getTarget() == null) {
			adoptSighting(leader, crew);
		}
		if (leader.getTarget() instanceof PlayerEntity current && now >= leader.nextFocusReviewTick) {
			leader.nextFocusReviewTick = now + FOCUS_INTERVAL_TICKS;
			if (leader.getHuntingPartyPlayerTargetUuid() == null) {
				List<PlayerEntity> visible = new ArrayList<>(world.getPlayers(player ->
						leader.squaredDistanceTo(player) <= FOCUS_RANGE_SQUARED && canEngage(leader, player)
								&& leader.getVisibilityCache().canSee(player)));
				PlayerEntity focus = chooseFocus(leader, current, visible);
				if (focus != current) {
					leader.setTarget(focus);
					redirect(focus, crew);
				}
			}
		}
		LivingEntity target = leader.getTarget();
		if (target != null) {
			surround(leader, target, crew, now);
		}
	}

	private static List<NamedCrewCrossedEntity> crew(NamedCrewCrossedEntity leader, ServerWorld world) {
		UUID crewId = leader.getCrewId();
		return world.getEntitiesByClass(NamedCrewCrossedEntity.class, leader.getBoundingBox().expand(COMMAND_RANGE),
				member -> member != leader && member.isAlive() && crewId.equals(member.getCrewId())
						&& leader.getUuid().equals(member.getCrewLeaderUuid()) && !member.hasBrokenCohesion());
	}

	private static boolean canEngage(NamedCrewCrossedEntity member, PlayerEntity player) {
		return member.canTrackLiveTarget(player) && member.canTargetPlayerDuringRaidApproach(player);
	}

	/** One pair of eyes serves the crew: the leader takes up a player a member can see right now. */
	private static void adoptSighting(NamedCrewCrossedEntity leader, List<NamedCrewCrossedEntity> crew) {
		crew.stream()
				.filter(member -> member.getTarget() instanceof PlayerEntity player && canEngage(leader, player) && !leader.hasGivenUpOn(player)
						&& member.getVisibilityCache().canSee(player))
				.min(Comparator.comparingDouble(leader::squaredDistanceTo))
				.ifPresent(member -> leader.setTarget(member.getTarget()));
	}

	/** The easiest kill in sight, with enough margin that the crew does not flicker between players. */
	static PlayerEntity chooseFocus(NamedCrewCrossedEntity leader, PlayerEntity current, List<PlayerEntity> visible) {
		PlayerEntity best = current;
		double bestEffort = effort(leader, current) - FOCUS_SWITCH_MARGIN;
		for (PlayerEntity player : visible) {
			double effort = effort(leader, player);
			if (player != current && effort < bestEffort) {
				best = player;
				bestEffort = effort;
			}
		}
		return best;
	}

	private static double effort(NamedCrewCrossedEntity leader, PlayerEntity player) {
		return player.getHealth() + player.getAbsorptionAmount() + player.getArmor() * 0.8D
				+ Math.sqrt(leader.squaredDistanceTo(player));
	}

	private static void redirect(PlayerEntity focus, List<NamedCrewCrossedEntity> crew) {
		for (NamedCrewCrossedEntity member : crew) {
			LivingEntity own = member.getTarget();
			if (own != null && own != focus && member.getCrewIntelligence().tactical()
					&& member.squaredDistanceTo(own) > ENGAGED_DISTANCE_SQUARED && canEngage(member, focus) && !member.hasGivenUpOn(focus)) {
				member.setTarget(focus);
			}
		}
	}

	/** Spreads capable melee members evenly around the quarry, measured from the leader's own approach. */
	private static void surround(NamedCrewCrossedEntity leader, LivingEntity target,
			List<NamedCrewCrossedEntity> crew, long now) {
		long until = now + ORDER_LIFETIME_TICKS;
		double front = bearing(target, leader);
		List<NamedCrewCrossedEntity> flankers = crew.stream()
				.filter(member -> member.getTarget() == target && member.getCrewIntelligence().tactical()
						&& !member.isDedicatedRangedRole())
				// A side once given is kept: two members brushing past each other must not swap orders.
				.sorted(Comparator.comparingDouble(member -> {
					double held = member.getCrewApproachBearing(target);
					return turn(front, Double.isNaN(held) ? bearing(target, member) : held);
				}))
				.toList();
		double spacing = Math.PI * 2.0D / (flankers.size() + 1);
		boolean flanking = false;
		for (int index = 0; index < flankers.size(); index++) {
			// Already sorted around the circle, so nobody has to cross a crewmate to reach their side.
			NamedCrewCrossedEntity flanker = flankers.get(index);
			double side = front + spacing * (index + 1);
			flanker.receiveOrder(new Order(target.getUuid(), side, false, until));
			flanking |= Math.abs(Math.IEEEremainder(side - bearing(target, flanker), Math.PI * 2.0D)) > IN_POSITION;
		}
		boolean hold = flanking && shouldHold(leader, target, crew, now);
		leader.receiveOrder(new Order(target.getUuid(), Double.NaN, hold, until));
		leader.getBodyLanguage().order(hold, target);
		for (NamedCrewCrossedEntity member : crew) {
			if (member.getTarget() == target && !member.isDedicatedRangedRole() && !flankers.contains(member)) {
				member.receiveOrder(new Order(target.getUuid(), Double.NaN, hold, until));
			}
		}
	}

	/** One short wait before first contact; any blood drawn or anyone already in reach ends it. */
	private static boolean shouldHold(NamedCrewCrossedEntity leader, LivingEntity target,
			List<NamedCrewCrossedEntity> crew, long now) {
		if (engaged(leader, target) || crew.stream().anyMatch(member -> engaged(member, target))) {
			leader.holdUntil = Math.min(leader.holdUntil, now);
			leader.nextHoldTick = now + HOLD_COOLDOWN_TICKS;
			return false;
		}
		if (leader.squaredDistanceTo(target) > 8.0D * 8.0D) {
			return now >= leader.nextHoldTick;
		}
		if (now >= leader.nextHoldTick) {
			leader.holdUntil = now + HOLD_TICKS;
			leader.nextHoldTick = now + HOLD_COOLDOWN_TICKS;
		}
		return now < leader.holdUntil;
	}

	private static boolean engaged(NamedCrewCrossedEntity member, LivingEntity target) {
		return member.hurtTime > 0 || member.squaredDistanceTo(target) < HOLD_BREAK_DISTANCE_SQUARED;
	}

	private static double bearing(LivingEntity center, LivingEntity member) {
		return Math.atan2(member.getZ() - center.getZ(), member.getX() - center.getX());
	}

	/** Counter-clockwise turn from one bearing to another, 0 to 2 pi. */
	static double turn(double from, double to) {
		double full = Math.PI * 2.0D;
		return ((to - from) % full + full) % full;
	}

	/** The leader was hurt: idle members answer, and guards drop lesser quarrels to do so. */
	static void rally(NamedCrewCrossedEntity leader, LivingEntity attacker, ServerWorld world) {
		for (NamedCrewCrossedEntity member : crew(leader, world)) {
			LivingEntity own = member.getTarget();
			boolean free = own == null || !(own instanceof PlayerEntity)
					|| member.getCrewRole() == CrewRole.GUARD
							&& member.squaredDistanceTo(own) > ENGAGED_DISTANCE_SQUARED;
			if ((own != attacker || Crossed.isAnimalTarget(attacker)) && free && member.squaredDistanceTo(leader) <= RALLY_RANGE_SQUARED
					&& !member.hasGivenUpOn(attacker)) {
				member.answerRally(leader, attacker);
			}
		}
	}

	/** Best survivor by combined grade; a ranged specialist only leads when nobody else is left. */
	static NamedCrewCrossedEntity chooseSuccessor(List<NamedCrewCrossedEntity> survivors) {
		return survivors.stream()
				.max(Comparator.comparing((NamedCrewCrossedEntity member) -> !member.isDedicatedRangedRole())
						.thenComparingInt(member -> member.getCrewStrength().ordinal() + member.getCrewIntelligence().ordinal())
						.thenComparingInt(member -> member.getCrewIntelligence().ordinal())
						.thenComparingDouble(LivingEntity::getHealth)
						.thenComparing(LivingEntity::getUuid))
				.orElse(null);
	}
}
