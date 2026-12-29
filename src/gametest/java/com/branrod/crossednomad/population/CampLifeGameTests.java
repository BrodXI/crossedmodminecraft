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
	static final class Site {
		final ServerWorld world;
		final BlockPos middle;
		final PopulationState state = new PopulationState();
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		final int road;
		Direction gate = Direction.SOUTH;
		PopulationDirector director;
		PopulationGroup crew;
		PopulationCamp camp;
		final List<Crossed> bodies = new ArrayList<>();

		Site(TestContext context, int road) {
			this(context, road, SEEDS.getAndIncrement());
		}

		Site(TestContext context, int road, long seed) {
			this.random = new SplittableRandom(seed);
			this.world = context.getWorld();
			this.middle = context.getAbsolutePos(new BlockPos(4, 60, 4));
			this.road = road;
			hold();
			// Whatever a failed test next door has left behind.
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, 0, -HALF), this.middle.add(HALF + road, 13, HALF))) {
				if (!this.world.getBlockState(pos).isAir()) { this.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
			ground((pos) -> this.world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18));
		}

		/** Keeps the land there for the next 6000 ticks. A longer test has to do this again before they are over. */
		void hold() {
			for (int dx = -48; dx <= 48 + this.road; dx += 16) {
				for (int dz = -48; dz <= 48; dz += 16) {
					ChunkPos chunk = new ChunkPos(this.middle.add(dx, 0, dz));
					this.world.getChunkManager().addTicket(TICKET, chunk, 2, chunk);
					this.world.getChunk(chunk.x, chunk.z);
				}
			}
		}

		/** Whether the animals and people around the site have been loaded too. The land itself always is. */
		boolean settledIn() {
			for (int dx = -32; dx <= 32; dx += 16) {
				for (int dz = -32; dz <= 32; dz += 16) { if (!this.world.isChunkLoaded(ChunkPos.toLong(this.middle.add(dx, 0, dz)))) { return false; } }
			}
			return true;
		}

		void ground(java.util.function.Consumer<BlockPos> each) {
			for (BlockPos pos : BlockPos.iterate(this.middle.add(-HALF, -1, -HALF), this.middle.add(HALF, -1, HALF))) { each.accept(pos); }
			if (this.road > 0) {
				for (BlockPos pos : BlockPos.iterate(this.middle.add(HALF + 1, -1, -14), this.middle.add(HALF + this.road, -1, 14))) { each.accept(pos); }
			}
		}

		void inhabit(int size, boolean standing) {
			inhabit(size, standing, i -> i < 3 ? CrossedArchetype.NAMED_CREW : i < 6 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK);
		}

		void inhabit(int size, boolean standing, java.util.function.IntFunction<CrossedArchetype> tiers) {
			this.config.camps.scavengingEnabled = false;
			this.director = new PopulationDirector(this.world, this.state, () -> this.config, 1L, true);
			this.crew = new PopulationGroup(PopulationSeeder.uuid(this.random), this.middle.getX(), this.middle.getZ(), 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(this.crew, tiers.apply(i), this.random); }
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
				CampSite.build(this.world, this.middle, this.gate);
				this.camp.facing = this.gate;
				this.camp.y = this.middle.getY();
				this.camp.built = true;
			}
			PopulationDirector.attach(this.director);
			int i = 0;
			for (PopulationMember member : List.copyOf(this.crew.members())) {
				BlockPos at = this.middle.add(com.branrod.crossednomad.camp.CampLayout.turn(new BlockPos(-1 + i % 4, 0, 4 + i / 4), this.gate));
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
			// Other tests wait a fixed number of ticks for their own chunks.
			for (int dx = -48; dx <= 48 + this.road; dx += 16) {
				for (int dz = -48; dz <= 48; dz += 16) {
					ChunkPos chunk = new ChunkPos(this.middle.add(dx, 0, dz));
					this.world.getChunkManager().removeTicket(TICKET, chunk, 2, chunk);
				}
			}
		}
	}

	record Guest(ServerPlayerEntity player, EmbeddedChannel channel) {
		static Guest join(ServerWorld world, Vec3d at, GameMode mode) {
			return join(world, at, mode, "camp-guest");
		}

		static Guest join(ServerWorld world, Vec3d at, GameMode mode, String name) {
			var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), name), false);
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
		Map<Crossed, Integer> shoved = new HashMap<>();
		Map<Crossed, Integer> burning = new HashMap<>();
		CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
		context.runAtEveryTick(() -> {
			int began = 0;
			for (Crossed body : site.bodies) {
				int flames = com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, body.getPos()) ? burning.merge(body, 1, Integer::sum) : 0;
				if (flames == 0) { burning.remove(body); }
				if (flames == 1 || flames > 40 && flames <= 60 || flames > 0 && flames % 100 == 0) {
					var role = body.getCampRole();
					CrossedNomad.LOGGER.info("[Flames] {} ticks: {} at {} {} velocity {} out {} | {}{}{}{}{}{}{} target {} health {} hurt {}", flames, body.getArchetype(), body.getPos().subtract(Vec3d.of(site.middle)),
							body.isOnGround() ? "ground" : "air", body.getVelocity(), life.wayOut(body) == null ? null : life.wayOut(body).subtract(site.middle).toShortString(), site.director.campBusiness(body),
							role.resident() ? " resident" : "", role.steppingOut() ? " stepping" : "", role.alarmed() ? " alarmed" : "", role.aloft() ? " aloft" : "", role.rising() ? " rising" : "",
							role.homewardOrdered() ? " homeward" : "", body.getTarget(), body.getHealth(), body.hurtTime);
				}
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
					// Somebody else may shove them. Then they have to be up again the next moment.
					boolean onIt = Math.abs(body.getY() - site.middle.getY() - 0.5625D) < 0.06D;
					shoved.put(body, onIt ? 0 : shoved.getOrDefault(body, 0) + 1);
					context.assertTrue(onIt || shoved.get(body) <= 2, "whoever sits on a log sits on the log, not at " + body.getPos().subtract(Vec3d.of(site.middle)) + " place " + body.getCampRole().place());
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

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_alarm", tickLimit = 5000, required = true)
	public void aSurvivorEndsTheIdyllAndLaterItGoesOn(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(8, true);
		Guest[] guest = {null};
		int[] calm = {-1};
		long[] came = {0L};
		Set<Integer> looked = new java.util.HashSet<>();
		Map<Crossed, Boolean> idle = new HashMap<>();
		Map<Crossed, Integer> fighting = new HashMap<>();
		Map<Crossed, Float> health = new HashMap<>();
		// Who or what hurt them, and how much in all.
		Map<String, Float> hurt = new java.util.TreeMap<>();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			for (Crossed body : site.bodies) {
				Float before = health.put(body, body.getHealth());
				if (before == null || before <= body.getHealth()) { continue; }
				var source = body.getRecentDamageSource();
				String cause = source == null ? "unknown" : source.getName() + (source.getAttacker() == null ? "" : " by " + source.getAttacker().getType().getUntranslatedName());
				hurt.merge((body.isAlive() ? "" : "died of ") + cause, before - body.getHealth(), Float::sum);
			}
			// He turns up while they are in the middle of things.
			if (came[0] == 0L && tick >= 400 && site.bodies.stream().filter(body -> body.getCampActivity() != CampActivity.NONE).count() >= 4) {
				came[0] = tick;
				guest[0] = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 0, 11)), GameMode.SURVIVAL);
				guest[0].player().addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.RESISTANCE, 20000, 4));
				for (Crossed body : site.bodies) { idle.put(body, body.getCampActivity() == CampActivity.NONE); }
			}
			if (came[0] == 0L) {
				context.assertTrue(tick < 1000, "they are never at it");
				return;
			}
			if (tick > came[0] && tick <= came[0] + 400) {
				for (Crossed body : site.bodies) {
					boolean now = body.getCampActivity() == CampActivity.NONE;
					if (now && !idle.put(body, true)) { looked.add((int) (tick - came[0])); }
					fighting.merge(body, body.getTarget() != null && !now ? 1 : 0, (before, more) -> more == 0 ? 0 : before + 1);
					context.assertTrue(fighting.get(body) <= 2, "nobody fights sitting down");
				}
			}
			if (tick == came[0] + 400) {
				long after = site.bodies.stream().filter(body -> body.getTarget() == guest[0].player()).count();
				long busy = site.bodies.stream().filter(body -> body.getCampActivity() != CampActivity.NONE).count();
				CrossedNomad.LOGGER.info("[Camp] alarm: {} after the survivor, {} still busy, got up in ticks {}", after, busy, looked);
				guest[0].leave();
				guest[0] = null;
				if (after < 5 || busy > 1) { site.clear(); }
				context.assertTrue(after >= 5 && busy <= 1, "a survivor at the gate is everybody's business: " + after + " " + busy);
			}
			if (tick > came[0] + 460 && calm[0] < 0 && site.bodies.stream().filter(body -> body.getCampActivity() != CampActivity.NONE).count() >= 5) {
				calm[0] = (int) (tick - came[0]) - 400;
				CrossedNomad.LOGGER.info("[Camp] back to normal after {} ticks", calm[0]);
				CrossedNomad.LOGGER.info("[Camp] hurt meanwhile: {}", hurt);
				String fault = site.director.checkConsistency();
				long alive = site.bodies.stream().filter(Crossed::isAlive).count();
				site.clear();
				context.assertEquals(alive, 8L, "nobody died of their own people or the fire " + hurt);
				context.assertTrue(calm[0] > 160, "nobody forgets that quickly");
				context.assertTrue(fault == null, "" + fault);
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_reload", tickLimit = 1200, required = true)
	public void whoeverSatByTheFireStillSitsThereAfterwards(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(8, true);
		context.runAtTick(700, () -> {
			record Kept(NbtCompound nbt, CampActivity activity, Vec3d at) { }
			Map<UUID, Kept> before = new HashMap<>();
			PopulationDirector.detach(site.director);
			for (Crossed body : site.bodies) {
				NbtCompound nbt = new NbtCompound();
				body.saveSelfNbt(nbt);
				before.put(body.getUuid(), new Kept(nbt, body.getCampRole().settled() ? body.getCampActivity() : CampActivity.NONE, body.getPos()));
				body.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			}
			NbtCompound saved = site.state.writeNbt(new NbtCompound(), site.world.getRegistryManager());
			PopulationState restored = PopulationState.fromNbt(saved, site.world.getRegistryManager());
			context.assertEquals(restored.camps.size(), 1, "one camp");
			context.assertTrue(restored.camps.get(0).built, "that is not put up a second time");
			PopulationDirector director = new PopulationDirector(site.world, restored, () -> site.config, 2L, true);
			PopulationDirector.attach(director);
			site.director = director;
			site.bodies.clear();
			// One tick later their chunks are back, too.
			context.runAtTick(702, () -> {
				for (Kept kept : before.values()) { site.world.spawnEntity(net.minecraft.entity.EntityType.getEntityFromNbt(kept.nbt(), site.world).orElseThrow()); }
			});
			// Before anybody can have thought of something new.
			context.runAtTick(704, () -> {
				int busy = 0;
				for (Kept kept : before.values()) {
					Crossed body = (Crossed) site.world.getEntity(kept.nbt().getUuid("UUID"));
					context.assertTrue(body != null, "they are back");
					if (kept.activity() == CampActivity.NONE || kept.nbt().getCompound("CampRole").getLong("Until") <= site.world.getTime()) { continue; }
					busy++;
					context.assertTrue(body.getCampActivity() == kept.activity() && body.getPos().isInRange(kept.at(), 0.3D),
							kept.activity() + " at " + kept.at() + " became " + body.getCampActivity() + " at " + body.getPos() + " target " + body.getTarget() + " hurt " + body.hurtTime + " by " + body.getRecentDamageSource()
									+ " velocity " + body.getVelocity() + " was moving " + kept.nbt().get("Motion") + " fire " + body.getFireTicks() + " jump " + body.isOnGround());
				}
				CrossedNomad.LOGGER.info("[Camp] after the reload {} are doing just what they did", busy);
				context.assertTrue(busy >= 1, "somebody was busy");
			});
			context.runAtTick(740, () -> {
				List<Crossed> there = site.world.getEntitiesByClass(Crossed.class, new Box(site.middle).expand(40.0D), Entity::isAlive);
				context.assertTrue(there.stream().allMatch(body -> before.containsKey(body.getUuid())), "somebody new has turned up");
				String fault = director.checkConsistency();
				int people = restored.groups().stream().mapToInt(PopulationGroup::size).sum();
				site.clear();
				context.assertEquals(there.size(), 8, "nobody twice, nobody lost");
				context.assertEquals(people, 8, "records");
				context.assertTrue(fault == null, "" + fault);
				context.complete();
			});
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_party", tickLimit = 6000, required = true)
	public void someGoOutAndComeBackWithSomething(TestContext context) { thereAndBack(context, Direction.SOUTH); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_party_behind", tickLimit = 6000, required = true)
	public void whoeverComesHomeFromBehindGoesRoundToTheGate(TestContext context) { thereAndBack(context, Direction.WEST); }

	/** Neither the crew at home nor somebody in a hole keeps the others from going. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_party_hole", tickLimit = 3000, required = true)
	public void theOthersGoOnWithoutWhoeverIsTrapped(TestContext context) {
		Site site = new Site(context, 48);
		site.inhabit(9, true);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE);
		PopulationGroup[] party = {null};
		List<Crossed> gone = new ArrayList<>();
		Crossed[] trapped = {null};
		String[] fault = {null};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 200) {
				party[0] = site.director.engine().sendParty(site.crew, site.camp, 3);
				party[0].assign(GroupObjective.SCAVENGE, site.middle.getX() + 50.0D, site.middle.getZ(), 1_000_000L);
				for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { gone.add(body); } }
			}
			if (tick < 240 || fault[0] != null) { return; }
			for (Crossed body : gone) {
				if (body.getTarget() == null && body.getTerrainDebugSummary().contains("GROUP_REJOIN")) { fault[0] = body.getArchetype() + " goes back to the crew at home"; }
			}
			Crossed lead = site.director.body(party[0].leader().id());
			if (trapped[0] == null && lead != null && lead.getX() - site.middle.getX() > 16.0D && lead.isOnGround()) {
				trapped[0] = lead;
				for (BlockPos pos : BlockPos.iterate(lead.getBlockPos().add(-2, 0, -2), lead.getBlockPos().add(2, 4, 2))) {
					if (Math.max(Math.abs(pos.getX() - lead.getBlockX()), Math.abs(pos.getZ() - lead.getBlockZ())) == 2) { site.world.setBlockState(pos, Blocks.BEDROCK.getDefaultState(), 18); }
				}
			}
			boolean on = trapped[0] != null && gone.stream().filter(body -> body != trapped[0] && body.getX() - site.middle.getX() > 36.0D).count() >= 1L;
			if (fault[0] == null && tick == 2900) { fault[0] = "they wait for " + (trapped[0] == null ? "nobody" : "the one in the hole"); }
			if (on || fault[0] != null) {
				if (trapped[0] != null) {
					for (BlockPos pos : BlockPos.iterate(trapped[0].getBlockPos().add(-4, 0, -4), trapped[0].getBlockPos().add(4, 5, 4))) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
				}
				watcher.leave();
				site.clear();
				context.assertTrue(fault[0] == null, "" + fault[0]);
				CrossedNomad.LOGGER.info("[Camp] tick {}: on without the one in the hole", tick);
				context.complete();
			}
		});
	}

	private static void thereAndBack(TestContext context, Direction gate) {
		Site site = new Site(context, 48);
		site.gate = gate;
		site.inhabit(9, true);
		// Without anybody near they would only be records.
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE);
		PopulationGroup[] party = {null};
		List<Crossed> gone = new ArrayList<>();
		int[] stage = {0};
		double[] farthest = {0.0D};
		Set<CampActivity> outside = EnumSet.noneOf(CampActivity.class);
		Map<Crossed, Vec3d> last = new HashMap<>();
		Set<Crossed> cameIn = new java.util.HashSet<>();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			for (Crossed body : site.bodies) {
				Vec3d was = last.put(body, body.getPos());
				context.assertTrue(body.isAlive() && !body.isRemoved(), "everybody is still there, not " + body.getRemovalReason() + " " + body.getRecentDamageSource() + " at " + body.getPos().subtract(Vec3d.of(site.middle)) + (gone.contains(body) ? " of the party" : ""));
				context.assertTrue(was == null || was.distanceTo(body.getPos()) < 0.9D, "nobody may teleport");
			}
			if (tick == 200) {
				party[0] = site.director.engine().sendParty(site.crew, site.camp, 3);
				context.assertTrue(party[0] != null && party[0].size() == 3 && site.crew.size() == 6, "three get up and go");
				party[0].assign(GroupObjective.SCAVENGE, site.middle.getX() + 50.0D, site.middle.getZ(), 1_000_000L);
				for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { gone.add(body); } }
			}
			if (stage[0] == 0 && tick > 200) {
				for (Crossed body : gone) {
					farthest[0] = Math.max(farthest[0], body.getX() - site.middle.getX());
					if (body.getX() - site.middle.getX() > 30.0D) { outside.add(body.getCampActivity()); }
				}
				// They may also have had enough by themselves, as they do in the world.
				boolean enough = outside.size() >= 3 && party[0].objective() == GroupObjective.HAUL;
				if (enough || outside.size() >= 3 && gone.stream().allMatch(body -> body.getX() - site.middle.getX() > 28.0D)) {
					stage[0] = 1;
					CrossedNomad.LOGGER.info("[Camp] tick {}: the party is out and does {}", tick, outside);
					// Called home early, with what lies about where they are.
					site.director.engine().economy().collect(party[0], site.crew, site.camp);
					party[0].assign(GroupObjective.HAUL, site.camp.x, site.camp.z, 1_000_000L);
				}
			}
			if (stage[0] == 1) {
				for (Crossed body : gone) {
					if (Math.hypot(body.getX() - site.middle.getX() - 0.5D, body.getZ() - site.middle.getZ() - 0.5D) < 8.0D) { cameIn.add(body); }
				}
			}
			if (stage[0] == 1 && site.state.group(party[0].id()) == null) {
				stage[0] = 2;
				for (Crossed body : gone) {
					double out = Math.hypot(body.getX() - site.middle.getX() - 0.5D, body.getZ() - site.middle.getZ() - 0.5D);
					context.assertTrue(out < 9.5D, "nobody is counted as home who has gone out again, " + out + " from the middle");
				}
				context.assertTrue(cameIn.containsAll(gone), "nobody is counted as home before they are in the camp, " + cameIn.size() + " of " + gone.size() + " were");
				CrossedNomad.LOGGER.info("[Camp] tick {}: back home, {} there, {} to put away", tick, site.crew.size(), site.camp.hauls);
				context.assertEquals(site.crew.size(), 9, "all nine are together again");
				context.assertTrue(site.camp.hauls == 1, "and there is something to put away");
				String fault = site.director.checkConsistency();
				context.assertTrue(fault == null, "" + fault);
			}
			if (stage[0] == 2 && site.camp.hauls == 0) {
				CrossedNomad.LOGGER.info("[Camp] tick {}: put away", tick);
				watcher.leave();
				site.clear();
				context.complete();
			}
			if (tick == 1400 || tick == 2200 || tick == 5990) {
				CrossedNomad.LOGGER.info("[Camp] stuck in stage {} farthest {} {} {} target {} {}", stage[0], farthest[0], outside, party[0] == null ? "" : party[0].objective(), party[0] == null ? 0 : party[0].targetX() - site.middle.getX(), site.state.groups().size());
				for (Crossed body : gone) { CrossedNomad.LOGGER.info("[Camp]   {} {} {}", body.getPos().subtract(Vec3d.of(site.middle)), body.getRoamDestination(), site.director.campBusiness(body) + " " + body.getHealth() + " " + body.getTerrainDebugSummary()); }
				if (tick == 5990) {
					watcher.leave();
					site.clear();
				}
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_raise", tickLimit = 400, required = true)
	public void aCampIsNeverPutUpBeforeSomebodysEyes(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(6, false);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		context.runAtTick(120, () -> {
			boolean built = site.camp.built;
			watcher.leave();
			if (built) { site.clear(); }
			context.assertTrue(!built, "not while somebody watches");
		});
		context.runAtEveryTick(() -> {
			if (context.getTick() <= 121 || !site.camp.built) { return; }
			BlockPos middle = site.camp.middle();
			boolean stands = CampSite.burning(site.world, site.camp.place(), site.camp.blueprint());
			int people = site.crew.size();
			String fault = site.director.checkConsistency();
			CrossedNomad.LOGGER.info("[Camp] put up at {} facing {}, {} people", middle.subtract(site.middle).toShortString(), site.camp.facing, people);
			site.clear();
			context.assertTrue(stands, "the fire burns");
			context.assertEquals(people, 6, "those who stood in the way are records again, not gone");
			context.assertTrue(fault == null, "" + fault);
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_fire_out", tickLimit = 1800, required = true)
	public void aFireThatHasGoneOutIsLitAgainByHand(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(6, true);
		boolean[] tended = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 300) {
				context.assertTrue(CampSite.lightFire(site.world, site.middle, site.camp.facing, false), "it burned");
				context.assertTrue(!CampSite.burning(site.world, site.middle, site.camp.facing), "it is out");
			}
			if (tick <= 300) { return; }
			tended[0] |= site.bodies.stream().anyMatch(body -> body.getCampActivity() == CampActivity.TEND_FIRE);
			if (!CampSite.burning(site.world, site.middle, site.camp.facing)) { return; }
			CrossedNomad.LOGGER.info("[Camp] the fire burns again after {} ticks", tick - 300);
			site.clear();
			context.assertTrue(tended[0], "somebody crouched there and did it");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_corners", tickLimit = 100, required = true)
	public void nobodyIsStuckInACorner(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(5, true);
		PopulationDirector.detach(site.director);
		context.runAtTick(10, () -> {
			Crossed body = site.bodies.get(0);
			CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
			Vec3d before = body.getPos();
			List<String> stuck = new ArrayList<>();
			int points = 0;
			for (double x = -7.0D; x <= 7.0D; x += 0.4D) {
				for (double z = -7.0D; z <= 7.0D; z += 0.4D) {
					for (double y : new double[] {0.0D, 0.3D, 0.5D, 0.5625D, 0.625D}) {
						Vec3d at = new Vec3d(site.middle.getX() + x, site.middle.getY() + y, site.middle.getZ() + z);
						if (!life.fits(body, at, y > 0.0D)) { continue; }
						points++;
						body.setPosition(at);
						body.setOnGround(true);
						if (!life.free(body) || com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, at)) {
							// Out of a deep corner it may take two goes.
							BlockPos out = null;
							for (int go = 0; go < 3 && (go == 0 || out != null && !life.free(body)); go++) {
								out = life.wayOut(body);
								if (out != null) { body.setPosition(Vec3d.ofBottomCenter(out)); }
							}
							if (out == null || !life.free(body)) { stuck.add(String.format("%.1f/%.1f/%.1f", x, y, z) + (out == null ? "" : " via " + out.subtract(site.middle).toShortString())); }
						}
						break;
					}
				}
			}
			body.setPosition(before);
			CrossedNomad.LOGGER.info("[Camp] corners: {} points, no way out of {}: {}", points, stuck.size(), stuck);
			site.clear();
			context.assertTrue(points > 200 && stuck.isEmpty(), stuck.size() + " of " + points);
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_stray_arrow", tickLimit = 200, required = true)
	public void aStrayArrowStartsNoFeud(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(4, true);
		context.runAtTick(20, () -> {
			Crossed clumsy = site.bodies.get(0);
			Crossed hit = site.bodies.get(1);
			context.assertTrue(hit.damage(site.world.getDamageSources().mobAttack(clumsy), 2.0F), "it hurts all the same");
		});
		context.runAtEveryTick(() -> {
			for (Crossed body : site.bodies) { context.assertTrue(!(body.getTarget() instanceof Crossed), "they do not turn on each other"); }
			if (context.getTick() == 180) {
				site.clear();
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_flames", tickLimit = 400, required = true)
	public void whoeverStumblesIntoTheFireGetsOut(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(4, true);
		// Everywhere in the flames that has room for somebody.
		List<double[]> all = new ArrayList<>();
		CampLife room = new CampLife(site.world, site.state, null, () -> site.config);
		for (double x = -0.9D; x <= 0.9D; x += 0.1D) {
			for (double z = -0.3D; z <= 1.6D; z += 0.1D) {
				for (double y : new double[] {0.375D, 0.5D, 0.5625D, 0.625D}) {
					Vec3d at = new Vec3d(site.middle.getX() + x, site.middle.getY() + y, site.middle.getZ() + z);
					if (com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, at) && room.fits(site.bodies.get(0), at, true)) { all.add(new double[] {x, y, z}); }
				}
			}
		}
		context.assertTrue(all.size() >= 7, "room in the fire: " + all.size());
		double[][] spots = new double[7][];
		for (int i = 0; i < 7; i++) { spots[i] = all.get(i * (all.size() - 1) / 6); }
		Crossed body = site.bodies.get(0);
		List<String> stuck = new ArrayList<>();
		for (int i = 0; i < spots.length; i++) {
			double[] spot = spots[i];
			context.runAtTick(20 + i * 50, () -> {
				body.setHealth(body.getMaxHealth());
				body.getCampRole().stop();
				body.refreshPositionAndAngles(site.middle.getX() + spot[0], site.middle.getY() + spot[1], site.middle.getZ() + spot[2], 0.0F, 0.0F);
			});
			context.runAtTick(20 + i * 50 + 47, () -> {
				if (com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, body.getPos())) {
					CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
					stuck.add(java.util.Arrays.toString(spot) + " now " + body.getPos().subtract(Vec3d.of(site.middle)) + " ground " + body.isOnGround() + " stepping " + body.getCampRole().steppingOut()
							+ " out " + life.wayOut(body) + " free " + life.free(body) + " target " + body.getTarget() + " " + site.director.campBusiness(body));
				}
			});
		}
		context.runAtTick(380, () -> {
			site.clear();
			context.assertTrue(stuck.isEmpty(), "" + stuck);
			context.complete();
		});
	}

	/** One of a named crew stood in the flames until they died, still looking for whoever they had been after. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_flames_searching", tickLimit = 1400, required = true)
	public void whoeverStillSearchesGetsOutOfTheFireToo(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(8, true);
		Crossed body = site.bodies.stream().filter(one -> one.getArchetype() == CrossedArchetype.NAMED_CREW).findFirst().orElseThrow();
		CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
		List<Vec3d> all = new ArrayList<>();
		// Where it happened, and everywhere else in the flames that has room for somebody.
		all.add(Vec3d.of(site.middle).add(-0.34337096102535725D, 0.625D, -0.1401913829613477D));
		for (double x = -0.9D; x <= 0.9D; x += 0.1D) {
			for (double z = -0.3D; z <= 1.6D; z += 0.1D) {
				for (double y : new double[] {0.375D, 0.5D, 0.5625D, 0.625D}) {
					Vec3d at = Vec3d.of(site.middle).add(x, y, z);
					if (com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, at) && life.fits(body, at, true)) { all.add(at); }
				}
			}
		}
		context.assertTrue(all.size() >= 8, "room in the fire: " + all.size());
		List<String> stuck = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			Vec3d spot = all.get(i == 0 ? 0 : 1 + (i - 1) * (all.size() - 2) / 10);
			context.runAtTick(20 + i * 100, () -> {
				body.setHealth(body.getMaxHealth());
				body.getCampRole().stop();
				body.startLastKnownTargetSearch(site.middle.add(20, 0, 0));
				body.refreshPositionAndAngles(spot.x, spot.y, spot.z, 0.0F, 0.0F);
			});
			context.runAtTick(20 + i * 100 + 90, () -> {
				if (!body.isAlive() || com.branrod.crossednomad.camp.CampPieceBlock.Fire.burnsAt(site.world, body.getPos())) {
					stuck.add(spot.subtract(Vec3d.of(site.middle)) + " now " + body.getPos().subtract(Vec3d.of(site.middle)) + " health " + body.getHealth() + " searching " + body.hasActiveLastKnownTargetSearch()
							+ " ground " + body.isOnGround() + " stepping " + body.getCampRole().steppingOut() + " out " + life.wayOut(body) + " target " + body.getTarget());
				}
			});
		}
		context.runAtTick(1300, () -> {
			site.clear();
			context.assertTrue(stuck.isEmpty(), stuck.size() + " of 12: " + stuck);
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_ways_out", tickLimit = 4000, required = true)
	public void everybodyWalksOutOfEveryCornerThemselves(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(8, true);
		CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
		List<Vec3d> corners = new ArrayList<>();
		Map<Crossed, Vec3d> from = new HashMap<>();
		Map<Crossed, Long> since = new HashMap<>();
		List<String> stuck = new ArrayList<>();
		Set<Crossed> woken = new java.util.HashSet<>();
		int[] beds = {0};
		int[] next = {0};
		context.runAtTick(5, () -> {
			Crossed probe = site.bodies.get(0);
			Vec3d before = probe.getPos();
			// Seen in a full run.
			corners.add(Vec3d.of(site.middle).add(3.6037D, 0.0D, -5.3963D));
			corners.add(Vec3d.of(site.middle).add(3.9926D, 0.0D, -5.0074D));
			// Where one stood in the flames until he died, and where one never got away from.
			corners.add(Vec3d.of(site.middle).add(-0.34337096102535725D, 0.625D, -0.1401913829613477D));
			corners.add(Vec3d.of(site.middle).add(3.851143174804747D, 0.28125D, -0.2839399427175522D));
			for (double x = -7.0D; x <= 7.0D; x += 0.4D) {
				for (double z = -7.0D; z <= 7.0D; z += 0.4D) {
					for (double y : new double[] {0.0D, 0.3D, 0.5D, 0.5625D, 0.625D}) {
						Vec3d at = Vec3d.of(site.middle).add(x, y, z);
						if (!life.fits(probe, at, y > 0.0D)) { continue; }
						probe.setPosition(at);
						if (!life.free(probe)) { corners.add(at); }
						break;
					}
				}
			}
			probe.setPosition(before);
		});
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 10) { return; }
			for (Crossed body : site.bodies) {
				Vec3d at = from.get(body);
				if (at != null) {
					if (tick - since.get(body) > 5 && tick % 5 == 0 && !body.getCampRole().steppingOut() && life.free(body)) {
						from.remove(body);
					} else if (tick - since.get(body) > 500 && body.getCampRole().place() != null && body.getCampRole().place().isInRange(body.getPos(), 0.2D)
							&& !woken.contains(body)) {
						// Gone to bed right there, which is no trap. From there they have to find out just as well.
						woken.add(body);
						beds[0]++;
						body.getCampRole().disturb(40);
						since.put(body, tick);
					} else if (tick - since.get(body) > 500) {
						stuck.add(at.subtract(Vec3d.of(site.middle)) + " got to " + body.getPos().subtract(Vec3d.of(site.middle)) + " " + site.director.campBusiness(body)
								+ (body.getCampRole().steppingOut() ? " stepping" : "") + (body.getCampRole().rising() ? " rising" : "") + " place " + (body.getCampRole().place() == null ? null : body.getCampRole().place().subtract(Vec3d.of(site.middle)))
								+ " out " + (life.wayOut(body) == null ? null : life.wayOut(body).subtract(site.middle).toShortString()) + (body.getCampRole().alarmed() ? " alarmed" : "") + " target " + body.getTarget());
						from.remove(body);
					}
				} else if (next[0] < corners.size()) {
					body.setHealth(body.getMaxHealth());
					body.getCampRole().stop();
					body.setVelocity(Vec3d.ZERO);
					Vec3d corner = corners.get(next[0]++);
					body.refreshPositionAndAngles(corner.x, corner.y, corner.z, 0.0F, 0.0F);
					from.put(body, corner);
					woken.remove(body);
					since.put(body, tick);
				}
			}
			if (next[0] == corners.size() && from.isEmpty()) {
				CrossedNomad.LOGGER.info("[Camp] walked out of {} corners in {} ticks, {} from their beds, stuck {} {}", corners.size() - stuck.size(), tick, beds[0], stuck.size(), stuck);
				site.clear();
				context.assertTrue(corners.size() > 20 && stuck.isEmpty(), stuck.size() + " of " + corners.size() + " " + stuck);
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_seats", tickLimit = 400, required = true)
	public void nobodyIsShovedOffTheirSeat(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(4, true);
		PopulationDirector.detach(site.director);
		Crossed sitter = site.bodies.get(0);
		Vec3d seat = Vec3d.ofBottomCenter(site.middle.add(0, 0, 9));
		context.runAtTick(5, () -> {
			for (Crossed body : site.bodies) { body.getCampRole().setResident(true); }
			sitter.refreshPositionAndAngles(seat.x, seat.y, seat.z, 0.0F, 0.0F);
			sitter.getCampRole().begin(CampActivity.SIT, CampPosture.GROUND, seat, 0.0F, null, seat, Long.MAX_VALUE);
		});
		double[] moved = {0.0D};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 10) { return; }
			if (tick == 300) {
				site.clear();
				context.assertTrue(moved[0] > 0.5D, "the others do get out of the way, " + moved[0]);
				context.complete();
				return;
			}
			context.assertTrue(sitter.getCampActivity() == CampActivity.SIT && sitter.getPos().isInRange(seat, 0.1D),
					"stays seated, not " + sitter.getCampActivity() + " at " + sitter.getPos().subtract(seat));
			for (int i = 1; i < 4; i++) {
				Crossed other = site.bodies.get(i);
				moved[0] = Math.max(moved[0], other.getPos().distanceTo(seat));
				// Everybody wants past here, again and again.
				if (tick % 40 == i * 5) { other.refreshPositionAndAngles(seat.x + 0.2D, seat.y, seat.z - 0.1D * i, 0.0F, 0.0F); }
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_straggler", tickLimit = 3200, required = true)
	public void whoeverCannotGetHomeFindsAnotherWayInTheirOwnTime(TestContext context) {
		Site site = new Site(context, 48);
		site.inhabit(4, true);
		// Behind the camp, looking elsewhere.
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(-60, 10, 0)), GameMode.CREATIVE);
		BlockPos trap = site.middle.add(40, 0, 0);
		Crossed lost = site.bodies.stream().filter(body -> !body.getUuid().equals(site.crew.leaderId())).findFirst().orElseThrow();
		UUID id = lost.getUuid();
		long[] gone = {-1L};
		context.runAtTick(5, () -> {
			for (BlockPos pos : BlockPos.iterate(trap.add(-2, -1, -2), trap.add(2, 3, 2))) {
				boolean inside = Math.abs(pos.getX() - trap.getX()) < 2 && Math.abs(pos.getZ() - trap.getZ()) < 2 && pos.getY() >= trap.getY() && pos.getY() < trap.getY() + 3;
				site.world.setBlockState(pos, (inside ? Blocks.AIR : Blocks.BEDROCK).getDefaultState(), 18);
			}
			lost.refreshPositionAndAngles(trap, 0.0F, 0.0F);
		});
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 30) { return; }
			if (gone[0] < 0L) {
				if (tick == 60) {
					context.assertTrue(site.director.campLines(watcher.player(), 1).get(0).contains("3 at home, 1 on their way back"), "" + site.director.campLines(watcher.player(), 1));
				}
				if (!site.crew.member(id).physical()) { gone[0] = tick; }
				context.assertTrue(tick < 1600, "gives up on that way after a while");
				return;
			}
			if (!site.crew.member(id).physical()) { return; }
			Entity back = site.world.getEntity(id);
			if (back == null) { return; }
			CrossedNomad.LOGGER.info("[Camp] gave up at {}, home {} ticks later at {}", gone[0], tick - gone[0], back.getPos().subtract(Vec3d.of(site.middle)));
			boolean home = back.getPos().isInRange(Vec3d.of(site.middle), 16.0D);
			double walked = Math.hypot(back.getX() - trap.getX(), back.getZ() - trap.getZ());
			for (BlockPos pos : BlockPos.iterate(trap.add(-2, -1, -2), trap.add(2, 3, 2))) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			watcher.leave();
			site.clear();
			context.assertTrue(walked <= 16.0D + 0.2D * (tick - gone[0]), walked + " blocks in " + (tick - gone[0]) + " ticks");
			context.assertTrue(home && tick - gone[0] >= 120, "home again, and not sooner than on foot: " + (tick - gone[0]) + " " + back.getPos());
			context.complete();
		});
	}
}
