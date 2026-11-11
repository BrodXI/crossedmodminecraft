package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.ParkourTerrainRevision;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A real builder's active/completed route, an empty-material follower and physical runner. */
public final class NamedCrewSharedWaitCadenceGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p43_shared_wait_cadence", tickLimit = 520, required = true)
    public void stationarySharedWaitPreservesOriginalProbeDeadline(TestContext c) {
        run(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_shared_wait_open_route", tickLimit = 520, required = true)
    public void openedCompleteRouteRetiresSharedWaitPromptly(TestContext c) {
        run(c, true);
    }

    private static void run(TestContext c, boolean openRoute) {
        // Same physical front-wall staircase arena as the qualified reusable stair regression.
        for (int x=1;x<=30;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for(int z=6;z<=13;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,12.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,6),player);
        NamedCrewCrossedEntity follower=spawn(c,new BlockPos(3,2,6),player);
        while(follower.consumeBuildBlock()) {}
        // Stage the follower until the actual builder has a live shared route. No route/task injection.
        follower.setAiDisabled(true);
        CrossedTraversalGoal goal=follower.getTraversalGoal();
        SharedWaitObserver observer=(SharedWaitObserver)(Object)goal;
        var builderId=builder.getUuid(); var followerId=follower.getUuid();
        BlockPos min=c.getAbsolutePos(new BlockPos(1,0,2)), max=c.getAbsolutePos(new BlockPos(30,10,13));
        long[] release={-1}, lastYield={0}, lastProbe={0}, lastAt={-1}, lastRevision={-1}, openedAt={-1};
        long[] priorDeadline={-1};
        int[] early={0}, normal={0}, consecutive={0}, heading={0};
        Vec3d[] previous={follower.getPos()}, atProbe={null}, lastPlayer={player.getPos()};
        BlockPos[] lastTarget={null};
        String[] lastLease={null};
        double[] travel={0};
        c.runAtEveryTick(()->{
            long tick=c.getTick(), now=c.getWorld().getTime();
            // Physical bounded target motion; no teleport after spawn.
            int direction=tick%48<24?1:-1;
            player.move(MovementType.SELF,new Vec3d(direction*.18,-.08,0));
            travel[0]+=player.getPos().distanceTo(lastPlayer[0]); lastPlayer[0]=player.getPos();
            c.assertTrue(builder.isAlive()&&follower.isAlive()&&builder.getUuid().equals(builderId)
                    && follower.getUuid().equals(followerId)&&builder.getTarget()==player
                    && follower.getTarget()==player&&follower.getBuildBlocksAvailable()==0,
                    "original identities, same target and empty follower material");
            c.assertTrue(follower.getPos().distanceTo(previous[0])<=1.15,"nonphysical follower displacement");
            previous[0]=follower.getPos();
            c.assertTrue(!c.getWorld().getBlockCollisions(follower,follower.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "follower intersects terrain");
            boolean yields=CrossedTerrainCoordinator.shouldYieldToSharedRoute(follower,player.getBlockPos(),player.getUuid());
            String lease=CrossedTerrainCoordinator.getSharedRouteDebugSummary(follower,player.getBlockPos(),player.getUuid());
            if(release[0]<0 && yields && lease.contains("other:")) {
                release[0]=tick; follower.setAiDisabled(false); follower.setTarget(player);
                CrossedNomad.LOGGER.info("SHARED_WAIT_RELEASE tick={} actor={} builder={} lease={}",tick,follower.getPos(),builder.getPos(),lease);
            }
            if(release[0]<0) {
                if(tick%40==0)CrossedNomad.LOGGER.info("SHARED_WAIT_SETUP tick={} builder={} actor={} lease={}",tick,builder.getTerrainDebugSummary(),builder.getPos(),lease);
                return;
            }
            long revision=ParkourTerrainRevision.revision(c.getWorld(),min,max);
            long count=goal.getFreshProbeCount(), yieldCount=observer.crossedNomad$yieldCount();
            long freshAt=((Number)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt")).longValue();
            long deadline=((Number)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"nextProbeAt")).longValue();
            boolean noTask=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction")==null;
            Path live=follower.getNavigation().getCurrentPath();
            boolean noPath=live==null||live.isFinished();
            boolean exactYield=yieldCount>lastYield[0] && count>lastProbe[0] && freshAt>=now-1;
            if(openedAt[0]>=0) {
                if(count>lastProbe[0] && live!=null && live.reachesTarget() && !live.isFinished()
                        && NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedPath")==live) {
                    CrossedNomad.LOGGER.info("SHARED_WAIT_OPEN_PASS tick={} opened={} delay={} probe={} endpoint={} target={} lease={}",
                            tick,openedAt[0],tick-openedAt[0],count,live.getEnd().getBlockPos(),player.getBlockPos(),lease);
                    builder.discard(); follower.discard(); player.discard(); c.complete(); return;
                }
                c.assertTrue(tick-openedAt[0]<=10,"opened real complete ramp not promptly adopted: "+goal.getDebugStateKey()+" live="+live+" lease="+lease);
                return;
            }
            if(exactYield && yields && noTask && noPath && follower.isOnGround() && !follower.isInFluid()) {
                // Lease text's TTL changes every tick; retain action type/cell and committed count.
                String stableLease=lease.replaceAll(" ttl=\\d+","");
                boolean same=lastAt[0]>=0 && lastRevision[0]==revision && stableLease.equals(lastLease[0])
                        && follower.getPos().distanceTo(atProbe[0])<=.08 && direction==heading[0]
                        && player.getBlockPos().getY()==lastTarget[0].getY();
                long gap=freshAt-lastAt[0];
                CrossedNomad.LOGGER.info("SHARED_WAIT_PROBE tick={} world={} count={} yields={} gap={} same={} priorDeadline={} deadline={} revision={} stand={} target={} lease={} noTask={} noPath={}",
                        tick,freshAt,count,yieldCount,gap,same,priorDeadline[0],deadline,revision,follower.getPos(),player.getBlockPos(),lease,noTask,noPath);
                if(same && gap>0) {
                    consecutive[0]++;
                    if(gap<10 && freshAt<priorDeadline[0]) early[0]++;
                    if(gap>=10) normal[0]++;
                } else consecutive[0]=0;
                lastAt[0]=freshAt; lastRevision[0]=revision; lastLease[0]=stableLease;
                atProbe[0]=follower.getPos(); lastTarget[0]=player.getBlockPos(); heading[0]=direction; priorDeadline[0]=deadline;
                if(openRoute && consecutive[0]>=1) {
                    // Actual supported alternate staircase, not a supplied Path or changed actor physics.
                    for(int x=6;x<=12;x++) for(int z=3;z<=5;z++) for(int y=2;y<=x-4;y++)
                        c.setBlockState(new BlockPos(x,y,z),Blocks.STONE);
                    long changed=ParkourTerrainRevision.revision(c.getWorld(),min,max);
                    c.assertTrue(changed!=revision,"real route opening must change local terrain revision");
                    openedAt[0]=tick; lastProbe[0]=count;
                    CrossedNomad.LOGGER.info("SHARED_WAIT_OPEN tick={} before={} after={} stand={} lease={}",tick,revision,changed,follower.getPos(),lease);
                    return;
                }
                if(!openRoute && early[0]>=2) {
                    c.throwGameTestException("SHARED_WAIT_CADENCE_RED repeated admitted main probes before 10t deadline: early="+early[0]+" normal="+normal[0]+" travel="+travel[0]);
                }
                if(!openRoute && normal[0]>=3 && early[0]==0 && travel[0]>=3) {
                    builder.discard(); follower.discard(); player.discard(); c.complete(); return;
                }
            } else if(!yields||!noTask||!noPath||!follower.isOnGround()||lastRevision[0]!=revision
                    ||atProbe[0]!=null&&follower.getPos().distanceTo(atProbe[0])>.08||direction!=heading[0]) {
                lastAt[0]=-1; consecutive[0]=0;
            }
            lastYield[0]=yieldCount; lastProbe[0]=count;
            if(tick%20==0)CrossedNomad.LOGGER.info("SHARED_WAIT_TRACE tick={} builder={} follower={} lease={} probe={} yield={} early={} normal={}",tick,builder.getTerrainDebugSummary(),goal.getDebugStateKey(),lease,count,yieldCount,early[0],normal[0]);
            if(tick>=500)c.throwGameTestException("SHARED_WAIT_NOT_QUALIFIED release="+release[0]+" early="+early[0]+" normal="+normal[0]+" yields="+yieldCount+" "+goal.getDebugStateKey()+" "+lease);
        });
    }

    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos p,PlayerEntity player) {
        var mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,p);
        GameTestEntityAccess.restoreDefaultGoals(mob); GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(p.getX()+.5,p.getY(),p.getZ()+.5)),-90,0);
        mob.setPersistent(); mob.setOnGround(true); mob.refreshBuildBlockBudget(); mob.setTarget(player);
        return mob;
    }
}
