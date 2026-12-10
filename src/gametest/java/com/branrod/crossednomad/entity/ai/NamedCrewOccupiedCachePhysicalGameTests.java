package com.branrod.crossednomad.entity.ai;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.ParkourTerrainRevision;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Actual world/entity regressions for the single-search WorldTerrainView occupancy
 * cache. Reflection stays test-only; production exposes no new accessors.
 */
public final class NamedCrewOccupiedCachePhysicalGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final CrossedTerrainPlanner.Capabilities CAPABILITIES =
            new CrossedTerrainPlanner.Capabilities(false, false, false, false,
                    BreakTier.NONE, false, 0, 0, 3, 12, 5, 128, 20, 2.25D, 1);
    private static final Constructor<?> WORLD_VIEW_CONSTRUCTOR;
    private static final Method OCCUPIED;

    static {
        try {
            Class<?> view = Class.forName(
                    "com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner$WorldTerrainView");
            WORLD_VIEW_CONSTRUCTOR = view.getDeclaredConstructor(
                    Crossed.class, CrossedTerrainPlanner.Capabilities.class);
            WORLD_VIEW_CONSTRUCTOR.setAccessible(true);
            OCCUPIED = view.getDeclaredMethod("occupied", BlockPos.class);
            OCCUPIED.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @GameTest(templateName = ARENA, batchId = "p43_occupied_cache_real_entity",
            tickLimit = 40, required = true)
    public void cachesRealEmptyAndOccupiedBodiesOnlyWithinTheCurrentSearch(TestContext c) {
        flat(c);
        NamedCrewCrossedEntity actor = actor(c, new BlockPos(3, 2, 6));
        BlockPos cell = c.getAbsolutePos(new BlockPos(7, 2, 6));
        Object emptyView = view(actor);
        c.assertTrue(!occupied(emptyView, cell) && !occupied(emptyView, cell),
                "unoccupied physical feet cell must remain false on a cached hit");

        FallingBlockEntity blocker = realFallingSand(c, new BlockPos(7, 2, 6));
        c.assertTrue(blocker.isAlive() && CrossedTerrainGeometry.isHardTransientTerrainObstacle(blocker)
                        && blocker.getBoundingBox().intersects(new net.minecraft.util.math.Box(cell)),
                "positive control must be a real alive falling sand entity inside the queried feet box: "
                        + "alive=" + blocker.isAlive() + " hard="
                        + CrossedTerrainGeometry.isHardTransientTerrainObstacle(blocker)
                        + " body=" + blocker.getBoundingBox() + " cell=" + cell);
        c.assertTrue(!occupied(emptyView, cell),
                "a false cache entry must survive as false within the same synchronous search");
        Object blockedView = view(actor);
        c.assertTrue(occupied(blockedView, cell) && occupied(blockedView, cell),
                "fresh search must detect the actual collidable body, then reuse cached true");

        blocker.discard();
        c.assertTrue(occupied(blockedView, cell),
                "old per-search positive occupancy remains a snapshot, not a global live cache");
        Object clearView = view(actor);
        c.assertTrue(!occupied(clearView, cell) && !occupied(clearView, cell),
                "new search after physical removal must not reuse a stale occupied=true result");
        actor.discard();
        c.complete();
    }

    @GameTest(templateName = ARENA, batchId = "p43_occupied_cache_new_safe_route",
            tickLimit = 60, required = true)
    public void newRealOpeningChangesWorldRevisionAndFreshCompleteRouteCannotReuseOldFalse(TestContext c) {
        flat(c);
        // A bounded stone corridor with a sealed cross-wall. No alternative
        // outside, over, or through the wall is a genuine safe vanilla route.
        for (int x = 1; x <= 14; x++) {
            for (int y = 2; y <= 5; y++) {
                c.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 9), Blocks.BEDROCK);
            }
            for (int z = 3; z <= 9; z++) {
                c.setBlockState(new BlockPos(x, 5, z), Blocks.BEDROCK);
            }
        }
        for (int z = 3; z <= 9; z++) {
            for (int y = 2; y <= 5; y++) {
                c.setBlockState(new BlockPos(1, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(14, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(7, y, z), Blocks.BEDROCK);
            }
        }
        NamedCrewCrossedEntity actor = actor(c, new BlockPos(3, 2, 6));
        PlayerEntity target = c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(11, 2, 6))), 0, 0);
        target.setInvulnerable(true);
        target.setOnGround(true);
        actor.setTarget(target);
        BlockPos opening = c.getAbsolutePos(new BlockPos(7, 2, 6));
        BlockPos min = opening.add(-2, -2, -2), max = opening.add(2, 4, 2);

        c.runAtTick(3L, () -> {
            Path before = CrossedNaturalPathProbe.findFreshPathTo(actor, target, 0);
            c.assertTrue(before == null || !before.reachesTarget(),
                    "physically sealed four-high stone corridor cannot have a complete vanilla path");
            Object earlierView = view(actor);
            c.assertTrue(!occupied(earlierView, opening),
                    "solid wall has no actual collidable entity body; cache a genuine false");
            long beforeRevision = ParkourTerrainRevision.revision(c.getWorld(), min, max);
            for (int y = 2; y <= 4; y++) {
                c.setBlockState(new BlockPos(7, y, 6), Blocks.AIR);
            }
            long afterRevision = ParkourTerrainRevision.revision(c.getWorld(), min, max);
            c.assertTrue(afterRevision != beforeRevision,
                    "actual newly opened three-high block aperture must advance terrain revision");

            FallingBlockEntity transientBody = realFallingSand(c, new BlockPos(7, 2, 6));
            c.assertTrue(transientBody.isAlive()
                            && CrossedTerrainGeometry.isHardTransientTerrainObstacle(transientBody)
                            && transientBody.getBoundingBox().intersects(new net.minecraft.util.math.Box(opening))
                            && !occupied(earlierView, opening),
                    "old false view is local; newly arrived real falling block must not rewrite it: "
                            + "body=" + transientBody.getBoundingBox() + " door=" + opening);
            c.assertTrue(occupied(view(actor), opening),
                    "fresh planner view must detect real new entity occupancy after block change");
            transientBody.discard();
            c.assertTrue(!occupied(view(actor), opening),
                    "next fresh view must observe actually clear newly opened corridor");

            Path complete = CrossedNaturalPathProbe.findFreshPathTo(actor, target, 0);
            c.assertTrue(complete != null && complete.getEnd() != null
                            && complete.reachesTarget()
                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                    actor, complete, actor.getMaximumPlannedDrop()),
                    "real opened stone passage must yield a freshly complete, entirely safe vanilla route");
            actor.discard();
            target.discard();
            c.complete();
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_occupied_primitive_key_equivalence",
            tickLimit = 40, required = true)
    public void primitiveOccupancyKeysPreserveMixedWorldSnapshotAcrossMapGrowth(TestContext c) {
        flat(c);
        NamedCrewCrossedEntity actor = actor(c, new BlockPos(3, 2, 6));
        java.util.List<BlockPos> cells = new java.util.ArrayList<>();
        java.util.List<FallingBlockEntity> blockers = new java.util.ArrayList<>();
        for (int x = 5; x <= 14; x++) {
            for (int z = 3; z <= 9; z++) {
                BlockPos local = new BlockPos(x, 2, z);
                cells.add(c.getAbsolutePos(local));
                if ((x + z) % 3 == 0) {
                    blockers.add(realFallingSand(c, local));
                }
            }
        }
        Object mixedView = view(actor);
        java.util.Map<Long, Boolean> boxedReference = new java.util.HashMap<>();
        try {
            Method uncached = mixedView.getClass().getDeclaredMethod("computeOccupied", BlockPos.class);
            uncached.setAccessible(true);
            var field = mixedView.getClass().getDeclaredField("occupancyCache");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            var cache = (it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Boolean>) field.get(mixedView);
            int positives = 0;
            for (BlockPos cell : cells) {
                boolean expected = (boolean) uncached.invoke(mixedView, cell);
                if (expected) positives++;
                boxedReference.put(cell.asLong(), expected);
                c.assertTrue(occupied(mixedView, cell) == expected,
                        "primitive-key cold miss differs from real uncached occupancy " + cell);
                c.assertTrue(cache.get((Object) Long.valueOf(cell.asLong())) == Boolean.valueOf(expected),
                        "primitive insert differs from original boxed lookup " + cell);
            }
            c.assertTrue(positives > 0 && positives < cells.size() && cache.size() == cells.size(),
                    "mixed real occupancy and distinct key growth must be witnessed");
            blockers.forEach(FallingBlockEntity::discard);
            Object fresh = view(actor);
            for (int i = cells.size() - 1; i >= 0; i--) {
                BlockPos cell = cells.get(i);
                BlockPos equalPosition = new BlockPos(cell.getX(), cell.getY(), cell.getZ());
                c.assertTrue(occupied(mixedView, equalPosition) == boxedReference.get(cell.asLong()),
                        "same search changed cached occupancy after blocker removal " + cell);
                c.assertTrue(!occupied(fresh, equalPosition),
                        "fresh search inherited stale occupied key " + cell);
            }
            com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                    "OCCUPANCY_PRIMITIVE_EQUIVALENCE cells={} positive={} negative={} cachedSize={}",
                    cells.size(), positives, cells.size() - positives, cache.size());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot compare actual occupancy cache against original boxed lookup", e);
        }
        actor.discard();
        c.complete();
    }

    private static void flat(TestContext c) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 3; z <= 9; z++) {
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 5; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
    }

    private static NamedCrewCrossedEntity actor(TestContext c, BlockPos position) {
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, position);
        actor.setAiDisabled(true);
        actor.setOnGround(true);
        actor.setPersistent();
        return actor;
    }

    private static FallingBlockEntity realFallingSand(TestContext c, BlockPos local) {
        BlockPos absolute = c.getAbsolutePos(local);
        c.setBlockState(local, Blocks.SAND);
        FallingBlockEntity falling = FallingBlockEntity.spawnFromBlock(
                c.getWorld(), absolute, Blocks.SAND.getDefaultState());
        c.assertTrue(c.getWorld().getBlockState(absolute).isAir(),
                "vanilla falling-block spawn must actually remove its source block");
        return falling;
    }

    private static Object view(Crossed actor) {
        try {
            return WORLD_VIEW_CONSTRUCTOR.newInstance(actor, CAPABILITIES);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot construct real per-search WorldTerrainView", e);
        }
    }

    private static boolean occupied(Object view, BlockPos feet) {
        try {
            return (boolean) OCCUPIED.invoke(view, feet);
        } catch (InvocationTargetException e) {
            throw new AssertionError("Real world occupancy query failed", e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot call actual WorldTerrainView.occupied", e);
        }
    }
}
