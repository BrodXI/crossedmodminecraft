package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.CrossedFireLane;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;

import net.minecraft.block.CampfireBlock;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;

/**
 * Every kind of settlement on natural land, one after another, with the command that a player would use: whether it stands,
 * how they live there, and what becomes of a survivor who is suddenly at their fire, then behind the camp, and then runs.
 * {@code -Psoak=tiers}. With {@code -Psoak=tiers-build} they put each of them up with their own hands instead. With
 * {@code -Psoak=tiers-far} the survivor runs on until the camp is out of everybody's sight, where its people are only
 * records, and walks back later: they have to be at home then, all of them. {@code -Psoak.from=N -Psoak.at=x,z} is only
 * the Nth kind (0 is the first), with the survivor looking from there, over and over.
 *
 * <p>Nobody is told whom to go after. The survivor is a script that cannot be killed, so the blows are counted and not what
 * they would have done.</p>
 */
final class TierSoak {
	private record Kind(String name, int size, CrossedArchetype leader) {
	}

	private static final List<Kind> KINDS = List.of(new Kind("scattered", 4, CrossedArchetype.SCATTERED), new Kind("pack", 8, CrossedArchetype.PACK),
			new Kind("base", 8, CrossedArchetype.HUNTER), new Kind("holdfast", 5, CrossedArchetype.NAMED_CREW), new Kind("stronghold", 9, CrossedArchetype.NAMED_CREW));

	private enum Stage {
		LIVING(1200), INSIDE(800), BEHIND(800), RUNNING(480), AFTERWARDS(3600), COMING(480), BACK(1200), BUILDING(26000);

		final int ticks;

		Stage(int ticks) { this.ticks = ticks; }
	}

	private static final int PLACES = 40;
	/** As fast as somebody sprints. */
	private static final double SPRINT = 0.28D;

	private final boolean building = System.getProperty("crossed.soak", "").contains("build");
	private final boolean far = System.getProperty("crossed.soak", "").contains("far");
	private final SplittableRandom random = new SplittableRandom(29L);
	/** Only this place, if one is given: x and z. */
	private final int[] only = Arrays.stream(System.getProperty("crossed.soak.at", "").split(",")).filter(part -> !part.isBlank()).mapToInt(Integer::parseInt).toArray();
	private int kind = Math.max(0, Integer.getInteger("crossed.soak.from", -1));
	private int tried;
	private BlockPos place;
	private int since;
	private Stage stage;
	private PopulationCamp camp;
	private Set<UUID> people = Set.of();
	private Vec3d away = Vec3d.ZERO;
	/** Who has been after them, who has got to them, and who has touched the fire, in this stage. */
	private final Set<UUID> after = new HashSet<>();
	private final Set<UUID> close = new HashSet<>();
	private final Map<UUID, Integer> burned = new TreeMap<>();
	private final Map<String, Integer> doing = new TreeMap<>();
	private final List<Long> times = new ArrayList<>();
	private int blows;

	/** Somebody of theirs has struck at the survivor. */
	void struck(Crossed by) { if (this.people.contains(by.getUuid())) { this.blows++; } }

