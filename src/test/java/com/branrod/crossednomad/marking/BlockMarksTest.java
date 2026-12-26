package com.branrod.crossednomad.marking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import org.junit.jupiter.api.Test;

class BlockMarksTest {
	private static final MarkPiece HAND = MarkDesign.HANDPRINT_PRESS.piece("fresh", 0, 0, 0);

	@Test
	void aWallPieceAlwaysTurnsToWhoeverPlacesIt() {
		for (Direction wall : Direction.Type.HORIZONTAL) {
			for (Direction looking : Direction.Type.HORIZONTAL) {
				assertEquals(Map.of(looking.getOpposite(), HAND),
						BlockMarks.NONE.with(wall, HAND).forItem().placedBy(looking).faces());
			}
		}
	}

	@Test
	void aFloorPieceStaysOnTopAndPointsAwayFromThePlacer() {
		for (Direction looking : Direction.Type.HORIZONTAL) {
			BlockMarks placed = BlockMarks.NONE.with(Direction.UP, MarkDesign.BOOT_PRINTS.piece("fresh", 0, 1, 3))
					.forItem().placedBy(looking);
			assertEquals(looking, placed.faces().get(Direction.UP).up());
		}
	}

	@Test
	void severalFacesTurnTogether() {
		BlockMarks corner = BlockMarks.NONE.with(Direction.NORTH, HAND)
				.with(Direction.EAST, MarkDesign.CROSS_SINGLE_QUICK.piece("fresh", 0, 0, 0));
		BlockMarks placed = corner.forItem().placedBy(Direction.NORTH);
		assertEquals(HAND, placed.faces().get(Direction.SOUTH));
		assertNotNull(placed.faces().get(Direction.WEST));
		assertEquals(corner, corner.turned(4));
	}

	@Test
	void chunkMarksSurviveSavingAndSyncing() {
		ChunkMarks marks = ChunkMarks.NONE.with(new BlockPos(-17, -60, 40), BlockMarks.NONE.with(Direction.EAST, HAND)
				.with(Direction.UP, MarkDesign.BOOT_PRINTS.piece("dried", 0, 0, 2)));
		assertEquals(marks, ChunkMarks.CODEC.parse(NbtOps.INSTANCE,
				ChunkMarks.CODEC.encodeStart(NbtOps.INSTANCE, marks).getOrThrow()).getOrThrow());
		ByteBuf buffer = Unpooled.buffer();
		ChunkMarks.PACKET_CODEC.encode(buffer, marks);
		assertEquals(marks, ChunkMarks.PACKET_CODEC.decode(buffer));
	}

	@Test
	void everyPieceHasItsTexture() {
		for (MarkDesign design : MarkDesign.values()) {
			for (String finish : design.finishes()) {
				for (int column = 0; column < design.width(); column++) {
					for (int row = 0; row < design.height(); row++) {
						String file = "/assets/crossed_nomad/textures/block/marking/"
								+ design.piece(finish, column, row, 0).tile().getPath() + ".png";
						assertNotNull(BlockMarksTest.class.getResource(file), file);
					}
				}
			}
		}
		assertThrows(IllegalArgumentException.class, () -> MarkDesign.HANDPRINT_PRESS.piece("fresh", 1, 0, 0));
	}
}
