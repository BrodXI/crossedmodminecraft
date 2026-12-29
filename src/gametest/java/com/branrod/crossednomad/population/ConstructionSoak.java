package com.branrod.crossednomad.population;

import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Flow;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

/** Sites on natural land, one place after another, and then a band that builds on fresh ground: {@code -Psoak=construction}. */
final class ConstructionSoak {
	private static final int PLACES = 12;
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("construction_soak", java.util.Comparator.comparingLong(ChunkPos::toLong));
	private static final int REACH = 40;

	private final SplittableRandom random = new SplittableRandom(17L);
	private BlockPos next;
	/** {@code -Psoak=construction-live} goes straight to the band that builds. */
	private int seen = System.getProperty("crossed.soak", "").contains("live") ? PLACES : 0;
	private int level;
	private int slopes;
	private double longest;
	private PopulationGroup crew;
	private PopulationCamp camp;
	private int since;
	private int steps;
	private int jumps;
	private final Map<java.util.UUID, Integer> shutIn = new HashMap<>();
	private int longestShutIn;
	/** Ticks of everybody together, by what they did with them. */
	private final Map<String, Integer> spent = new java.util.TreeMap<>();
	private final Set<com.branrod.crossednomad.camp.CampActivity> doings = java.util.EnumSet.noneOf(com.branrod.crossednomad.camp.CampActivity.class);
	/** Somebody's planks, put where the shelter and the fence are going to be. */
	private final List<BlockPos> planks = new java.util.ArrayList<>();
	private long time;
	private final Map<java.util.UUID, net.minecraft.util.math.Vec3d> last = new HashMap<>();

	/**
	 * "x,y,z,yaw,watch x,watch y,watch z": the command given there, by day, and somebody in creative who only looks on.
	 * Places after that, ",x,z" each, are where four of them set out for home, the last one from the last place.
	 */
	private static final String AT = System.getProperty("crossed.soak.at", "");

