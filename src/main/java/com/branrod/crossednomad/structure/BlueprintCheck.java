package com.branrod.crossednomad.structure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPosture;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Whether a drawing would work as a place: nothing floats, everything can be walked to, and every ladder leads somewhere. */
public final class BlueprintCheck {
	private BlueprintCheck() {
	}

	/** What is wrong with it, in words, or nothing. */
	public static List<String> problems(DrawnBlueprint print) {
		List<String> problems = new ArrayList<>();
		for (Column at : print.footprint()) { if (Math.hypot(at.x(), at.z()) > print.reach()) { problems.add("ground too far out at " + at); } }
		for (BlockPos at : print.cells().keySet()) {
			if (at.getY() < 0) { problems.add("underground at " + at.toShortString()); }
			if (at.getY() == 0 && !print.footprint().contains(new Column(at.getX(), at.getZ()))) { problems.add("on unlevelled ground at " + at.toShortString()); }
		}
		floating(print, problems);
		Set<Column> reached = walk(print);
		if (reached.isEmpty()) { problems.add("no way in"); }
		for (Column at : print.yard()) {
			if (open(print, at) && !reached.contains(at)) { problems.add("shut in at " + at); }
		}
		Set<BlockPos> floors = floors(print, reached);
		for (ActivitySpot spot : print.spots()) { spot(print, spot, reached, floors, problems); }
		for (Vec3d at : print.patrol()) { if (!reached.contains(column(at.x, at.z))) { problems.add("the round leads through something at " + at); } }
		return problems;
	}

	private static Column column(double x, double z) { return new Column(MathHelper.floor(x), MathHelper.floor(z)); }

	private static boolean solid(DrawnBlueprint print, int x, int y, int z) {
		StructurePiece there = print.cells().get(new BlockPos(x, y, z));
		return there != null && there.solid();
	}

	/** Room for somebody on the ground. */
	private static boolean open(DrawnBlueprint print, Column at) { return !solid(print, at.x(), 0, at.z()) && !solid(print, at.x(), 1, at.z()); }

	private static void floating(DrawnBlueprint print, List<String> problems) {
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		Set<BlockPos> held = new HashSet<>();
		for (BlockPos at : print.cells().keySet()) { if (at.getY() == 0 && held.add(at)) { open.add(at); } }
		while (!open.isEmpty()) {
			BlockPos at = open.poll();
			for (Direction side : Direction.values()) {
				BlockPos next = at.offset(side);
				if (print.cells().containsKey(next) && held.add(next)) { open.add(next); }
			}
		}
		for (BlockPos at : print.cells().keySet()) { if (!held.contains(at)) { problems.add("floating at " + at.toShortString()); } }
	}

	/** Everywhere one gets to from the front, straight ahead and around corners. */
	private static Set<Column> walk(DrawnBlueprint print) {
		Set<Column> reached = new HashSet<>();
		ArrayDeque<Column> open = new ArrayDeque<>();
		for (Vec3d front : print.fronts()) {
			Column at = column(front.x, front.z);
			if (reached.add(at)) { open.add(at); }
		}
		while (!open.isEmpty()) {
			Column at = open.poll();
			for (Direction side : Direction.Type.HORIZONTAL) {
				Column next = new Column(at.x() + side.getOffsetX(), at.z() + side.getOffsetZ());
				if (Math.hypot(next.x(), next.z()) <= print.reach() + 3.0D && open(print, next) && !door(print, next) && reached.add(next)) { open.add(next); }
			}
		}
		return reached;
	}

	/** Every floor above the ground one gets to on foot, a block higher or lower at a time. */
	private static Set<BlockPos> floors(DrawnBlueprint print, Set<Column> ground) {
		Set<BlockPos> floors = new HashSet<>();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		for (Column at : ground) { open.add(new BlockPos(at.x(), 0, at.z())); }
		while (!open.isEmpty()) {
			BlockPos at = open.poll();
			for (Direction side : Direction.Type.HORIZONTAL) {
				for (int up = -1; up <= 1; up++) {
					BlockPos next = at.offset(side).up(up);
					if (next.getY() < 1 || !solid(print, next.getX(), next.getY() - 1, next.getZ()) || solid(print, next.getX(), next.getY(), next.getZ()) || solid(print, next.getX(), next.getY() + 1, next.getZ())) { continue; }
					BlockPos low = up > 0 ? at : next;
					if (up != 0 && solid(print, low.getX(), low.getY() + 2, low.getZ())) { continue; }
					if (floors.add(next)) { open.add(next); }
				}
			}
		}
		return floors;
	}

