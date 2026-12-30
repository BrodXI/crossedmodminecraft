package com.branrod.crossednomad.structure;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.camp.CampPlan;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * A piece of a drawn structure.
 *
 * @param attached it hangs on something else, so it goes up last
 * @param solid    nobody walks through it
 */
public record StructurePiece(CampPlan.Part part, List<BlockPos> covers, List<BlockSpec> specs, boolean attached, boolean solid) implements BuildPiece {
	@Override
	public BlockPos at() { return this.covers.get(0); }

	@Override
	public String material() {
		String id = this.specs.get(0).id();
		return id.contains("banner") || id.contains("cot") || id.contains("boots") ? "cloth" : id.contains("log") && !id.contains("bench") || id.contains("palisade") ? "log"
				: id.contains("pot") ? "iron" : id.contains("campfire") || id.contains("cobble") ? "stone" : "plank";
	}

	@Override
	public List<Cell> cells(Direction facing) {
		List<Cell> cells = new ArrayList<>();
		for (int i = 0; i < this.covers.size(); i++) { cells.add(new Cell(this.covers.get(i), this.specs.get(i).state(facing))); }
		return cells;
	}
}
