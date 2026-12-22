package com.branrod.crossednomad.bench;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.CustomTestProvider;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

/**
 * Opt-in crew fight ({@code runGameTest -PpursuitBench=fight_flat,fight_hierarchy,...}); NOT an acceptance test.
 *
 * <p>A complete crew is spawned the natural way, 22 blocks from a connected Survival player in iron, and
 * nothing is assigned: production goals must notice, close and fight. The player swings a real iron sword
 * at vanilla cadence. Their health is topped up every tick so damage taken can be measured past a death.
 * A name ending in {@code flat} runs the identical fight with the hierarchy switched off. {@code hills} and
 * {@code forest} use generated terrain; {@code crews4} and {@code crews8} send that many crews at one player
 * and should run alone, one replica at a time, when comparing tick times.</p>
 */
public final class CrewSkirmishBenchmark implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final int REPLICAS = Integer.getInteger("crossed.bench.replicas", 4);
	private static final String ONLY = System.getProperty("crossed.bench.only", "");
	private static final int WARMUP = 30;
	private static final int TICKS = 800;
	private static final int CREW = 5;
	private static final int HALF = 24;

	@CustomTestProvider
	public Collection<TestFunction> skirmishes() {
		List<TestFunction> functions = new ArrayList<>();
		int slot = 0;
		for (String name : List.of("fight_flat", "fight_hierarchy", "assassin_flat", "assassin_hierarchy",
				"hills_flat", "hills_hierarchy", "forest_flat", "forest_hierarchy",
				"crews4_flat", "crews4_hierarchy", "crews8_flat", "crews8_hierarchy")) {
			int index = slot++;
			if (ONLY.isEmpty() || List.of(ONLY.split(",")).contains(name)) {
				functions.add(new TestFunction("bench_" + name, "bench_" + name, ARENA, TICKS + WARMUP + 20, 0L, true,
						context -> run(context, name, index)));
			}
		}
		return functions;
	}

	private static long tickStarted;
	private static double lastTickMillis;
	private static boolean timerInstalled;

	private static synchronized void installTimer() {
		if (!timerInstalled) {
			timerInstalled = true;
			ServerTickEvents.START_SERVER_TICK.register(server -> tickStarted = System.nanoTime());
			ServerTickEvents.END_SERVER_TICK.register(server -> lastTickMillis = (System.nanoTime() - tickStarted) / 1.0e6D);
		}
	}

	private static void run(TestContext context, String name, int slot) {
		installTimer();
		context.getWorld().getServer().setDifficulty(Difficulty.NORMAL, true);
		ConfigManager.get().namedCrews.crewHierarchyEnabled = name.endsWith("hierarchy");
		List<Fight> fights = new ArrayList<>();
		for (int replica = 0; replica < REPLICAS; replica++) {
			fights.add(new Fight(context.getWorld(), name, replica,
					new BlockPos(-3000 - slot * 300, 60, -3000 - replica * 300)));
		}
		context.runAtEveryTick(() -> {
			int tick = (int) context.getTick() - WARMUP;
			if (tick == 0) {
				fights.forEach(Fight::spawn);
			} else if (tick > 0 && tick <= TICKS) {
				fights.forEach(fight -> fight.tick(tick));
			} else if (tick > TICKS) {
				fights.forEach(Fight::close);
				ConfigManager.get().namedCrews.crewHierarchyEnabled = true;
				context.complete();
			}
		});
	}

	private static final class Fight {
		private final ServerWorld world;
		private final String name;
		private final int replica;
		private final BlockPos origin;
		private final ServerPlayerEntity player;
		private final EmbeddedChannel channel;
		private List<NamedCrewCrossedEntity> crew = List.of();
		private UUID leaderUuid;
		private int noticed = -1;
		private int contact = -1;
		private int killed = -1;
		private int leaderDied = -1;
		private int succeeded = -1;
		private int hits;
		private int leaderHits;
		private double damage;
		private double leaderDamage;
		private double openSide;
		private int openSamples;
		private double tightest = 360.0D;
		private int surroundedTicks;
		private final BenchTerrain terrain;
		private final Set<UUID> reached = new HashSet<>();
		private final List<Double> millis = new ArrayList<>();

		Fight(ServerWorld world, String name, int replica, BlockPos origin) {
			this.world = world;
			this.name = name;
			this.replica = replica;
			this.origin = origin;
			this.terrain = name.startsWith("hills") ? new BenchTerrain(BenchTerrain.Kind.HILLS, 9000L + replica)
					: name.startsWith("forest") ? new BenchTerrain(BenchTerrain.Kind.FOREST, 9000L + replica) : null;
			if (this.terrain != null) {
				this.terrain.build(world, corner());
			}
			for (int x = -HALF; x <= HALF && this.terrain == null; x++) {
				for (int z = -HALF; z <= HALF; z++) {
					world.setBlockState(origin.add(x, -1, z), Blocks.STONE.getDefaultState(), 2);
					for (int y = 0; y < 5 && Math.max(Math.abs(x), Math.abs(z)) == HALF; y++) {
						world.setBlockState(origin.add(x, y, z), Blocks.BEDROCK.getDefaultState(), 2);
					}
				}
			}
			forceChunks(true);
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "bench" + replica), false);
			this.player = new ServerPlayerEntity(world.getServer(), world, client.gameProfile(), client.syncedOptions());
			ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
			this.channel = new EmbeddedChannel(connection);
			world.getServer().getPlayerManager().onPlayerConnect(connection, this.player, client);
			this.player.changeGameMode(GameMode.SURVIVAL);
			this.player.networkHandler.requestTeleport(origin.getX() + 0.5D, origin.getY(), origin.getZ() + 0.5D, 0.0F, 0.0F);
			this.player.equipStack(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultStack());
			this.player.equipStack(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE.getDefaultStack());
			this.player.equipStack(EquipmentSlot.LEGS, Items.IRON_LEGGINGS.getDefaultStack());
			this.player.equipStack(EquipmentSlot.FEET, Items.IRON_BOOTS.getDefaultStack());
			this.player.equipStack(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultStack());
			this.player.setOnGround(true);
		}

		private BlockPos corner() {
			return this.origin.add(-40, 0, -BenchTerrain.WIDTH / 2);
		}

		/** Standing position at an offset from the player's start, on open ground of whatever terrain is used. */
		private BlockPos stand(int dx, int dz) {
			if (this.terrain == null) {
				return this.origin.add(dx, 0, dz);
			}
			int[] at = this.terrain.nearestOpen(40 + dx, BenchTerrain.WIDTH / 2 + dz);
			return corner().add(at[0], this.terrain.top[at[0]][at[1]], at[1]);
		}

		private void forceChunks(boolean forced) {
			for (int x = -HALF - 16; x <= HALF + 16; x += 16) {
				for (int z = -HALF - 16; z <= HALF + 16; z += 16) {
					this.world.setChunkForced((this.origin.getX() + x) >> 4, (this.origin.getZ() + z) >> 4, forced);
				}
			}
		}

		void spawn() {
			BlockPos start = stand(0, 0);
			this.player.networkHandler.requestTeleport(start.getX() + 0.5D, start.getY(), start.getZ() + 0.5D, 0.0F, 0.0F);
			this.world.getChunkManager().updatePosition(this.player);
			int crews = this.name.startsWith("crews") ? this.name.charAt(5) - '0' : 1;
			this.crew = new ArrayList<>();
			for (int group = 0; group < crews; group++) {
				List<BlockPos> positions = new ArrayList<>();
				for (int index = 0; index < CREW; index++) {
					int across = -2 + index % 3 * 2;
					positions.add(crews == 1 ? stand(-22 + index / 3, across)
							: stand((group % 2 == 0 ? -1 : 1) * (20 - index / 3), across + (group / 2 - 1) * 9));
				}
				this.crew.addAll(NamedCrewCrossedEntity.spawnCrew(this.world, positions));
			}
			this.crew.forEach(Crossed::setPersistent);
			this.leaderUuid = this.crew.stream().filter(Crossed::isCrewLeader).findFirst().orElseThrow().getUuid();
		}

		void tick(int tick) {
			this.millis.add(lastTickMillis);
			press();
			this.player.playerTick();
			float lost = this.player.getMaxHealth() - this.player.getHealth();
			if (lost > 0.0F) {
				this.hits++;
				this.damage += lost;
				LivingEntity attacker = this.player.getAttacker();
				if (attacker != null && attacker.getUuid().equals(this.leaderUuid)) {
					this.leaderHits++;
					this.leaderDamage += lost;
				}
				if (this.killed < 0 && this.damage >= this.player.getMaxHealth()) {
					this.killed = tick;
				}
				this.player.setHealth(this.player.getMaxHealth());
			}
			this.player.getHungerManager().setFoodLevel(10);
			List<NamedCrewCrossedEntity> alive = this.crew.stream().filter(member -> member.isAlive() && !member.isRemoved()).toList();
			if (this.noticed < 0 && alive.stream().anyMatch(member -> member.getTarget() == this.player)) {
				this.noticed = tick;
			}
			boolean leaderAlive = alive.stream().anyMatch(member -> member.getUuid().equals(this.leaderUuid));
			if (!leaderAlive && this.leaderDied < 0) {
				this.leaderDied = tick;
			}
			if (!leaderAlive && this.succeeded < 0 && alive.stream().anyMatch(Crossed::isCrewLeader)) {
				this.succeeded = tick;
			}
			List<NamedCrewCrossedEntity> near = alive.stream().filter(member -> member.squaredDistanceTo(this.player) < 16.0D).toList();
			near.forEach(member -> this.reached.add(member.getUuid()));
			if (this.contact < 0 && !near.isEmpty()) {
				this.contact = tick;
			}
			if (near.size() >= 3) {
				double open = openSide(near);
				this.openSide += open;
				this.openSamples++;
				this.tightest = Math.min(this.tightest, open);
				this.surroundedTicks += open <= 200.0D ? 1 : 0;
			}
			strike(alive);
		}

		/** Recovers from knockback the way a player does: turns to the nearest attacker and walks back in. */
		private void press() {
			this.crew.stream().filter(member -> member.isAlive() && !member.isRemoved()
							&& this.player.squaredDistanceTo(member) < 16.0D)
					.min(Comparator.comparingDouble(this.player::squaredDistanceTo)).ifPresentOrElse(member -> {
						this.player.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES,
								member.getEyePos());
						this.player.forwardSpeed = this.player.squaredDistanceTo(member) > 4.0D ? 1.0F : 0.0F;
					}, () -> this.player.forwardSpeed = 0.0F);
		}

		private void strike(List<NamedCrewCrossedEntity> alive) {
			if (this.player.getAttackCooldownProgress(0.0F) < 1.0F) {
				return;
			}
			alive.stream().filter(member -> this.player.squaredDistanceTo(member) < 9.0D)
					.min(Comparator.comparing((NamedCrewCrossedEntity member) -> this.name.startsWith("assassin") && !member.isCrewLeader())
							.thenComparingDouble(this.player::squaredDistanceTo))
					.ifPresent(member -> {
						this.player.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, member.getPos());
						this.player.attack(member);
						this.player.resetLastAttackedTicks();
					});
		}

		private double openSide(List<NamedCrewCrossedEntity> near) {
			double[] bearings = near.stream().map(member -> member.getPos().subtract(this.player.getPos()))
					.mapToDouble((Vec3d offset) -> Math.toDegrees(Math.atan2(offset.z, offset.x))).sorted().toArray();
			double widest = bearings[0] + 360.0D - bearings[bearings.length - 1];
			for (int index = 1; index < bearings.length; index++) {
				widest = Math.max(widest, bearings[index] - bearings[index - 1]);
			}
			return widest;
		}

		private double percentile(double share) {
			List<Double> sorted = this.millis.stream().sorted().toList();
			return sorted.get((int) Math.min(sorted.size() - 1, sorted.size() * share));
		}

		void close() {
			String grades = this.crew.stream().map(member -> member.getCrewRole() + ":" + member.getCrewStrength().label()
					+ "/" + member.getCrewIntelligence().label()).reduce((a, b) -> a + " " + b).orElse("");
			long alive = this.crew.stream().filter(member -> member.isAlive() && !member.isRemoved()).count();
			System.out.printf(Locale.ROOT, "SKIRMISH,%s,%d,noticed=%d,contact=%d,killed=%d,hits=%d,damage=%.1f,leaderHits=%d,"
					+ "leaderDamage=%.1f,openSide=%.0f,tightest=%.0f,surrounded=%d,crewLeft=%d,leaderDied=%d,succeeded=%d,reached=%d,mspt=%.2f,p95=%.2f,max=%.1f,%s%n", this.name, this.replica,
					this.noticed, this.contact, this.killed, this.hits, this.damage, this.leaderHits, this.leaderDamage,
					this.openSamples == 0 ? 360.0D : this.openSide / this.openSamples, this.tightest, this.surroundedTicks, alive, this.leaderDied, this.succeeded, this.reached.size(),
					this.millis.stream().mapToDouble(Double::doubleValue).average().orElse(0.0D), percentile(0.95D), percentile(1.0D), grades);
			this.crew.forEach(Crossed::discard);
			this.world.getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
			if (this.terrain != null) { this.terrain.unforce(this.world, corner()); }
			forceChunks(false);
		}
	}
}
