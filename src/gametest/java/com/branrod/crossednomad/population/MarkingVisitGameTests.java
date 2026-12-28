package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.HeadStakeBlockEntity;
import com.branrod.crossednomad.registry.ModBlocks;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Marking visits against a real hut: outside walls only, made by hand by somebody who walked there, or found after a night. */
public final class MarkingVisitGameTests implements FabricGameTest {
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("marking_visits", Comparator.comparingLong(ChunkPos::toLong), 1200);
	private static final int HALF = 18;

	/** A plank hut on a stone deck high above the other tests, so that nothing else is in reach. */
	/** Every test has its own people. The same ids again would clash with a body an earlier test has not let go of. */
	private static final java.util.concurrent.atomic.AtomicLong SEEDS = new java.util.concurrent.atomic.AtomicLong(5L);

	private static final class Site {
		final ServerWorld world;
		final BlockPos centre;
		final PopulationState state = new PopulationState();
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random = new SplittableRandom(SEEDS.getAndIncrement());
		PopulationDirector director;
		PopulationGroup crew;

		Site(TestContext context) {
			this.world = context.getWorld();
			this.centre = context.getAbsolutePos(new BlockPos(4, 60, 4));
			for (int dx = -48; dx <= 48; dx += 16) {
				for (int dz = -48; dz <= 48; dz += 16) {
					ChunkPos chunk = new ChunkPos(this.centre.add(dx, 0, dz));
					this.world.getChunkManager().addTicket(TICKET, chunk, 2, chunk);
					this.world.getChunk(chunk.x, chunk.z);
				}
			}
			for (BlockPos pos : BlockPos.iterate(this.centre.add(-HALF, -1, -HALF), this.centre.add(HALF, -1, HALF))) { this.world.setBlockState(pos, Blocks.STONE.getDefaultState()); }
			for (BlockPos pos : BlockPos.iterate(this.centre.add(-3, 0, -3), this.centre.add(3, 3, 3))) {
				boolean shell = Math.abs(pos.getX() - this.centre.getX()) == 3 || Math.abs(pos.getZ() - this.centre.getZ()) == 3 || pos.getY() == this.centre.getY() + 3;
				this.world.setBlockState(pos, shell ? Blocks.OAK_PLANKS.getDefaultState() : Blocks.AIR.getDefaultState());
			}
		}

		void crewCampedAt(double x, double z) {
			this.director = new PopulationDirector(this.world, this.state, () -> this.config, 1L, true);
			this.crew = new PopulationGroup(PopulationSeeder.uuid(this.random), x, z, 0L);
			for (int i = 0; i < 6; i++) { PopulationSeeder.add(this.crew, CrossedArchetype.HUNTER, this.random); }
			this.crew.leader();
			this.state.add(this.crew);
		}

		PopulationMemory base(UUID survivor) {
			return new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.BASE, this.crew.leaderId(), survivor,
					this.centre.getX(), this.centre.getY(), this.centre.getZ(), 0L, 0, 1.0F, 0);
		}

		boolean insideHut(BlockPos pos) {
			// Once it has been torn down its floor is open ground like any other.
			return this.world.getBlockState(this.centre.up(3)).isOf(Blocks.OAK_PLANKS)
					&& Math.abs(pos.getX() - this.centre.getX()) < 3 && Math.abs(pos.getZ() - this.centre.getZ()) < 3;
		}

		/** Marked faces around the hut, by block. Fails on any mark that faces into the hut. */
		Map<BlockPos, List<Direction>> marks(TestContext context) {
			Map<BlockPos, List<Direction>> found = new HashMap<>();
			for (BlockPos pos : BlockPos.iterate(this.centre.add(-HALF, -1, -HALF), this.centre.add(HALF, 5, HALF))) {
				for (Direction face : BaseMarkings.get(this.world, pos).faces().keySet()) {
					context.assertTrue(!insideHut(pos.offset(face)), "nobody may mark the inside of a closed hut");
					found.computeIfAbsent(pos.toImmutable(), ignored -> new ArrayList<>()).add(face);
				}
			}
			return found;
		}

		void clear() {
			for (BlockPos pos : BlockPos.iterate(this.centre.add(-HALF, -1, -HALF), this.centre.add(HALF, 6, HALF))) {
				if (!this.world.getBlockState(pos).isAir()) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
		}
	}

