package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Signs that stand for something that is really going on, laughter that gets in nobody's way, and faces at windows. */
public final class BodyLanguageGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET =
			ChunkTicketType.create("crossed_body_language", Comparator.comparingLong(ChunkPos::toLong), 900);
	private static final BlockPos PANE = new BlockPos(10, 3, 11);

	@GameTest(templateName = ARENA, batchId = "body_language_point", tickLimit = 60, required = true)
	public void oneOfThemPointsOutAPlayerTheOthersHaveNotSeen(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 18.5D, 8.5D);
		HunterCrossedEntity first = hunter(context, 6.5D, 8.5D);
		HunterCrossedEntity second = hunter(context, 6.5D, 11.5D);
		HunterCrossedEntity loner = hunter(context, 6.5D, 28.5D);
		first.setTarget(player);
		context.runAtTick(5L, () -> {
			context.assertTrue(sign(first) == CrossedSignal.POINT, "whoever sees a player shows them to the others");
			Vec3d way = player.getPos().subtract(first.getPos());
			double off = Math.IEEEremainder(CrossedSignal.yaw(first.getSignal()) - Math.toDegrees(Math.atan2(-way.x, way.z)), 360.0D);
			context.assertTrue(Math.abs(off) < 12.0D, "points " + off + " degrees past the player");
			second.setTarget(player);
			loner.setTarget(player);
		});
		context.runAtTick(12L, () -> {
			context.assertTrue(sign(second) == CrossedSignal.NONE, "once pointed out nobody needs to be told again");
			context.assertTrue(sign(loner) == CrossedSignal.NONE, "nobody points when there is nobody to show it to");
			List.of(first, second, loner).forEach(Crossed::discard);
			player.discard();
			context.complete();
		});
	}

	/** The same crew and the same wait as without signs: the hand goes up when the leader holds them and comes down when he lets them go. */
	@GameTest(templateName = ARENA, batchId = "body_language_orders", tickLimit = 260, required = true)
	public void theLeaderRaisesAHandForAsLongAsTheCrewWaits(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 19.5D, 15.5D);
		List<NamedCrewCrossedEntity> crew = new ArrayList<>();
		UUID crewId = UUID.randomUUID();
		for (int index = 0; index < 4; index++) {
			NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4 + index % 2, 2, 13 + index));
			prepare(named, context, 4.5D + index % 2, 13.0D + index * 1.6D);
			crew.add(named);
		}
		crew.get(0).makeCrewLeader(crewId);
		for (int index = 1; index < 4; index++) {
			crew.get(index).assignCrewRole(crewId, crew.get(0).getUuid(), CrewRole.NORMAL);
			crew.get(index).setCrewSkills(CrewSkill.REGULAR, CrewSkill.REGULAR);
		}
		crew.forEach(member -> member.setTarget(player));
		List<CrossedSignal> shown = new ArrayList<>();
		context.runAtEveryTick(() -> {
			CrossedSignal sign = sign(crew.get(0));
			if (shown.isEmpty() || shown.getLast() != sign) { shown.add(sign); }
			int up = shown.indexOf(CrossedSignal.HOLD), down = shown.indexOf(CrossedSignal.ADVANCE);
			context.assertTrue(down < 0 || up >= 0 && up < down, "let go before anybody was held: " + shown);
			for (int index = 1; index < 4; index++) {
				context.assertTrue(sign(crew.get(index)) != CrossedSignal.HOLD && sign(crew.get(index)) != CrossedSignal.ADVANCE, "only the leader gives orders");
			}
			if (down >= 0) {
				crew.forEach(Crossed::discard);
				player.discard();
				context.complete();
			} else { context.assertTrue(context.getTick() < 250L, "no order was ever shown: " + shown); }
		});
	}

	@GameTest(templateName = ARENA, batchId = "body_language_laugh", tickLimit = 160, required = true)
	public void laughterStopsTheMomentThereIsSomebodyToHunt(TestContext context) {
		floor(context);
		HunterCrossedEntity laughing = hunter(context, 6.5D, 8.5D);
		HunterCrossedEntity content = hunter(context, 20.5D, 24.5D);
		PlayerEntity player = player(context, 14.5D, 8.5D);
		context.runAtTick(5L, () -> {
			laughing.getBodyLanguage().laugh();
			content.getBodyLanguage().laugh();
		});
		context.runAtTick(30L, () -> {
			context.assertTrue(laughing.getBodyLanguage().isLaughing() && sign(laughing) == CrossedSignal.LAUGH, "a fit lasts");
			laughing.setTarget(player);
		});
		context.runAtTick(34L, () -> {
			context.assertTrue(!laughing.getBodyLanguage().isLaughing() && sign(laughing) != CrossedSignal.LAUGH, "nobody laughs their way through a hunt");
			context.assertTrue(laughing.getTarget() == player, "laughing must not cost them the player");
			context.assertTrue(content.getBodyLanguage().isLaughing(), "the other one is still at it");
		});
		context.runAtTick(5L + BodyLanguage.FIT_TICKS + 5L, () -> {
			context.assertTrue(!content.getBodyLanguage().isLaughing(), "and it ends by itself");
			List.of(laughing, content).forEach(Crossed::discard);
			player.discard();
			context.complete();
		});
	}

	/** Whoever is in hiding keeps quiet, whatever is so funny. */
	@GameTest(templateName = ARENA, batchId = "body_language_quiet", tickLimit = 80, required = true)
	public void nobodyInHidingGivesThemselvesAway(TestContext context) {
		floor(context);
		Guest guest = connect(context, "quiet_guest", new Vec3d(12.5D, 2.0D, 8.5D));
		HunterCrossedEntity hiding = hunter(context, 6.5D, 8.5D);
		HunterCrossedEntity open = hunter(context, 6.5D, 20.5D);
		var victim = context.spawnEntity(EntityType.VILLAGER, new BlockPos(25, 2, 25));
		victim.setAiDisabled(true);
		// Either may or may not find it funny; after this many times both do.
		for (int round = 0; round < 40; round++) {
			hiding.getBodyLanguage().killed(victim);
			open.getBodyLanguage().killed(victim);
		}
		boolean[] heard = {false};
		context.runAtEveryTick(() -> {
			hiding.setSneaking(true);
			heard[0] |= open.getBodyLanguage().isLaughing();
			boolean quiet = !hiding.getBodyLanguage().isLaughing() && sign(hiding) == CrossedSignal.NONE;
			if (!quiet || context.getTick() >= 60L) {
				List.of(hiding, open).forEach(Crossed::discard);
				victim.discard();
				guest.close(context);
				context.assertTrue(quiet, "laughed in hiding");
				context.assertTrue(heard[0], "the control must laugh in the open");
				context.complete();
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "window_seen", tickLimit = 420, required = true)
	public void aFaceAtTheWindowFindsWhoeverStandsBeforeIt(TestContext context) { peek(context, new Vec3d(14.5D, 2.0D, 11.5D), true); }

	/** Against the wall beside the window nobody can be seen from outside, and nothing tells them. */
	@GameTest(templateName = ARENA, batchId = "window_hidden", tickLimit = 420, required = true)
	public void besideTheWindowAPlayerIsSafe(TestContext context) { peek(context, new Vec3d(11.5D, 2.0D, 9.4D), false); }

	private static void peek(TestContext context, Vec3d inside, boolean visible) {
		floor(context);
		house(context);
		Guest guest = connect(context, visible ? "window_seen" : "window_hidden", inside);
		HunterCrossedEntity hunter = hunter(context, 5.5D, 11.5D);
		boolean[] peeked = {false};
		context.runAtEveryTick(() -> {
			// Light takes a moment to settle in a house that has only just appeared.
			if (context.getTick() < 20L) { return; }
			if (context.getTick() == 20L) { hunter.startLastKnownTargetSearch(context.getAbsolutePos(new BlockPos(8, 2, 11))); }
			String fault = null;
			boolean at = sign(hunter) == CrossedSignal.PEEK;
			if (at && !hunter.getPos().isInRange(context.getAbsolute(new Vec3d(9.5D, 2.0D, 11.5D)), 0.6D)) { fault = "peeks from " + context.getRelative(hunter.getPos()); }
			if (hunter.getTarget() != null && !peeked[0]) { fault = "knew of the player before looking"; }
			if (hunter.getTarget() != null && !visible) { fault = "saw round the corner"; }
			if (!intact(context)) { fault = "a search must not break into the house"; }
			peeked[0] |= at;
			boolean done = peeked[0] && (visible ? hunter.getTarget() == guest.player() : !at);
			if (done && visible && sign(hunter) != CrossedSignal.POINT) { fault = "shows nobody what it has found"; }
			if (!done && context.getTick() > 400L) { fault = "never got to the window: " + context.getRelative(hunter.getPos()) + " " + hunter.getWindowPeek().window(); }
			if (fault == null && !done) { return; }
			hunter.discard();
			guest.close(context);
			context.assertTrue(fault == null, fault);
			context.complete();
		});
	}

	/** Glass somewhere in the open is no window, nor is a hole in a wall. */
	@GameTest(templateName = ARENA, batchId = "window_what", tickLimit = 60, required = true)
	public void onlyGlassBetweenTheOpenAndARoomIsAWindow(TestContext context) {
		floor(context);
		house(context);
		context.setBlockState(new BlockPos(24, 3, 24), Blocks.GLASS);
		context.runAtTick(30L, () -> {
			WindowPeek.Window in = new WindowPeek.Window(context.getAbsolutePos(PANE), Direction.EAST);
			context.assertTrue(WindowPeek.isWindow(context.getWorld(), in), "that is a window");
			context.assertTrue(!WindowPeek.isWindow(context.getWorld(), new WindowPeek.Window(in.glass(), Direction.WEST)), "nobody looks out of it");
			context.assertTrue(!WindowPeek.isWindow(context.getWorld(), new WindowPeek.Window(context.getAbsolutePos(new BlockPos(24, 3, 24)), Direction.EAST)), "there is no room behind it");
			context.setBlockState(PANE, Blocks.AIR);
			context.assertTrue(!WindowPeek.isWindow(context.getWorld(), in), "there is no glass in it");
			context.complete();
		});
	}

	// -------------------------------------------------------------- fixtures

	private static CrossedSignal sign(Crossed mob) { return CrossedSignal.of(mob.getSignal()); }

	private static void house(TestContext context) {
		for (int x = 10; x <= 16; x++) {
			for (int z = 8; z <= 14; z++) {
				context.setBlockState(new BlockPos(x, 5, z), Blocks.STONE_BRICKS);
				for (int y = 2; y < 5; y++) {
					if (x == 10 || x == 16 || z == 8 || z == 14) { context.setBlockState(new BlockPos(x, y, z), wall(new BlockPos(x, y, z))); }
				}
			}
		}
	}

	private static Block wall(BlockPos pos) { return pos.equals(PANE) ? Blocks.GLASS : Blocks.STONE_BRICKS; }

	private static boolean intact(TestContext context) {
		for (int x = 10; x <= 16; x++) {
			for (int z = 8; z <= 14; z++) {
				for (int y = 2; y < 5; y++) {
					BlockPos pos = new BlockPos(x, y, z);
					if ((x == 10 || x == 16 || z == 8 || z == 14) && !context.getBlockState(pos).isOf(wall(pos))) { return false; }
				}
			}
		}
		return true;
	}

	private static void floor(TestContext context) {
		for (int x = 0; x <= 31; x++) {
			for (int z = 0; z <= 31; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
				for (int y = 2; y < 7; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
			}
		}
		for (int x = 0; x <= 31; x += 15) {
			for (int z = 0; z <= 31; z += 15) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static HunterCrossedEntity hunter(TestContext context, double x, double z) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos((int) x, 2, (int) z));
		prepare(hunter, context, x, z);
		return hunter;
	}

	private static void prepare(Crossed mob, TestContext context, double x, double z) {
		GameTestEntityAccess.restoreDefaultGoals(mob);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2.0D, z)), -90.0F, 0.0F);
		mob.setOnGround(true);
		mob.setPersistent();
	}

	private static PlayerEntity player(TestContext context, double x, double z) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2.0D, z)), 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}

	/** One that the world knows of. */
	private static Guest connect(TestContext context, String name, Vec3d position) {
		var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), name), false);
		ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		Vec3d at = context.getAbsolute(position);
		player.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
		return new Guest(player, channel);
	}

	private record Guest(ServerPlayerEntity player, EmbeddedChannel channel) {
		void close(TestContext context) {
			context.getWorld().getServer().getPlayerManager().remove(this.player);
			this.channel.finishAndReleaseAll();
		}
	}
}
