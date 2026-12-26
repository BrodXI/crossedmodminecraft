package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.raid.RaidOperation.Want;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.registry.ModEntities;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;

/** How a raid as a whole behaves at a small settlement: who is fought, what is opened, what is wrecked, and when it is over. */
public final class RaidTacticsGameTests implements FabricGameTest {
	private static final int HALF = 24;
	private static final int RING = 11;

	/** Two cabins, lights and a furnace, optionally inside a square of fences, with or without a way in. */
	private static final class Settlement {
		final TestContext context;
		final String name;
		final ServerWorld world;
		final BlockPos middle;
		final CrossedNomadConfig.RaidDestruction settings = ConfigManager.get().raidDestruction;
		final int radius = this.settings.boundaryRadius;
		final double arson = this.settings.arsonChance;
		final Map<BlockPos, BlockState> standing = new HashMap<>();
		final Map<BlockPos, BlockState> gone = new HashMap<>();
		final Map<Want, Integer> lost = new TreeMap<>();
		final Set<BlockPos> fires = new HashSet<>();
		final List<Crossed> raiders = new ArrayList<>();
		final List<IronGolemEntity> golems = new ArrayList<>();
		UUID raid = UUID.randomUUID();
		RaidOperation operation;
		ServerPlayerEntity player;
		long began;
		long ended = -1L;
		long firstWrecked = -1L;
		int lostWhileDefended;
		int mostAtOnce;
		boolean closed;
		/** Ticks spent breaking or walking to a fence, over all raiders. */
		int fenceTicks;
		int workTicks;

