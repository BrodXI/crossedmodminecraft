package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.village.VillageFate;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.PoolStructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.structure.pool.SinglePoolElement;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** The boundary between records and bodies, and real village layouts, inside a running server. */
public final class PopulationGameTests implements FabricGameTest {
	/** Every test has its own people. The same ids again would clash with a body an earlier test has not let go of. */
	private static final java.util.concurrent.atomic.AtomicLong SEEDS = new java.util.concurrent.atomic.AtomicLong(77L);

	private record Fixture(PopulationDirector director, PopulationState state, PopulationGroup group) {
	}

	private static Fixture fixture(TestContext context, CrossedArchetype tier, int size) {
		for (BlockPos floor : BlockPos.iterate(new BlockPos(0, 1, 0), new BlockPos(7, 1, 7))) { context.setBlockState(floor, Blocks.STONE); }
		BlockPos centre = context.getAbsolutePos(new BlockPos(4, 2, 4));
		SplittableRandom random = new SplittableRandom(SEEDS.getAndIncrement());
		PopulationState state = new PopulationState();
		PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(random), centre.getX(), centre.getZ(), 0L);
		for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, random); }
		state.add(group);
		return new Fixture(new PopulationDirector(context.getWorld(), state, CrossedNomadConfig::new, 1L, true), state, group);
	}

	private static List<Crossed> embody(TestContext context, Fixture fixture) {
		List<Crossed> bodies = new ArrayList<>();
		for (PopulationMember member : List.copyOf(fixture.group.members())) {
			Crossed body = fixture.director.embody(fixture.group, member,
					context.getAbsolutePos(new BlockPos(2 + bodies.size() % 4, 2, 2 + bodies.size() / 4)));
			context.assertTrue(body != null, "a record must be able to become a body");
			body.setAiDisabled(true);
			bodies.add(body);
		}
		return bodies;
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_round_trip", required = true)
	public void leavingAndReturningKeepsEveryIndividual(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.PACK, 5);
		ServerWorld world = context.getWorld();
		List<Crossed> bodies = embody(context, fixture);
		List<UUID> ids = bodies.stream().map(Crossed::getUuid).toList();
		Crossed marked = bodies.get(2);
		marked.setHealth(7.0F);
		marked.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
		context.assertTrue(fixture.director.checkConsistency() == null, "bodies and records must agree: " + fixture.director.checkConsistency());

		for (int trip = 0; trip < 3; trip++) {
			for (Crossed body : bodies) { fixture.director.fold(fixture.group.member(body.getUuid()), body); }
			context.assertEquals(fixture.director.bodyCount(), 0, "nobody may stay behind");
			context.assertEquals(fixture.state.population(), 5, "folding must not lose or invent anybody");
			for (UUID id : ids) { context.assertTrue(world.getEntity(id) == null, "a folded body must be gone from the world"); }
			bodies = embody(context, fixture);
			context.assertEquals(bodies.stream().map(Crossed::getUuid).toList(), ids, "the same individuals must come back");
		}
		context.assertTrue(bodies.get(2).getEquippedStack(EquipmentSlot.HEAD).isOf(Items.GOLDEN_HELMET), "gear must survive the trip");
		context.assertTrue(bodies.get(2).getHealth() < bodies.get(2).getMaxHealth(), "a wound must not vanish at the edge of the world");
		context.assertTrue(fixture.director.checkConsistency() == null, "bodies and records must agree afterwards");
		bodies.forEach(Crossed::discard);
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_stale_copy", required = true)
	public void anOldCopyFromASavedChunkIsNotASecondPerson(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 1);
		PopulationDirector.attach(fixture.director);
		Crossed body = embody(context, fixture).get(0);
		NbtCompound chunkCopy = body.writeNbt(new NbtCompound());
		fixture.director.fold(fixture.group.members().get(0), body);

		Crossed copy = ModEntities.HUNTER_CROSSED.create(context.getWorld());
		copy.readNbt(chunkCopy);
		copy.setAiDisabled(true);
		context.getWorld().spawnEntity(copy);
		context.runAtTick(3L, () -> {
			PopulationDirector.detach(fixture.director);
			context.assertTrue(copy.isRemoved(), "a copy older than the record must disappear");
			context.assertEquals(fixture.state.population(), 1, "the person it was a copy of still exists once");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_death", required = true)
	public void aDeathIsFinalAndWitnessed(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 3);
		PopulationDirector.attach(fixture.director);
		List<Crossed> bodies = embody(context, fixture);
		Crossed victim = bodies.get(1);
		UUID id = victim.getUuid();
		victim.kill();
		context.runAtTick(30L, () -> {
			PopulationDirector.detach(fixture.director);
			context.assertEquals(fixture.state.population(), 2, "the dead leave the population");
			context.assertTrue(fixture.state.groupOf(id) == null, "nothing may bring them back");
			context.assertTrue(fixture.group.members().stream().allMatch(member -> member.memories().stream()
					.anyMatch(memory -> memory.kind() == PopulationMemory.Kind.DANGER)), "those who watched must remember the place");
			context.assertTrue(fixture.director.checkConsistency() == null, "bodies and records must agree");
			bodies.forEach(Crossed::discard);
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_heat", required = true)
	public void onlyThoseAPlayerKilledAreHeldAgainstThem(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 4);
		PopulationDirector.attach(fixture.director);
		List<Crossed> bodies = embody(context, fixture);
		var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "heat"), false);
		var player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), client.gameProfile(), client.syncedOptions());
		var sources = context.getWorld().getDamageSources();
		bodies.get(0).damage(sources.playerAttack(player), 1000.0F);
		bodies.get(1).damage(sources.playerAttack(player), 1.0F);
		bodies.get(1).kill();
		bodies.get(2).kill();
		PopulationDirector.detach(fixture.director);
		PopulationState.Losses losses = fixture.state.lostTo.get(player.getUuid());
		context.assertEquals(fixture.state.population(), 1, "three died");
		context.assertTrue(losses != null && Math.abs(losses.count - 2.0D) < 0.01D, "one struck down and one finished off by something else count, the third does not: "
				+ (losses == null ? "none" : losses.count));
		context.assertEquals(fixture.state.lostTo.size(), 1, "nobody else is blamed");
		bodies.forEach(Crossed::discard);
		context.complete();
	}

	/** A band on its way to a raid used to stop for every flock, often until the raid was called off. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_raid_flock", required = true, tickLimit = 300)
	public void onTheWayToARaidNobodyStopsForASheep(TestContext context) { flock(context, true); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_idle_flock", required = true, tickLimit = 300)
	public void withNowhereToBeTheyDoGoForTheSheep(TestContext context) { flock(context, false); }

	private static void flock(TestContext context, boolean raid) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 6);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				if (x == 0 || z == 0 || x == 7 || z == 7) { for (int y = 2; y < 5; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.BARRIER); } }
			}
		}
		if (raid) {
			BlockPos far = context.getAbsolutePos(new BlockPos(300, 2, 4));
			context.assertTrue(fixture.director.engine().orderRaid(fixture.group, UUID.randomUUID(), far.getX(), far.getY(), far.getZ()) != null, "the raid must start");
		}
		PopulationDirector.attach(fixture.director);
		List<Crossed> bodies = embody(context, fixture);
		var sheep = context.spawnMob(net.minecraft.entity.EntityType.SHEEP, new BlockPos(5, 2, 5));
		sheep.setAiDisabled(true);
		boolean[] tempted = new boolean[1];
		// The band has to know where it is going before anybody looks around.
		context.runAtTick(25L, () -> bodies.forEach(body -> body.setAiDisabled(false)));
		for (long tick = 26L; tick < 200L; tick++) {
			context.runAtTick(tick, () -> tempted[0] |= bodies.stream().anyMatch(body -> body.getTarget() == sheep));
		}
		context.runAtTick(201L, () -> {
			PopulationDirector.detach(fixture.director);
			bodies.forEach(Crossed::discard);
			sheep.discard();
			context.assertEquals(tempted[0], !raid, "somebody went for the sheep");
			context.complete();
		});
	}

	/** Whoever travelled into a river was put back on the bank they came from, again and again, until the raid was called off. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_river", required = true, tickLimit = 6000)
	public void aRiverOnTheWayIsSwumAcross(TestContext context) {
		// Longer than the ground a test gets to itself, and nobody moves where nothing is loaded.
		holdLoaded(context, 24, 8, true);
		for (int x = -1; x <= 24; x++) {
			for (int z = -1; z <= 8; z++) {
				boolean river = x >= 6 && x <= 15;
				context.setBlockState(new BlockPos(x, 0, z), Blocks.STONE);
				boolean edge = x == -1 || x == 24 || z == -1 || z == 8;
				context.setBlockState(new BlockPos(x, 1, z), river && !edge ? Blocks.WATER : Blocks.STONE);
				context.setBlockState(new BlockPos(x, 2, z), river && !edge ? Blocks.WATER : Blocks.STONE);
				for (int y = 3; y < 7; y++) { context.setBlockState(new BlockPos(x, y, z), edge ? Blocks.BARRIER : Blocks.AIR); }
			}
		}
		Crossed traveller = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 3, 4));
		BlockPos across = context.getAbsolutePos(new BlockPos(20, 3, 4));
		traveller.setRoamDestination(across, 1.12D);
		boolean[] over = new boolean[1];
		// Their own age counts: the test's clock runs before the land around them does.
		context.forEachRemainingTick(() -> {
			if (over[0]) { return; }
			boolean there = traveller.squaredDistanceTo(Vec3d.ofBottomCenter(across)) < 16.0D;
			if (!there && traveller.age < 700) { return; }
			over[0] = true;
			String where = traveller.getPos().subtract(Vec3d.of(context.getAbsolutePos(BlockPos.ORIGIN))) + " " + traveller.getTerrainDebugSummary();
			traveller.discard();
			holdLoaded(context, 24, 8, false);
			context.assertTrue(there, "still not across: " + where);
			context.complete();
		});
	}

	/** The only way over is far to the side, farther than anybody can see from where the ravine stops them. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_ravine", required = true, tickLimit = 8000)
	public void aRavineOnTheWayIsWalkedRound(TestContext context) {
		holdLoaded(context, 66, 48, true);
		for (int x = -1; x <= 66; x++) {
			for (int z = -1; z <= 48; z++) {
				boolean ravine = x >= 22 && x <= 27 && z < 42;
				boolean edge = x == -1 || x == 66 || z == -1 || z == 48;
				context.setBlockState(new BlockPos(x, 8, z), ravine && !edge ? Blocks.AIR : Blocks.STONE);
				// Also takes away the walls every test is given.
				for (int y = 9; y < 13; y++) { context.setBlockState(new BlockPos(x, y, z), edge ? Blocks.BARRIER : Blocks.AIR); }
			}
		}
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 6);
		BlockPos there = context.getAbsolutePos(new BlockPos(62, 9, 4));
		context.assertTrue(fixture.director.engine().orderRaid(fixture.group, UUID.randomUUID(), there.getX(), there.getY(), there.getZ()) != null, "the raid must start");
		List<Crossed> bodies = embody(context, fixture);
		for (int i = 0; i < bodies.size(); i++) {
			bodies.get(i).refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(3 + i % 3 * 2, 9, 3 + i / 3 * 2))), 0.0F, 0.0F);
			bodies.get(i).setAiDisabled(false);
		}
		PopulationDirector.attach(fixture.director);
		Crossed leader = bodies.stream().filter(body -> body.getUuid().equals(fixture.group.leaderId())).findFirst().orElseThrow();
		boolean[] over = new boolean[1];
		context.forEachRemainingTick(() -> {
			if (over[0]) { return; }
			boolean across = !leader.isRemoved() && leader.squaredDistanceTo(Vec3d.ofBottomCenter(there)) < 24.0D * 24.0D;
			if (!across && !leader.isRemoved() && leader.age < 1500 && fixture.group.raidId() != null) { return; }
			over[0] = true;
			String where = leader.getPos().subtract(Vec3d.of(context.getAbsolutePos(BlockPos.ORIGIN))) + " after " + leader.age + (leader.isRemoved() ? " gone" : "") + (fixture.group.raidId() == null ? " raid called off" : "");
			PopulationDirector.detach(fixture.director);
			bodies.forEach(Crossed::discard);
			holdLoaded(context, 66, 48, false);
			context.assertTrue(across, "never got round it: " + where);
			context.complete();
		});
	}

	/** The one villager left sits where nobody gets at them. They used to hang about for two days. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_village_left", required = true, tickLimit = 1500)
	public void aVillageWithNothingMoreToBeHadIsLeft(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 5);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				if (x == 0 || z == 0 || x == 7 || z == 7 || x == 5 && z >= 5 || z == 5 && x >= 5) { for (int y = 2; y < 6; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.BARRIER); } }
			}
		}
		context.setBlockState(new BlockPos(6, 4, 6), Blocks.BARRIER);
		var villager = context.spawnMob(net.minecraft.entity.EntityType.VILLAGER, new BlockPos(6, 2, 6));
		villager.setAiDisabled(true);
		villager.setInvulnerable(true);
		BlockPos centre = context.getAbsolutePos(new BlockPos(4, 2, 4));
		PopulationVillage village = new PopulationVillage(UUID.randomUUID(), centre.getX(), centre.getY(), centre.getZ(), 16, 3, false, PopulationVillage.State.PEACEFUL, context.getWorld().getTime());
		village.villagers = 1;
		fixture.state.villages.put(village.id(), village);
		fixture.group.assign(GroupObjective.INVADE_VILLAGE, village.x(), village.z(), Long.MAX_VALUE / 2L);
		fixture.group.subjectDiscovery = village.id();
		PopulationDirector.attach(fixture.director);
		List<Crossed> bodies = embody(context, fixture);
		bodies.forEach(body -> body.setAiDisabled(false));
		boolean[] still = new boolean[1];
		context.runAtTick(600L, () -> still[0] = fixture.group.objective() == GroupObjective.INVADE_VILLAGE);
		context.runAtTick(1400L, () -> {
			PopulationDirector.detach(fixture.director);
			boolean leaving = bodies.stream().filter(Crossed::isAlive).allMatch(Crossed::isWithdrawing);
			GroupObjective now = fixture.group.objective();
			bodies.forEach(Crossed::discard);
			villager.discard();
			context.assertTrue(still[0], "they have a good look around first");
			context.assertEquals(now, GroupObjective.RETREAT, "then they go");
			context.assertTrue(leaving, "all of them");
			context.complete();
		});
	}

	private static void holdLoaded(TestContext context, int x, int z, boolean loaded) {
		ChunkPos from = new ChunkPos(context.getAbsolutePos(new BlockPos(-1, 2, -1)));
		ChunkPos to = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
		ChunkPos.stream(from, to).forEach(chunk -> context.getWorld().setChunkForced(chunk.x, chunk.z, loaded));
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_base_evidence", required = true)
	public void aBaseIsOnlyFoundByLookingAtIt(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 1);
		Crossed witness = embody(context, fixture).get(0);
		witness.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(1, 2, 1))), 0.0F, 0.0F);
		var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "base-evidence"), false);
		var player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), client.gameProfile(), client.syncedOptions());
		var connection = new ClientConnection(NetworkSide.SERVERBOUND);
		var channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		try {
			player.changeGameMode(GameMode.SURVIVAL);
			Vec3d at = Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(6, 2, 4)));
			player.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
			context.setBlockState(new BlockPos(6, 2, 6), Blocks.CHEST);
			context.setBlockState(new BlockPos(5, 2, 6), Blocks.FURNACE);
			context.assertTrue(new BaseEvidence(context.getWorld()).seenBy(witness, player) == null, "a chest and a furnace are not yet a home");
			context.setBlockState(new BlockPos(4, 2, 6), Blocks.TORCH);
			context.assertTrue(new BaseEvidence(context.getWorld()).seenBy(witness, player) != null, "an open camp in plain sight is found");
			for (BlockPos wall : BlockPos.iterate(new BlockPos(0, 2, 3), new BlockPos(7, 6, 3))) { context.setBlockState(wall, Blocks.STONE); }
			context.assertTrue(new BaseEvidence(context.getWorld()).seenBy(witness, player) == null, "nobody sees a home through a wall");

			witness.refreshPositionAndAngles(at.x - 2.0D, at.y, at.z, 0.0F, 0.0F);
			context.assertTrue(witness.canTrackLiveTarget(player), "a player next to a Hunter is fair game");
			witness.setWithdrawing(true);
			context.assertTrue(!witness.canTrackLiveTarget(player), "somebody leaving must not stay for a player who lets them go");
			witness.setAttacker(player);
			context.assertTrue(witness.canTrackLiveTarget(player), "somebody leaving still defends themselves");
		} finally {
			context.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			witness.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_village_share", required = true)
	public void nineInTenVillagesAreAbandonedInEveryBiome(TestContext context) {
		ServerWorld world = context.getWorld();
		var structures = world.getRegistryManager().get(RegistryKeys.STRUCTURE);
		var chunks = world.getChunkManager();
		int total = 0;
		int abandoned = 0;
		SplittableRandom seeds = new SplittableRandom(2026L);
		for (String biome : List.of("plains", "desert", "savanna", "snowy", "taiga")) {
			var village = structures.get(Identifier.ofVanilla("village_" + biome));
			int here = 0;
			int all = 160;
			for (int i = 0; i < all; i++) {
				// A different world seed and place every time.
				StructureStart start = village.createStructureStart(world.getRegistryManager(), chunks.getChunkGenerator(),
						chunks.getChunkGenerator().getBiomeSource(), chunks.getNoiseConfig(), world.getStructureTemplateManager(),
						seeds.nextLong(), new ChunkPos(seeds.nextInt(-9000, 9000), seeds.nextInt(-9000, 9000)), 0, world, ignored -> true);
				context.assertTrue(start.hasChildren(), "village must lay out");
				boolean fallen = VillageWatcher.isAbandoned(start);
				if (fallen) { here++; }
				long wrong = start.getChildren().stream().filter(piece -> piece instanceof PoolStructurePiece pool
						&& pool.getPoolElement() instanceof SinglePoolElement element
						&& (fallen ? element.toString().contains("village/" + biome + "/villagers/") : element.toString().contains("/zombie/"))).count();
				context.assertEquals(wrong, 0L, "a village is either lived in or abandoned, never both");
				context.assertTrue(!fallen || start.getChildren().stream().filter(piece -> piece instanceof PoolStructurePiece pool
						&& pool.getPoolElement() instanceof SinglePoolElement element && element.toString().contains("/zombie/villagers/"))
						.allMatch(piece -> VillageFate.isZombieVillagerPiece((SinglePoolElement) ((PoolStructurePiece) piece).getPoolElement())),
						"zombie villager pieces must be left out");
			}
			com.branrod.crossednomad.CrossedNomad.LOGGER.info("[VillageShare] {}: {} of {} abandoned", biome, here, all);
			context.assertTrue(here >= all * 0.82D && here <= all * 0.97D, biome + ": " + here + " of " + all);
			total += all;
			abandoned += here;
		}
		context.assertTrue(Math.abs(abandoned / (double) total - 0.9D) < 0.035D, abandoned + " of " + total);
		context.complete();
	}
}
