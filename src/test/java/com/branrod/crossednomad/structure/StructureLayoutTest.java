package com.branrod.crossednomad.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Every structure that can be drawn holds together, can be walked through and has room for what its people do there. */
final class StructureLayoutTest {
	private static final List<String> DESIGNS = List.of("raider_camp", "hillside_hideout", "scout_post", "named_stronghold", "named_holdfast", "encampment_scattered", "encampment_pack");
	private static final int SEEDS = 250;

	@Test
	void everythingStandsOnSomethingAndCanBeReached() {
		List<String> faults = new ArrayList<>();
		for (String design : DESIGNS) {
			for (int seed = 0; seed < SEEDS; seed++) {
				List<String> problems = BlueprintCheck.problems((DrawnBlueprint) Structures.draw(design, seed * 7919 - 300));
				if (!problems.isEmpty()) { faults.add(design + " " + (seed * 7919 - 300) + ": " + problems); }
			}
		}
		assertTrue(faults.isEmpty(), faults.size() + " of them, such as " + faults.stream().limit(6).toList());
	}

	@Test
	void theSameSeedIsTheSamePlace() {
		for (String design : DESIGNS) {
			Set<Set<BlockPos>> kinds = new HashSet<>();
			for (int seed = 0; seed < 60; seed++) {
				DrawnBlueprint once = Structures.drawAnew(Structures.get(design), seed);
				DrawnBlueprint again = Structures.drawAnew(Structures.get(design), seed);
				assertEquals(once.cells().keySet(), again.cells().keySet());
				assertEquals(once.spots(), again.spots());
				assertEquals(once.steps().size(), again.steps().size());
				kinds.add(once.cells().keySet());
			}
			assertTrue(kinds.size() > 20, design + " comes in only " + kinds.size() + " kinds");
		}
	}

	/** Straight stretches and corners, not a ring. */
	@Test
	void noWallIsACircle() {
		for (int seed = 0; seed < SEEDS; seed++) {
			DrawnBlueprint print = Structures.draw("raider_camp", seed);
			double nearest = 100.0D;
			double farthest = 0.0D;
			Set<Column> footprint = print.footprint();
			for (Column at : footprint) {
				if (footprint.contains(new Column(at.x() + 1, at.z())) && footprint.contains(new Column(at.x() - 1, at.z())) && footprint.contains(new Column(at.x(), at.z() + 1)) && footprint.contains(new Column(at.x(), at.z() - 1))) { continue; }
				double out = Math.hypot(at.x() + 0.5D, at.z() + 0.5D);
				nearest = Math.min(nearest, out);
				farthest = Math.max(farthest, out);
				assertTrue(out <= print.reach() + 1.0D, "seed " + seed + " reaches out to " + out);
			}
			assertTrue(farthest - nearest > 2.5D, "seed " + seed + " is as good as round: " + nearest + " to " + farthest);
		}
	}

	@Test
	void theWorkAddsUpAndNothingIsDoneTwice() {
		for (String design : DESIGNS) {
			for (int seed = 0; seed < 80; seed++) {
				Blueprint print = Structures.draw(design, seed);
				Map<Part, Double> shares = new HashMap<>();
				Set<BlockPos> cells = new HashSet<>();
				Set<Column> columns = new HashSet<>();
				for (int id = 0; id < print.steps().size(); id++) {
					CampPlan.Step step = print.steps().get(id);
					assertEquals(id, step.id());
					assertTrue(step.cells() > 0 && step.cells() <= 16);
					shares.merge(step.part(), step.share(), Double::sum);
					for (BuildPiece piece : step.pieces()) { for (BlockPos cell : piece.covers()) { assertTrue(cells.add(cell), "twice: " + cell); } }
					if (step.part() == Part.GROUND) { for (Column column : step.columns()) { assertTrue(columns.add(column)); } }
				}
				shares.forEach((part, share) -> assertEquals(part.share(), share, 1.0E-9D, design + " " + part));
			}
		}
	}

	@Test
	void turningAPlanAndTurningItBackIsNothing() {
		for (Direction facing : Direction.Type.HORIZONTAL) {
			for (int x = -9; x < 9; x += 3) {
				for (int z = -9; z < 9; z += 2) {
					BlockPos cell = new BlockPos(x, 2, z);
					assertEquals(cell, CampLayout.unturn(CampLayout.turn(cell, facing), facing));
					Vec3d there = CampLayout.turn(x + 0.25D, 0.0D, z + 0.75D, facing);
					Vec3d back = CampLayout.unturn(there.x, there.z, facing);
					assertEquals(x + 0.25D, back.x, 1.0E-9D);
					assertEquals(z + 0.75D, back.z, 1.0E-9D);
					BlockPos turned = CampLayout.turn(cell, facing);
					assertEquals(turned, BlockPos.ofFloored(CampLayout.turn(x + 0.5D, 2.0D, z + 0.5D, facing)), "cells and points agree, facing " + facing);
				}
			}
		}
	}

	@Test
	void aCampHasRoomForWhatItsPeopleDo() {
		for (int seed = 0; seed < SEEDS; seed++) {
			Blueprint print = Structures.draw("raider_camp", seed);
			EnumSet<CampActivity> uses = EnumSet.noneOf(CampActivity.class);
			for (ActivitySpot spot : print.spots()) { uses.addAll(spot.uses()); }
			for (CampActivity wanted : List.of(CampActivity.SLEEP, CampActivity.SIT, CampActivity.WARM, CampActivity.LOOKOUT, CampActivity.MARK, CampActivity.WATCH, CampActivity.STASH, CampActivity.TEND_FIRE)) {
				assertTrue(uses.contains(wanted), "seed " + seed + " has no place for " + wanted);
			}
			assertTrue(print.patrol().size() >= 3);
			assertFalse(print.fronts().isEmpty());
		}
	}

	@Test
	void aPlanSurvivesBeingWrittenDownAndOldOnesStayWhatTheyWere() {
		CampPlan plan = CampPlan.home(77, 10);
		CampPlan same = CampPlan.fromNbt(plan.writeNbt());
		assertEquals(plan.design(), same.design());
		assertEquals(plan.steps(), same.steps());
		CampPlan old = new CampPlan(77, CampPlan.Shape.OPEN, EnumSet.of(Part.SHELTER, Part.FENCE));
		assertFalse(old.writeNbt().contains("Design"));
		assertEquals("", CampPlan.fromNbt(old.writeNbt()).design());
		assertEquals(old.steps(), CampPlan.fromNbt(old.writeNbt()).steps());
	}

	/** Not a test: prints what a few of them look like. */
	public static void main(String[] arguments) {
		for (int i = 1; i < arguments.length; i++) {
			DrawnBlueprint print = Structures.draw(arguments[0], Integer.parseInt(arguments[i]));
			System.out.println(arguments[0] + " " + arguments[i] + ": " + print.cells().size() + " blocks, " + print.steps().size() + " steps");
			for (int z = -13; z <= 13; z++) {
				StringBuilder line = new StringBuilder();
				for (int x = -13; x <= 13; x++) {
					int top = -1;
					for (int y = 0; y < 12; y++) { if (print.cells().containsKey(new BlockPos(x, y, z))) { top = y; } }
					final int column = x;
					final int row = z;
					boolean spot = print.spots().stream().anyMatch(at -> Math.floor(at.x()) == column && Math.floor(at.z()) == row);
					line.append(spot ? '*' : top >= 0 ? Character.forDigit(top + 1, 36) : print.inside(x + 0.5D, z + 0.5D) ? '.' : ' ');
				}
				System.out.println(line);
			}
		}
	}
}
