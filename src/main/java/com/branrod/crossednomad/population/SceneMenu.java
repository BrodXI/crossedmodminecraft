package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ColumnPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;

/**
 * Starts one situation near a player, for trying things out without waiting for days. It only sets people down and gives them
 * the errand they would otherwise have come to have; everything after that is the living population. Nothing here runs by itself.
 */
public final class SceneMenu {
	public enum Scene {
		PACK(5, 84, CrossedArchetype.PACK),
		HUNT(5, 84, CrossedArchetype.PACK, CrossedArchetype.SCATTERED, CrossedArchetype.HUNTER, CrossedArchetype.NAMED_CREW),
		CREW(6, 84, CrossedArchetype.NAMED_CREW),
		RAID(9, 112, CrossedArchetype.HUNTER, CrossedArchetype.NAMED_CREW),
		MARKS(7, 0, CrossedArchetype.HUNTER, CrossedArchetype.NAMED_CREW),
		CAMP(9, 60, CrossedArchetype.HUNTER),
		STRONGHOLD(9, 60, CrossedArchetype.NAMED_CREW),
		BOATS(4, 0, CrossedArchetype.PACK, CrossedArchetype.SCATTERED, CrossedArchetype.HUNTER, CrossedArchetype.NAMED_CREW);

		private final int people, distance;
		private final List<CrossedArchetype> leaders;

		Scene(int people, int distance, CrossedArchetype... leaders) {
			this.people = people;
			this.distance = distance;
			this.leaders = List.of(leaders);
		}

		public String id() { return name().toLowerCase(Locale.ROOT); }
		public int people() { return this.people; }
		/** How far off they usually start, or 0 if the land or the scene decides that. */
		public int distance() { return this.distance; }
		/** Who may lead them, the usual one first. */
		public List<CrossedArchetype> leaders() { return this.leaders; }
		/** Whether they can be put on a chosen block. Marks are made from a camp beyond the land that is loaded. */
		public boolean takesSpot() { return this != MARKS; }
	}

	/** Where they come from. The winds follow each other clockwise. */
	public enum From {
		ANYWHERE, NORTH, NORTHEAST, EAST, SOUTHEAST, SOUTH, SOUTHWEST, WEST, NORTHWEST;

		public String id() { return name().toLowerCase(Locale.ROOT); }
		/** As {@code atan2(z, x)} gives it. Not for {@link #ANYWHERE}. */
		public double angle() { return (ordinal() - 3) * Math.PI / 4.0D; }
		public static From of(double x, double z) { return values()[1 + Math.floorMod(Math.round(Math.atan2(z, x) / (Math.PI / 4.0D)) + 2, 8)]; }
		private String text() { return name().toLowerCase(Locale.ROOT).replace("north", "north-").replace("south", "south-").replaceAll("-$", ""); }
	}

	/** What somebody has asked for. @param spot the very block they start on, whatever distance and direction say, or null */
	public record Wish(Scene scene, int people, int distance, From from, CrossedArchetype leader, ColumnPos spot) {
		public Wish(Scene scene, int people, int distance, From from, CrossedArchetype leader) { this(scene, people, distance, from, leader, null); }
		public static Wish usual(Scene scene, int people) { return new Wish(scene, people, scene.distance(), From.ANYWHERE, scene.leaders().getFirst()); }
		public Wish at(ColumnPos spot) { return new Wish(this.scene, this.people, this.distance, this.from, this.leader, this.scene.takesSpot() ? spot : null); }
		public String command() {
			if (this.spot != null) { return "crossednomad scene " + this.scene.id() + " " + this.people + " at " + this.spot.x() + " " + this.spot.z() + " " + this.leader.name().toLowerCase(Locale.ROOT); }
			return "crossednomad scene " + this.scene.id() + " " + this.people + (this.scene.distance() == 0 ? "" : " " + this.distance) + " " + this.from.id() + " " + this.leader.name().toLowerCase(Locale.ROOT);
		}
		/** Whether the place was left to the menu, which then may look farther round for one. */
		private boolean anyPlace() { return this.from == From.ANYWHERE && this.distance == this.scene.distance(); }
		/** The direction they come from, as {@code atan2(z, x)} gives it: from behind somebody who looks along {@code yaw} if it was left open. */
		public double angle(float yaw) { return this.from == From.ANYWHERE ? Math.toRadians(yaw) - Math.PI / 2.0D : this.from.angle(); }
	}

