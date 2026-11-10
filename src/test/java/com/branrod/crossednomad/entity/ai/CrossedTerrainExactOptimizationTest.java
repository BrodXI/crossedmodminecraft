package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import org.junit.jupiter.api.Test;

final class CrossedTerrainExactOptimizationTest {
	@Test
	void descentEnvelopeMatchesOriginalTwoPassTraceAndOverlayPrecedence() {
		Random random = new Random(0xCE110);
		for (int trial = 0; trial < 3000; trial++) {
			BlockPos stand = new BlockPos(random.nextInt(60000001)-30000000, random.nextInt(384)-64,
					random.nextInt(60000001)-30000000);
			int currentY = stand.getY() + random.nextInt(12);
			Set<Long> placed = new HashSet<>(), broken = new HashSet<>(), opened = new HashSet<>();
			for (int y = stand.getY()+2; y <= currentY+1; y++) {
				long key = new BlockPos(stand.getX(), y, stand.getZ()).asLong();
				if (random.nextInt(6)==0) placed.add(key);
				if (random.nextInt(5)==0) broken.add(key);
				if (random.nextInt(5)==0) opened.add(key);
			}
			int mode = trial % 7;
			List<String> legacyTrace = new ArrayList<>(), actualTrace = new ArrayList<>();
			var legacy = traceView(legacyTrace, stand, mode);
			var actual = traceView(actualTrace, stand, mode);
			assertEquals(legacyDescent(legacy, placed, broken, opened, stand, currentY),
					CrossedTerrainPlanner.clearDescentEnvelope(actual, placed, broken, opened, stand, currentY));
			assertEquals(legacyTrace, actualTrace);
		}
	}

	private static CrossedTerrainPlanner.TerrainView traceView(List<String> trace, BlockPos stand, int mode) {
		return new CrossedTerrainPlanner.TerrainView() {
			@Override public CrossedTerrainPlanner.Cell cell(BlockPos pos) {
				trace.add("cell:"+pos.toShortString());
				int dy = pos.getY()-stand.getY();
				if (dy == 4 && mode == 1) return new CrossedTerrainPlanner.Cell(false,true,false,false,false,false,com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.NONE);
				if (dy == 3 && mode == 2) return new CrossedTerrainPlanner.Cell(true,true,false,false,false,true,com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.NONE);
				return dy == 5 && mode == 3 ? CrossedTerrainPlanner.Cell.virtualSolid() : CrossedTerrainPlanner.Cell.virtualAir();
			}
			@Override public boolean occupied(BlockPos pos) { trace.add("occupied:"+pos.toShortString()); return mode==4 && pos.getY()==stand.getY()+3; }
		};
	}

	private static boolean legacyDescent(CrossedTerrainPlanner.TerrainView terrain, Set<Long> placed,
			Set<Long> broken, Set<Long> opened, BlockPos stand, int currentY) {
		for (int y=stand.getY()+2;y<=currentY+1;y++) {
			BlockPos pos = new BlockPos(stand.getX(),y,stand.getZ());
			long key=pos.asLong();
			var cell=placed.contains(key)?CrossedTerrainPlanner.Cell.virtualSolid():broken.contains(key)?CrossedTerrainPlanner.Cell.virtualAir():opened.contains(key)?CrossedTerrainPlanner.Cell.virtualOpened():terrain.cell(pos);
			if (!cell.loaded() || !cell.passable() || cell.hazardous()) return false;
		}
		for (int y=stand.getY()+2;y<=currentY+1;y++) {
			if (terrain.occupied(new BlockPos(stand.getX(),Math.max(stand.getY(),y-1),stand.getZ()))) return false;
		}
		return true;
	}
	private static Method method(String name, Class<?>... args) throws Exception {
		Method result = CrossedTerrainPlanner.class.getDeclaredMethod(name, args);
		result.setAccessible(true);
		return result;
	}

