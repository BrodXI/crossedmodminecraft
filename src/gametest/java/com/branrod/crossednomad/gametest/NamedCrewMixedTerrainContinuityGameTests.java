package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Independently required multi-modal physical chase. Source-only observer:
 * the eight original Named pursue the SAME continuously moving Survival
 * player over ground, through a full-depth pool, across the dry lip, up a
 * supported oak leaf slope and a real unsupported two-cell crown gap.
 * The runner then physically descends a naturally supported leaf ridge.
 * No mob's velocity, position, gravity, AI or navigation is injected.
 */
public final class NamedCrewMixedTerrainContinuityGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final int ACTORS = 8;
    private static final int END = 880;

    private static final class State {
        final UUID identity;
        Vec3d prior;
        boolean wet, swimming, shore, crown, gap, far, descended;
        int near10, airborne, wetTicks, swimTicks, staleGroundFrames;
        double traveled, peakY, closest = Double.POSITIVE_INFINITY;

        State(NamedCrewCrossedEntity actor) {
            identity = actor.getUuid();
            prior = actor.getPos();
        }

        String brief(int i) {
            return i + ":" + (wet ? "W" : "_") + (swimming ? "S" : "_")
                    + (shore ? "D" : "_") + (crown ? "C" : "_")
                    + (gap ? "J" : "_") + (far ? "L" : "_")
                    + (descended ? "R" : "_") + "(near=" + near10
                    + ",swim=" + swimTicks + ",travel=" + f(traveled)
                    + ",closest=" + f(closest) + ")";
        }
    }

    @GameTest(templateName = ARENA, batchId = "p43_true_mixed_ground_water_tree_gap_descent",
            tickLimit = 1000, required = true)
    public void namedCrewPhysicallyTransitionsThroughSwimmingCrownGapAndRidge(TestContext c) {
        buildUnchangedFixture(c);
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5, 8, 7.5)), 0, 0);
        runner.setInvulnerable(true);
        NamedCrewCrossedEntity[] crew = new NamedCrewCrossedEntity[ACTORS];
        State[] tracked = new State[ACTORS];
        int[] initialBudget = new int[ACTORS];
        for (int i = 0; i < ACTORS; i++) {
            Vec3d spawn = new Vec3d(2.5 + (i / 4) * 1.1, 6, 5.5 + (i % 4));
            NamedCrewCrossedEntity n = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                    BlockPos.ofFloored(spawn));
            GameTestEntityAccess.restoreDefaultGoals(n);
            GameTestEntityAccess.clearTargetGoals(n);
            n.refreshPositionAndAngles(c.getAbsolute(spawn), -90, 0);
            n.setPersistent();
            n.refreshBuildBlockBudget();
            n.setTarget(runner);
            crew[i] = n;
            tracked[i] = new State(n);
            initialBudget[i] = n.getBuildBlocksAvailable();
        }
        UUID runnerId = runner.getUuid();
        int[] time = {0}, playerAir = {0}, playerStaleGround = {0};
        Vec3d[] playerPrior = {runner.getPos()};
        double[] playerTravel = {0};
        boolean[] playerDescended = {false};
        c.runAtEveryTick(() -> {
            try {
                int t = ++time[0];
                // Script only ordinary, collision-resolved Survival movement
                // inputs. Real supported x25..28 leaf; final ridge x29..30
                // naturally drops from feet Y8 to Y7 then Y6.
                Vec3d r = c.getRelative(runner.getPos());
                double dest = t < 660 ? ((t / 52) % 2 == 0 ? 27.65 : 26.45) : 30.4;
                double inputX = MathHelper.clamp(dest - r.x, -.14, .14);
                runner.move(MovementType.SELF, new Vec3d(inputX, -.12, 0));
                Vec3d movement = runner.getPos().subtract(playerPrior[0]);
                c.assertTrue(movement.horizontalLength() <= .18
                        && Math.abs(movement.y) <= .65,
                        "runner motion must stay collision-limited; no teleport");
                playerTravel[0] += movement.horizontalLength();
                playerPrior[0] = runner.getPos();
                Vec3d rr = c.getRelative(runner.getPos());
                if (runner.isOnGround()) {
                    playerAir[0] = 0;
                    // Vanilla onGround can remain set for the frame where a
                    // body walks off a stepped lip. This is not a teleport or
                    // a proof of an unsafe fall; require a real support again
                    // after a bounded normal transition rather than treating
                    // the one-frame flag as a synthetic floor.
                    if (!hasRealFootSupport(c, runner.getBoundingBox())) {
                        playerStaleGround[0]++;
                        c.assertTrue(playerStaleGround[0] <= 2,
                                "runner stayed marked grounded without real collision support");
                    } else {
                        playerStaleGround[0] = 0;
                    }
                } else {
                    playerStaleGround[0] = 0;
                    playerAir[0]++;
                    c.assertTrue(playerAir[0] <= 24,
                            "moving Survival runner left safe supported ridge");
                }
                c.assertTrue(runner.isAlive() && runner.getUuid().equals(runnerId)
                        && rr.y >= 5.85 && rr.y <= 8.5,
                        "Survival runner must remain a live physically grounded course participant");
                if (t >= 680 && rr.x >= 29.4 && rr.y <= 7.2) playerDescended[0] = true;
                for (int i = 0; i < ACTORS; i++) {
                    NamedCrewCrossedEntity n = crew[i];
                    State s = tracked[i];
                    Vec3d pos = n.getPos();
                    Vec3d local = c.getRelative(pos);
                    Vec3d jump = pos.subtract(s.prior);
                    s.prior = pos;
                    s.traveled += jump.horizontalLength();
                    s.peakY = Math.max(s.peakY, local.y);
                    double d = pos.distanceTo(runner.getPos());
                    s.closest = Math.min(s.closest, d);
                    if (d <= 10) s.near10++;
                    c.assertTrue(n.isAlive() && n.getUuid().equals(s.identity)
                            && n.getTarget() == runner,
                            "same eight original Named must track one live Survival player");
                    c.assertTrue(jump.horizontalLength() < 1.4 && Math.abs(jump.y) < 1.75,
                            "Named cannot teleport or move in an impossible one-tick step");
                    c.assertTrue(local.y >= 2.85,
                            "Named fell below real safe pool/land support");
                    c.assertTrue(n.getBuildBlocksAvailable() <= initialBudget[i],
                            "terrain actions cannot create materials");
                    boolean genuineSupport = hasRealFootSupport(c, n.getBoundingBox());
                    // A vanilla onGround flag can lag the last landing by one
                    // tick while a body departs a leaf lip. Avoid asserting
                    // a fictitious fall from an instantaneously stale flag.
                    if (n.isOnGround() && !genuineSupport && local.y >= 6.0) {
                        s.staleGroundFrames++;
                        c.assertTrue(s.staleGroundFrames <= 2,
                                "Named repeatedly claims ground without real foot collision");
                    } else {
                        s.staleGroundFrames = 0;
                    }
                    boolean wet = n.isTouchingWater() && local.x >= 5.8
                            && local.x <= 15.4 && local.y <= 6.2;
                    if (wet) { s.wet = true; s.wetTicks++; }
                    if (wet && ((CrossedGroundMoveControl) n.getMoveControl()).isSwimPursuitActive()) {
                        s.swimming = true;
                        s.swimTicks++;
                    }
                    if (s.wet && local.x >= 16.1 && local.y >= 5.85
                            && !n.isTouchingWater() && genuineSupport) s.shore = true;
                    if (s.shore && local.x >= 20.0 && local.x <= 22.9
                            && local.y >= 7.8 && n.isOnGround() && genuineSupport) s.crown = true;
                    if (s.crown && !s.far && local.x > 22.9 && local.x < 25.0
                            && local.y > 7.3 && !genuineSupport) { s.gap = true; s.airborne++; }
                    if (s.gap && local.x >= 25.3 && local.y >= 7.75
                            && n.isOnGround() && genuineSupport) s.far = true;
                    if (s.far && local.x >= 29.0 && local.y <= 7.3
                            && n.isOnGround() && genuineSupport) s.descended = true;
                }
                if (t % 220 == 0 && t < END) {
                    int wet = 0, shore = 0, crown = 0, gap = 0, far = 0;
                    for (State s : tracked) {
                        wet += s.wet ? 1 : 0;
                        shore += s.shore ? 1 : 0;
                        crown += s.crown ? 1 : 0;
                        gap += s.gap ? 1 : 0;
                        far += s.far ? 1 : 0;
                    }
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "P43_TRUE_MIXED_TRACE t={} runner={} originalWet/Shore/Crown/Gap/Far={}/{}/{}/{}/{}",
                            t, rr, wet, shore, crown, gap, far);
                }
                if (t == END) {
                    int wet = 0, swim = 0, shore = 0, crown = 0, jump = 0, far = 0, descent = 0;
                    int lateNear10 = 0;
                    StringBuilder summary = new StringBuilder();
                    for (int i = 0; i < ACTORS; i++) {
                        State s = tracked[i];
                        wet += s.wet ? 1 : 0;
                        swim += s.swimTicks >= 12 ? 1 : 0;
                        shore += s.shore ? 1 : 0;
                        crown += s.crown ? 1 : 0;
                        jump += s.gap ? 1 : 0;
                        far += s.far ? 1 : 0;
                        descent += s.descended ? 1 : 0;
                        if (crew[i].getPos().distanceTo(runner.getPos()) <= 10) lateNear10++;
                        summary.append(' ').append(s.brief(i));
                    }
                    String evidence = "runnerTravel=" + f(playerTravel[0])
                            + " runnerFinal=" + rr + " runnerDescend=" + playerDescended[0]
                            + " wet/swim/shore/crown/gap/far/descent=" + wet + "/" + swim
                            + "/" + shore + "/" + crown + "/" + jump + "/" + far
                            + "/" + descent + " lastNear10=" + lateNear10 + "/8" + summary;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("P43_TRUE_MIXED_TERRAIN {}", evidence);
                    c.assertTrue(playerTravel[0] >= 9 && playerDescended[0]
                                    && rr.x >= 29.4 && rr.y <= 7.2,
                            "INVALID moving Survival terrain transition fixture: " + evidence);
                    c.assertTrue(wet == ACTORS && swim >= 6 && shore >= 6
                                    && crown >= 5 && jump >= 4 && far >= 4 && lateNear10 >= 4,
                            "failed actual multi-modal group pursuit and post-gap recovery: " + evidence);
                    for (NamedCrewCrossedEntity n : crew) n.discard();
                    runner.discard();
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                for (NamedCrewCrossedEntity n : crew) n.discard();
                runner.discard();
                throw failure;
            }
        });
    }

    private static String f(double x) {
        return String.format(java.util.Locale.ROOT, "%.2f", x);
    }

    /** Use vanilla real collision shapes rather than a made-up centered foot tile. */
    private static boolean hasRealFootSupport(TestContext c, Box body) {
        Box bottom = new Box(body.minX, body.minY - .11, body.minZ,
                body.maxX, body.minY - .001, body.maxZ);
        return c.getWorld().getBlockCollisions(null, bottom).iterator().hasNext();
    }

    private static void buildUnchangedFixture(TestContext c) {
        // Natural walkable stone ground leading into a full-depth real pool.
        for (int x = 1; x <= 30; x++) {
            for (int z = 4; z <= 10; z++) {
                c.setBlockState(new BlockPos(x, 2, z), Blocks.STONE);
                for (int y = 3; y <= 5; y++) {
                    c.setBlockState(new BlockPos(x, y, z),
                            x >= 6 && x <= 15 && z >= 5 && z <= 9
                                    ? Blocks.WATER : Blocks.STONE);
                }
            }
        }
        // Prevent bypasses around the water course, no body intersects walls.
        for (int x = 3; x <= 19; x++) {
            for (int y = 3; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 11), Blocks.BEDROCK);
            }
        }
        // The real swim lane must not be bypassable along a dry 1-wide bank.
        for (int x = 6; x <= 15; x++) {
            for (int y = 3; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
            }
        }
        var leaf = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
        for (int z = 5; z <= 9; z++) {
            c.setBlockState(new BlockPos(19, 6, z), leaf); // grounded Y6→Y7
            for (int x = 20; x <= 22; x++) c.setBlockState(new BlockPos(x, 7, z), leaf);
            // x23 and x24 really are unsupported air, two whole blocks.
            for (int x = 23; x <= 24; x++) {
                c.setBlockState(new BlockPos(x, 7, z), Blocks.AIR);
                c.setBlockState(new BlockPos(x, 8, z), Blocks.AIR);
            }
            for (int x = 25; x <= 28; x++) c.setBlockState(new BlockPos(x, 7, z), leaf);
            c.setBlockState(new BlockPos(29, 6, z), leaf); // Y8→Y7 descent
            c.setBlockState(new BlockPos(30, 5, z), leaf); // Y7→Y6 descent
        }
        // Trunk-to-crown real oak support outside the walkable corridor.
        for (int x : new int[]{21, 26}) {
            for (int y = 3; y <= 7; y++) {
                c.setBlockState(new BlockPos(x, y, 4), Blocks.OAK_LOG);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.OAK_LOG);
            }
        }
    }
}