	void tick(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int tick) {
		if (!AT.isEmpty()) {
			onlooker(world, director, player, tick);
			return;
		}
		if (this.camp != null) {
			this.time = world.getTimeOfDay() % 24000L;
			watch(director, tick);
			return;
		}
		if (tick < 200) { return; }
		if (this.next == null) {
			this.next = world.getSpawnPos().add(this.random.nextInt(-3000, 3000), 0, this.random.nextInt(-3000, 3000));
			ChunkPos chunk = new ChunkPos(this.next);
			world.getChunkManager().addTicket(TICKET, chunk, 5, chunk);
		}
		int x = this.next.getX();
		int z = this.next.getZ();
		if (!load(world, x, z)) { return; }
		this.next = null;
		if (this.seen >= PLACES) {
			settle(world, director, player, x, z, tick);
			return;
		}
		this.seen++;
		long start = System.nanoTime();
		CampSite.Place slope = CampSite.findHillside(world, x, z, REACH);
		double slopeTook = (System.nanoTime() - start) / 1.0E6D;
		start = System.nanoTime();
		BlockPos flat = CampSite.find(world, x, z, REACH);
		double flatTook = (System.nanoTime() - start) / 1.0E6D;
		this.longest = Math.max(this.longest, slopeTook);
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] PLACE %d at %d, %d: slope %s in %.1f ms, level %s in %.1f ms", this.seen, x, z,
				slope == null ? "none" : slope.middle().toShortString(), slopeTook, flat == null ? "none" : flat.toShortString(), flatTook));
		if (slope != null) {
			this.slopes++;
			stand(world, director, slope, CampPlan.Shape.HILLSIDE);
		} else if (flat != null) {
			this.level++;
			stand(world, director, new CampSite.Place(flat, Direction.fromHorizontal(this.random.nextInt(4))), CampPlan.Shape.OPEN);
		}
		if (this.seen == PLACES) {
			CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] SITES %d places, %d slopes, %d level only, longest search for a slope %.1f ms", this.seen, this.slopes, this.level, this.longest));
		}
	}

	/** Whether all of it is there, with whoever lives on it. */
	private static boolean load(ServerWorld world, int x, int z) {
		boolean all = true;
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				ChunkPos chunk = new ChunkPos((x >> 4) + dx, (z >> 4) + dz);
				world.getChunk(chunk.x, chunk.z);
				all &= world.isChunkLoaded(chunk.toLong());
			}
		}
		return all;
	}

	/** Days for a whole camp in "construction-live" with a place given, instead of what the settings say. */
	static final String FAST = System.getProperty("crossed.soak.days", "");

	private void blocks(ServerWorld world, int tick) {
		if (this.planks.isEmpty() || tick % 1000 != 0) { return; }
		int kept = 0;
		int close = 0;
		for (BlockPos at : this.planks) {
			if (world.getBlockState(at).isOf(net.minecraft.block.Blocks.OAK_PLANKS)) { kept++; }
			for (BlockPos beside : BlockPos.iterate(at.add(-1, -1, -1), at.add(1, 1, 1))) { if (world.getBlockState(beside).getBlock() instanceof com.branrod.crossednomad.camp.CampPieceBlock) { close++; } }
		}
		CrossedNomad.LOGGER.info("[Soak] BUILDING planks of somebody else: {} of {} there, {} camp blocks touching them, seen {}", kept, this.planks.size(), close, this.doings);
	}

	private void onlooker(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int tick) {
		double[] at = java.util.Arrays.stream(AT.split(",")).mapToDouble(Double::parseDouble).toArray();
		world.setTimeOfDay(2000L);
		this.time = 2000L;
		if (this.camp != null) {
			watch(director, tick);
			blocks(world, tick);
			if (at.length > 8 && tick - this.since == 200) { sendOut(world, director, at); }
			parties(director, tick);
			return;
		}
		if (tick == 1) {
			player.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
			player.setNoGravity(true);
			player.refreshPositionAndAngles(at[0], at[1], at[2], (float) at[3], 0.0F);
			world.getChunkManager().updatePosition(player);
		}
		if (tick < 300 || !load(world, (int) at[0] - 30, (int) at[2] - 30)) { return; }
		BlockPos middle = director.settleInFrontOf(player, 8, true);
		if (middle == null) { return; }
		this.camp = director.state().camps().stream().filter(camp -> camp.middle().equals(middle)).findFirst().orElseThrow();
		this.crew = director.state().group(this.camp.owner());
		this.since = tick;
		player.refreshPositionAndAngles(at[4], at[5], at[6], -90.0F, 0.0F);
		world.getChunkManager().updatePosition(player);
		CrossedNomad.LOGGER.info("[Soak] a band of 8 begins at {}", middle.toShortString());
		if (FAST.isEmpty()) { return; }
		com.branrod.crossednomad.config.ConfigManager.get().camps.buildingDays = Double.parseDouble(FAST);
		director.engine().economy().receive(this.crew, 0.0D, 20.0D, Flow.BROUGHT);
		for (CampPlan.Part part : List.of(CampPlan.Part.SHELTER, CampPlan.Part.FENCE)) {
			BlockPos wall = middle.add(CampLayout.turn(this.camp.plan.blueprint().steps(part).get(1).pieces().get(0).at(), this.camp.facing));
			world.setBlockState(wall, net.minecraft.block.Blocks.OAK_PLANKS.getDefaultState());
			this.planks.add(wall);
		}
	}

	private PopulationGroup out;

	private void sendOut(ServerWorld world, PopulationDirector director, double[] at) {
		this.camp.nextPartyAt = Long.MAX_VALUE;
		this.out = director.engine().sendParty(this.crew, this.camp, 4);
		if (this.out == null) {
			CrossedNomad.LOGGER.info("[Soak] PARTY nobody could be sent");
			return;
		}
		this.out.assign(GroupObjective.HAUL, this.camp.x, this.camp.z, Long.MAX_VALUE);
		int places = (at.length - 7) / 2;
		int i = 0;
		for (PopulationMember member : this.out.members()) {
			Crossed body = director.body(member.id());
			if (body == null) { continue; }
			int place = i == this.out.size() - 1 ? places - 1 : Math.min(i, Math.max(0, places - 2));
			int x = (int) at[7 + 2 * place] + i % 2;
			int z = (int) at[8 + 2 * place] + i / 2;
			body.refreshPositionAndAngles(x + 0.5D, world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5D, 0.0F, 0.0F);
			i++;
		}
	}

	private final Map<java.util.UUID, net.minecraft.util.math.Vec3d> rested = new HashMap<>();
	private final Map<java.util.UUID, Integer> restedSince = new HashMap<>();

	/** Those who are out: where they are, and since when they have not got anywhere. */
	private void parties(PopulationDirector director, int tick) {
		if (this.out != null && director.state().group(this.out.id()) == null) {
			CrossedNomad.LOGGER.info("[Soak] PARTY home after {} ticks", tick - this.since - 200);
			this.out = null;
		}
		if (tick % 100 != 0) { return; }
		for (PopulationGroup party : director.state().groups()) {
			if (!this.crew.id().equals(party.parent)) { continue; }
			StringBuilder all = new StringBuilder();
			for (PopulationMember member : party.members()) {
				Crossed body = director.body(member.id());
				if (body == null) {
					this.rested.remove(member.id());
					all.append(" record");
					continue;
				}
				var was = this.rested.get(member.id());
				if (was == null || was.squaredDistanceTo(body.getPos()) > 4.0D) {
					this.rested.put(member.id(), body.getPos());
					this.restedSince.put(member.id(), tick);
				}
				all.append(String.format(Locale.ROOT, " %s%s@%s still %d to %s%s%s", member.id().toString().substring(0, 4), body.getUuid().equals(party.leaderId()) ? "/leader" : "", body.getBlockPos().toShortString(), tick - this.restedSince.get(member.id()),
						body.getRoamDestination() == null ? "-" : body.getRoamDestination().toShortString(), body.isTouchingWater() ? " wet" : "", body.getTarget() == null ? "" : " after " + body.getTarget().getType().getUntranslatedName()));
			}
			if (tick % 1000 == 0) { CrossedNomad.LOGGER.info("[Soak] PARTY {} {} {} at {},{}:{}", tick - this.since, party.id().toString().substring(0, 4), party.objective(), (int) party.x, (int) party.z, all); }
		}
	}

	private static PopulationCamp plan(PopulationGroup group, BlockPos middle, double work) {
		PopulationCamp camp = new PopulationCamp(group.id(), false, middle.getX(), middle.getZ());
		camp.plan = CampPlan.home(middle.getX() * 31 + middle.getZ(), 12);
		camp.work = work;
		camp.nextPartyAt = Long.MAX_VALUE;
		return camp;
	}

	private PopulationGroup band(BlockPos at, int size) {
		PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), at.getX(), at.getZ(), 0L);
		for (int i = 0; i < size; i++) { PopulationSeeder.add(group, i < 2 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK, this.random); }
		group.leader();
		return group;
	}

	/** Puts one up at once and compares the land before and after. */
	private void stand(ServerWorld world, PopulationDirector director, CampSite.Place place, CampPlan.Shape shape) {
		Map<BlockPos, BlockState> before = new HashMap<>();
		for (BlockPos pos : BlockPos.iterate(place.middle().add(-18, -8, -18), place.middle().add(18, 14, 18))) { before.put(pos.toImmutable(), world.getBlockState(pos)); }
		PopulationGroup owner = band(place.middle(), 1);
		PopulationCamp camp = plan(owner, place.middle(), 1.0D);
		long start = System.nanoTime();
		director.camps.found(camp, owner, place, shape);
		double took = (System.nanoTime() - start) / 1.0E6D;
		int dug = 0;
		int filled = 0;
		int pieces = 0;
		int outside = 0;
		int wanted = 0;
		for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
			BlockPos pos = entry.getKey();
			BlockState old = entry.getValue();
			BlockState now = world.getBlockState(pos);
			if (now == old) { continue; }
			boolean was = !old.getCollisionShape(world, pos).isEmpty() && !old.isIn(BlockTags.LEAVES) && !old.isIn(BlockTags.LOGS);
			if (now.getBlock() instanceof CampPieceBlock) { pieces++; } else if (was && now.isAir()) { dug++; } else if (!was && now.isFullCube(world, pos)) { filled++; }
			if (Math.hypot(pos.getX() - place.middle().getX(), pos.getZ() - place.middle().getZ()) > 16.0D) { outside++; }
		}
		for (CampPlan.Step step : camp.plan.steps()) { wanted += step.pieces().size(); }
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] STOOD %s at %s %s on %s: %d dug, %d filled, %d of %d pieces, %d steps left, %d changed outside, %.1f ms",
				shape, place.middle().toShortString(), place.facing(), world.getBiome(place.middle()).getIdAsString(), dug, filled, pieces, wanted,
				camp.plan.steps().size() - camp.placed.cardinality(), outside, took));
	}

	/** A band with everything it needs, on fresh ground, with the player looking on from 24 blocks away. */
	private void settle(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int x, int z, int tick) {
		BlockPos found = CampSite.find(world, x, z, REACH);
		if (found == null) { return; }
		ConfigManager.get().camps.scavengingEnabled = false;
		ConfigManager.get().camps.buildingDays = 0.1D;
		player.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
		int px = found.getX() + 24;
		player.refreshPositionAndAngles(px + 0.5D, world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, px, found.getZ()) + 4.0D, found.getZ() + 0.5D, 90.0F, 10.0F);
		player.setNoGravity(true);
		world.getChunkManager().updatePosition(player);
		this.crew = band(found, 9);
		this.camp = plan(this.crew, found, 0.0D);
		director.state().add(this.crew);
		director.state().camps.add(this.camp);
		this.crew.assign(GroupObjective.REST, found.getX(), found.getZ(), Long.MAX_VALUE);
		director.engine().economy().receive(this.crew, 60.0D, 40.0D, Flow.BROUGHT);
		director.camps.found(this.camp, this.crew, new CampSite.Place(found, Direction.SOUTH), CampPlan.Shape.OPEN);
		this.since = tick;
		CrossedNomad.LOGGER.info("[Soak] a band of 9 begins at {}", found.toShortString());
	}

	private void watch(PopulationDirector director, int tick) {
		int bodies = 0;
		this.last.keySet().removeIf(id -> this.crew.member(id) == null);
		for (PopulationMember member : this.crew.members()) {
			Crossed body = director.body(member.id());
			// Whoever comes back from somewhere has not jumped there.
			if (body == null || body.isRemoved()) {
				this.last.remove(member.id());
				continue;
			}
			bodies++;
			this.doings.add(body.getCampActivity());
			if (tick % 20 == 0) {
				// Whoever sits or sleeps between the logs gets out when they get up.
				boolean stuck = body.getCampActivity() == com.branrod.crossednomad.camp.CampActivity.NONE && body.isOnGround() && this.camp.distanceSquared(body.getX(), body.getZ()) < 81.0D && Math.abs(body.getY() - this.camp.y) < 4.0D && !director.camps.free(body);
				if (stuck && this.shutIn.getOrDefault(body.getUuid(), 0) == 180) { CrossedNomad.LOGGER.info("[Soak] BUILDING shut in: {} at {} of the camp, {}", body.getUuid(), body.getBlockPos().subtract(this.camp.middle()).toShortString(), director.campBusiness(body)); }
				if (stuck) { this.longestShutIn = Math.max(this.longestShutIn, this.shutIn.merge(body.getUuid(), 20, Integer::sum)); } else { this.shutIn.remove(body.getUuid()); }
			}
			String business = director.campBusiness(body);
			this.spent.merge(business.startsWith("DIG on") || business.startsWith("BUILD on") ? "to work" : business.startsWith("FETCH on") ? "to the heap" : business.startsWith("DIG") || business.startsWith("BUILD") ? "at work"
					: business.startsWith("FETCH") ? "fetching" : this.camp.distanceSquared(body.getX(), body.getZ()) > 400.0D || Math.abs(body.getY() - this.camp.y) > 5.0D ? "off the site" : "idle", 1, Integer::sum);
			var was = this.last.put(body.getUuid(), body.getPos());
			if (was != null && was.squaredDistanceTo(body.getPos()) > 2.25D) {
				this.jumps++;
				CrossedNomad.LOGGER.info("[Soak] PEOPLE somebody moved from {} to {}, {} ticks old, riding {}, hurt {}", was, body.getPos(), body.age, body.hasVehicle(), body.hurtTime);
			}
		}
		int standing = this.camp.placed.cardinality();
		if (tick % 1000 == 0 || this.camp.stage() == null && this.steps != standing) {
			CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] BUILDING after %d ticks: %d of %d steps, at %s, %d bodies of %d, supplies %.1f, labour %.3f, jumps %d",
					tick - this.since, standing, this.camp.plan.steps().size(), this.camp.stage(), bodies, this.crew.size(), this.camp.supplies, this.camp.labour, this.jumps));
		}
		if (tick % 1000 == 0) {
			CrossedNomad.LOGGER.info("[Soak] BUILDING time spent since then: {}, longest without a way out {}", this.spent, this.longestShutIn);
			this.spent.clear();
		}
		if (tick % 500 == 0) {
			StringBuilder all = new StringBuilder();
			for (PopulationMember member : this.crew.members()) {
				Crossed body = director.body(member.id());
				if (body == null) { continue; }
				all.append(String.format(Locale.ROOT, " %s%s%s%s@%.0f,%.0f,%.0f", body.getCampActivity() == com.branrod.crossednomad.camp.CampActivity.NONE ? "(" + director.campBusiness(body) + ")" : body.getCampActivity(), body.getCampRole().disturbed() ? "/wary" : "", body.getCampRole().alarmed() ? "/alarmed" : "", body.getTarget() != null ? "/after " + body.getTarget().getType().getUntranslatedName() : body.getUuid().equals(this.crew.leaderId()) ? "/leader" : "",
						body.getX() - this.camp.x, body.getY() - this.camp.y, body.getZ() - this.camp.z));
			}
			CrossedNomad.LOGGER.info("[Soak] PEOPLE {} time {} {}{}", tick - this.since, this.time, this.crew.objective(), all);
		}
		this.steps = standing;
	}
}
