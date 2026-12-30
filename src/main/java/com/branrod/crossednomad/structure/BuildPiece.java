package com.branrod.crossednomad.structure;

import java.util.List;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Something somebody puts up in one go: mostly a single block, or all the halves of a bed or a door at once. */
public interface BuildPiece {
	/** One of its blocks, on the plan. */
	record Cell(BlockPos at, BlockState state) {
	}

	BlockPos at();

	/** What it is made of: {@code log}, {@code plank}, {@code cloth}, {@code stone} or {@code iron}. */
	String material();

	List<Cell> cells(Direction facing);

	/** Every cell it takes up, on the plan. */
	List<BlockPos> covers();

	/** Whether it hangs on something else and so has to come after it. */
	default boolean attached() { return false; }
}
