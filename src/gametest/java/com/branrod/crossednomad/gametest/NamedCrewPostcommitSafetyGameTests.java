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
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Irreversible construction-safety boundaries, distinct from the existing
 * pre-commit cancellation tests. All scenarios witness one AI-selected,
 * genuinely leased PLACE_STEP that is physically built and debited BEFORE
 * the disruption. No planned path, lease, action, player, budget, or Minecraft
 * movement state is synthesized.
 */
public final class NamedCrewPostcommitSafetyGameTests implements FabricGameTest {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(NamedCrewPostcommitSafetyGameTests.class);
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final int DISCOVERY_LIMIT = 475;
    private static final String PERMISSION_BATCH =
            "named_actual_committed_step_gamerule_revoked";
    private static Boolean originalMobGriefing;

    private enum Boundary {
        CREATIVE_PLAYER,
        PLAYER_NETHER,
        BUILDER_NETHER,
        WORLD_PERMISSION,
        LANDING_COLLISION,
        REAL_PLAYER_LOGOUT,
        SAME_UUID_CONNECTED_REJOIN,
        SPECTATOR_PLAYER,
        PLAYER_NETHER_RETURN,
        BUILDER_NETHER_RETURN
    }

    @BeforeBatch(batchId = PERMISSION_BATCH)
    public void savePermission(ServerWorld world) {
        originalMobGriefing = world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    @AfterBatch(batchId = PERMISSION_BATCH)
    public void restorePermission(ServerWorld world) {
        if (originalMobGriefing != null) {
            world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(originalMobGriefing, world.getServer());
            originalMobGriefing = null;
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_player_becomes_creative",
            tickLimit = 630, required = true)
    public void creativeTargetRevocationAfterActualMaterialDebit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.CREATIVE_PLAYER);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_connected_player_nether_transfer",
            tickLimit = 630, required = true)
    public void connectedTargetLeavesDimensionAfterMaterialCommit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.PLAYER_NETHER);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_builder_nether_transfer",
            tickLimit = 630, required = true)
    public void actualNamedBuilderLeavesDimensionAfterMaterialCommit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.BUILDER_NETHER);
    }

    @GameTest(templateName = ARENA, batchId = PERMISSION_BATCH,
            tickLimit = 630, required = true)
    public void revokeWorldModificationPermissionOnlyAfterRealPlacement(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.WORLD_PERMISSION);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_external_landing_solid_collision",
            tickLimit = 630, required = true)
    public void externalLandingCollisionAfterIrreversibleStep(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.LANDING_COLLISION);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_real_connected_player_logout",
            tickLimit = 630, required = true)
    public void connectedPlayerLogsOutOnlyAfterActualCommittedSupport(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.REAL_PLAYER_LOGOUT);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_exact_same_uuid_player_rejoin",
            tickLimit = 630, required = true)
    public void sameUuidPlayerRejoinsOnCommittedSupportButCannotRepeatOldStep(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.SAME_UUID_CONNECTED_REJOIN);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_spectator_noncolliding_target",
            tickLimit = 650, required = true)
    public void actualConnectedTargetBecomesIntangibleSpectatorAfterCommit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.SPECTATOR_PLAYER);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_connected_player_nether_overworld_aba",
            tickLimit = 650, required = true)
    public void connectedPlayerLeavesAndReturnsToSameDimensionAfterCommit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.PLAYER_NETHER_RETURN);
    }

    @GameTest(templateName = ARENA, batchId = "named_postcommit_builder_nether_overworld_aba",
            tickLimit = 650, required = true)
    public void actualBuilderLeavesAndReturnsToSameWorldAfterCommittedDebit(TestContext c) {
        runPostcommitWorldBoundary(c, Boundary.BUILDER_NETHER_RETURN);
    }

    private static void runPostcommitWorldBoundary(TestContext c, Boundary boundary) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
        ServerWorld overworld = c.getWorld();
        ServerWorld nether = overworld.getServer().getWorld(World.NETHER);
        boolean connected = boundary == Boundary.CREATIVE_PLAYER
                || boundary == Boundary.PLAYER_NETHER
                || boundary == Boundary.REAL_PLAYER_LOGOUT
                || boundary == Boundary.SAME_UUID_CONNECTED_REJOIN
                || boundary == Boundary.SPECTATOR_PLAYER
                || boundary == Boundary.PLAYER_NETHER_RETURN;
        c.assertTrue(boundary != Boundary.PLAYER_NETHER
                        && boundary != Boundary.BUILDER_NETHER
                        && boundary != Boundary.PLAYER_NETHER_RETURN
                        && boundary != Boundary.BUILDER_NETHER_RETURN || nether != null,
                "the real Nether must be available for post-commit transition");
        if (boundary == Boundary.PLAYER_NETHER || boundary == Boundary.BUILDER_NETHER
                || boundary == Boundary.PLAYER_NETHER_RETURN
                || boundary == Boundary.BUILDER_NETHER_RETURN) {
            nether.getChunk(0, 0);
        }

        PlayerEntity player;
        EmbeddedChannel channel = null;
        if (connected) {
            ConnectedClientData data = ConnectedClientData.createDefault(
                    new GameProfile(UUID.randomUUID(), "committed-life"), false);
            ServerPlayerEntity real = new ServerPlayerEntity(
                    overworld.getServer(), overworld, data.gameProfile(), data.syncedOptions());
            ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            overworld.getServer().getPlayerManager().onPlayerConnect(connection, real, data);
            real.changeGameMode(GameMode.SURVIVAL);
            player = real;
        } else {
            player = c.createMockPlayer(GameMode.SURVIVAL);
        }
        final EmbeddedChannel playerChannel = channel;
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] selectedAt = {-1L}, committedAt = {-1L};
        BlockPos[] block = {null}, stand = {null};
        TraversalObjective[] oldTask = {null};
        Entity[] transferred = {null};
        ServerPlayerEntity[] rejoined = {null};
        EmbeddedChannel[] rejoinedChannel = {null};
        boolean[] oldChannelClosed = {false};
        boolean[] genuinelyVisitedNether = {false};
        int[] initialBudget = {-1}, cobbleCount = {-1};
        c.runAtEveryTick(() -> {
            try {
                long tick = c.getTick();
                if (selectedAt[0] < 0) {
                    c.assertTrue(named.isAlive() && player.isAlive()
                                    && named.getTarget() == player
                                    && named.isValidLiveTarget(player),
                            "actual initial target and builder must remain valid before placement");
                    if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                        Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "pendingAction");
                        c.assertTrue(action != null, "natural Goal must select exact real action");
                        BlockPos source = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "sourcePos");
                        BlockPos mutation = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "blockPos");
                        BlockPos destination = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                action, "standPos");
                        if (destination.equals(mutation.up())
                                && destination.getY() == source.getY() + 1
                                && overworld.getBlockState(mutation).isAir()
                                && overworld.getBlockState(destination).isAir()
                                && named.isOnGround()
                                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(
                                        c, named)) {
                            TraversalObjective objective = (TraversalObjective)
                                    NamedCrewBuiltStepHeightRetentionGameTests.field(
                                            goal, "pendingConstructionObjective");
                            c.assertTrue(objective != null && objective.target() == player
                                            && objective.token() != null
                                            && objective.kind() == TraversalObjective.Kind.PURSUIT
                                            && Boolean.TRUE.equals(
                                                    NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                            goal, "plannedRouteReserved")),
                                    "real authorized construction must own current exact player task");
                            String realLease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, objective.position(), objective.token());
                            c.assertTrue(realLease.contains(
                                            "self:PLACE_STEP@" + mutation.toShortString()),
                                    "actual step has no independently verified real lease: "
                                            + realLease);
                            selectedAt[0] = tick;
                            block[0] = mutation.toImmutable();
                            stand[0] = destination.toImmutable();
                            oldTask[0] = objective;
                            initialBudget[0] = named.getBuildBlocksAvailable();
                            cobbleCount[0] = NamedCrewBuiltStepHeightRetentionGameTests
                                    .countPhysicalCobblestoneInArena(c);
                            LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_TRIGGER kind={} phase=selected "
                                            + "tick={} block={} source={} stand={} budget={} lease={}",
                                    boundary, tick, mutation, source, destination,
                                    initialBudget[0], realLease);
                        }
                    }
                    c.assertTrue(tick < DISCOVERY_LIMIT,
                            "no natural supported exact reserved PLACE_STEP for " + boundary);
                    return;
                }

                if (committedAt[0] < 0) {
                    c.assertTrue(named.isAlive() && player.isAlive(),
                            "both actual participants must survive until physical commit");
                    if (overworld.getBlockState(block[0]).isOf(Blocks.COBBLESTONE)) {
                        c.assertEquals(named.getBuildBlocksAvailable(), initialBudget[0] - 1,
                                "exact real cobblestone must cost exactly one building block");
                        c.assertEquals(NamedCrewBuiltStepHeightRetentionGameTests
                                        .countPhysicalCobblestoneInArena(c), cobbleCount[0] + 1,
                                "selected real support was not the only newly placed cobblestone");
                        committedAt[0] = tick;
                        switch (boundary) {
                            case CREATIVE_PLAYER -> {
                                ((ServerPlayerEntity) player).changeGameMode(GameMode.CREATIVE);
                                c.assertTrue(!named.isValidLiveTarget(player) && player.isCreative(),
                                        "server-authoritative live game-mode change failed");
                            }
                            case SPECTATOR_PLAYER -> {
                                ((ServerPlayerEntity) player).changeGameMode(GameMode.SPECTATOR);
                                c.assertTrue(player.isSpectator()
                                                && !named.isValidLiveTarget(player),
                                        "registered same-UUID player must genuinely become "
                                                + "intangible Spectator rather than Creative");
                            }
                            case PLAYER_NETHER -> {
                                transferred[0] = player.teleportTo(new TeleportTarget(
                                        nether, new Vec3d(0.5D, 80D, 0.5D), Vec3d.ZERO,
                                        player.getYaw(), player.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(transferred[0] instanceof ServerPlayerEntity
                                                && transferred[0].getUuid().equals(player.getUuid())
                                                && transferred[0].getWorld() == nether,
                                        "connected same UUID must actually arrive in real Nether");
                            }
                            case BUILDER_NETHER -> {
                                transferred[0] = named.teleportTo(new TeleportTarget(
                                        nether, new Vec3d(0.5D, 80D, 0.5D), Vec3d.ZERO,
                                        named.getYaw(), named.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(transferred[0] instanceof NamedCrewCrossedEntity
                                                && transferred[0].getUuid().equals(named.getUuid())
                                                && transferred[0].getWorld() == nether,
                                        "same real builder UUID must move to Nether through Minecraft");
                            }
                            case PLAYER_NETHER_RETURN -> {
                                Vec3d originalPosition = player.getPos();
                                Entity intermediate = player.teleportTo(new TeleportTarget(
                                        nether, new Vec3d(0.5D, 80D, 0.5D), Vec3d.ZERO,
                                        player.getYaw(), player.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(intermediate instanceof ServerPlayerEntity
                                                && intermediate.getWorld() == nether
                                                && intermediate.getUuid().equals(player.getUuid()),
                                        "real target must first actually enter the Nether");
                                genuinelyVisitedNether[0] = true;
                                transferred[0] = intermediate.teleportTo(new TeleportTarget(
                                        overworld, originalPosition, Vec3d.ZERO,
                                        player.getYaw(), player.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(transferred[0] instanceof ServerPlayerEntity
                                                && transferred[0].getWorld() == overworld
                                                && transferred[0].getUuid().equals(player.getUuid())
                                                && transferred[0].getBlockPos().equals(
                                                        player.getBlockPos()),
                                        "real player must reenter original world at exact block "
                                                + "with identical UUID after intermediate Nether");
                            }
                            case BUILDER_NETHER_RETURN -> {
                                Vec3d originalPosition = named.getPos();
                                Entity intermediate = named.teleportTo(new TeleportTarget(
                                        nether, new Vec3d(0.5D, 80D, 0.5D), Vec3d.ZERO,
                                        named.getYaw(), named.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(intermediate instanceof NamedCrewCrossedEntity
                                                && intermediate.getWorld() == nether
                                                && intermediate.getUuid().equals(named.getUuid()),
                                        "real Named must first ACTUALLY enter the Nether");
                                genuinelyVisitedNether[0] = true;
                                transferred[0] = intermediate.teleportTo(new TeleportTarget(
                                        overworld, originalPosition, Vec3d.ZERO,
                                        named.getYaw(), named.getPitch(), TeleportTarget.NO_OP));
                                c.assertTrue(transferred[0] instanceof NamedCrewCrossedEntity
                                                && transferred[0].getWorld() == overworld
                                                && transferred[0].getUuid().equals(named.getUuid()),
                                        "genuine original builder UUID must return to Overworld");
                                c.assertEquals(
                                        ((NamedCrewCrossedEntity) transferred[0])
                                                .getBuildBlocksAvailable(), initialBudget[0] - 1,
                                        "two actual cross-dimension transfers must not reset "
                                                + "originally consumed construction materials");
                            }
                            case WORLD_PERMISSION -> {
                                overworld.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                                        .set(false, overworld.getServer());
                                c.assertTrue(!overworld.getGameRules().getBoolean(
                                                GameRules.DO_MOB_GRIEFING),
                                        "global server world mutation permission must be revoked");
                            }
                            case LANDING_COLLISION -> {
                                c.assertTrue(!named.getBoundingBox().intersects(new Box(stand[0])),
                                        "stand cell occupied by Named before obstruction: invalid fixture");
                                overworld.setBlockState(
                                        stand[0], Blocks.BEDROCK.getDefaultState());
                                c.assertTrue(overworld.getBlockState(stand[0]).isOf(Blocks.BEDROCK)
                                                && !NamedCrewBuiltStepHeightRetentionGameTests
                                                        .insideSolid(c, named),
                                        "genuine after-placement body obstacle must be collision safe");
                            }
                            case REAL_PLAYER_LOGOUT, SAME_UUID_CONNECTED_REJOIN -> {
                                c.assertTrue(player instanceof ServerPlayerEntity,
                                        "logout/rejoin must use a real registered connected player");
                                UUID uuid = player.getUuid();
                                var manager = overworld.getServer().getPlayerManager();
                                c.assertTrue(manager.getPlayer(uuid) == player,
                                        "real connected original player must be registered before logout");
                                manager.remove((ServerPlayerEntity) player);
                                playerChannel.finishAndReleaseAll();
                                oldChannelClosed[0] = true;
                                c.assertTrue(manager.getPlayer(uuid) != player,
                                        "real Minecraft player manager did not disconnect old instance");
                                if (boundary == Boundary.SAME_UUID_CONNECTED_REJOIN) {
                                    ConnectedClientData next = ConnectedClientData.createDefault(
                                            new GameProfile(uuid, "committed-life"), false);
                                    ServerPlayerEntity replacement = new ServerPlayerEntity(
                                            overworld.getServer(), overworld,
                                            next.gameProfile(), next.syncedOptions());
                                    ClientConnection nextConnection =
                                            new ClientConnection(NetworkSide.SERVERBOUND);
                                    EmbeddedChannel nextChannel = new EmbeddedChannel(nextConnection);
                                    rejoinedChannel[0] = nextChannel;
                                    manager.onPlayerConnect(nextConnection, replacement, next);
                                    replacement.changeGameMode(GameMode.SURVIVAL);
                                    replacement.setInvulnerable(true);
                                    replacement.refreshPositionAndAngles(player.getPos(), 0, 0);
                                    replacement.setOnGround(true);
                                    rejoined[0] = replacement;
                                    named.setTarget(replacement);
                                    c.assertTrue(replacement != player
                                                    && replacement.getUuid().equals(uuid)
                                                    && replacement.getBlockPos().equals(
                                                            player.getBlockPos())
                                                    && manager.getPlayer(uuid) == replacement
                                                    && named.getTarget() == replacement,
                                            "must preserve same UUID/world/physical position "
                                                    + "but switch actual registered live player entity");
                                }
                            }
                        }
                        LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_TRIGGER kind={} phase=committed "
                                        + "tick={} selected={} exactSupport={} exactDebit={} "
                                        + "realTransition={}",
                                boundary, tick, selectedAt[0], block[0],
                                initialBudget[0] - named.getBuildBlocksAvailable(),
                                transferred[0] == null ? "none"
                                        : transferred[0].getWorld().getRegistryKey().getValue());
                    } else {
                        c.assertEquals(named.getBuildBlocksAvailable(), initialBudget[0],
                                "materials debited before the real step was built");
                    }
                    c.assertTrue(tick < selectedAt[0] + 35,
                            "original real chosen step never physically committed");
                    return;
                }

                c.assertTrue(overworld.getBlockState(block[0]).isOf(Blocks.COBBLESTONE),
                        "irreversible already-built cobble vanished during later boundary");
                int actualCobble = NamedCrewBuiltStepHeightRetentionGameTests
                        .countPhysicalCobblestoneInArena(c) - cobbleCount[0];
                int actualDebits = initialBudget[0] - named.getBuildBlocksAvailable();
                if (boundary == Boundary.LANDING_COLLISION
                        || boundary == Boundary.PLAYER_NETHER_RETURN) {
                    // The target is still alive and valid. A new, independently
                    // authorized physical step is allowed AFTER the obstruction.
                    // Every material spent must match exactly one real cobble;
                    // treating that second legitimate action as an error would
                    // be a false negative.
                    c.assertTrue(actualDebits >= 1 && actualCobble == actualDebits,
                            "postcollision missing/phantom construction debit: "
                                    + "actualDebits=" + actualDebits
                                    + " actualNewCobble=" + actualCobble);
                } else {
                    c.assertEquals(named.getBuildBlocksAvailable(), initialBudget[0] - 1,
                            "already-committed step was refunded or double-debited");
                    c.assertEquals(actualCobble, 1,
                            "world gained unrelated construction after invalidating original work");
                }

                switch (boundary) {
                    case CREATIVE_PLAYER -> c.assertTrue(
                            player.isCreative() && !named.isValidLiveTarget(player),
                            "original same live entity unexpectedly became eligible after Creative");
                    case SPECTATOR_PLAYER -> c.assertTrue(
                            player.isSpectator() && !named.isValidLiveTarget(player),
                            "same real target must remain an intangible Spectator");
                    case PLAYER_NETHER, BUILDER_NETHER -> c.assertTrue(
                            transferred[0] != null && transferred[0].getWorld() == nether,
                            "real cross-dimension transfer did not persist after commit");
                    case PLAYER_NETHER_RETURN -> c.assertTrue(
                            genuinelyVisitedNether[0] && transferred[0] != null
                                    && transferred[0].getWorld() == overworld
                                    && transferred[0].getUuid().equals(player.getUuid())
                                    && overworld.getServer().getPlayerManager()
                                            .getPlayer(player.getUuid()) == transferred[0],
                            "player dimension ABA must prove both real worlds and "
                                    + "authoritative registered Overworld return");
                    case BUILDER_NETHER_RETURN -> c.assertTrue(
                            genuinelyVisitedNether[0]
                                    && transferred[0] instanceof NamedCrewCrossedEntity returned
                                    && returned.getWorld() == overworld
                                    && returned.getUuid().equals(named.getUuid())
                                    && returned.getBuildBlocksAvailable() == initialBudget[0] - 1,
                            "actual builder dimension ABA must retain original UUID "
                                    + "and exact resource accounting");
                    case WORLD_PERMISSION -> c.assertTrue(
                            !overworld.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING),
                            "postcommit permission unexpectedly restored during test");
                    case LANDING_COLLISION -> c.assertTrue(
                            overworld.getBlockState(stand[0]).isOf(Blocks.BEDROCK)
                                    && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, named),
                            "already-built step pushed actor into newly solid stand body");
                    case REAL_PLAYER_LOGOUT -> c.assertTrue(
                            overworld.getServer().getPlayerManager()
                                    .getPlayer(player.getUuid()) == null
                                    && !named.isValidLiveTarget(player),
                            "old committed player must be truly disconnected and invalid");
                    case SAME_UUID_CONNECTED_REJOIN -> c.assertTrue(
                            rejoined[0] != null && rejoined[0] != player
                                    && rejoined[0].isAlive()
                                    && rejoined[0].getWorld() == overworld
                                    && rejoined[0].getUuid().equals(player.getUuid())
                                    && named.getTarget() == rejoined[0]
                                    && named.isValidLiveTarget(rejoined[0])
                                    && overworld.getServer().getPlayerManager()
                                            .getPlayer(player.getUuid()) == rejoined[0],
                            "same UUID replacement must remain the different connected live entity");
                }

                if (tick >= committedAt[0] + 9) {
                    String original = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                            named, oldTask[0].position(), oldTask[0].token());
                    c.assertTrue(!original.contains(
                                    "self:PLACE_STEP@" + block[0].toShortString()),
                            "old active pre-transition mutation route still owned after completion: "
                                    + original);
                    LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_RESULT pass=true kind={} "
                                    + "selected={} committed={} actualCobblePreserved=true "
                                    + "realCobbleDebits={} realCobbleNew={} "
                                    + "invalidOldLeaseGone=true noSolidClipping=true",
                            boundary, selectedAt[0], committedAt[0],
                            actualDebits, actualCobble);
                    cleanup(c, named, player,
                            oldChannelClosed[0] ? null : playerChannel,
                            transferred[0], boundary);
                    cleanupRejoined(c, rejoined[0], rejoinedChannel[0]);
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                cleanup(c, named, player,
                        oldChannelClosed[0] ? null : playerChannel,
                        transferred[0], boundary);
                cleanupRejoined(c, rejoined[0], rejoinedChannel[0]);
                throw failure;
            }
        });
    }

    private static void cleanupRejoined(TestContext c, ServerPlayerEntity player,
            EmbeddedChannel channel) {
        if (player != null && c.getWorld().getServer().getPlayerManager()
                .getPlayer(player.getUuid()) == player) {
            c.getWorld().getServer().getPlayerManager().remove(player);
        }
        if (channel != null) {
            channel.finishAndReleaseAll();
        }
    }

    /**
     * Loss of a physically landed SELF-BUILT support is different from losing
     * source footing before a proposed PLACE_STEP. The irreversible material
     * debit already occurred, and the real mob must fall through the now-empty
     * support without artificial position/velocity changes.
     */
    @GameTest(templateName = ARENA, batchId = "named_postcommit_destroy_occupied_built_step_support",
            tickLimit = 690, required = true)
    public void physicallyLandedNamedFallsAfterItsBuiltSupportIsDestroyed(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        BlockPos[] block = {null}, stand = {null};
        long[] selectedAt = {-1L}, committedAt = {-1L}, destroyedAt = {-1L};
        double[] originalStandY = {Double.NaN};
        int[] budget = {-1};
        boolean[] tookOff = {false}, fell = {false}, lowerLanded = {false};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && player.isAlive()
                            && named.getTarget() == player
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, named),
                    "real builder and target must stay live with no solid-body clipping");
            if (selectedAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "pendingAction");
                    c.assertTrue(action != null, "must naturally select the real build action");
                    BlockPos support = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "blockPos");
                    BlockPos landing = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "standPos");
                    BlockPos source = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "sourcePos");
                    if (landing.equals(support.up()) && landing.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(support).isAir()
                            && named.isOnGround()
                            && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, named)) {
                        TraversalObjective task = (TraversalObjective)
                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                        goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player && task.token() != null
                                        && Boolean.TRUE.equals(
                                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                        goal, "plannedRouteReserved")),
                                "only a REAL task-owned step may start the physical fixture");
                        String lease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(lease.contains(
                                        "self:PLACE_STEP@" + support.toShortString()),
                                "real placed block must have original exact lease: " + lease);
                        block[0] = support.toImmutable();
                        stand[0] = landing.toImmutable();
                        selectedAt[0] = tick;
                        budget[0] = named.getBuildBlocksAvailable();
                        LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_TRIGGER kind=landed_support_destroyed "
                                        + "phase=selected tick={} block={} stand={} route={}",
                                tick, support, landing, lease);
                    }
                }
                c.assertTrue(tick < DISCOVERY_LIMIT, "no real placed-step windup selected");
                return;
            }
            if (committedAt[0] < 0) {
                if (c.getWorld().getBlockState(block[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertEquals(named.getBuildBlocksAvailable(), budget[0] - 1,
                            "genuine selected step was not charged exactly one material");
                    committedAt[0] = tick;
                    LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_TRIGGER kind=landed_support_destroyed "
                                    + "phase=committed tick={} block={} exactDebit=true",
                            tick, block[0]);
                }
                c.assertTrue(tick < selectedAt[0] + 35,
                        "chosen physical step never committed before landing check");
                return;
            }
            if (destroyedAt[0] < 0) {
                tookOff[0] |= !named.isOnGround()
                        && named.getY() > block[0].getY() + 0.2D;
                Box body = named.getBoundingBox();
                boolean centered = body.minX >= stand[0].getX() + 0.025D
                        && body.maxX <= stand[0].getX() + 0.975D
                        && body.minZ >= stand[0].getZ() + 0.025D
                        && body.maxZ <= stand[0].getZ() + 0.975D;
                if (named.isOnGround() && tookOff[0] && centered
                        && named.getBlockPos().equals(stand[0])
                        && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, named)) {
                    originalStandY[0] = named.getY();
                    // The real arena has its bedrock two blocks BELOW the
                    // selected cobblestone, with a genuine air cell between.
                    // A one-block-fall assertion was an invalid geometric
                    // precondition, not a mobility regression. Prove the
                    // physical two-block lower floor before removing support.
                    BlockPos lowerFloor = block[0].down(2);
                    c.assertTrue(c.getWorld().getBlockState(lowerFloor).isOf(Blocks.BEDROCK),
                            "lower-floor precondition absent: the fixture must prove real bedrock "
                                    + "under actual selected and landed support");
                    c.assertTrue(c.getWorld().getBlockState(block[0].down()).isAir(),
                            "the two-block physical descent must not contain an unknown ledge");
                    c.getWorld().setBlockState(block[0], Blocks.AIR.getDefaultState());
                    c.assertTrue(c.getWorld().getBlockState(block[0]).isAir()
                                    && !NamedCrewBuiltStepHeightRetentionGameTests
                                            .hasFootSupport(c, named),
                            "must remove exactly the fully centered LANDING support after real takeoff");
                    destroyedAt[0] = tick;
                    LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_TRIGGER kind=landed_support_destroyed "
                                    + "phase=destroyed tick={} landedY={} removed={} "
                                    + "lowerFloor={} floorState={} actualActorPos={} actorVelocity={} "
                                    + "actorAabb={} materialCharged={}",
                            tick, originalStandY[0], block[0], lowerFloor,
                            c.getWorld().getBlockState(lowerFloor), named.getPos(),
                            named.getVelocity(), named.getBoundingBox(),
                            budget[0] - named.getBuildBlocksAvailable());
                }
                c.assertTrue(tick < committedAt[0] + 45,
                        "actual built step was never physically reached and supported by Named");
                return;
            }
            c.assertTrue(!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, named),
                    "physically removed support caused body clipping");
            LOGGER.info("NEW_POSTCOMMIT_SUPPORT_TRACE tick={} destroyedAt={} "
                            + "actorPos={} actorVel={} onGround={} support={} "
                            + "belowBlock={} belowState={} bounding={} goal={}",
                    tick, destroyedAt[0], named.getPos(), named.getVelocity(),
                    named.isOnGround(),
                    NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, named),
                    named.getBlockPos().down(),
                    c.getWorld().getBlockState(named.getBlockPos().down()),
                    named.getBoundingBox(), goal.getDebugSummary());
            c.assertTrue(c.getWorld().getBlockState(block[0]).isAir(),
                    "destroyed occupied built-step support reappeared unexpectedly");
            c.assertEquals(named.getBuildBlocksAvailable(), budget[0] - 1,
                    "destroying an already-charged support erroneously refunded/debited material");
            fell[0] |= !named.isOnGround() && named.getY() < originalStandY[0] - 0.05D;
            lowerLanded[0] |= fell[0] && named.isOnGround()
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, named)
                    && named.getY() <= originalStandY[0] - 1.80D
                    && named.getY() >= originalStandY[0] - 2.20D;
            c.assertTrue(named.getY() >= originalStandY[0] - 2.20D,
                    "vanilla descent went BELOW independently checked bedrock lower floor");
            if (lowerLanded[0]) {
                LOGGER.info("NEW_POSTCOMMIT_BOUNDARY_RESULT pass=true "
                                + "kind=landed_support_destroyed selected={} committed={} "
                                + "destroyed={} realTakeoff=true realFall=true "
                                + "groundedLower=true supportAir=true chargedMaterialRetained=true",
                        selectedAt[0], committedAt[0], destroyedAt[0]);
                named.discard();
                player.discard();
                c.complete();
                return;
            }
            c.assertTrue(tick < destroyedAt[0] + 17,
                    "real destroyed self-built support did not cause supported physical descent");
        });
    }

    private static void cleanup(TestContext c, NamedCrewCrossedEntity named, PlayerEntity player,
            EmbeddedChannel channel, Entity transferred, Boundary boundary) {
        if (boundary == Boundary.WORLD_PERMISSION && originalMobGriefing != null) {
            c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(originalMobGriefing, c.getWorld().getServer());
        }
        if (transferred != null && !transferred.isRemoved()) {
            transferred.discard();
        }
        if (named != null && !named.isRemoved()) {
            named.discard();
        }
        if (player instanceof ServerPlayerEntity original) {
            var manager = c.getWorld().getServer().getPlayerManager();
            ServerPlayerEntity registered = manager.getPlayer(original.getUuid());
            if (registered == original) {
                manager.remove(original);
            }
        } else if (player != null && !player.isRemoved()) {
            player.discard();
        }
        if (channel != null) {
            channel.finishAndReleaseAll();
        }
    }
}
