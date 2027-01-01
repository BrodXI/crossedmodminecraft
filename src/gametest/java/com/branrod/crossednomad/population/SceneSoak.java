package com.branrod.crossednomad.population;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SceneMenu.Scene;

import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Starts every scene of the menu at one place after another on natural land and writes down how long it takes until the player has
 * something of it. {@code -Psoak=scenes}, or {@code scenes-two} for a second player close by; {@code -Psoak.from=N} does only the scene with that number.
 * {@code -Psoak.at=x,z} stays at that place instead and sends hunts and raids there from all eight directions, with every kind of leader.
 */
final class SceneSoak {
	private static final int ONLY = Integer.getInteger("crossed.soak.from", -1);
	/** Two minutes were promised. It goes on for longer, to see whether it still comes. */
	private static final int LONGEST = 6000, NIGHT = 30000;
	private static final int[] AT = System.getProperty("crossed.soak.at", "").isEmpty() ? null
			: java.util.Arrays.stream(System.getProperty("crossed.soak.at").split(",")).mapToInt(Integer::parseInt).toArray();
	private int number = Math.max(0, ONLY);
	private int place;
	private int tries;
	private int wait = 600;
	private boolean running;
	private int since;
	private int seen, noticed, near, rowing, raided;
	private int people;
	private double first;
	private long visits;
	private boolean walked;
	private int inView;

	/** @param put sets the first player down on the land there */
	void tick(ServerWorld world, PopulationDirector director, List<ServerPlayerEntity> players, java.util.function.BiConsumer<Double, Double> put) {
		ServerPlayerEntity player = players.getFirst();
		Scene scene = AT == null ? Scene.values()[this.number % Scene.values().length] : this.number / 8 % 2 == 0 ? Scene.HUNT : Scene.RAID;
		if (!this.running) {
			if (--this.wait > 0) { return; }
			if (this.wait == 0) {
				double angle = this.place * 2.4D;
				double out = 220.0D * Math.sqrt(this.place++);
				if (AT != null) { put.accept((double) AT[0], (double) AT[1]); return; }
				put.accept(world.getSpawnPos().getX() + Math.cos(angle) * out, world.getSpawnPos().getZ() + Math.sin(angle) * out);
				if (player.isTouchingWater() || !world.getFluidState(player.getBlockPos().down()).isEmpty()) { this.wait = 1; }
				return;
			}
			// The land has to be there, as it is round somebody who has walked here.
			for (int way = 0; way < 12; way++) {
				if (!world.shouldTickEntity(player.getBlockPos().add((int) (Math.cos(way * 0.5236D) * 140.0D), 0, (int) (Math.sin(way * 0.5236D) * 140.0D)))) { return; }
			}
			if (players.size() > 1) {
				ServerPlayerEntity other = players.get(1);
				other.refreshPositionAndAngles(player.getX() + 20.0D, player.getY() + 1.0D, player.getZ(), player.getYaw() + 180.0F, 0.0F);
				other.setNoGravity(true);
				world.getChunkManager().updatePosition(other);
			}
			begin(world, director, players, scene);
			return;
		}
		int took = ++this.since;
		if (took % 10 == 0) {
			for (Crossed body : bodies(director).toList()) {
				double away = players.stream().mapToDouble(body::distanceTo).min().orElseThrow();
				if (this.seen == 0 && away < 64.0D && players.stream().anyMatch(one -> one.canSee(body))) { this.seen = took; }
				if (this.noticed == 0 && body.getTarget() instanceof ServerPlayerEntity) { this.noticed = took; }
				if (this.near == 0 && away < 8.0D) { this.near = took; }
				if (this.rowing == 0 && body.getVehicle() instanceof BoatEntity) { this.rowing = took; }
			}
			if (this.raided == 0 && director.state().raids().stream().anyMatch(raid -> director.state().group(raid.group()).leader().staged)) { this.raided = took; }
		}
		if (took % 400 == 0 && scene != Scene.MARKS) {
			bodies(director).findFirst().ifPresent(body -> {
				PopulationGroup group = director.state().groupOf(body.getUuid());
				Crossed lead = director.body(group.leaderId());
				CrossedNomad.LOGGER.info("[Soak] SCENE-TRACE {} {} at {}: {} blocks off, {} to {} {}, leader {} roam {} idle {} wet {} road {} | {}", this.number, scene, seconds(took), (int) body.distanceTo(player),
						group.objective(), (int) group.targetX(), (int) group.targetZ(), lead == null ? null : lead.getBlockPos().toShortString(), lead == null ? null : lead.getRoamDestination(),
						lead == null ? null : lead.getNavigation().isIdle(), lead == null ? null : lead.isTouchingWater(), lead == null ? null : director.roadBusiness(lead), lead == null ? "" : lead.getTerrainDebugSummary());
			});
		}
		boolean camp = scene == Scene.CAMP || scene == Scene.STRONGHOLD;
		if (camp && !this.walked && took == 200) {
			// Over there to have a look.
			PopulationCamp home = director.state().camps.getLast();
			double away = Math.hypot(player.getX() - home.x(), player.getZ() - home.z());
			put.accept(home.x() + (player.getX() - home.x()) / away * 45.0D, home.z() + (player.getZ() - home.z()) / away * 45.0D);
			this.walked = true;
		}
		boolean over = switch (scene) {
			case PACK, CREW -> this.seen > 0;
			case HUNT, RAID -> this.near > 0;
			case MARKS -> this.near > 0 && this.raided > 0;
			case CAMP, STRONGHOLD -> took > 400 && this.seen > 0;
			case BOATS -> this.rowing > 0 && this.near > 0;
		};
		if (!over && took < (scene == Scene.MARKS ? NIGHT : LONGEST) && staged(director) > 0) { return; }
		end(world, director, scene, over, took);
	}

