package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.PillarBlock;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;

/** A rough trunk. Where two of them meet they are tied together. */
public final class RaiderLogBlock extends PillarBlock {
	public static final BooleanProperty LASHED = BooleanProperty.of("lashed");

	public RaiderLogBlock(Settings settings) {
		super(settings);
		this.setDefaultState(this.getDefaultState().with(LASHED, false));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		super.appendProperties(builder);
		builder.add(LASHED);
	}
}
