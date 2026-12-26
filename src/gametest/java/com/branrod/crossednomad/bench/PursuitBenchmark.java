package com.branrod.crossednomad.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.CrewSkill;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.CustomTestProvider;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Opt-in pursuit measurement harness ({@code runGameTest -PpursuitBench}); NOT an acceptance test.
 *
 * <p>Every trial is a real Named Crew actor with production goals chasing a mock Survival player whose
 * body obeys vanilla player acceleration, drag, gravity and jump. The runner's course depends only on
 * the seed, never on the pursuer, so two source trees see identical targets. This class makes no
 * pass/fail judgement: it writes raw per-tick telemetry that tools/pursuit_bench/analyze.py scores.</p>
 */
public final class PursuitBenchmark implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final int WARMUP = 25;
	private static final int REPLICAS = Integer.getInteger("crossed.bench.replicas", 4);
	private static final long SEED = Long.getLong("crossed.bench.seed", 1000L);
	private static final Path OUT = Path.of(System.getProperty("crossed.bench.out", "pursuit-bench"));
	private static final String ONLY = System.getProperty("crossed.bench.only", "");
	/** Vanilla player terminal speeds, blocks/tick. */
	static final double WALK = 0.2158D;
	static final double SPRINT = 0.2806D;
	/** Average pace of a player who sprint-jumps continuously; {@link BenchRunner} really jumps for it. */
	static final double SPRINT_JUMP = 0.3558D;
	/** Entity id path of the pursuer: scattered_crossed, pack_crossed, hunter_crossed or named_crew_crossed. */
	private static final String MOB = System.getProperty("crossed.bench.mob", "named_crew_crossed");

	/** Optional crew grade for a Named pursuer: LEADER, VETERAN, REGULAR or RECRUIT. */
	private static final String SKILL = System.getProperty("crossed.bench.skill", "");

	private static long tickStarted;
	private static double lastTickMillis;
	private static boolean timerInstalled;

	record Scenario(String name, BenchTerrain.Kind terrain, double runnerSpeed, boolean erratic,
			int ticks, int mobs, double headStart) { }

	private static final List<Scenario> SCENARIOS = List.of(
			new Scenario("flat_static", BenchTerrain.Kind.FLAT, 0.0D, false, 240, 1, 36),
			new Scenario("flat_run", BenchTerrain.Kind.FLAT, WALK, false, 420, 1, 10),
			new Scenario("flat_erratic", BenchTerrain.Kind.FLAT, WALK, true, 420, 1, 10),
			new Scenario("stairs_down", BenchTerrain.Kind.STAIRS_DOWN, WALK, false, 320, 1, 8),
			new Scenario("stairs_up", BenchTerrain.Kind.STAIRS_UP, WALK, false, 320, 1, 8),
			new Scenario("hills_static", BenchTerrain.Kind.HILLS, 0.0D, false, 320, 1, 36),
			new Scenario("hills_run", BenchTerrain.Kind.HILLS, WALK, false, 420, 1, 10),
			new Scenario("mountain_down", BenchTerrain.Kind.MOUNTAIN_DOWN, SPRINT, false, 380, 1, 8),
			new Scenario("forest_static", BenchTerrain.Kind.FOREST, 0.0D, false, 320, 1, 36),
			new Scenario("forest_run", BenchTerrain.Kind.FOREST, WALK, true, 420, 1, 10),
			new Scenario("passages", BenchTerrain.Kind.PASSAGES, WALK * 0.8D, false, 480, 1, 10),
			new Scenario("ruins_erratic", BenchTerrain.Kind.RUINS, WALK, true, 420, 1, 10),
			new Scenario("canopy_run", BenchTerrain.Kind.CANOPY, WALK, false, 480, 1, 7),
			new Scenario("crowd64_flat", BenchTerrain.Kind.FLAT, WALK, true, 400, 64, 12),
			new Scenario("crowd64_hills", BenchTerrain.Kind.HILLS, WALK, true, 400, 64, 12),
			new Scenario("canopy_static", BenchTerrain.Kind.CANOPY, 0.0D, false, 480, 1, 45),
			new Scenario("crowd96_forest", BenchTerrain.Kind.FOREST, WALK, true, 400, 96, 12),
			new Scenario("flat_sprint", BenchTerrain.Kind.FLAT, SPRINT, false, 420, 1, 10),
			new Scenario("flat_sprintjump", BenchTerrain.Kind.FLAT, SPRINT_JUMP, false, 330, 1, 10),
			new Scenario("hills_sprint", BenchTerrain.Kind.HILLS, SPRINT, false, 420, 1, 10),
			new Scenario("forest_sprint", BenchTerrain.Kind.FOREST, SPRINT, false, 420, 1, 10));

	@CustomTestProvider
	public Collection<TestFunction> benchmarks() {
		List<TestFunction> functions = new ArrayList<>();
		for (Scenario scenario : SCENARIOS) {
			if (!ONLY.isEmpty() && !List.of(ONLY.split(",")).contains(scenario.name())) {
				continue;
			}
			functions.add(new TestFunction("bench_" + scenario.name(), "bench_" + scenario.name(), ARENA,
					scenario.ticks() + WARMUP + 40, 0L, true, context -> run(context, scenario)));
		}
		return functions;
	}

	private static synchronized void installTimer() {
		if (timerInstalled) {
			return;
		}
		timerInstalled = true;
		ServerTickEvents.START_SERVER_TICK.register(server -> tickStarted = System.nanoTime());
		ServerTickEvents.END_SERVER_TICK.register(server -> lastTickMillis = (System.nanoTime() - tickStarted) / 1.0e6D);
	}

	private static void run(TestContext context, Scenario scenario) {
		installTimer();
		ServerWorld world = context.getWorld();
		int replicas = scenario.mobs() > 1 ? 1 : REPLICAS;
		int slot = SCENARIOS.indexOf(scenario);
		List<Trial> trials = new ArrayList<>();
		for (int replica = 0; replica < replicas; replica++) {
			BlockPos origin = new BlockPos(2000 + slot * 400, 40, 2000 + replica * 160);
			trials.add(new Trial(world, scenario, replica, origin, SEED + slot * 100L + replica));
		}
		context.runAtEveryTick(() -> {
			int tick = (int) context.getTick() - WARMUP;
			if (tick < 0) {
				return;
			}
			if (tick == 0) {
				trials.forEach(trial -> trial.spawn(context));
			} else if (tick <= scenario.ticks()) {
				trials.forEach(trial -> trial.tick(tick));
			} else {
				trials.forEach(Trial::close);
				context.complete();
			}
		});
	}

	private static final class Trial {
		private final ServerWorld world;
		private final Scenario scenario;
		private final BlockPos origin;
		private final BenchTerrain terrain;
		private final BenchRunner runner;
		private final BufferedWriter out;
		private final List<Crossed> mobs = new ArrayList<>();
		private final long seed;
		private PlayerEntity player;

		Trial(ServerWorld world, Scenario scenario, int replica, BlockPos origin, long seed) {
			this.world = world;
			this.scenario = scenario;
			this.origin = origin;
			this.seed = seed;
			this.terrain = new BenchTerrain(scenario.terrain(), seed);
			this.terrain.build(world, origin);
			this.runner = new BenchRunner(this.terrain, scenario.runnerSpeed(), scenario.erratic(),
					scenario.headStart(), seed);
			try {
				Files.createDirectories(OUT);
				String stem = scenario.name() + "-" + replica;
				this.terrain.writeMap(OUT.resolve(stem + ".map.csv"));
				this.out = Files.newBufferedWriter(OUT.resolve(stem + ".csv"));
				this.out.write("t,mob,x,y,z,yaw,ground,hcol,px,py,pz,pground,mspt,state,probes,jumps,target\n");
			} catch (IOException exception) {
				throw new UncheckedIOException(exception);
			}
		}

		void spawn(TestContext context) {
			this.player = context.createMockPlayer(GameMode.SURVIVAL);
			this.player.setInvulnerable(true);
			this.runner.place(this.player, this.origin);
			Random random = new Random(this.seed * 31L + 7L);
			for (int index = 0; index < this.scenario.mobs(); index++) {
				double[] start = this.terrain.startStand(index, random);
				Crossed mob = (Crossed) net.minecraft.registry.Registries.ENTITY_TYPE
						.get(net.minecraft.util.Identifier.of("crossed_nomad", MOB)).create(this.world);
				mob.refreshPositionAndAngles(this.origin.getX() + start[0], this.origin.getY() + start[1],
						this.origin.getZ() + start[2], -90.0F, 0.0F);
				this.world.spawnEntity(mob);
				GameTestEntityAccess.restoreDefaultGoals(mob);
				GameTestEntityAccess.clearTargetGoals(mob);
				mob.assignCrewRole(java.util.UUID.nameUUIDFromBytes(("bench" + this.seed).getBytes()), null, CrewRole.NORMAL);
				if (!SKILL.isEmpty() && mob instanceof NamedCrewCrossedEntity named) {
					if (SKILL.equals("LEADER")) {
						named.makeCrewLeader(java.util.UUID.randomUUID());
					} else {
						named.setCrewSkills(CrewSkill.valueOf(SKILL), CrewSkill.valueOf(SKILL));
					}
				}
				mob.setPersistent();
				mob.setOnGround(true);
				mob.refreshBuildBlockBudget();
				mob.setTarget(this.player);
				this.mobs.add(mob);
			}
		}

		void tick(int tick) {
			this.runner.advance(this.player, this.origin, tick);
			Vec3d p = this.player.getPos();
			for (int index = 0; index < this.mobs.size(); index++) {
				Crossed mob = this.mobs.get(index);
				CrossedTraversalGoal goal = mob.getTraversalGoal();
				boolean hasTarget = mob.getTarget() == this.player;
				String state = goal == null || goal.getObjective() == null ? "none"
						: goal.getObjective().kind() + ":v3=" + goal.getV3RouteStarts() + ":air="
								+ (goal.isCommittedParkourAirborne() ? 1 : 0) + ":build=" + goal.getConstructionStarts()
								+ ":breach=" + goal.getBreachStarts() + ":path=" + (mob.getNavigation().isIdle() ? 0 : 1);
				try {
					this.out.write(String.format(Locale.ROOT, "%d,%d,%.4f,%.4f,%.4f,%.2f,%d,%d,%.4f,%.4f,%.4f,%d,%.3f,%s,%d,%d,%d%n",
							tick, index, mob.getX() - this.origin.getX(), mob.getY() - this.origin.getY(),
							mob.getZ() - this.origin.getZ(), mob.getYaw(), mob.isOnGround() ? 1 : 0,
							mob.horizontalCollision ? 1 : 0, p.x - this.origin.getX(), p.y - this.origin.getY(),
							p.z - this.origin.getZ(), this.player.isOnGround() ? 1 : 0, lastTickMillis, state,
							goal == null ? 0 : goal.getFreshProbeCount(),
							goal == null ? 0 : goal.getAutonomousParkourStarts(), hasTarget ? 1 : 0));
				} catch (IOException exception) {
					throw new UncheckedIOException(exception);
				}
			}
		}

		void close() {
			try {
				this.out.close();
			} catch (IOException exception) {
				throw new UncheckedIOException(exception);
			}
			this.mobs.forEach(Crossed::discard);
			this.player.discard();
			this.terrain.unforce(this.world, this.origin);
		}
	}
}
