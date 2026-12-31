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
		return fixture(context, tier, size, new CrossedNomadConfig());
	}

	private static Fixture fixture(TestContext context, CrossedArchetype tier, int size, CrossedNomadConfig config) {
		for (BlockPos floor : BlockPos.iterate(new BlockPos(0, 1, 0), new BlockPos(7, 1, 7))) { context.setBlockState(floor, Blocks.STONE); }
		BlockPos centre = context.getAbsolutePos(new BlockPos(4, 2, 4));
		SplittableRandom random = new SplittableRandom(SEEDS.getAndIncrement());
		PopulationState state = new PopulationState();
		PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(random), centre.getX(), centre.getZ(), 0L);
		for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, random); }
		state.add(group);
		return new Fixture(new PopulationDirector(context.getWorld(), state, () -> config, 1L, true), state, group);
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

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_rations", required = true)
	public void animalTargetRequiresCurrentFoodNeedButCivilianAndDefenseDoNot(TestContext context) {
		CrossedNomadConfig rules = new CrossedNomadConfig();
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 1, rules);
		PopulationDirector.attach(fixture.director);
		Crossed hunter = embody(context, fixture).getFirst();
		var sheep = context.spawnMob(net.minecraft.entity.EntityType.SHEEP, new BlockPos(5, 2, 5));
		var villager = context.spawnMob(net.minecraft.entity.EntityType.VILLAGER, new BlockPos(6, 2, 5));
		var wolf = context.spawnMob(net.minecraft.entity.EntityType.WOLF, new BlockPos(5, 2, 4));
		try {
			double day = fixture.director.engine().economy().needPerDay(fixture.group);
			fixture.group.food = 3 * day;
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == null, "a well-fed hunter cannot be assigned a sheep");
			hunter.setTarget(villager);
			context.assertTrue(hunter.getTarget() == villager, "villagers remain priority civilians even when well fed");
			fixture.group.food = 0.0D;
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == villager, "a food assignment must not divert an ongoing civilian fight");
			fixture.group.food = 3 * day;
			hunter.setTarget(null);
			context.assertTrue(hunter.damage(context.getWorld().getDamageSources().mobAttack(wolf), 2.0F), "a real wolf attack lands");
			hunter.setTarget(wolf);
			context.assertTrue(hunter.getTarget() == wolf, "can defend against the wolf that attacked");
			hunter.setAttacker(null);
			context.assertTrue(hunter.getTarget() == null, "self-defense must not turn into a hunt");
			fixture.group.food = 0.0D;
			rules.economy.economyEnabled = false;
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == null, "no food hunting when the economy is disabled");
			rules.economy.economyEnabled = true;
			hunter.setTarget(wolf);
			context.assertTrue(hunter.getTarget() == null, "hunger alone is no reason to kill a wolf");
			sheep.setBreedingAge(-24000);
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == null, "babies drop no meat");
			sheep.setBreedingAge(0);
			PopulationCamp home = new PopulationCamp(fixture.group.id(), false, fixture.group.x, fixture.group.z);
			home.food = 3 * day;
			fixture.state.camps.add(home);
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == null, "nearby camp provisions feed the group too");
			home.food = 0.0D;
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == sheep, "a hungry hunter can take real prey");
			fixture.group.food = 3 * day;
			fixture.group.hunger = 1.0D;
			context.assertTrue(hunter.getTarget() == null, "stop when provisions return, even before historical hunger decays");
			PopulationGroup party = new PopulationGroup(UUID.randomUUID(), fixture.group.x, fixture.group.z, 0);
			party.food = 0.0D;
			fixture.state.add(party);
			fixture.state.moveMember(fixture.group, party, fixture.group.member(hunter.getUuid()));
			hunter.setTarget(sheep);
			context.assertTrue(hunter.getTarget() == sheep, "a transferred hunter uses the new group's stores");
		} finally {
			PopulationDirector.detach(fixture.director);
			hunter.discard(); sheep.discard(); villager.discard(); wolf.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_harvest", required = true)
	public void sheepKillTransfersRealMeatOnceAndLeavesWool(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 1);
		PopulationDirector.attach(fixture.director);
		Crossed hunter = embody(context, fixture).getFirst();
		var sheep = context.spawnMob(net.minecraft.entity.EntityType.SHEEP, new BlockPos(5, 2, 5));
		sheep.setColor(net.minecraft.util.DyeColor.WHITE);
		var next = context.spawnMob(net.minecraft.entity.EntityType.SHEEP, new BlockPos(6, 2, 5));
		var noLoot = context.spawnMob(net.minecraft.entity.EntityType.COW, new BlockPos(4, 2, 5));
		var lootRule = context.getWorld().getGameRules().get(net.minecraft.world.GameRules.DO_MOB_LOOT);
		boolean oldLootRule = lootRule.get();
		try {
			fixture.group.food = 0.0D;
			lootRule.set(false, context.getWorld().getServer());
			hunter.setTarget(noLoot);
			context.assertTrue(hunter.getTarget() == null, "no pointless hunt with mob loot disabled");
			noLoot.damage(context.getWorld().getDamageSources().mobAttack(hunter), 1000F);
			context.assertTrue(fixture.group.food() == 0.0D, "no loot means no food");
			lootRule.set(true, context.getWorld().getServer());
			double before = fixture.director.engine().economy().needPerDay(fixture.group) * 1.95D;
			fixture.director.engine().economy().receive(fixture.group, before, 0.0D, PopulationState.Flow.BROUGHT);
			hunter.setTarget(sheep);
			hunter.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			context.assertTrue(sheep.damage(context.getWorld().getDamageSources().mobAttack(hunter), 1000F), "real killing blow");
			double gained = fixture.group.food() - before;
			// Vanilla adult sheep with no looting roll one or two meat items; this is the physical crate conversion rate.
			context.assertTrue(Math.abs(gained - 0.4D) < 1.0E-6D || Math.abs(gained - 0.8D) < 1.0E-6D, "credit matches one actual mutton roll");
			context.assertTrue(Math.abs(fixture.state.flow(PopulationState.Flow.PLUNDERED, true) - gained) < 1.0E-6D, "all harvested food credited once");
			context.assertTrue(fixture.director.engine().economy().audit() == null, "food and land books still balance");
			hunter.setTarget(next);
			context.assertTrue(hunter.getTarget() == null, "a successful hunt fed them; leave the next sheep alone");
			context.assertEquals(PopulationGroup.fromNbt(fixture.group.writeNbt()).food(), fixture.group.food(), "meat is ordinary persistent group food");
			var items = context.getWorld().getEntitiesByClass(net.minecraft.entity.ItemEntity.class, sheep.getBoundingBox().expand(1.0D), e -> true);
			context.assertTrue(items.stream().noneMatch(e -> e.getStack().isOf(Items.MUTTON)), "consumed mutton must not drop a duplicate");
			context.assertTrue(items.stream().anyMatch(e -> e.getStack().isOf(Items.WHITE_WOOL)), "ordinary non-food drops stay on the ground");
		} finally {
			PopulationDirector.detach(fixture.director);
			lootRule.set(oldLootRule, context.getWorld().getServer());
			hunter.discard(); sheep.discard(); next.discard(); noLoot.discard();
		}
		context.complete();
	}

	/** A band on its way to a raid used to stop for every flock, often until the raid was called off. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_raid_flock", required = true, tickLimit = 300)
	public void onTheWayToARaidNobodyStopsForASheep(TestContext context) { flock(context, true, true); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_idle_flock", required = true, tickLimit = 300)
	public void withNowhereToBeTheyDoGoForTheSheep(TestContext context) { flock(context, false, true); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_fed_flock", required = true, tickLimit = 300)
	public void wellFedRoamersIgnoreNearbySheep(TestContext context) { flock(context, false, false); }

	private static void flock(TestContext context, boolean raid, boolean hungry) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 6);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				if (x == 0 || z == 0 || x == 7 || z == 7) { for (int y = 2; y < 5; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.BARRIER); } }
			}
		}
		fixture.group.food = hungry ? 0.0D : 3.0D * fixture.director.engine().economy().needPerDay(fixture.group);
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
			context.assertEquals(tempted[0], hungry && !raid, "only a hungry, unoccupied band hunts the sheep");
			if (!hungry || raid) { context.assertTrue(sheep.getHealth() == sheep.getMaxHealth(), "nobody injured the sheep"); }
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

	/** It used to be over for everybody at the place as soon as one of them was killed. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "population_raid_defenders", required = true, tickLimit = 200)
	public void aRaidGoesOnUntilTheLastDefenderHasFallen(TestContext context) {
		Fixture fixture = fixture(context, CrossedArchetype.HUNTER, 6);
		ServerWorld world = context.getWorld();
		BlockPos place = context.getAbsolutePos(new BlockPos(4, 2, 4));
		var owner = CampLifeGameTests.Guest.join(world, Vec3d.ofBottomCenter(place), GameMode.SURVIVAL, "owner");
		var friend = CampLifeGameTests.Guest.join(world, Vec3d.ofBottomCenter(place.east()), GameMode.SURVIVAL, "friend");
		var watching = CampLifeGameTests.Guest.join(world, Vec3d.ofBottomCenter(place.west()), GameMode.CREATIVE, "watching");
		// The game protects whoever has just joined for three seconds.
		context.runAtTick(80L, () -> {
			List<Crossed> bodies = embody(context, fixture);
			PopulationDirector.attach(fixture.director);
			try {
				UUID raid = fixture.director.engine().orderRaid(fixture.group, owner.player().getUuid(), place.getX(), place.getY(), place.getZ()).id();
				var blow = world.getDamageSources().mobAttack(bodies.getFirst());
				owner.player().damage(blow, 1000.0F);
				context.assertTrue(owner.player().isDead(), "the owner is dead");
				context.assertTrue(fixture.state.raid(raid) != null, "the other one is still there, so it goes on");
				// Whoever comes back to their bed in the place does not make it endless.
				owner.player().setHealth(20.0F);
				friend.player().damage(blow, 1000.0F);
				context.assertTrue(fixture.state.raid(raid) == null, "everybody has fallen once, so it is over");
				context.assertEquals(fixture.state.metric(PopulationState.Metric.RAIDS_SUCCEEDED), 1, "and they have won");
			} finally {
				PopulationDirector.detach(fixture.director);
				bodies.forEach(Crossed::discard);
				owner.leave();
				friend.leave();
				watching.leave();
			}
			context.complete();
		});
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
