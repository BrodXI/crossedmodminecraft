package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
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
		PACK(5), HUNT(5), CREW(6), RAID(9), MARKS(7), CAMP(9), STRONGHOLD(9), BOATS(4);

		private final int people;

		Scene(int people) { this.people = people; }

		public String id() { return name().toLowerCase(Locale.ROOT); }
		public int people() { return this.people; }
	}

	/** @param text what to tell whoever asked, also why nothing came of it */
	public record Outcome(boolean started, String text) { }

	public static final int FEWEST = 2, MOST = 16;
	/** Farther off than this it is enough that nobody looks that way, see {@link HiddenGround#unseen}. */
	private static final double NEAR = 84.0D, FAR = 112.0D;
	private static final double CLOSEST = 48.0D;
	private static final double LEVEL = 12.0D;
	private static final double NIGHT_CAMP = 240.0D;
	/** How far to the side of the player they pass who have not noticed anybody. */
	private static final double PASSING = 40.0D;
	private static final int WIDE_WATER = 14, FARTHEST_SHORE = 150;
	private static final long NIGHTFALL = 13000L, DAWN = 23000L;
	private static final String IN_VIEW = "Whoever comes would appear in front of somebody here. Go on a little or turn around, and try again.";

	private SceneMenu() { }

	public static boolean enabled() { return PopulationDirector.get() != null && PopulationDirector.get().state().scenes; }

	public static void enable() {
		PopulationDirector.get().state().scenes = true;
		PopulationDirector.get().state().markDirty();
	}

	public static Outcome start(ServerPlayerEntity player, Scene scene, int people) { return start(PopulationDirector.get(), ConfigManager.get(), player, scene, people); }

	static Outcome start(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, Scene scene, int people) {
		ServerWorld world = player.getServerWorld();
		if (!director.keeps(world)) { return no("Scenes only work in the Overworld."); }
		if (world.getDifficulty() == Difficulty.PEACEFUL) { return no("Nobody comes in Peaceful. Raise the difficulty first."); }
		if (!director.active()) {
			return no(!world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING) ? "Nobody comes while the game rule doMobSpawning is off."
					: "The living population is switched off in config/crossed_nomad.json.");
		}
		if (director.bodyCount() + people > config.population.maxPhysicalTotal) { return no("Too many Crossed are about already. Clear them first."); }
		return switch (scene) {
			case PACK -> passing(director, player, CrossedArchetype.PACK, people, "A Pack");
			case CREW -> passing(director, player, CrossedArchetype.NAMED_CREW, people, "A Named crew");
			case HUNT -> hunt(director, player, people);
			case RAID -> raid(director, config, player, Math.max(people, config.raids.minRaidMembers));
			case MARKS -> marks(director, config, player, Math.max(people, config.raids.minRaidMembers));
			case CAMP -> settlement(director, player, CrossedArchetype.HUNTER, people, "A Hunter's camp");
			case STRONGHOLD -> settlement(director, player, CrossedArchetype.NAMED_CREW, people, "A Named crew's stronghold");
			case BOATS -> boats(director, player, people);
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

	public static int clear() { return PopulationDirector.get().dismissStaged(); }

	// ---------------------------------------------------------------- the scenes

	private static Outcome passing(PopulationDirector director, ServerPlayerEntity player, CrossedArchetype leader, int people, String who) {
		List<BlockPos> spots = spots(player, NEAR, people);
		if (spots == null) { return no(IN_VIEW); }
		PopulationGroup group = bring(director, leader, people, spots);
		BlockPos from = spots.getFirst();
		double dx = player.getX() - from.getX();
		double dz = player.getZ() - from.getZ();
		double away = Math.max(1.0D, Math.hypot(dx, dz));
		int side = player.getRandom().nextBoolean() ? 1 : -1;
		// Past the player and as far again.
		double x = player.getX() - dz / away * PASSING * side;
		double z = player.getZ() + dx / away * PASSING * side;
		// A crew on patrol without a camp would first pitch one where it stands.
		group.assign(leader == CrossedArchetype.NAMED_CREW ? GroupObjective.MIGRATE : GroupObjective.ROAM, 2.0D * x - from.getX(), 2.0D * z - from.getZ(), director.state().clock() + 6000L);
		return yes(who + " of " + people + " comes past from " + where(player, from) + ". They do not know that you are here.");
	}

	private static Outcome hunt(PopulationDirector director, ServerPlayerEntity player, int people) {
		List<BlockPos> spots = spots(player, NEAR, people);
		if (spots == null) { return no(IN_VIEW); }
		sendAfter(director, bring(director, CrossedArchetype.PACK, people, spots), player);
		return yes("A Pack of " + people + " has seen you and comes from " + where(player, spots.getFirst()) + ".");
	}

	private static Outcome boats(PopulationDirector director, ServerPlayerEntity player, int people) {
		boolean[] water = {false};
		List<BlockPos> spots = overWater(player, people, water);
		if (spots == null) { return no(water[0] ? IN_VIEW : "No water at least " + WIDE_WATER + " blocks wide with land behind it near here. Go to a lake or a river."); }
		PopulationGroup group = bring(director, CrossedArchetype.PACK, people, spots);
		for (PopulationMember member : group.members()) { director.body(member.id()).setCarriedBoat(new ItemStack(Items.OAK_BOAT), false); }
		sendAfter(director, group, player);
		return yes("A Pack of " + people + " with boats has seen you from across the water, " + where(player, spots.getFirst()) + ".");
	}

	private static Outcome raid(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, int people) {
		Outcome obstacle = obstacle(director, config, player);
		if (obstacle != null) { return obstacle; }
		List<BlockPos> spots = spots(player, FAR, people);
		if (spots == null) { return no(IN_VIEW); }
		PopulationGroup group = bring(director, CrossedArchetype.HUNTER, people, spots);
		if (director.engine().startRaid(group, base(director, group, player)) == null) {
			director.dismiss(group);
			return no("The raid could not start.");
		}
		return yes("A Hunter's band of " + group.size() + " is on its way to this place from " + where(player, spots.getFirst()) + ".");
	}

	private static Outcome marks(PopulationDirector director, CrossedNomadConfig config, ServerPlayerEntity player, int people) {
		Outcome obstacle = obstacle(director, config, player);
		if (obstacle != null) { return obstacle; }
		ServerWorld world = player.getServerWorld();
		double angle = Math.toRadians(player.getYaw()) - Math.PI / 2.0D;
		PopulationGroup group = band(director, CrossedArchetype.HUNTER, people, player.getX() + Math.cos(angle) * NIGHT_CAMP, player.getZ() + Math.sin(angle) * NIGHT_CAMP);
		// One night is enough to see it, and their camp is where they are.
		director.engine().beginWarning(group, base(director, group, player), 1);
		director.engine().setPhysicalPosition(group, group.targetX(), group.targetZ());
		long time = world.getTimeOfDay();
		long hour = Math.floorMod(time, PopulationEngine.DAY);
		if (hour < NIGHTFALL || hour >= DAWN) { world.setTimeOfDay(time + Math.floorMod(NIGHTFALL - hour, PopulationEngine.DAY)); }
		return yes("Night falls. A Hunter's band of " + people + " camps out of sight, and some of them come to mark this place. They attack at the next dusk.");
	}

	private static Outcome settlement(PopulationDirector director, ServerPlayerEntity player, CrossedArchetype leader, int people, String what) {
		// Not in front of anybody, if there is room elsewhere.
		for (double off : new double[] {60.0D, 95.0D}) {
			for (int turn : new int[] {180, 135, -135, 90, -90, 45, -45, 0}) {
				BlockPos middle = director.settle(player, player.getYaw() + turn, off, people, false, leader);
				if (middle == null) { continue; }
				PopulationCamp camp = director.state().camps.getLast();
				director.state().group(camp.owner()).members().forEach(member -> member.staged = true);
				return yes(what + " with " + people + " people stands " + where(player, middle) + ".");
			}
		}
		return no("That needs a wide stretch of open, level land, and there is none near here. Plains or a desert are best.");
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
			if (body != null) { body.startLastKnownTargetSearch(player.getBlockPos()); }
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

	/** Room for all of them about this far off, behind the player if possible, where nobody can see them come. Null if there is none. */
	private static List<BlockPos> spots(ServerPlayerEntity player, double distance, int people) {
		double behind = Math.toRadians(player.getYaw()) - Math.PI / 2.0D;
		List<BlockPos> steep = null;
		for (double out : new double[] {distance, distance + 12.0D, distance + 24.0D, 68.0D, 56.0D}) {
			for (int i = 0; i < 24; i++) {
				double angle = behind + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * Math.PI / 12.0D;
				List<BlockPos> spots = around(player.getServerWorld(), player.getX() + Math.cos(angle) * out, player.getZ() + Math.sin(angle) * out, people);
				if (spots == null) { continue; }
				// Up or down a mountain the way is long and people fall to their deaths on it, so only if there is nothing else.
				if (Math.abs(spots.getFirst().getY() - player.getY()) <= LEVEL) { return spots; }
				if (steep == null) { steep = spots; }
			}
		}
		return steep;
	}

	private static List<BlockPos> around(ServerWorld world, double x, double z, int people) {
		List<BlockPos> spots = new ArrayList<>();
		int spread = 3 + people / 2;
		for (int attempt = 0; attempt < people * 8 && spots.size() < people; attempt++) {
			BlockPos spot = HiddenGround.at(world, (int) x + world.getRandom().nextBetween(-spread, spread), (int) z + world.getRandom().nextBetween(-spread, spread));
			if (spot != null && !spots.contains(spot) && HiddenGround.unseen(world, spot, CLOSEST) && !HiddenGround.nearHome(world, spot)) { spots.add(spot); }
			// Water, a cliff or somebody's view: not worth going on.
			if (spots.isEmpty() && attempt >= 8) { return null; }
		}
		return spots.size() < people ? null : spots;
	}

	/** Behind the nearest wide enough water. @param found becomes true if there is any, whether or not anybody can come there */
	private static List<BlockPos> overWater(ServerPlayerEntity player, int people, boolean[] found) {
		ServerWorld world = player.getServerWorld();
		record Shore(double angle, int at) { }
		List<Shore> shores = new ArrayList<>();
		for (int i = 0; i < 48; i++) {
			double angle = i * Math.PI / 24.0D;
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
		shores.sort(java.util.Comparator.comparingInt(Shore::at));
		for (Shore shore : shores) {
			// The nearer to the bank the better, but behind something if the player looks across.
			for (int inland = 6; inland <= 48; inland += 7) {
				double out = shore.at() + inland;
				if (out < CLOSEST) { continue; }
				List<BlockPos> spots = around(world, player.getX() + Math.cos(shore.angle()) * out, player.getZ() + Math.sin(shore.angle()) * out, people);
				if (spots != null) { return spots; }
			}
		}
		return null;
	}

	private static String where(ServerPlayerEntity player, BlockPos at) {
		double dx = at.getX() + 0.5D - player.getX();
		double dz = at.getZ() + 0.5D - player.getZ();
		String[] winds = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		return Math.round(Math.hypot(dx, dz)) + " blocks to the " + winds[Math.floorMod(Math.round(Math.atan2(dz, dx) / (Math.PI / 4.0D)), 8)];
	}

	private static Outcome yes(String text) { return new Outcome(true, text); }
	private static Outcome no(String text) { return new Outcome(false, text); }
}