	private void begin(ServerWorld world, PopulationDirector director, List<ServerPlayerEntity> players, Scene scene) {
		ServerPlayerEntity player = players.getFirst();
		if (scene != Scene.MARKS && scene != Scene.BOATS) { world.setTimeOfDay(1000L + 24000L * this.number); }
		if (scene == Scene.MARKS) { world.setTimeOfDay(6000L + 24000L * this.number); }
		long started = System.nanoTime();
		SceneMenu.Outcome outcome = SceneMenu.start(director, ConfigManager.get(), player, wish(scene));
		double cost = (System.nanoTime() - started) / 1.0e6D;
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT, "[Soak] SCENE %d %s at %s: %s (%.0f ms) %s", this.number, scene, player.getBlockPos().toShortString(), outcome.started() ? "started" : "REFUSED", cost, outcome.text()));
		if (!outcome.started()) {
			// Somewhere else, as the player is told to.
			this.wait = 1;
			if (AT != null || ++this.tries >= 40) { next(); }
			return;
		}
		this.running = true;
		this.since = this.seen = this.noticed = this.near = this.rowing = this.raided = this.inView = 0;
		this.walked = false;
		this.visits = director.state().metric(Metric.MARKING_VISITS);
		this.people = staged(director);
		this.first = bodies(director).mapToDouble(body -> body.distanceTo(player)).min().orElse(-1.0D);
		for (Crossed body : bodies(director).toList()) {
			for (ServerPlayerEntity one : players) {
				Vec3d toward = body.getEyePos().subtract(one.getEyePos()).normalize();
				if (one.canSee(body) && one.getRotationVec(1.0F).dotProduct(toward) > 0.35D) { this.inView++; }
			}
		}
	}

	private SceneMenu.Wish wish(Scene scene) {
		return AT == null ? SceneMenu.Wish.usual(scene, scene.people())
				: new SceneMenu.Wish(scene, scene.people(), scene.distance(), SceneMenu.From.values()[1 + this.number % 8], scene.leaders().get(this.number / 16 % scene.leaders().size()));
	}

	private void end(ServerWorld world, PopulationDirector director, Scene scene, boolean over, int took) {
		int left = staged(director);
		int bodies = (int) bodies(director).count();
		int strangers = director.state().population() - left;
		int gone = SceneMenu.clear();
		boolean clean = staged(director) == 0 && gone == left && director.state().population() == strangers && director.checkConsistency() == null
				&& director.state().raids().stream().noneMatch(raid -> director.state().group(raid.group()) == null);
		CrossedNomad.LOGGER.info(String.format(Locale.ROOT,
				"[Soak] SCENE-RESULT %d %s %s tries=%d people=%d from=%.0f inView=%d seen=%s noticed=%s near=%s rowing=%s raid=%s visits=%d left=%d bodies=%d took=%s clear=%s", this.number, scene,
				over ? "OK" : "NOTHING", this.tries + 1, this.people, this.first, this.inView, seconds(this.seen), seconds(this.noticed), seconds(this.near), seconds(this.rowing), seconds(this.raided),
				director.state().metric(Metric.MARKING_VISITS) - this.visits, left, bodies, seconds(took), clean ? "ok" : "NOT CLEAN"));
		next();
	}

	private void next() {
		this.running = false;
		this.tries = 0;
		this.wait = 1;
		this.number += ONLY < 0 ? 1 : Scene.values().length;
	}

	private static String seconds(int ticks) { return ticks == 0 ? "-" : MathHelper.ceil(ticks / 20.0F) + "s"; }

	private static int staged(PopulationDirector director) { return (int) members(director).count(); }
	private static Stream<PopulationMember> members(PopulationDirector director) { return director.state().groups().stream().flatMap(group -> group.members().stream()).filter(member -> member.staged); }
	private static Stream<Crossed> bodies(PopulationDirector director) { return members(director).map(member -> director.body(member.id())).filter(java.util.Objects::nonNull); }
}
