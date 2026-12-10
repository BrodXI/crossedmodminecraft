package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;

final class CrossedPlannerSweepCursorTest {
    @Test
    void indexedCursorMatchesNativeInclusiveOrderAndMutationTiming() {
        for (BlockPos[] bounds : List.of(
                new BlockPos[] {new BlockPos(-8, -3, 11), new BlockPos(-6, 0, 12)},
                new BlockPos[] {new BlockPos(7, 4, -5), new BlockPos(5, 3, -7)},
                new BlockPos[] {BlockPos.ORIGIN, BlockPos.ORIGIN},
                new BlockPos[] {new BlockPos(29999998, 319, -30000000), new BlockPos(29999999, 319, -29999999)})) {
            int x = Math.min(bounds[0].getX(), bounds[1].getX());
            int y = Math.min(bounds[0].getY(), bounds[1].getY());
            int z = Math.min(bounds[0].getZ(), bounds[1].getZ());
            int w = Math.max(bounds[0].getX(), bounds[1].getX()) - x + 1;
            int h = Math.max(bounds[0].getY(), bounds[1].getY()) - y + 1;
            int d = Math.max(bounds[0].getZ(), bounds[1].getZ()) - z + 1;
            var nativeIterator = BlockPos.iterate(bounds[0], bounds[1]).iterator();
            var cursor = new BlockPos.Mutable();
            var independent = new BlockPos.Mutable();
            BlockPos nativeIdentity = null;
            for (int i = 0; i != w * h * d; i++) {
                assertTrue(nativeIterator.hasNext());
                if (nativeIdentity != null) {
                    // Guava hasNext has already advanced the same cursor.
                    assertEquals(new BlockPos(x + i % w, y + (i / w) % h, z + (i / w) / h), nativeIdentity);
                }
                assertTrue(nativeIterator.hasNext()); // repeated hasNext must not advance
                BlockPos nativePos = nativeIterator.next();
                if (nativeIdentity == null) nativeIdentity = nativePos;
                assertSame(nativeIdentity, nativePos);
                CrossedTerrainPlanner.setSweepCursor(cursor, i, w, h, x, y, z);
                assertEquals(nativePos, cursor);
                BlockPos snapshot = cursor.toImmutable();
                CrossedTerrainPlanner.setSweepCursor(independent, 0, w, h, x, y, z);
                assertNotSame(cursor, independent);
                assertEquals(snapshot, cursor);
                if (i + 1 < w * h * d) {
                    // A provider may mutate the shared-in-this-call cursor.
                    // The next index, not its previous contents, controls advancement.
                    ((BlockPos.Mutable) nativePos).set(17, 23, 31);
                    cursor.set(17, 23, 31);
                }
            }
            BlockPos last = cursor.toImmutable();
            assertFalse(nativeIterator.hasNext());
            assertEquals(last, nativeIdentity);
            assertEquals(last, cursor);
            var stopped = new BlockPos.Mutable();
            var prefix = BlockPos.iterate(bounds[0], bounds[1]).iterator();
            int count = Math.min(3, w * h * d);
            BlockPos retained = null;
            for (int i = 0; i < count; i++) {
                retained = prefix.next();
                CrossedTerrainPlanner.setSweepCursor(stopped, i, w, h, x, y, z);
                assertEquals(retained, stopped);
            }
            // No hasNext or set following early return.
            assertEquals(retained, stopped);
            assertNotSame(stopped, cursor);
        }
    }
}
