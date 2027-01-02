package com.branrod.crossednomad.population;

import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SceneMenu.From;
import com.branrod.crossednomad.population.SceneMenu.Scene;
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
import net.minecraft.util.math.ColumnPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;

/** What the scene menu brings, what it takes away again, and when it says no. How the scenes play out on natural land is for the soak. */
public final class SceneMenuGameTests implements FabricGameTest {
	/** Ticks fly by in tests, but the land is loaded in real time: on a busy machine 400 were over within a second. */
	private static final int LOADING = 6000;
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("scene_menu", Comparator.comparingLong(ChunkPos::toLong), LOADING + 3200);

	/** Somebody alone on the open ground of the test world, in a population of its own without anybody in it. */
	private static final class Site {
		final ServerWorld world;
		final PopulationState state = new PopulationState();
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final PopulationDirector director;
		final ServerPlayerEntity player;
		private final EmbeddedChannel channel;

		Site(TestContext context) { this(context, true); }

		/** @param always whether the population goes on whatever the world's rules say */
		Site(TestContext context, boolean always) {
			this.world = context.getWorld();
			BlockPos at = context.getAbsolutePos(new BlockPos(4, 0, 4));
			for (int dx = -144; dx <= 144; dx += 16) {
				for (int dz = -144; dz <= 144; dz += 16) {
					ChunkPos chunk = new ChunkPos(at.add(dx, 0, dz));
					this.world.getChunkManager().addTicket(TICKET, chunk, 2, chunk);
					this.world.getChunk(chunk.x, chunk.z);
				}
			}
			this.director = new PopulationDirector(this.world, this.state, () -> this.config, 1L, always);
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "scene-starter"), false);
			this.player = new ServerPlayerEntity(this.world.getServer(), this.world, client.gameProfile(), client.syncedOptions());
			var connection = new ClientConnection(NetworkSide.SERVERBOUND);
			this.channel = new EmbeddedChannel(connection);
			this.world.getServer().getPlayerManager().onPlayerConnect(connection, this.player, client);
			this.player.changeGameMode(GameMode.CREATIVE);
			this.player.refreshPositionAndAngles(at.getX(), this.world.getTopY(Heightmap.Type.MOTION_BLOCKING, at.getX(), at.getZ()), at.getZ(), 0.0F, 0.0F);
		}

		SceneMenu.Outcome start(Scene scene, int people) { return SceneMenu.start(this.director, this.config, this.player, SceneMenu.Wish.usual(scene, people)); }

		SceneMenu.Outcome startAt(Scene scene, ColumnPos spot) { return SceneMenu.start(this.director, this.config, this.player, SceneMenu.Wish.usual(scene, scene.people()).at(spot)); }

		long staged() { return this.state.groups().stream().flatMap(group -> group.members().stream()).filter(member -> member.staged).count(); }

		/** Land that has just been loaded does not tick yet, and nobody is set down there before it does. */
		void onceItTicks(TestContext context, Runnable then) {
			boolean[] begun = {false};
			context.forEachRemainingTick(() -> {
				if (begun[0] || !ticks()) { return; }
				begun[0] = true;
				try { then.run(); } finally { leave(); }
				context.complete();
			});
		}

		boolean ticks() {
			for (int dx = -128; dx <= 128; dx += 16) {
				for (int dz = -128; dz <= 128; dz += 16) { if (!this.world.shouldTickEntity(this.player.getBlockPos().add(dx, 0, dz))) { return false; } }
			}
			return true;
		}

		void leave() {
			this.director.dismissStaged();
			this.world.getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_start", tickLimit = LOADING, required = true)
	public void theyComeOutOfSightAndKnowWhatTheyAreAfter(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			for (Scene scene : new Scene[] {Scene.PACK, Scene.HUNT, Scene.CREW, Scene.RAID}) {
				SceneMenu.Outcome outcome = site.start(scene, scene.people());
				context.assertTrue(outcome.started(), scene + " has to start in a world without anybody: " + outcome.text());
				context.assertTrue(site.staged() == scene.people(), scene + " brings as many as asked for, not " + site.staged());
				PopulationGroup group = site.state.groups().iterator().next();
				for (PopulationMember member : group.members()) {
					Crossed body = site.director.body(member.id());
					context.assertTrue(body != null, scene + ": everybody is there at once");
					context.assertTrue(body.getZ() < site.player.getZ() && body.distanceTo(site.player) >= 48.0F, scene + ": behind the player and well off, not at " + body.getPos());
					context.assertTrue(body.getTarget() == null, scene + ": nobody has the player as a target from the start");
				}
				GroupObjective wanted = switch (scene) {
					case PACK -> GroupObjective.ROAM;
					case HUNT -> GroupObjective.INVESTIGATE;
					case CREW -> GroupObjective.MIGRATE;
					default -> group.objective();
				};
				context.assertTrue(group.objective() == wanted, scene + " has the errand " + group.objective());
				context.assertTrue((group.raidId() != null) == (scene == Scene.RAID), scene + ": only the raid is a raid");
				context.assertTrue(site.director.dismissStaged() == scene.people() && site.staged() == 0 && site.director.bodyCount() == 0, scene + ": clearing takes everybody away");
			}
			context.assertTrue(site.state.raids().isEmpty() && site.state.metric(Metric.RAIDS_ABORTED) == 0 && site.state.metric(Metric.RAIDS_REPELLED) == 0, "a cleared raid is no raid that was beaten");
			String fault = site.director.checkConsistency();
			context.assertTrue(fault == null, "clearing has left " + fault);
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_clear", tickLimit = LOADING, required = true)
	public void clearingLeavesThoseAloneWhoWereThereBefore(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			PopulationGroup locals = new PopulationGroup(UUID.randomUUID(), site.player.getX() + 900.0D, site.player.getZ(), 0L);
			PopulationDirector.fill(locals, CrossedArchetype.HUNTER, 6, new SplittableRandom(3L));
			locals.leader();
			site.state.add(locals);
			SceneMenu.Outcome outcome = site.start(Scene.HUNT, 4);
			context.assertTrue(outcome.started(), outcome.text());
			PopulationGroup brought = site.state.groups().stream().filter(group -> group != locals).findFirst().orElseThrow();
			// One of them has joined the locals since.
			site.state.moveMember(brought, locals, brought.members().getLast());
			context.assertTrue(site.director.dismissStaged() == 4, "whoever the menu brought goes, wherever they are now");
			context.assertTrue(site.state.group(locals.id()) == locals && locals.size() == 6, "and the six locals stay");
			context.assertTrue(site.director.dismissStaged() == 0, "nobody is left to clear");
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_refuse", required = true)
	public void whatCannotStartSaysWhyAndBringsNobody(TestContext context) {
		Site site = new Site(context, false);
		var server = site.world.getServer();
		Difficulty before = site.world.getDifficulty();
		GameRules.BooleanRule spawning = site.world.getGameRules().get(GameRules.DO_MOB_SPAWNING);
		boolean spawned = spawning.get();
		try {
			server.setDifficulty(Difficulty.PEACEFUL, true);
			refused(context, site, Scene.PACK, "Peaceful");
			server.setDifficulty(Difficulty.NORMAL, true);
			spawning.set(false, server);
			refused(context, site, Scene.PACK, "doMobSpawning");
			spawning.set(true, server);
			refused(context, site, Scene.BOATS, "No water");
			site.config.raids.raidsEnabled = false;
			refused(context, site, Scene.RAID, "switched off");
			refused(context, site, Scene.MARKS, "switched off");
			site.config.raids.raidsEnabled = true;
			site.config.population.maxPhysicalTotal = 4;
			refused(context, site, Scene.HUNT, "Too many");
		} finally {
			spawning.set(spawned, server);
			server.setDifficulty(before, true);
			site.leave();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_wish", tickLimit = LOADING, required = true)
	public void theyComeFromWhereTheyWereAskedToAndLedByWhomWasAskedFor(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			for (From from : From.values()) {
				if (from == From.ANYWHERE) { continue; }
				// Looking right at the place: nobody has to turn away for a scene.
				site.player.setYaw((float) Math.toDegrees(from.angle()) - 90.0F);
				// What they see goes by the head, which only follows in the next tick.
				site.player.setHeadYaw(site.player.getYaw());
				for (CrossedArchetype leader : Scene.HUNT.leaders()) {
					SceneMenu.Outcome outcome = SceneMenu.start(site.director, site.config, site.player, new SceneMenu.Wish(Scene.HUNT, 6, 100, from, leader));
					context.assertTrue(outcome.started(), from + " " + leader + ": " + outcome.text());
					PopulationGroup group = site.state.groups().iterator().next();
					context.assertTrue(group.members().stream().anyMatch(member -> member.tier() == leader), "no " + leader + " among them");
					double x = group.members().stream().mapToDouble(member -> site.director.body(member.id()).getX()).average().orElseThrow() - site.player.getX();
					double z = group.members().stream().mapToDouble(member -> site.director.body(member.id()).getZ()).average().orElseThrow() - site.player.getZ();
					context.assertTrue(Math.abs(Math.hypot(x, z) - 100.0D) < 14.0D, from + " is " + Math.hypot(x, z) + " blocks off instead of 100");
					double turn = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(z, x) - from.angle())));
					context.assertTrue(turn < 30.0D, from + " is " + turn + " degrees off");
					site.director.dismissStaged();
				}
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_spot", tickLimit = LOADING, required = true)
	public void theyStartOnTheVeryBlockThatWasPicked(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			// In front of the player, who looks south, near and far, and behind them.
			for (int[] off : new int[][] {{3, 9}, {-17, 41}, {50, -63}}) {
				ColumnPos spot = new ColumnPos(site.player.getBlockX() + off[0], site.player.getBlockZ() + off[1]);
				for (Scene scene : new Scene[] {Scene.PACK, Scene.HUNT, Scene.CREW, Scene.RAID, Scene.BOATS}) {
					SceneMenu.Outcome outcome = site.startAt(scene, spot);
					context.assertTrue(outcome.started(), scene + ": " + outcome.text());
					var bodies = site.state.groups().iterator().next().members().stream().map(member -> site.director.body(member.id()).getBlockPos()).toList();
					context.assertTrue(bodies.size() == scene.people(), scene + " brings " + bodies.size());
					context.assertTrue(bodies.stream().anyMatch(at -> at.getX() == spot.x() && at.getZ() == spot.z()), scene + ": nobody is on " + spot + " but on " + bodies);
					context.assertTrue(bodies.stream().distinct().count() == bodies.size(), scene + ": two on one block, " + bodies);
					context.assertTrue(bodies.stream().allMatch(at -> Math.abs(at.getX() - spot.x()) + Math.abs(at.getZ() - spot.z()) <= 6), scene + ": not round " + spot + " but on " + bodies);
					site.director.dismissStaged();
				}
			}
			ColumnPos home = new ColumnPos(site.player.getBlockX() - 7, site.player.getBlockZ() + 75);
			SceneMenu.Outcome outcome = site.startAt(Scene.CAMP, home);
			context.assertTrue(outcome.started(), outcome.text());
			PopulationCamp camp = site.state.camps.getLast();
			context.assertTrue((int) camp.x == home.x() && (int) camp.z == home.z(), "the camp stands at " + camp.x + " " + camp.z + ", not on " + home);
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_no_spot", tickLimit = LOADING, required = true)
	public void aSpotNobodyCanStandOnIsRefusedAndOneBesideItIsNot(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			ColumnPos far = new ColumnPos(site.player.getBlockX() + 4000, site.player.getBlockZ());
			SceneMenu.Outcome outcome = site.startAt(Scene.HUNT, far);
			context.assertTrue(!outcome.started() && outcome.text().contains("too far off") && site.state.groups().isEmpty(), "nobody comes where the world does not run: " + outcome.text());
			// A pond, as deep as the ground there allows.
			BlockPos middle = site.player.getBlockPos().add(30, 0, 30);
			BlockPos pond = new BlockPos(middle.getX(), site.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, middle.getX(), middle.getZ()) - 1, middle.getZ());
			java.util.Map<BlockPos, net.minecraft.block.BlockState> before = new java.util.HashMap<>();
			try {
				for (BlockPos at : BlockPos.iterate(pond.add(-6, 0, -6), pond.add(6, 0, 6))) {
					before.put(at.toImmutable(), site.world.getBlockState(at));
					site.world.setBlockState(at, Blocks.WATER.getDefaultState());
				}
				outcome = site.startAt(Scene.HUNT, new ColumnPos(pond.getX(), pond.getZ()));
				context.assertTrue(!outcome.started() && site.state.groups().isEmpty(), "nobody starts in the middle of a pond: " + outcome.text());
				outcome = site.startAt(Scene.HUNT, new ColumnPos(pond.getX() + 5, pond.getZ()));
				context.assertTrue(outcome.started(), "the bank is two blocks away: " + outcome.text());
				for (PopulationMember member : site.state.groups().iterator().next().members()) {
					context.assertTrue(!site.world.getBlockState(site.director.body(member.id()).getBlockPos().down()).isOf(Blocks.WATER), "set down on water");
				}
			} finally { before.forEach(site.world::setBlockState); }
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_parse", required = true)
	public void theCommandTakesEveryWishTheMenuCanSend(TestContext context) {
		var server = context.getWorld().getServer();
		PopulationState state = PopulationDirector.get().state();
		boolean before = state.scenes;
		state.scenes = true;
		try {
			for (Scene scene : Scene.values()) {
				for (From from : From.values()) {
					for (CrossedArchetype leader : scene.leaders()) {
						SceneMenu.Wish wish = new SceneMenu.Wish(scene, SceneMenu.MOST, scene.distance() == 0 ? 0 : SceneMenu.FARTHEST, from, leader);
						for (String line : new String[] {wish.command(), wish.at(new ColumnPos(-1203, 77)).command()}) {
							var parsed = server.getCommandManager().getDispatcher().parse(line, server.getCommandSource().withLevel(2));
							context.assertTrue(!parsed.getReader().canRead() && parsed.getContext().getCommand() != null, "not understood: " + line);
						}
					}
				}
			}
		} finally { state.scenes = before; }
		context.complete();
	}

	private static void refused(TestContext context, Site site, Scene scene, String why) {
		SceneMenu.Outcome outcome = site.start(scene, scene.people());
		context.assertTrue(!outcome.started() && outcome.text().contains(why), scene + " should be refused for " + why + ", not: " + outcome.text());
		context.assertTrue(site.state.groups().isEmpty() && site.director.bodyCount() == 0, scene + " must not bring anybody then");
	}

	/** Stone this high nobody climbs. */
	private static void wall(Site site, int fromX, int toX, int fromZ, int toZ, boolean there) {
		BlockPos at = site.player.getBlockPos().withY(site.world.getBottomY() + 4);
		for (BlockPos pos : BlockPos.iterate(at.add(fromX, 0, fromZ), at.add(toX, 6, toZ))) {
			site.world.setBlockState(pos, there ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState());
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_cliff_pack", tickLimit = LOADING + 3000, required = true)
	public void aPackGoesRoundTheCliffBetweenThemAndThePlayer(TestContext context) { roundTheCliff(context, CrossedArchetype.PACK); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_cliff_scattered", tickLimit = LOADING + 3000, required = true)
	public void theScatteredGoRoundTheCliffBetweenThemAndThePlayer(TestContext context) { roundTheCliff(context, CrossedArchetype.SCATTERED); }

	/** They come from the north, and straight on is a bay in a cliff with no way through. */
	private static void roundTheCliff(TestContext context, CrossedArchetype leader) {
		Site site = new Site(context);
		int[] gone = {-1};
		context.forEachRemainingTick(() -> {
			if (gone[0] < 0) {
				if (!site.ticks()) { return; }
				cliff(site, true);
				PopulationDirector.attach(site.director);
				gone[0] = 0;
				SceneMenu.Outcome outcome = SceneMenu.start(site.director, site.config, site.player, new SceneMenu.Wish(Scene.HUNT, 5, 72, From.NORTH, leader));
				if (!outcome.started()) { end(site); }
				context.assertTrue(outcome.started(), outcome.text());
			}
			double nearest = site.state.groups().stream().flatMap(group -> group.members().stream()).map(member -> site.director.body(member.id()))
					.filter(java.util.Objects::nonNull).mapToDouble(body -> body.distanceTo(site.player)).min().orElse(Double.MAX_VALUE);
			if (nearest <= 24.0D) {
				end(site);
				context.complete();
			} else if (++gone[0] > 2400) {
				end(site);
				context.throwGameTestException("nobody has come round the cliff in two minutes, the nearest is " + Math.round(nearest) + " blocks away");
			}
		});
	}

	private static void cliff(Site site, boolean there) {
		wall(site, -32, 32, -34, -33, there);
		wall(site, -32, -31, -46, -35, there);
		wall(site, 31, 32, -46, -35, there);
	}

	private static void end(Site site) {
		cliff(site, false);
		site.leave();
		PopulationDirector.detach(site.director);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_pit", tickLimit = LOADING, required = true)
	public void nobodyIsSetDownWhereThereIsNoWayOut(TestContext context) {
		Site site = new Site(context);
		site.onceItTicks(context, () -> {
			BlockPos player = site.player.getBlockPos();
			try {
				pit(site, true);
				SceneMenu.Outcome outcome = SceneMenu.start(site.director, site.config, site.player, new SceneMenu.Wish(Scene.HUNT, 5, Scene.HUNT.distance(), From.NORTH, CrossedArchetype.PACK));
				context.assertTrue(outcome.started(), "there is room beside the pit: " + outcome.text());
				for (PopulationMember member : site.state.groups().iterator().next().members()) {
					BlockPos at = site.director.body(member.id()).getBlockPos().subtract(player);
					context.assertTrue(Math.abs(at.getX()) > 14 || Math.abs(at.getZ() + Scene.HUNT.distance()) > 14, "set down in the pit, at " + at);
				}
			} finally { pit(site, false); }
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_leaves", required = true)
	public void noWayLeadsThroughLeavesAtHeadHeight(TestContext context) {
		// On top of the test's own lid.
		BlockPos at = context.getWorld().getTopPosition(Heightmap.Type.MOTION_BLOCKING, context.getAbsolutePos(new BlockPos(2, 0, 2))).up();
		for (int dx = 0; dx <= 4; dx += 2) { context.getWorld().setBlockState(at.add(dx, -1, 0), Blocks.STONE.getDefaultState()); }
		context.getWorld().setBlockState(at.add(2, 1, 0), Blocks.OAK_LEAVES.getDefaultState());
		context.getWorld().setBlockState(at.add(4, 2, 0), Blocks.OAK_LEAVES.getDefaultState());
		PopulationDirector director = new PopulationDirector(context.getWorld(), new PopulationState(), CrossedNomadConfig::createDefault, 1L, true);
		LoadedSurface land = new LoadedSurface(context.getWorld(), director.camps, java.util.List.of());
		context.assertTrue(land.height(at.getX(), at.getZ()) == at.getY(), "open ground is at " + at.getY() + ", not " + land.height(at.getX(), at.getZ()));
		context.assertTrue(land.height(at.getX() + 2, at.getZ()) == OverlandRoute.NOWHERE, "leaves at head height are in the way");
		context.assertTrue(land.height(at.getX() + 4, at.getZ()) == at.getY(), "leaves above their heads are not");
		context.complete();
	}

	private static void pit(Site site, boolean there) {
		int middle = -Scene.HUNT.distance();
		wall(site, -14, 14, middle - 14, middle - 14, there);
		wall(site, -14, 14, middle + 14, middle + 14, there);
		wall(site, -14, -14, middle - 14, middle + 14, there);
		wall(site, 14, 14, middle - 14, middle + 14, there);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_marks", required = true)
	public void marksBeginAtNightfallWithOneNightOfWarning(TestContext context) {
		Site site = new Site(context);
		long time = site.world.getTimeOfDay();
		try {
			site.world.setTimeOfDay(6000L);
			SceneMenu.Outcome outcome = site.start(Scene.MARKS, 7);
			context.assertTrue(outcome.started(), outcome.text());
			PopulationGroup group = site.state.groups().iterator().next();
			context.assertTrue(group.warning != null && group.raidId() == null, "they give their warning first");
			context.assertTrue(site.world.getTimeOfDay() == 13000L, "it is nightfall, not " + site.world.getTimeOfDay());
		} finally {
			site.world.setTimeOfDay(time);
			site.leave();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "scene_menu_commands", required = true)
	public void onlyOperatorsAndOnlyOnceItIsTurnedOn(TestContext context) {
		var server = context.getWorld().getServer();
		var scenes = server.getCommandManager().getDispatcher().getRoot().getChild("crossednomad").getChild("scene");
		var operator = server.getCommandSource().withLevel(2);
		var guest = server.getCommandSource().withLevel(0);
		PopulationState state = PopulationDirector.get().state();
		boolean before = state.scenes;
		try {
			state.scenes = false;
			context.assertTrue(!scenes.canUse(guest), "nobody else may use it");
			context.assertTrue(scenes.canUse(operator) && scenes.getChild("enable").canUse(operator), "an operator can turn it on");
			for (Scene scene : Scene.values()) { context.assertTrue(!scenes.getChild(scene.id()).canUse(operator), scene + " is not to be had before that"); }
			server.getCommandManager().executeWithPrefix(operator, "crossednomad scene enable");
			context.assertTrue(state.scenes && !scenes.getChild("enable").canUse(operator), "it is on now");
			for (Scene scene : Scene.values()) { context.assertTrue(scenes.getChild(scene.id()).canUse(operator), scene + " is to be had now"); }
			context.assertTrue(!scenes.canUse(guest), "and still for nobody else");
		} finally { state.scenes = before; }
		context.complete();
	}
}