	private record Guest(ServerPlayerEntity player, EmbeddedChannel channel) {
		static Guest join(ServerWorld world, Vec3d at, float yaw) {
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "marked-one"), false);
			var player = new ServerPlayerEntity(world.getServer(), world, client.gameProfile(), client.syncedOptions());
			var connection = new ClientConnection(NetworkSide.SERVERBOUND);
			var channel = new EmbeddedChannel(connection);
			world.getServer().getPlayerManager().onPlayerConnect(connection, player, client);
			player.changeGameMode(GameMode.CREATIVE);
			player.setNoGravity(true);
			player.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0.0F);
			player.setHeadYaw(yaw);
			return new Guest(player, channel);
		}

		void leave() {
			this.player.getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "marking_plan", required = true)
	public void everyStageMarksOnlyTheOutside(TestContext context) {
		Site site = new Site(context);
		for (int stage = 1; stage <= 4; stage++) {
			for (int round = 0; round < 6; round++) {
				int made = MarkingPlan.paintVisit(site.world, site.centre, stage, null, site.config.warnings);
				Map<BlockPos, List<Direction>> marks = site.marks(context);
				context.assertTrue(made > 0 && !marks.isEmpty(), "stage " + stage + " must leave something");
				if (stage == 3) {
					context.assertTrue(marks.entrySet().stream().filter(entry -> site.world.getBlockState(entry.getKey()).isOf(Blocks.OAK_PLANKS)).count() >= 4,
							"the last visit leaves the whole ring on the house");
				}
				for (BlockPos pos : marks.keySet()) { BaseMarkings.wash(site.world, pos); }
			}
		}
		site.clear();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "marking_stake", required = true)
	public void theLastVisitCanLeaveTheSurvivorsOwnHead(TestContext context) {
		Site site = new Site(context);
		site.config.warnings.namedStakeChance = 1.0D;
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(site.centre), 0.0F);
		try {
			MarkingPlan.paintVisit(site.world, site.centre, 3, guest.player().getUuid(), site.config.warnings);
			BlockPos stake = null;
			for (BlockPos pos : BlockPos.iterate(site.centre.add(-HALF, 0, -HALF), site.centre.add(HALF, 0, HALF))) {
				if (site.world.getBlockState(pos).isOf(ModBlocks.HEAD_STAKE)) { stake = pos.toImmutable(); }
			}
			context.assertTrue(stake != null, "the last visit must plant its stake");
			NbtOwner.assertOwner(context, (HeadStakeBlockEntity) site.world.getBlockEntity(stake), guest.player());
			Direction looks = site.world.getBlockState(stake).get(HeadStakeBlock.FACING);
			BlockPos ahead = stake.offset(looks, 4);
			context.assertTrue(site.world.getBlockState(ahead).isOf(Blocks.OAK_PLANKS), "the head must look at the house");
		} finally {
			guest.leave();
			site.clear();
		}
		context.complete();
	}

	private static final class NbtOwner {
		static void assertOwner(TestContext context, HeadStakeBlockEntity stake, ServerPlayerEntity player) {
			var profile = stake.createNbt(context.getWorld().getRegistryManager()).getCompound("profile");
			context.assertEquals(profile.getString("name"), player.getGameProfile().getName(), "the head must be the survivor's");
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "marking_by_hand", tickLimit = 900, required = true)
	public void somebodyWalksUpAndMarksTheWallByHand(TestContext context) {
		Site site = new Site(context);
		site.crewCampedAt(site.centre.getX() + 240.0D, site.centre.getZ());
		PopulationMemory base = site.base(null);
		site.crew.warning = new PopulationWarning(base, 3, 0L);
		PopulationGroup detail = new PopulationGroup(PopulationSeeder.uuid(site.random), site.centre.getX() - 15, site.centre.getZ(), 0L);
		site.state.groups.put(detail.id(), detail);
		site.state.moveMember(site.crew, detail, site.crew.members().get(5));
		detail.parent = site.crew.id();
		detail.markStage = 2;
		detail.assign(GroupObjective.MARK, base.x(), base.z(), 1_000_000L);
		site.crew.warning.detail = detail.id();
		site.crew.warning.lastNight = Math.floorDiv(site.world.getTimeOfDay(), PopulationEngine.DAY);
		site.crew.assign(GroupObjective.CAMP, site.crew.x, site.crew.z, 1_000_000L);
		PopulationDirector.attach(site.director);
		Crossed body = site.director.embody(detail, detail.leader(), site.centre.add(-15, 0, 0));
		Vec3d[] last = {body.getPos()};
		int[] known = {0};
		context.runAtEveryTick(() -> {
			context.assertTrue(body.isAlive(), "the visitor must survive the visit");
			context.assertTrue(body.getPos().distanceTo(last[0]) < 1.0D, "nobody may teleport");
			last[0] = body.getPos();
			if (context.getTick() % 20 == 0) {
				Map<BlockPos, List<Direction>> marks = site.marks(context);
				if (marks.size() > known[0]) {
					known[0] = marks.size();
					context.assertTrue(marks.keySet().stream().anyMatch(pos -> body.getPos().isInRange(Vec3d.ofCenter(pos), 5.5D)), "marks are only made within arm's reach");
				}
			}
			if (detail.objective() != GroupObjective.MARK) {
				context.assertTrue(known[0] > 0, "the visitor must have marked something");
				context.assertEquals(detail.objective(), GroupObjective.REPORT, "afterwards they go back to the camp");
				PopulationDirector.detach(site.director);
				body.discard();
				site.clear();
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "marking_overnight", tickLimit = 100, required = true)
	public void marksFromAnUnwatchedNightAreNeverPaintedInFrontOfSomebody(TestContext context) {
		Site site = new Site(context);
		site.crewCampedAt(site.centre.getX() + 240.0D, site.centre.getZ());
		// A bare deck and somebody hovering over the middle of it sees every place there is.
		for (BlockPos pos : BlockPos.iterate(site.centre.add(-3, 0, -3), site.centre.add(3, 3, 3))) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState()); }
		for (BlockPos pos : BlockPos.iterate(site.centre.add(6, 0, -1), site.centre.add(6, 3, 1))) { site.world.setBlockState(pos, Blocks.OAK_PLANKS.getDefaultState()); }
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(site.centre.add(0, 8, 0)), 0.0F);
		MarkingVisits visits = new MarkingVisits(site.world, site.state, site.director.engine(), () -> site.config, new Sneaking(site.world));
		try {
			site.state.pendingMarks.add(new PendingMarks(site.centre.getX(), site.centre.getY(), site.centre.getZ(), 1, false, false, null, 0L));
			for (int pulse = 0; pulse < 10; pulse++) { visits.settle(); }
			int seen = 0;
			for (BlockPos pos : BlockPos.iterate(site.centre.add(-HALF, -1, -HALF), site.centre.add(HALF, 5, HALF))) {
				for (Direction face : BaseMarkings.get(site.world, pos).faces().keySet()) {
					if (face == Direction.UP || face == Direction.WEST) { seen++; }
				}
			}
			context.assertEquals(seen, 0, "nothing may appear on a wall somebody is looking at");
		} finally {
			guest.leave();
		}
		if (!site.state.pendingMarks.isEmpty()) { visits.settle(); }
		context.assertTrue(site.state.pendingMarks.isEmpty(), "once nobody looks the marks are there");
		context.assertTrue(!site.marks(context).isEmpty(), "the night must have left a trace");
		site.clear();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "marking_no_hunting", required = true)
	public void somebodyOnAnErrandDoesNotHuntAnimals(TestContext context) {
		var visitor = context.spawnEntity(com.branrod.crossednomad.registry.ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		var sheep = context.spawnEntity(net.minecraft.entity.EntityType.SHEEP, new BlockPos(4, 2, 4));
		visitor.setAiDisabled(true);
		PopulationState state = new PopulationState();
		PopulationDirector director = new PopulationDirector(context.getWorld(), state, CrossedNomadConfig::new, 1L, true);
		PopulationDirector.attach(director);
		try {
			director.adopt(visitor);
			state.groupOf(visitor.getUuid()).food = 0.0D;
			visitor.setTarget(sheep);
			context.assertTrue(visitor.getTarget() == sheep, "a hungry visitor initially hunts");
			visitor.setWithdrawing(true);
			context.assertTrue(visitor.getTarget() == null, "setting out drops the hunt");
			visitor.setTarget(sheep);
			context.assertTrue(visitor.getTarget() == null, "and no new one begins on the way");
			visitor.setWithdrawing(false);
			visitor.setTarget(sheep);
			context.assertTrue(visitor.getTarget() == sheep, "after the errand a hungry member can hunt again");
		} finally {
			PopulationDirector.detach(director);
			visitor.discard();
			sheep.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "watching_plan", required = true)
	public void signsOfBeingWatchedNeverLookLikeAWarning(TestContext context) {
		Site site = new Site(context);
		// Trees out in the open, where the first visit leaves its trace, and a window to look through.
		for (int dy = 0; dy < 4; dy++) { site.world.setBlockState(site.centre.add(10, dy, 0), Blocks.OAK_LOG.getDefaultState()); }
		site.world.setBlockState(site.centre.add(3, 1, 0), Blocks.GLASS.getDefaultState());
		UUID crows = new UUID(0L, 5L);
		boolean[] signed = {false};
		for (int level = 1; level <= MarkingPlan.CLOSEST_WATCH; level++) {
			for (int round = 0; round < 8; round++) {
				int made = MarkingPlan.paintWatch(site.world, site.centre, level, crows, site.config.warnings);
				Map<BlockPos, List<Direction>> marks = site.marks(context);
				context.assertTrue(made > 0 && !marks.isEmpty(), "level " + level + " must leave something");
				for (BlockPos pos : marks.keySet()) {
					for (var piece : BaseMarkings.get(site.world, pos).faces().values()) {
						context.assertTrue(!piece.tile().getPath().contains("cross_"), "a painted cross belongs to a warning, level " + level);
						context.assertTrue(!piece.tile().getPath().contains("_fresh"), "nobody has bled here lately");
						signed[0] |= piece.tile().getPath().contains("crew_crows");
					}
					BaseMarkings.wash(site.world, pos);
				}
			}
			if (level == 1) { context.assertTrue(!signed[0], "the first sign does not say whose it is"); }
		}
		context.assertTrue(signed[0], "a named crew signs once it feels at home");
		for (int stage = 1; stage <= 3; stage++) {
			MarkingPlan.paintVisit(site.world, site.centre, stage, null, site.config.warnings);
			boolean cross = false;
			for (BlockPos pos : site.marks(context).keySet()) {
				cross |= BaseMarkings.get(site.world, pos).faces().values().stream().anyMatch(piece -> piece.tile().getPath().contains("cross_") && piece.tile().getPath().contains("_fresh"));
				BaseMarkings.wash(site.world, pos);
			}
			context.assertTrue(cross, "every warning shows a cross in fresh blood, visit " + stage);
		}
		site.clear();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "watching_by_hand", tickLimit = 1200, required = true)
	public void aScoutWalksUpLeavesASignAndGoesHome(TestContext context) {
		Site site = new Site(context);
		site.crewCampedAt(site.centre.getX() + 240.0D, site.centre.getZ());
		PopulationWatch watch = site.crew.watch = new PopulationWatch(site.base(null), site.crew.leaderId(), 0L);
		PopulationGroup scout = new PopulationGroup(PopulationSeeder.uuid(site.random), site.centre.getX() - 15, site.centre.getZ(), 0L);
		site.state.groups.put(scout.id(), scout);
		site.state.moveMember(site.crew, scout, site.crew.members().get(5));
		scout.parent = site.crew.id();
		scout.markStage = 2;
		scout.assign(GroupObjective.STALK, watch.base().x(), watch.base().z(), 1_000_000L);
		watch.scout = scout.id();
		PopulationDirector.attach(site.director);
		Crossed body = site.director.embody(scout, scout.leader(), site.centre.add(-15, 0, 0));
		Vec3d[] last = {body.getPos()};
		context.runAtEveryTick(() -> {
			context.assertTrue(body.isAlive(), "the scout must survive the visit");
			context.assertTrue(body.getPos().distanceTo(last[0]) < 1.0D, "nobody may teleport");
			last[0] = body.getPos();
			if (scout.objective() != GroupObjective.STALK) {
				context.assertEquals(scout.objective(), GroupObjective.REPORT, "afterwards they go back to their own");
				context.assertTrue(!site.marks(context).isEmpty(), "the scout must have left a sign");
				context.assertEquals(site.state.metric(PopulationState.Metric.WATCH_SIGNS), 1, "one sign is counted once");
				context.assertEquals(site.state.metric(PopulationState.Metric.WARNINGS_BEGUN) + site.state.metric(PopulationState.Metric.RAIDS_LAUNCHED), 0, "and no raid comes of it");
				PopulationDirector.detach(site.director);
				body.discard();
				site.clear();
				context.complete();
			}
		});
	}

	/** Runs a Hunter towards a survivor standing in their open camp. */
	private static void meetAtHome(TestContext context, double silent, java.util.function.BiPredicate<Site, Crossed> done) {
		Site site = new Site(context);
		site.config.watching.hunterSilentChance = silent;
		BlockPos camp = site.centre.add(0, 0, -7);
		site.world.setBlockState(camp.add(1, 0, 1), Blocks.CHEST.getDefaultState());
		site.world.setBlockState(camp.add(-1, 0, 1), Blocks.FURNACE.getDefaultState());
		site.world.setBlockState(camp.add(2, 0, -1), Blocks.TORCH.getDefaultState());
		site.director = new PopulationDirector(site.world, site.state, () -> site.config, 1L, true);
		site.crew = new PopulationGroup(PopulationSeeder.uuid(site.random), site.centre.getX() + 16, site.centre.getZ() - 15, 0L);
		PopulationSeeder.add(site.crew, CrossedArchetype.HUNTER, site.random);
		site.crew.leader();
		site.state.add(site.crew);
		site.crew.assign(GroupObjective.ROAM, camp.getX(), camp.getZ(), 1_000_000L);
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(camp), 90.0F);
		guest.player().changeGameMode(GameMode.SURVIVAL);
		PopulationDirector.attach(site.director);
		Crossed body = site.director.embody(site.crew, site.crew.leader(), site.centre.add(16, 0, -15));
		context.runAtEveryTick(() -> {
			if (done.test(site, body)) {
				PopulationDirector.detach(site.director);
				guest.leave();
				body.discard();
				for (BlockPos pos : List.of(camp.add(1, 0, 1), camp.add(-1, 0, 1), camp.add(2, 0, -1))) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState()); }
				site.clear();
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "spying_silent", tickLimit = 900, required = true)
	public void aHunterWhoComesUponAHomeWatchesAndLeaves(TestContext context) {
		boolean[] spied = {false};
		int[] fighting = {0};
		meetAtHome(context, 1.0D, (site, body) -> {
			context.assertTrue(body.isAlive(), "nobody was hurt");
			fighting[0] = body.getTarget() instanceof ServerPlayerEntity ? fighting[0] + 1 : 0;
			// Whoever looks up between two rounds of thought has half a second to think better of it.
			context.assertTrue(fighting[0] <= 25, "a silent observer must not go for the survivor");
			if (site.crew.objective() == GroupObjective.SPY && !spied[0]) {
				spied[0] = true;
				context.assertTrue(site.crew.leader().memories().stream().anyMatch(memory -> memory.kind() == PopulationMemory.Kind.BASE), "they know the place now");
			}
			return spied[0] && (site.crew.objective() == GroupObjective.RETREAT || site.crew.objective() == GroupObjective.REPORT);
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "spying_shot", tickLimit = 400, required = true)
	public void aWatcherWhoIsShotFromAfarDoesNotStayPut(TestContext context) {
		long[] shot = {-1L};
		meetAtHome(context, 1.0D, (site, body) -> {
			if (shot[0] < 0L && site.crew.objective() == GroupObjective.SPY && body.isSneaking()) {
				ServerPlayerEntity archer = (ServerPlayerEntity) site.world.getClosestPlayer(body, 64.0D);
				context.assertTrue(archer != null && archer.distanceTo(body) > 8.0F, "the archer stands well out of reach");
				var arrow = new net.minecraft.entity.projectile.ArrowEntity(site.world, archer, new net.minecraft.item.ItemStack(net.minecraft.item.Items.ARROW), null);
				context.assertTrue(body.damage(site.world.getDamageSources().arrow(arrow, archer), 3.0F), "the arrow hurts");
				shot[0] = context.getTick();
			}
			if (shot[0] < 0L || context.getTick() < shot[0] + 40L) { return false; }
			context.assertTrue(body.getTarget() instanceof ServerPlayerEntity || site.crew.objective() == GroupObjective.RETREAT
					|| site.crew.objective() == GroupObjective.REPORT, "two seconds after an arrow they fight or flee, but it is " + site.crew.objective());
			context.assertTrue(!body.isSneaking() || body.getTarget() != null, "there is nothing left to hide");
			return true;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "spying_hothead", tickLimit = 400, required = true)
	public void aHotHeadedHunterStillAttacks(TestContext context) {
		meetAtHome(context, 0.0D, (site, body) -> body.getTarget() instanceof ServerPlayerEntity);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "sneaking_watched", tickLimit = 1200, required = true)
	public void aScoutStaysDownWhileSomebodyLooks(TestContext context) {
		Site site = new Site(context);
		site.crewCampedAt(site.centre.getX() + 240.0D, site.centre.getZ());
		PopulationWatch watch = site.crew.watch = new PopulationWatch(site.base(null), site.crew.leaderId(), 0L);
		PopulationGroup scout = new PopulationGroup(PopulationSeeder.uuid(site.random), site.centre.getX() + 16, site.centre.getZ(), 0L);
		site.state.groups.put(scout.id(), scout);
		site.state.moveMember(site.crew, scout, site.crew.members().get(5));
		scout.parent = site.crew.id();
		scout.markStage = 2;
		scout.assign(GroupObjective.STALK, watch.base().x(), watch.base().z(), 1_000_000L);
		watch.scout = scout.id();
		// From above the hut, facing east where the scout comes from.
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(site.centre.add(0, 5, 0)), -90.0F);
		PopulationDirector.attach(site.director);
		Crossed body = site.director.embody(scout, scout.leader(), site.centre.add(16, 0, 0));
		Vec3d[] down = {null};
		boolean[] hid = {false};
		context.runAtEveryTick(() -> {
			hid[0] |= body.getRoamDestination() != null;
			if (down[0] == null && body.isSneaking()) { down[0] = body.getPos(); }
			if (context.getTick() == 200) {
				context.assertTrue(body.isSneaking(), "they crouch this close to a house");
				context.assertTrue(site.marks(context).isEmpty(), "nothing is painted under somebody's eyes");
				context.assertTrue(hid[0] || body.getPos().distanceTo(down[0]) < 1.0D, "with nowhere to hide they keep still, but moved "
						+ body.getPos().subtract(down[0]));
				guest.player().setHeadYaw(90.0F);
			}
			if (context.getTick() > 200 && scout.objective() != GroupObjective.STALK) {
				context.assertTrue(!site.marks(context).isEmpty(), "behind their back the sign is made");
				PopulationDirector.detach(site.director);
				guest.leave();
				body.discard();
				site.clear();
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "sneaking_shot", tickLimit = 1200, required = true)
	public void aScoutWhoIsShotGivesUpAndGoesHome(TestContext context) {
		Site site = new Site(context);
		site.crewCampedAt(site.centre.getX() + 240.0D, site.centre.getZ());
		PopulationWatch watch = site.crew.watch = new PopulationWatch(site.base(null), site.crew.leaderId(), 0L);
		PopulationGroup scout = new PopulationGroup(PopulationSeeder.uuid(site.random), site.centre.getX() + 16, site.centre.getZ(), 0L);
		site.state.groups.put(scout.id(), scout);
		site.state.moveMember(site.crew, scout, site.crew.members().get(5));
		scout.parent = site.crew.id();
		scout.markStage = 2;
		scout.assign(GroupObjective.STALK, watch.base().x(), watch.base().z(), 1_000_000L);
		watch.scout = scout.id();
		// From above the hut, facing east where the scout comes from.
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(site.centre.add(0, 5, 0)), -90.0F);
		PopulationDirector.attach(site.director);
		Crossed body = site.director.embody(scout, scout.leader(), site.centre.add(16, 0, 0));
		context.runAtEveryTick(() -> {
			if (context.getTick() == 60) {
				context.assertEquals(scout.objective(), GroupObjective.STALK, "still at it");
				var arrow = new net.minecraft.entity.projectile.ArrowEntity(site.world, guest.player(), new net.minecraft.item.ItemStack(net.minecraft.item.Items.ARROW), null);
				context.assertTrue(body.damage(site.world.getDamageSources().arrow(arrow, guest.player()), 3.0F), "the arrow hurts");
			}
			if (context.getTick() == 110) {
				context.assertEquals(scout.objective(), GroupObjective.REPORT, "found out, they go home");
				context.assertTrue(!body.isSneaking(), "there is nothing left to hide");
				PopulationDirector.detach(site.director);
				guest.leave();
				body.discard();
				site.clear();
				context.complete();
			}
		});
	}
}
