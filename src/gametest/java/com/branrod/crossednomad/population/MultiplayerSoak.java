package com.branrod.crossednomad.population;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.TreeMap;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.marking.MarkDesign;
import com.branrod.crossednomad.multiplayer.Sight;
import com.branrod.crossednomad.registry.StructureBlocks;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;

/** A dedicated server with real games connected to it, see {@code tools/multiplayer/run.py}. Does nothing in any other run. */
public final class MultiplayerSoak implements ModInitializer {
	private static final String SCENES = System.getProperty("crossed.multiplayer");
	private static final int GROUND = -60;

	private PrintWriter out;
	private ServerWorld world;
	private List<String> scenes;
	private int scene = -1;
	private int tick;
	private int waited;
	private PopulationDirector director;
	private PopulationGroup band;
	private final List<Crossed> bodies = new ArrayList<>();
	private final List<CampLifeGameTests.Guest> guests = new ArrayList<>();
	private long started;
	private final List<Long> took = new ArrayList<>();

	@Override
	public void onInitialize() {
		if (SCENES == null) { return; }
		this.scenes = Arrays.asList(SCENES.split(","));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			this.world = server.getOverworld();
			this.out = Sight.open("server");
			boolean natural = this.scenes.contains("apart");
			if (natural) { ConfigManager.get().progression.worldAgeOffsetDays = 45.0D; }
			else {
				ConfigManager.get().spawning.crossedSpawningEnabled = false;
				this.world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
				this.world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
				this.world.getGameRules().get(GameRules.KEEP_INVENTORY).set(true, server);
				this.world.setTimeOfDay(5000L);
			}
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> this.started = System.nanoTime());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			this.took.add(System.nanoTime() - this.started);
			tick(server);
		});
	}

	private ServerPlayerEntity player(String name) { return this.world.getServer().getPlayerManager().getPlayer(name); }

	private void tick(MinecraftServer server) {
		if (this.scene >= this.scenes.size()) {
			// The games have to hear that it is over before they lose the server.
			if (++this.tick == 40) { server.stop(false); }
			return;
		}
		ServerPlayerEntity a = player("Anna"), b = player("Ben");
		if (this.scene < 0) {
			if (++this.waited < 100) { return; }
			if (!this.scenes.contains("apart") && (a == null || b == null)) {
				this.waited = 0;
				return;
			}
			next();
			return;
		}
		long time = this.world.getTime();
		for (ServerPlayerEntity player : Arrays.asList(a, b)) {
			if (player == null || player.isRemoved()) { continue; }
			String name = player.getGameProfile().getName();
			for (var entity : this.world.iterateEntities()) { if (entity != null && entity.distanceTo(player) < 60.0D) { Sight.body(this.out, time, name, entity); } }
			if (time % 100L == 0L) { Sight.blocks(this.out, time, name, this.world, player.getBlockPos()); }
		}
		boolean over = switch (this.scenes.get(this.scene)) {
			case "chase" -> chase(a, b, this.tick);
			case "seats" -> seats(a, b, this.tick);
			case "marks" -> marks(a, b, this.tick);
			case "boats" -> boats(a, b, this.tick);
			case "apart" -> apart(this.tick);
			default -> throw new IllegalArgumentException(this.scenes.get(this.scene));
		};
		this.tick++;
		if (over) { next(); }
	}

	private void next() {
		for (Crossed body : this.bodies) { body.discard(); }
		this.bodies.clear();
		if (this.director != null) { PopulationDirector.detach(this.director); }
		this.tick = 0;
		if (++this.scene < this.scenes.size()) {
			say("SCENE " + this.scenes.get(this.scene));
			this.out.println(this.world.getTime() + "\t-\tSCENE\t" + this.scenes.get(this.scene));
			return;
		}
		for (ServerPlayerEntity player : Arrays.asList(player("Anna"), player("Ben"))) { tell(player, "end"); }
		this.guests.forEach(CampLifeGameTests.Guest::leave);
		this.out.close();
		say("DONE");
	}

	private static void say(String text) { CrossedNomad.LOGGER.info("[Multiplayer] {}", text); }

	private static void tell(ServerPlayerEntity player, String order) { if (player != null) { player.sendMessage(Text.literal("!" + order)); } }

	private void put(ServerPlayerEntity player, double x, double z, float yaw, GameMode mode) {
		player.changeGameMode(mode);
		player.setHealth(player.getMaxHealth());
		player.teleport(this.world, x + 0.5D, GROUND, z + 0.5D, yaw, 10.0F);
	}

	private void band(CrossedArchetype tier, int people, BlockPos at) {
		SplittableRandom random = new SplittableRandom(at.asLong() * 31L + people + this.scene);
		PopulationState state = new PopulationState();
		CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		config.camps.campsEnabled = false;
		this.director = new PopulationDirector(this.world, state, () -> config, 3L, true);
		this.band = new PopulationGroup(PopulationSeeder.uuid(random), at.getX(), at.getZ(), 0L);
		for (int i = 0; i < people; i++) { PopulationSeeder.add(this.band, tier, random); }
		this.band.leader();
		this.band.nextIntelAt = Long.MAX_VALUE;
		this.band.food = 3.0D * people;
		state.add(this.band);
		this.band.assign(GroupObjective.REST, at.getX(), at.getZ(), 1_000_000L);
		PopulationDirector.attach(this.director);
		int i = 0;
		for (PopulationMember member : List.copyOf(this.band.members())) {
			this.bodies.add(this.director.embody(this.band, member, at.add(i % 3 * 3 - 3, 0, i / 3 * 3 - 3)));
			i++;
		}
	}

	private String after() {
		TreeMap<String, Integer> after = new TreeMap<>();
		for (Crossed body : this.bodies) {
			if (!body.isAlive()) { after.merge("dead", 1, Integer::sum); continue; }
			String whom = body.getTarget() == null ? "nobody" : body.getTarget().getName().getString() + (body.getTarget().isRemoved() ? " (GONE)" : body.getTarget().isAlive() ? "" : " (DEAD)");
			after.merge(whom, 1, Integer::sum);
		}
		return after.toString();
	}

	// ---------------------------------------------------------------- the scenes

	/** One is killed and comes back, the other leaves the server in the middle of it and comes back too. */
	private boolean chase(ServerPlayerEntity a, ServerPlayerEntity b, int at) {
		if (at == 0) {
			put(a, 18, 0, 90.0F, GameMode.SURVIVAL);
			put(b, 22, 8, 90.0F, GameMode.SURVIVAL);
			a.setSpawnPoint(this.world.getRegistryKey(), new BlockPos(18, GROUND, 40), 0.0F, true, false);
			b.setSpawnPoint(this.world.getRegistryKey(), new BlockPos(22, GROUND, 40), 0.0F, true, false);
		}
		if (at == 40) { band(CrossedArchetype.PACK, 6, new BlockPos(0, GROUND, 0)); }
		if (at >= 40 && b != null && at < 700) { b.setHealth(b.getMaxHealth()); }
		if (at >= 40 && a != null && at < 250 && a.isAlive()) { a.setHealth(a.getMaxHealth()); }
		if (at == 90 || at == 200) { tell(a, "shot chase-" + at); tell(b, "shot chase-" + at); }
		if (at == 250 && a != null) { a.damage(this.world.getDamageSources().mobAttack(this.bodies.getFirst()), 1000.0F); }
		if (at == 450 && b != null) { b.networkHandler.disconnect(Text.literal("test")); }
		if (at >= 40 && at % 50 == 0) { say("chase " + at + " after " + after() + " Anna " + (a == null ? "away" : a.getHealth()) + " Ben " + (b == null ? "away" : b.getHealth())); }
		return at >= 1000 && a != null && b != null;
	}

	/** One log and one cot for two players and a Crossed. */
	private boolean seats(ServerPlayerEntity a, ServerPlayerEntity b, int at) {
		BlockPos log = new BlockPos(60, GROUND, 60), other = log.east(3), cot = log.south(3);
		if (at == 0) {
			this.world.setBlockState(log, StructureBlocks.LOG_BENCH.getDefaultState());
			this.world.setBlockState(other, StructureBlocks.LOG_BENCH.getDefaultState());
			var bed = StructureBlocks.CANVAS_COT.getDefaultState().with(net.minecraft.block.BedBlock.FACING, Direction.EAST);
			this.world.setBlockState(cot, bed.with(net.minecraft.block.BedBlock.PART, BedPart.FOOT), 18);
			this.world.setBlockState(cot.east(), bed.with(net.minecraft.block.BedBlock.PART, BedPart.HEAD), 18);
			put(a, 60, 61, 180.0F, GameMode.SURVIVAL);
			put(b, 61, 61, 180.0F, GameMode.SURVIVAL);
			this.world.setTimeOfDay(14000L);
		}
		if (at == 60) { tell(a, "use " + log.getX() + " " + log.getY() + " " + log.getZ()); }
		if (at == 80) { tell(b, "use " + log.getX() + " " + log.getY() + " " + log.getZ()); }
		if (at == 100) {
			say("seats: Anna sits " + a.hasVehicle() + ", Ben too " + b.hasVehicle());
			tell(b, "shot seats");
			tell(a, "sneak");
		}
		if (at == 130) { tell(b, "use " + log.getX() + " " + log.getY() + " " + log.getZ()); }
		if (at == 150) {
			say("seats: Anna up " + !a.hasVehicle() + ", Ben sits " + b.hasVehicle());
			tell(a, "use " + cot.getX() + " " + cot.getY() + " " + cot.getZ());
			tell(b, "sneak");
		}
		if (at == 180) { tell(b, "use " + cot.getX() + " " + cot.getY() + " " + cot.getZ()); }
		if (at == 200) {
			say("seats: Anna sleeps " + a.isSleeping() + ", Ben too " + b.isSleeping() + ", cot " + this.world.getBlockState(cot));
			tell(b, "shot cot");
			a.networkHandler.disconnect(Text.literal("asleep"));
		}
		if (at == 230) {
			say("seats: Anna left asleep, cot " + this.world.getBlockState(cot));
			tell(b, "use " + cot.getX() + " " + cot.getY() + " " + cot.getZ());
		}
		if (at == 250) { say("seats: Ben sleeps " + b.isSleeping()); b.wakeUp(false, true); this.world.setTimeOfDay(5000L); }
		return at >= 420 && a != null && b != null;
	}

	/** Marks, a stake with a player's head and a camp, seen by one who was there, one who comes later and one who joins later. */
	private boolean marks(ServerPlayerEntity a, ServerPlayerEntity b, int at) {
		BlockPos wall = new BlockPos(100, GROUND, 100);
		if (at == 0) {
			put(a, 104, 106, 180.0F, GameMode.CREATIVE);
			put(b, 900, 900, 180.0F, GameMode.CREATIVE);
			for (int x = 0; x < 10; x++) { for (int y = 0; y < 3; y++) { this.world.setBlockState(wall.add(x, y, 0), Blocks.OAK_PLANKS.getDefaultState()); } }
			CampSite.build(this.world, wall.add(4, -1, 16), Direction.NORTH);
		}
		if (at == 60) {
			int x = 0;
			for (MarkDesign design : List.of(MarkDesign.HANDPRINT_PRESS, MarkDesign.CROSS_DOUBLE_LARGE_SMALL, MarkDesign.HEADCOUNT, MarkDesign.CREW_CROWS)) {
				say("marks: " + design + " " + BaseMarkings.paint(this.world, wall.add(x, 0, 0), Direction.SOUTH, Direction.UP, design, design.finishes().getFirst()));
				x += design.width();
			}
			say("marks: stake " + HeadStakeBlock.plant(this.world, wall.add(2, 0, 3), Direction.SOUTH, HeadStakeBlock.Style.FRESH, new ProfileComponent(b.getGameProfile())));
		}
		if (at == 160) { tell(a, "shot marks"); this.world.breakBlock(wall, false); }
		if (at == 200) { put(b, 103, 106, 180.0F, GameMode.CREATIVE); }
		if (at == 330) { tell(b, "shot marks"); a.networkHandler.disconnect(Text.literal("test")); }
		if (at == 560) { tell(a, "shot marks-rejoined"); }
		return at >= 700 && a != null && b != null;
	}

	/** Two survivors on a lake, one of whom leaves in the middle of it, with a boat of theirs on the shore. */
	private boolean boats(ServerPlayerEntity a, ServerPlayerEntity b, int at) {
		int left = 300, right = 370;
		if (at == 0) {
			put(a, right + 4, 300, 90.0F, GameMode.SURVIVAL);
			put(b, right + 4, 310, 90.0F, GameMode.SURVIVAL);
			for (int x = left; x < right; x++) { for (int z = 265; z <= 345; z++) { for (int y = GROUND - 3; y < GROUND; y++) { this.world.setBlockState(new BlockPos(x, y, z), Blocks.WATER.getDefaultState(), 18); } } }
			this.world.spawnEntity(new BoatEntity(this.world, left + 1.5D, GROUND, 303.5D));
		}
		if (at == 60) {
			band(CrossedArchetype.PACK, 6, new BlockPos(left - 10, GROUND, 304));
			for (int i = 0; i < 6; i++) { this.bodies.get(i).setCarriedBoat(i < 2 ? new ItemStack(Items.OAK_BOAT) : ItemStack.EMPTY, false); }
			for (Crossed body : this.bodies) { body.setTarget(this.bodies.indexOf(body) % 2 == 0 ? a : b); }
		}
		if (at >= 60) { for (ServerPlayerEntity player : Arrays.asList(a, b)) { if (player != null && player.isAlive()) { player.setHealth(player.getMaxHealth()); } } }
		if (at == 260) { tell(a, "shot boats"); tell(b, "shot boats"); }
		if (at == 320 && a != null) { a.networkHandler.disconnect(Text.literal("test")); }
		if (at >= 60 && at % 40 == 0) {
			long afloat = this.bodies.stream().filter(body -> body.getVehicle() instanceof BoatEntity).count();
			double x = this.bodies.stream().mapToDouble(Crossed::getX).average().orElse(0.0D);
			say(String.format(Locale.ROOT, "boats %d after %s, %d in boats, %.0f blocks across, crossings %s", at, after(), afloat, x - left,
					this.bodies.stream().map(Crossed::getBoatCrossing).distinct().map(one -> one == null ? "none" : one.phase().toString()).toList()));
		}
		return at >= 1200 && a != null && b != null;
	}

	/** Six survivors in six places of a natural world without games of their own, each with more people around than the server may show at once. */
	private boolean apart(int at) {
		int[][] places = {{-400, -60}, {2000, 0}, {0, 2000}, {-2000, 0}, {0, -2000}, {2000, 2000}};
		PopulationDirector live = PopulationDirector.get();
		if (at == 0) {
			for (int[] place : places) {
				CampLifeGameTests.Guest guest = CampLifeGameTests.Guest.join(this.world, new Vec3d(place[0], 200, place[1]), GameMode.SURVIVAL, "Guest" + this.guests.size());
				this.guests.add(guest);
				guest.player().setInvulnerable(true);
				this.world.getChunk(place[0] >> 4, place[1] >> 4);
				guest.player().refreshPositionAndAngles(place[0] + 0.5D, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, place[0], place[1]), place[1] + 0.5D, 0.0F, 0.0F);
			}
		}
		for (CampLifeGameTests.Guest guest : this.guests) {
			this.world.getChunkManager().updatePosition(guest.player());
			Object message;
			while ((message = guest.channel().readOutbound()) != null) { io.netty.util.ReferenceCountUtil.release(message); }
		}
		// The land comes at its own pace, however fast the clock runs.
		if (at == 200 && !Arrays.stream(places).allMatch(place -> this.world.shouldTickEntity(new BlockPos(place[0] + 110, 64, place[1])) && this.world.shouldTickEntity(new BlockPos(place[0] - 110, 64, place[1])))) {
			this.tick--;
			return false;
		}
		if (at == 200) {
			this.world.getServer().getTickManager().startSprint(Integer.MAX_VALUE);
			int[] sent = new int[places.length];
			int turn = 0;
			for (PopulationGroup group : List.copyOf(live.state().groups())) {
				if (group.homeVillage() != null || live.engine().campOf(group) != null) { continue; }
				// Whoever is first on the list comes to the first of them, as when that one has played for longer.
				while (turn < places.length && sent[turn] >= 90) { turn++; }
				if (turn == places.length) { break; }
				double angle = sent[turn] * 0.7D;
				live.engine().setPhysicalPosition(group, places[turn][0] + Math.cos(angle) * 110.0D, places[turn][1] + Math.sin(angle) * 110.0D);
				group.assign(GroupObjective.REST, group.x, group.z, 1_000_000L);
				sent[turn] += group.size();
			}
			say("apart: people sent " + Arrays.toString(sent));
			this.took.clear();
		}
		if (at > 200 && at % 400 == 0) {
			StringBuilder near = new StringBuilder();
			for (CampLifeGameTests.Guest guest : this.guests) {
				int bodies = 0;
				for (var entity : this.world.iterateEntities()) { if (entity instanceof Crossed && entity.squaredDistanceTo(guest.player()) < 208.0D * 208.0D) { bodies++; } }
				near.append(bodies).append(' ');
			}
			this.took.sort(null);
			say(String.format(Locale.ROOT, "apart %d: Crossed near each %s| tick median %.1f ms, 95 %% %.1f ms, longest %.1f ms", at, near, this.took.get(this.took.size() / 2) / 1.0E6D,
					this.took.get(this.took.size() * 95 / 100) / 1.0E6D, this.took.getLast() / 1.0E6D));
			this.took.clear();
		}
		return at >= Integer.getInteger("crossed.multiplayer.ticks", 6000);
	}
}
