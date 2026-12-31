package com.branrod.crossednomad.population;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;

import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

/**
 * How those who follow a leader keep out of each other's way on the road. The leader alone decides where they go. Everybody
 * else has a place of their own beside and behind, which they head for in their own time and at their own pace. Where there
 * is no room for it, they move closer together, and nobody insists on a place they cannot get to.
 */
final class LooseOrder {
	/** How far they are spread, in blocks for the root of their number. */
	private static final double STEP = 2.8D;
	private static final double[] CLOSER = {1.0D, 0.6D, 0.3D};
	private static final double[] ALONG = {0.0D, 4.0D, -4.0D, 8.0D};
	private static final long HELD_UP_TICKS = 60L;
	/** Not called upon for so long: another journey. */
	private static final long OVER_TICKS = 100L;
	/** Nobody treads on the leader's heels. */
	private static final double ELBOW_ROOM = 3.0D;
	private static final double SHOULDER = 1.5D;
	/** Farther from the leader than this, they fall in behind again before anything else. */
	private static final double LOST = 30.0D;

	private static final class Place {
		BlockPos stretch;
		BlockPos spot;
		BlockPos next;
		long nextAt;
		Vec3d at;
		long standing;
		int closer;
		long usedAt;
	}

	private final ServerWorld world;
	private final PopulationDirector director;
	private final Map<UUID, Place> places = new HashMap<>();

	LooseOrder(ServerWorld world, PopulationDirector director) {
		this.world = world;
		this.director = director;
	}

	void forget(Set<UUID> present) { this.places.keySet().retainAll(present); }

	/** Those who guard the leader stay nearest, whoever they are standing next to right now. */
	static List<Crossed> ranks(Crossed lead, List<Crossed> here) {
		return here.stream().filter(body -> body != lead)
				.sorted(Comparator.comparing((Crossed body) -> body.getCrewRole() != CrewRole.GUARD).thenComparing(Crossed::getUuid)).toList();
	}

	static boolean lost(Crossed lead, Crossed body) { return body.squaredDistanceTo(lead) > LOST * LOST; }

	/** Beside the way and behind the leader, along the way and to its right, for the one with this rank out of so many. */
	static double[] offset(int rank, int followers, UUID id) {
		double spread = STEP * Math.sqrt(followers);
		// Everybody in a lane of their own, the first in the middle, and never level with the next lane: the golden section sees to that.
		int side = (rank + 1) / 2 * ((rank & 1) == 0 ? -1 : 1);
		double share = (side + (followers & 1 ^ 1) * -0.5D) / followers;
		double back = 0.5D + side * 0.618034D;
		back -= Math.floor(back);
		// Not on a grid either.
		long dice = id.getLeastSignificantBits();
		double along = (0.4D - 1.9D * back) * spread + ((dice & 0xFF) / 255.0D - 0.5D);
		double aside = share * 1.8D * spread + ((dice >> 8 & 0xFF) / 255.0D - 0.5D);
		double near = Math.hypot(along, aside);
		if (near < ELBOW_ROOM) {
			along = near < 0.5D ? -ELBOW_ROOM : along / near * ELBOW_ROOM;
			aside = near < 0.5D ? 0.0D : aside / near * ELBOW_ROOM;
		}
		return new double[] {along, aside};
	}

