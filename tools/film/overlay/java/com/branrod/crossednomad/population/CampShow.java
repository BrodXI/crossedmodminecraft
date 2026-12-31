package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.structure.design.Encampment;

import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** A Pack in a finished camp, in front of the camera. */
public final class CampShow {
	private static BlockPos poured;
	private static PopulationCamp camp;

	private CampShow() { }

	public static List<Crossed> start(ServerWorld world, BlockPos middle) {
		SplittableRandom random = new SplittableRandom(5L);
		PopulationState state = new PopulationState();
		CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		config.camps.expansionChancePerDay = 0.0D;
		PopulationDirector director = new PopulationDirector(world, state, () -> config, 1L, true);
		PopulationGroup crew = new PopulationGroup(PopulationSeeder.uuid(random), middle.getX(), middle.getZ(), 0L);
		for (int i = 0; i < 6; i++) { PopulationSeeder.add(crew, CrossedArchetype.PACK, random); }
		crew.leader();
		state.add(crew);
		for (int x = -2; x <= 2; x++) { for (int z = -2; z <= 2; z++) { state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); } }
		crew.nextIntelAt = Long.MAX_VALUE;
		crew.assign(GroupObjective.REST, crew.x, crew.z, 1_000_000L);
		camp = new PopulationCamp(crew.id(), false, middle.getX(), middle.getZ());
		camp.nextPartyAt = Long.MAX_VALUE;
		camp.moodUntil = Long.MAX_VALUE;
		camp.until = 100L * PopulationEngine.DAY;
		camp.plan = CampPlan.whole(Encampment.PACK, 12);
		state.camps.add(camp);
		PopulationDirector.attach(director);
		camp.work = camp.plan.total();
		director.camps.found(camp, crew, new CampSite.Place(middle, Direction.SOUTH), CampPlan.Shape.OPEN);
		var print = camp.blueprint();
		List<CampPlan.Column> free = print.yard().stream().filter(at -> print.expected(new BlockPos(at.x(), 0, at.z())) == null && print.expected(new BlockPos(at.x(), 1, at.z())) == null)
				.filter(at -> Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ()) >= 2.0D)
				.sorted(java.util.Comparator.comparingDouble(at -> Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ()))).toList();
		List<Crossed> bodies = new ArrayList<>();
		int i = 0;
		for (PopulationMember member : List.copyOf(crew.members())) {
			CampPlan.Column at = free.get(2 * i++);
			bodies.add(director.embody(crew, member, middle.add(CampLayout.turn(new BlockPos(at.x(), 0, at.z()), Direction.SOUTH))));
		}
		CampPlan.Column at = free.get(14);
		poured = middle.add(CampLayout.turn(new BlockPos(at.x(), 0, at.z()), Direction.SOUTH));
		return bodies;
	}

	public static void pour(ServerWorld world) {
		world.setBlockState(poured, Blocks.LAVA.getDefaultState());
		System.out.println("SHOW lava at " + poured.toShortString());
	}
}
