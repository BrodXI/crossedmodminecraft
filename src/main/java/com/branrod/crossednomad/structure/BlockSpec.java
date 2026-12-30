package com.branrod.crossednomad.structure;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;

/**
 * Which block goes somewhere, written down rather than looked up, so that a plan can be drawn and checked without a game
 * running. Turning is left to the block itself, like everywhere else in the game.
 *
 * @param turned   quarter turns clockwise the piece was given on the plan
 * @param mirrored whether the plan is the other way round, west for east
 */
public record BlockSpec(String id, Map<String, String> properties, int turned, boolean mirrored) {
	private static final Map<BlockSpec, BlockState> RESOLVED = new ConcurrentHashMap<>();

	public BlockSpec { properties = Map.copyOf(properties); }

	/** For example {@code of("raider_log", "axis", "x")}. Without a namespace it is a block of this mod. */
	public static BlockSpec of(String id, String... properties) {
		Map<String, String> values = new TreeMap<>();
		for (int i = 0; i + 1 < properties.length; i += 2) { values.put(properties[i], properties[i + 1]); }
		return new BlockSpec(id.indexOf(':') < 0 ? "crossed_nomad:" + id : id, values, 0, false);
	}

	public BlockSpec turn(int quarters, boolean mirror) { return new BlockSpec(this.id, this.properties, this.turned + quarters & 3, mirror); }

	/** What stands there in a structure whose entrance looks this way. */
	public BlockState state(Direction facing) { return RESOLVED.computeIfAbsent(this, BlockSpec::resolve).rotate(rotation(facing)); }

	public Block block() { return Registries.BLOCK.get(Identifier.of(this.id)); }

	public static BlockRotation rotation(Direction facing) { return BlockRotation.values()[facing.getHorizontal()]; }

	private BlockState resolve() {
		Block block = block();
		BlockState state = block.getDefaultState();
		if (state.isAir()) { throw new IllegalStateException("no such block: " + this.id); }
		for (Map.Entry<String, String> value : this.properties.entrySet()) {
			Property<?> property = block.getStateManager().getProperty(value.getKey());
			if (property == null) { throw new IllegalStateException(this.id + " has no " + value.getKey()); }
			state = with(state, property, value.getValue());
		}
		state = state.rotate(BlockRotation.values()[this.turned]);
		return this.mirrored ? state.mirror(BlockMirror.FRONT_BACK) : state;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		Optional<T> parsed = property.parse(value);
		return state.with(property, parsed.orElseThrow(() -> new IllegalStateException(property.getName() + " cannot be " + value)));
	}
}
