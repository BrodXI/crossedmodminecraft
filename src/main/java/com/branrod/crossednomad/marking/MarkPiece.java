package com.branrod.crossednomad.marking;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;

/**
 * One 16 px tile of a marking on one block face.
 *
 * @param tile  names the texture {@code textures/block/marking/<tile>.png}
 * @param turns on floors and ceilings, which way the top of the picture points: quarter turns
 *              clockwise from north. Wall pieces always stand upright and use 0.
 */
public record MarkPiece(Identifier tile, int turns) {
	public static final Codec<MarkPiece> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Identifier.CODEC.fieldOf("tile").forGetter(MarkPiece::tile),
			Codec.INT.optionalFieldOf("turns", 0).forGetter(MarkPiece::turns)).apply(instance, MarkPiece::new));
	public static final PacketCodec<ByteBuf, MarkPiece> PACKET_CODEC = PacketCodec.tuple(
			Identifier.PACKET_CODEC, MarkPiece::tile, PacketCodecs.VAR_INT, MarkPiece::turns, MarkPiece::new);

	public MarkPiece {
		turns = Math.floorMod(turns, 4);
	}

	MarkPiece turned(int quarterTurns) {
		return new MarkPiece(this.tile, this.turns + quarterTurns);
	}

	/** The world direction the top of a floor or ceiling piece points to. */
	public Direction up() {
		return turnClockwise(Direction.NORTH, this.turns);
	}

	static Direction turnClockwise(Direction direction, int quarterTurns) {
		Direction turned = direction;
		for (int i = Math.floorMod(quarterTurns, 4); i > 0 && direction.getAxis().isHorizontal(); i--) {
			turned = turned.rotateYClockwise();
		}
		return turned;
	}

	/** Clockwise quarter turns from north to a horizontal direction. */
	static int turnsTo(Direction horizontal) {
		return Math.floorMod(horizontal.getHorizontal() - Direction.NORTH.getHorizontal(), 4);
	}
}
