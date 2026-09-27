package com.branrod.crossednomad.gametest;

import java.util.Comparator;
import java.util.UUID;

import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.mixin.EntityNavigationAccessor;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.GameMode;

/** The production priority selector must eventually try another hidden player after a failed route. */
public final class HiddenPlayerPriorityGameTests implements FabricGameTest {
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_hidden_priority",
			Comparator.comparingLong(ChunkPos::toLong), 400);

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "hidden_priority_rotation", tickLimit = 150, required = true)
	public void unreachableNearestHiddenPlayerCannotStarvePathableFartherPlayer(TestContext context) {
		prepareArena(context);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		hunter.setPersistent();
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		hunter.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(0.0D);

		// A genuine existing traversal route must survive both production priority probes.
		hunter.setVillageWarningInvestigationTarget(context.getAbsolutePos(new BlockPos(1, 2, 6)), 300L);
		hunter.getTraversalGoal().start();
		hunter.getTraversalGoal().tick();
		EntityNavigation navigation = hunter.getNavigation();
		context.assertTrue(navigation.getCurrentPath() != null && !navigation.getCurrentPath().isFinished(),
				"the fixture needs an active traversal route before target selection");

		PlayerFixture near = connectPlayer(context, "hidden_near", new BlockPos(3, 2, 5));
		PlayerFixture far = connectPlayer(context, "hidden_far", new BlockPos(6, 2, 3));
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			near.close(context);
			far.close(context);
			hunter.discard();
		};

		try {
			context.assertTrue(context.getWorld().getPlayers().contains(near.player())
					&& context.getWorld().getPlayers().contains(far.player())
					&& !near.player().isCreative() && !near.player().isSpectator()
					&& !far.player().isCreative() && !far.player().isSpectator(),
					"both candidates must be connected, eligible Survival players");
			context.assertTrue(hunter.squaredDistanceTo(near.player()) < hunter.squaredDistanceTo(far.player()),
					"the unreachable player must be strictly nearer than the pathable player");
			context.assertTrue(!hunter.canSee(near.player()) && !hunter.canSee(far.player()),
					"both players must require the ordinary hidden-player path fallback");
			Path nearPath = CrossedNaturalPathProbe.findFreshPathTo(hunter, near.player(), 1);
			Path farPath = CrossedNaturalPathProbe.findFreshPathTo(hunter, far.player(), 1);
			context.assertTrue(!CrossedNavigationHelper.isPathUsableForMelee(hunter, nearPath, near.player()),
					"the sealed nearest player cannot have a usable melee approach");
			context.assertTrue(farPath != null && farPath.reachesTarget()
					&& CrossedNavigationHelper.isPathUsableForMelee(hunter, farPath, far.player()),
					"the farther hidden player must have a complete safe detour around the wall");
			context.assertTrue(hunter.getTarget() == null, "no target may be injected before priority selection");

			EntityNavigationAccessor access = (EntityNavigationAccessor) navigation;
			access.crossedNomad$setLastNodePosition(new Vec3i(11, 12, 13));
			access.crossedNomad$setCurrentNodeMs(137L);
			access.crossedNomad$setCurrentNodeTimeout(271.0D);
			access.crossedNomad$setNearPathStartPos(true);
			NavigationSnapshot original = NavigationSnapshot.capture(navigation);
			NavigationProbeCounter counter = (NavigationProbeCounter) navigation;
			int beforeFirst = counter.crossedNomad$getPathSearchCount();

			// Invoke the real production priority pass at its normal ten-tick phase.
			// Neither player is assigned and no target or route is ever injected.
			invokeProductionPriority(hunter);
			context.assertTrue(hunter.getTarget() == null,
					"the first scheduled probe must reject the nearer sealed player");
			context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeFirst + 1,
					"one priority cadence permits exactly one fresh vanilla search");
			original.assertUnchanged(context, navigation);

			long nextProbeAt = nextPriorityProbeAt(hunter);
			context.assertEquals(nextProbeAt, context.getWorld().getTime() + 40L + Math.floorMod(hunter.getId(), 20),
					"the failed nearest candidate must preserve the original 40+id probe cadence");
			invokeProductionPriority(hunter);
			context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeFirst + 1,
					"a second priority pass in the same tick cannot probe another hidden player");
			context.assertTrue(hunter.getTarget() == null, "candidate rotation must wait for the next cadence");
			original.assertUnchanged(context, navigation);

			context.runAtEveryTick(() -> {
				try {
					if (context.getWorld().getTime() < nextProbeAt) {
						context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeFirst + 1,
								"the blocked nearest player must not trigger extra probes during cooldown");
						context.assertTrue(hunter.getTarget() == null,
								"a hidden player cannot be acquired before its own valid route is checked");
						return;
					}

					// The normal entity tick may already have executed the next priority pass.
					// If its ten-tick phase has not yet arrived, execute that same method now.
					if (hunter.getTarget() != far.player()) {
						NavigationSnapshot beforeSecond = NavigationSnapshot.capture(navigation);
						invokeProductionPriority(hunter);
						beforeSecond.assertUnchanged(context, navigation);
					}
					context.assertTrue(hunter.getTarget() == far.player(),
							"the next scheduled probe must naturally select the farther pathable Survival player");
					context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeFirst + 2,
							"two hidden candidates require exactly two searches across two separate cadences");
					context.assertEquals(((CrossedNavigationRequest) navigation).crossedNomad$getRequestRevision(),
							original.requestRevision(), "the candidate rotation must issue no navigation request");
					cleanup.run();
					context.complete();
				} catch (Throwable failure) {
					cleanup.run();
					throw failure;
				}
			});
		} catch (Throwable failure) {
			cleanup.run();
			throw failure;
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "hidden_priority_moving_rotation", tickLimit = 150, required = true)
	public void changingDistanceOrderCannotRepeatTheSameUnreachablePlayer(TestContext context) {
		prepareArena(context);
		for (int y = 2; y <= 6; y++) {
			context.setBlockState(new BlockPos(2, y, 2), Blocks.BEDROCK);
		}
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		hunter.setPersistent();
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		hunter.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(0.0D);
		hunter.setVillageWarningInvestigationTarget(context.getAbsolutePos(new BlockPos(1, 2, 6)), 300L);
		hunter.getTraversalGoal().start();
		hunter.getTraversalGoal().tick();
		EntityNavigation navigation = hunter.getNavigation();
		context.assertTrue(navigation.getCurrentPath() != null && !navigation.getCurrentPath().isFinished(),
				"the moving-player fixture requires an existing traversal route");
		PlayerFixture near = connectPlayer(context, "moving_hidden_near", new BlockPos(3, 2, 5));
		PlayerFixture far = connectPlayer(context, "moving_hidden_far", new BlockPos(6, 2, 3));
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			near.close(context);
			far.close(context);
			hunter.discard();
		};

		try {
			context.assertTrue(context.getWorld().getPlayers().contains(near.player())
					&& context.getWorld().getPlayers().contains(far.player())
					&& !near.player().isCreative() && !near.player().isSpectator()
					&& !far.player().isCreative() && !far.player().isSpectator(),
					"both moving-rotation candidates must be connected Survival players");
			context.assertTrue(hunter.squaredDistanceTo(near.player()) < hunter.squaredDistanceTo(far.player())
					&& !hunter.canSee(near.player()) && !hunter.canSee(far.player()),
					"the blocked player starts nearest, with both candidates hidden");
			Path sealed = CrossedNaturalPathProbe.findFreshPathTo(hunter, near.player(), 1);
			Path accessible = CrossedNaturalPathProbe.findFreshPathTo(hunter, far.player(), 1);
			context.assertTrue(!CrossedNavigationHelper.isPathUsableForMelee(hunter, sealed, near.player())
					&& CrossedNavigationHelper.isPathUsableForMelee(hunter, accessible, far.player()),
					"only the farther player's initial route is usable");
			NavigationSnapshot original = NavigationSnapshot.capture(navigation);
			NavigationProbeCounter counter = (NavigationProbeCounter) navigation;
			int beforeFirst = counter.crossedNomad$getPathSearchCount();
			invokeProductionPriority(hunter);
			context.assertTrue(hunter.getTarget() == null, "the first scheduled probe rejects the sealed nearest player");
			context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeFirst + 1,
					"the first cadence must run exactly one fresh path search");
			original.assertUnchanged(context, navigation);
			long nextProbeAt = nextPriorityProbeAt(hunter);
			context.assertEquals(nextProbeAt, context.getWorld().getTime() + 40L + Math.floorMod(hunter.getId(), 20),
					"moving players cannot shorten the normal failed-probe cadence");

			Vec3d moved = Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(2, 2, 1)));
			far.player().refreshPositionAndAngles(moved.x, moved.y, moved.z, 0.0F, 0.0F);
			context.assertTrue(hunter.squaredDistanceTo(far.player()) < hunter.squaredDistanceTo(near.player())
					&& !hunter.canSee(far.player()) && !hunter.canSee(near.player()),
					"the reachable player must move closer while remaining hidden behind separate cover");
			Path movedPath = CrossedNaturalPathProbe.findFreshPathTo(hunter, far.player(), 1);
			context.assertTrue(CrossedNavigationHelper.isPathUsableForMelee(hunter, movedPath, far.player()),
					"the farther original candidate remains reachable after crossing the distance ranking");
			original.assertUnchanged(context, navigation);
			int beforeSecond = counter.crossedNomad$getPathSearchCount();
			invokeProductionPriority(hunter);
			context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeSecond,
					"changing candidate distances must not bypass the cooldown");
			context.assertTrue(hunter.getTarget() == null, "no hidden player may be acquired without its scheduled probe");

			context.runAtEveryTick(() -> {
				try {
					if (context.getWorld().getTime() < nextProbeAt) {
						context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeSecond,
								"the next hidden-player path search must wait for the original cooldown");
						context.assertTrue(hunter.getTarget() == null, "the sealed player cannot be admitted during cooldown");
						return;
					}
					invokeProductionPriority(hunter);
					context.assertTrue(hunter.getTarget() == far.player(),
							"UUID rotation must try the unprobed reachable player even after both players swap distance order");
					context.assertEquals(counter.crossedNomad$getPathSearchCount(), beforeSecond + 1,
							"distance reordering must still admit only one search on the next cadence");
					original.assertUnchanged(context, navigation);
					cleanup.run();
					context.complete();
				} catch (Throwable failure) {
					cleanup.run();
					throw failure;
				}
			});
		} catch (Throwable failure) {
			cleanup.run();
			throw failure;
		}
	}

	private static void prepareArena(TestContext context) {
		for (BlockPos pos : BlockPos.iterate(0, 1, 0, 7, 7, 7)) {
			context.setBlockState(pos, pos.getY() == 1 || pos.getY() == 7
					|| pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7
					? Blocks.BEDROCK : Blocks.AIR);
		}
		for (int y = 2; y <= 6; y++) {
			for (int z = 2; z <= 4; z++) {
				context.setBlockState(new BlockPos(4, y, z), Blocks.BEDROCK);
			}
			// Fully surround the nearest player, while leaving the z=1
			// corridor open so the farther player has a real vanilla detour.
			for (int x = 2; x <= 4; x++) {
				for (int z = 4; z <= 6; z++) {
					if (x != 3 || z != 5) {
						context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
					}
				}
			}
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 2, 0), new BlockPos(7, 2, 0),
				new BlockPos(0, 2, 7), new BlockPos(7, 2, 7)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

	private static PlayerFixture connectPlayer(TestContext context, String name, BlockPos position) {
		var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), name), false);
		ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(),
				client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		Vec3d at = Vec3d.ofBottomCenter(context.getAbsolutePos(position));
		player.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
		return new PlayerFixture(player, channel);
	}

	private static void invokeProductionPriority(HunterCrossedEntity hunter) {
		try {
			hunter.age = Math.floorMod(-hunter.getId(), 10);
			var method = com.branrod.crossednomad.entity.AbstractCrossedEntity.class
					.getDeclaredMethod("tickPriorityTargeting");
			method.setAccessible(true);
			method.invoke(hunter);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}

	private static long nextPriorityProbeAt(HunterCrossedEntity hunter) {
		try {
			var field = com.branrod.crossednomad.entity.AbstractCrossedEntity.class
					.getDeclaredField("nextPriorityPlayerPathCheckTick");
			field.setAccessible(true);
			return field.getLong(hunter);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}

	private record PlayerFixture(ServerPlayerEntity player, EmbeddedChannel channel) {
		void close(TestContext context) {
			context.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
		}
	}

	private record NavigationSnapshot(Path path, BlockPos target, int distance, Vec3i node,
			long elapsed, double timeout, boolean nearStart, long requestRevision) {
		static NavigationSnapshot capture(EntityNavigation navigation) {
			EntityNavigationAccessor access = (EntityNavigationAccessor) navigation;
			return new NavigationSnapshot(navigation.getCurrentPath(), access.crossedNomad$getCurrentTarget(),
					access.crossedNomad$getCurrentDistance(), access.crossedNomad$getLastNodePosition(),
					access.crossedNomad$getCurrentNodeMs(), access.crossedNomad$getCurrentNodeTimeout(),
					access.crossedNomad$isNearPathStartPos(),
					((CrossedNavigationRequest) navigation).crossedNomad$getRequestRevision());
		}

		void assertUnchanged(TestContext context, EntityNavigation navigation) {
			EntityNavigationAccessor access = (EntityNavigationAccessor) navigation;
			context.assertTrue(navigation.getCurrentPath() == path, "priority path probe must preserve the live Path object");
			context.assertEquals(access.crossedNomad$getCurrentTarget(), target, "priority path probe must preserve the navigation target");
			context.assertEquals(access.crossedNomad$getCurrentDistance(), distance, "priority path probe must preserve target distance");
			context.assertEquals(access.crossedNomad$getLastNodePosition(), node, "priority path probe must preserve node anchor");
			context.assertEquals(access.crossedNomad$getCurrentNodeMs(), elapsed, "priority path probe must preserve node elapsed time");
			context.assertEquals(access.crossedNomad$getCurrentNodeTimeout(), timeout, "priority path probe must preserve node timeout");
			context.assertEquals(access.crossedNomad$isNearPathStartPos(), nearStart, "priority path probe must preserve near-start state");
			context.assertEquals(((CrossedNavigationRequest) navigation).crossedNomad$getRequestRevision(), requestRevision,
					"priority path probe must not issue a navigation command");
		}
	}
}
