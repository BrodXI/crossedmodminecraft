package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Read-only post-window diagnosis of the first naturally stalled lower-hillside
 * Named actor. This class is staged only by the cloud diagnostic runner.
 */
public final class TerraceLowerActionDiagnostic {
    private static boolean captured;
    private static long capturedAt = Long.MIN_VALUE;
    private static BlockPos trackedBreak;

    private TerraceLowerActionDiagnostic() {}

    public static void observe(MinecraftServer server) {
        if (server == null) return;
        ServerWorld world = server.getOverworld();
        if (captured) {
            long elapsed = world.getTime() - capturedAt;
            if (elapsed >= 0L && elapsed <= 100L && elapsed % 6L == 0L) {
                NamedCrewCrossedEntity actor = findActor(world);
                if (actor != null) {
                    Entity target = actor.getTarget();
                    BlockState state = trackedBreak == null ? null : world.getBlockState(trackedBreak);
                    CrossedNomad.LOGGER.info(
                            "[LowerActionMonitor] tick={} elapsed={} pos={} block={} target={} targetPos={} goal={} nav={}",
                            world.getTime(), elapsed, actor.getPos(), trackedBreak,
                            target == null ? "none" : target.getUuid(),
                            target == null ? "none" : target.getPos(),
                            actor.getTerrainDebugSummary(), pathSummary(actor.getNavigation().getCurrentPath()));
                    if (state != null) {
                        CrossedNomad.LOGGER.info("[LowerActionMonitorBlock] tick={} pos={} state={} air={}",
                                world.getTime(), trackedBreak, state.getBlock().getTranslationKey(), state.isAir());
                    }
                }
            }
            return;
        }
        if (world.getTime() < 800L) return;

        NamedCrewCrossedEntity actor = findActor(world);
        if (actor == null || !actor.isAlive()
                || !(actor.getTarget() instanceof PlayerEntity player)
                || actor.getX() < 33.35D || actor.getX() > 34.10D
                || Math.abs(actor.getY() - 77.0D) > 0.35D
                || actor.getZ() < -16.2D || actor.getZ() > -14.7D) {
            return;
        }
        BlockPos target = player.getBlockPos();
        if (target.getX() < 76 || target.getX() > 78 || target.getY() < 76 || target.getY() > 78) {
            return;
        }

        captured = true;
        capturedAt = world.getTime();
        BlockPos source = actor.getBlockPos();
        BlockPos breakPos = new BlockPos(source.getX() + 1, source.getY() + 1, source.getZ());
        trackedBreak = breakPos.toImmutable();
        BlockState breakState = world.getBlockState(breakPos);
        var tier = CrossedBlockBreakHelper.getBreakTier(world, breakPos, actor.getMaxBreakTier(), actor);
        boolean canModify = CrossedWorldModificationPolicy.canModifyAt(world, breakPos, actor);
        boolean safeGravity = CrossedTerrainActionExecutor.hasSafePlannedGravityEnvelope(actor, breakPos);
        boolean canSee = actor.getVisibilityCache().canSee(player);
        double distance = actor.squaredDistanceTo(player);
        Path live = actor.getNavigation().getCurrentPath();
        Path fresh = CrossedNaturalPathProbe.findFreshPathTo(actor, player.getBlockPos(), 0);

        CrossedNomad.LOGGER.info(
                "[LowerActionSnapshot] tick={} actor={} uuid={} tags={} pos={} block={} size={}x{} ground={} target={} targetPos={} targetVelocity={} targetGround={} distanceSq={} canSee={} livePath={} freshPath={} goal={} role={} crew={} leader={} huntLeader={} cohesion={} maxBreakTier={} baseBreakChance={} effectiveBreakChance={} buildBlocks={}/{} hasMaterial={} canBuild={} canPillar={} canBridge={} maxDrop={} worldModify={} breachPlannerEnabled={} breachRadius={} terrainEnabled={} terrainRadius={} terrainVertical={} terrainExpanded={} terrainActions={} terrainCooldown={} breakPos={} breakState={} hardness={} tier={} canModify={} safeGravity={} breakTicks={} warmup={} breakAttemptUrgent={}",
                world.getTime(), actor.getId(), actor.getUuid(), actor.getCommandTags(),
                actor.getPos(), source, actor.getWidth(), actor.getHeight(), actor.isOnGround(),
                target, player.getPos(), player.getVelocity(), player.isOnGround(), distance, canSee,
                pathSummary(live), pathSummary(fresh), actor.getTerrainDebugSummary(),
                actor.getCrewRole(), actor.getCrewId(), actor.isCrewLeader(), actor.isHuntLeader(),
                actor.getCohesionState(), actor.getMaxBreakTier(), actor.getBlockBreakAttemptChance(),
                actor.getEffectiveBlockBreakAttemptChance(), actor.getBuildBlocksAvailable(),
                actor.getMaxBuildBlocks(), actor.hasConstructionMaterial(), actor.canBuildToReach(),
                actor.canPillarToReach(), actor.canBridgeGaps(), actor.getMaximumPlannedDrop(),
                CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world),
                PressureSettings.isBreachPlannerEnabled(),
                PressureSettings.getMaxBreachScanRadius(), PressureSettings.isTerrainTraversalEnabled(),
                PressureSettings.getTerrainHorizontalPlanRadius(), PressureSettings.getTerrainVerticalPlanRange(),
                PressureSettings.getTerrainMaxExpandedNodes(), PressureSettings.getTerrainMaxActionsPerPlan(),
                PressureSettings.getTerrainReplanCooldownTicks(), breakPos,
                breakState.getBlock().getTranslationKey(), breakState.getHardness(world, breakPos), tier,
                canModify, safeGravity, tier == CrossedBlockBreakHelper.BreakTier.NONE
                        ? Integer.MAX_VALUE : actor.getEffectiveBlockBreakTicks(tier),
                actor.getEffectiveBlockBreakWarmupTicks(false),
                distance <= 25.0D || canSee);

