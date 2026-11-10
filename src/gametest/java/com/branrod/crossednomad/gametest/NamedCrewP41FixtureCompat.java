package com.branrod.crossednomad.gametest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;

import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Bridges the archived P41 safety tests to the current, stricter built-step
 * physical fixture without changing that fixture or any of its assertions.
 * Its private helpers are called unchanged, including their actual chunk
 * tickets, collision probes, reflection and setup geometry. The old P41
 * placement counter was omitted in the cloud fixture, so its exact world
 * cell scan is retained below for those archived tests alone.
 */
final class NamedCrewP41FixtureCompat {
    private static final Class<?> FIXTURE = NamedCrewBuiltStepHeightRetentionGameTests.class;
    private static final Method ARENA = method("prepareArena", TestContext.class);
    private static final Method CANOPY = method("prepareOakCanopy", TestContext.class);
    private static final Method FIELD = method("field", CrossedTraversalGoal.class, String.class);
    private static final Method ACTION_POS = method("actionPos", Object.class, String.class);
    private static final Method FOOT_SUPPORT = method("hasFootSupport", TestContext.class, Entity.class);
    private static final Method INSIDE_SOLID = method("insideSolid", TestContext.class, Entity.class);

    private NamedCrewP41FixtureCompat() { }

    static void prepareArena(TestContext c) {
        invoke(ARENA, c);
    }

    static void prepareOakCanopy(TestContext c) {
        invoke(CANOPY, c);
    }

    static Object field(CrossedTraversalGoal goal, String name) {
        return invoke(FIELD, goal, name);
    }

    static BlockPos actionPos(Object action, String methodName) {
        return (BlockPos) invoke(ACTION_POS, action, methodName);
    }

    static boolean hasFootSupport(TestContext c, Entity entity) {
        return (Boolean) invoke(FOOT_SUPPORT, c, entity);
    }

    static boolean insideSolid(TestContext c, Entity entity) {
        return (Boolean) invoke(INSIDE_SOLID, c, entity);
    }

    /** Unchanged P41 32x16x14 physical cobblestone witness, measured in live world cells. */
    static int countPhysicalCobblestoneInArena(TestContext c) {
        int count = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 2; y < 16; y++) {
                    if (c.getWorld().getBlockState(
                            c.getAbsolutePos(new BlockPos(x, y, z))).isOf(Blocks.COBBLESTONE)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    /** Guard contract mismatches as required GameTest failures, not server crashes. */
    static boolean requireUpperBridgeFields(TestContext c) {
        for (String field : new String[] {
                "upperBridgeObjective", "upperBridgeOwnedRequest", "upperBridgeStand",
                "upperBridgeStartedAt", "upperBridgeTargetId"}) {
            try {
                CrossedTraversalGoal.class.getDeclaredField(field);
            } catch (NoSuchFieldException missing) {
                return failRequiredTest(c, "MIXED_UPPER_BRIDGE_REQUIRED_FIELD_MISSING: " + field);
            }
        }
        return true;
    }

    static boolean requireP39GroundApis(TestContext c) {
        try {
            CrossedGroundMoveControl.class.getMethod("getDirectGroundSteeringTicks");
            CrossedTraversalGoal.class.getMethod("isPhase3ADirectPlayerBearingAllowed");
            return true;
        } catch (NoSuchMethodException missing) {
            return failRequiredTest(c, "P39_REQUIRED_PRODUCTION_API_MISSING: " + missing.getMessage());
        }
    }

    static boolean requireP41SprintApis(TestContext c) {
        try {
            CrossedTraversalGoal.class.getMethod("getStraightSprintTicks");
            CrossedGroundMoveControl.class.getMethod("hasCertifiedLevelGroundCorridorTo", Vec3d.class);
            return true;
        } catch (NoSuchMethodException missing) {
            return failRequiredTest(c, "P41_REQUIRED_PRODUCTION_API_MISSING: " + missing.getMessage());
        }
    }

    private static boolean failRequiredTest(TestContext c, String reason) {
        // The original GameTest callback must report this contract RED through
        // Minecraft's test failure channel. An unchecked Error would crash the
        // entire server and prevent other required tests from being evaluated.
        c.runAtEveryTick(() -> c.throwGameTestException(reason));
        return false;
    }

    /**
     * These methods are deliberately strict. P39/P41 production APIs do not
     * yet exist in the older cloud Goal/controller. A missing method must
     * become a required GameTest RED; returning a synthetic measurement would
     * falsely pass the physical behavior being validated.
     */
    static int getStraightSprintTicks(CrossedTraversalGoal goal) {
        return (Integer) requiredProductionApi(goal, "getStraightSprintTicks", new Class<?>[0]);
    }

    static int getDirectGroundSteeringTicks(CrossedGroundMoveControl controller) {
        return (Integer) requiredProductionApi(controller, "getDirectGroundSteeringTicks", new Class<?>[0]);
    }

    static boolean isPhase3ADirectPlayerBearingAllowed(CrossedTraversalGoal goal) {
        return (Boolean) requiredProductionApi(goal, "isPhase3ADirectPlayerBearingAllowed", new Class<?>[0]);
    }

    static boolean hasCertifiedLevelGroundCorridorTo(CrossedGroundMoveControl controller, Vec3d destination) {
        return (Boolean) requiredProductionApi(controller, "hasCertifiedLevelGroundCorridorTo",
                new Class<?>[] {Vec3d.class}, destination);
    }

    private static Object requiredProductionApi(Object owner, String name, Class<?>[] parameters,
            Object... arguments) {
        try {
            Method method = owner.getClass().getMethod(name, parameters);
            return method.invoke(owner, arguments);
        } catch (NoSuchMethodException missing) {
            throw new AssertionError("REQUIRED_P41_PRODUCTION_API_MISSING: "
                    + owner.getClass().getSimpleName() + "." + name, missing);
        } catch (InvocationTargetException wrapped) {
            Throwable failure = wrapped.getCause();
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new AssertionError("Required P41 production API failed: " + name, failure);
        } catch (IllegalAccessException inaccessible) {
            throw new AssertionError("Required P41 production API inaccessible: " + name, inaccessible);
        }
    }

    private static Method method(String name, Class<?>... parameters) {
        try {
            Method method = FIXTURE.getDeclaredMethod(name, parameters);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Missing preserved physical fixture helper: " + name, failure);
        }
    }

    private static Object invoke(Method method, Object... arguments) {
        try {
            return method.invoke(null, arguments);
        } catch (InvocationTargetException wrapped) {
            Throwable failure = wrapped.getCause();
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new AssertionError("Original physical fixture helper failed: " + method.getName(), failure);
        } catch (IllegalAccessException failure) {
            throw new AssertionError("Cannot inspect original fixture: " + method.getName(), failure);
        }
    }
}
