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

    @GameTest(templateName = ARENA, batchId = "p43_planner_sweep_native_equivalence",
            tickLimit = 40, required = true)
    public void indexedSweepsMatchNativeRealShapeAndOverlayOrder(TestContext c) {
        flat(c);
        NamedCrewCrossedEntity actor = actor(c, new BlockPos(3, 2, 6));
        BlockPos feet = c.getAbsolutePos(new BlockPos(7, 2, 6));
        BlockPos first = c.getAbsolutePos(new BlockPos(7, 2, 6));
        BlockPos solid = c.getAbsolutePos(new BlockPos(8, 3, 7));
        BlockPos fluid = c.getAbsolutePos(new BlockPos(9, 3, 7));
        c.setBlockState(new BlockPos(8, 3, 7), Blocks.STONE);
        c.setBlockState(new BlockPos(9, 3, 7), Blocks.WATER);
        c.setBlockState(new BlockPos(7, 2, 6), Blocks.OAK_TRAPDOOR.getDefaultState()
                .with(net.minecraft.state.property.Properties.OPEN, false));
        net.minecraft.util.math.Box wide = new net.minecraft.util.math.Box(
                first.getX() + 0.25, first.getY() + 0.001, first.getZ() + 0.25,
                fluid.getX() + 0.75, fluid.getY() + 0.75, fluid.getZ() + 0.75);
        double half = Math.max(0.1D, actor.getWidth() * 0.5D - 0.001D);
        double height = Math.max(1.0D, actor.getHeight() - 0.002D);
        net.minecraft.util.math.Box body = new net.minecraft.util.math.Box(
                feet.getX() + 0.5D - half, feet.getY() + 0.001D, feet.getZ() + 0.5D - half,
                feet.getX() + 0.5D + half, feet.getY() + height, feet.getZ() + 0.5D + half);
        int cases = 0;
        try {
            Object actual = view(actor);
            Method sweep = actual.getClass().getDeclaredMethod("virtualLandSweepClear",
                    net.minecraft.util.math.Box.class, java.util.Set.class, java.util.Set.class, java.util.Set.class);
            Method clear = actual.getClass().getDeclaredMethod("computeBodyClear",
                    BlockPos.class, java.util.Set.class, java.util.Set.class, java.util.Set.class);
            sweep.setAccessible(true);
            clear.setAccessible(true);
            // Each case has explicit genuine world and overlay effects, including
            // precedence of broken over placed and virtual open vs closed shape.
            cases += compareSweep(c, actual, sweep, wide, null, false,
                    java.util.Set.of(), java.util.Set.of(), java.util.Set.of(), false);
            cases += compareSweep(c, actual, sweep, wide, null, false,
                    java.util.Set.of(first.asLong()), java.util.Set.of(first.asLong(), solid.asLong()),
                    java.util.Set.of(), false); // fluid still rejects after earlier broken cells
            cases += compareSweep(c, actual, sweep, wide, null, false,
                    java.util.Set.of(first.asLong()), java.util.Set.of(first.asLong(), solid.asLong(), fluid.asLong()),
                    java.util.Set.of(), true);
            cases += compareSweep(c, actual, sweep, wide, null, false,
                    java.util.Set.of(first.east().asLong()), java.util.Set.of(first.asLong(), solid.asLong(), fluid.asLong()),
                    java.util.Set.of(), false); // virtual full cube blocks
            long floor = feet.down().asLong();
            cases += compareSweep(c, actual, clear, body, feet, true,
                    java.util.Set.of(floor), java.util.Set.of(), java.util.Set.of(), false);
            cases += compareSweep(c, actual, clear, body, feet, true,
                    java.util.Set.of(floor), java.util.Set.of(), java.util.Set.of(first.asLong()), true);
            cases += compareSweep(c, actual, clear, body, feet, true,
                    java.util.Set.of(floor, first.asLong()), java.util.Set.of(first.asLong()), java.util.Set.of(), true);
            cases += compareSweep(c, actual, clear, body, feet, true,
                    java.util.Set.of(floor, first.up().asLong()), java.util.Set.of(first.asLong()), java.util.Set.of(), false);
            c.assertTrue(c.getWorld().getBlockState(first).isOf(Blocks.OAK_TRAPDOOR)
                            && !c.getWorld().getBlockState(first).get(net.minecraft.state.property.Properties.OPEN)
                            && c.getWorld().getBlockState(solid).isOf(Blocks.STONE)
                            && c.getWorld().getBlockState(fluid).isOf(Blocks.WATER),
                    "virtual overlays must not change real blocks");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot compare real WorldTerrainView sweeps", e);
        }
        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                "PLANNER_SWEEP_NATIVE_EQUIVALENCE cases={} realOverlayOrder=true earlyExit=true", cases);
        actor.discard();
        c.complete();
    }

    private static int compareSweep(TestContext c, Object view, Method method,
            net.minecraft.util.math.Box box, BlockPos feet, boolean body,
            java.util.Set<Long> placed, java.util.Set<Long> broken, java.util.Set<Long> opened,
            boolean expected) throws ReflectiveOperationException {
        var nativeTrace = new java.util.ArrayList<String>();
        var actualTrace = new java.util.ArrayList<String>();
        var np = new TraceOverlay("P", placed, nativeTrace);
        var nb = new TraceOverlay("B", broken, nativeTrace);
        var no = new TraceOverlay("O", opened, nativeTrace);
        var ap = new TraceOverlay("P", placed, actualTrace);
        var ab = new TraceOverlay("B", broken, actualTrace);
        var ao = new TraceOverlay("O", opened, actualTrace);
        if (body) {
            // The fixture deliberately uses virtual support, so native floor
            // resolution short-circuits on the placed floor in both paths.
            c.assertTrue(np.contains(feet.down().asLong()), "virtual floor witness missing");
        }
        boolean reference = nativeSweep(c, box, body, np, nb, no);
        boolean actual = (boolean) method.invoke(view, body ? feet : box, ap, ab, ao);
        c.assertTrue(reference == expected && actual == reference && actualTrace.equals(nativeTrace),
                "native sweep mismatch body=" + body + " expected=" + expected + " native=" + reference
                        + " actual=" + actual + " nativeTrace=" + nativeTrace + " actualTrace=" + actualTrace);
        return 1;
    }

    private static boolean nativeSweep(TestContext c, net.minecraft.util.math.Box box, boolean body,
            java.util.Set<Long> placed, java.util.Set<Long> broken, java.util.Set<Long> opened) {
        BlockPos min = BlockPos.ofFloored(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.ofFloored(box.maxX - 0.0001D, box.maxY - 0.0001D, box.maxZ - 0.0001D);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            if (!body && !c.getWorld().isChunkLoaded(new net.minecraft.util.math.ChunkPos(pos).toLong())) {
                return false;
            }
            long key = pos.asLong();
            if (broken.contains(key)) continue;
            net.minecraft.util.shape.VoxelShape shape;
            if (placed.contains(key)) {
                shape = net.minecraft.util.shape.VoxelShapes.fullCube();
            } else {
                var state = c.getWorld().getBlockState(pos);
                if (!body && (!state.getFluidState().isEmpty() || CrossedTerrainGeometry.isHazardous(state))) {
                    return false;
                }
                if (opened.contains(key) && state.contains(net.minecraft.state.property.Properties.OPEN)) {
                    state = state.with(net.minecraft.state.property.Properties.OPEN, true);
                }
                shape = state.getCollisionShape(c.getWorld(), pos);
            }
            if (CrossedTerrainPlanner.intersectsTerrainShape(box, shape, pos)) return false;
        }
        return true;
    }

    private static final class TraceOverlay extends java.util.AbstractSet<Long> {
        private final String kind;
        private final java.util.Set<Long> values;
        private final java.util.List<String> trace;
        TraceOverlay(String kind, java.util.Set<Long> values, java.util.List<String> trace) {
            this.kind = kind;
            // A nonempty out-of-bounds sentinel preserves the ordinary Set
            // contains callback even for an otherwise empty overlay.
            var copy = new java.util.HashSet<>(values);
            copy.add(Long.MIN_VALUE);
            this.values = java.util.Set.copyOf(copy);
            this.trace = trace;
        }
        @Override public int size() { return values.size(); }
        @Override public java.util.Iterator<Long> iterator() { return values.iterator(); }
        @Override public boolean contains(Object key) {
            trace.add(kind + ":" + key);
            return values.contains(key);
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