	/** One tick. Returns false when all of it is done. */
	boolean tick(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int tick, long took) {
		if (tick < 200) { return true; }
		if (this.kind >= KINDS.size()) { return false; }
		if (this.camp == null) {
			look(world, director, player, tick);
			return true;
		}
		if (tick - this.since > 20) { this.times.add(took); }
		observe(world, director, player);
		int now = tick - this.since;
		if (this.stage == Stage.RUNNING || this.stage == Stage.COMING) {
			Vec3d next = player.getPos().add(this.away.multiply(this.stage == Stage.RUNNING ? SPRINT : -SPRINT));
			stand(world, player, next.x, next.z);
		}
		if (this.stage == Stage.BUILDING) {
			if (now % 2000 == 0) { say(director, player, now, String.format(Locale.ROOT, "%d of %d steps, at the %s", this.camp.placed.cardinality(), this.camp.plan.steps().size(), this.camp.stage())); }
			if (this.camp.stage() == null && this.camp.finished()) {
				say(director, player, now, "FINISHED, missing " + missing(world));
				next(player);
				return true;
			}
		}
		if (this.stage == Stage.AFTERWARDS && now % 600 == 0 && now < this.stage.ticks) { say(director, player, now, "so far"); }
		// Another 134 blocks: 268 from where they last had hold of them.
		if (now < (this.far && this.stage == Stage.RUNNING ? 2 * this.stage.ticks : this.stage.ticks)) { return true; }
		say(director, player, now, this.stage == Stage.BUILDING ? "NOT FINISHED, missing " + missing(world) : this.stage == Stage.LIVING || this.stage == Stage.AFTERWARDS ? "END, missing " + missing(world) : "END");
		switch (this.stage) {
			case LIVING -> {
				Blueprint print = this.camp.blueprint();
				CampPlan.Column free = print.yard().stream().filter(at -> print.expected(new BlockPos(at.x(), 0, at.z())) == null && print.expected(new BlockPos(at.x(), 1, at.z())) == null && fire(print, at) > 2.0D)
						.min(Comparator.comparingDouble(at -> fire(print, at))).orElseThrow();
				Vec3d there = CampLayout.turn(free.x() + 0.5D, 0.0D, free.z() + 0.5D, this.camp.facing).add(Vec3d.of(this.camp.middle()));
				player.changeGameMode(GameMode.SURVIVAL);
				player.setNoGravity(false);
				player.refreshPositionAndAngles(there.x, there.y, there.z, 0.0F, 0.0F);
				world.getChunkManager().updatePosition(player);
				begin(Stage.INSIDE, tick);
			}
			case INSIDE -> {
				Blueprint print = this.camp.blueprint();
				Vec3d front = print.fronts().get(0);
				Vec3d rear = print.around(Math.atan2(front.z, front.x) + Math.PI);
				Vec3d back = CampLayout.turn(rear.x, 0.0D, rear.z, this.camp.facing);
				stand(world, player, this.camp.x + back.x, this.camp.z + back.z);
				this.away = new Vec3d(back.x, 0.0D, back.z).normalize();
				begin(Stage.BEHIND, tick);
			}
			case BEHIND -> begin(Stage.RUNNING, tick);
			case RUNNING -> begin(Stage.AFTERWARDS, tick);
			case AFTERWARDS -> { if (this.far) { begin(Stage.COMING, tick); } else { next(player); } }
			case COMING -> begin(Stage.BACK, tick);
			case BACK, BUILDING -> next(player);
		}
		return true;
	}

