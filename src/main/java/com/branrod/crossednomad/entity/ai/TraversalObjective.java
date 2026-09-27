package com.branrod.crossednomad.entity.ai;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** A destination snapshot, refreshed by its provider every traversal tick; never a terrain plan. */
public record TraversalObjective(
			Kind kind, UUID token, RegistryKey<World> dimension, BlockPos position,
			LivingEntity target, double speed, double arrivalDistanceSquared, boolean destructiveEntryAllowed,
			BlockPos advisoryActionPos) {
	public TraversalObjective {
		Objects.requireNonNull(kind);
		Objects.requireNonNull(dimension);
		position = Objects.requireNonNull(position).toImmutable();
		advisoryActionPos = advisoryActionPos == null ? null : advisoryActionPos.toImmutable();
	}

	public TraversalObjective(
			Kind kind, UUID token, RegistryKey<World> dimension, BlockPos position,
			LivingEntity target, double speed, double arrivalDistanceSquared, boolean destructiveEntryAllowed) {
		this(kind, token, dimension, position, target, speed, arrivalDistanceSquared, destructiveEntryAllowed, null);
	}

	public boolean sameDestination(TraversalObjective other) {
		return other != null && kind == other.kind && Objects.equals(token, other.token)
				&& dimension.equals(other.dimension) && (kind == Kind.GROUP_REJOIN && token != null || (target != null ? position.getSquaredDistance(other.position) <= 1.0D : position.equals(other.position)))
				&& target == other.target && Objects.equals(advisoryActionPos, other.advisoryActionPos);
	}

	public enum Kind {
		PURSUIT, RAID, HUNT, SEARCH, INVESTIGATION, ACTIVITY, GROUP_REJOIN, STRUCTURE_SEARCH, VILLAGE_DISRUPTION
	}
}