	/** @param text what to tell whoever asked, also why nothing came of it */
	public record Outcome(boolean started, String text) { }

	public static final int FEWEST = 2, MOST = 16, NEAREST = 56, FARTHEST = 120;
	private static final double CLOSEST = 48.0D;
	private static final double LEVEL = 12.0D;
	private static final double NIGHT_CAMP = 240.0D;
	/** How far to the side of the player they pass who have not noticed anybody. */
	private static final double PASSING = 40.0D;
	private static final int WIDE_WATER = 14, FARTHEST_SHORE = 150;
	private static final long NIGHTFALL = 13000L, DAWN = 23000L;
	/** How far from the chosen block somebody may still be put, if nobody can stand on it, and how far round it the others. */
	private static final int BESIDE = 3, AROUND = 12;

	private SceneMenu() { }

	public static boolean enabled() { return PopulationDirector.get() != null && PopulationDirector.get().state().scenes; }

	public static void enable(boolean on) {
		PopulationDirector.get().state().scenes = on;
		PopulationDirector.get().state().markDirty();
	}

	public static Outcome start(ServerPlayerEntity player, Wish wish) { return start(PopulationDirector.get(), ConfigManager.get(), player, wish); }

	static Outcome start(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, Wish wish) {
		int people = wish.people();
		ServerWorld world = player.getServerWorld();
		if (!director.keeps(world)) { return no("Scenes only work in the Overworld."); }
		if (world.getDifficulty() == Difficulty.PEACEFUL) { return no("Nobody comes in Peaceful. Raise the difficulty first."); }
		if (!director.active()) {
			return no(!world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING) ? "Nobody comes while the game rule doMobSpawning is off."
					: "The living population is switched off in config/crossed_nomad.json.");
		}
		if (director.bodyCount() + people > config.population.maxPhysicalTotal) { return no("Too many Crossed are about already. Clear them first."); }
		return switch (wish.scene()) {
			case PACK, CREW -> passing(director, player, wish);
			case HUNT -> hunt(director, player, wish);
			case RAID -> raid(director, config, player, wish, Math.max(people, config.raids.minRaidMembers));
			case MARKS -> marks(director, config, player, wish, Math.max(people, config.raids.minRaidMembers));
			case CAMP -> settlement(director, player, wish, "A Hunter's camp");
			case STRONGHOLD -> settlement(director, player, wish, "A Named crew's stronghold");
			case BOATS -> boats(director, player, wish);
		};
	}

	/** Everything a player would have after some days. */
	public static void kit(ServerPlayerEntity player) {
		for (ItemStack stack : new ItemStack[] {new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS),
				new ItemStack(Items.IRON_BOOTS), new ItemStack(Items.SHIELD)}) {
			var slot = player.getPreferredEquipmentSlot(stack);
			if (player.getEquippedStack(slot).isEmpty()) { player.equipStack(slot, stack); } else { player.getInventory().offerOrDrop(stack); }
		}
		for (ItemStack stack : new ItemStack[] {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.IRON_AXE), new ItemStack(Items.IRON_PICKAXE),
				new ItemStack(Items.ARROW, 64), new ItemStack(Items.COOKED_BEEF, 32), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.TORCH, 16),
				new ItemStack(Items.OAK_BOAT), new ItemStack(Items.LAVA_BUCKET)}) {
			player.getInventory().offerOrDrop(stack);
		}
	}

	public static void heal(ServerPlayerEntity player) {
		player.setHealth(player.getMaxHealth());
		player.getHungerManager().setFoodLevel(20);
		player.getHungerManager().setSaturationLevel(20.0F);
		player.extinguish();
		player.setAir(player.getMaxAir());
	}

	public static int clear() { return PopulationDirector.get().dismissStaged(); }

	// ---------------------------------------------------------------- the scenes

	private static Outcome passing(PopulationDirector director, ServerPlayerEntity player, Wish wish) {
		List<BlockPos> spots = spots(director, player, wish, wish.people());
		if (spots == null) { return no(nowhere(wish)); }
		PopulationGroup group = bring(director, wish.leader(), wish.people(), spots);
		BlockPos from = spots.getFirst();
		double dx = player.getX() - from.getX();
		double dz = player.getZ() - from.getZ();
		double away = Math.max(1.0D, Math.hypot(dx, dz));
		int side = player.getRandom().nextBoolean() ? 1 : -1;
		// Past the player and as far again.
		double x = player.getX() - dz / away * PASSING * side;
		double z = player.getZ() + dx / away * PASSING * side;
		// A crew on patrol without a camp would first pitch one where it stands.
		group.assign(wish.leader() == CrossedArchetype.NAMED_CREW ? GroupObjective.MIGRATE : GroupObjective.ROAM, 2.0D * x - from.getX(), 2.0D * z - from.getZ(), director.state().clock() + 6000L);
		return yes(band(wish) + " of " + wish.people() + " comes past from " + where(player, from) + ". They do not know that you are here.");
	}

	private static Outcome hunt(PopulationDirector director, ServerPlayerEntity player, Wish wish) {
		List<BlockPos> spots = spots(director, player, wish, wish.people());
		if (spots == null) { return no(nowhere(wish)); }
		sendAfter(director, bring(director, wish.leader(), wish.people(), spots), player);
		return yes(band(wish) + " of " + wish.people() + " has seen you and comes from " + where(player, spots.getFirst()) + ".");
	}

	private static Outcome boats(PopulationDirector director, ServerPlayerEntity player, Wish wish) {
		boolean[] water = {false};
		List<BlockPos> spots = wish.spot() == null ? overWater(director, player, wish, water) : exactly(player.getServerWorld(), wish.spot(), wish.people());
		if (spots == null && wish.spot() != null) { return no(nowhere(wish)); }
		if (spots == null) { return no(water[0] ? nowhere(wish) : "No water at least " + WIDE_WATER + " blocks wide with land behind it " + (wish.from() == From.ANYWHERE ? "near here" : "to the " + wish.from().text()) + ". Go to a lake or a river."); }
		PopulationGroup group = bring(director, wish.leader(), wish.people(), spots);
		for (PopulationMember member : group.members()) { director.body(member.id()).setCarriedBoat(new ItemStack(Items.OAK_BOAT), false); }
		sendAfter(director, group, player);
		return yes(band(wish) + " of " + wish.people() + " with boats has seen you from " + (wish.spot() == null ? "across the water, " : "") + where(player, spots.getFirst()) + ".");
	}

	private static Outcome raid(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, Wish wish, int people) {
		Outcome obstacle = obstacle(director, config, player);
		if (obstacle != null) { return obstacle; }
		List<BlockPos> spots = spots(director, player, wish, people);
		if (spots == null) { return no(nowhere(wish)); }
		PopulationGroup group = bring(director, wish.leader(), people, spots);
		if (director.engine().startRaid(group, base(director, group, player)) == null) {
			director.dismiss(group);
			return no("The raid could not start.");
		}
		return yes(band(wish) + " of " + group.size() + " is on its way to this place from " + where(player, spots.getFirst()) + ".");
	}

	private static Outcome marks(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, Wish wish, int people) {
		Outcome obstacle = obstacle(director, config, player);
		if (obstacle != null) { return obstacle; }
		ServerWorld world = player.getServerWorld();
		double angle = wish.angle(player.getYaw());
		PopulationGroup group = band(director, wish.leader(), people, player.getX() + Math.cos(angle) * NIGHT_CAMP, player.getZ() + Math.sin(angle) * NIGHT_CAMP);
		// One night is enough to see it, and their camp is where they are.
		director.engine().beginWarning(group, base(director, group, player), 1);
		director.engine().setPhysicalPosition(group, group.targetX(), group.targetZ());
		long time = world.getTimeOfDay();
		long hour = Math.floorMod(time, PopulationEngine.DAY);
		if (hour < NIGHTFALL || hour >= DAWN) { world.setTimeOfDay(time + Math.floorMod(NIGHTFALL - hour, PopulationEngine.DAY)); }
		return yes("Night falls. " + band(wish) + " of " + people + " camps out of sight, and some of them come to mark this place. They attack at the next dusk.");
	}

	private static Outcome settlement(PopulationDirector director, ServerPlayerEntity player, Wish wish, String what) {
		if (wish.spot() != null) {
			BlockPos middle = director.settle(player, wish.spot().x(), wish.spot().z(), 0, wish.people(), false, wish.leader());
			// A few blocks over is better than nothing.
			if (middle == null) { middle = director.settle(player, wish.spot().x(), wish.spot().z(), 8, wish.people(), false, wish.leader()); }
			return middle == null ? no("There is no room for it on that spot. It needs a wide stretch of open, level land that you are not standing on.") : settled(director, player, wish, what, middle);
		}
		boolean chosen = wish.from() != From.ANYWHERE;
		// Not in front of anybody, if there is room elsewhere.
		int[] turns = chosen ? new int[] {0, 15, -15} : new int[] {180, 135, -135, 90, -90, 45, -45, 0};
		float ahead = chosen ? (float) Math.toDegrees(wish.from().angle()) - 90.0F : player.getYaw();
		for (double off : wish.distance() == wish.scene().distance() ? new double[] {60.0D, 95.0D} : new double[] {wish.distance()}) {
			for (int turn : turns) {
				BlockPos middle = director.settle(player, ahead + turn, off, wish.people(), false, wish.leader());
				if (middle == null) { continue; }
				return settled(director, player, wish, what, middle);
			}
		}
		return no("That needs a wide stretch of open, level land, and there is none " + (wish.anyPlace() ? "near here. Plains or a desert are best." : "there. Pick another direction or distance."));
	}

	private static Outcome settled(PopulationDirector director, ServerPlayerEntity player, Wish wish, String what, BlockPos middle) {
		PopulationCamp camp = director.state().camps.getLast();
		director.state().group(camp.owner()).members().forEach(member -> member.staged = true);
		return yes(what + " with " + wish.people() + " people stands " + where(player, middle) + ".");
	}

	// ---------------------------------------------------------------- people

	private static PopulationGroup band(PopulationDirector director, CrossedArchetype leader, int people, double x, double z) {
		SplittableRandom random = new SplittableRandom(director.world().getRandom().nextLong());
		PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(random), x, z, director.state().clock());
		PopulationDirector.fill(group, leader, people, random);
		group.members().forEach(member -> member.staged = true);
		group.crew = leader == CrossedArchetype.NAMED_CREW;
		group.leader();
		director.state().add(group);
		return group;
	}

	private static PopulationGroup bring(PopulationDirector director, CrossedArchetype leader, int people, List<BlockPos> spots) {
		PopulationGroup group = band(director, leader, people, spots.getFirst().getX() + 0.5D, spots.getFirst().getZ() + 0.5D);
		List<PopulationMember> members = List.copyOf(group.members());
		for (int i = 0; i < members.size(); i++) { director.embody(group, members.get(i), spots.get(i)); }
		return group;
	}

	/** What they would know if they had caught sight of them a moment ago. */
	private static void sendAfter(PopulationDirector director, PopulationGroup group, ServerPlayerEntity player) {
		group.assign(GroupObjective.INVESTIGATE, player.getX(), player.getZ(), director.state().clock() + 6000L);
		for (PopulationMember member : group.members()) {
			Crossed body = director.body(member.id());
			if (body != null) {
				body.startLastKnownTargetSearch(player.getBlockPos());
				// Nobody sets out before they have looked for the way, which begins with the next pulse.
				body.setKnowingTheWay(true);
			}
		}
	}

	private static PopulationMemory base(PopulationDirector director, PopulationGroup group, ServerPlayerEntity player) {
		return new PopulationMemory(java.util.UUID.randomUUID(), PopulationMemory.Kind.BASE, group.leaderId(), player.getUuid(),
				player.getBlockX(), player.getBlockY(), player.getBlockZ(), director.state().clock(), 0, 1.0F, 0);
	}

	/** What would keep a raid on this place from beginning. */
	private static Outcome obstacle(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player) {
		if (!config.raids.raidsEnabled) { return no("Raids are switched off in config/crossed_nomad.json."); }
		if (director.state().raids().size() >= config.raids.maxActiveRaids) { return no("As many raids as this world allows are under way. Clear them or wait."); }
		for (PopulationRaid raid : director.state().raids()) {
			if (MathHelper.hypot(raid.x() - player.getX(), raid.z() - player.getZ()) < 256.0D) { return no("Another raid is on its way here already."); }
		}
		return null;
	}

	// ---------------------------------------------------------------- places

	/** Room for all of them, first behind the player if nothing else was asked for. Whoever looks there sees them appear. Null if there is none. */
	private static List<BlockPos> spots(PopulationDirector director, ServerPlayerEntity player, Wish wish, int people) {
		if (wish.spot() != null) { return exactly(player.getServerWorld(), wish.spot(), people); }
		double middle = wish.angle(player.getYaw());
		boolean round = wish.from() == From.ANYWHERE;
		double distance = wish.distance();
		List<BlockPos> steep = null;
		LoadedSurface land = new LoadedSurface(player.getServerWorld(), director.camps, List.of());
		for (double out : distance == wish.scene().distance() ? new double[] {distance, distance + 12.0D, distance + 24.0D, 68.0D, 56.0D} : new double[] {distance, distance + 6.0D, distance - 6.0D}) {
			for (int i = 0; i < (round ? 24 : 9); i++) {
				double angle = middle + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * Math.PI / (round ? 12.0D : 32.0D);
				List<BlockPos> spots = around(player.getServerWorld(), land, player.getX() + Math.cos(angle) * out, player.getZ() + Math.sin(angle) * out, people);
				if (spots == null) { continue; }
				// Up or down a mountain the way is long and people fall to their deaths on it, so only if there is nothing else.
				if (Math.abs(spots.getFirst().getY() - player.getY()) <= LEVEL) { return spots; }
				if (steep == null) { steep = spots; }
			}
		}
		return steep;
	}

	private static List<BlockPos> around(ServerWorld world, LoadedSurface land, double x, double z, int people) {
		List<BlockPos> spots = new ArrayList<>();
		int spread = 3 + people / 2;
		for (int attempt = 0; attempt < people * 8 && spots.size() < people; attempt++) {
			BlockPos spot = HiddenGround.at(world, (int) x + world.getRandom().nextBetween(-spread, spread), (int) z + world.getRandom().nextBetween(-spread, spread));
			if (spot != null && !spots.contains(spot) && !world.isPlayerInRange(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, CLOSEST) && !HiddenGround.nearHome(world, spot)
					&& !OverlandRoute.shutIn(land, spot.getX(), spot.getZ())) { spots.add(spot); }
			// Water, a cliff or a pit: not worth going on.
			if (spots.isEmpty() && attempt >= 8) { return null; }
		}
		return spots.size() < people ? null : spots;
	}

	/** The chosen block first, then those nearest to it, on any surface: whoever picks a block means it, be it a roof or a pit. Null if nobody can stand there. */
	private static List<BlockPos> exactly(ServerWorld world, ColumnPos spot, int people) {
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos at : BlockPos.iterateOutwards(new BlockPos(spot.x(), 0, spot.z()), AROUND, 0, AROUND)) {
			int dx = at.getX() - spot.x();
			int dz = at.getZ() - spot.z();
			// Every second block, so that they do not stand in each other.
			if (spots.size() == people || spots.isEmpty() && Math.abs(dx) + Math.abs(dz) > BESIDE) { break; }
			if (!spots.isEmpty() && Math.floorMod(at.getX() + at.getZ() - spots.getFirst().getX() - spots.getFirst().getZ(), 2) != 0) { continue; }
			if (!runs(world, at.getX(), at.getZ())) { continue; }
			BlockPos feet = new BlockPos(at.getX(), world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ());
			// Not at the foot of the cliff they were to stand on.
			if (CrossedNavigationHelper.isValidGroundPos(world, feet) && (spots.isEmpty() || Math.abs(feet.getY() - spots.getFirst().getY()) <= 3)) { spots.add(feet); }
		}
		if (spots.isEmpty()) { return null; }
		// On a pillar or a small island they share what there is.
		for (int i = 0, room = spots.size(); spots.size() < people; i++) { spots.add(spots.get(i % room)); }
		return spots;
	}

	private static boolean runs(ServerWorld world, int x, int z) {
		return world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4)) && world.shouldTickEntity(new BlockPos(x, 0, z));
	}

	/** Behind the nearest wide enough water. @param found becomes true if there is any, whether or not anybody can come there */
	private static List<BlockPos> overWater(PopulationDirector director, ServerPlayerEntity player, Wish wish, boolean[] found) {
		ServerWorld world = player.getServerWorld();
		record Shore(double angle, int at) { }
		List<Shore> shores = new ArrayList<>();
		for (int i = 0; i < 48; i++) {
			double angle = i * Math.PI / 24.0D;
			if (wish.from() != From.ANYWHERE && From.of(Math.cos(angle), Math.sin(angle)) != wish.from()) { continue; }
			int wet = 0;
			for (int out = 0; out <= FARTHEST_SHORE; out++) {
				int x = MathHelper.floor(player.getX() + Math.cos(angle) * out);
				int z = MathHelper.floor(player.getZ() + Math.sin(angle) * out);
				if (!world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4))) { break; }
				BlockPos top = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
				if (world.getFluidState(top).isIn(FluidTags.WATER)) {
					wet++;
				} else if (wet >= WIDE_WATER) {
					shores.add(new Shore(angle, out));
					break;
				} else {
					wet = 0;
				}
			}
		}
		found[0] = !shores.isEmpty();
		LoadedSurface land = new LoadedSurface(world, director.camps, List.of());
		shores.sort(java.util.Comparator.comparingInt(Shore::at));
		for (Shore shore : shores) {
			// The nearer to the bank the better.
			for (int inland = 6; inland <= 48; inland += 7) {
				double out = shore.at() + inland;
				if (out < CLOSEST) { continue; }
				List<BlockPos> spots = around(world, land, player.getX() + Math.cos(shore.angle()) * out, player.getZ() + Math.sin(shore.angle()) * out, wish.people());
				if (spots != null) { return spots; }
			}
		}
		return null;
	}

	private static String where(ServerPlayerEntity player, BlockPos at) {
		double dx = at.getX() + 0.5D - player.getX();
		double dz = at.getZ() + 0.5D - player.getZ();
		return Math.round(Math.hypot(dx, dz)) + " blocks to the " + From.of(dx, dz).text();
	}

	private static String band(Wish wish) {
		return switch (wish.leader()) {
			case SCATTERED -> "A Scattered band";
			case PACK -> "A Pack";
			case HUNTER -> "A Hunter's band";
			case NAMED_CREW -> "A Named crew";
		};
	}

	private static String nowhere(Wish wish) {
		if (wish.spot() != null) { return "Nobody can stand on that spot, or it is too far off for the world to run there. Pick dry land or a spot nearer to you."; }
		return wish.anyPlace() ? "There is no open land near here for them to start from. Go on a little and try again."
				: "There is no open land there for them to start from. Pick another direction or distance.";
	}

	private static Outcome yes(String text) { return new Outcome(true, text); }
	private static Outcome no(String text) { return new Outcome(false, text); }
}
