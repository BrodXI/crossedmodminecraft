package com.branrod.crossednomad.entity.ai;

import java.util.List;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class CrossedSameLevelTerminalWatchTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final BlockPos END = new BlockPos(33, 77, -16);
    private static final Vec3d ACTOR = new Vec3d(32.84, 77, -16.36);

    private static Vec3d runner(long tick) {
        return new Vec3d(110.2 + (tick - 570) * .28, 77, .5);
    }

    private static boolean sample(CrossedSameLevelTerminalWatch watch, long tick, boolean owner) {
        return watch.observe(PLAYER, World.OVERWORLD, ACTOR, runner(tick), END, List.of(), 1, owner, tick);
    }

    private static CrossedSameLevelTerminalWatch mature() {
        var watch = new CrossedSameLevelTerminalWatch();
        assertFalse(sample(watch, 570, true));
        for (long tick = 571; tick <= 600; tick++) {
            Vec3d actor = ACTOR.add((tick % 3 - 1) * .2, 0, (tick % 5 - 2) * .18);
            watch.observePhysicalTick(PLAYER, World.OVERWORLD, actor, runner(tick), true, 1, tick);
            if (tick % 10 == 0) assertEquals(tick == 600, sample(watch, tick, false));
        }
        return watch;
    }

    @Test void repeatedSpentSameLevelTerminalIsNotFreshProgress() {
        var watch = mature();
        assertTrue(watch.consumeNewExhaustion());
        assertFalse(watch.consumeNewExhaustion());
        assertTrue(watch.suppressesProgress(600));
        var escalation = new TraversalEscalation();
        escalation.recordFreshProbe(600, TraversalEscalation.Probe.FAILED);
        assertFalse(escalation.isConfirmed());
        escalation.recordFreshProbe(609, TraversalEscalation.Probe.FAILED);
        assertFalse(escalation.isConfirmed());
        escalation.recordFreshProbe(610, TraversalEscalation.Probe.FAILED);
        assertTrue(escalation.isConfirmed());
    }

    @Test void noOwnerOrMissingPhysicalTicksCannotCreateWitness() {
        var watch = new CrossedSameLevelTerminalWatch();
        for (long tick = 570; tick <= 610; tick += 10) assertFalse(sample(watch, tick, false));
        assertFalse(sample(watch, 620, true));
        assertFalse(sample(watch, 650, false));
        assertFalse(watch.isExhausted());
    }

    @Test void freshWorldChangeAndDifferentFrontierClearWitness() {
        var watch = mature();
        watch.observePhysicalTick(PLAYER, World.OVERWORLD, ACTOR, runner(601), true, 2, 601);
        assertFalse(watch.isExhausted());
        watch = mature();
        assertFalse(watch.observe(PLAYER, World.OVERWORLD, ACTOR, runner(600),
                END.add(2, 0, 0), List.of(), 1, false, 600));
        assertFalse(watch.isExhausted());
    }

    @Test void identityDimensionAndPhysicalCourseMustRemainBounded() {
        var watch = mature();
        watch.observePhysicalTick(UUID.randomUUID(), World.OVERWORLD, ACTOR, runner(601), true, 1, 601);
        assertFalse(watch.isExhausted());
        watch = mature();
        watch.observePhysicalTick(PLAYER, World.NETHER, ACTOR, runner(601), true, 1, 601);
        assertFalse(watch.isExhausted());
        watch = mature();
        watch.observePhysicalTick(PLAYER, World.OVERWORLD, new Vec3d(35, 77, -15.5), runner(601), true, 1, 601);
        assertFalse(watch.isExhausted());
        watch = mature();
        watch.observePhysicalTick(PLAYER, World.OVERWORLD, ACTOR.add(4, 0, 0), runner(601), true, 1, 601);
        assertFalse(watch.isExhausted());
        watch = mature();
        watch.observePhysicalTick(PLAYER, World.OVERWORLD, ACTOR, runner(601).add(0, 3, 0), true, 1, 601);
        assertFalse(watch.isExhausted());
    }
}