		Settlement(TestContext context, String name, boolean fenced, boolean gap) {
			this.context = context;
			this.name = name;
			this.world = context.getWorld();
			this.middle = context.getAbsolutePos(new BlockPos(4, 2, 4));
			this.settings.boundaryRadius = 16;
			this.settings.arsonChance = 0.0D;
			keepLoaded(true);
			for (int x = -HALF; x <= HALF; x++) {
				for (int z = -HALF; z <= HALF; z++) {
					set(x, -2, z, Blocks.STONE.getDefaultState());
					set(x, -1, z, Blocks.GRASS_BLOCK.getDefaultState());
					for (int y = 0; y <= 6; y++) { set(x, y, z, Blocks.AIR.getDefaultState()); }
				}
			}
			cabin(-6, -4);
			cabin(6, -4);
			for (int side : new int[] {-6, 6}) { set(side, 0, 1, Blocks.TORCH.getDefaultState()); }
			set(-6, 0, -5, Blocks.FURNACE.getDefaultState());
			set(6, 0, -5, Blocks.CHEST.getDefaultState());
			if (fenced) {
				for (int at = -RING; at <= RING; at++) {
					for (int side : new int[] {-RING, RING}) {
						if (!(gap && side == RING && at >= 6 && at <= 7)) { set(at, 0, side, Blocks.OAK_FENCE.getDefaultState()); }
						set(side, 0, at, Blocks.OAK_FENCE.getDefaultState());
					}
				}
			}
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, 0, -HALF), this.middle.add(HALF, 6, HALF))) {
				BlockState state = this.world.getBlockState(pos);
				if (!state.isAir()) { this.standing.put(pos.toImmutable(), state); }
			}
			context.runAtEveryTick(this::watch);
		}

		private void cabin(int cx, int cz) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					for (int y = 0; y <= 2; y++) { if (Math.abs(x) == 2 || Math.abs(z) == 2) { set(cx + x, y, cz + z, Blocks.OAK_PLANKS.getDefaultState()); } }
					set(cx + x, 3, cz + z, Blocks.OAK_PLANKS.getDefaultState());
				}
			}
			for (int side : new int[] {-2, 2}) { set(cx + side, 1, cz, Blocks.GLASS.getDefaultState()); }
			BlockState door = Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.NORTH);
			set(cx, 0, cz + 2, door.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
			set(cx, 1, cz + 2, door.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		}

		private void keepLoaded(boolean loaded) {
			for (int x = this.middle.getX() - 40 >> 4; x <= this.middle.getX() + 40 >> 4; x++) {
				for (int z = this.middle.getZ() - 40 >> 4; z <= this.middle.getZ() + 40 >> 4; z++) { this.world.setChunkForced(x, z, loaded); }
			}
		}

		void set(int x, int y, int z, BlockState state) { this.world.setBlockState(this.middle.add(x, y, z), state, 2 | 16); }

		void attack(int count) {
			for (int i = 0; i < count; i++) {
				Crossed mob = this.context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(4 + (i - count / 2) * 2, 2, 4 + 18));
				mob.setPersistent();
				this.raiders.add(mob);
			}
			this.began = this.world.getTime();
			CrossedRaidManager.begin(this.world, this.raid, this.middle, CrossedRaidTarget.Source.BASE, CrossedArchetype.HUNTER, this.raiders, this.raiders.getFirst(), count);
			this.operation = RaidDestruction.operation(this.raid);
		}

		IronGolemEntity golem(int x, int z) {
			IronGolemEntity golem = this.context.spawnEntity(EntityType.IRON_GOLEM, new BlockPos(4 + x, 2, 4 + z));
			golem.setPersistent();
			this.golems.add(golem);
			return golem;
		}

		/** Somebody the game treats like any connected player, tough enough to outlast the test. */
		ServerPlayerEntity player(int x, int y, int z, GameMode mode) {
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "raided"), false);
			this.player = new ServerPlayerEntity(this.world.getServer(), this.world, client.gameProfile(), client.syncedOptions());
			var connection = new ClientConnection(NetworkSide.SERVERBOUND);
			new EmbeddedChannel(connection);
			this.world.getServer().getPlayerManager().onPlayerConnect(connection, this.player, client);
			this.player.changeGameMode(mode);
			BlockPos at = this.middle.add(x, y, z);
			this.player.refreshPositionAndAngles(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
			this.player.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(1000.0D);
			this.player.setHealth(1000.0F);
			return this.player;
		}

		boolean defended() { return this.player != null && this.player.isAlive() && !this.player.isCreative() || this.golems.stream().anyMatch(Entity::isAlive); }

		int atWork() { return (int) this.raiders.stream().filter(raider -> RaidDestruction.current(raider) != null).count(); }

		int fences() { return this.lost.getOrDefault(Want.BARRICADE, 0); }

		int structures() { return this.gone.size() - fences(); }

		long age() { return this.world.getTime() - this.began; }

		private void watch() {
			if (this.operation == null || this.closed) { return; }
			for (Crossed raider : this.raiders) {
				RaidDestruction.Errand errand = RaidDestruction.current(raider);
				if (errand == null) { continue; }
				this.workTicks++;
				if (errand.want() == Want.BARRICADE) { this.fenceTicks++; }
			}
			this.mostAtOnce = Math.max(this.mostAtOnce, atWork());
			if (this.ended < 0L && !CrossedRaidManager.isRaidActive(this.raid)) { this.ended = age(); }
			this.standing.entrySet().removeIf(entry -> {
				if (this.world.getBlockState(entry.getKey()).getBlock() == entry.getValue().getBlock()) { return false; }
				this.gone.put(entry.getKey(), entry.getValue());
				Want want = RaidDestruction.kind(entry.getValue());
				this.context.assertTrue(want != null || entry.getValue().getBlock() instanceof DoorBlock, "none of their business: " + entry.getValue());
				this.context.assertTrue(this.operation.inside(entry.getKey()) || want == Want.BARRICADE, "outside of the place: " + entry.getKey().subtract(this.middle));
				this.lost.merge(want == null ? Want.DOOR : want, want == null ? 0 : 1, Integer::sum);
				if (this.firstWrecked < 0L) { this.firstWrecked = age(); }
				if (defended()) { this.lostWhileDefended++; }
				return true;
			});
			if (age() % 5L == 0L) {
				for (BlockPos pos : BlockPos.iterate(this.middle.add(-12, 0, -12), this.middle.add(12, 5, 12))) { if (this.world.getBlockState(pos).isOf(ModBlocks.RAID_FIRE)) { this.fires.add(pos.toImmutable()); } }
			}
		}

		void report() {
			System.out.println("[raid-tactics] " + this.name + ": lost " + this.lost + " broken " + this.operation.broken() + "/" + this.operation.maxBlocks() + " breached " + this.operation.breached()
					+ " while defended " + this.lostWhileDefended + " first " + this.firstWrecked + " at once " + this.mostAtOnce + " fence work " + this.fenceTicks + "/" + this.workTicks
					+ " lit " + this.operation.lit() + "/" + this.operation.maxFires() + " burned " + this.operation.burned() + "/" + this.operation.maxBurned()
					+ " ended " + this.ended + " alive " + this.raiders.stream().filter(Entity::isAlive).count() + " golems " + this.golems.stream().filter(Entity::isAlive).count());
		}

		/** Cleans up before anything is asserted, so that a failure leaves nothing behind for the next test. */
		void close() {
			report();
			this.closed = true;
			this.settings.boundaryRadius = this.radius;
			this.settings.arsonChance = this.arson;
			CrossedRaidManager.end(this.world, this.raid, "test over");
			this.raiders.forEach(Entity::discard);
			this.golems.forEach(Entity::discard);
			if (this.player != null) { this.world.getServer().getPlayerManager().remove(this.player); }
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, 0, -HALF), this.middle.add(HALF, 6, HALF))) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2 | 16); }
			this.world.getEntitiesByClass(ItemEntity.class, new Box(this.middle).expand(HALF), item -> true).forEach(Entity::discard);
			keepLoaded(false);
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_defended", tickLimit = 3700)
	public void defendersComeFirstAndOnlyThenIsThePlaceWrecked(TestContext context) {
		Settlement place = new Settlement(context, "defended village", true, true);
		place.player(0, 40, 0, GameMode.CREATIVE);
		// Hurt already, so that enough raiders are left to see what they do afterwards.
		place.golem(-1, 4).setHealth(50.0F);
		place.golem(2, 4).setHealth(50.0F);
		context.runAtTick(20, () -> place.attack(14));
		context.runAtTick(3600, () -> {
			boolean defended = place.defended();
			place.close();
			context.assertTrue(!defended, "fourteen raiders deal with two golems");
			context.assertTrue(place.lostWhileDefended <= 1, "nobody takes the place apart with golems about: " + place.lostWhileDefended);
			context.assertTrue(place.structures() >= 8 && place.mostAtOnce >= 3, "afterwards they do, together: " + place.structures() + ", " + place.mostAtOnce);
			context.assertTrue(place.fences() <= 1, "there is a way in already: " + place.fences());
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_fenced", tickLimit = 6100)
	public void aClosedFenceIsOpenedOnceAndEverybodyUsesTheGap(TestContext context) {
		Settlement place = new Settlement(context, "fenced settlement", true, false);
		place.player(0, 40, 0, GameMode.CREATIVE);
		context.runAtTick(20, () -> place.attack(8));
		context.runAtTick(6000, () -> {
			place.close();
			context.assertTrue(place.fences() >= 1 && place.fences() <= 3, "one way in is enough: " + place.fences());
			context.assertTrue(place.structures() >= 10, "it is the houses they came for: " + place.structures());
			context.assertTrue(place.mostAtOnce >= 3 && place.mostAtOnce <= 5, "several at once, some keep watch: " + place.mostAtOnce);
			context.assertTrue(place.ended > 0L, "and then they go");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_undefended", tickLimit = 6100)
	public void anEmptyPlaceIsWreckedWithinLimitsAndLeft(TestContext context) {
		Settlement place = new Settlement(context, "undefended settlement", false, false);
		place.player(0, 40, 0, GameMode.CREATIVE);
		place.settings.arsonChance = 1.0D;
		boolean rule = place.world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK);
		place.world.getGameRules().get(GameRules.DO_FIRE_TICK).set(true, place.world.getServer());
		place.world.setWeather(12000, 0, false, false);
		context.runAtTick(20, () -> place.attack(8));
		context.runAtTick(6000, () -> {
			place.world.getGameRules().get(GameRules.DO_FIRE_TICK).set(rule, place.world.getServer());
			place.close();
			context.assertTrue(place.structures() >= 10 && place.operation.broken() <= place.operation.maxBlocks(), "wrecked, within the limit: " + place.structures());
			context.assertTrue(place.operation.lit() >= 2 && place.operation.lit() <= place.operation.maxFires(), "fires lit: " + place.operation.lit());
			context.assertTrue(place.operation.burned() > 0 && place.operation.burned() <= place.operation.maxBurned(), "burned: " + place.operation.burned());
			context.assertTrue(place.ended > 0L, "and then they go");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_base", tickLimit = 2500)
	public void aPlayerAtHomeIsAttackedThroughOneOpening(TestContext context) {
		Settlement place = new Settlement(context, "player base", true, false);
		ServerPlayerEntity player = place.player(0, 0, 3, GameMode.SURVIVAL);
		context.runAtTick(20, () -> place.attack(8));
		long[] hit = {-1L};
		context.runAtEveryTick(() -> { if (hit[0] < 0L && place.operation != null && player.getAttacker() instanceof Crossed) { hit[0] = place.age(); } });
		context.runAtTick(2400, () -> {
			place.close();
			System.out.println("[raid-tactics] player base: first hit " + hit[0] + " health " + player.getHealth());
			context.assertTrue(hit[0] > 0L && hit[0] < 900L, "they get at the player: " + hit[0]);
			context.assertTrue(place.fences() <= 3, "through one opening: " + place.fences());
			context.assertTrue(place.lostWhileDefended - place.fences() <= 2, "and leave the houses for later: " + place.lostWhileDefended);
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_alarm", tickLimit = 1900)
	public void whoeverIsWreckingDropsItWhenADefenderTurnsUp(TestContext context) {
		Settlement place = new Settlement(context, "defender arrives", false, false);
		place.player(0, 40, 0, GameMode.CREATIVE);
		context.runAtTick(20, () -> place.attack(8));
		long[] came = {-1L, -1L};
		context.runAtEveryTick(() -> {
			if (came[0] < 0L && place.operation != null && place.structures() >= 3 && place.atWork() >= 2) {
				place.golem(0, 5);
				came[0] = place.age();
			} else if (came[0] >= 0L && came[1] < 0L && place.atWork() == 0) { came[1] = place.age(); }
		});
		context.runAtTick(1800, () -> {
			place.close();
			System.out.println("[raid-tactics] defender arrives: at " + came[0] + ", all tools down at " + came[1]);
			context.assertTrue(came[0] > 0L, "they were at work");
			context.assertTrue(came[1] >= 0L && came[1] - came[0] <= 40L, "within two seconds: " + (came[1] - came[0]));
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_standoff", tickLimit = 1900)
	public void whileOneOutOfReachIsWatchedSomeOfThemTurnToThePlace(TestContext context) {
		Settlement place = new Settlement(context, "standoff", false, false);
		ServerPlayerEntity player = place.player(0, 18, 2, GameMode.SURVIVAL);
		player.setNoGravity(true);
		context.runAtTick(20, () -> place.attack(8));
		int[] most = new int[2];
		long[] first = {-1L};
		context.runAtEveryTick(() -> {
			if (place.operation == null || place.closed) { return; }
			most[0] = Math.max(most[0], place.atWork());
			if (first[0] < 0L && place.atWork() > 0) { first[0] = place.age(); }
			if (place.atWork() > 0) { most[1] = Math.max(most[1], (int) place.raiders.stream().filter(raider -> raider.getTarget() == player).count()); }
		});
		context.runAtTick(1800, () -> {
			place.close();
			System.out.println("[raid-tactics] standoff: first at work " + first[0] + " most " + most[0] + " watching " + most[1] + " health " + player.getHealth());
			context.assertTrue(first[0] > 600L, "the defender comes first: " + first[0]);
			context.assertTrue(most[0] >= 2 && most[0] <= 5 && most[1] >= 1, "some wreck, some watch: " + most[0] + ", " + most[1]);
			context.assertTrue(place.structures() >= 3 && place.fences() == 0, "wrecked: " + place.structures());
			context.complete();
		});
	}

	/** The raid's own round comes every five seconds. Whoever they saw before the first one, and then not again, used to be nobody's business. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_tactics_seen_early", required = true, tickLimit = 700)
	public void whoeverIsSeenOnTheWayInIsNotForgotten(TestContext context) {
		Settlement place = new Settlement(context, "seen on the way in", false, false);
		ServerPlayerEntity player = place.player(0, 18, 2, GameMode.SURVIVAL);
		player.setNoGravity(true);
		long[] first = {-1L};
		boolean[] seen = new boolean[1];
		context.runAtEveryTick(() -> {
			if (context.getTick() < 20L || place.closed) { return; }
			if (place.operation == null) {
				// The first round is then due 90 ticks later.
				if (place.world.getServer().getTicks() % 100 == 10) { place.attack(8); }
				return;
			}
			if (place.age() == 40L) { seen[0] = place.raiders.stream().anyMatch(raider -> raider.canSee(player)); }
			if (place.age() == 50L) { walls(place, Blocks.STONE.getDefaultState()); }
			if (first[0] < 0L && place.atWork() > 0) { first[0] = place.age(); }
			if (place.age() < 400L) { return; }
			walls(place, Blocks.AIR.getDefaultState());
			place.close();
			context.assertTrue(seen[0], "they see the defender on the way in");
			context.assertTrue(first[0] < 0L, "the defender comes first: " + first[0]);
			context.complete();
		});
	}

	/** Shuts in whoever is up there, on all sides. */
	private static void walls(Settlement place, BlockState state) {
		for (int x = -2; x <= 2; x++) {
			for (int y = 16; y <= 21; y++) {
				for (int z = 0; z <= 4; z++) { if (Math.abs(x) == 2 || y == 16 || y == 21 || z == 0 || z == 4) { place.set(x, y, z, state); } }
			}
		}
	}
}
