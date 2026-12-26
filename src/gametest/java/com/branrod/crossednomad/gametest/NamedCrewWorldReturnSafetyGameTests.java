package com.branrod.crossednomad.gametest;

import java.util.UUID;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Two genuine world transitions with intervening server AI ticks are an ABA
 * guard, not a repeat of the existing one-way Nether fixture: at the end the
 * target again has the SAME UUID, position, dimension, and registered player.
 * The mob must observe its unavailable target and release the original claim
 * WHILE the player is in Nether; after return, it may legitimately construct
 * only with a freshly selected action and genuine new coordinator authority.
 */
public final class NamedCrewWorldReturnSafetyGameTests implements FabricGameTest {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(NamedCrewWorldReturnSafetyGameTests.class);

    @GameTest(templateName = "crossed_nomad_gametest:large_empty",
            batchId = "named_real_connected_target_nether_observed_and_back_precommit_aba",
            tickLimit = 660, required = true)
    public void realConnectedSurvivalTargetReturnsFromNetherDuringOldWindup(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
        ServerWorld overworld = c.getWorld();
        ServerWorld nether = overworld.getServer().getWorld(World.NETHER);
        c.assertTrue(nether != null, "Nether must be genuinely present");
        nether.getChunk(0, 0);
        UUID uuid = UUID.randomUUID();
        ConnectedClientData client = ConnectedClientData.createDefault(
                new GameProfile(uuid, "return-safety"), false);
        ServerPlayerEntity connected = new ServerPlayerEntity(
                overworld.getServer(), overworld,
                client.gameProfile(), client.syncedOptions());
        ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        overworld.getServer().getPlayerManager().onPlayerConnect(connection, connected, client);
        connected.changeGameMode(GameMode.SURVIVAL);
        Vec3d originalPosition =
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7)));
        connected.refreshPositionAndAngles(originalPosition, 0, 0);
        connected.setInvulnerable(true);
        connected.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(connected);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] transferredAt = {-1L}, returnedAt = {-1L};
        BlockPos[] originalAction = {null};
        TraversalObjective[] oldTask = {null};
        ServerPlayerEntity[] returned = {null};
        ServerPlayerEntity[] actualNetherPlayer = {null};
        Object[] oldSelectedAction = {null};
        int[] originalBudget = {-1}, cobbleBefore = {-1};
        boolean[] observedOldLeaseRevoked = {false}, newActionAuthorized = {false};
        c.runAtEveryTick(() -> {
            try {
                long tick = c.getTick();
                c.assertTrue(named.isAlive(),
                        "real Named actor must stay alive across connected-target transition");
                if (transferredAt[0] < 0) {
                    c.assertTrue(connected.isAlive()
                                    && overworld.getServer().getPlayerManager()
                                            .getPlayer(uuid) == connected
                                    && named.getTarget() == connected
                                    && named.isValidLiveTarget(connected),
                            "real registered Survival player must be original exact target");
                    if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                        Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "pendingAction");
                        c.assertTrue(action != null, "actual selected action required");
                        BlockPos block = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "blockPos");
                        BlockPos stand = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "standPos");
                        BlockPos source = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "sourcePos");
                        if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                                && overworld.getBlockState(block).isAir()
                                && named.isOnGround()
                                && NamedCrewBuiltStepHeightRetentionGameTests
                                        .hasFootSupport(c, named)) {
                            TraversalObjective task = (TraversalObjective)
                                    NamedCrewBuiltStepHeightRetentionGameTests.field(
                                            goal, "pendingConstructionObjective");
                            c.assertTrue(task != null && task.target() == connected
                                            && task.token() != null
                                            && Boolean.TRUE.equals(
                                                    NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                            goal, "plannedRouteReserved")),
                                    "old live target must have real pending task and lease");
                            String old = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, task.position(), task.token());
                            c.assertTrue(old.contains("self:PLACE_STEP@" + block.toShortString()),
                                    "old actual lease absent before real world ABA: " + old);
                            originalAction[0] = block.toImmutable();
                            oldTask[0] = task;
                            oldSelectedAction[0] = action;
                            originalBudget[0] = named.getBuildBlocksAvailable();
                            cobbleBefore[0] =
                                    NamedCrewBuiltStepHeightRetentionGameTests
                                            .countPhysicalCobblestoneInArena(c);
                            transferredAt[0] = tick;

                            Entity inNether = connected.teleportTo(new TeleportTarget(
                                    nether, new Vec3d(0.5D, 80D, 0.5D), Vec3d.ZERO,
                                    connected.getYaw(), connected.getPitch(),
                                    TeleportTarget.NO_OP));
                            c.assertTrue(inNether instanceof ServerPlayerEntity
                                            && inNether.getWorld() == nether
                                            && inNether.getUuid().equals(uuid),
                                    "target must really enter Nether between two true world states");
                            actualNetherPlayer[0] = (ServerPlayerEntity) inNether;
                            LOGGER.info("NEW_WORLD_ABA_TRIGGER kind=precommit_connected_nether_return "
                                            + "phase=real_nether tick={} oldAction={} UUID={} "
                                            + "oldRoute={} playerWorld={} originalBudget={}",
                                    tick, block, uuid, old,
                                    actualNetherPlayer[0].getWorld().getRegistryKey().getValue(),
                                    originalBudget[0]);
                        }
                    }
                    c.assertTrue(tick < 475, "no real reserved step before player Nether ABA");
                    return;
                }

                if (returnedAt[0] < 0) {
                    c.assertTrue(actualNetherPlayer[0] != null
                                    && actualNetherPlayer[0].getWorld() == nether
                                    && actualNetherPlayer[0].getUuid().equals(uuid),
                            "return case requires intervening genuine Minecraft ticks in Nether");
                    c.assertTrue(!overworld.getBlockState(originalAction[0]).isOf(Blocks.COBBLESTONE),
                            "FIRST WRONG MUTATION: old step committed while player remained Nether");
                    c.assertEquals(named.getBuildBlocksAvailable(), originalBudget[0],
                            "unavailable Nether target still caused resource debit");
                    if (tick >= transferredAt[0] + 2) {
                        String now = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, oldTask[0].position(), oldTask[0].token());
                        c.assertTrue(!now.contains(
                                        "self:PLACE_STEP@" + originalAction[0].toShortString()),
                                "real original player-dimension change did NOT revoke old lease "
                                        + "during observable Nether ticks: " + now);
                        observedOldLeaseRevoked[0] = true;
                    }
                    if (tick >= transferredAt[0] + 5) {
                        c.assertTrue(observedOldLeaseRevoked[0],
                                "stale original route must be revoked BEFORE player returns");
                        Entity back = actualNetherPlayer[0].teleportTo(new TeleportTarget(
                                overworld, originalPosition, Vec3d.ZERO,
                                connected.getYaw(), connected.getPitch(),
                                TeleportTarget.NO_OP));
                        c.assertTrue(back instanceof ServerPlayerEntity
                                        && back.getWorld() == overworld
                                        && back.getUuid().equals(uuid)
                                        && back.getBlockPos().equals(
                                                BlockPos.ofFloored(originalPosition))
                                        && overworld.getServer().getPlayerManager()
                                                .getPlayer(uuid) == back,
                                "real same-UUID target must return to EXACT original cell/world "
                                        + "after the AI observed a five-tick Nether absence");
                        returned[0] = (ServerPlayerEntity) back;
                        named.setTarget(returned[0]);
                        c.assertTrue(named.getTarget() == returned[0]
                                        && named.isValidLiveTarget(returned[0]),
                                "real returned live Survival player must become current target");
                        returnedAt[0] = tick;
                        LOGGER.info("NEW_WORLD_ABA_TRIGGER kind=precommit_connected_nether_return "
                                        + "phase=real_return tick={} inNetherSince={} "
                                        + "returnedSameEntity={} originalLeaseRevoked=true "
                                        + "finalWorld={} originalBudget={}",
                                tick, transferredAt[0], returned[0] == connected,
                                returned[0].getWorld().getRegistryKey().getValue(),
                                originalBudget[0]);
                    }
                    return;
                }

                c.assertTrue(returned[0] != null
                                && returned[0].getWorld() == overworld
                                && returned[0].getUuid().equals(uuid)
                                && overworld.getServer().getPlayerManager()
                                        .getPlayer(uuid) == returned[0]
                                && named.getTarget() == returned[0]
                                && named.isValidLiveTarget(returned[0]),
                        "same UUID player must remain truly registered at original Overworld spot");

                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object freshAction = NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "pendingAction");
                    TraversalObjective freshTask = (TraversalObjective)
                            NamedCrewBuiltStepHeightRetentionGameTests.field(
                                    goal, "pendingConstructionObjective");
                    if (freshAction != null && freshAction != oldSelectedAction[0]
                            && freshTask != null && freshTask.target() == returned[0]
                            && Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(
                                    goal, "plannedRouteReserved"))) {
                        BlockPos newBlock = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                freshAction, "blockPos");
                        String actualLease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, freshTask.position(), freshTask.token());
                        if (actualLease.contains("self:PLACE_STEP@" + newBlock.toShortString())) {
                            newActionAuthorized[0] = true;
                        }
                    }
                }
                int actualSpent = originalBudget[0] - named.getBuildBlocksAvailable();
                int realCobble = NamedCrewBuiltStepHeightRetentionGameTests
                        .countPhysicalCobblestoneInArena(c) - cobbleBefore[0];
                c.assertTrue(actualSpent >= 0 && realCobble == actualSpent,
                        "Nether ABA caused unsupported debit/mutation: materials="
                                + actualSpent + " physicalCobble=" + realCobble);
                if (actualSpent > 0) {
                    c.assertTrue(newActionAuthorized[0],
                            "FIRST WRONG MUTATION: old Nether-era authority reused "
                                    + "instead of fresh selected and leased action");
                }
                if (tick >= returnedAt[0] + 8) {
                    c.assertTrue(observedOldLeaseRevoked[0],
                            "Nether absence must have visibly revoked original construction");
                    LOGGER.info("NEW_WORLD_ABA_RESULT pass=true kind=precommit_connected_nether_return "
                                    + "selected={} returned={} observedNetherTicks={} "
                                    + "sameUUIDAndOriginalDimension=true oldClaimRevokedInNether=true "
                                    + "freshReauthorizationBeforeAnyDebit={} "
                                    + "physicalNewCobble={} actualDebits={}",
                            transferredAt[0], returnedAt[0],
                            returnedAt[0] - transferredAt[0],
                            newActionAuthorized[0], realCobble, actualSpent);
                    cleanup(overworld, named, connected, returned[0], channel);
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                cleanup(overworld, named, connected, returned[0], channel);
                throw failure;
            }
        });
    }

    private static void cleanup(ServerWorld world, NamedCrewCrossedEntity named,
            ServerPlayerEntity original, ServerPlayerEntity returned,
            EmbeddedChannel channel) {
        if (named != null && !named.isRemoved()) {
            named.discard();
        }
        var manager = world.getServer().getPlayerManager();
        ServerPlayerEntity registered = manager.getPlayer(original.getUuid());
        if (registered != null) {
            manager.remove(registered);
        }
        if (returned != null && returned != original && !returned.isRemoved()) {
            returned.discard();
        }
        channel.finishAndReleaseAll();
    }
}