	/**
	 * Where this one heads for while the leader is on the way to {@code stretch}. Null where there is no room at all,
	 * and where they are as long as they have not set off.
	 * @param tight how much of the usual distance there is to be, from 0 to 1
	 * @param prompt whether they all follow at once
	 */
	BlockPos place(Crossed lead, Crossed body, int rank, int followers, BlockPos stretch, double wayX, double wayZ, double tight, boolean prompt,
			OverlandRoute.Land land, long now) {
		Place place = this.places.get(body.getUuid());
		if (place == null || now - place.usedAt > OVER_TICKS) { this.places.put(body.getUuid(), place = new Place()); }
		place.usedAt = now;
		if (place.at == null || !place.at.isInRange(body.getPos(), 1.0D) || body.getTarget() != null) {
			place.at = body.getPos();
			place.standing = now;
		}
		if (!stretch.equals(place.next)) {
			place.next = stretch;
			// Whoever is still walking takes notice a little later than the one next to them.
			place.nextAt = prompt ? now : now + Math.floorMod(body.getUuid().getMostSignificantBits() ^ stretch.asLong() * 31L, 45L);
		}
		if (place.stretch == null && now < place.nextAt) { return body.getBlockPos(); }
		boolean arrived = place.spot != null && place.spot.isWithinDistance(body.getBlockPos(), 3.0D);
		boolean held = place.spot != null && !arrived && place.closer < CLOSER.length && now - place.standing > HELD_UP_TICKS;
		if (held) {
			place.closer++;
			place.standing = now;
		}
		if (!held && (stretch.equals(place.stretch) || now < place.nextAt)) { return place.spot; }
		if (!held && place.closer > 0) { place.closer--; }
		place.stretch = stretch;
		place.standing = now;
		place.spot = find(body, rank, followers, stretch, wayX, wayZ, tight, place.closer, land);
		return place.spot;
	}

	private BlockPos find(Crossed body, int rank, int followers, BlockPos stretch, double wayX, double wayZ, double tight, int closer, OverlandRoute.Land land) {
		double[] offset = offset(rank, followers, body.getUuid());
		boolean open = this.world.getFluidState(stretch).isIn(FluidTags.WATER);
		for (int i = closer; i < CLOSER.length; i++) {
			double scale = tight * CLOSER[i];
			for (double onward : ALONG) {
				double along = offset[0] * scale + onward * scale;
				double x = stretch.getX() + 0.5D + wayX * along - wayZ * offset[1] * scale;
				double z = stretch.getZ() + 0.5D + wayZ * along + wayX * offset[1] * scale;
				BlockPos spot = ground(x, stretch.getY(), z, open);
				if (spot != null && (land == null || OverlandRoute.edge(land, spot.getX(), spot.getZ()) <= 0.0D)) { return spot; }
			}
		}
		return null;
	}

	private BlockPos ground(double x, int y, double z, boolean open) {
		BlockPos at = BlockPos.ofFloored(x, y, z);
		if (!this.world.isChunkLoaded(ChunkPos.toLong(at)) || this.director.camps.standsAt(x, z)) { return null; }
		int top = this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		if (Math.abs(top - y) <= 6) {
			at = at.withY(top);
			if (!this.world.getFluidState(at.down()).isEmpty()) { return open && this.world.getFluidState(at.down()).isIn(FluidTags.WATER) ? at.down() : null; }
		}
		BlockPos spot = this.director.ground(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
		return spot == null || !this.world.getFluidState(spot).isEmpty() ? null : spot;
	}

	/** Behind their place a little faster, in front of it a little slower, and nobody quite like the next one. */
	static double pace(double pace, Crossed lead, Crossed body, int rank, List<Crossed> ranks, double wayX, double wayZ, double tight) {
		// Two in the same spot at the same pace would go on like that. One of them drops back.
		if (body.isInRange(lead, SHOULDER) || ranks.subList(0, rank).stream().anyMatch(other -> body.isInRange(other, SHOULDER))) { return pace * 0.72D; }
		double along = (body.getX() - lead.getX()) * wayX + (body.getZ() - lead.getZ()) * wayZ;
		double late = offset(rank, ranks.size(), body.getUuid())[0] * tight - along;
		double own = (body.getUuid().getMostSignificantBits() >> 20 & 0xFF) / 255.0D * 0.06D - 0.03D;
		return pace * (1.0D + own + Math.max(-0.12D, Math.min(0.16D, late * 0.015D)));
	}
}
