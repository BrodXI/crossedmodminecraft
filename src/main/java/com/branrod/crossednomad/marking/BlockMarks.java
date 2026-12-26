package com.branrod.crossednomad.marking;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

import com.mojang.serialization.Codec;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.util.math.Direction;

/** The marked faces of one block, in the world or carried on an item. Immutable. */
public record BlockMarks(Map<Direction, MarkPiece> faces) {
	public static final BlockMarks NONE = new BlockMarks(Map.of());
	public static final Codec<BlockMarks> CODEC = Codec.unboundedMap(Direction.CODEC, MarkPiece.CODEC)
			.xmap(BlockMarks::new, BlockMarks::faces);
	public static final PacketCodec<ByteBuf, BlockMarks> PACKET_CODEC = PacketCodecs
			.<ByteBuf, Direction, MarkPiece, Map<Direction, MarkPiece>>map(
					size -> new EnumMap<>(Direction.class), Direction.PACKET_CODEC, MarkPiece.PACKET_CODEC, 6)
			.xmap(BlockMarks::new, BlockMarks::faces);

	public BlockMarks {
		EnumMap<Direction, MarkPiece> copy = new EnumMap<>(Direction.class);
		copy.putAll(faces);
		faces = Collections.unmodifiableMap(copy);
	}

	public boolean isEmpty() {
		return this.faces.isEmpty();
	}

	public BlockMarks with(Direction face, MarkPiece piece) {
		EnumMap<Direction, MarkPiece> changed = new EnumMap<>(Direction.class);
		changed.putAll(this.faces);
		changed.put(face, piece);
		return new BlockMarks(changed);
	}

	/** Turns the whole block clockwise, seen from above. */
	public BlockMarks turned(int quarterTurns) {
		if (Math.floorMod(quarterTurns, 4) == 0) {
			return this;
		}
		EnumMap<Direction, MarkPiece> turned = new EnumMap<>(Direction.class);
		this.faces.forEach((face, piece) -> turned.put(MarkPiece.turnClockwise(face, quarterTurns),
				face.getAxis().isHorizontal() ? piece : piece.turned(quarterTurns)));
		return new BlockMarks(turned);
	}

	/** One fixed orientation for items, so equal pieces taken off different walls stack. */
	public BlockMarks forItem() {
		return this.isEmpty() ? this : this.turned(-this.frontTurns());
	}

	/**
	 * The marks as laid down by someone looking towards {@code looking}: the marked side turns to
	 * them, and a floor or ceiling marking reads upright to them.
	 */
	public BlockMarks placedBy(Direction looking) {
		if (this.isEmpty()) {
			return this;
		}
		boolean wall = this.faces.keySet().stream().anyMatch(face -> face.getAxis().isHorizontal());
		return this.turned(MarkPiece.turnsTo(wall ? looking.getOpposite() : looking) - this.frontTurns());
	}

	private int frontTurns() {
		for (int turns = 0; turns < 4; turns++) {
			if (this.faces.containsKey(MarkPiece.turnClockwise(Direction.NORTH, turns))) {
				return turns;
			}
		}
		return this.faces.values().iterator().next().turns();
	}
}
