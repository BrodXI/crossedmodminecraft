package com.branrod.crossednomad.bench;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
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
 * {@code flat} runs the identical fight with the hierarchy switched off.</p>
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
		for (String name : List.of("fight_flat", "fight_hierarchy", "assassin_flat", "assassin_hierarchy")) {
			int index = slot++;
			if (ONLY.isEmpty() || List.of(ONLY.split(",")).contains(name)) {
				functions.add(new TestFunction("bench_" + name, "bench_" + name, ARENA, TICKS + WARMUP + 20, 0L, true,
						context -> run(context, name, index)));
			}
		}
		return functions;
	}

	private static void run(TestContext context, String name, int slot) {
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

		Fight(ServerWorld world, String name, int replica, BlockPos origin) {
			this.world = world;
			this.name = name;
			this.replica = replica;
			this.origin = origin;
			for (int x = -HALF; x <= HALF; x++) {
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

		private void forceChunks(boolean forced) {
			for (int x = -HALF - 16; x <= HALF + 16; x += 16) {
				for (int z = -HALF - 16; z <= HALF + 16; z += 16) {
					this.world.setChunkForced((this.origin.getX() + x) >> 4, (this.origin.getZ() + z) >> 4, forced);
				}
			}
		}

		void spawn() {
			this.player.networkHandler.requestTeleport(this.origin.getX() + 0.5D, this.origin.getY(), this.origin.getZ() + 0.5D, 0.0F, 0.0F);
			this.world.getChunkManager().updatePosition(this.player);
			List<BlockPos> positions = new ArrayList<>();
			for (int index = 0; index < CREW; index++) {
				positions.add(this.origin.add(-22 + index / 3, 0, -2 + index % 3 * 2));
			}
			this.crew = NamedCrewCrossedEntity.spawnCrew(this.world, positions);
			this.crew.forEach(Crossed::setPersistent);
			this.leaderUuid = this.crew.stream().filter(Crossed::isCrewLeader).findFirst().orElseThrow().getUuid();
		}

		void tick(int tick) {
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

		void close() {
			String grades = this.crew.stream().map(member -> member.getCrewRole() + ":" + member.getCrewStrength().label()
					+ "/" + member.getCrewIntelligence().label()).reduce((a, b) -> a + " " + b).orElse("");
			long alive = this.crew.stream().filter(member -> member.isAlive() && !member.isRemoved()).count();
			System.out.printf(Locale.ROOT, "SKIRMISH,%s,%d,noticed=%d,contact=%d,killed=%d,hits=%d,damage=%.1f,leaderHits=%d,"
					+ "leaderDamage=%.1f,openSide=%.0f,tightest=%.0f,surrounded=%d,crewLeft=%d,leaderDied=%d,succeeded=%d,ticking=%d,%s%n", this.name, this.replica,
					this.noticed, this.contact, this.killed, this.hits, this.damage, this.leaderHits, this.leaderDamage,
					this.openSamples == 0 ? 360.0D : this.openSide / this.openSamples, this.tightest, this.surroundedTicks, alive, this.leaderDied, this.succeeded, this.crew.get(0).age, grades);
			this.crew.forEach(Crossed::discard);
			this.world.getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
			forceChunks(false);
		}
	}
}