	@Test
	void immutablePackedOverlaysPreserveExactSetIdentityAndBranchIsolation() throws Exception {
		Method add = method("copyAndAdd", Set.class, long.class);
		Method contains = method("containsPacked", Set.class, long.class);
		Random random = new Random(0xA3C0FFEE);
		for (int trial = 0; trial < 64; trial++) {
			Set<Long> actual = Set.of();
			Set<Long> expected = new HashSet<>();
			for (int i = 0; i < 32; i++) {
				long value = i == 0 ? Long.MIN_VALUE : i == 1 ? Long.MAX_VALUE
						: i == 2 ? 0L : i == 3 ? 0x100000001L : random.nextLong();
				Set<Long> old = actual;
				Set<Long> oldExpected = Set.copyOf(expected);
				@SuppressWarnings("unchecked")
				Set<Long> next = (Set<Long>) add.invoke(null, actual, value);
				expected.add(value);
				assertEquals(expected, next);
				assertEquals(next, expected);
				assertEquals(expected.hashCode(), next.hashCode());
				assertEquals(oldExpected, old);
				assertSame(next, add.invoke(null, next, value));
				assertTrue((boolean) contains.invoke(null, next, value));
				long absent = random.nextLong();
				assertEquals(expected.contains(absent), contains.invoke(null, next, absent));
				assertThrows(UnsupportedOperationException.class, () -> next.add(42L));
				actual = next;
			}
		}
	}

	@Test
	void freezingMutableOverlayDoesNotAliasSubsequentChanges() throws Exception {
		Method freeze = method("immutableOverlay", Set.class);
		Set<Long> mutable = new HashSet<>(Set.of(1L, -7L, 0x100000001L));
		@SuppressWarnings("unchecked")
		Set<Long> frozen = (Set<Long>) freeze.invoke(null, mutable);
		mutable.add(123L);
		mutable.remove(-7L);
		assertEquals(Set.of(1L, -7L, 0x100000001L), frozen);
		Set<Long> differentlyOrdered = new java.util.LinkedHashSet<>();
		differentlyOrdered.add(0x100000001L);
		differentlyOrdered.add(-7L);
		differentlyOrdered.add(1L);
		assertEquals(frozen, freeze.invoke(null, differentlyOrdered));
		// 0 and 0x100000001 have the same Long hash but are distinct overlay states.
		Set<Long> colliding = Set.of(1L, -7L, 0L);
		Object collision = freeze.invoke(null, colliding);
		assertEquals(frozen.hashCode(), collision.hashCode());
		assertNotEquals(frozen, collision);
		assertSame(frozen, freeze.invoke(null, frozen));
		assertThrows(UnsupportedOperationException.class, () -> frozen.remove(1L));
		assertThrows(UnsupportedOperationException.class, () -> frozen.iterator().remove());
	}

	@Test
	void collisionShortcutMatchesTranslatedBoxOracleIncludingBoundaryAndMultipartShapes() {
		VoxelShape[] shapes = {
				VoxelShapes.empty(), VoxelShapes.fullCube(),
				VoxelShapes.cuboid(0, 0, 0, 1, 0.5, 1),
				VoxelShapes.cuboid(0, 0, 0, 1, 0.0625, 1),
				VoxelShapes.cuboid(0, 0, 0, 0.125, 1, 1),
				VoxelShapes.union(VoxelShapes.cuboid(0, 0, 0, 1, 0.5, 1),
						VoxelShapes.cuboid(0, 0.5, 0, 0.5, 1, 1))
		};
		Random random = new Random(0xA3B0);
		for (BlockPos pos : new BlockPos[] {BlockPos.ORIGIN, new BlockPos(-19, -64, 37),
				new BlockPos(12134885, 84, -4517498)}) {
			for (VoxelShape shape : shapes) {
				for (int i = 0; i < 250; i++) {
					double x = random.nextDouble() * 3 - 1;
					double y = random.nextDouble() * 3 - 1;
					double z = random.nextDouble() * 3 - 1;
					Box box = new Box(pos.getX() + x, pos.getY() + y, pos.getZ() + z,
							pos.getX() + x + random.nextDouble(), pos.getY() + y + random.nextDouble(),
							pos.getZ() + z + random.nextDouble());
					assertEquals(legacyIntersects(box, shape, pos),
							CrossedTerrainPlanner.intersectsTerrainShape(box, shape, pos));
				}
				Box touches = new Box(pos.getX() - 1, pos.getY(), pos.getZ(),
						pos.getX(), pos.getY() + 1, pos.getZ() + 1);
				assertEquals(legacyIntersects(touches, shape, pos),
						CrossedTerrainPlanner.intersectsTerrainShape(touches, shape, pos));
			}
		}
	}

	private static boolean legacyIntersects(Box sweep, VoxelShape shape, BlockPos pos) {
		for (Box local : shape.getBoundingBoxes()) {
			if (sweep.intersects(local.offset(pos))) { return true; }
		}
		return false;
	}
}
