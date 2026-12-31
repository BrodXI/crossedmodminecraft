package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampCrateBlockEntity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampRole;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.camp.CampSpots;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.entity.NamedCrewNames;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.MarkDesign;
import com.branrod.crossednomad.settlement.EncampmentStay;
import com.branrod.crossednomad.settlement.Settlement;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.BlockSpec;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.structure.block.CotBlock;
import com.branrod.crossednomad.structure.block.LogSeatEntity;
import com.branrod.crossednomad.structure.block.StructureFurniture;
import com.branrod.crossednomad.structure.block.TallyBoardBlock;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

/**
 * What goes on in a camp that somebody might be looking at. Everybody has an errand of their own: go there, do that for a
 * while, think of something else. It only ever says where to be; the ordinary traversal goal does the walking.
 */
final class CampLife {
	private static final double RADIUS = 30.0D;
	private static final double CLOSE = 0.81D;
	private static final int WALK_LIMIT = 500;
	/** Whoever cannot get to the work by then keeps others from it. */
	private static final int WORK_WALK_LIMIT = 260;
	private static final int BUILD_RETRY = 300;
	private static final int BUILD_ATTEMPTS = 8;
	private static final int SEARCH_REACH = 40;
	private static final double BUILD_DISTANCE = 64.0D;
	private static final Item[] FINDS = {Items.ROTTEN_FLESH, Items.BREAD, Items.BONE, Items.LEATHER, Items.IRON_NUGGET, Items.STRING, Items.POTATO, Items.COAL,
			Items.ARROW, Items.GLASS_BOTTLE, Items.CANDLE, Items.CHICKEN};
	private static final Item[] FOOD = {Items.ROTTEN_FLESH, Items.ROTTEN_FLESH, Items.BEEF, Items.BREAD, Items.BONE, Items.MUTTON};

	/** The ground a group is living on. */
	private record Ground(PopulationCamp camp, Vec3d middle, Direction facing, boolean built, double radius, Halt halt) {
		Ground(PopulationCamp camp, Vec3d middle, Direction facing, boolean built, double radius) { this(camp, middle, facing, built, radius, null); }
	}

	/** Where a band on the road takes a break, and the trunks lying about there. Or a place they have come to and go through. */
	record Halt(Vec3d middle, List<BlockPos> logs, double radius, boolean searching) {
	}

	private static final class Errand {
		CampActivity activity;
		CampPosture posture;
		ActivitySpot spot;
		Vec3d place;
		Vec3d look;
		/** Open ground from which the place itself is a step away. */
		BlockPos stand;
		boolean doing;
		long since;
		long until;
		long nextNoise;
		Crossed partner;
		int legs;
		/** What they are putting up, how far they got at the last look, and how many looks ago that was. */
		CampPlan.Step step;
		int reached;
		int stuck;
		/** Where they were at the last look, and how many looks ago they got there. */
		Vec3d seen;
		int still;
	}

	private final ServerWorld world;
	private final PopulationState state;
	private final PopulationEngine engine;
	private final Supplier<CrossedNomadConfig> config;
	private final Map<UUID, Errand> errands = new HashMap<>();
	private final Map<UUID, CampActivity> last = new HashMap<>();
	private final Map<PopulationCamp, Long> nextBuild = new HashMap<>();
	/** Who has material in hand for which step, on the way there. */
	private final Map<UUID, CampPlan.Step> loads = new HashMap<>();
	/** How many more steps somebody can go on with before they need new material. */
	private final Map<UUID, Integer> stock = new HashMap<>();
	private static final int LOAD = 4;
	/** How often a step could not be got at. */
	final Map<UUID, Map<Integer, Integer>> failures = new HashMap<>();
	private static final int HOPELESS = 8;
	/** Until when nobody tries a step again that could not be got at. */
	final Map<UUID, Map<Integer, Long>> later = new HashMap<>();
	/** Places to work from that somebody has set out for in vain, and until when nobody tries them again. */
	private final Map<BlockPos, Long> vain = new HashMap<>();
	private static final long VAIN = 6000L;
	private long nextNoise;

	CampLife(ServerWorld world, PopulationState state, PopulationEngine engine, Supplier<CrossedNomadConfig> config) {
		this.world = world;
		this.state = state;
		this.engine = engine;
		this.config = config;
	}

	private Random random() { return this.world.getRandom(); }

	// ---------------------------------------------------------------- the place itself

	/** A camp that ought to stand here, and whose people should not turn up before it does. */
	boolean pending(PopulationCamp camp) {
		return camp != null && !camp.built && this.config.get().camps.structuresEnabled && camp.refused < BUILD_ATTEMPTS;
	}

	/**
	 * Work that was done while nobody was near and is not to be seen yet. People do not turn up before there has been a
	 * chance to show it; if somebody is looking by then, those who live there put it up by hand.
	 */
	boolean behind(PopulationCamp camp) {
		return camp != null && camp.built && camp.plan != null && !this.nextBuild.containsKey(camp) && camp.credit() >= smallest(camp);
	}

	/** A phase that nobody has seen the beginning of is shown when it is done. One that is under way goes on step by step. */
	private static double smallest(PopulationCamp camp) {
		for (CampPlan.Step step : camp.plan.steps()) {
			if (camp.placed.get(step.id()) || camp.begun.containsKey(step.id())) { continue; }
			return (camp.started(step.part()) ? step.share() : camp.share(step.part())) - 1.0E-9D;
		}
		return Double.MAX_VALUE;
	}

	/** Puts up at most one camp, out of everybody's sight, and lets the fires of deserted ones go out. */
	void raise(PopulationDirector director, long now) {
		this.nextBuild.entrySet().removeIf(entry -> !this.state.camps.contains(entry.getKey()) || entry.getKey().built && entry.getValue() <= now);
		for (PopulationCamp camp : List.copyOf(this.state.camps)) {
			boolean near = CrossedNavigationHelper.isTerrainLoaded(this.world, (int) camp.x >> 4, (int) camp.z >> 4);
			if (near && behind(camp) && this.config.get().camps.structuresEnabled) {
				this.nextBuild.put(camp, now + BUILD_RETRY);
				if (wholeSiteLoaded(camp.middle(), camp.reach()) && hidden(camp.middle(), camp.reach())) {
					catchUp(camp);
					return;
				}
			}
			if (camp.abandoned) {
				if (camp.built && near && this.random().nextInt(40) == 0) { CampSite.lightFire(this.world, camp.place(), camp.blueprint(), false); }
				continue;
			}
			if (!pending(camp) || this.nextBuild.getOrDefault(camp, 0L) > now || !near) { continue; }
			PopulationGroup owner = this.state.group(camp.owner);
			if (owner == null) { continue; }
			this.nextBuild.put(camp, now + BUILD_RETRY);
			CampSite.Place place = camp.plan != null && camp.plan.hides() && this.engine.secretive(camp) ? CampSite.findHillside(this.world, (int) camp.x, (int) camp.z, SEARCH_REACH) : null;
			boolean hillside = place != null;
			if (!hillside) {
				if (camp.plan == null) { whole(camp, owner); }
				BlockPos level = CampSite.find(this.world, (int) camp.x, (int) camp.z, SEARCH_REACH, camp.plan.in(CampPlan.Shape.OPEN).blueprint().reach());
				place = level == null ? null : new CampSite.Place(level, CampSite.facing(this.world, level, camp.plan.in(CampPlan.Shape.OPEN).blueprint(), this.random().nextInt(4)));
			}
			if (place == null) {
				// Not here. A little farther on, then.
				if (++camp.refused < BUILD_ATTEMPTS) {
					makeDo(camp);
					camp.x += this.random().nextBetween(-40, 40);
					camp.z += this.random().nextBetween(-40, 40);
				}
				this.state.markDirty();
				continue;
			}
			if (!hidden(place.middle(), camp.reach()) || !director.clearOut(place.middle(), camp.reach() + 3.0D)) { continue; }
			found(camp, owner, place, hillside ? CampPlan.Shape.HILLSIDE : CampPlan.Shape.OPEN);
			return;
		}
	}

	/** After a few vain looks around they settle for less, and in the end for what everybody has. */
	private static void makeDo(PopulationCamp camp) {
		CampPlan less = camp.refused % 3 != 0 || camp.siege || camp.plan == null ? null : camp.plan.smaller();
		if (less == null) { return; }
		// What they have worked for is still theirs, but never more than makes whole phases.
		double done = camp.work / camp.plan.total();
		camp.plan = less;
		camp.work = done * less.total();
		camp.roundToPhase();
	}

	private boolean wholeSiteLoaded(BlockPos middle, int reach) {
		int out = reach + 3;
		for (int cx = middle.getX() - out >> 4; cx <= middle.getX() + out >> 4; cx++) {
			for (int cz = middle.getZ() - out >> 4; cz <= middle.getZ() + out >> 4; cz++) { if (!this.world.isChunkLoaded(ChunkPos.toLong(cx, cz))) { return false; } }
		}
		return true;
	}

	/** Marks out the site of a camp that is built bit by bit, with as much of it as they have managed so far. */
	void found(PopulationCamp camp, PopulationGroup owner, CampSite.Place place, CampPlan.Shape shape) {
		camp.plan = camp.plan.in(shape);
		camp.work = Math.min(camp.work, camp.plan.total());
		camp.ground = CampSite.markOut(this.world, place, camp.plan.blueprint());
		camp.x = place.middle().getX();
		camp.y = place.middle().getY();
		camp.z = place.middle().getZ();
		camp.facing = place.facing();
		camp.built = true;
		if (camp.has(CampPlan.Part.STORES) && (!this.engine.economy().enabled() || camp.supplies >= 1.0D)) { camp.hauls = Math.max(camp.hauls, this.random().nextInt(3)); }
		if (!camp.siege) {
			owner.x = camp.x;
			owner.z = camp.z;
		}
		this.engine.moveIn(owner, camp);
		catchUp(camp);
	}

	/** Shows whatever has been worked for, a step at a time and never more than that. */
	private void catchUp(PopulationCamp camp) {
		double credit = camp.credit();
		List<CampPlan.Step> open = new ArrayList<>();
		for (CampPlan.Step step : camp.plan.steps()) {
			if (camp.placed.get(step.id())) { continue; }
			// Something of an earlier phase had to wait, and so does the next phase.
			if (!open.isEmpty() && open.get(0).part() != step.part()) { break; }
			if (open.stream().anyMatch(step::hangsOn)) {
				open.add(step);
				continue;
			}
			Integer begun = camp.begun.get(step.id());
			if (begun == null) {
				if (credit < (camp.started(step.part()) ? step.share() : camp.share(step.part())) - 1.0E-9D) { break; }
				credit -= step.share();
			} else if (this.errands.values().stream().anyMatch(errand -> errand.step == step)) {
				open.add(step);
				continue;
			}
			boolean all = true;
			for (int cell = begun == null ? 0 : begun; cell < step.cells(); cell++) {
				// The ground of one column takes as long as it takes.
				CampSite.Result result;
				do { result = put(camp, step, cell, false); } while (result == CampSite.Result.MORE);
				all &= result != CampSite.Result.OCCUPIED;
			}
			// Somebody stands there. It is paid for, so it is put up by hand or the next time.
			if (all) { stands(camp, step, false); } else { open.add(step); }
		}
		lift(camp.middle(), camp.reach());
		this.state.markDirty();
	}

	private CampSite.Result put(PopulationCamp camp, CampPlan.Step step, int cell, boolean seen) {
		return switch (step.part()) {
			case GROUND -> CampSite.level(this.world, camp.place(), camp.blueprint(), step.columns().get(cell), camp.ground, seen ? 2 : 64, seen);
			case SCREEN -> CampSite.plantScreen(this.world, camp.place(), camp.blueprint(), step.columns().get(cell), seen);
			default -> CampSite.put(this.world, camp.place(), camp.blueprint(), step.pieces().get(cell), seen);
		};
	}

	private void stands(PopulationCamp camp, CampPlan.Step step, boolean seen) {
		camp.begun.remove(step.id());
		camp.placed.set(step.id());
		if (this.failures.containsKey(camp.owner)) { this.failures.get(camp.owner).remove(step.id()); }
		if (camp.has(CampPlan.Part.GROUND)) { camp.ground = new byte[0]; }
		if (step.part() == CampPlan.Part.FENCE && camp.has(CampPlan.Part.FENCE)) { CampSite.plantStakes(this.world, camp.place(), camp.blueprint()); }
		if (step.part() == CampPlan.Part.RAMPART && camp.has(CampPlan.Part.RAMPART)) { sign(camp); }
		this.state.markDirty();
	}

	/** The first thing one sees behind the gate is whose it is. */
	private void sign(PopulationCamp camp) {
		Blueprint.Sign sign = camp.blueprint().sign();
		PopulationGroup owner = this.state.group(camp.owner);
		if (sign == null || owner == null) { return; }
		MarkDesign theirs = owner.crew() ? MarkDesign.signature(NamedCrewNames.family(owner.signature())) : null;
		MarkDesign design = theirs == null ? MarkDesign.CROSS_CIRCLED_FRENZIED : theirs;
		BlockPos corner = camp.middle().add(CampLayout.turn(sign.corner(), camp.facing));
		Direction face = BlockSpec.rotation(camp.facing).rotate(sign.face());
		if (BaseMarkings.hasRoom(this.world, corner, face, Direction.UP, design)) { BaseMarkings.paint(this.world, corner, face, Direction.UP, design, design.finishes().getFirst()); }
	}

	private boolean hidden(BlockPos middle, int reach) {
		int out = reach - 4;
		for (int dx = -out; dx <= out; dx += out) {
			for (int dz = -out; dz <= out; dz += out) {
				if (!HiddenGround.unseen(this.world, middle.add(dx, 0, dz), BUILD_DISTANCE)) { return false; }
			}
		}
		return HiddenGround.unseen(this.world, middle.up(7), BUILD_DISTANCE);
	}

