package com.branrod.crossednomad.bench;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedTierGroups;
import com.branrod.crossednomad.registry.ModEntities;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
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
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;

/**
 * Opt-in fight of a band that is not a Named crew ({@code runGameTest -PpursuitBench=line_pack,shore_hunter,lava_scattered});
 * NOT an acceptance test. Nothing is assigned: they have to notice, close and fight by themselves.
 *
 * <p>{@code line}: six of them strung out over twenty blocks of open ground. {@code shore}: six of them on the far side of
 * fourteen blocks of deep water. {@code lava}: six of them, and the player empties two buckets once they are close. The
 * player wears iron, swings an iron sword at the ordinary rate and is healed every tick, so that the damage can be summed.</p>
 */
public final class BandSkirmishBenchmark implements FabricGameTest {
	private static final int REPLICAS = Integer.getInteger("crossed.bench.replicas", 6);
	private static final List<String> ONLY = List.of(System.getProperty("crossed.bench.only", "").split(","));
	private static final int WARMUP = 30, TICKS = 900, SIZE = 6, HALF = 42;

	@CustomTestProvider
	public Collection<TestFunction> skirmishes() {
		List<TestFunction> functions = new ArrayList<>();
		int slot = 0;
		for (String scene : List.of("line", "shore", "lava")) {
			for (String tier : List.of("scattered", "pack", "hunter")) {
				String name = scene + "_" + tier;
				int index = slot++;
				if (ONLY.contains(name)) {
					functions.add(new TestFunction("bench_" + name, "bench_" + name, "crossed_nomad_gametest:large_empty", TICKS + WARMUP + 20, 0L, true,
							context -> run(context, scene, tier, index)));
				}
			}
		}
		return functions;
	}

	private static void run(TestContext context, String scene, String tier, int slot) {
		context.getWorld().getServer().setDifficulty(Difficulty.NORMAL, true);
		List<Fight> fights = new ArrayList<>();
		for (int replica = 0; replica < REPLICAS; replica++) {
			fights.add(new Fight(context.getWorld(), scene, tier, replica, new BlockPos(3000 + slot * 300, 70, -3000 - replica * 300)));
		}
		context.runAtEveryTick(() -> {
			int tick = (int) context.getTick() - WARMUP;
			if (tick == 0) { fights.forEach(Fight::spawn); }
			if (tick > 0 && tick <= TICKS) { fights.forEach(fight -> fight.tick(tick)); }
			if (tick > TICKS) {
				fights.forEach(Fight::close);
				context.complete();
			}
		});
	}

	private static final class Fight {
		private final ServerWorld world;
		private final String scene, tier;
		private final int replica;
		private final BlockPos origin;
		private final ServerPlayerEntity player;
		private final EmbeddedChannel channel;
		private final List<Crossed> band = new ArrayList<>();
		private final Map<UUID, Integer> burning = new HashMap<>();
		private final Set<UUID> reached = new HashSet<>();
		private int contact = -1, firstBlow = -1, deadBefore, hits, together, sides, burnedToDeath, pressing, poured = -1;
		private double damage;