        var climb = CrossedMovementKit.findClimb(world, actor, source, target).orElse(null);
        List<String> climbables = new ArrayList<>();
        for (int x = source.getX() - 8; x <= source.getX() + 8; x++) {
            for (int y = source.getY(); y <= source.getY() + 8; y++) {
                for (int z = source.getZ() - 8; z <= source.getZ() + 8; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(pos).toLong())
                            && world.getBlockState(pos).isIn(CrossedMovementKit.CLIMBABLE)) {
                        climbables.add(pos.toShortString());
                    }
                }
            }
        }
        CrossedNomad.LOGGER.info(
                "[LowerActionClimb] tick={} stand={} target={} targetYGate={} customClimb={} nearbyTaggedClimbables={}",
                world.getTime(), source, target, target.getY() >= source.getY() + 2, climb, climbables);

        int[][] exteriorColumns = {
                {55, -24}, {55, 24}, {60, -24}, {60, 24},
                {70, -24}, {70, 24}, {55, -32}, {55, 32},
                {70, -32}, {70, 32}
        };
        for (int[] column : exteriorColumns) {
            BlockPos stand = supportedStand(world, actor, column[0], column[1]);
            if (stand == null) {
                CrossedNomad.LOGGER.info("[LowerActionExterior] tick={} column=({}, {}) stand=none",
                        world.getTime(), column[0], column[1]);
                continue;
            }
            Path path = CrossedNaturalPathProbe.findFreshPathTo(actor, stand, 0);
            CrossedNomad.LOGGER.info("[LowerActionExterior] tick={} column=({}, {}) stand={} surfaceY={} path={}",
                    world.getTime(), column[0], column[1], stand,
                    CrossedTerrainGeometry.findStandY(world, stand, actor.getWidth()), pathSummary(path));
        }
    }

    private static BlockPos supportedStand(ServerWorld world, NamedCrewCrossedEntity actor, int x, int z) {
        for (int y = 77; y <= 96; y++) {
            BlockPos feet = new BlockPos(x, y, z);
            double surface = CrossedTerrainGeometry.findStandY(world, feet, actor.getWidth());
            if (Double.isFinite(surface) && Math.abs(surface - y) <= 0.001D
                    && CrossedMotionModel.isSafeParkourStand(world, feet, actor.getWidth())) {
                return feet;
            }
        }
        return null;
    }

    private static NamedCrewCrossedEntity findActor(ServerWorld world) {
        for (Entity entity : world.iterateEntities()) {
            if (entity instanceof NamedCrewCrossedEntity named
                    && entity.getCommandTags().contains("V7M0")) {
                return named;
            }
        }
        return null;
    }

    private static String pathSummary(Path path) {
        if (path == null) return "null";
        List<String> nodes = new ArrayList<>();
        for (int i = 0; i < Math.min(path.getLength(), 32); i++) {
            nodes.add(path.getNodePos(i).toShortString());
        }
        return "{length=" + path.getLength() + ",reaches=" + path.reachesTarget()
                + ",end=" + (path.getEnd() == null ? "none" : path.getEnd().getBlockPos())
                + ",nodes=" + nodes + "}";
    }
}