	/** A door may be shut, and then this is no way in. */
	private static boolean door(DrawnBlueprint print, Column at) {
		StructurePiece there = print.cells().get(new BlockPos(at.x(), 0, at.z()));
		return there != null && there.specs().get(0).id().endsWith("_door");
	}

	private static void spot(DrawnBlueprint print, ActivitySpot spot, Set<Column> reached, Set<BlockPos> floors, List<String> problems) {
		String name = spot.uses() + " at " + spot.x() + ", " + spot.y() + ", " + spot.z();
		if (spot.anchor() != null && !print.cells().containsKey(spot.anchor())) { problems.add(name + " is about nothing"); }
		int x = MathHelper.floor(spot.x());
		int y = MathHelper.floor(spot.y());
		int z = MathHelper.floor(spot.z());
		boolean raised = spot.y() > y + 0.1D;
		for (int up = raised ? 1 : 0; up <= (raised ? 2 : 1); up++) { if (solid(print, x, y + up, z)) { problems.add(name + " has no room"); } }
		if ((raised || y > 0) && !solid(print, x, raised ? y : y - 1, z)) { problems.add(name + " has nothing under it"); }
		if (spot.climb() != null) {
			climb(print, spot, name, reached, problems);
			return;
		}
		double reach = spot.posture() == CampPosture.LIE ? 2.6D : 1.5D;
		for (Column at : reached) { if (Math.hypot(at.x() + 0.5D - spot.x(), at.z() + 0.5D - spot.z()) < reach) { return; } }
		if (y > 0) { for (BlockPos at : floors) { if (at.getY() == y && Math.hypot(at.getX() + 0.5D - spot.x(), at.getZ() + 0.5D - spot.z()) < reach) { return; } } }
		problems.add("nobody gets to " + name);
	}

	/** From the ground to the platform: something to hold on to all the way, something behind it, and nothing in the way of whoever climbs. */
	private static void climb(DrawnBlueprint print, ActivitySpot spot, String name, Set<Column> reached, List<String> problems) {
		ActivitySpot.Climb climb = spot.climb();
		if (!reached.contains(new Column(climb.foot().getX(), climb.foot().getZ()))) { problems.add("nobody gets to the ladder of " + name); }
		if (climb.foot().getManhattanDistance(climb.rungs()) != 1) { problems.add("the ladder of " + name + " is out of reach"); }
		for (int up = 0; up < climb.height(); up++) {
			StructurePiece rung = print.cells().get(climb.rungs().up(up));
			if (rung == null || !rung.specs().get(0).id().equals("minecraft:ladder")) { problems.add("a rung is missing for " + name + " at " + up); }
		}
		for (int up = climb.height(); up < climb.height() + 2; up++) { if (print.cells().containsKey(climb.rungs().up(up))) { problems.add("no headroom above the ladder of " + name); } }
		BlockPos off = climb.off();
		if (off.getY() != climb.rungs().getY() + climb.height() || off.getManhattanDistance(climb.rungs().up(climb.height())) != 1) { problems.add("the ladder of " + name + " ends nowhere"); }
		if (!solid(print, off.getX(), off.getY() - 1, off.getZ()) || solid(print, off.getX(), off.getY(), off.getZ()) || solid(print, off.getX(), off.getY() + 1, off.getZ())) { problems.add("no landing for " + name); }
		// Whoever hangs on the ladder is as wide as the block it is on, and half of that sticks out on the open side.
		for (int up = 0; up < climb.height(); up++) { if (print.cells().containsKey(climb.foot().up(up))) { problems.add("something hangs into the ladder of " + name + " at " + up); } }
	}
}
