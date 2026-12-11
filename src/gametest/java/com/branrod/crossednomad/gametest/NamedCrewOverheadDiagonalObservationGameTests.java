package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.UUID;

/** Independent compulsory physical overhead observation. No injected claims, permits or probes. */
public final class NamedCrewOverheadDiagonalObservationGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    @GameTest(templateName = ARENA, batchId = "w11_overhead_diagonal_observation",
            tickLimit = 820, required = true)
    public void observesInitializedOverheadCrossingBeyondLocalRadius(TestContext c) { run(c, false, "none"); }

    @GameTest(templateName = ARENA, batchId = "w11_overhead_diagonal_real_reversal", tickLimit = 300, required = true)
    public void realReversalRetiresInitializedOverhead(TestContext c) { run(c, true, "none"); }

    @GameTest(templateName=ARENA,batchId="w11_diagonal_after_cross_support",tickLimit=300,required=true)
    public void retainedDiagonalCancelsAfterSupportLoss(TestContext c) { run(c,false,"support"); }

    @GameTest(templateName=ARENA,batchId="w11_diagonal_after_cross_target",tickLimit=300,required=true)
    public void retainedDiagonalCancelsAfterTargetReplacement(TestContext c) { run(c,false,"target"); }

    private void run(TestContext c, boolean reversal, String stale) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        for (int x = 7; x <= 9; x++) for (int z = 6; z <= 8; z++) {
            if (x == 8 && z == 7) continue;
            for (int y = 2; y <= 3; y++) c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        }
        BlockPos source = c.getAbsolutePos(new BlockPos(8,2,7));
        BlockPos obstruction = source.up(2);
        c.setBlockState(new BlockPos(8,4,7), Blocks.STONE);
        // The roof above the shaft is NOT the obstruction. Exit sideways
        // at y4, then use the separate physical staircase around the roof.
        for (int x = 5; x <= 8; x++) for (int z = 5; z <= 9; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(9,3,z), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(10,4,7), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(11,5,7), Blocks.BEDROCK);
        for (int x = 5; x <= 12; x++) for (int z = 10; z <= 11; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(12,6,z), Blocks.BEDROCK);
        // Extend the independent roof only on its western side; the eastern
        // shaft exit and pre-existing staircase remain exactly as before.
        for (int x=2;x<=8;x++) for (int z=5;z<=12;z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        var player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute((reversal ? new Vec3d(8.5,7,8.5) : new Vec3d(2.5,7,8.5))),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        var actor = spawn(c, new BlockPos(8,2,7), player);
        actor.addCommandTag("crossed_nomad.terrain_debug");
        actor.addCommandTag("crossed_nomad.ground_pursuit_debug");
        var goal = actor.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor = cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"), "executor", false);
        UUID actorId = actor.getUuid(), playerId = player.getUuid();
        int material = actor.getBuildBlocksAvailable();
        Vec3d[] previous = {actor.getPos(), player.getPos()};
        int[] stage = {0}, armed = {-1}, crossed = {-1}, canceled = {-1}, completed = {-1};
        int[] armedProgress = {-1}, lastProgress = {-1}, warmup = {-1}, duration = {-1};
        int[] starts = {-1}, generation = {-1}, proofCount = {0};
        int[] crossProgress = {-1}, retainedProgress = {-1};
        boolean[] uninterrupted = {true};
        long[] cancelWorldTick = {-1};
        Object[] originalAction = {null}, originalPlan = {null};
        double[] travel = {0};
        boolean[] newTargetFailed = {false}, reselected = {false}, nativeAfter = {false};
        BlockPos[] plannedPos = {null}, crossedPos = {null};
        long[] crossClaim = {-1}, crossRoute = {-1}, crossPlanExpiry = {-1}, crossActionExpiry = {-1};
        int[] intervention={-1};
        PlayerEntity[] replacement={null};
        int[] originalMaterial = {material};
        CrossedNomad.LOGGER.info("DIAGONAL_ID reversal={} actor={} player={} source={} block={}",reversal,actorId,playerId,source,obstruction);
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            long now = c.getWorld().getTime();
            if (intervention[0]>=0) {
                player.move(MovementType.SELF,new Vec3d(0,-.08D,.025D));
                if (replacement[0]!=null) replacement[0].move(MovementType.SELF,new Vec3d(0,-.08D,.025D));
                c.assertTrue(actor.isAlive() && actor.getUuid().equals(actorId)
                        && actor.getBuildBlocksAvailable()==material
                        && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE),
                        "DIAGONAL_STALE_RED unauthorized material or obstruction change");
                if (tick>=intervention[0]+4) {
                    int newGen=(Integer)cornerReplayRead(executor,"actionStateGeneration",false);
                    Object newPlan=cornerReplayRead(executor,"plan",false);
                    Object newAction=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
                    c.assertTrue(newGen!=generation[0] && newPlan!=originalPlan[0] && newAction!=originalAction[0],
                            "DIAGONAL_STALE_RED old seam mining survived "+stale);
                    CrossedNomad.LOGGER.info("DIAGONAL_STALE_PASS reason={} cross={} intervention={} tick={} originalGeneration={} newGeneration={} material={}",
                            stale,crossed[0],intervention[0],tick,generation[0],newGen,material);
                    actor.discard();player.discard();if(replacement[0]!=null)replacement[0].discard();c.complete();
                }
                return;
            }
            Vec3d localPlayer = c.getRelative(player.getPos());
            BlockPos beforePlayer = player.getBlockPos();
            double dx=0, dz=0;
            if (reversal && armed[0]>=0) {
                dz = localPlayer.z > 6.5D ? -.065D : 0;
                if (dz==0) dx = tick%16<8?.025D:-.025D;
            } else if (!reversal && armed[0]>=0 && localPlayer.z<11.45D && stage[0]==1) {
                dz=.065D;
            } else if (!reversal && armed[0]>=0 && localPlayer.x<5.40D) {
                stage[0]=2; dx=.065D;
            } else {
                dz = localPlayer.z > (reversal?8.70D:armed[0]<0?8.70D:11.70D) ? -.025D
                    : localPlayer.z < (reversal?8.30D:armed[0]<0?8.30D:11.30D) ? .025D : tick%16<8?.025D:-.025D;
            }
            player.move(MovementType.SELF, new Vec3d(dx,-.08D,dz));
            double step = player.getPos().distanceTo(previous[1]); travel[0] += step;
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(actorId)
                            && player.isAlive() && player.getUuid().equals(playerId)
                            && actor.getTarget() == player && actor.isValidLiveTarget(player)
                            && player.isOnGround() && step >= .02D && step <= .07D
                            && actor.getPos().distanceTo(previous[0]) <= 1.15D
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, actor)
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, player)
                            && c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK)
                            && player.getBlockY() >= obstruction.getY()+3,
                    "INVALID_DIAGONAL_OVERHEAD physical continuity or independent support tick="+tick);
            previous[0]=actor.getPos(); previous[1]=player.getPos();
            for (var e : goal.p43DrainGameTestEvents()) {
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site"))
                        && "ACTION".equals(e.get("outcome"))) proofCount[0]++;
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site")))
                    CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_PLAN tick={} event={}",tick,e);
            }
            Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            Object plan = cornerReplayRead(executor,"plan",false);
            int progress = (Integer)cornerReplayRead(executor,"actionTicks",false);
            int warm = (Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            int total = (Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int gen = (Integer)cornerReplayRead(executor,"actionStateGeneration",false);
            long executorTick = (Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            long freshAt = (Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            boolean failed = "FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            boolean exact = action != null && goal.getDebugSummary().startsWith("terrain BREAK/BREAKING")
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"sourcePos").equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos").equals(obstruction)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"standPos").equals(source.up());
            var objective = goal.getObjective();
            if (armed[0] < 0 && exact && plan != null && progress > warm+4 && total > progress+20
                    && proofCount[0]>0 && freshAt == executorTick && now-executorTick<=1 && failed
                    && actor.isOnGround() && actor.getBlockPos().equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    && Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"plannedRouteReserved"))
                    && goal.hasTerrainAccessPrivilege() && objective != null && objective.target() == player
                    && objective.position().equals(player.getBlockPos())
                    && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)) {
                armed[0]=tick; armedProgress[0]=progress; warmup[0]=warm; duration[0]=total;
                starts[0]=goal.getBreachStarts(); generation[0]=gen; originalAction[0]=action; originalPlan[0]=plan;
                stage[0]=1;
                plannedPos[0]=(BlockPos)cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingBreachObjective"),"position",true);
                c.assertTrue(total==170, "INVALID_DIAGONAL original duration changed: "+total);
                CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_WITNESS tick={} actor={} player={} obstruction={} source={} progress={}/{} warmup={} fresh={} exec={} generation={} proofCount={}",
                        tick,actorId,playerId,obstruction,source,progress,total,warm,freshAt,executorTick,gen,proofCount[0]);
            }
            if (armed[0]>=0 && crossed[0]<0 && objective!=null && !beforePlayer.equals(player.getBlockPos())
                    && objective.position().equals(beforePlayer)) {
                BlockPos next=player.getBlockPos(), p=plannedPos[0];
                long px=p.getX()-source.getX(), pz=p.getZ()-source.getZ();
                long nx=next.getX()-source.getX(), nz=next.getZ()-source.getZ();
                boolean crossing = reversal ? px*nx+pz*nz<0
                        : Math.signum(px)==Math.signum(nx) && Math.signum(pz)==Math.signum(nz)
                          && px*nx+pz*nz>0 && sector(source,p,beforePlayer) && !sector(source,p,next)
                          && p.getSquaredDistance(next)>16;
                if (crossing) {
                    c.assertTrue(exact && plan==originalPlan[0] && action==originalAction[0] && gen==generation[0]
                                    && progress>warm && total==170 && total>progress+10
                                    && beforePlayer.getSquaredDistance(next)==1 && failed && freshAt==executorTick
                                    && now-executorTick<=1 && actor.isOnGround() && actor.getBlockPos().equals(source)
                                    && !actor.isInFluid() && !actor.hasVehicle() && !player.isInFluid() && !player.hasVehicle()
                                    && com.branrod.crossednomad.util.CrossedNavigationHelper.isValidGroundPos(c.getWorld(),beforePlayer)
                                    && com.branrod.crossednomad.util.CrossedNavigationHelper.isValidGroundPos(c.getWorld(),next)
                                    && goal.hasTerrainAccessPrivilege()
                                    && Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"plannedRouteReserved"))
                                    && NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breachEnclosure")==null,
                            "INVALID_DIAGONAL pre-crossing live permit/source/identity tick="+tick+" p="+p+" prev="+beforePlayer+" next="+next);
                    Object claim=ledger(c,actor,"claimsByOwner"), route=ledger(c,actor,"routesByOwner");
                    var pending=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingBreachObjective");
                    Object token=cornerReplayRead(pending,"token",true);
                    c.assertTrue(claim!=null && route!=null
                            && receiptMatches(claim,actorId,p,token,obstruction,source,now)
                            && receiptMatches(route,actorId,p,token,obstruction,source,now)
                            && (Long)cornerReplayRead(executor,"planExpiresAt",false)>now
                            && (Long)cornerReplayRead(executor,"actionExpiresAt",false)>now
                            && cornerReplayRead(executor,"expectedState",false).equals(c.getWorld().getBlockState(obstruction))
                            && cornerReplayRead(executor,"claimedActionIndex",false).equals(cornerReplayRead(executor,"actionIndex",false))
                            && cornerReplayRead(executor,"initializedActionIndex",false).equals(cornerReplayRead(executor,"actionIndex",false)),
                            "INVALID_DIAGONAL expired or mismatching lease/claim/state tick="+tick);
                    var snapshot=(java.util.Map<?,?>)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"taskTerrain");
                    c.assertTrue(!snapshot.isEmpty() && snapshot.entrySet().stream().allMatch(e ->
                            c.getWorld().getBlockState((BlockPos)e.getKey()).equals(e.getValue())),
                            "INVALID_DIAGONAL task snapshot changed");
                    crossClaim[0]=(Long)cornerReplayRead(claim,"sequence",true);
                    crossRoute[0]=(Long)cornerReplayRead(route,"sequence",true);
                    crossPlanExpiry[0]=(Long)cornerReplayRead(executor,"planExpiresAt",false);
                    crossActionExpiry[0]=(Long)cornerReplayRead(executor,"actionExpiresAt",false);
                    crossed[0]=tick;crossProgress[0]=progress;crossedPos[0]=next;
                    CrossedNomad.LOGGER.info("DIAGONAL_CROSS reversal={} tick={} world={} p={} previous={} next={} actor={} player={} progress={}/{} generation={} fresh={} executor={} claim={} route={} snapshot={} planExpiry={} actionExpiry={}",
                            reversal,tick,now,p,beforePlayer,next,actor.getPos(),player.getPos(),progress,total,gen,freshAt,executorTick,claim,route,snapshot,
                            cornerReplayRead(executor,"planExpiresAt",false),cornerReplayRead(executor,"actionExpiresAt",false));
                }
            }
            if (armed[0]>=0 && completed[0]<0 && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)) {
                boolean sameCycle = action==originalAction[0] && plan==originalPlan[0] && gen==generation[0]
                        && progress>=Math.max(armedProgress[0],lastProgress[0])
                        && total==duration[0] && warm==warmup[0];
                uninterrupted[0] &= sameCycle;
                if (sameCycle && freshAt==executorTick && failed) {
                    lastProgress[0]=progress;
                    if (crossed[0]>=0 && tick>crossed[0] && progress>crossProgress[0]
                            && retainedProgress[0]<0) {
                        retainedProgress[0]=progress;
                        Object claim=ledger(c,actor,"claimsByOwner"), route=ledger(c,actor,"routesByOwner");
                        Object token=cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingBreachObjective"),"token",true);
                        c.assertTrue(claim!=null && route!=null
                                && receiptMatches(claim,actorId,plannedPos[0],token,obstruction,source,now)
                                && receiptMatches(route,actorId,plannedPos[0],token,obstruction,source,now)
                                && crossClaim[0]==(Long)cornerReplayRead(claim,"sequence",true)
                                && crossRoute[0]==(Long)cornerReplayRead(route,"sequence",true)
                                && crossPlanExpiry[0]==(Long)cornerReplayRead(executor,"planExpiresAt",false)
                                && crossActionExpiry[0]==(Long)cornerReplayRead(executor,"actionExpiresAt",false)
                                && objective!=null && objective.position().equals(crossedPos[0]),
                                "DIAGONAL_OVERHEAD_RED original ownership/expiry changed across seam");
                        CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_RETAIN tick={} generation={} progress={}/{} fresh={} executor={} claim={} route={} originalPlanExpiry={} originalActionExpiry={}",
                                tick,gen,progress,total,freshAt,executorTick,claim,route,crossPlanExpiry[0],crossActionExpiry[0]);
                    }
                }
                String reason=String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastTerrainCancellation"));
                long at=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastTerrainCancellationAt");
                if (crossed[0]>=0 && canceled[0]<0 && now-at<=1 && reason.equals("objective-changed-or-target-drift")
                        && lastProgress[0]>warmup[0] && (plan!=originalPlan[0] || gen!=generation[0])
                        && actor.getBlockPos().equals(source) && actor.isOnGround()) {
                    canceled[0]=tick; cancelWorldTick[0]=at;
                    newTargetFailed[0]=failed && freshAt==at && objective!=null && objective.target()==player && objective.position().equals(crossedPos[0]);
                    CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_CANCEL tick={} crossed={} discarded={} warmup={} fresh={} cancellation={} newFailed={} progress={} generation={}",
                            tick,crossed[0],lastProgress[0],warmup[0],freshAt,at,newTargetFailed[0],progress,gen);
                }
                if (canceled[0]>=0 && exact && plan!=originalPlan[0] && progress>warm
                        && failed && freshAt==executorTick) reselected[0]=true;
            }
            if (!stale.equals("none") && crossed[0]>=0 && tick>=crossed[0]+2) {
                c.assertTrue(retainedProgress[0]>crossProgress[0] && action==originalAction[0] && plan==originalPlan[0]
                        && gen==generation[0] && exact && failed && freshAt==executorTick
                        && objective!=null && objective.position().equals(player.getBlockPos())
                        && objective.position().equals(crossedPos[0]),
                        "INVALID_DIAGONAL_STALE missing retained seam witness "+stale);
                intervention[0]=tick;
                if(stale.equals("support")) {
                    BlockPos floor=player.getBlockPos().down();
                    c.assertTrue(floor.getY()>obstruction.getY() && c.getWorld().getBlockState(floor).isOf(Blocks.BEDROCK),
                            "INVALID_DIAGONAL_STALE missing independent support");
                    c.getWorld().setBlockState(floor,Blocks.AIR.getDefaultState());
                } else {
                    replacement[0]=c.createMockPlayer(GameMode.SURVIVAL);
                    replacement[0].refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5,7,10.5)),0,0);
                    replacement[0].setInvulnerable(true);replacement[0].setOnGround(true);
                    c.assertTrue(!replacement[0].getUuid().equals(playerId),"INVALID_DIAGONAL_STALE replacement identity");
                    actor.setTarget(replacement[0]);
                }
                CrossedNomad.LOGGER.info("DIAGONAL_STALE_INTERVENE reason={} tick={} generation={} progress={} fresh={} target={}",
                        stale,tick,gen,progress,freshAt,player.getBlockPos());
                return;
            }
            if (reversal && crossed[0]>=0 && tick>=crossed[0]+4) {
                c.assertTrue(canceled[0]>=0 && action!=originalAction[0] && plan!=originalPlan[0]
                        && gen!=generation[0] && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)
                        && actor.getBuildBlocksAvailable()==originalMaterial[0],
                        "DIAGONAL_REVERSAL_RED old windup survived true reversal");
                CrossedNomad.LOGGER.info("DIAGONAL_REVERSAL_PASS cross={} canceled={} generation={} now={} originalProgress={}",crossed[0],canceled[0],generation[0],gen,crossProgress[0]);
                actor.discard();player.discard();c.complete();return;
            }
            var nativePath=actor.getNavigation().getCurrentPath();
            if (completed[0]>=0 && nativePath!=null && !nativePath.isFinished() && nativePath.reachesTarget()
                    && nativePath==NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedPath")
                    && actor.getNavigation() instanceof com.branrod.crossednomad.util.CrossedNavigationRequest req
                    && req.crossedNomad$getRequestRevision()==(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedRequest")) nativeAfter[0]=true;
            if (completed[0]<0 && c.getWorld().getBlockState(obstruction).isAir()) {
                c.assertTrue(armed[0]>=0 && crossed[0]>=0 && actor.getBlockPos().equals(source)
                                && failed && freshAt==executorTick && actor.getBuildBlocksAvailable()==material,
                        "INVALID_DIAGONAL_OVERHEAD unexpected commit without exact witness");
                completed[0]=tick;
                CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_COMMIT tick={} cancel={} starts={} fresh={} material={}",
                        tick,canceled[0],goal.getBreachStarts(),freshAt,actor.getBuildBlocksAvailable());
            }
            if (completed[0]>=0 && actor.isOnGround()
                    && actor.getY()>=player.getBlockY()-.1D
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    && actor.squaredDistanceTo(player)<=36 && travel[0]>=1.0D && nativeAfter[0]) {
                c.assertTrue(c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK),
                        "INVALID_DIAGONAL_OVERHEAD target support lost");
                if (canceled[0]>=0) {
                    c.assertTrue(newTargetFailed[0] && canceled[0]-crossed[0]<=2 && reselected[0] && goal.getBreachStarts()>starts[0],
                            "INVALID_DIAGONAL_OVERHEAD cancellation lacks exact fresh/reselected proof");
                    c.throwGameTestException("DIAGONAL_OVERHEAD_RED same obligatory obstruction discarded real mining="
                            +(lastProgress[0]-warmup[0])+" cancellation="+canceled[0]+" commit="+completed[0]+" upper="+tick);
                }
                c.assertTrue(uninterrupted[0] && retainedProgress[0]>crossProgress[0]
                                && lastProgress[0]==duration[0]-1 && goal.getBreachStarts()==starts[0]
                                && completed[0]-armed[0]>=duration[0]-armedProgress[0]-1,
                        "DIAGONAL_OVERHEAD_RED interrupted generation/progress, altered duration or new start");
                CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_PASS armed={} cross={} commit={} upper={} duration={} warmup={} travel={} generation={} crossingProgress={} retainedProgress={} finalProgress={}",
                        armed[0],crossed[0],completed[0],tick,duration[0],warmup[0],travel[0],generation[0],crossProgress[0],retainedProgress[0],lastProgress[0]);
                actor.discard();player.discard();c.complete();return;
            }
            if(tick%25==0) CrossedNomad.LOGGER.info("DIAGONAL_OVERHEAD_TRACE tick={} stage={} armed={} cross={} cancel={} commit={} progress={}/{} warmup={} proof={} actor={} player={} state={}",
                    tick,stage[0],armed[0],crossed[0],canceled[0],completed[0],progress,total,warm,proofCount[0],actor.getPos(),player.getPos(),goal.getDebugStateKey());
            if(tick>=780) c.throwGameTestException("INVALID_DIAGONAL_OVERHEAD missing full feasible route witness armed="
                    +armed[0]+" cross="+crossed[0]+" cancel="+canceled[0]+" commit="+completed[0]+" proof="+proofCount[0]);
        });
    }


    @GameTest(templateName=ARENA,batchId="w11_diagonal_control_support",tickLimit=240,required=true)
    public void originalSupportNegative(TestContext c) {
        new NamedCrewW11LowerRingRecoveryGameTests().namedRetainedOverheadCancelsWhenIndependentTargetSupportIsLost(c);
    }

    @GameTest(templateName=ARENA,batchId="w11_diagonal_control_target",tickLimit=240,required=true)
    public void originalTargetNegative(TestContext c) {
        new NamedCrewW11LowerRingRecoveryGameTests().namedRetainedOverheadCannotTransferToReplacementTarget(c);
    }

    @GameTest(templateName=ARENA,batchId="w11_diagonal_control_native",tickLimit=220,required=true)
    public void completeNativeMovingUpperRouteDoesNotMine(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        for(int x=2;x<=13;x++) for(int z=4;z<=12;z++) c.setBlockState(new BlockPos(x,6,z),Blocks.BEDROCK);
        var p=c.createMockPlayer(GameMode.SURVIVAL);
        p.refreshPositionAndAngles(c.getAbsolute(new Vec3d(4.5,7,10.5)),0,0);
        p.setInvulnerable(true);p.setOnGround(true);
        var m=spawn(c,new BlockPos(12,7,5),p);
        var goal=m.getTraversalGoal();
        int budget=m.getBuildBlocksAvailable();
        int[] nativeTicks={0}; double[] travel={0}; Vec3d[] prev={p.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            p.move(MovementType.SELF,new Vec3d(tick%60<30?.055D:-.055D,-.08D,0));
            travel[0]+=p.getPos().distanceTo(prev[0]);prev[0]=p.getPos();
            c.assertTrue(m.isAlive() && p.isAlive() && m.getTarget()==p && p.isOnGround()
                    && m.getBuildBlocksAvailable()==budget && goal.getBreachStarts()==0 && goal.getConstructionStarts()==0,
                    "DIAGONAL_NATIVE_RED unnecessary mutation or lost target");
            var path=m.getNavigation().getCurrentPath();
            if (path!=null && !path.isFinished() && path.reachesTarget()
                    && path==NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedPath")
                    && m.getNavigation() instanceof com.branrod.crossednomad.util.CrossedNavigationRequest req
                    && req.crossedNomad$getRequestRevision()==(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedRequest")) nativeTicks[0]++;
            if(tick>=150) {
                c.assertTrue(nativeTicks[0]>5 && travel[0]>5 && goal.getFreshProbeCount()>0,
                        "INVALID_DIAGONAL_NATIVE no actual complete native ownership");
                CrossedNomad.LOGGER.info("DIAGONAL_NATIVE_PASS ticks={} fresh={} travel={}",nativeTicks[0],goal.getFreshProbeCount(),travel[0]);
                m.discard();p.discard();c.complete();
            }
        });
    }

    private static boolean sector(BlockPos s,BlockPos p,BlockPos n) {
        long px=p.getX()-s.getX(),pz=p.getZ()-s.getZ(),nx=n.getX()-s.getX(),nz=n.getZ()-s.getZ();
        return Long.signum(px)==Long.signum(nx)&&Long.signum(pz)==Long.signum(nz)
                && (Math.abs(px)>=Math.abs(pz))==(Math.abs(nx)>=Math.abs(nz));
    }
    private static Object ledger(TestContext c,NamedCrewCrossedEntity actor,String field) {
        var type=com.branrod.crossednomad.util.CrossedTerrainCoordinator.class;
        synchronized(type) {
            try {
                var f=type.getDeclaredField("SERVER_STATES");f.setAccessible(true);
                Object server=((java.util.Map<?,?>)f.get(null)).get(c.getWorld().getServer());
                if(server==null)return null;
                Object dim=((java.util.Map<?,?>)cornerReplayRead(server,"dimensions",false)).get(c.getWorld().getRegistryKey());
                return dim==null?null:((java.util.Map<?,?>)cornerReplayRead(dim,field,false)).get(actor.getUuid());
            }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        }
    }
    private static boolean receiptMatches(Object v,UUID actor,BlockPos planned,Object token,BlockPos block,BlockPos source,long now) {
        return actor.equals(cornerReplayRead(v,"owner",true)) && planned.equals(cornerReplayRead(v,"objective",true))
                && java.util.Objects.equals(token,cornerReplayRead(v,"objectiveToken",true))
                && block.equals(cornerReplayRead(v,"actionBlock",true)) && source.equals(cornerReplayRead(v,"standCell",true))
                && (Long)cornerReplayRead(v,"expiresAt",true)>now;
    }
    private static Object cornerReplayRead(Object owner, String name, boolean method) {
        try {
            if (method) {
                var m = owner.getClass().getDeclaredMethod(name);
                m.setAccessible(true);
                return m.invoke(owner);
            }
            var f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }


    private static NamedCrewCrossedEntity spawn(TestContext c, BlockPos pos, PlayerEntity player) {
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(pos.getX()+0.5, pos.getY(), pos.getZ()+0.5)), -90, 0);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        return mob;
    }
}