	/** Nobody builds this one: it is simply there, with everything a camp can have. */
	private void whole(PopulationCamp camp, PopulationGroup owner) {
		camp.plan = owner.settlement().kind().whole((int) (camp.owner.getLeastSignificantBits() * 31L + Math.round(camp.x) * 8191L + Math.round(camp.z)), owner.size(), owner.highestTier());
		camp.work = camp.plan.total();
	}

	void build(PopulationCamp camp, PopulationGroup owner, BlockPos middle) {
		whole(camp, owner);
		found(camp, owner, new CampSite.Place(middle, CampSite.facing(this.world, middle, camp.plan.blueprint(), this.random().nextInt(4))), CampPlan.Shape.OPEN);
	}

	/** Nobody and no animal is left inside something that was put up around them. */
	private void lift(BlockPos middle, int reach) {
		for (Entity animal : this.world.getOtherEntities(null, new Box(middle).expand(reach + 1.0D, 6.0D, reach + 1.0D), entity -> entity instanceof LivingEntity && !(entity instanceof PlayerEntity))) {
			if (this.world.isSpaceEmpty(animal)) { continue; }
			animal.requestTeleport(animal.getX(), this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, animal.getBlockX(), animal.getBlockZ()), animal.getZ());
		}
	}

	// ---------------------------------------------------------------- building it

	private boolean night() { return CampRoutine.night(Math.floorMod(this.world.getTimeOfDay(), PopulationEngine.DAY)); }

	private boolean building(CampActivity activity) { return activity == CampActivity.BUILD || activity == CampActivity.DIG; }

	/** Something to put up, or the way to the material for it. Null when there is nothing they could do now. */
	private Errand work(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body, boolean atOnce) {
		PopulationCamp camp = ground.camp();
		if (camp == null || camp.plan == null || !camp.built || !this.config.get().camps.structuresEnabled) { return null; }
		CampPlan.Step carrying = this.loads.remove(body.getUuid());
		if (carrying != null && !camp.placed.get(carrying.id())) {
			Errand errand = site(ground, body, carrying);
			if (errand != null) {
				body.getCampRole().hold(new ItemStack(material(carrying)));
				return errand;
			}
			put(camp, body, carrying);
		}
		int busy = 0;
		for (Crossed other : company) {
			Errand theirs = this.errands.get(other.getUuid());
			if (other != body && (theirs != null && theirs.step != null || this.loads.containsKey(other.getUuid()))) { busy++; }
		}
		int hands = Math.min(this.config.get().camps.builders, Math.max(1, (2 * company.size() + 2) / 3));
		if (busy >= hands) { return null; }
		// By night most of them have had enough of it.
		if (CampRoutine.night(Math.floorMod(this.world.getTimeOfDay(), PopulationEngine.DAY)) && this.random().nextInt(3) == 0) { return null; }
		CampPlan.Part stage = null;
		List<CampPlan.Step> missing = new ArrayList<>();
		int tried = 0;
		for (CampPlan.Step step : camp.plan.steps()) {
			if (camp.placed.get(step.id())) { continue; }
			// One phase after the other, however often a piece has gone wrong: nobody starts on the fence while the shelter has
			// no roof.
			if (stage == null) { stage = step.part(); }
			if (step.part() != stage || tried == 3) { return null; }
			// The pot waits for the beam it hangs on, whoever is putting that up.
			boolean hangs = missing.stream().anyMatch(step::hangsOn);
			missing.add(step);
			if (hangs) { continue; }
			if (this.later.getOrDefault(camp.owner, Map.of()).getOrDefault(step.id(), 0L) > this.world.getTime()) { continue; }
			if (claimed(step, body)) { continue; }
			if (!this.engine.ready(group, camp, step)) { return null; }
			tried++;
			Errand errand = site(ground, body, step);
			if (errand == null) {
				// Whoever sits in a corner says nothing about the way for the others.
				if (!free(body)) { return null; }
				put(camp, body, step);
				continue;
			}
			if (atOnce || step.part() == CampPlan.Part.GROUND) { return errand; }
			int left = this.stock.getOrDefault(body.getUuid(), 0);
			if (left > 0) {
				this.stock.put(body.getUuid(), left - 1);
				return errand;
			}
			Errand fetch = pile(ground, body);
			if (fetch == null) { return errand; }
			fetch.step = step;
			return fetch;
		}
		return null;
	}

	/** Not now. Somebody may get at it from another side later. */
	private void put(PopulationCamp camp, Crossed body, CampPlan.Step step) {
		Map<Integer, Long> waiting = this.later.computeIfAbsent(camp.owner, ignored -> new HashMap<>());
		waiting.values().removeIf(until -> until <= this.world.getTime());
		waiting.put(step.id(), this.world.getTime() + 100L);
		this.failures.computeIfAbsent(camp.owner, ignored -> new HashMap<>()).merge(step.id(), 1, Integer::sum);
	}

	/** The way there looked open and was not. From somewhere else, then. */
	private void inVain(PopulationCamp camp, Crossed body, Errand errand) {
		if (building(errand.activity)) { this.vain.put(errand.stand, this.world.getTime() + VAIN); }
		put(camp, body, errand.step);
	}

	private boolean claimed(CampPlan.Step step, Crossed except) {
		for (Map.Entry<UUID, Errand> entry : this.errands.entrySet()) {
			if (!entry.getKey().equals(except.getUuid()) && entry.getValue().step == step) { return true; }
		}
		for (Map.Entry<UUID, CampPlan.Step> entry : this.loads.entrySet()) {
			if (!entry.getKey().equals(except.getUuid()) && entry.getValue() == step) { return true; }
		}
		return false;
	}

	/** Open ground within reach of the work, outside of what is going to stand there. */
	private Errand site(Ground ground, Crossed body, CampPlan.Step step) {
		Vec3d middle = CampLayout.turn(step.middleX(), step.middleY(), step.middleZ(), ground.facing()).add(ground.middle());
		java.util.Set<Long> own = new java.util.HashSet<>();
		// All of the shelter, not only this bit of it: whoever works from inside is walled in in the end.
		for (CampPlan.Step beside : step.pieces().isEmpty() ? List.of(step) : ground.camp().blueprint().steps(step.part())) {
			for (BuildPiece piece : beside.pieces()) {
				for (BlockPos cell : piece.covers()) {
					BlockPos at = BlockPos.ofFloored(ground.middle()).add(CampLayout.turn(cell, ground.facing()));
					own.add(ChunkPos.toLong(at.getX(), at.getZ()));
				}
			}
		}
		for (CampPlan.Column column : step.columns()) {
			BlockPos at = BlockPos.ofFloored(ground.middle()).add(CampLayout.turn(new BlockPos(column.x(), 0, column.z()), ground.facing()));
			own.add(ChunkPos.toLong(at.getX(), at.getZ()));
		}
		List<BlockPos> stands = new ArrayList<>();
		this.vain.values().removeIf(until -> until <= this.world.getTime());
		int bx = MathHelper.floor(middle.x);
		int bz = MathHelper.floor(middle.z);
		int failed = ground.camp() == null ? 0 : this.failures.getOrDefault(ground.camp().owner, Map.of()).getOrDefault(step.id(), 0);
		// What has gone wrong again and again is done from farther off, if need be.
		int reach = failed >= HOPELESS ? 9 : 5;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				double out = Math.hypot(dx, dz);
				if (out < 1.0D || out > reach || own.contains(ChunkPos.toLong(bx + dx, bz + dz))) { continue; }
				BlockPos at = anyGround(ground, bx + dx, bz + dz);
				// Not on a seat or a crate: nobody gets a firm footing there.
				if (at != null && !this.vain.containsKey(at) && !furniture(at.down()) && !furniture(at) && !taken(body, Vec3d.ofBottomCenter(at)) && !burns(Vec3d.ofBottomCenter(at))) { stands.add(at); }
			}
		}
		Vec3d here = body.getPos();
		// Near the work, and on the side they come from.
		stands.sort(java.util.Comparator.comparingDouble(at -> Math.abs(Math.sqrt(apart(at, middle)) - 2.2D) + 0.1D * Math.sqrt(apart(at, here))));
		for (int i = 0; i < Math.min(failed >= HOPELESS ? 28 : failed > 0 ? 14 : 4, stands.size()); i++) {
			BlockPos at = stands.get(i);
			if (!reachable(body, at)) { continue; }
			Errand errand = new Errand();
			errand.activity = step.part() == CampPlan.Part.GROUND ? CampActivity.DIG : CampActivity.BUILD;
			errand.posture = CampPosture.STAND;
			errand.step = step;
			errand.stand = at;
			errand.place = Vec3d.ofBottomCenter(at);
			errand.look = new Vec3d(middle.x, Math.max(at.getY() + 0.3D, middle.y), middle.z);
			errand.reached = -1;
			return errand;
		}
		return null;
	}

	/** Like {@link #ground}, but where the land is not level yet, or no longer. */
	private BlockPos anyGround(Ground ground, int x, int z) {
		int y = MathHelper.floor(ground.middle().y);
		boolean level = ground.camp() != null && ground.camp().plan != null && !ground.camp().plan.design().isEmpty() && ground.camp().has(CampPlan.Part.GROUND)
				&& ground.camp().grounds(x + 0.5D, z + 0.5D);
		// Once the floor is level, whatever is higher up is a roof.
		for (int step : level ? new int[] {0} : new int[] {0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5}) {
			BlockPos at = new BlockPos(x, y + step, z);
			if (CrossedNavigationHelper.isValidGroundPos(this.world, at)) { return at; }
		}
		return null;
	}

	private boolean furniture(BlockPos at) {
		var block = this.world.getBlockState(at).getBlock();
		return block instanceof CampPieceBlock || block instanceof StructureFurniture;
	}

	/** Where their things lie: in the crates once there are any, and before that in a heap beside the site. */
	private Errand pile(Ground ground, Crossed body) {
		// The crates stand under the roof, and nobody has any business in there while it is going up.
		if (ground.camp().has(CampPlan.Part.STORES) && ground.camp().has(CampPlan.Part.SHELTER)) {
			Errand errand = errand(ground, body, CampActivity.STASH);
			if (errand != null) {
				errand.activity = CampActivity.FETCH;
				return errand;
			}
		}
		Vec3d heap = CampLayout.turn(ground.camp().blueprint().heap().x, 0.0D, ground.camp().blueprint().heap().z, ground.facing()).add(ground.middle());
		for (int[] beside : new int[][] {{0, 0}, {-1, 0}, {0, -1}, {-2, 0}, {-1, 1}, {1, -1}, {0, 1}}) {
			BlockPos at = anyGround(ground, MathHelper.floor(heap.x) + beside[0], MathHelper.floor(heap.z) + beside[1]);
			if (at == null || taken(body, Vec3d.ofBottomCenter(at)) || !reachable(body, at)) { continue; }
			Errand errand = new Errand();
			errand.activity = CampActivity.FETCH;
			errand.posture = CampPosture.KNEEL;
			errand.stand = at;
			errand.place = Vec3d.ofBottomCenter(at);
			errand.look = heap.add(0.7D, 0.1D, 0.4D);
			return errand;
		}
		return null;
	}

	private static Item material(CampPlan.Step step) {
		if (step.part() == CampPlan.Part.GROUND) { return Items.IRON_SHOVEL; }
		if (step.pieces().isEmpty()) { return Items.OAK_LEAVES; }
		return switch (step.pieces().get(0).material()) {
			case "stone" -> Items.COBBLESTONE;
			case "cloth" -> Items.WHITE_WOOL;
			case "plank", "door" -> Items.OAK_PLANKS;
			default -> Items.OAK_LOG;
		};
	}

	/** Somebody at work puts up a block with every blow, which is more often than anybody else needs looking at. */
	private record Job(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body) {
	}

	private final Map<UUID, Job> jobs = new HashMap<>();

	/** Between two rounds of {@link #live}: whoever is in place goes on with what they are putting up. */
	void hands() {
		for (Job job : List.copyOf(this.jobs.values())) {
			Errand errand = this.errands.get(job.body().getUuid());
			CampRole role = job.body().getCampRole();
			if (job.body().isRemoved() || !job.body().isAlive() || errand == null || !errand.doing || !building(errand.activity) || role.alarmed() || role.failed() || !role.settled() || role.place() == null
					|| !this.state.camps.contains(job.ground().camp())) { continue; }
			if (!labour(job.group(), job.ground(), job.company(), job.body(), errand)) { leaveOff(job.body()); }
		}
		this.jobs.clear();
	}

	/** One look at somebody at work: the next block goes up. Returns false when they are done here, or cannot go on. */
	private boolean labour(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body, Errand errand) {
		PopulationCamp camp = ground.camp();
		CampPlan.Step step = errand.step;
		if (camp == null || camp.plan == null || !camp.plan.parts().contains(step.part()) || !this.engine.begin(group, camp, step)) { return false; }
		int cell = camp.begun.get(step.id());
		CampSite.Result result = cell >= step.cells() ? CampSite.Result.DONE : put(camp, step, cell, true);
		// What has to stay out is no work, and a level patch hardly any. On to the next one.
		int trodden = 0;
		while ((result == CampSite.Result.LEFT_OUT || result == CampSite.Result.TRODDEN && ++trodden < 4) && ++cell < step.cells()) { result = put(camp, step, cell, true); }
		if (result == CampSite.Result.OCCUPIED) {
			if (step.columns().isEmpty()) { makeRoom(camp, step.pieces().get(cell), company, body); }
			camp.begun.put(step.id(), cell);
			if (++errand.stuck < 8) { return true; }
			put(camp, body, step);
			return false;
		}
		errand.stuck = 0;
		if (result != CampSite.Result.MORE) { cell++; }
		this.state.markDirty();
		if (cell < step.cells()) {
			camp.begun.put(step.id(), cell);
			return true;
		}
		stands(camp, step, true);
		return false;
	}

	/** Whoever lounges about where a post is to go is told to. */
	private void makeRoom(PopulationCamp camp, BuildPiece piece, List<Crossed> company, Crossed body) {
		for (Entity entity : CampSite.inTheWay(this.world, camp.place(), piece)) {
			if (!(entity instanceof Crossed other) || other == body || !company.contains(other)) { continue; }
			Errand theirs = this.errands.get(other.getUuid());
			if (theirs != null && theirs.step == null) { leaveOff(other); }
		}
	}

	// ---------------------------------------------------------------- living there

	/** Everybody of a group that has nothing to do but be at home. */
	void live(PopulationGroup group, PopulationCamp camp, List<Crossed> here, long now) {
		Vec3d middle = camp.built ? new Vec3d(camp.x, camp.y, camp.z) : new Vec3d(camp.x, here.get(0).getY(), camp.z);
		live(group, new Ground(camp, middle, camp.facing, camp.built, CampSpots.INSIDE), here, now);
	}

	/** Those who are out poke around wherever they have got to. */
	void pokeAround(PopulationGroup group, Crossed lead, List<Crossed> here, long now) {
		live(group, new Ground(null, new Vec3d(group.targetX(), lead.getY(), group.targetZ()), Direction.SOUTH, false, 10.0D), here, now);
	}

	/** A band on the road, resting for a while. Everybody sees to themselves, and goes on when they feel like it. */
	void takeBreak(PopulationGroup group, Halt halt, List<Crossed> here, long now) {
		live(group, new Ground(null, halt.middle(), Direction.SOUTH, false, halt.radius(), halt), here, now);
	}

	private void live(PopulationGroup group, Ground ground, List<Crossed> here, long now) {
		alert(here);
		spare(ground);
		List<Crossed> company = new ArrayList<>(here);
		Collections.shuffle(company, new java.util.Random(this.random().nextLong()));
		for (Crossed body : company) {
			CampRole role = body.getCampRole();
			role.setResident(true);
			if (role.alarmed()) {
				drop(body);
				body.setRoamDestination(null, 1.0D);
				if (body.getTarget() == null && !role.steppingOut() && burns(body)) { stepOut(body); }
				continue;
			}
			if (body.getMoveControl() instanceof CrossedGroundMoveControl feet && feet.seesLava()) {
				// Whatever they were at, and however comfortable: up, and out of its way.
				drop(body);
				role.disturb(200 + this.random().nextInt(200));
				body.setRoamDestination(null, 1.0D);
				continue;
			}
			if (role.rising() || role.steppingOut()) { continue; }
			Errand errand = this.errands.get(body.getUuid());
			if (errand == null && role.activity() != CampActivity.NONE && role.place() != null) {
				// What they were putting up is written down with the camp; they look for the next thing to do there.
				if (building(role.activity()) || role.activity() == CampActivity.FETCH) { role.finish(); } else { errand = resume(body); }
				if (role.rising()) { continue; }
			}
			if (errand == null && role.aloft()) {
				// Up there without a reason: down first, then think.
				role.finish();
				continue;
			}
			if (errand == null && besideCamp(body) && stepOut(body)) { continue; }
			if (errand != null && stranded(body, errand) && besideCamp(body) && stepOut(body)) {
				drop(body);
				body.setRoamDestination(null, 1.0D);
				continue;
			}
			if (errand == null) { errand = think(group, ground, company, body, now); }
			if (errand != null) { pursue(group, ground, company, body, errand, now); }
		}
		noises(company);
	}

	/** One who has seen something is enough. The others look up one after another, the sleepers last. */
	private void alert(List<Crossed> here) {
		Crossed alarmed = null;
		for (Crossed body : here) {
			if (body.getTarget() instanceof PlayerEntity || body.hurtTime > 0 && body.getAttacker() != null && !(body.getAttacker() instanceof Crossed)) { alarmed = body; }
		}
		if (alarmed == null) { return; }
		for (Crossed body : here) {
			CampRole role = body.getCampRole();
			if (body == alarmed || role.disturbed() || body.squaredDistanceTo(alarmed) > 32.0D * 32.0D) { continue; }
			if (this.random().nextFloat() < (body.getCampActivity() == CampActivity.SLEEP ? 0.3F : 0.6F)) {
				drop(body);
				role.disturb(200 + this.random().nextInt(400));
				LivingEntity cause = alarmed.getTarget() != null ? alarmed.getTarget() : alarmed.getAttacker();
				body.getLookControl().lookAt(cause == null ? alarmed : cause);
			}
		}
	}

	private Errand resume(Crossed body) {
		CampRole role = body.getCampRole();
		Errand errand = new Errand();
		errand.activity = role.activity();
		errand.posture = body.getCampPosture();
		errand.place = role.place();
		errand.look = role.interest();
		errand.stand = body.getBlockPos();
		errand.doing = true;
		errand.since = this.world.getTime();
		errand.until = Math.min(role.until(), this.world.getTime() + errand.activity.longest());
		this.errands.put(body.getUuid(), errand);
		return errand;
	}

	private void drop(Crossed body) {
		Errand errand = this.errands.remove(body.getUuid());
		this.loads.remove(body.getUuid());
		if (errand != null) { this.last.put(body.getUuid(), errand.activity); }
	}

	/** Enough of that. */
	private void leaveOff(Crossed body) {
		drop(body);
		body.setRoamDestination(null, 1.0D);
		body.getCampRole().finish();
	}

	/** This group has something to do elsewhere. */
	void release(Crossed body) {
		if (!body.getCampRole().resident()) { return; }
		if (body.getCampRole().steppingOut()) { return; }
		if (!body.getCampRole().rising()) { leaveOff(body); }
		if (!body.getCampRole().rising() && !(body.getTarget() == null && besideCamp(body) && stepOut(body))) { body.getCampRole().setResident(false); }
	}

	/**
	 * Done with whatever they were at, and to go where they are sent rather than straight to their leader, who may be out
	 * of reach by now. Returns false while they are still getting up or out of a corner.
	 */
	boolean onTheirWay(Crossed body) {
		CampRole role = body.getCampRole();
		role.setResident(true);
		if (this.errands.containsKey(body.getUuid()) || role.activity() != CampActivity.NONE) { leaveOff(body); }
		return !role.rising() && !role.steppingOut() && !(besideCamp(body) && stepOut(body));
	}

	/** For a look behind the scenes: what they are up to, and whether they have got there. */
	String describe(Crossed body) {
		Errand errand = this.errands.get(body.getUuid());
		if (errand == null) { return body.getCampRole().rising() ? "getting up" : "nothing"; }
		return errand.activity + (errand.activity.moves() ? "" : errand.doing ? body.getCampRole().settled() ? "" : " settling" : " on the way " + (this.world.getTime() - errand.since));
	}

	/** Means to walk somewhere and has not moved for a few seconds. Asking for a way out is not cheap, so only now and then. */
	private static boolean stranded(Crossed body, Errand errand) {
		if (errand.doing && !errand.activity.moves()) { return false; }
		if (errand.seen == null || !errand.seen.isInRange(body.getPos(), 0.3D)) {
			errand.seen = body.getPos();
			errand.still = 0;
			return false;
		}
		return ++errand.still % 3 == 0;
	}

	/** How often in a row somebody has tried to get out of a corner. */
	private final Map<UUID, Integer> tries = new HashMap<>();

	void forget(Set<UUID> present) {
		this.errands.keySet().retainAll(present);
		this.last.keySet().retainAll(present);
		this.loads.keySet().retainAll(present);
		this.stock.keySet().retainAll(present);
		this.failures.keySet().removeIf(owner -> this.state.group(owner) == null);
		this.later.keySet().removeIf(owner -> this.state.group(owner) == null);
		this.tries.keySet().retainAll(present);
		this.lost.keySet().retainAll(present);
		this.passages.values().removeIf(passage -> passage.next + 600L < this.world.getTime());
		this.homeEntries.keySet().retainAll(present);
		this.homeEntries.values().removeIf(entry -> entry.used + 200L < this.world.getTime());
	}

	private Errand think(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body, long now) {
		CampRole role = body.getCampRole();
		boolean wary = role.disturbed();
		PopulationCamp camp = ground.camp();
		boolean fire = ground.built() && CampSite.burning(this.world, camp.place(), camp.blueprint());
		if (!wary && ground.built()) {
			Errand chore = null;
			if (!fire && !doing(CampActivity.TEND_FIRE, company)) { chore = errand(ground, body, CampActivity.TEND_FIRE); }
			if (chore == null && camp.hauls > 0 && !doing(CampActivity.STASH, company)) {
				chore = errand(ground, body, CampActivity.STASH);
				if (chore != null) { role.hold(new ItemStack(FINDS[this.random().nextInt(FINDS.length)])); }
			}
			if (chore == null) { chore = work(group, ground, company, body, body.age == 0); }
			if (chore != null) { return take(body, chore); }
		}
		boolean leader = body.getUuid().equals(group.leaderId());
		CampRoutine.Situation now0 = new CampRoutine.Situation(Math.floorMod(this.world.getTimeOfDay(), PopulationEngine.DAY),
				camp == null ? CampRoutine.Mood.EVERYDAY : camp.mood, body.getArchetype(), leader,
				body instanceof NamedCrewCrossedEntity named && named.isBrute(), group.aggression(), company.size(),
				group.warning() != null, wary, fire, this.last.get(body.getUuid()));
		var dice = new java.util.SplittableRandom(this.random().nextLong());
		boolean busy = !CampRoutine.night(now0.hour()) && this.engine.hasWork(group, camp);
		Errand post = wary || camp == null ? null : post(group, ground, company, body, now0, dice);
		if (post != null) { return take(body, post); }
		for (int attempt = 0; attempt < 5; attempt++) {
			CampActivity activity = ground.halt() != null ? ground.halt().searching() ? SEARCHING[dice.nextInt(SEARCHING.length)] : resting(dice, group) : camp == null ? abroad(dice) : CampRoutine.choose(now0, group.settlement(), dice);
			if (activity == CampActivity.SLEEP && busy) { continue; }
			// The fire is for everybody, but never for all of them at once.
			if (FIRESIDE.contains(activity) && company.size() > 2 && company.stream().filter(other -> other != body && atTheFire(other)).count() >= Math.max(2, (int) Math.ceil(0.6D * company.size()))) { continue; }
			if (activity == CampActivity.SIT && fire && dice.nextInt(9) == 0) { activity = CampActivity.TEND_FIRE; }
			if (activity.pairs()) {
				if (pairUp(ground, company, body, activity)) { return this.errands.get(body.getUuid()); }
				continue;
			}
			Errand errand = errand(ground, body, activity);
			if (errand == null) { continue; }
			take(body, errand);
			if (activity == CampActivity.PLAN) { gather(ground, company, body, CampActivity.LISTEN, 3); }
			return errand;
		}
		Errand stroll = errand(ground, body, CampActivity.WANDER);
		return stroll == null ? null : take(body, stroll);
	}

	private static final Set<CampActivity> ON_GUARD = java.util.EnumSet.of(CampActivity.WATCH, CampActivity.LOOKOUT, CampActivity.PATROL);

	/**
	 * In a stronghold somebody mostly keeps an eye open, one of them by day and more by night. Nobody is told to: whoever has
	 * nothing better to do goes, if they feel like it, so now and then there is nobody at all.
	 */
	private Errand post(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body, CampRoutine.Situation now, java.util.SplittableRandom dice) {
		if (group.settlement() != Settlement.STRONGHOLD || !ground.built() || ground.camp().siege || company.size() < 3 || ON_GUARD.contains(now.last()) || dice.nextInt(4) == 0) { return null; }
		int wanted = company.size() / 4 + (CampRoutine.night(now.hour()) || now.planning() ? 1 : 0);
		for (Crossed other : company) {
			Errand errand = this.errands.get(other.getUuid());
			if (other != body && errand != null && ON_GUARD.contains(errand.activity)) { wanted--; }
		}
		if (wanted <= 0) { return null; }
		int roll = dice.nextInt(5);
		CampActivity duty = roll < 2 && !now.brute() ? CampActivity.LOOKOUT : roll < 4 ? CampActivity.WATCH : CampActivity.PATROL;
		Errand errand = errand(ground, body, duty);
		return errand == null && duty == CampActivity.LOOKOUT ? errand(ground, body, CampActivity.WATCH) : errand;
	}

	private static final Set<CampActivity> FIRESIDE = java.util.EnumSet.of(CampActivity.SIT, CampActivity.WARM, CampActivity.EAT);

	private boolean atTheFire(Crossed body) {
		Errand errand = this.errands.get(body.getUuid());
		return errand != null && FIRESIDE.contains(errand.activity);
	}

	private static final CampActivity[] AT_REST = {CampActivity.SIT, CampActivity.SIT, CampActivity.SIT, CampActivity.SIT, CampActivity.EAT, CampActivity.EAT, CampActivity.EAT,
			CampActivity.WANDER, CampActivity.WANDER, CampActivity.STARE, CampActivity.STARE, CampActivity.SLOUCH, CampActivity.SORT, CampActivity.SHARPEN,
			CampActivity.LAUGH, CampActivity.KICK, CampActivity.ARGUE};

	/** They have got where they were going. Everybody goes through another part of it: on their knees, a few steps on, a look round. */
	private static final CampActivity[] SEARCHING = {CampActivity.SORT, CampActivity.SORT, CampActivity.SORT, CampActivity.SORT, CampActivity.WANDER, CampActivity.WANDER,
			CampActivity.WANDER, CampActivity.STARE, CampActivity.STARE, CampActivity.KICK};

	/** Nobody eats what they have not got. */
	private static CampActivity resting(java.util.random.RandomGenerator dice, PopulationGroup group) {
		CampActivity activity = AT_REST[dice.nextInt(AT_REST.length)];
		return activity == CampActivity.EAT && group.food() < GroupEconomy.FOOD_PER_ITEM ? CampActivity.SIT : activity;
	}

	private static CampActivity abroad(java.util.random.RandomGenerator dice) {
		CampActivity[] pastimes = {CampActivity.SORT, CampActivity.SORT, CampActivity.SORT, CampActivity.WANDER, CampActivity.WANDER, CampActivity.STARE,
				CampActivity.EAT, CampActivity.LAUGH, CampActivity.KICK};
		return pastimes[dice.nextInt(pastimes.length)];
	}

	private boolean doing(CampActivity activity, List<Crossed> company) {
		for (Crossed body : company) {
			Errand errand = this.errands.get(body.getUuid());
			if (errand != null && errand.activity == activity) { return true; }
		}
		return false;
	}

	private Errand take(Crossed body, Errand errand) {
		errand.since = this.world.getTime();
		errand.until = this.world.getTime() + CampRoutine.duration(errand.activity, new java.util.SplittableRandom(this.random().nextLong()));
		this.errands.put(body.getUuid(), errand);
		return errand;
	}

	/** Somebody else who can be bothered. */
	private Crossed free(List<Crossed> company, Crossed except) {
		for (Crossed other : company) {
			Errand errand = this.errands.get(other.getUuid());
			CampRole role = other.getCampRole();
			if (other == except || role.disturbed() || role.rising() || role.steppingOut() || other.squaredDistanceTo(except) > 20.0D * 20.0D
					|| errand != null && (errand.partner != null || errand.activity == CampActivity.SLEEP || errand.activity == CampActivity.STASH
							|| errand.activity == CampActivity.PLAN || errand.activity == CampActivity.TEND_FIRE)) { continue; }
			return other;
		}
		return null;
	}

	private boolean pairUp(Ground ground, List<Crossed> company, Crossed body, CampActivity activity) {
		Crossed other = free(company, body);
		if (other == null) { return false; }
		for (int attempt = 0; attempt < 6; attempt++) {
			BlockPos at = open(ground, body, 1.5D, ground.radius());
			if (at == null) { return false; }
			double angle = this.random().nextDouble() * Math.PI * 2.0D;
			double apart = activity == CampActivity.BRAWL ? 0.55D : 0.75D;
			Vec3d side = new Vec3d(Math.cos(angle) * apart, 0.0D, Math.sin(angle) * apart);
			Vec3d middle = Vec3d.ofBottomCenter(at);
			Vec3d one = middle.add(side);
			Vec3d two = middle.subtract(side);
			if (!fits(body, one, false) || !fits(other, two, false)) { continue; }
			if (!found(body, at) || !found(other, at)) { return false; }
			Errand busy = this.errands.get(other.getUuid());
			if (busy != null) { leaveOff(other); }
			Errand first = pair(activity, one, two, at, other);
			Errand second = pair(activity, two, one, at, body);
			take(body, first);
			take(other, second);
			second.until = first.until;
			if (this.random().nextInt(5) < 3) { audience(ground, company, middle, body, other); }
			return true;
		}
		return false;
	}

	private static Errand pair(CampActivity activity, Vec3d place, Vec3d facing, BlockPos stand, Crossed partner) {
		Errand errand = new Errand();
		errand.activity = activity;
		errand.posture = CampPosture.STAND;
		errand.place = place;
		errand.look = facing.add(0.0D, 1.6D, 0.0D);
		errand.stand = stand;
		errand.partner = partner;
		return errand;
	}

	/** Nobody here breaks up a quarrel. Some come to watch. */
	private void audience(Ground ground, List<Crossed> company, Vec3d scene, Crossed one, Crossed two) {
		int watching = 1 + this.random().nextInt(3);
		for (Crossed other : company) {
			if (watching == 0) { return; }
			Errand errand = this.errands.get(other.getUuid());
			if (other == one || other == two || free(List.of(other), one) == null || errand != null && this.random().nextBoolean()) { continue; }
			for (int attempt = 0; attempt < 6; attempt++) {
				double angle = this.random().nextDouble() * Math.PI * 2.0D;
				double out = 2.2D + this.random().nextDouble() * 1.4D;
				BlockPos at = ground(ground, scene.x + Math.cos(angle) * out, scene.z + Math.sin(angle) * out);
				if (at == null || taken(other, Vec3d.ofBottomCenter(at))) { continue; }
				if (!found(other, at)) { break; }
				if (errand != null) { leaveOff(other); }
				Errand watch = new Errand();
				watch.activity = this.random().nextBoolean() ? CampActivity.LAUGH : CampActivity.LISTEN;
				watch.posture = this.random().nextInt(4) == 0 ? CampPosture.SQUAT : CampPosture.STAND;
				watch.place = Vec3d.ofBottomCenter(at);
				watch.stand = at;
				watch.look = scene.add(0.0D, 1.5D, 0.0D);
				take(other, watch);
				watching--;
				break;
			}
		}
	}

	private void gather(Ground ground, List<Crossed> company, Crossed around, CampActivity activity, int most) {
		int wanted = this.random().nextInt(most + 1);
		for (Crossed other : company) {
			if (wanted == 0) { return; }
			if (free(List.of(other), around) == null) { continue; }
			Errand errand = errand(ground, other, activity);
			if (errand == null) { return; }
			if (this.errands.containsKey(other.getUuid())) { leaveOff(other); }
			take(other, errand);
			wanted--;
		}
	}

	// ---------------------------------------------------------------- where

	private Errand errand(Ground ground, Crossed body, CampActivity activity) {
		Errand errand = new Errand();
		errand.activity = activity;
		if (activity.moves()) {
			if (activity == CampActivity.PATROL && (!ground.built() || ground.camp().blueprint().patrol().size() < 3 || !ready(ground.camp(), CampPlan.Part.FENCE))) { return null; }
			errand.posture = CampPosture.STAND;
			return errand;
		}
		if (ground.built()) {
			Blueprint print = ground.camp().blueprint();
			List<ActivitySpot> spots = new ArrayList<>();
			for (ActivitySpot spot : print.spots()) { if (spot.uses().contains(activity)) { spots.add(spot); } }
			Collections.shuffle(spots, new java.util.Random(this.random().nextLong()));
			// A log is better than the ground.
			if (this.random().nextInt(3) > 0) { spots.sort(java.util.Comparator.comparing(spot -> spot.posture() != CampPosture.SEAT)); }
			if (leads(ground.camp(), body)) { spots.sort(java.util.Comparator.comparing(spot -> spot.part() != CampPlan.Part.HALL)); }
			int refused = 0;
			for (ActivitySpot spot : spots) {
				if (theirsAlone(ground.camp(), body, spot) || !ready(ground.camp(), spot.part()) || !inPlace(ground.camp(), print, spot, activity)) { continue; }
				Vec3d place = CampLayout.turn(spot.x(), spot.y(), spot.z(), ground.facing()).add(ground.middle());
				if (!print.grounds(spot.x(), spot.z())) {
					// Outside the ground is as it was.
					BlockPos land = ground(ground, place.x, place.z);
					if (land == null) { continue; }
					place = new Vec3d(place.x, land.getY(), place.z);
				}
				// Looking at every block around a bed costs more than knowing that nobody is going to get there.
				if (this.patience == 0) { return null; }
				if (this.patience > 0 && beyond(body, BlockPos.ofFloored(place))) { continue; }
				if (taken(body, place) || visited(place) || !fits(body, place, spot.y() > 0.0D)) { continue; }
				BlockPos stand = spot.climb() != null ? ladder(ground, body, spot) : beside(body, place, spot.posture() == CampPosture.LIE ? 3.0D : 1.6D);
				if (stand == null) {
					if (++refused == 2) { return null; }
					continue;
				}
				errand.spot = spot;
				errand.place = place;
				errand.stand = stand;
				errand.look = CampLayout.turn(spot.lookX(), spot.lookY(), spot.lookZ(), ground.facing()).add(ground.middle());
				errand.posture = spot.posture() == null ? posture(activity) : spot.posture();
				return errand;
			}
			if (activity == CampActivity.RUMMAGE || activity == CampActivity.PLAN || activity == CampActivity.LISTEN || activity == CampActivity.STASH
					|| activity == CampActivity.TEND_FIRE || activity == CampActivity.WARM || activity == CampActivity.MARK || activity == CampActivity.WATCH || activity == CampActivity.LOOKOUT || activity == CampActivity.TORMENT || activity == CampActivity.CARVE || activity == CampActivity.WORSHIP) { return null; }
		}
		if (ground.halt() != null && onLog(ground, body, errand)) { return errand; }
		BlockPos container = activity == CampActivity.SORT && !ground.built() ? container(ground) : null;
		BlockPos at = container != null ? ground(ground, container.getX() + 0.5D + this.random().nextBetween(-1, 1), container.getZ() + 0.5D + this.random().nextBetween(-1, 1))
				: open(ground, body, 1.0D, ground.radius());
		if (at == null || taken(body, Vec3d.ofBottomCenter(at)) || !found(body, at)) { return null; }
		double angle = this.random().nextDouble() * Math.PI * 2.0D;
		boolean low = activity == CampActivity.SORT || activity == CampActivity.SLEEP;
		errand.stand = at;
		errand.place = Vec3d.ofBottomCenter(at);
		errand.look = container != null ? Vec3d.ofCenter(container) : errand.place.add(Math.cos(angle) * 3.0D, low ? 0.0D : 1.4D, Math.sin(angle) * 3.0D);
		errand.posture = posture(activity);
		return errand;
	}

	/** A trunk to sit on is better than the ground. They get up on it from the side their legs will hang down. */
	private boolean onLog(Ground ground, Crossed body, Errand errand) {
		if (errand.activity != CampActivity.SIT && errand.activity != CampActivity.EAT && errand.activity != CampActivity.SHARPEN || this.random().nextInt(5) == 0) { return false; }
		List<BlockPos> logs = new ArrayList<>(ground.halt().logs());
		Collections.shuffle(logs, new java.util.Random(this.random().nextLong()));
		int asked = 0;
		for (BlockPos log : logs) {
			if (!this.world.getBlockState(log).isIn(net.minecraft.registry.tag.BlockTags.LOGS)) { continue; }
			List<Direction> sides = new ArrayList<>(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST));
			sides.sort(java.util.Comparator.comparingDouble(side -> Vec3d.ofCenter(log.offset(side)).squaredDistanceTo(ground.middle())));
			for (Direction side : sides.subList(0, 2)) {
				BlockPos stand = log.offset(side);
				Vec3d place = new Vec3d(log.getX() + 0.5D + side.getOffsetX() * 0.15D, log.getY() + 1.0D, log.getZ() + 0.5D + side.getOffsetZ() * 0.15D);
				if (!CrossedNavigationHelper.isValidGroundPos(this.world, stand) || taken(body, place) || !fits(body, place, true)) { continue; }
				if (!found(body, stand)) {
					if (++asked == 2) { return false; }
					continue;
				}
				errand.stand = stand;
				errand.place = place;
				errand.look = place.add(side.getOffsetX() * 3.0D, 0.6D, side.getOffsetZ() * 3.0D);
				errand.posture = CampPosture.SEAT;
				return true;
			}
		}
		return false;
	}

	/** Has one of them do this now if there is a place for it. For tests and for looking at it. */
	boolean send(PopulationCamp camp, Crossed body, CampActivity activity) {
		leaveOff(body);
		Ground ground = new Ground(camp, new Vec3d(camp.x, camp.y, camp.z), camp.facing, camp.built, CampSpots.INSIDE);
		spare(ground);
		this.lost.remove(body.getUuid());
		Errand errand = errand(ground, body, activity);
		if (errand == null) { return false; }
		take(body, errand);
		return true;
	}

	private boolean leads(PopulationCamp camp, Crossed body) {
		PopulationGroup owner = this.state.group(camp.owner);
		return owner != null && body.getUuid().equals(owner.leaderId());
	}

	/** The bed and the seat in the hall are taken, whether anybody is in them or not. */
	private boolean theirsAlone(PopulationCamp camp, Crossed body, ActivitySpot spot) {
		return spot.part() == CampPlan.Part.HALL && (spot.posture() == CampPosture.LIE || spot.posture() == CampPosture.SEAT) && !leads(camp, body);
	}

	/** Nobody carves a fence that is not there yet. */
	private static boolean ready(PopulationCamp camp, CampPlan.Part needs) {
		return camp == null || camp.plan == null || camp.has(CampPlan.Part.GROUND) && (needs == null || camp.has(needs));
	}

	/** Whether the thing this place is about is still there and nobody else has it. */
	private boolean inPlace(PopulationCamp camp, Blueprint print, ActivitySpot spot, CampActivity activity) {
		if (spot.anchor() == null) { return true; }
		BlockPos at = camp.middle().add(CampLayout.turn(spot.anchor(), camp.facing));
		BlockState state = this.world.getBlockState(at);
		if (!state.isOf(print.expected(spot.anchor()))) { return false; }
		if (spot.posture() == CampPosture.SEAT && LogSeatEntity.occupied(this.world, at)) { return false; }
		if (activity == CampActivity.MARK && state.contains(TallyBoardBlock.MARKS) && state.get(TallyBoardBlock.MARKS) == TallyBoardBlock.MOST) { return false; }
		return !(state.getBlock() instanceof CotBlock) || CotBlock.head(this.world, at) != null && !CotBlock.occupied(this.world, at);
	}

	/** Errands claim their seat as soon as they are accepted, before the resident reaches the bench. */
	boolean reservedLogBench(BlockPos pos) {
		for (Errand errand : this.errands.values()) {
			if (errand.posture == CampPosture.SEAT && errand.place != null && pos.equals(BlockPos.ofFloored(errand.place))) { return true; }
		}
		return false;
	}

	/** A player has made themselves comfortable there. */
	private boolean visited(Vec3d place) {
		return this.world.getPlayers().stream().anyMatch(player -> !player.isSpectator() && player.squaredDistanceTo(place) < 0.8D * 0.8D);
	}

	/** Where to stand for going up that ladder, or null while it is broken, blocked or somebody else's. */
	private BlockPos ladder(Ground ground, Crossed body, ActivitySpot spot) {
		CampRole.Ascent ascent = ascent(ground, spot);
		if (body.getWidth() > 0.7F) { return null; }
		for (Crossed other : this.world.getEntitiesByClass(Crossed.class, new Box(ascent.rungs()).expand(24.0D), Entity::isAlive)) {
			if (other != body && ascent.rungs().equals(other.getCampRole().ladder())) { return null; }
		}
		for (Map.Entry<UUID, Errand> entry : this.errands.entrySet()) {
			if (!entry.getKey().equals(body.getUuid()) && entry.getValue().spot != null && entry.getValue().spot.climb() != null && ascent.foot().equals(entry.getValue().stand)) { return null; }
		}
		for (int up = 0; up < ascent.height(); up++) { if (!this.world.getBlockState(ascent.rungs().up(up)).isIn(BlockTags.CLIMBABLE)) { return null; } }
		Vec3d over = Vec3d.ofBottomCenter(ascent.rungs().up(ascent.height()));
		if (!room(body, over.x, over.y + 0.05D, over.z) || !CrossedNavigationHelper.isValidGroundPos(this.world, ascent.off())) { return null; }
		return CrossedNavigationHelper.isValidGroundPos(this.world, ascent.foot()) && found(body, ascent.foot()) ? ascent.foot() : null;
	}

	private static CampRole.Ascent ascent(Ground ground, ActivitySpot spot) {
		BlockPos middle = ground.camp().middle();
		return new CampRole.Ascent(middle.add(CampLayout.turn(spot.climb().foot(), ground.facing())), middle.add(CampLayout.turn(spot.climb().rungs(), ground.facing())),
				spot.climb().height(), middle.add(CampLayout.turn(spot.climb().off(), ground.facing())));
	}

	private CampPosture posture(CampActivity activity) {
		int roll = this.random().nextInt(10);
		return switch (activity) {
			case SIT, EAT -> roll < 6 ? CampPosture.GROUND : CampPosture.SQUAT;
			case SHARPEN -> roll < 4 ? CampPosture.GROUND : roll < 8 ? CampPosture.SQUAT : CampPosture.STAND;
			case SLEEP -> roll < 8 ? CampPosture.LIE : CampPosture.GROUND;
			case SORT, RUMMAGE -> roll < 6 ? CampPosture.KNEEL : CampPosture.SQUAT;
			case SLOUCH -> roll < 4 ? CampPosture.STAND : roll < 7 ? CampPosture.GROUND : CampPosture.SQUAT;
			case LISTEN, STARE -> roll < 7 ? CampPosture.STAND : CampPosture.SQUAT;
			case WORSHIP -> CampPosture.KNEEL;
			case TEND_FIRE -> CampPosture.SQUAT;
			default -> CampPosture.STAND;
		};
	}

	/** A chest or barrel that is really there, to go through without taking anything a survivor owns. */
	private BlockPos container(Ground ground) {
		BlockPos middle = BlockPos.ofFloored(ground.middle());
		if (!this.world.isChunkLoaded(middle)) { return null; }
		for (BlockEntity entity : this.world.getWorldChunk(middle).getBlockEntities().values()) {
			if (entity instanceof LootableContainerBlockEntity && entity.getPos().isWithinDistance(middle, 14.0D)) { return entity.getPos(); }
		}
		return null;
	}

	/** Some open ground within the given distances of the middle, but not in the fire. */
	private BlockPos open(Ground ground, Crossed body, double nearest, double farthest) {
		for (int attempt = 0; attempt < 14; attempt++) {
			double angle = this.random().nextDouble() * Math.PI * 2.0D;
			double out = nearest + (farthest - nearest) * Math.sqrt(this.random().nextDouble());
			Blueprint print = ground.built() ? ground.camp().blueprint() : null;
			boolean yard = print != null && !print.yard().isEmpty();
			if (yard && farthest <= ground.radius()) {
				// Anywhere inside the wall, whatever shape it has.
				CampPlan.Column column = print.yard().get(this.random().nextInt(print.yard().size()));
				if (print.fire() != null && Math.hypot(column.x() - print.fire().getX(), column.z() - print.fire().getZ()) < 2.0D) { continue; }
				Vec3d there = CampLayout.turn(column.x() + 0.5D, 0.0D, column.z() + 0.5D, ground.facing()).add(ground.middle());
				BlockPos at = ground(ground, there.x, there.z);
				if (at != null && !furniture(at.down()) && !taken(body, Vec3d.ofBottomCenter(at))) { return at; }
				continue;
			}
			Vec3d fire = ground.built() ? CampLayout.turn(CampSpots.FIRE_X, 0.0D, CampSpots.FIRE_Z, ground.facing()) : Vec3d.ZERO;
			double x = Math.cos(angle) * out;
			double z = Math.sin(angle) * out;
			if (yard && ground.camp().grounds(ground.middle().x + x, ground.middle().z + z)) { continue; }
			if (ground.built() && Math.hypot(x - fire.x, z - fire.z) < 2.0D) { continue; }
			BlockPos at = ground(ground, ground.middle().x + x, ground.middle().z + z);
			if (at != null && !taken(body, Vec3d.ofBottomCenter(at))) { return at; }
		}
		return null;
	}

	private BlockPos ground(Ground ground, double x, double z) {
		BlockPos at = BlockPos.ofFloored(x, ground.middle().y + 0.1D, z);
		// Nobody climbs about on the roofs.
		boolean inside = ground.built() && (ground.camp() == null || ground.camp().plan == null || ground.camp().has(CampPlan.Part.GROUND)) && (ground.camp() == null || ground.camp().grounds(x, z));
		for (int step : inside ? new int[] {0} : new int[] {0, 1, -1, 2, -2, 3, -3, 4, -4}) {
			if (CrossedNavigationHelper.isValidGroundPos(this.world, at.up(step))) { return at.up(step); }
		}
		return null;
	}

	/** Whether the traversal goal is going to find its way there. Whoever has only just been put into the world does not walk. */
	boolean reachable(Crossed body, BlockPos to) {
		if (body.age == 0) { return true; }
		var path = CrossedNaturalPathProbe.findFreshPathTo(body, to, 0);
		return path != null && path.reachesTarget() && CrossedNavigationHelper.isEntireTerrainSafePath(body, path, body.getMaximumPlannedDrop());
	}

	/** So often in one look at all of them may a walk be looked for in vain where there are two walls. */
	private static final int IN_VAIN = 2;
	private static final long VAIN_TICKS = 200L;
	/** How many more of them there may be in this look. Below zero nobody counts. */
	private int patience = -1;

	/** A walk that was not found, and from where. */
	private record Vain(BlockPos from, BlockPos to, double near, long until) {
	}

	private final Map<UUID, List<Vain>> lost = new HashMap<>();

	private void spare(Ground ground) { this.patience = ground.built() && !ground.camp().blueprint().ways().isEmpty() ? IN_VAIN : -1; }

	/**
	 * {@link #reachable} for somebody who might as well do something else. From one yard into the other, or from outside, most
	 * places are farther than one search goes, and finding that out costs the most a search can cost. So with two walls the
	 * same way is not looked for again for a while, nor the one to the block beside it, and not too many in one look.
	 */
	private boolean found(Crossed body, BlockPos to) {
		if (this.patience < 0 || body.age == 0) { return reachable(body, to); }
		if (this.patience == 0 || beyond(body, to)) { return false; }
		long now = this.world.getTime();
		BlockPos from = body.getBlockPos();
		List<Vain> before = this.lost.computeIfAbsent(body.getUuid(), ignored -> new ArrayList<>());
		before.removeIf(one -> one.until <= now || !one.from.isWithinDistance(from, 3.0D));
		for (Vain one : before) { if (one.to.getY() == to.getY() && one.to.isWithinDistance(to, one.near)) { return false; } }
		var path = CrossedNaturalPathProbe.findFreshPathTo(body, to, 0);
		if (path != null && path.reachesTarget() && CrossedNavigationHelper.isEntireTerrainSafePath(body, path, body.getMaximumPlannedDrop())) { return true; }
		this.patience--;
		// Stopped right in front of it, or something on the way that will not do: the block beside it may be another matter.
		boolean close = path != null && path.getEnd() != null && path.getEnd().getBlockPos().isWithinDistance(to, 3.0D);
		before.add(new Vain(from, to.toImmutable(), close ? 0.5D : 2.5D, now + VAIN_TICKS));
		return false;
	}

	/** Whether it is farther through the gates than they ever look, or they are somewhere out there and have to get to the entrance first. */
	private boolean beyond(Crossed body, BlockPos to) {
		for (PopulationCamp camp : this.state.camps) {
			if (!camp.near(body.getX(), body.getZ()) && !camp.near(to.getX() + 0.5D, to.getZ() + 0.5D)) { continue; }
			List<BlockPos> ways = ways(camp);
			int from = ways.isEmpty() ? 0 : camp.depth(body.getX(), body.getZ());
			int in = ways.isEmpty() ? 0 : camp.depth(to.getX() + 0.5D, to.getZ() + 0.5D);
			if (from == in) { continue; }
			if (Math.min(from, in) == 0 && apart(ways.get(0), from == 0 ? body.getPos() : Vec3d.ofBottomCenter(to)) > 12.0D * 12.0D) { return true; }
			// In a straight line from one to the next, so it is never less than this. The first is in the outer gate, the last two on both sides of the inner one.
			Vec3d at = from < in ? body.getPos() : Vec3d.ofBottomCenter(to);
			Vec3d end = from < in ? Vec3d.ofBottomCenter(to) : body.getPos();
			double walk = -4.0D;
			for (int i = Math.min(from, in) == 0 ? 0 : 1; i < (Math.max(from, in) == 2 ? 3 : 1); i++) {
				walk += Math.sqrt(apart(ways.get(i), at));
				at = Vec3d.ofBottomCenter(ways.get(i));
			}
			if (walk + Math.hypot(end.x - at.x, end.z - at.z) > body.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE)) { return true; }
		}
		return false;
	}

	/** Out there, or between the walls, and nothing farther in can be found from here: to the next gate, and see from there. */
	private BlockPos homeward(Ground ground, Crossed body) {
		if (this.patience < 0) { return null; }
		List<BlockPos> ways = ways(ground.camp());
		int depth = ways.isEmpty() ? 2 : ground.camp().depth(body.getX(), body.getZ());
		if (depth == 2) { return null; }
		BlockPos next = depth == 0 ? front(ground.camp()) : apart(ways.get(1), body.getPos()) > 4.0D * 4.0D ? ways.get(1) : ways.get(2);
		if (depth == 0 && next != null && apart(next, body.getPos()) < 4.0D * 4.0D) { next = ways.get(0); }
		if (next == null || reachable(body, next)) { return next; }
		return depth == 0 ? stride(ground.camp(), body, ground.camp().onPlan(next.getX() + 0.5D, next.getZ() + 0.5D)) : null;
	}

	/** Whether an ordinary walk can start here. Between a log and the fire, or up on the stones, it cannot. */
	boolean free(Crossed body) {
		// In a camp that means: to the gate.
		BlockPos gate = gate(body);
		if (gate != null) { return reachable(body, gate); }
		return strolls(body);
	}

	/** Whether there is any way to go a few blocks. */
	private boolean strolls(Crossed body) {
		BlockPos at = body.getBlockPos();
		for (int[] way : new int[][] {{4, 0}, {-4, 0}, {0, 4}, {0, -4}, {5, 5}, {-5, -5}}) {
			BlockPos to = ground(new Ground(null, body.getPos(), Direction.SOUTH, false, 0.0D), at.getX() + 0.5D + way[0], at.getZ() + 0.5D + way[1]);
			if (to != null && reachable(body, to)) { return true; }
		}
		return false;
	}

	/**
	 * There is a fence around a camp and one way through it. In front of the entrance for whoever is inside, otherwise null.
	 * Where there are two walls it is the next stretch of the way out, because nobody finds all of it at once.
	 */
	BlockPos gate(Crossed body) {
		for (PopulationCamp camp : this.state.camps) {
			if (!camp.grounds(body.getX(), body.getZ()) || Math.abs(body.getY() - camp.y) > 4.0D) { continue; }
			List<BlockPos> ways = ways(camp);
			int depth = ways.isEmpty() ? 0 : camp.depth(body.getX(), body.getZ());
			if (depth == 2) { return ways.get(1); }
			if (depth == 1 && apart(ways.get(0), body.getPos()) > 6.0D * 6.0D) { return ways.get(0); }
			BlockPos front = front(camp);
			if (front != null) { return front; }
		}
		return null;
	}

	/** The way into a camp with more than one wall, from the outside. Empty for any other, and while somebody has put something there. */
	private List<BlockPos> ways(PopulationCamp camp) {
		if (!camp.built || camp.blueprint().ways().isEmpty() || !this.world.isChunkLoaded(ChunkPos.toLong(camp.middle()))) { return List.of(); }
		List<BlockPos> ways = new ArrayList<>();
		for (Vec3d plan : camp.blueprint().ways()) {
			BlockPos at = BlockPos.ofFloored(CampLayout.turn(plan.x, 0.0D, plan.z, camp.facing).add(Vec3d.of(camp.middle())));
			if (!CrossedNavigationHelper.isValidGroundPos(this.world, at)) { return List.of(); }
			ways.add(at);
		}
		return ways;
	}

	/** Within the fence, not just near the camp. */
	boolean inside(PopulationCamp camp, Crossed body) {
		return camp.built && Math.abs(body.getY() - camp.y) < 4.0D && camp.inside(body.getX(), body.getZ());
	}

	boolean inside(PopulationCamp camp, BlockPos at) { return camp.inside(at.getX() + 0.5D, at.getZ() + 0.5D); }

	/** Whether a camp is in the way here. */
	boolean standsAt(double x, double z) {
		for (PopulationCamp camp : this.state.camps) {
			if (camp.near(x, z)) { return true; }
		}
		return false;
	}

	/** Somewhere in the camp to walk to for whoever stands before the gate. */
	BlockPos wayIn(PopulationCamp camp, Crossed body) {
		Ground ground = new Ground(camp, new Vec3d(camp.x, camp.y, camp.z), camp.facing, true, CampSpots.INSIDE);
		for (int attempt = 0; attempt < 4; attempt++) {
			BlockPos at = open(ground, body, 1.5D, CampSpots.INSIDE - 1.0D);
			if (at != null && reachable(body, at)) { return at; }
		}
		return null;
	}

	/** Whoever is on their way to a camp that stands goes to its gate: in the middle there is a fire. */
	BlockPos front(double x, double z) {
		for (PopulationCamp camp : this.state.camps) {
			if (camp.built && camp.distanceSquared(x, z) < 4.0D * 4.0D) { return front(camp); }
		}
		return null;
	}

	private BlockPos front(PopulationCamp camp) {
		BlockPos middle = camp.middle();
		if (!this.world.isChunkLoaded(ChunkPos.toLong(middle))) { return null; }
		Ground around = new Ground(camp, Vec3d.of(middle), camp.facing, true, CampSpots.INSIDE);
		for (Vec3d plan : camp.blueprint().fronts()) {
			Vec3d at = CampLayout.turn(plan.x, 0.0D, plan.z, camp.facing);
			BlockPos front = ground(around, middle.getX() + at.x, middle.getZ() + at.z);
			if (front != null) { return front; }
		}
		return null;
	}

	// ---------------------------------------------------------------- after somebody on the other side of the wall

	/** What somebody has found out about the way to whoever they are after. */
	private static final class Passage {
		UUID target;
		PopulationCamp camp;
		GateExit exit;
		BlockPos way;
		long next;
		/** They have been at the gate and it did not help, so until then they try whatever else they can think of. */
		long quiet;
		/** What they are on the way to, and where the other one was when that was settled. */
		private BlockPos held;
		private Vec3d seen;
		/** When they last knew where to go. */
		private long knew = Long.MIN_VALUE / 2L;
	}

	/** How far outside the ground of a camp. */
	private static final double PASSAGE_REACH = 19.0D;
	private final Map<UUID, Passage> passages = new HashMap<>();

	/**
	 * A walk is only ever looked for with a limited effort, and from behind a wall that effort goes into the ground outside of
	 * it. So whoever stands on the wrong side is told to go round to the gate, a stretch at a time.
	 */
	BlockPos passage(Crossed body, LivingEntity target) {
		long now = this.world.getTime();
		if (this.homeEntries.remove(body.getUuid()) != null) { forgetPursuit(body); }
		Passage passage = this.passages.get(body.getUuid());
		boolean same = passage != null && target.getUuid().equals(passage.target);
		if (same && now < passage.next) { return passage.way; }
		PopulationCamp camp = null;
		for (PopulationCamp candidate : this.state.camps) {
			// Encampments have no enclosing wall: their "yard" is just an irregular patch of
			// trampled ground. Its edge is not a gate that a pursuer must go through.
			if (EncampmentStay.built(candidate.plan)) { continue; }
			if (candidate.beside(body.getX(), body.getZ(), PASSAGE_REACH) && Math.abs(target.getY() - candidate.y) < 9.0D
					&& Math.abs(body.getY() - candidate.y) < 9.0D && (candidate.depth(body.getX(), body.getZ()) != candidate.depth(target.getX(), target.getZ()) || between(candidate, body, target))) { camp = candidate; }
		}
		if (camp == null) {
			this.passages.remove(body.getUuid());
			return null;
		}
		if (!same || passage.camp != camp) {
			passage = new Passage();
			passage.camp = camp;
			passage.target = target.getUuid();
			this.passages.put(body.getUuid(), passage);
		}
		passage.next = now + 10L + this.random().nextInt(8);
		passage.way = now < passage.quiet || !body.isOnGround() ? null : around(camp, body, target, passage, now);
		if (passage.way != null) { passage.knew = now; }
		return passage.way;
	}

	/** Long enough for a jump, a shove, or a look at which way is shorter. */
	private static final long HESITATION = 80L;

	boolean goingAround(Crossed body, LivingEntity target) {
		Passage passage = this.passages.get(body.getUuid());
		return passage != null && target.getUuid().equals(passage.target) && this.world.getTime() - passage.knew < HESITATION;
	}

	/** Both are outside and the camp is in the way, as for whoever has just come out of the gate after somebody behind it. */
	private static boolean between(PopulationCamp camp, Crossed body, LivingEntity target) {
		if (camp.depth(body.getX(), body.getZ()) != 0 || camp.depth(target.getX(), target.getZ()) != 0) { return false; }
		double dx = target.getX() - body.getX();
		double dz = target.getZ() - body.getZ();
		int steps = MathHelper.ceil(Math.hypot(dx, dz));
		for (int i = 1; i < steps; i++) { if (camp.inside(body.getX() + dx * i / steps, body.getZ() + dz * i / steps)) { return true; } }
		return false;
	}

	private BlockPos around(PopulationCamp camp, Crossed body, LivingEntity target, Passage passage, long now) {
		// An exit is a physical crossing, not three independent destinations to reconsider at every step.
		int depth = camp.depth(body.getX(), body.getZ());
		if (camp.built && camp.blueprint().ways().size() == 3 && camp.depth(target.getX(), target.getZ()) == 0
				&& (depth > 0 || passage.exit != null)) {
			boolean visible = body.getVisibilityCache().canSee(target);
			// A successful stand-alone probe to an unseen player's block does not mean the pursuit goal
			// is actually following it. Prefer a verified live direct route or a short/visible attack.
			BlockPos targetFeet = target.getBlockPos();
			if ((visible || body.squaredDistanceTo(target) <= 8.0D * 8.0D) && reachable(body, targetFeet)
					|| passage.exit == null && followingSafeExitPath(body, targetFeet)) {
				passage.exit = null;
				passage.held = null;
				return null;
			}
			if (passage.exit == null) {
				BlockPos outerFront = front(camp);
				if (outerFront != null) { passage.exit = exit(camp, outerFront, body, depth); }
			}
			if (passage.exit != null) {
				GateExit exit = passage.exit;
				BlockPos next = exitStep(exit, body, now);
				passage.held = null;
				if (next != null) { return next; }
				if (exit.stage < exit.route.length) {
					// No valid crossing right now. Normal pursuit can try a breached wall; retry the gate later.
					passage.quiet = now + 35L;
					passage.exit = null;
					return null;
				}
				// The apron is physically reached. Outside routing can now take over.
				passage.exit = null;
			}
		} else {
			passage.exit = null;
		}
		if (holds(camp, body, target, passage)) { return passage.held; }
		BlockPos way = ahead(camp, body, target, passage, now);
		passage.held = way;
		passage.seen = target.getPos();
		return way;
	}

	/**
	 * Between two walls there is often more than one way, and which is the shorter one changes with every step. Whoever is on
	 * one of them stays on it until they are there, or they turn around for good. Unless the other one has moved on.
	 */
	private boolean holds(PopulationCamp camp, Crossed body, LivingEntity target, Passage passage) {
		return passage.held != null && !ways(camp).isEmpty() && passage.seen.squaredDistanceTo(target.getPos()) < 4.0D * 4.0D && body.squaredDistanceTo(target) > 8.0D * 8.0D
				&& apart(passage.held, body.getPos()) >= 2.5D * 2.5D && reachable(body, passage.held);
	}

	private BlockPos ahead(PopulationCamp camp, Crossed body, LivingEntity target, Passage passage, long now) {
		if (reachable(body, target.getBlockPos())) { return null; }
		if (between(camp, body, target)) { return along(camp, body, camp.onPlan(target.getX(), target.getZ()), passage, now); }
		BlockPos front = front(camp);
		if (front == null) { return null; }
		BlockPos stretch = stretch(camp, front, body, target);
		if (stretch != null) { return stretch; }
		if (apart(front, body.getPos()) < 2.5D * 2.5D) {
			passage.quiet = now + 200L;
			return null;
		}
		if (reachable(body, front)) { return front; }
		if (camp.inside(body.getX(), body.getZ())) { return null; }
		return along(camp, body, camp.onPlan(front.getX() + 0.5D, front.getZ() + 0.5D), passage, now);
	}

	private BlockPos along(PopulationCamp camp, Crossed body, Vec3d to, Passage passage, long now) {
		BlockPos way = stride(camp, body, to);
		if (way == null) { passage.quiet = now + 60L; }
		return way;
	}

	/**
	 * Inner sill, inner exit, near/far end of the outer screen's side aisle, gate throat, outer apron.
	 * The screen is five solid blocks wide; the old centre staging point is on its blocked face.
	 * Floor-transform the blueprint column before adding offsets so WEST/NORTH facings match construction.
	 */
	private static final class GateExit {
		final BlockPos[] route;
		final BlockPos[] otherAisle;
		int stage;
		boolean changedSide;
		BlockPos selected;
		double closest;
		long checkProgressBy;

		GateExit(BlockPos[] route, BlockPos[] otherAisle, int stage) {
			this.route = route;
			this.otherAisle = otherAisle;
			this.stage = stage;
		}
	}

	private static GateExit exit(PopulationCamp camp, BlockPos front, Crossed body, int depth) {
		List<Vec3d> plan = camp.blueprint().ways();
		BlockPos innerSill = waypoint(camp, plan.get(2)), innerExit = waypoint(camp, plan.get(1));
		BlockPos screen = waypoint(camp, plan.get(0));
		Direction out = camp.facing, side = out.rotateYClockwise();
		BlockPos left = screen.offset(side, -3), right = screen.offset(side, 3);
		double l = apart(left, body.getPos()), r = apart(right, body.getPos());
		boolean useLeft = l < r || (l == r && (body.getUuid().getLeastSignificantBits() & 1L) == 0);
		BlockPos near = useLeft ? left : right, other = useLeft ? right : left;
		int stage = depth >= 2 ? 0 : 2;
		// A new pursuit can start in the gate throat. Do not pull this actor back behind the screen.
		double x = body.getX() - (screen.getX() + 0.5D), z = body.getZ() - (screen.getZ() + 0.5D);
		double forward = x * out.getOffsetX() + z * out.getOffsetZ(), lateral = x * side.getOffsetX() + z * side.getOffsetZ();
		if (depth < 2 && Math.abs(lateral) <= 3.5D && forward >= 2.5D) { stage = forward >= 5.0D ? 5 : 4; }
		return new GateExit(new BlockPos[] {innerSill, innerExit, near, near.offset(out, 3), screen.offset(out, 6), front},
				new BlockPos[] {other, other.offset(out, 3)}, stage);
	}

	private static BlockPos waypoint(PopulationCamp camp, Vec3d plan) {
		return BlockPos.ofFloored(CampLayout.turn(plan.x, 0.0D, plan.z, camp.facing).add(Vec3d.of(camp.middle())));
	}

	private boolean exitStand(Crossed body, BlockPos pos) {
		return this.world.isChunkLoaded(ChunkPos.toLong(pos)) && CrossedNavigationHelper.isValidGroundPos(this.world, pos)
				&& !burns(Vec3d.ofBottomCenter(pos)) && room(body, pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
	}

	/** Revalidate the exact remaining live path rather than launch another search for the same milestone. */
	private static boolean followingSafeExitPath(Crossed body, BlockPos goal) {
		var live = body.getNavigation().getCurrentPath();
		return live != null && !live.isFinished() && live.reachesTarget() && live.getEnd() != null
				&& goal.equals(live.getEnd().getBlockPos()) && CrossedNavigationHelper.isEntireTerrainSafePath(body, live, body.getMaximumPlannedDrop());
	}

	private BlockPos exitStep(GateExit exit, Crossed body, long now) {
		while (exit.stage < exit.route.length) {
			BlockPos goal = exit.route[exit.stage];
			double distance = body.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(goal));
			// Use actual 3-D arrival and the ordinary traversal objective's one-block tolerance.
			boolean stand = exitStand(body, goal);
			if (distance <= 1.0D && stand) {
				exit.stage++;
				exit.selected = null;
				continue;
			}
			if (stand) {
				boolean chosen = goal.equals(exit.selected);
				boolean advancing = !chosen || Math.sqrt(distance) + 0.5D < exit.closest;
				if (advancing) { exit.closest = Math.sqrt(distance); exit.checkProgressBy = now + 80L; }
				if (now < exit.checkProgressBy && (chosen && followingSafeExitPath(body, goal) || reachable(body, goal))) {
					exit.selected = goal;
					return goal;
				}
			}
			// If the approach is obstructed, try the *next* milestone via a real safe path; do not
			// invalidate the entire route because one marked column was changed after construction.
			if (exit.stage + 1 < exit.route.length) {
				BlockPos next = exit.route[exit.stage + 1];
				if (exitStand(body, next) && reachable(body, next)) {
					exit.stage++;
					exit.selected = next;
					exit.closest = Math.sqrt(body.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(next)));
					exit.checkProgressBy = now + 80L;
					return next;
				}
			}
			// Try the other physical screen aisle once. Keep the same forward milestone.
			if (!exit.changedSide && (exit.stage == 2 || exit.stage == 3)) {
				exit.changedSide = true;
				exit.route[2] = exit.otherAisle[0];
				exit.route[3] = exit.otherAisle[1];
				exit.selected = null;
				continue;
			}
			return null;
		}
		return null;
	}

	/** The return crossing is independent of fighting: never restore a pursuit stage as a resident walks inward. */
	private static final class HomeEntry {
		final PopulationCamp camp;
		GateExit route;
		long retry;
		long used;

		HomeEntry(PopulationCamp camp) { this.camp = camp; }
	}

	private final Map<UUID, HomeEntry> homeEntries = new HashMap<>();

	void clearHomeEntry(Crossed body) { this.homeEntries.remove(body.getUuid()); }

	void forgetPursuit(Crossed body) { this.passages.remove(body.getUuid()); }

	boolean entering(Crossed body, PopulationCamp camp) {
		HomeEntry entry = this.homeEntries.get(body.getUuid());
		return entry != null && entry.camp == camp && body.getTarget() == null && !inside(camp, body);
	}

	/**
	 * Fallback for returning residents only, when the ordinary direct walk to a yard stand could
	 * not be found. Use the same real gate aisles in reverse order, but retain independent
	 * progress. Stop once inside the outer yard; normal camp errands may then choose the inner yard.
	 * Null with an active entry means neither aisle currently offers a validated next step.
	 */
	BlockPos returnStep(PopulationCamp camp, Crossed body) {
		forgetPursuit(body);
		if (body.getTarget() != null || inside(camp, body) || !camp.built || camp.blueprint().ways().size() != 3) {
			clearHomeEntry(body);
			return null;
		}
		long now = this.world.getTime();
		HomeEntry entry = this.homeEntries.get(body.getUuid());
		if (entry == null || entry.camp != camp) {
			entry = new HomeEntry(camp);
			this.homeEntries.put(body.getUuid(), entry);
		}
		entry.used = now;
		if (now < entry.retry) { return null; }
		if (entry.route == null) {
			BlockPos apron = front(camp);
			if (apron == null) { entry.retry = now + 40L; return null; }
			GateExit out = exit(camp, apron, body, 1);
			BlockPos screen = waypoint(camp, camp.blueprint().ways().get(0));
			Direction forward = camp.facing, side = forward.rotateYClockwise();
			double dx = body.getX() - (screen.getX() + 0.5D), dz = body.getZ() - (screen.getZ() + 0.5D);
			double along = dx * forward.getOffsetX() + dz * forward.getOffsetZ();
			double across = dx * side.getOffsetX() + dz * side.getOffsetZ();
			// If this is a resumed entry in the throat, do not send them back out to the apron.
			int stage = Math.abs(across) <= 3.5D && along >= 2.5D && along <= 7.0D ? (along <= 6.0D ? 2 : 1) : 0;
			entry.route = new GateExit(new BlockPos[] {apron, out.route[4], out.route[3], out.route[2], screen},
					new BlockPos[] {out.otherAisle[1], out.otherAisle[0]}, stage);
		}
		BlockPos step = exitStep(entry.route, body, now);
		if (step != null) { return step; }
		// No forced crossing or impossible goal. Wait briefly for congestion/obstruction to change.
		entry.route = null;
		entry.retry = now + 40L;
		return null;
	}

	/** The next stretch around the outside of a camp. {@code to} is on its plan. */
	private BlockPos stride(PopulationCamp camp, Crossed body, Vec3d to) {
		Vec3d here = camp.onPlan(body.getX(), body.getZ());
		double angle = Math.atan2(here.z, here.x);
		double left = MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(to.z, to.x) - angle));
		// The short way round first, in strides that a walk can be found for.
		for (double turn : new double[] {Math.copySign(Math.min(55.0D, Math.abs(left)), left), Math.copySign(30.0D, left), Math.copySign(55.0D, -left)}) {
			Vec3d plan = camp.blueprint().around(angle + Math.toRadians(turn));
			for (double out : new double[] {1.0D, 1.25D}) {
				Vec3d at = CampLayout.turn(plan.x * out, 0.0D, plan.z * out, camp.facing).add(Vec3d.of(camp.middle()));
				BlockPos way = ground(new Ground(null, Vec3d.of(camp.middle()), camp.facing, false, 0.0D), at.x, at.z);
				if (way != null && reachable(body, way)) { return way; }
			}
		}
		return null;
	}

	/** Through two walls: as far along the way between them as can be seen from here. Null where there is only one, or nothing nearer. */
	private BlockPos stretch(PopulationCamp camp, BlockPos front, Crossed body, LivingEntity target) {
		List<BlockPos> ways = ways(camp);
		if (ways.isEmpty()) { return null; }
		List<BlockPos> all = new ArrayList<>(ways);
		all.add(0, front);
		int from = camp.depth(body.getX(), body.getZ());
		int to = camp.depth(target.getX(), target.getZ());
		// The front is outside, the next two are between the walls and the last one is inside of both.
		int first = from < to ? to == 2 ? 3 : 2 : to == 0 ? 0 : 2;
		int step = from < to ? -1 : 1;
		for (int i = first; i >= 0 && i < all.size(); i += step) {
			// Not back to where they have come from.
			if (from < to ? i < from : i > from + 1) { return null; }
			if (apart(all.get(i), body.getPos()) < 2.0D * 2.0D) { return null; }
			if (reachable(body, all.get(i))) { return all.get(i); }
		}
		return null;
	}

	private boolean besideCamp(Crossed body) {
		for (PopulationCamp camp : this.state.camps) {
			if (camp.near(body.getX(), body.getZ())) { return true; }
		}
		return false;
	}

	/** Pushed into a corner, or left standing on a log: a few steps to where walking is possible again. */
	private boolean stepOut(Crossed body) {
		PopulationCamp walled = null;
		for (PopulationCamp camp : this.state.camps) { if (camp.grounds(body.getX(), body.getZ()) && !ways(camp).isEmpty()) { walled = camp; } }
		// Between two walls the next gate may be farther than they can think, and that is no corner.
		if (!body.isOnGround() || body.age < 2 || !burns(body) && (free(body) || walled != null && strolls(body))) {
			this.tries.remove(body.getUuid());
			return false;
		}
		// The way that looked open last time may not have been.
		int tried = this.tries.merge(body.getUuid(), 1, Integer::sum) - 1;
		BlockPos out = walled != null && tried >= 2 && body.getY() > walled.y + 1.5D ? wayDown(walled, body) : null;
		if (out == null) { out = wayOut(body, tried); }
		if (out == null) { return false; }
		body.getCampRole().stepOut(Vec3d.ofBottomCenter(out));
		return true;
	}

	/** Whoever has got onto a roof over the walls and finds no way back lets go at its edge. */
	private BlockPos wayDown(PopulationCamp camp, Crossed body) {
		BlockPos under = new BlockPos(body.getBlockX(), camp.y, body.getBlockZ());
		Vec3d here = body.getPos();
		BlockPos best = null;
		for (BlockPos pos : BlockPos.iterate(under.add(-3, 0, -3), under.add(3, 0, 3))) {
			double far = Math.sqrt(apart(pos, here));
			if (far > CampRole.SHUFFLE || best != null && apart(best, here) <= far * far || !CrossedNavigationHelper.isValidGroundPos(this.world, pos)) { continue; }
			boolean clear = !burns(Vec3d.ofBottomCenter(pos));
			for (double y = camp.y; clear && y <= here.y; y += 0.5D) { clear = room(body, pos.getX() + 0.5D, y, pos.getZ() + 0.5D); }
			for (int i = 1; clear && i <= 12; i++) { clear = room(body, MathHelper.lerp(i / 12.0D, here.x, pos.getX() + 0.5D), here.y, MathHelper.lerp(i / 12.0D, here.z, pos.getZ() + 0.5D)); }
			if (clear) { best = pos.toImmutable(); }
		}
		return best;
	}

	/** The nearest block, straight ahead over nothing higher than a step, that is no corner itself. */
	BlockPos wayOut(Crossed body) { return wayOut(body, 0); }

	private BlockPos wayOut(Crossed body, int skip) {
		BlockPos at = body.getBlockPos();
		Vec3d here = body.getPos();
		java.util.Set<BlockPos> outside = fromGate(body);
		List<BlockPos> ways = new ArrayList<>();
		for (BlockPos pos : BlockPos.iterate(at.add(-3, -1, -3), at.add(3, 0, 3))) {
			double far = Math.sqrt(apart(pos, here));
			if (far > 0.4D && far <= CampRole.SHUFFLE && pos.getY() - here.y < 0.7D && here.y - pos.getY() < 1.1D && CrossedNavigationHelper.isValidGroundPos(this.world, pos)
					&& (roomy(pos) || outside.contains(pos))) { ways.add(pos.toImmutable()); }
		}
		ways.sort(java.util.Comparator.comparingDouble(pos -> apart(pos, here)));
		List<BlockPos> open = new ArrayList<>();
		for (BlockPos pos : ways) {
			if (clear(body, here, Vec3d.ofBottomCenter(pos)) && !throughFire(here, Vec3d.ofBottomCenter(pos))) { open.add(pos); }
		}
		if (open.isEmpty()) { return null; }
		// Out of one pocket into the next is only good enough if there is nothing better.
		List<BlockPos> better = open.stream().filter(outside::contains).toList();
		List<BlockPos> choice = better.isEmpty() ? open : better;
		return choice.get(skip % choice.size());
	}

	/** All the ground of a camp that hangs together with what lies in front of its gate. */
	private java.util.Set<BlockPos> fromGate(Crossed body) {
		java.util.Set<BlockPos> found = new java.util.HashSet<>();
		BlockPos gate = gate(body);
		if (gate == null) { return found; }
		java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>(List.of(gate));
		found.add(gate);
		BlockPos around = body.getBlockPos();
		while (!open.isEmpty() && found.size() < 900) {
			BlockPos at = open.poll();
			for (Direction side : Direction.Type.HORIZONTAL) {
				BlockPos next = at.offset(side);
				if (next.getSquaredDistance(around.getX(), next.getY(), around.getZ()) < 24 * 24 && !found.contains(next)
						&& CrossedNavigationHelper.isValidGroundPos(this.world, next)) {
					found.add(next);
					open.add(next);
				}
			}
		}
		return found;
	}

	/** Open on at least three sides. */
	private boolean roomy(BlockPos pos) {
		int open = 0;
		for (Direction side : Direction.Type.HORIZONTAL) {
			if (CrossedNavigationHelper.isValidGroundPos(this.world, pos.offset(side))) { open++; }
		}
		return open >= 3;
	}

	/** Out of the flames is fine, into them is not. */
	private boolean throughFire(Vec3d from, Vec3d to) {
		if (burns(from)) { return burns(to); }
		for (int i = 1; i <= 16; i++) {
			if (burns(from.lerp(to, i / 16.0D))) { return true; }
		}
		return false;
	}

	private boolean burns(Vec3d at) { return CampPieceBlock.Fire.burnsAt(this.world, at); }

	/** A campfire burns whoever touches it, with one foot on its edge as well as in the middle. */
	private boolean burns(Crossed body) {
		if (burns(body.getPos())) { return true; }
		Box box = body.getBoundingBox().contract(1.0E-7D);
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(box.minX), body.getBlockY(), MathHelper.floor(box.minZ), MathHelper.floor(box.maxX), body.getBlockY(), MathHelper.floor(box.maxZ))) {
			var state = this.world.getBlockState(pos);
			// The one of the first camps only burns in the middle.
			if (!(state.getBlock() instanceof CampPieceBlock.Fire) && net.minecraft.block.CampfireBlock.isLitCampfire(state)) { return true; }
		}
		return false;
	}


	/** The nearest open block that can be walked to and from which this place is only a few steps away. */
	BlockPos beside(Crossed body, Vec3d place, double reach) {
		BlockPos at = BlockPos.ofFloored(place);
		int around = (int) Math.ceil(reach);
		List<BlockPos> stands = new ArrayList<>();
		for (BlockPos pos : BlockPos.iterate(at.add(-around, 0, -around), at.add(around, 0, around))) {
			if (apart(pos, place) < reach * reach && CrossedNavigationHelper.isValidGroundPos(this.world, pos)) { stands.add(pos.toImmutable()); }
		}
		stands.sort(java.util.Comparator.comparingDouble(pos -> apart(pos, place)));
		int asked = 0;
		for (BlockPos pos : stands) {
			if (this.patience == 0) { return null; }
			// In and, just as important, out again.
			if (!clear(body, Vec3d.ofBottomCenter(pos), place) || !clear(body, place, Vec3d.ofBottomCenter(pos))) { continue; }
			if (found(body, pos)) { return pos; }
			if (++asked == 3) { return null; }
		}
		return null;
	}

	private static double apart(BlockPos pos, Vec3d place) {
		double dx = pos.getX() + 0.5D - place.x;
		double dz = pos.getZ() + 0.5D - place.z;
		return dx * dx + dz * dz;
	}

	/** Walks the straight line in thought: up steps where there is room overhead, down again behind them. */
	private boolean clear(Crossed body, Vec3d from, Vec3d to) {
		double length = Math.hypot(to.x - from.x, to.z - from.z);
		int steps = Math.max(1, (int) Math.ceil(length / 0.1D));
		double y = from.y;
		for (int i = 1; i <= steps; i++) {
			Vec3d here = from.lerp(to, (i - 1) / (double) steps);
			Vec3d next = from.lerp(to, i / (double) steps);
			if (!room(body, next.x, y, next.z)) {
				double up = 0.0D;
				do { up += 0.0625D; } while (up <= 0.57D && !(room(body, here.x, y + up, here.z) && room(body, next.x, y + up, next.z)));
				if (up > 0.57D) { return false; }
				y += up;
			}
			while (y > from.y - 1.1D && room(body, next.x, y - 0.0625D, next.z)) { y -= 0.0625D; }
		}
		return Math.abs(y - to.y) < 0.3D;
	}

	private boolean room(Crossed body, double x, double y, double z) {
		return this.world.isSpaceEmpty(body.getDimensions(net.minecraft.entity.EntityPose.STANDING).getBoxAt(x, y, z).contract(0.01D));
	}

	/** Room for the body, and something under it. */
	boolean fits(Crossed body, Vec3d place, boolean raised) {
		// To the hair: whoever starts out inside a post is let through it by the game.
		Box box = body.getDimensions(net.minecraft.entity.EntityPose.STANDING).getBoxAt(place).contract(1.0E-4D);
		return this.world.isSpaceEmpty(box.offset(0.0D, 0.03D, 0.0D)) && !this.world.isSpaceEmpty(box.offset(0.0D, raised ? -0.12D : -0.1D, 0.0D));
	}

	private boolean taken(Crossed body, Vec3d place) {
		for (Map.Entry<UUID, Errand> entry : this.errands.entrySet()) {
			if (!entry.getKey().equals(body.getUuid()) && entry.getValue().place != null
					&& entry.getValue().place.squaredDistanceTo(place) < 0.85D * 0.85D) { return true; }
		}
		return false;
	}

	// ---------------------------------------------------------------- doing it

	private void pursue(PopulationGroup group, Ground ground, List<Crossed> company, Crossed body, Errand errand, long now) {
		long time = this.world.getTime();
		CampRole role = body.getCampRole();
		if (errand.activity.moves()) {
			roam(ground, body, errand, time);
			return;
		}
		if (errand.partner != null && (errand.partner.isRemoved() || !errand.partner.isAlive() || partnerGone(body, errand))) {
			leaveOff(body);
			return;
		}
		if (!errand.doing) {
			if (body.getPos().isInRange(Vec3d.ofBottomCenter(errand.stand), 1.05D) || body.getPos().isInRange(errand.place, 1.0D)) {
				errand.doing = true;
				errand.since = time;
				errand.until = time + CampRoutine.duration(errand.activity, new java.util.SplittableRandom(this.random().nextLong()));
				// While there is something to build, nobody makes themselves comfortable for long.
				if (errand.step == null && ground.camp() != null && !night() && this.engine.hasWork(group, ground.camp())) { errand.until = Math.min(errand.until, time + 60L + this.random().nextInt(60)); }
				if (errand.partner != null) { errand.until = Math.max(errand.until, time + 120L); }
				body.setRoamDestination(null, 1.0D);
				body.getNavigation().stop();
				start(ground, body, errand);
			} else if (time - errand.since > (errand.step != null ? WORK_WALK_LIMIT : WALK_LIMIT)) {
				if (errand.step != null && ground.camp() != null) { inVain(ground.camp(), body, errand); }
				leaveOff(body);
			} else if (!errand.stand.equals(body.getRoamDestination())) {
				body.setRoamDestination(errand.stand, (errand.step != null ? 0.9D : 0.62D) + this.random().nextDouble() * 0.25D, CLOSE);
			}
			return;
		}
		body.setRoamDestination(null, 1.0D);
		if (errand.spot != null && errand.spot.anchor() != null && ground.camp() != null
				&& !this.world.getBlockState(ground.camp().middle().add(CampLayout.turn(errand.spot.anchor(), ground.facing()))).isOf(ground.camp().blueprint().expected(errand.spot.anchor()))) {
			// Somebody has taken it away from under their hands.
			leaveOff(body);
			return;
		}
		if (role.failed() || role.place() == null) {
			if (errand.step != null && ground.camp() != null) { inVain(ground.camp(), body, errand); }
			leaveOff(body);
			return;
		}
		// The time only counts from when they are in place.
		if (!role.settled()) { errand.until = Math.max(errand.until, time + 60L); }
		if (building(errand.activity)) {
			if (role.settled() && (time >= errand.until || !labour(group, ground, company, body, errand))) { leaveOff(body); } else { this.jobs.put(body.getUuid(), new Job(group, ground, company, body)); }
			return;
		}
		if (time < errand.until) { return; }
		if (errand.activity == CampActivity.FETCH && errand.step != null) {
			CampPlan.Step step = errand.step;
			leaveOff(body);
			this.loads.put(body.getUuid(), step);
			this.stock.put(body.getUuid(), LOAD - 1);
			return;
		}
		finish(ground, errand);
		leaveOff(body);
	}

	private boolean partnerGone(Crossed body, Errand errand) {
		Errand theirs = this.errands.get(errand.partner.getUuid());
		return theirs == null || theirs.partner != body;
	}

	private void start(Ground ground, Crossed body, Errand errand) {
		CampRole role = body.getCampRole();
		float yaw = (float) Math.toDegrees(MathHelper.atan2(-(errand.look.x - errand.place.x), errand.look.z - errand.place.z));
		if (errand.activity == CampActivity.SLOUCH || errand.activity == CampActivity.SIT) { yaw += (this.random().nextFloat() - 0.5F) * 30.0F; }
		if (errand.spot != null && errand.spot.climb() != null) { role.ascend(ascent(ground, errand.spot)); }
		role.begin(errand.activity, errand.posture, errand.place, yaw, errand.look, Vec3d.ofBottomCenter(errand.stand), errand.until);
		if (errand.activity == CampActivity.SLEEP && errand.spot != null && errand.spot.anchor() != null) {
			BlockPos bed = CotBlock.head(this.world, ground.camp().middle().add(CampLayout.turn(errand.spot.anchor(), ground.facing())));
			if (bed != null) { role.take(bed); }
		}
		Item prop = switch (errand.activity) {
			case EAT -> FOOD[this.random().nextInt(FOOD.length)];
			case SHARPEN, CARVE -> Items.FLINT;
			case MARK -> Items.RED_DYE;
			case SORT, RUMMAGE -> FINDS[this.random().nextInt(FINDS.length)];
			case TORMENT, TEND_FIRE -> Items.STICK;
			case STASH -> FINDS[this.random().nextInt(FINDS.length)];
			case BUILD, DIG, FETCH -> errand.step == null ? null : material(errand.step);
			default -> null;
		};
		if (prop != null) { role.hold(new ItemStack(prop)); }
	}

	private void finish(Ground ground, Errand errand) {
		PopulationCamp camp = ground.camp();
		if (camp == null || !ground.built()) { return; }
		if (errand.activity == CampActivity.TEND_FIRE) {
			if (CampSite.lightFire(this.world, camp.place(), camp.blueprint(), true)) {
				this.world.playSound(null, camp.middle(), SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.HOSTILE, 0.7F, 0.9F);
			}
		} else if (errand.activity == CampActivity.MARK && errand.spot != null) {
			BlockPos board = camp.middle().add(CampLayout.turn(errand.spot.anchor(), camp.facing));
			if (TallyBoardBlock.mark(this.world, board)) { this.world.playSound(null, board, SoundEvents.ITEM_INK_SAC_USE, SoundCategory.HOSTILE, 0.6F, 0.7F); }
		} else if (errand.activity == CampActivity.STASH && camp.hauls > 0) {
			camp.hauls--;
			this.state.markDirty();
			for (BlockPos pos : BlockPos.iterateOutwards(BlockPos.ofFloored(errand.look), 1, 1, 1)) {
				// A chest nobody has opened yet still has its own things coming.
				if (this.world.getBlockEntity(pos) instanceof CampCrateBlockEntity crate && crate.getLootTable() == null) {
					ItemStack find = new ItemStack(FINDS[this.random().nextInt(FINDS.length)], 1 + this.random().nextInt(3));
					boolean edible = find.contains(net.minecraft.component.DataComponentTypes.FOOD);
					// What a player can take out of a crate is no longer there for those who live here.
					if (this.engine.economy().stash(camp, edible ? find.getCount() * 0.4D : 0.0D, edible ? 0.0D : find.getCount() * 0.25D)) { crate.store(find); }
					break;
				}
			}
		}
	}

	/** Up and down, or here and there, stopping when it occurs to them. */
	private void roam(Ground ground, Crossed body, Errand errand, long time) {
		CampRole role = body.getCampRole();
		if (time >= errand.until) {
			leaveOff(body);
			return;
		}
		if (!errand.doing) {
			errand.doing = true;
			role.begin(errand.activity, CampPosture.STAND, null, body.getYaw(), null, null, errand.until);
			errand.since = time;
			errand.stand = null;
		}
		boolean there = errand.stand != null && body.getPos().isInRange(Vec3d.ofBottomCenter(errand.stand), 1.1D);
		if (there && body.getRoamDestination() != null) {
			body.setRoamDestination(null, 1.0D);
			errand.since = time + (errand.activity == CampActivity.PACE ? this.random().nextInt(30) : 20 + this.random().nextInt(140));
		}
		if (errand.stand != null && !there && time - errand.since < WALK_LIMIT || there && time < errand.since) { return; }
		boolean outside = errand.activity == CampActivity.WANDER && this.random().nextInt(3) == 0 && (ground.camp() == null || ground.camp().plan == null || ground.camp().finished());
		BlockPos next = null;
		if (errand.activity == CampActivity.PACE && errand.legs > 0) {
			double turn = Math.toRadians(body.getYaw() + 180.0F + (this.random().nextFloat() - 0.5F) * 50.0F);
			double stride = 2.5D + this.random().nextDouble() * 3.5D;
			next = ground(ground, body.getX() - Math.sin(turn) * stride, body.getZ() + Math.cos(turn) * stride);
		}
		if (errand.activity == CampActivity.PATROL) { next = round(ground, body, errand); }
		if (next == null) {
			int edge = ground.camp() == null ? 13 : ground.camp().reach();
			next = open(ground, body, outside ? edge - 2.5D : 1.5D, outside ? edge + 4.0D : ground.radius());
		}
		if (next != null && !found(body, next)) { next = homeward(ground, body); }
		if (errand.activity != CampActivity.PATROL) { errand.legs++; }
		errand.since = time;
		errand.stand = next;
		if (next != null) { body.setRoamDestination(next, errand.activity == CampActivity.PACE ? 0.85D + this.random().nextDouble() * 0.2D : 0.55D + this.random().nextDouble() * 0.25D, CLOSE); }
	}

	/** From wherever they are to the next corner of their round, always the same way about. */
	private BlockPos round(Ground ground, Crossed body, Errand errand) {
		List<Vec3d> corners = ground.camp() == null ? List.of() : ground.camp().blueprint().patrol();
		if (corners.isEmpty()) { return null; }
		if (errand.legs == 0) {
			Vec3d here = ground.camp().onPlan(body.getX(), body.getZ());
			for (int i = 1; i < corners.size(); i++) { if (corners.get(i).squaredDistanceTo(here.x, 0.0D, here.z) < corners.get(errand.legs).squaredDistanceTo(here.x, 0.0D, here.z)) { errand.legs = i; } }
		}
		int way = (body.getId() & 1) == 0 ? 1 : corners.size() - 1;
		for (int skip = 1; skip < 3; skip++) {
			errand.legs = (errand.legs + way) % corners.size() + corners.size();
			Vec3d at = CampLayout.turn(corners.get(errand.legs % corners.size()).x, 0.0D, corners.get(errand.legs % corners.size()).z, ground.facing()).add(ground.middle());
			BlockPos next = ground(ground, at.x, at.z);
			if (next != null && found(body, next)) { return next; }
		}
		return null;
	}

	// ---------------------------------------------------------------- arriving, sounds

	/** Open ground of the camp for somebody who has been here all along. */
	BlockPos arrivalSpot(PopulationCamp camp) {
		double angle = this.random().nextDouble() * Math.PI * 2.0D;
		double out = CampSpots.INSIDE * Math.sqrt(this.random().nextDouble());
		int y = camp.built ? camp.y : this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) (camp.x + Math.cos(angle) * out), (int) (camp.z + Math.sin(angle) * out));
		Ground ground = new Ground(camp, new Vec3d(camp.x, y, camp.z), camp.facing, camp.built, CampSpots.INSIDE);
		List<CampPlan.Column> yard = camp.built ? camp.blueprint().yard() : List.of();
		CampPlan.Column column = yard.isEmpty() ? null : yard.get(this.random().nextInt(yard.size()));
		Vec3d there = column == null ? new Vec3d(camp.x + Math.cos(angle) * out, y, camp.z + Math.sin(angle) * out)
				: CampLayout.turn(column.x() + 0.5D, 0.0D, column.z() + 0.5D, camp.facing).add(camp.x, y, camp.z);
		BlockPos at = ground(ground, there.x, there.z);
		if (at != null && column != null && furniture(at.down())) { return null; }
		if (at == null || !this.world.shouldTickEntity(at)) { return null; }
		for (Crossed other : this.world.getEntitiesByClass(Crossed.class, new Box(at).expand(0.2D), Entity::isAlive)) { return null; }
		return at;
	}

	/** A body that has only this moment come to be, before anybody can have seen it, is in the middle of something. */
	void startInPlace(PopulationGroup group, PopulationCamp camp, Crossed body, double minimum) {
		if (!camp.built) { return; }
		body.getCampRole().stop();
		body.getCampRole().setResident(true);
		Ground ground = new Ground(camp, new Vec3d(camp.x, camp.y, camp.z), camp.facing, true, CampSpots.INSIDE);
		Errand errand = think(group, ground, List.of(body), body, 0L);
		if (errand == null || errand.place == null || minimum >= 0.0D && !HiddenGround.unseen(this.world, BlockPos.ofFloored(errand.place), minimum)) { return; }
		body.refreshPositionAndAngles(errand.place.x, errand.place.y, errand.place.z, body.getYaw(), 0.0F);
		errand.doing = true;
		start(ground, body, errand);
		body.setYaw(body.getCampRole().yaw());
		body.setBodyYaw(body.getYaw());
		body.setHeadYaw(body.getYaw());
	}

	/** Never more than one at a time, and mostly nothing. */
	private void noises(List<Crossed> company) {
		long time = this.world.getTime();
		if (time < this.nextNoise) { return; }
		for (Crossed body : company) {
			Errand errand = this.errands.get(body.getUuid());
			if (errand == null || !errand.doing || time < errand.nextNoise || !body.getCampRole().settled()) { continue; }
			errand.nextNoise = time + 60L + this.random().nextInt(180);
			SoundEvent sound = switch (errand.activity) {
				case SHARPEN -> SoundEvents.ITEM_AXE_SCRAPE;
				case EAT -> SoundEvents.ENTITY_GENERIC_EAT;
				case RUMMAGE, STASH -> SoundEvents.BLOCK_BARREL_OPEN;
				case SORT -> SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value();
				case CARVE, BUILD, MARK -> SoundEvents.BLOCK_WOOD_HIT;
				case DIG -> SoundEvents.ITEM_SHOVEL_FLATTEN;
				case KICK -> SoundEvents.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR;
				case BRAWL -> SoundEvents.ENTITY_PLAYER_ATTACK_WEAK;
				case TORMENT -> SoundEvents.ENTITY_PLAYER_ATTACK_NODAMAGE;
				default -> null;
			};
			if (sound != null) {
				this.world.playSound(null, body.getX(), body.getY() + 1.0D, body.getZ(), sound, SoundCategory.HOSTILE,
						errand.activity == CampActivity.KICK ? 0.25F : 0.5F, 0.8F + this.random().nextFloat() * 0.3F);
			} else if (errand.activity == CampActivity.ARGUE || errand.activity == CampActivity.LAUGH || errand.activity == CampActivity.WORSHIP
					|| errand.activity == CampActivity.DANCE) {
				body.playAmbientSound();
			} else {
				continue;
			}
			this.nextNoise = time + 25L + this.random().nextInt(50);
			return;
		}
	}
}
