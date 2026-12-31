package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** A band on the road in front of the camera: a director of its own with one group in it. */
public final class RoadShow {
	private static PopulationDirector director;
	private static PopulationGroup band;
	private static final List<Crossed> BODIES = new ArrayList<>();

	private RoadShow() { }

	public static void start(ServerWorld world, CrossedArchetype tier, int people, BlockPos at, boolean hungry) {
		if (director != null) { PopulationDirector.detach(director); }
		SplittableRandom random = new SplittableRandom(at.asLong() * 31L + people);
		PopulationState state = new PopulationState();
		CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		config.camps.campsEnabled = false;
		director = new PopulationDirector(world, state, () -> config, 3L, true);
		band = new PopulationGroup(PopulationSeeder.uuid(random), at.getX(), at.getZ(), 0L);
		for (int i = 0; i < people; i++) { PopulationSeeder.add(band, tier == CrossedArchetype.HUNTER && i > 2 ? CrossedArchetype.PACK : tier, random); }
		band.leader();
		band.nextIntelAt = Long.MAX_VALUE;
		band.food = hungry ? 0.0D : 3.0D * people;
		state.add(band);
		for (int x = -2; x <= 2; x++) { for (int z = -2; z <= 2; z++) { state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); } }
		band.assign(GroupObjective.REST, at.getX(), at.getZ(), 1_000_000L);
		PopulationDirector.attach(director);
		BODIES.clear();
		int i = 0;
		for (PopulationMember member : List.copyOf(band.members())) {
			BODIES.add(director.embody(band, member, at.add(i % 3 * 3 - 3, 0, i / 3 * 4 - 3)));
			i++;
		}
	}

	public static void go(double x, double z) { band.assign(GroupObjective.ROAM, x, z, 1_000_000L); }

	/** Older versions know nothing of boats and take no notice. */
	public static void giveBoats(int boats) {
		for (int i = 0; i < BODIES.size(); i++) {
			var nbt = BODIES.get(i).writeNbt(new net.minecraft.nbt.NbtCompound());
			var stack = i < boats ? new net.minecraft.item.ItemStack(net.minecraft.item.Items.OAK_BOAT) : net.minecraft.item.ItemStack.EMPTY;
			nbt.put("CarriedBoat", stack.encodeAllowEmpty(BODIES.get(i).getRegistryManager()));
			BODIES.get(i).readNbt(nbt);
		}
	}

	public static void hunt(net.minecraft.entity.LivingEntity prey) { BODIES.forEach(body -> body.setTarget(prey)); }

	public static List<Crossed> bodies() { return BODIES; }

	public static Vec3d middle() {
		Vec3d sum = Vec3d.ZERO;
		int alive = 0;
		for (Crossed body : BODIES) { if (body.isAlive()) { sum = sum.add(body.getPos()); alive++; } }
		return alive == 0 ? Vec3d.ofBottomCenter(BlockPos.ofFloored(band.x, -56, band.z)) : sum.multiply(1.0D / alive);
	}
}
