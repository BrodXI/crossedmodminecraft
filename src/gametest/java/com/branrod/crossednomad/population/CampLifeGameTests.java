package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampCrateBlockEntity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.camp.CampSpots;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A raider camp as real blocks, and the people who live in it. */
public final class CampLifeGameTests implements FabricGameTest {
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("camp_life", Comparator.comparingLong(ChunkPos::toLong), 6000);
	private static final java.util.concurrent.atomic.AtomicLong SEEDS = new java.util.concurrent.atomic.AtomicLong(9000L);
	private static final int HALF = 22;

	/** Open grassland high above the other tests, with a road leading east. */
	private static final class Site {
		final ServerWorld world;
		final BlockPos middle;
		final PopulationState state = new PopulationState();
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random = new SplittableRandom(SEEDS.getAndIncrement());
		final int road;
		PopulationDirector director;
		PopulationGroup crew;
		PopulationCamp camp;
		final List<Crossed> bodies = new ArrayList<>();

		Site(TestContext context, int road) {
			this.world = context.getWorld();
			this.middle = context.getAbsolutePos(new BlockPos(4, 60, 4));
			this.road = road;
			for (int dx = -48; dx <= 48 + road; dx += 16) {
				for (int dz = -48; dz <= 48; dz += 16) {
					ChunkPos chunk = new ChunkPos(this.middle.add(dx, 0, dz));
					this.world.getChunkManager().addTicket(TICKET, chunk, 2, chunk);
					this.world.getChunk(chunk.x, chunk.z);
				}
			}
			// Whatever a failed test next door has left behind.
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, 0, -HALF), this.middle.add(HALF + road, 13, HALF))) {
				if (!this.world.getBlockState(pos).isAir()) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
			ground((pos) -> this.world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18));
		}

		void ground(java.util.function.Consumer<BlockPos> each) {
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, -1, -HALF), this.middle.add(HALF, -1, HALF))) { each.accept(pos); }
			if (this.road > 0) {
				for (BlockPos pos : BlockPos.iterate(this.middle.add(HALF + 1, -1, -14), this.middle.add(HALF + this.road, -1, 14))) { each.accept(pos); }
			}
		}

		void inhabit(int size, boolean standing) {
			this.config.camps.scavengingEnabled = false;
			this.director = new PopulationDirector(this.world, this.state, () -> this.config, 1L, true);
			this.crew = new PopulationGroup(PopulationSeeder.uuid(this.random), this.middle.getX(), this.middle.getZ(), 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(this.crew, i < 3 ? CrossedArchetype.NAMED_CREW : i < 6 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK, this.random); }
			this.crew.crew = true;
			this.crew.leader();
			this.state.add(this.crew);
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					this.state.regions.put(PopulationState.regionKey((int) Math.floor(this.crew.x / 512) + x, (int) Math.floor(this.crew.z / 512) + z), new PopulationState.Region());
				}
			}
			this.crew.nextIntelAt = Long.MAX_VALUE;
			this.crew.assign(GroupObjective.REST, this.crew.x, this.crew.z, 1_000_000L);
			this.camp = new PopulationCamp(this.crew.id(), false, this.middle.getX(), this.middle.getZ());
			this.camp.nextPartyAt = Long.MAX_VALUE;
			this.camp.moodUntil = Long.MAX_VALUE;
			this.state.camps.add(this.camp);
			if (standing) {
				CampSite.build(this.world, this.middle, Direction.SOUTH);
				this.camp.y = this.middle.getY();
				this.camp.built = true;
			}
			PopulationDirector.attach(this.director);
			int i = 0;
			for (PopulationMember member : List.copyOf(this.crew.members())) {
				BlockPos at = this.middle.add(-1 + i % 4, 0, 4 + i / 4);
				this.bodies.add(this.director.embody(this.crew, member, at));
				i++;
			}
		}

		void clear() {
			if (this.director != null) { PopulationDirector.detach(this.director); }
			for (Entity entity : this.world.getOtherEntities(null, new Box(this.middle).expand(60.0D + this.road, 14.0D, 60.0D),
					entity -> entity instanceof Crossed || entity instanceof net.minecraft.entity.ItemEntity)) { entity.discard(); }
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-16, 0, -16), this.middle.add(16, 12, 16))) {
				if (!this.world.getBlockState(pos).isAir()) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
			for (int down = 0; down < 6; down++) {
				int by = down;
				ground(pos -> this.world.setBlockState(pos.down(by), Blocks.AIR.getDefaultState(), 18));
			}
		}
	}

	private record Guest(ServerPlayerEntity player, EmbeddedChannel channel) {
		static Guest join(ServerWorld world, Vec3d at, GameMode mode) {
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "camp-guest"), false);
			var player = new ServerPlayerEntity(world.getServer(), world, client.gameProfile(), client.syncedOptions());
			var connection = new ClientConnection(NetworkSide.SERVERBOUND);
			var channel = new EmbeddedChannel(connection);
			world.getServer().getPlayerManager().onPlayerConnect(connection, player, client);
			player.changeGameMode(mode);
			player.setNoGravity(true);
			player.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
			return new Guest(player, channel);
		}

		void use(BlockPos pos, ItemStack stack) {
			this.player.setStackInHand(Hand.MAIN_HAND, stack);
			this.player.interactionManager.interactBlock(this.player, this.player.getServerWorld(), stack, Hand.MAIN_HAND,
					new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));
		}

		void leave() {
			if (!this.player.isRemoved()) { this.player.getServer().getPlayerManager().remove(this.player); }
			this.channel.finishAndReleaseAll();
		}
	}

	private static BlockPos find(CampLayout.Kind kind, BlockPos middle, Direction facing) {
		for (CampLayout.Piece piece : CampLayout.pieces()) {
			if (piece.kind() == kind) { return middle.add(CampLayout.turn(piece.at(), facing)); }
		}
		throw new IllegalStateException();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_build", tickLimit = 100, required = true)
	public void aCampIsPutUpOnNaturalGroundAndWorksLikeOne(TestContext context) {
		Site site = new Site(context, 0);
		ServerWorld world = site.world;
		// A gentle slope, a tree on it.
		for (BlockPos pos : BlockPos.iterate(site.middle.add(4, 0, -HALF), site.middle.add(HALF, 0, HALF))) { world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18); }
		for (int up = 0; up < 5; up++) { world.setBlockState(site.middle.add(-3, up, 2), Blocks.OAK_LOG.getDefaultState(), 18); }
		BlockPos found = CampSite.find(world, site.middle.getX(), site.middle.getZ(), 0);
		context.assertTrue(found != null, "a gentle slope with a tree is a fine place");
		world.setBlockState(site.middle.add(6, 1, 6), Blocks.CHEST.getDefaultState());
		context.assertTrue(CampSite.find(world, site.middle.getX(), site.middle.getZ(), 0) == null, "never where somebody has put something");
		world.setBlockState(site.middle.add(6, 1, 6), Blocks.AIR.getDefaultState());
		Guest guest = Guest.join(world, Vec3d.ofBottomCenter(site.middle.add(0, 3, 5)), GameMode.SURVIVAL);
		guest.player().setInvulnerable(true);
		try {
			for (Direction facing : Direction.Type.HORIZONTAL) {
				CampSite.build(world, found, facing);
				for (CampLayout.Piece piece : CampLayout.pieces()) {
					BlockState state = world.getBlockState(found.add(CampLayout.turn(piece.at(), facing)));
					context.assertTrue(state.getBlock() instanceof CampPieceBlock block && block.piece(state) == piece, "every piece stands where it belongs");
				}
				BlockPos crate = find(CampLayout.Kind.CRATE, found, facing);
				guest.use(crate, ItemStack.EMPTY);
				context.assertTrue(world.getBlockEntity(crate) instanceof CampCrateBlockEntity box && !box.isEmpty(), "a crate has something in it");
				BlockPos fire = find(CampLayout.Kind.FIRE, found, facing);
				guest.player().closeHandledScreen();
				guest.use(fire, new ItemStack(Items.WATER_BUCKET));
				context.assertTrue(!CampSite.burning(world, found, facing), "a bucket of water puts the fire out");
				context.assertTrue(CampSite.lightFire(world, found, facing, true) && CampSite.burning(world, found, facing), "and it can be lit again");
				BlockPos board = found.add(CampLayout.turn(CampLayout.pieces().stream().filter(piece -> piece.board() && piece.marked()).findFirst().orElseThrow().at(), facing));
				guest.use(board, new ItemStack(Items.WATER_BUCKET));
				context.assertTrue(world.getBlockState(board).get(CampPieceBlock.CLEAN), "blood washes off");
				for (int height = 0; height < 6; height++) {
					BlockPos rung = found.add(CampLayout.turn(new BlockPos(-3, height, -1), facing));
					context.assertTrue(world.getBlockState(rung).isIn(net.minecraft.registry.tag.BlockTags.CLIMBABLE), "the ladder can be climbed at " + height);
				}
				for (BlockPos pos : BlockPos.iterate(found.add(-10, 0, -10), found.add(10, 10, 10))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
		} finally {
			guest.leave();
			site.clear();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_spots", tickLimit = 100, required = true)
	public void thePlacesToBeAreRealPlaces(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(1, true);
		PopulationDirector.detach(site.director);
		context.runAtTick(10, () -> checkPlaces(context, site));
	}

	private static void checkPlaces(TestContext context, Site site) {
		Crossed body = site.bodies.get(0);
		CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
		Map<CampActivity, Integer> usable = new HashMap<>();
		int seats = 0;
		int beds = 0;
		List<String> useless = new ArrayList<>();
		for (CampSpots.Spot spot : CampSpots.all()) {
			Vec3d place = new Vec3d(site.middle.getX() + spot.x(), site.middle.getY() + spot.y(), site.middle.getZ() + spot.z());
			boolean room = life.fits(body, place, spot.y() > 0.0D);
			BlockPos stand = life.beside(body, place, spot.posture() == CampPosture.LIE ? 3.0D : 1.6D);
			boolean reachable = stand != null;
			if (!room || !reachable) {
				useless.add(spot.uses() + " " + String.format("%.2f %.2f", spot.x(), spot.z()) + (room ? " unreachable" : " no room"));
				continue;
			}
			if (spot.posture() == CampPosture.SEAT) { seats++; }
			if (spot.posture() == CampPosture.LIE) { beds++; }
			for (CampActivity use : spot.uses()) { usable.merge(use, 1, Integer::sum); }
		}
		CrossedNomad.LOGGER.info("[Camp] usable {} seats {} beds {} useless {}", usable, seats, beds, useless);
		site.clear();
		context.assertEquals(seats, 4, "all four places on the logs");
		context.assertEquals(beds, 2, "both bedrolls");
		for (CampActivity activity : List.of(CampActivity.RUMMAGE, CampActivity.STASH, CampActivity.TEND_FIRE, CampActivity.PLAN, CampActivity.LISTEN,
				CampActivity.TORMENT, CampActivity.CARVE, CampActivity.KICK, CampActivity.WORSHIP, CampActivity.SORT, CampActivity.SLOUCH)) {
			context.assertTrue(usable.getOrDefault(activity, 0) > 0, "nowhere to " + activity);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_day", tickLimit = 3700, required = true)
	public void everybodyGoesAboutTheirOwnBusiness(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(9, true);
		Map<Crossed, Vec3d> before = new HashMap<>();
		Map<Crossed, CampActivity> doing = new HashMap<>();
		Set<CampActivity> seen = EnumSet.noneOf(CampActivity.class);
		int[] together = {0};
		int[] changes = {0};
		int[] busy = {0};
		int[] seated = {0};
		context.runAtEveryTick(() -> {
			int began = 0;
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && !body.isRemoved(), "nobody dies of living here " + body.getRemovalReason() + body.getHealth() + body.getPos().subtract(Vec3d.of(site.middle)) + body.getRecentDamageSource());
				Vec3d last = before.put(body, body.getPos());
				context.assertTrue(last == null || last.distanceTo(body.getPos()) < 0.7D, "nobody may teleport");
				CampActivity now = body.getCampActivity();
				if (now != CampActivity.NONE) { busy[0]++; }
				if (now != doing.put(body, now) && now != CampActivity.NONE) {
					seen.add(now);
					changes[0]++;
					began++;
				}
				if (body.getCampPosture() == CampPosture.SEAT) {
					seated[0]++;
					context.assertTrue(Math.abs(body.getY() - site.middle.getY() - 0.5625D) < 0.06D, "whoever sits on a log sits on the log, not at " + (body.getY() - site.middle.getY()));
				}
			}
			if (context.getTick() % 100 == 0) {
				StringBuilder line = new StringBuilder();
				for (Crossed body : site.bodies) {
					Vec3d at = body.getPos().subtract(Vec3d.of(site.middle));
					BlockPos to = body.getRoamDestination();
					line.append(String.format(" | %s %.1f,%.1f%s%s", site.director.campBusiness(body), at.x, at.z, to == null ? "" : " to " + to.subtract(site.middle).toShortString(), ""));
				}
				CrossedNomad.LOGGER.info("[Day] {}{}", context.getTick(), line);
			}
			together[0] = Math.max(together[0], began);
			if (context.getTick() == 3600) {
				CrossedNomad.LOGGER.info("[Camp] in 3 minutes: {} changes, {} kinds {}, most at once {}, busy {}%, seated {} ticks", changes[0], seen.size(), seen, together[0],
						busy[0] * 100 / (3600 * site.bodies.size()), seated[0]);
				String fault = site.director.checkConsistency();
				site.clear();
				context.assertTrue(fault == null, "" + fault);
				context.assertTrue(seen.size() >= 9, "only " + seen);
				context.assertTrue(together[0] <= 5, together[0] + " of them started something in the same tick");
				context.assertTrue(busy[0] > 3600 * site.bodies.size() / 2, "mostly they are doing something");
				context.complete();
			}
		});
	}
}