	private static double fire(Blueprint print, CampPlan.Column at) { return Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ()); }

	private void begin(Stage stage, int tick) {
		this.stage = stage;
		this.since = tick;
		this.after.clear();
		this.close.clear();
		this.burned.clear();
		this.doing.clear();
		this.times.clear();
		this.blows = 0;
	}

	private void next(ServerPlayerEntity player) {
		player.changeGameMode(GameMode.CREATIVE);
		if (this.only.length == 0) { this.kind++; }
		this.tried = 0;
		this.camp = null;
		this.place = null;
		this.people = Set.of();
	}

	/** Somewhere new, until there is room for one. */
	private void look(ServerWorld world, PopulationDirector director, ServerPlayerEntity player, int tick) {
		Kind kind = KINDS.get(this.kind);
		if (this.place == null) {
			if (this.tried++ == PLACES) {
				CrossedNomad.LOGGER.info("[Soak] TIER {} NO ROOM at {} places", kind.name(), PLACES);
				next(player);
				return;
			}
			this.place = this.only.length == 0 ? even(world) : new BlockPos(this.only[0], 0, this.only[1]);
			player.changeGameMode(GameMode.CREATIVE);
			player.setNoGravity(true);
			stand(world, player, this.place.getX() + 0.5D, this.place.getZ() + 0.5D);
			this.since = tick;
			return;
		}
		// The land has to be there first, as it would be around somebody who walks up to it.
		for (int way = 0; way < 12; way++) {
			BlockPos edge = this.place.add((int) (Math.cos(way * 0.5236D) * 100.0D), 0, (int) (Math.sin(way * 0.5236D) * 100.0D));
			if (!world.shouldTickEntity(edge)) { return; }
		}
		BlockPos middle = director.settleInFrontOf(player, kind.size(), this.building, kind.leader());
		if (middle == null) {
			this.place = null;
			return;
		}
		this.camp = director.state().camps().stream().filter(camp -> camp.middle().equals(middle)).findFirst().orElseThrow();
		this.camp.nextPartyAt = Long.MAX_VALUE;
		PopulationGroup group = director.state().group(this.camp.owner);
		this.people = new HashSet<>();
		group.members().forEach(member -> this.people.add(member.id()));
		begin(this.building ? Stage.BUILDING : Stage.LIVING, tick);
		CrossedNomad.LOGGER.info("[Soak] TIER {} {} with {} at {} after {} places on {}, facing {}, {} of them there, missing {}", kind.name(), this.camp.plan.design(), kind.size(), middle.toShortString(),
				this.tried, world.getBiome(middle).getIdAsString(), this.camp.facing, this.people.stream().filter(id -> director.body(id) != null).count(), this.building ? "all of it" : missing(world));
	}

	/**
	 * Somewhere from which the land ahead looks dry and even, going by the generator alone: making land only to find it
	 * under water took most of a run. Whether they can really settle there is still up to the game.
	 */
	private BlockPos even(ServerWorld world) {
		var generator = world.getChunkManager().getChunkGenerator();
		var noise = world.getChunkManager().getNoiseConfig();
		BlockPos at = null;
		for (int attempt = 0; attempt < 400; attempt++) {
			at = world.getSpawnPos().add(this.random.nextInt(-4000, 4000), 0, this.random.nextInt(-4000, 4000));
			int least = Integer.MAX_VALUE;
			int most = Integer.MIN_VALUE;
			for (int i = 0; i < 17 && most - least <= 3 || i == 0; i++) {
				double out = i == 0 ? 0.0D : i % 2 == 0 ? 24.0D : 12.0D;
				int x = at.getX() + (int) (Math.cos(i * Math.PI / 8.0D) * out);
				int z = at.getZ() + 48 + (int) (Math.sin(i * Math.PI / 8.0D) * out);
				int floor = generator.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, world, noise);
				least = Math.min(least, floor);
				most = Math.max(most, generator.getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, world, noise));
			}
			if (most - least <= 3) { return at; }
		}
		return at;
	}

	/** How many blocks of the plan are not there, and the first few of them. */
	private String missing(ServerWorld world) {
		List<String> missing = new ArrayList<>();
		for (CampPlan.Step step : this.camp.plan.steps()) {
			for (BuildPiece piece : step.pieces()) {
				for (BuildPiece.Cell cell : piece.cells(this.camp.facing)) {
					var there = world.getBlockState(this.camp.middle().add(CampLayout.turn(cell.at(), this.camp.facing)));
					if (!there.isOf(cell.state().getBlock())) { missing.add(step.part() + " " + cell.state().getBlock().getTranslationKey() + " is " + there.getBlock().getTranslationKey()); }
				}
			}
		}
		return missing.size() + " " + missing.subList(0, Math.min(4, missing.size()));
	}

	private static void stand(ServerWorld world, ServerPlayerEntity player, double x, double z) {
		world.getChunk(MathHelper.floor(x) >> 4, MathHelper.floor(z) >> 4);
		player.refreshPositionAndAngles(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, MathHelper.floor(x), MathHelper.floor(z)), z, player.getYaw(), 0.0F);
		world.getChunkManager().updatePosition(player);
	}

	private void observe(ServerWorld world, PopulationDirector director, ServerPlayerEntity player) {
		for (UUID id : this.people) {
			Crossed body = director.body(id);
			if (body == null || !body.isAlive()) { continue; }
			if (body.getTarget() == player) { this.after.add(id); }
			if (!player.isCreative() && Math.abs(body.getY() - player.getY()) < 1.5D && Math.hypot(body.getX() - player.getX(), body.getZ() - player.getZ()) < 2.5D && body.canSee(player)) { this.close.add(id); }
			Box box = body.getBoundingBox().contract(1.0E-7D);
			for (BlockPos at : BlockPos.iterate(BlockPos.ofFloored(box.minX, box.minY, box.minZ), BlockPos.ofFloored(box.maxX, box.minY, box.maxZ))) {
				if (CampfireBlock.isLitCampfire(world.getBlockState(at))) {
					this.burned.merge(id, 1, Integer::sum);
					break;
				}
			}
			this.doing.merge(body.getCampActivity().name(), 1, Integer::sum);
		}
	}

	private void say(PopulationDirector director, ServerPlayerEntity player, int now, String what) {
		int alive = 0;
		int bodies = 0;
		int home = 0;
		int chasing = 0;
		StringBuilder where = new StringBuilder();
		for (UUID id : this.people) {
			if (director.state().groupOf(id) == null) { continue; }
			alive++;
			Crossed body = director.body(id);
			if (body == null) { continue; }
			bodies++;
			if (this.camp.grounds(body.getX(), body.getZ())) { home++; }
			if (body.getTarget() == player) { chasing++; }
			where.append(String.format(Locale.ROOT, " %s:%d/%.0f%s%s", body.getArchetype().name().charAt(0), this.camp.depth(body.getX(), body.getZ()), body.distanceTo(player), body.getTarget() == player ? "!" : "", this.close.contains(id) ? "+" : ""));
		}
		long[] sorted = this.times.stream().mapToLong(Long::longValue).sorted().toArray();
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] TIER %s %s %d %s: alive %d/%d, bodies %d, on their ground %d, after the survivor now %d and ever %d, got to them %d, blows %d, ticks in the fire %s, tick mean %.2f p95 %.2f p99 %.2f worst %.1f ms | walls/distance%s | %s",
				KINDS.get(this.kind).name(), this.stage, now, what, alive, this.people.size(), bodies, home, chasing, this.after.size(), this.close.size(), this.blows, this.burned.values(),
				Arrays.stream(sorted).average().orElse(0.0D) / 1.0E6D, at(sorted, 0.95D), at(sorted, 0.99D), at(sorted, 1.0D), where, this.doing));
		if (this.stage != Stage.AFTERWARDS) { return; }
		// Whoever is not on the way home by now: what keeps them.
		var level = player.getServerWorld();
		CrossedNomad.LOGGER.info("[Soak] TIER   survivor at {} on {} in {}", player.getPos(), level.getBlockState(player.getBlockPos().down()).getBlock().getTranslationKey(), level.getBlockState(player.getBlockPos()).getBlock().getTranslationKey());
		for (UUID id : this.people) {
			Crossed body = director.body(id);
			if (body == null || this.camp.grounds(body.getX(), body.getZ())) { continue; }
			var group = director.state().groupOf(id);
			CrossedNomad.LOGGER.info("[Soak] TIER   {} at {} on {} {} target {} sees {} idle {} leader {} group {} foraging {} | {}", body.getArchetype(), body.getPos(),
					level.getBlockState(body.getBlockPos().down()).getBlock().getTranslationKey(), body.isTouchingWater() ? "in water" : "", body.getTarget() == null ? "none" : body.getTarget() == player ? "survivor" : body.getTarget().getType().toString(),
					body.canSee(player), body.getNavigation().isIdle(), id.equals(group.leaderId()), group.objective(), group.foraging(), body.getTerrainDebugSummary());
			if (body.getTarget() == player && body.shouldUseRangedAttack(player)) {
				// Those with a bow or crossbow: whether somebody is in their way, and what way in they would have.
				var stand = CrossedFireLane.findClearStand(body, player).orElse(null);
				var aside = stand == null ? null : CrossedNaturalPathProbe.findFreshPathTo(body, stand, 0);
				var in = CrossedNaturalPathProbe.findFreshPathTo(body, player.getBlockPos(), 2);
				CrossedNomad.LOGGER.info("[Soak] TIER     shots left {}, clear {} at risk {}, held for {}, a better place {} {}, the way in {}, ranged role {}", body.getRangedShotsRemaining(), CrossedFireLane.isClear(body, player), CrossedFireLane.risk(body, player), body.getHeldFireTicks(player),
						stand, way(aside), way(in), body.isDedicatedRangedRole());
			}
		}
	}

	private static String way(net.minecraft.entity.ai.pathing.Path path) { return path == null ? "none" : path.getLength() + " steps" + (path.reachesTarget() ? "" : ", not all the way"); }

	private static double at(long[] sorted, double share) { return sorted.length == 0 ? 0.0D : sorted[Math.min(sorted.length - 1, (int) (share * sorted.length))] / 1.0E6D; }
}