		Fight(ServerWorld world, String scene, String tier, int replica, BlockPos origin) {
			this.world = world;
			this.scene = scene;
			this.tier = tier;
			this.replica = replica;
			this.origin = origin;
			for (int x = -HALF; x <= HALF; x++) {
				for (int z = -HALF; z <= HALF; z++) {
					boolean water = scene.equals("shore") && x <= -5 && x >= -18;
					for (int y = -4; y < 0; y++) {
						world.setBlockState(origin.add(x, y, z), (water && y > -4 ? Blocks.WATER : Blocks.STONE).getDefaultState(), 2);
					}
					for (int y = 0; y < 4 && Math.max(Math.abs(x), Math.abs(z)) == HALF; y++) { world.setBlockState(origin.add(x, y, z), Blocks.BEDROCK.getDefaultState(), 2); }
				}
			}
			force(true);
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "band" + replica), false);
			this.player = new ServerPlayerEntity(world.getServer(), world, client.gameProfile(), client.syncedOptions());
			ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
			this.channel = new EmbeddedChannel(connection);
			world.getServer().getPlayerManager().onPlayerConnect(connection, this.player, client);
			this.player.changeGameMode(GameMode.SURVIVAL);
			place();
			this.player.equipStack(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultStack());
			this.player.equipStack(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE.getDefaultStack());
			this.player.equipStack(EquipmentSlot.LEGS, Items.IRON_LEGGINGS.getDefaultStack());
			this.player.equipStack(EquipmentSlot.FEET, Items.IRON_BOOTS.getDefaultStack());
			this.player.equipStack(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultStack());
		}

		private void place() { this.player.networkHandler.requestTeleport(this.origin.getX() + 0.5D, this.origin.getY(), this.origin.getZ() + 0.5D, 90.0F, 0.0F); }

		private void force(boolean forced) {
			for (int x = -HALF - 16; x <= HALF + 16; x += 16) {
				for (int z = -HALF - 16; z <= HALF + 16; z += 16) { this.world.setChunkForced((this.origin.getX() + x) >> 4, (this.origin.getZ() + z) >> 4, forced); }
			}
		}

		void spawn() {
			place();
			this.world.getChunkManager().updatePosition(this.player);
			EntityType<? extends Crossed> type = switch (this.tier) {
				case "scattered" -> ModEntities.SCATTERED_CROSSED;
				case "pack" -> ModEntities.PACK_CROSSED;
				default -> ModEntities.HUNTER_CROSSED;
			};
			for (int index = 0; index < SIZE; index++) {
				int away = switch (this.scene) {
					case "line" -> 12 + index * 4;
					case "shore" -> 20 + index * 2;
					default -> 14 + index;
				};
				Crossed body = type.spawn(this.world, this.origin.add(-away, 0, index % 3 * 2 - 2), SpawnReason.EVENT);
				body.setPersistent();
				this.band.add(body);
			}
			CrossedTierGroups.assignOrganizedGroup(this.band);
		}

		void tick(int tick) {
			List<Crossed> alive = this.band.stream().filter(Crossed::isAlive).toList();
			List<Crossed> near = alive.stream().filter(body -> body.squaredDistanceTo(this.player) < 16.0D).toList();
			near.stream().filter(body -> body.squaredDistanceTo(this.player) < 9.0D).min(Comparator.comparingDouble(this.player::squaredDistanceTo)).ifPresent(body -> {
				this.player.lookAt(EntityAnchor.EYES, body.getEyePos());
				if (this.player.getAttackCooldownProgress(0.0F) >= 1.0F) {
					this.player.attack(body);
					this.player.resetLastAttackedTicks();
				}
			});
			this.player.playerTick();
			float lost = this.player.getMaxHealth() - this.player.getHealth();
			if (lost > 0.0F && !this.player.isOnFire()) {
				this.hits++;
				this.damage += lost;
				if (this.firstBlow < 0) {
					this.firstBlow = tick;
					this.deadBefore = SIZE - alive.size();
				}
			}
			this.player.setHealth(this.player.getMaxHealth());
			this.player.extinguish();
			this.player.getHungerManager().setFoodLevel(10);
			if (!near.isEmpty() && this.contact < 0) { this.contact = tick; }
			near.forEach(body -> this.reached.add(body.getUuid()));
			if (near.size() >= 3) {
				this.together++;
				if (openSide(near) <= 200.0D) { this.sides++; }
			}
			if (this.scene.equals("lava") && this.poured < 0 && alive.stream().anyMatch(body -> body.squaredDistanceTo(this.player) < 49.0D)) {
				this.poured = tick;
				this.world.setBlockState(this.origin.add(-3, 0, 1), Blocks.LAVA.getDefaultState());
				this.world.setBlockState(this.origin.add(-3, 0, -2), Blocks.LAVA.getDefaultState());
			}
			for (Crossed body : this.band) {
				if (!body.isOnFire()) { continue; }
				if (body.isAlive()) {
					this.burning.merge(body.getUuid(), 1, Integer::sum);
					if (body.getTarget() == this.player && body.getVelocity().dotProduct(this.player.getPos().subtract(body.getPos())) > 0.05D) { this.pressing++; }
				}
			}
			this.burnedToDeath = (int) this.band.stream().filter(body -> !body.isAlive() && body.getRecentDamageSource() != null && body.getRecentDamageSource().getAttacker() == null
					&& this.burning.containsKey(body.getUuid())).count();
		}

		private double openSide(List<Crossed> near) {
			double[] at = near.stream().mapToDouble(body -> Math.toDegrees(Math.atan2(body.getZ() - this.player.getZ(), body.getX() - this.player.getX()))).sorted().toArray();
			double widest = at[0] + 360.0D - at[at.length - 1];
			for (int index = 1; index < at.length; index++) { widest = Math.max(widest, at[index] - at[index - 1]); }
			return widest;
		}

		void close() {
			System.out.printf(Locale.ROOT, "BAND,%s_%s,%d,contact=%d,firstBlow=%d,deadBefore=%d,hits=%d,damage=%.1f,together=%d,sides=%d,reached=%d,left=%d,burned=%d,burnTicks=%d,pressing=%d,burnedToDeath=%d%n",
					this.scene, this.tier, this.replica, this.contact, this.firstBlow, this.firstBlow < 0 ? -1 : this.deadBefore, this.hits, this.damage, this.together, this.sides, this.reached.size(),
					this.band.stream().filter(Crossed::isAlive).count(), this.burning.size(), this.burning.values().stream().mapToInt(Integer::intValue).sum(), this.pressing, this.burnedToDeath);
			this.band.forEach(Crossed::discard);
			this.world.getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
			force(false);
		}
	}
}
